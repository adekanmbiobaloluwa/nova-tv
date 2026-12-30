package com.gathin.tvhome;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.Toast;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.*;
import org.json.*;

/** Nova: answers questions from the phone page, opens apps and suggests something to watch. */
final class NovaAi {
    private static final int PORT = 8765;
    private static final String[] MODELS = {"gemini-4-hydrogen", "gemini-3.8-flash", "gemini-3.5-flash-lite"};

    private final Activity activity;
    private final MovieShelf movies;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Deque<JSONObject> history = new ArrayDeque<>();
    private final String code;
    private volatile boolean inFront;
    private android.app.Dialog buildMap;

    private final NovaStage stage;
    private final NovaVoice voice;
    private final Runnable hideStage = this::dismiss;

    NovaAi(Activity activity, FrameLayout root, MovieShelf movies) {
        this.activity = activity;
        this.movies = movies;
        float d = activity.getResources().getDisplayMetrics().density;

        stage = new NovaStage(activity);
        root.addView(stage, new FrameLayout.LayoutParams(-1, -1));
        voice = new NovaVoice(activity, stage, this::heard);

        SharedPreferences prefs = activity.getSharedPreferences("nova", Context.MODE_PRIVATE);
        String saved = prefs.getString("code", null);
        if (saved == null) {
            saved = String.format(Locale.ROOT, "%06d", new SecureRandom().nextInt(1000000));
            prefs.edit().putString("code", saved).apply();
        }
        code = saved;
        if (BuildConfig.PLAY) return; // no phone page in the Play Store edition
        try {
            Spotify account = new Spotify(activity);
            RemoteServer.aiName = Names.ai(activity);
            new RemoteServer(code, new RemoteServer.Asker() {
                @Override
                public String ask(String question) {
                    return NovaAi.this.ask(question);
                }

                @Override
                public String key(String key) {
                    return saveKey(key);
                }

                @Override
                public String city(String city) {
                    if (city.isEmpty() || city.length() > 60) return "Type a city name.";
                    String problem = Living.setCity(activity, city);
                    if (problem == null) problem = Living.update(activity);
                    return problem != null ? problem
                            : Living.forecast(activity) + " The TV will show it within a minute.";
                }

                @Override
                public String avatar(byte[] picture) {
                    return Avatar.save(activity, picture);
                }

                @Override
                public String spotify(Map<String, String> form) {
                    return form.containsKey("address") ? account.finish(form.get("address"))
                            : account.start(form.getOrDefault("client", "").trim());
                }
            }).start(PORT);
        } catch (IOException e) {
            Toast.makeText(activity, Names.ai(activity) + "'s phone page could not start", Toast.LENGTH_LONG).show();
        }
    }

    /** Cozy pressed the Nova button. */
    void talk() {
        if (BuildConfig.PLAY) {
            dismiss();
            return;
        }
        handler.removeCallbacks(hideStage);
        voice.listen();
    }

    /** Words from the TV's microphone. */
    void heard(String question) {
        stage.show(question, "Thinking...");
        stage.level(0.45f);
        new Thread(() -> ask(question)).start();
    }

    /** Keeps the live screen on top of anything added after it. */
    void raise() {
        stage.bringToFront();
    }

    /** Listening or talking. */
    boolean isBusy() {
        return isOpen() || voice.isSpeaking();
    }

    boolean isOpen() {
        return stage.getVisibility() == View.VISIBLE;
    }

    void dismiss() {
        handler.removeCallbacks(hideStage);
        voice.stopListening();
        voice.quiet();
        stage.hide();
    }

    void start() {
        inFront = true;
    }

    void stop() {
        inFront = false;
        if (buildMap != null) buildMap.dismiss();
        voice.stopListening();
        stage.hide(); // the voice keeps talking while an app Nova opened comes up
    }

    private static String localAddress() {
        try {
            for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!n.isUp() || n.isLoopback() || !(n.getName().startsWith("wlan") || n.getName().startsWith("eth"))) {
                    continue;
                }
                for (InetAddress a : Collections.list(n.getInetAddresses())) {
                    if (a instanceof Inet4Address && a.isSiteLocalAddress()) return a.getHostAddress();
                }
            }
        } catch (SocketException ignored) {
        }
        return null;
    }

    private Map<String, String> apps() {
        PackageManager pm = activity.getPackageManager();
        Map<String, String> map = new LinkedHashMap<>();
        Intent query = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER);
        for (ResolveInfo r : pm.queryIntentActivities(query, 0)) {
            map.put(r.activityInfo.packageName, r.loadLabel(pm).toString());
        }
        return map;
    }

    /** Says something on the live screen without being asked a question. */
    void announce(String words, boolean aloud) {
        if (!inFront) return;
        stage.show("", words);
        stage.level(0.6f);
        if (aloud) voice.say(words);
        handler.removeCallbacks(hideStage);
        handler.postDelayed(hideStage, 3000 + words.length() * 80L);
    }

    private String likes() {
        StringBuilder names = new StringBuilder();
        for (String[] t : Taste.load(activity)) names.append(names.length() == 0 ? "" : ", ").append(t[2]);
        return names.length() == 0 ? "" : "They like " + names + ". ";
    }

    private String aiKey() {
        return activity.getSharedPreferences("nova", Context.MODE_PRIVATE).getString("gemini", "");
    }

    /** Keeps the key only if the AI service accepts it. */
    private String saveKey(String key) {
        if (!key.matches("[\\w.\\-]{20,200}")) return "That does not look like a key.";
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(
                    "https://generativelanguage.googleapis.com/v1beta/models").openConnection();
            c.setConnectTimeout(10000);
            c.setReadTimeout(10000);
            c.setRequestProperty("x-goog-api-key", key);
            int status = c.getResponseCode();
            c.disconnect();
            if (status != 200) return "Google did not accept that key (" + status + ").";
        } catch (IOException e) {
            return "The TV could not check the key. Is it online?";
        }
        activity.getSharedPreferences("nova", Context.MODE_PRIVATE).edit().putString("gemini", key).apply();
        return "Saved. " + Names.ai(activity) + " is ready.";
    }

    /** What to type on the phone, shown in Control Center. */
    String phoneInfo() {
        String ip = localAddress();
        return ip == null ? "Connect the TV to Wi-Fi to use your phone"
                : "On your phone:  http://" + ip + ":" + PORT + "\nCode  " + code;
    }

    /** Called on a server thread; one question at a time. */
    private synchronized String ask(String question) {
        if (aiKey().isEmpty()) return "I need my AI key. Open AI key on this page and paste it.";
        if (!inFront) return "Open Nova Glass on the TV first, then ask me again.";
        handler.post(() -> {
            handler.removeCallbacks(hideStage);
            stage.show(question, "Thinking...");
            stage.level(0.45f);
        });
        String answer;
        try {
            Map<String, String> apps = apps();
            JSONObject plan = think(question, apps);
            answer = plan.optString("reply", "Sorry, I have no answer.");
            String action = plan.optString("action");
            if (action.equals("open_app")) {
                String id = plan.optString("app");
                Intent open = activity.getPackageManager().getLeanbackLaunchIntentForPackage(id);
                if (apps.containsKey(id) && open != null) handler.postDelayed(() -> activity.startActivity(open), 3000);
                else answer = "I could not find that app on your TV.";
            } else if (action.equals("play_music") || action.equals("music_control")) {
                answer = music(action, plan, answer);
            } else if (action.equals("show_build")) {
                handler.post(() -> {
                    if (inFront) buildMap = BuildMap.show(activity);
                });
            } else if (action.equals("recommend")) {
                answer = suggest(plan, answer);
            }
            remember("user", question);
            remember("model", answer);
        } catch (Exception e) {
            answer = e.getMessage() != null && e.getMessage().contains("429")
                    ? "I have reached my free limit for now. Try again later."
                    : "Something went wrong: " + e.getMessage();
        }
        final String shown = answer;
        handler.post(() -> {
            if (!inFront) return;
            stage.show(question, shown);
            stage.level(0.7f);
            voice.say(shown);
            handler.removeCallbacks(hideStage);
            handler.postDelayed(hideStage, 3000 + shown.length() * 80L);
        });
        return answer;
    }

    private String music(String action, JSONObject plan, String reply) {
        Spotify spotify = new Spotify(activity);
        if (!spotify.connected()) return "Connect Spotify on your phone page first.";
        try {
            if (action.equals("music_control")) {
                String command = plan.optString("command");
                if (command.equals("pause")) spotify.pause();
                else if (command.equals("next")) spotify.next();
                else if (command.equals("previous")) spotify.previous();
                else spotify.play();
                return reply;
            }
            String kind = plan.optString("kind");
            if (!kind.equals("artist") && !kind.equals("playlist")) kind = "track";
            String[] found = spotify.find(plan.optString("query"), kind);
            if (found == null) return "I could not find that on Spotify.";
            String device = spotify.device();
            if (device == null) {
                // Spotify has to be running before it can be told to play.
                Intent open = activity.getPackageManager()
                        .getLeanbackLaunchIntentForPackage("com.spotify.tv.android");
                if (open == null) return "Spotify is not on this TV.";
                handler.post(() -> activity.startActivity(open));
                for (int tries = 0; device == null && tries < 8; tries++) {
                    Thread.sleep(1500);
                    device = spotify.device();
                }
                if (device == null) return "Spotify is open now. Ask me again in a moment.";
            }
            spotify.start(found[0], device);
            return "Playing " + found[1] + ".";
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return "I was interrupted. Ask me again.";
        } catch (IOException | JSONException e) {
            return "Spotify could not do that: " + e.getMessage();
        }
    }

    /** Shows the first of the AI's ideas that is really listed on Netflix here. */
    private String suggest(JSONObject plan, String reply) throws IOException, JSONException {
        JSONArray ideas = plan.optJSONArray("titles");
        for (int i = 0; ideas != null && i < ideas.length() && i < 6; i++) {
            JSONObject idea = ideas.getJSONObject(i);
            String type = idea.optString("type").equals("tv") ? "tv" : "movie";
            Pick p = Tmdb.lookup(type, idea.optString("title"), Names.ai(activity) + " suggests this for you");
            if (p != null && movies != null) {
                handler.post(() -> movies.feature(p));
                return reply + " Try \"" + p.title + "\". It is on your TV screen now.";
            }
        }
        return "I could not confirm any of my ideas on Netflix here. Try asking another way.";
    }

    private void remember(String role, String text) throws JSONException {
        history.add(turn(role, text));
        while (history.size() > 8) history.removeFirst();
    }

    private static JSONObject turn(String role, String text) throws JSONException {
        return new JSONObject().put("role", role)
                .put("parts", new JSONArray().put(new JSONObject().put("text", text)));
    }

    private JSONObject think(String question, Map<String, String> apps) throws IOException, JSONException {
        String rules = "You are " + Names.ai(activity) + ", the friendly assistant built into " + Names.user(activity)
                + "'s TV. Keep replies under 40 words. " + likes() + "The time is "
                + new Date() + ". Weather now: " + Living.forecast(activity) + " Answer with one JSON object: {\"reply\": string, \"action\": \"none\" | "
                + "\"open_app\" | \"recommend\" | \"play_music\" | \"music_control\" | \"show_build\", \"app\": package name from the list, "
                + "\"query\": what to search Spotify for, \"kind\": \"track\" | \"artist\" | \"playlist\", "
                + "\"command\": \"pause\" | \"resume\" | \"next\" | \"previous\", "
                + "\"titles\": [{\"title\": exact title, \"type\": \"movie\" | \"tv\"}]}. "
                + "Use show_build when asked to draw or show your build or how you are made. "
                + "Use play_music to play a song, artist or mood (a mood is a playlist), and music_control to "
                + "pause, resume or skip. Use open_app to open an app. Use recommend when asked for something to watch, with 6 different "
                + "titles; keep the reply short and do not name a title in it. You can only do these actions; say so "
                + "for anything else. Installed apps (package: name): " + apps;
        JSONArray contents = new JSONArray();
        for (JSONObject past : history) contents.put(past);
        contents.put(turn("user", question));
        String body = new JSONObject()
                .put("systemInstruction", new JSONObject().put("parts",
                        new JSONArray().put(new JSONObject().put("text", rules))))
                .put("contents", contents)
                .put("generationConfig", new JSONObject().put("responseMimeType", "application/json"))
                .toString();
        IOException last = null;
        for (String model : MODELS) {
            try {
                return generate(model, body);
            } catch (IOException e) {
                last = e; // busy or out of free quota: try the lighter model
            }
        }
        throw last;
    }

    private JSONObject generate(String model, String body) throws IOException, JSONException {
        HttpURLConnection c = (HttpURLConnection) new URL(
                "https://generativelanguage.googleapis.com/v1beta/models/" + model + ":generateContent")
                .openConnection();
        c.setConnectTimeout(10000);
        c.setReadTimeout(30000);
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "application/json");
        c.setRequestProperty("x-goog-api-key", aiKey());
        try {
            try (OutputStream out = c.getOutputStream()) {
                out.write(body.getBytes(StandardCharsets.UTF_8));
            }
            int status = c.getResponseCode();
            if (status != 200) throw new IOException("the AI service answered " + status);
            ByteArrayOutputStream all = new ByteArrayOutputStream();
            try (InputStream in = c.getInputStream()) {
                byte[] buf = new byte[8192];
                for (int n; (n = in.read(buf)) > 0; ) all.write(buf, 0, n);
            }
            JSONArray parts = new JSONObject(all.toString("UTF-8")).getJSONArray("candidates")
                    .getJSONObject(0).getJSONObject("content").getJSONArray("parts");
            StringBuilder text = new StringBuilder();
            for (int i = 0; i < parts.length(); i++) text.append(parts.getJSONObject(i).optString("text"));
            return new JSONObject(text.toString().trim());
        } finally {
            c.disconnect();
        }
    }
}
