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
import java.util.*;

public class MainActivity extends Activity {
  private static final String[] MOODS = {"morning", "day", "evening", "night"};
  private static final String[] TITLES = {"Movie One", "Movie Two", "Movie Three"};

  private final Handler handler = new Handler(Looper.getMainLooper());
  private SceneView sceneView;
  private View dim;
  private TextView greeting, title, subtitle;
  private LinearLayout shelf;
  private int scene;
  private int chosenMood = -1; // -1 follows the clock

  private final Runnable rotate = new Runnable() {
    @Override public void run() {
      scene = (scene + 1) % TITLES.length;
      sceneView.show(scene);
      applyMood();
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

    LinearLayout hero = new LinearLayout(this);
    hero.setOrientation(LinearLayout.VERTICAL);
    hero.setGravity(Gravity.CENTER_VERTICAL);
    greeting = text("", 18, false);
    title = text("", 52, true);
    subtitle = text("", 17, false);
    hero.addView(greeting);
    hero.addView(title);
    hero.addView(subtitle);
    page.addView(hero, new LinearLayout.LayoutParams(-1, 0, 1));

    HorizontalScrollView scroller = new HorizontalScrollView(this);
    scroller.setHorizontalScrollBarEnabled(false);
    scroller.setBackground(glass(28, 1));
    scroller.setClipToPadding(false);
    scroller.setPadding(dp(12), 0, dp(12), 0);
    shelf = new LinearLayout(this);
    shelf.setPadding(dp(8), dp(16), dp(8), dp(8));
    shelf.setClipChildren(false);
    scroller.addView(shelf);
    LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-2, -2);
    sp.gravity = Gravity.CENTER_HORIZONTAL;
    page.addView(scroller, sp);

    setContentView(root);
  }

  @Override protected void onResume() {
    super.onResume();
    loadApps(); // picks up newly installed apps
    applyMood();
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
    title.setText(night ? "Rest well" : TITLES[scene]);
    subtitle.setText(night ? "Nova is here if you need me." : "Sample scene. Real movie picks come next.");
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
    label.setVisibility(View.INVISIBLE);

    art.setOnFocusChangeListener((v, on) -> {
      v.animate().scaleX(on ? 1.12f : 1f).scaleY(on ? 1.12f : 1f).setDuration(150).start();
      v.setElevation(on ? dp(12) : 0);
      v.setForeground(on ? outline(12) : null);
      label.setVisibility(on ? View.VISIBLE : View.INVISIBLE);
    });
    art.setOnClickListener(v -> {
      Intent open = pm.getLeanbackLaunchIntentForPackage(app.activityInfo.packageName);
      if (open != null) startActivity(open);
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
