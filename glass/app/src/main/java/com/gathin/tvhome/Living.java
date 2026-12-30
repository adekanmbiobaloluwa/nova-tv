package com.gathin.tvhome;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.FrameLayout;
import java.io.*;
import java.net.URL;
import java.net.URLConnection;
import java.text.SimpleDateFormat;
import java.util.*;
import org.json.*;

/** The living room that adapts: the light changes through the day, with the weather and a daily briefing. */
final class Living {
    enum Mood { MORNING, DAY, EVENING, NIGHT }

    private static final long TICK_MS = 60 * 1000L;
    private static final long WEATHER_MS = 30 * 60 * 1000L;

    private final Activity activity;
    private final MovieShelf movies;
    private final NovaAi nova;
    private final TopBar topBar;
    private final View tint;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private long fetched;
    private boolean fetching, running;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            adapt();
            handler.postDelayed(this, TICK_MS);
        }
    };
    private final Runnable morningNews = () -> brief(false);

    Living(Activity activity, FrameLayout root, MovieShelf movies, NovaAi nova, TopBar topBar) {
        this.activity = activity;
        this.movies = movies;
        this.nova = nova;
        this.topBar = topBar;
        tint = new View(activity);
        tint.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        root.addView(tint, new FrameLayout.LayoutParams(-1, -1));
    }

    static Mood mood() {
        int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        return hour >= 5 && hour < 11 ? Mood.MORNING : hour >= 11 && hour < 17 ? Mood.DAY
                : hour >= 17 && hour < 22 ? Mood.EVENING : Mood.NIGHT;
    }

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("weather", Context.MODE_PRIVATE);
    }

    void start() {
        running = true;
        handler.removeCallbacks(tick);
        handler.post(tick);
        // After the welcome animation has finished.
        handler.removeCallbacks(morningNews);
        handler.postDelayed(morningNews, 7000);
    }

    void stop() {
        running = false;
        handler.removeCallbacks(tick);
        handler.removeCallbacks(morningNews);
    }

    private void adapt() {
        Mood mood = mood();
        tint.setBackgroundColor(mood == Mood.NIGHT ? 0x40140A00 : mood == Mood.EVENING ? 0x16FF8A30
                : mood == Mood.MORNING ? 0x10FFD9A0 : 0);
        movies.setMood(mood);
        topBar.setWeather(prefs(activity).getString("short", ""));
        if (!fetching && System.currentTimeMillis() - fetched > WEATHER_MS) {
            fetching = true;
            new Thread(() -> {
                String problem = update(activity);
                handler.post(() -> {
                    fetching = false;
                    // A failed try is repeated on the next tick.
                    if (problem == null) fetched = System.currentTimeMillis();
                    topBar.setWeather(prefs(activity).getString("short", ""));
                });
            }).start();
        }
    }

    /** Fetches the weather for the chosen city. Returns null, or what went wrong. Call off the main thread. */
    static synchronized String update(Context c) {
        SharedPreferences p = prefs(c);
        try {
            if (!p.contains("lat")) {
                String problem = setCity(c, "Lagos");
                if (problem != null) return problem;
            }
            JSONObject all = get("https://api.open-meteo.com/v1/forecast?latitude=" + p.getString("lat", "")
                    + "&longitude=" + p.getString("lon", "") + "&current=temperature_2m,weather_code,is_day"
                    + "&daily=temperature_2m_max,precipitation_probability_max&forecast_days=1&timezone=auto");
            JSONObject now = all.getJSONObject("current"), day = all.getJSONObject("daily");
            long degrees = Math.round(now.getDouble("temperature_2m"));
            int code = now.getInt("weather_code");
            boolean light = now.optInt("is_day", 1) == 1;
            String sign = code >= 95 ? "⛈" : code >= 51 ? "☂" : code >= 2 ? "☁" : light ? "☀" : "☾";
            String sky = code >= 95 ? "stormy" : code >= 71 && code <= 77 ? "snowing" : code >= 51 ? "rainy"
                    : code >= 45 ? "foggy" : code >= 2 ? "cloudy" : "clear";
            p.edit().putString("short", sign + " " + degrees + "°")
                    .putString("long", "It's " + degrees + " degrees and " + sky + " in " + p.getString("city", "")
                            + ", with a high of " + Math.round(day.getJSONArray("temperature_2m_max").getDouble(0))
                            + " and a " + day.getJSONArray("precipitation_probability_max").optInt(0)
                            + " percent chance of rain.")
                    .putLong("at", System.currentTimeMillis()).apply();
            return null;
        } catch (IOException | JSONException e) {
            return "I could not get the weather.";
        }
    }

    /** Looks the city up and remembers it. Returns null, or what went wrong. */
    static String setCity(Context c, String name) {
        try {
            JSONArray found = get("https://geocoding-api.open-meteo.com/v1/search?count=1&name=" + Uri.encode(name))
                    .optJSONArray("results");
            if (found == null || found.length() == 0) return "I could not find that city.";
            JSONObject city = found.getJSONObject(0);
            prefs(c).edit().clear().putString("city", city.getString("name"))
                    .putString("lat", String.valueOf(city.getDouble("latitude")))
                    .putString("lon", String.valueOf(city.getDouble("longitude"))).apply();
            return null;
        } catch (IOException | JSONException e) {
            return "I could not look that city up.";
        }
    }

    /** The forecast in words, or "" if the last one is too old to trust. */
    static String forecast(Context c) {
        SharedPreferences p = prefs(c);
        return System.currentTimeMillis() - p.getLong("at", 0) < 3 * 60 * 60 * 1000L ? p.getString("long", "") : "";
    }

    /** Once a day by itself, or whenever asked. */
    void brief(boolean asked) {
        if (!running || !Names.done(activity)) return;
        String today = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(new Date());
        AudioManager audio = (AudioManager) activity.getSystemService(Activity.AUDIO_SERVICE);
        if (!asked && (today.equals(prefs(activity).getString("briefed", "")) || audio.isMusicActive()
                || nova.isBusy() || forecast(activity).isEmpty())) {
            return;
        }
        Mood mood = mood();
        int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        String hello = mood == Mood.MORNING ? "Good morning" : hour < 17 && hour >= 11 ? "Good afternoon"
                : "Good evening";
        String words = hello + ", " + Names.user(activity) + ". "
                + (BuildConfig.PLAY ? "I'm " + Names.ai(activity) + ". " : "") + forecast(activity);
        String pick = movies.currentTitle();
        if (!pick.isEmpty()) words += " Tonight's idea: " + pick + " on Netflix.";
        if (mood != Mood.NIGHT && mood != Mood.EVENING) words = words.replace("Tonight's idea", "Today's idea");
        // Late at night it stays on screen without speaking, unless Cozy asked for it.
        nova.announce(words, asked || mood != Mood.NIGHT);
        prefs(activity).edit().putString("briefed", today).apply();
    }

    private static JSONObject get(String url) throws IOException, JSONException {
        URLConnection c = new URL(url).openConnection();
        c.setConnectTimeout(10000);
        c.setReadTimeout(10000);
        try (InputStream in = c.getInputStream()) {
            ByteArrayOutputStream all = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            for (int n; (n = in.read(buf)) > 0; ) all.write(buf, 0, n);
            return new JSONObject(all.toString("UTF-8"));
        }
    }
}
