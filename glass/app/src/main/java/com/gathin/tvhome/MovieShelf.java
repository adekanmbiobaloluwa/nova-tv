package com.gathin.tvhome;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.io.*;
import java.net.URL;
import java.net.URLConnection;
import java.util.*;
import java.util.function.Consumer;
import org.json.*;

/** Nova's Netflix picks: full-screen artwork behind the dock, with glass buttons for the remote. */
final class MovieShelf {
    private static final long ROTATE_MS = 9000;
    private static final long REFRESH_MS = 12 * 3600 * 1000L;

    private final Activity activity;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Consumer<Bitmap> frostSink;
    private final ImageView art;
    private final LinearLayout panel;
    private final TextView title, why, overview, open, like, skip;
    private final List<Pick> picks = new ArrayList<>();
    private Pick shown;
    private int index, request;
    private boolean loading, running, covered;
    private long holdUntil;
    private boolean again;
    private boolean away;
    private Living.Mood mood;

    private final Runnable rotate = new Runnable() {
        @Override
        public void run() {
            // Stay on a title while its buttons are selected or the app grid is open.
            if (!panel.hasFocus() && !covered && !away && System.currentTimeMillis() > holdUntil) {
                index++;
                show();
            }
            handler.postDelayed(this, mood == Living.Mood.NIGHT ? ROTATE_MS * 2 : ROTATE_MS);
        }
    };

    private final ImageView logo;

    MovieShelf(Activity activity, FrameLayout root, int artIndex, Consumer<Bitmap> frostSink) {
        this.activity = activity;
        this.frostSink = frostSink;

        art = new ImageView(activity);
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        art.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        art.setForeground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0xC0000000, 0x60000000, 0x00000000}));
        art.setVisibility(View.GONE);
        root.addView(art, artIndex, new FrameLayout.LayoutParams(-1, -1));

        panel = new LinearLayout(activity);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setVisibility(View.INVISIBLE);
        title = text(32);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        why = text(14);
        overview = text(12);
        overview.setMaxLines(2);
        overview.setEllipsize(TextUtils.TruncateAt.END);
        overview.setAlpha(.85f);
        panel.addView(title);
        panel.addView(why);
        panel.addView(overview);
        LinearLayout buttons = new LinearLayout(activity);
        buttons.setPadding(0, dp(10), 0, 0);
        open = button("Open Netflix", v -> openNetflix());
        like = button("Like", v -> like());
        skip = button("Not for me", v -> skip());
        buttons.addView(open);
        buttons.addView(like);
        buttons.addView(skip);
        panel.addView(buttons);
        TextView credit = text(8);
        credit.setText("This product uses the TMDB API but is not endorsed or certified by TMDB. Streaming data by JustWatch.");
        credit.setAlpha(.6f);
        credit.setPadding(0, dp(6), 0, 0);
        panel.addView(credit);
        FrameLayout.LayoutParams place = new FrameLayout.LayoutParams(dp(470), -2, Gravity.BOTTOM | Gravity.START);
        place.leftMargin = dp(48);
        place.bottomMargin = (int) (activity.getResources().getDisplayMetrics().heightPixels * 0.36f);
        root.addView(panel, place);

        logo = new ImageView(activity);
        logo.setAdjustViewBounds(true);
        logo.setMaxWidth(dp(300));
        logo.setMaxHeight(dp(120));
        logo.setScaleType(ImageView.ScaleType.FIT_START);
        logo.setVisibility(View.GONE);
        FrameLayout.LayoutParams corner = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
        corner.leftMargin = dp(48);
        corner.topMargin = dp(32);
        root.addView(logo, corner);

        readCache();
    }

    /** Moves straight to the next title. */
    void next() {
        holdUntil = 0;
        index++;
        show();
    }

    /** Asks for a new set of titles. */
    void fresh() {
        // A search already running is using the old choices, so go once more after it.
        again = loading;
        refresh();
    }

    /** Steps aside while the music screen is up, and takes the glass colours back afterwards. */
    void setAway(boolean value) {
        away = value;
        logo.setTranslationX(value ? -10000f : 0f);
        if (!value) {
            shown = null;
            show();
        }
        updateVisibility();
    }

    /** Films first in the evening, series first the rest of the time; slower changes at night. */
    void setMood(Living.Mood now) {
        if (mood == now || picks.isEmpty()) return;
        mood = now;
        String first = now == Living.Mood.EVENING ? "movie" : "tv";
        picks.sort((a, b) -> Boolean.compare(!a.type.equals(first), !b.type.equals(first)));
        index = 0;
        show();
    }

    String currentTitle() {
        return shown == null ? "" : shown.title;
    }

    boolean hasFocus() {
        return panel.hasFocus();
    }

    boolean hasArt() {
        return shown != null;
    }

    void start() {
        running = true;
        handler.removeCallbacks(rotate);
        handler.postDelayed(rotate, ROTATE_MS);
        show();
        if (picks.isEmpty() || System.currentTimeMillis() - prefs().getLong("fetched", 0) > REFRESH_MS) refresh();
    }

    /** Puts Nova's suggestion on screen and leaves it there for a minute. */
    void feature(Pick p) {
        picks.removeIf(other -> other.key().equals(p.key()));
        index = Math.min(picks.size(), Math.max(0, Math.floorMod(index, picks.size() + 1)));
        picks.add(index, p);
        holdUntil = System.currentTimeMillis() + 60000;
        show();
    }

    void stop() {
        running = false;
        handler.removeCallbacks(rotate);
    }

    /** 0 = home, 1 = scrolled down into the app grid, where the movie words step aside. */
    void setCovered(float amount) {
        covered = amount > 0.05f;
        panel.setAlpha(Math.max(0f, 1f - amount * 2f));
        logo.setAlpha(panel.getAlpha());
        updateVisibility();
    }

    /** Up from the dock reaches the movie buttons; Down or Back returns. */
    boolean handleKey(KeyEvent e, boolean dockFocused, Runnable toDock) {
        int code = e.getKeyCode();
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
        if (panel.hasFocus() && (code == KeyEvent.KEYCODE_DPAD_DOWN || code == KeyEvent.KEYCODE_BACK)) {
            if (code == KeyEvent.KEYCODE_BACK ? !down : down) toDock.run();
            return true;
        }
        if (down && code == KeyEvent.KEYCODE_DPAD_UP && dockFocused && panel.getVisibility() == View.VISIBLE) {
            open.requestFocus();
            return true;
        }
        return false;
    }

    private void updateVisibility() {
        panel.setVisibility(!away && shown != null && panel.getAlpha() > 0.05f ? View.VISIBLE : View.INVISIBLE);
    }

    private void show() {
        if (picks.isEmpty()) return;
        final Pick p = picks.get(Math.floorMod(index, picks.size()));
        final int mine = ++request;
        new Thread(() -> {
            final Bitmap picture = artwork(p);
            final Bitmap frost = picture == null ? null : Frost.of(picture);
            final Bitmap mark = picture == null ? null : titleArt(p);
            handler.post(() -> {
                if (mine != request || !running || picture == null) return;
                boolean changed = shown != p;
                shown = p;
                if (changed) {
                    art.setImageBitmap(picture);
                    art.setVisibility(View.VISIBLE);
                    art.setAlpha(0.3f);
                    art.animate().alpha(1f).setDuration(700).start();
                    if (frost != null && !away) frostSink.accept(frost);
                }
                title.setText(p.title);
                logo.setImageBitmap(mark);
                logo.setVisibility(mark == null ? View.GONE : View.VISIBLE);
                title.setVisibility(mark == null ? View.VISIBLE : View.GONE);
                why.setText(p.why);
                overview.setText(p.overview);
                like.setText(liked().containsKey(p.key()) ? "Liked" : "Like");
                updateVisibility();
            });
        }).start();
    }

    private Bitmap artwork(Pick p) {
        return picture(p.backdrop, "w1280", Bitmap.Config.RGB_565);
    }

    private Bitmap titleArt(Pick p) {
        try {
            String key = "logo:" + p.key();
            String path = prefs().getString(key, null);
            if (path == null) {
                path = Tmdb.logo(p);
                prefs().edit().putString(key, path).apply();
            }
            return path.isEmpty() ? null : picture(path, "w500", Bitmap.Config.ARGB_8888);
        } catch (IOException | JSONException e) {
            return null;
        }
    }

    private Bitmap picture(String path, String size, Bitmap.Config config) {
        File file = new File(activity.getCacheDir(), path.replace("/", ""));
        try {
            if (!file.exists()) {
                File part = File.createTempFile("art", ".part", activity.getCacheDir());
                URLConnection c = new URL("https://image.tmdb.org/t/p/" + size + path).openConnection();
                c.setConnectTimeout(10000);
                c.setReadTimeout(10000);
                try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(part)) {
                    byte[] buf = new byte[8192];
                    for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
                }
                if (!part.renameTo(file)) return null;
            }
            BitmapFactory.Options light = new BitmapFactory.Options();
            light.inPreferredConfig = config;
            return BitmapFactory.decodeFile(file.getPath(), light);
        } catch (IOException | OutOfMemoryError e) {
            return null;
        }
    }

    private void refresh() {
        if (loading || BuildConfig.TMDB_TOKEN.isEmpty()) return;
        loading = true;
        final Map<String, String> likes = liked();
        final Set<String> skipped = new HashSet<>(prefs().getStringSet("skip", new HashSet<>()));
        new Thread(() -> {
            List<Pick> found = null;
            String problem = "No matching Netflix titles found yet";
            try {
                found = Tmdb.recommend(Taste.load(activity), Names.user(activity).equals("Cozy"), likes, skipped);
            } catch (Exception e) {
                problem = "Could not get movies: " + e.getMessage();
            }
            final List<Pick> result = found;
            final String message = problem;
            handler.post(() -> {
                loading = false;
                if (again) {
                    again = false;
                    handler.post(MovieShelf.this::refresh);
                }
                if (result != null && !result.isEmpty()) {
                    picks.clear();
                    picks.addAll(result);
                    saveCache();
                    prefs().edit().putLong("fetched", System.currentTimeMillis()).apply();
                    if (running) show();
                } else if (picks.isEmpty() && running) {
                    Toast.makeText(activity, message, Toast.LENGTH_LONG).show();
                }
            });
        }).start();
    }

    private void openNetflix() {
        PackageManager pm = activity.getPackageManager();
        for (String id : new String[]{"com.netflix.ninja", "com.netflix.mediaclient"}) {
            Intent intent = pm.getLeanbackLaunchIntentForPackage(id);
            if (intent != null) {
                activity.startActivity(intent);
                return;
            }
        }
        Toast.makeText(activity, "Netflix is not on this TV", Toast.LENGTH_SHORT).show();
    }

    private void like() {
        if (shown == null) return;
        Map<String, String> map = liked();
        map.put(shown.key(), shown.title);
        prefs().edit().putString("liked", new JSONObject(map).toString()).putLong("fetched", 0).apply();
        like.setText("Liked");
    }

    private void skip() {
        if (shown == null) return;
        Set<String> skipped = new HashSet<>(prefs().getStringSet("skip", new HashSet<>()));
        skipped.add(shown.key());
        prefs().edit().putStringSet("skip", skipped).apply();
        String gone = shown.key();
        picks.removeIf(p -> p.key().equals(gone));
        saveCache();
        show();
    }

    private SharedPreferences prefs() {
        return activity.getSharedPreferences("nova", Context.MODE_PRIVATE);
    }

    private Map<String, String> liked() {
        Map<String, String> map = new LinkedHashMap<>();
        try {
            JSONObject o = new JSONObject(prefs().getString("liked", "{}"));
            for (Iterator<String> i = o.keys(); i.hasNext(); ) {
                String k = i.next();
                map.put(k, o.getString(k));
            }
        } catch (JSONException ignored) {
        }
        return map;
    }

    private void saveCache() {
        JSONArray all = new JSONArray();
        try {
            for (Pick p : picks) all.put(p.toJson());
        } catch (JSONException ignored) {
        }
        prefs().edit().putString("picks", all.toString()).apply();
    }

    private void readCache() {
        try {
            JSONArray all = new JSONArray(prefs().getString("picks", "[]"));
            for (int i = 0; i < all.length(); i++) picks.add(Pick.fromJson(all.getJSONObject(i)));
        } catch (JSONException ignored) {
        }
    }

    private TextView text(int size) {
        TextView t = new TextView(activity);
        t.setTextSize(size);
        t.setTextColor(Color.WHITE);
        t.setTypeface(activity.getResources().getFont(R.font.outfit_medium));
        t.setShadowLayer(8f, 0f, 2f, 0x99000000);
        return t;
    }

    private TextView button(String label, View.OnClickListener action) {
        TextView b = text(13);
        b.setText(label);
        b.setPadding(dp(18), dp(8), dp(18), dp(8));
        b.setFocusable(true);
        b.setOnClickListener(action);
        b.setBackground(pill(false));
        b.setOnFocusChangeListener((v, on) -> {
            b.setBackground(pill(on));
            b.setTextColor(on ? 0xFF111111 : Color.WHITE);
            b.setShadowLayer(on ? 0f : 8f, 0f, 2f, 0x99000000);
            b.animate().scaleX(on ? 1.08f : 1f).scaleY(on ? 1.08f : 1f).setDuration(180).start();
        });
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
        p.rightMargin = dp(10);
        b.setLayoutParams(p);
        return b;
    }

    private GradientDrawable pill(boolean focused) {
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(22));
        g.setColor(focused ? Color.WHITE : 0x33FFFFFF);
        if (!focused) g.setStroke(dp(1), 0x99FFFFFF);
        return g;
    }

    private int dp(int v) {
        return Math.round(v * activity.getResources().getDisplayMetrics().density);
    }
}
