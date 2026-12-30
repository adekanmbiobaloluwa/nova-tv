package com.gathin.tvhome;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/** "Show your build": a picture of everything Nova TV is made of. OK or Back closes it. */
final class BuildMap {
    private final Activity activity;
    private final float d;

    private BuildMap(Activity activity) {
        this.activity = activity;
        d = activity.getResources().getDisplayMetrics().density;
    }

    static Dialog show(Activity activity) {
        return new BuildMap(activity).open();
    }

    private Dialog open() {
        LinearLayout page = column();
        page.setGravity(Gravity.CENTER);
        page.setBackground(box(0, 0xFA171A33, 0xFA2A1838));
        page.addView(text(Names.ai(activity) + " TV, made for " + Names.user(activity), 24, Color.WHITE));
        row(page, 0x33FFFFFF, "iPhone", "Phone page", "Remote", "Buttons and mic", "GitHub", "Updates");
        page.addView(text("▼", 14, 0x99FFFFFF));

        LinearLayout tv = column();
        tv.setPadding(dp(10), dp(6), dp(10), dp(8));
        tv.setBackground(box(22, 0x555B48C8, 0x553A2F90));
        tv.addView(text("Nova Glass on your TCL", 15, Color.WHITE));
        row(tv, 0x6625B898, "Home screen", "Movie picks and apps", Names.ai(activity) + " AI", "Listens, replies, acts",
                "Now Playing", "Cover, song, buttons");
        row(tv, 0x6625B898, "Control Center", "Settings and updates", "Living room", "Weather, moods, briefing",
                "Personal touch", "Hello, Memoji");
        page.addView(tv, new LinearLayout.LayoutParams(dp(620), -2));

        page.addView(text("▼", 14, 0x99FFFFFF));
        row(page, 0x33FFFFFF, "Gemini", Names.ai(activity) + "'s thinking", "TMDB", "Movies and art", "Spotify", "Your music",
                "Open-Meteo", "Weather");

        page.setFocusable(true);
        Dialog dialog = new Dialog(activity, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        page.setOnClickListener(v -> dialog.dismiss());
        dialog.setContentView(page);
        dialog.show();
        page.requestFocus();
        return dialog;
    }

    /** A line of boxes, given as name and description pairs. */
    private void row(LinearLayout into, int fill, String... pairs) {
        LinearLayout line = new LinearLayout(activity);
        line.setGravity(Gravity.CENTER);
        for (int i = 0; i < pairs.length; i += 2) {
            LinearLayout one = column();
            one.setGravity(Gravity.CENTER);
            one.setBackground(box(14, fill, fill));
            one.addView(text(pairs[i], 14, Color.WHITE));
            one.addView(text(pairs[i + 1], 11, 0xCCFFFFFF));
            LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(dp(pairs.length > 6 ? 150 : 190), dp(54));
            size.setMargins(dp(5), dp(5), dp(5), dp(5));
            line.addView(one, size);
        }
        into.addView(line, new LinearLayout.LayoutParams(-1, -2));
    }

    private LinearLayout column() {
        LinearLayout c = new LinearLayout(activity);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        return c;
    }

    private TextView text(String words, int sp, int color) {
        TextView t = new TextView(activity);
        t.setText(words);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setGravity(Gravity.CENTER);
        return t;
    }

    private GradientDrawable box(int radius, int from, int to) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{from, to});
        g.setCornerRadius(dp(radius));
        return g;
    }

    private int dp(int v) {
        return Math.round(v * d);
    }
}
