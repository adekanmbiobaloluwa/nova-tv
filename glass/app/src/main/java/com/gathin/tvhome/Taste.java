package com.gathin.tvhome;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.view.Gravity;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.io.InputStream;
import java.net.URL;
import java.net.URLConnection;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.*;

/** The second setup step: pick the films and series you like from a wall of posters. */
final class Taste {
    private final Activity activity;
    private final float d;
    /** Chosen titles by "type:id", each as type, id, name. */
    private final Map<String, String[]> chosen = new LinkedHashMap<>();
    private final Set<String> shown = new HashSet<>();
    private final ExecutorService web = Executors.newFixedThreadPool(3);
    private GridLayout wall;
    private TextView status;
    private Dialog dialog;

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("taste", Context.MODE_PRIVATE);
    }

    static boolean done(Context c) {
        return prefs(c).contains("list");
    }

    /** The chosen titles, each as type, id, name. */
    static List<String[]> load(Context c) {
        List<String[]> list = new ArrayList<>();
        try {
            JSONArray all = new JSONArray(prefs(c).getString("list", "[]"));
            for (int i = 0; i < all.length(); i++) {
                JSONArray one = all.getJSONArray(i);
                list.add(new String[]{one.getString(0), one.getString(1), one.getString(2)});
            }
        } catch (JSONException ignored) {
            // A damaged list is the same as no list.
        }
        return list;
    }

    private Taste(Activity activity) {
        this.activity = activity;
        d = activity.getResources().getDisplayMetrics().density;
    }

    /** {@code after} runs once the screen closes. Done and Back both keep what is selected. */
    static void ask(Activity activity, Runnable after) {
        new Taste(activity).open(after);
    }

    private void open(Runnable after) {
        for (String[] t : load(activity)) chosen.put(t[0] + ":" + t[1], t);
        LinearLayout page = new LinearLayout(activity);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setGravity(Gravity.CENTER_HORIZONTAL);
        page.setPadding(0, dp(20), 0, 0);
        page.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF1B2A5E, 0xFF3B1F5C, 0xFF0B0B18}));
        TextView heading = new TextView(activity);
        heading.setText("What do you like to watch?");
        heading.setTextSize(24);
        heading.setTextColor(Color.WHITE);
        page.addView(heading);
        status = new TextView(activity);
        status.setText("Loading posters...");
        status.setTextColor(0xCCFFFFFF);
        page.addView(status);

        LinearLayout tools = new LinearLayout(activity);
        tools.setGravity(Gravity.CENTER);
        tools.setPadding(0, dp(8), 0, dp(8));
        EditText search = new EditText(activity);
        search.setHint("Not here? Type a title");
        search.setSingleLine(true);
        search.setInputType(InputType.TYPE_CLASS_TEXT);
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        search.setTextColor(Color.WHITE);
        search.setHintTextColor(0x99FFFFFF);
        search.setOnEditorActionListener((v, action, event) -> {
            String words = search.getText().toString().trim();
            if (!words.isEmpty()) find(words);
            return false;
        });
        tools.addView(search, new LinearLayout.LayoutParams(dp(300), -2));
        TextView done = new TextView(activity);
        done.setText("Done");
        done.setTextColor(Color.WHITE);
        done.setTextSize(16);
        done.setPadding(dp(32), dp(8), dp(32), dp(8));
        done.setFocusable(true);
        done.setClickable(true);
        GradientDrawable pill = new GradientDrawable();
        pill.setCornerRadius(dp(22));
        pill.setColor(0x33FFFFFF);
        done.setBackground(pill);
        done.setOnFocusChangeListener((v, on) -> {
            pill.setColor(on ? Color.WHITE : 0x33FFFFFF);
            done.setTextColor(on ? 0xFF111111 : Color.WHITE);
        });
        done.setOnClickListener(v -> dialog.dismiss());
        LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(-2, -2);
        gap.leftMargin = dp(20);
        tools.addView(done, gap);
        page.addView(tools);

        wall = new GridLayout(activity);
        wall.setColumnCount(6);
        wall.setClipChildren(false);
        wall.setPadding(dp(8), dp(8), dp(8), dp(24));
        ScrollView scroll = new ScrollView(activity);
        LinearLayout middle = new LinearLayout(activity);
        middle.setGravity(Gravity.CENTER_HORIZONTAL);
        middle.addView(wall);
        scroll.addView(middle);
        page.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        dialog = new Dialog(activity, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        dialog.setOnDismissListener(closed -> {
            JSONArray all = new JSONArray();
            for (String[] t : chosen.values()) all.put(new JSONArray().put(t[0]).put(t[1]).put(t[2]));
            prefs(activity).edit().putString("list", all.toString()).apply();
            web.shutdownNow();
            after.run();
        });
        dialog.setContentView(page);
        dialog.show();
        done.requestFocus();
        fill();
    }

    private void fill() {
        web.execute(() -> {
            try {
                List<Pick> films = Tmdb.popular("movie"), series = Tmdb.popular("tv");
                activity.runOnUiThread(() -> {
                    for (int i = 0; i < 12; i++) {
                        if (i < series.size()) add(series.get(i), -1);
                        if (i < films.size()) add(films.get(i), -1);
                    }
                    count();
                });
            } catch (Exception e) {
                activity.runOnUiThread(() -> status.setText("Could not load posters. Press Done to skip for now."));
            }
        });
    }

    /** A typed title goes to the front of the wall, already selected. */
    private void find(String words) {
        web.execute(() -> {
            Pick found = null;
            try {
                found = Tmdb.search(words);
            } catch (Exception ignored) {
                // Reported below as not found.
            }
            final Pick p = found;
            activity.runOnUiThread(() -> {
                if (p == null) {
                    Toast.makeText(activity, "I could not find that title", Toast.LENGTH_SHORT).show();
                    return;
                }
                chosen.put(p.key(), new String[]{p.type, String.valueOf(p.id), p.title});
                if (!shown.contains(p.key())) add(p, 0);
                else for (int i = 0; i < wall.getChildCount(); i++) {
                    if (p.key().equals(wall.getChildAt(i).getTag())) mark((FrameLayout) wall.getChildAt(i), true);
                }
                count();
                Toast.makeText(activity, "Added " + p.title, Toast.LENGTH_SHORT).show();
            });
        });
    }

    private void add(Pick p, int at) {
        if (!shown.add(p.key()) || web.isShutdown()) return;
        FrameLayout card = new FrameLayout(activity);
        card.setTag(p.key());
        card.setFocusable(true);
        card.setClickable(true);
        card.setContentDescription(p.title);
        card.setPadding(dp(3), dp(3), dp(3), dp(3));
        TextView name = new TextView(activity);
        name.setText(p.title);
        name.setTextColor(Color.WHITE);
        name.setGravity(Gravity.CENTER);
        card.addView(name);
        ImageView poster = new ImageView(activity);
        poster.setScaleType(ImageView.ScaleType.CENTER_CROP);
        card.addView(poster);
        TextView tick = new TextView(activity);
        tick.setText("✓");
        tick.setTextColor(Color.WHITE);
        tick.setTextSize(16);
        tick.setGravity(Gravity.CENTER);
        GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        dot.setColor(0xFF2F8CFF);
        tick.setBackground(dot);
        FrameLayout.LayoutParams corner = new FrameLayout.LayoutParams(dp(28), dp(28), Gravity.TOP | Gravity.END);
        card.addView(tick, corner);
        mark(card, chosen.containsKey(p.key()));
        card.setOnFocusChangeListener((v, on) -> {
            mark(card, chosen.containsKey(p.key()));
            v.animate().scaleX(on ? 1.1f : 1f).scaleY(on ? 1.1f : 1f).setDuration(150).start();
        });
        card.setOnClickListener(v -> {
            if (chosen.remove(p.key()) == null) chosen.put(p.key(), new String[]{p.type, String.valueOf(p.id), p.title});
            mark(card, chosen.containsKey(p.key()));
            count();
        });
        GridLayout.LayoutParams cell = new GridLayout.LayoutParams();
        cell.width = dp(112);
        cell.height = dp(166);
        cell.setMargins(dp(7), dp(7), dp(7), dp(7));
        wall.addView(card, at, cell);
        if (p.poster.isEmpty()) return;
        web.execute(() -> {
            try {
                URLConnection c = new URL("https://image.tmdb.org/t/p/w185" + p.poster).openConnection();
                c.setConnectTimeout(10000);
                c.setReadTimeout(10000);
                BitmapFactory.Options light = new BitmapFactory.Options();
                light.inPreferredConfig = Bitmap.Config.RGB_565;
                try (InputStream in = c.getInputStream()) {
                    Bitmap picture = BitmapFactory.decodeStream(in, null, light);
                    activity.runOnUiThread(() -> poster.setImageBitmap(picture));
                }
            } catch (Exception ignored) {
                // The title stays readable behind the missing poster.
            }
        });
    }

    private void mark(FrameLayout card, boolean selected) {
        GradientDrawable frame = new GradientDrawable();
        frame.setColor(0x33FFFFFF);
        frame.setCornerRadius(dp(10));
        if (card.isFocused()) frame.setStroke(dp(3), Color.WHITE);
        else if (selected) frame.setStroke(dp(3), 0xFF2F8CFF);
        card.setBackground(frame);
        card.getChildAt(2).setVisibility(selected ? ImageView.VISIBLE : ImageView.GONE);
    }

    private void count() {
        status.setText("Select a few, then press Done.  Chosen: " + chosen.size()
                + "   •   TMDB data, not endorsed or certified by TMDB");
    }

    private int dp(int v) {
        return Math.round(v * d);
    }
}
