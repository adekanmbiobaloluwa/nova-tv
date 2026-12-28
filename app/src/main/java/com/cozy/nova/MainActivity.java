package com.cozy.nova;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import java.io.*;
import java.net.URL;
import java.util.*;
import org.json.*;

public class MainActivity extends Activity {
  private static final String[] MOODS = {"morning", "day", "evening", "night"};
  private static final String[] TITLES = {"Movie One", "Movie Two", "Movie Three"};

  private final Handler handler = new Handler(Looper.getMainLooper());
  private SceneView sceneView;
  private View dim;
  private TextView greeting, title, subtitle;
  private LinearLayout shelf;
  private HorizontalScrollView scroller;
  private LinearLayout hero;
  private int lastTile;
  private int scene;
  private int chosenMood = -1; // -1 follows the clock
  private final List<Pick> picks = new ArrayList<>();
  private LinearLayout actions;
  private TextView likeButton;
  private String status = "Sample scene";
  private Pick shown;
  private int request;
  private boolean loading;

  private final Runnable rotate = new Runnable() {
    @Override public void run() {
      // Stay on the same title while its buttons are selected.
      if (!actions.hasFocus()) next();
      handler.postDelayed(this, 7000);
    }
  };

  @Override protected void onCreate(Bundle b) {
    super.onCreate(b);
    FrameLayout root = new FrameLayout(this);
    sceneView = new SceneView(this);
    root.addView(sceneView);
    dim = new View(this);
    dim.setBackgroundColor(0xD9020308);
    root.addView(dim);

    LinearLayout page = new LinearLayout(this);
    page.setOrientation(LinearLayout.VERTICAL);
    page.setPadding(dp(48), dp(28), dp(48), dp(24));
    page.setClipChildren(false);
    page.setClipToPadding(false);
    root.addView(page);

    LinearLayout top = new LinearLayout(this);
    top.setGravity(Gravity.CENTER_VERTICAL);
    final TextView logo = text("NOVA", 18, true);
    logo.setLetterSpacing(.3f);
    logo.setPadding(dp(14), dp(6), dp(14), dp(6));
    logo.setFocusable(true);
    logo.setOnFocusChangeListener((v, on) -> v.setBackground(on ? glass(20, 3) : null));
    logo.setOnClickListener(v -> {
      int now = chosenMood >= 0 ? chosenMood : clockMood();
      chosenMood = (now + 1) % MOODS.length;
      applyMood();
    });
    top.addView(logo);
    top.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
    TextClock clock = new TextClock(this);
    clock.setTextSize(20);
    clock.setTextColor(Color.WHITE);
    top.addView(clock);
    page.addView(top);

    hero = new LinearLayout(this);
    hero.setOrientation(LinearLayout.VERTICAL);
    hero.setGravity(Gravity.CENTER_VERTICAL);
    greeting = text("", 18, false);
    title = text("", 52, true);
    subtitle = text("", 17, false);
    hero.addView(greeting);
    hero.addView(title);
    hero.addView(subtitle);
    title.setSingleLine(true);
    title.setEllipsize(android.text.TextUtils.TruncateAt.END);
    title.setTextSize(40);
    subtitle.setMaxLines(3);
    subtitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
    subtitle.setLayoutParams(new LinearLayout.LayoutParams(dp(480), -2));
    actions = new LinearLayout(this);
    actions.setPadding(0, dp(12), 0, 0);
    actions.addView(button("Open Netflix", v -> openNetflix()));
    likeButton = button("Like", v -> like());
    actions.addView(likeButton);
    actions.addView(button("Not for me", v -> dislike()));
    hero.addView(actions);
    page.addView(hero, new LinearLayout.LayoutParams(-1, 0, 1));

    // The glass panel clips the row, so tiles can never spill past its rounded edge.
    FrameLayout panel = new FrameLayout(this);
    panel.setBackground(glass(28, 1));
    panel.setClipToOutline(true);
    panel.setPadding(dp(14), 0, dp(14), 0);
    scroller = new HorizontalScrollView(this);
    scroller.setHorizontalScrollBarEnabled(false);
    scroller.setOverScrollMode(View.OVER_SCROLL_NEVER);
    shelf = new LinearLayout(this);
    shelf.setPadding(dp(6), dp(18), dp(6), dp(8));
    shelf.setClipChildren(false);
    shelf.setClipToPadding(false);
    scroller.addView(shelf);
    panel.addView(scroller, new FrameLayout.LayoutParams(-2, -2));
    LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-2, -2);
    sp.gravity = Gravity.CENTER_HORIZONTAL;
    page.addView(panel, sp);

    TextView credit = text("This product uses the TMDB API but is not endorsed or certified by TMDB. "
        + "Streaming data by JustWatch.", 9, false);
    credit.setAlpha(.6f);
    credit.setGravity(Gravity.CENTER);
    credit.setPadding(0, dp(8), 0, 0);
    page.addView(credit);

    setContentView(root);
    readCache();
    if (System.currentTimeMillis() - prefs().getLong("fetched", 0) > 12 * 3600 * 1000L || picks.isEmpty()) refresh();
  }

  @Override protected void onResume() {
    super.onResume();
    loadApps(); // picks up newly installed apps
    showCurrent();
    handler.postDelayed(rotate, 7000);
  }

  @Override protected void onPause() {
    handler.removeCallbacks(rotate);
    super.onPause();
  }

  private int clockMood() {
    int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
    if (h >= 5 && h < 11) return 0;
    if (h >= 11 && h < 17) return 1;
    if (h >= 17 && h < 22) return 2;
    return 3;
  }

  private void applyMood() {
    int mood = chosenMood >= 0 ? chosenMood : clockMood();
    boolean night = mood == 3;
    dim.setVisibility(night ? View.VISIBLE : View.GONE);
    String[] hello = {"Good morning, Cozy", "Hi, Cozy", "Movie time, Cozy?", "Good night, Cozy"};
    greeting.setText(hello[mood]);
    title.setText(night ? "Rest well" : shown != null ? shown.title : TITLES[scene % TITLES.length]);
    subtitle.setText(night ? "Nova is here if you need me."
        : shown != null ? shown.why + "\n" + shown.overview : status);
    actions.setVisibility(night || shown == null ? View.GONE : View.VISIBLE);
    likeButton.setText(shown != null && liked().containsKey(shown.key()) ? "Liked" : "Like");
  }

  private void next() {
    scene++;
    showCurrent();
  }

  /** Shows the current pick once its artwork has arrived, or a sample scene if there are none. */
  private void showCurrent() {
    final int mine = ++request;
    if (picks.isEmpty()) {
      shown = null;
      sceneView.show(scene % TITLES.length);
      applyMood();
      return;
    }
    final Pick p = picks.get(scene % picks.size());
    applyMood();
    new Thread(() -> {
      final android.graphics.Bitmap art = artwork(p);
      handler.post(() -> {
        if (mine != request || isDestroyed()) return;
        if (art == null) return; // offline: keep what is on screen
        boolean changed = shown != p;
        shown = p;
        sceneView.show(art);
        applyMood();
        if (changed) {
          for (int i = 0; i < 3; i++) { // greeting, title, description
            View line = hero.getChildAt(i);
            line.animate().cancel();
            line.setAlpha(0f);
            line.setTranslationX(-dp(20));
            line.animate().alpha(1f).translationX(0f).setStartDelay(i * 70L).setDuration(400).start();
          }
        }
      });
    }).start();
  }

  private android.graphics.Bitmap artwork(Pick p) {
    File file = new File(getCacheDir(), p.backdrop.replace("/", ""));
    try {
      if (!file.exists()) {
        File part = File.createTempFile("art", ".part", getCacheDir());
        java.net.URLConnection c = new URL("https://image.tmdb.org/t/p/w1280" + p.backdrop).openConnection();
        c.setConnectTimeout(10000);
        c.setReadTimeout(10000);
        try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(part)) {
          byte[] buf = new byte[8192];
          for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
        }
        if (!part.renameTo(file)) return null;
      }
      android.graphics.BitmapFactory.Options light = new android.graphics.BitmapFactory.Options();
      light.inPreferredConfig = android.graphics.Bitmap.Config.RGB_565; // half the memory
      return android.graphics.BitmapFactory.decodeFile(file.getPath(), light);
    } catch (IOException e) {
      return null;
    }
  }

  private android.content.SharedPreferences prefs() {
    return getSharedPreferences("nova", MODE_PRIVATE);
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

  private void like() {
    if (shown == null) return;
    Map<String, String> map = liked();
    map.put(shown.key(), shown.title);
    prefs().edit().putString("liked", new JSONObject(map).toString()).putLong("fetched", 0).apply();
    likeButton.setText("Liked");
  }

  private void dislike() {
    if (shown == null) return;
    Set<String> skip = new HashSet<>(prefs().getStringSet("skip", new HashSet<>()));
    skip.add(shown.key());
    prefs().edit().putStringSet("skip", skip).apply();
    String gone = shown.key();
    picks.removeIf(p -> p.key().equals(gone));
    saveCache();
    showCurrent();
  }

  private void openNetflix() {
    PackageManager pm = getPackageManager();
    for (String id : new String[] {"com.netflix.ninja", "com.netflix.mediaclient"}) {
      Intent open = pm.getLeanbackLaunchIntentForPackage(id);
      if (open != null) {
        startActivity(open);
        return;
      }
    }
    Toast.makeText(this, "Netflix is not on this TV", Toast.LENGTH_SHORT).show();
  }

  private void refresh() {
    if (loading) return;
    if (BuildConfig.TMDB_TOKEN.isEmpty()) {
      status = "The movie database key is missing.";
      return;
    }
    loading = true;
    status = "Finding movies for you...";
    final Map<String, String> likes = liked();
    final Set<String> skip = new HashSet<>(prefs().getStringSet("skip", new HashSet<>()));
    new Thread(() -> {
      List<Pick> found = null;
      String problem = "No matching Netflix titles found yet.";
      try {
        found = Tmdb.recommend(likes, skip);
      } catch (Exception e) {
        problem = "Could not get movies: " + e.getMessage();
      }
      final List<Pick> result = found;
      final String message = problem;
      handler.post(() -> {
        loading = false;
        status = message;
        if (result != null && !result.isEmpty()) {
          picks.clear();
          picks.addAll(result);
          saveCache();
          prefs().edit().putLong("fetched", System.currentTimeMillis()).apply();
        }
        if (!isDestroyed()) showCurrent();
      });
    }).start();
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

  private TextView button(String label, View.OnClickListener action) {
    TextView b = text(label, 14, true);
    b.setPadding(dp(20), dp(10), dp(20), dp(10));
    b.setBackground(glass(24, 1));
    b.setFocusable(true);
    b.setOnClickListener(action);
    b.setOnFocusChangeListener((v, on) -> {
      b.setTextColor(on ? 0xFF111111 : Color.WHITE);
      if (on) {
        GradientDrawable white = new GradientDrawable();
        white.setColor(Color.WHITE);
        white.setCornerRadius(dp(24));
        b.setBackground(white);
      } else {
        b.setBackground(glass(24, 1));
      }
    });
    LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
    p.rightMargin = dp(12);
    b.setLayoutParams(p);
    return b;
  }

  private void loadApps() {
    int keep = 0;
    for (int i = 0; i < shelf.getChildCount(); i++) if (shelf.getChildAt(i).hasFocus()) keep = i;
    shelf.removeAllViews();
    PackageManager pm = getPackageManager();
    Intent query = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER);
    List<ResolveInfo> apps = new ArrayList<>(pm.queryIntentActivities(query, 0));
    // Netflix first, then everything else by name.
    apps.sort(Comparator
        .comparing((ResolveInfo r) -> !r.activityInfo.packageName.startsWith("com.netflix"))
        .thenComparing(r -> r.loadLabel(pm).toString(), String.CASE_INSENSITIVE_ORDER));
    for (ResolveInfo app : apps) {
      if (!app.activityInfo.packageName.equals(getPackageName())) shelf.addView(tile(pm, app));
    }
    // Tiles rise into place one after another.
    for (int i = 0; i < shelf.getChildCount(); i++) {
      View t = shelf.getChildAt(i);
      t.setAlpha(0f);
      t.setTranslationY(dp(14));
      t.animate().alpha(1f).translationY(0f).setStartDelay(Math.min(i, 8) * 45L).setDuration(350)
          .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
    }
    if (shelf.getChildCount() > 0) {
      shelf.getChildAt(Math.min(keep, shelf.getChildCount() - 1)).requestFocus();
    }
  }

  private View tile(PackageManager pm, ResolveInfo app) {
    String name = app.loadLabel(pm).toString();
    LinearLayout column = new LinearLayout(this);
    column.setOrientation(LinearLayout.VERTICAL);
    column.setGravity(Gravity.CENTER_HORIZONTAL);
    column.setPadding(dp(8), 0, dp(8), 0);
    column.setClipChildren(false);

    ImageView art = new ImageView(this);
    Drawable banner = app.activityInfo.loadBanner(pm);
    art.setImageDrawable(banner != null ? banner : app.loadIcon(pm));
    art.setScaleType(banner != null ? ImageView.ScaleType.CENTER_CROP : ImageView.ScaleType.FIT_CENTER);
    if (banner == null) art.setPadding(dp(14), dp(14), dp(14), dp(14));
    art.setBackground(glass(12, 0));
    art.setClipToOutline(true);
    art.setFocusable(true);
    art.setContentDescription(name);

    TextView label = text(name, 12, false);
    label.setSingleLine(true);
    label.setGravity(Gravity.CENTER);
    label.setPadding(0, dp(8), 0, 0);
    label.setAlpha(0f);

    art.setOnFocusChangeListener((v, on) -> {
      v.animate().cancel();
      if (on) {
        int index = shelf.indexOfChild(column);
        float from = index > lastTile ? -18f : index < lastTile ? 18f : 0f; // tilt from the side you came from
        lastTile = index;
        v.setCameraDistance(dp(1200));
        v.setRotationY(from);
        scroller.post(() -> scroller.smoothScrollTo(
            column.getLeft() + shelf.getPaddingLeft() - (scroller.getWidth() - column.getWidth()) / 2, 0));
      }
      v.animate().scaleX(on ? 1.14f : 1f).scaleY(on ? 1.14f : 1f).translationY(on ? -dp(4) : 0)
          .rotationY(0f).setDuration(on ? 320 : 200)
          .setInterpolator(on ? new android.view.animation.OvershootInterpolator(2f)
              : new android.view.animation.DecelerateInterpolator())
          .start();
      v.setElevation(on ? dp(14) : 0);
      v.setForeground(on ? outline(12) : null);
      label.animate().alpha(on ? 1f : 0f).setDuration(200).start();
    });
    art.setOnClickListener(v -> {
      Intent open = pm.getLeanbackLaunchIntentForPackage(app.activityInfo.packageName);
      if (open == null) return;
      // Press in, spring out, then the app grows from its tile.
      v.animate().scaleX(1f).scaleY(1f).setDuration(90).withEndAction(() -> {
        v.animate().scaleX(1.14f).scaleY(1.14f).setDuration(120).start();
        startActivity(open, android.app.ActivityOptions
            .makeScaleUpAnimation(v, 0, 0, v.getWidth(), v.getHeight()).toBundle());
      }).start();
    });
    column.addView(art, new LinearLayout.LayoutParams(dp(128), dp(72)));
    column.addView(label, new LinearLayout.LayoutParams(dp(128), -2));
    return column;
  }

  private TextView text(String s, int size, boolean bold) {
    TextView t = new TextView(this);
    t.setText(s);
    t.setTextSize(size);
    t.setTextColor(Color.WHITE);
    if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    return t;
  }

  /** Frosted-glass look without real blur, which would be heavy on this TV. */
  private GradientDrawable glass(int radius, int border) {
    GradientDrawable g = new GradientDrawable(
        GradientDrawable.Orientation.TL_BR, new int[] {0x55FFFFFF, 0x1FFFFFFF});
    g.setCornerRadius(dp(radius));
    if (border > 0) g.setStroke(dp(1), 0x66FFFFFF);
    return g;
  }

  private GradientDrawable outline(int radius) {
    GradientDrawable g = new GradientDrawable();
    g.setCornerRadius(dp(radius));
    g.setStroke(dp(3), Color.WHITE);
    return g;
  }

  private int dp(int v) {
    return Math.round(v * getResources().getDisplayMetrics().density);
  }
}
