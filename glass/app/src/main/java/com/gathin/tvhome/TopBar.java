package com.gathin.tvhome;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.media.tv.TvInputInfo;
import android.media.tv.TvInputManager;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextClock;
import android.widget.TextView;
import java.util.function.Consumer;

/** Top right: the Nova orb, then the time and profile picture that open Control Center. */
final class TopBar {
    interface Actions {
        void talk();
        void input(String id);
        void wifi();
        void bluetooth();
        void settings();
        void screensaver();
        void homeOptions();
    }

    private final Activity activity;
    private final Actions actions;
    private final float d;
    private final LinearLayout bar;
    private final View orb, profile;

    TopBar(Activity activity, FrameLayout root, Actions actions) {
        this.activity = activity;
        this.actions = actions;
        d = activity.getResources().getDisplayMetrics().density;

        bar = new LinearLayout(activity);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setClipChildren(false);

        TextView nova = new TextView(activity);
        nova.setContentDescription("Talk to Nova");
        focusable(nova, round(20, GradientDrawable.Orientation.TL_BR, 0xFF3A8DFF, 0xFFB04DFF, 0xFFFF4D9D));
        nova.setOnClickListener(v -> actions.talk());
        LinearLayout.LayoutParams orbSize = new LinearLayout.LayoutParams(dp(40), dp(40));
        orbSize.rightMargin = dp(14);
        bar.addView(nova, orbSize);
        orb = nova;

        LinearLayout pill = new LinearLayout(activity);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setPadding(dp(16), dp(4), dp(4), dp(4));
        pill.setContentDescription("Control Center");
        focusable(pill, round(24, GradientDrawable.Orientation.LEFT_RIGHT, 0x40FFFFFF, 0x26FFFFFF));
        TextClock clock = new TextClock(activity);
        clock.setFormat12Hour("h:mm");
        clock.setFormat24Hour("HH:mm");
        clock.setTextColor(Color.WHITE);
        clock.setTextSize(18);
        pill.addView(clock);
        TextView face = new TextView(activity);
        face.setText("C");
        face.setGravity(Gravity.CENTER);
        face.setTextColor(Color.WHITE);
        face.setTextSize(16);
        face.setBackground(round(18, GradientDrawable.Orientation.TOP_BOTTOM, 0xFFFFB45A, 0xFFE8508A));
        LinearLayout.LayoutParams faceSize = new LinearLayout.LayoutParams(dp(36), dp(36));
        faceSize.leftMargin = dp(12);
        pill.addView(face, faceSize);
        pill.setOnClickListener(v -> controlCenter());
        bar.addView(pill);
        profile = pill;

        FrameLayout.LayoutParams place = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
        place.topMargin = dp(24);
        place.rightMargin = dp(48);
        root.addView(bar, place);
    }

    View home() {
        return profile;
    }

    boolean hasFocus() {
        return bar.hasFocus();
    }

    /** Left and right move between the orb and the profile. */
    void step(boolean right) {
        (right ? profile : orb).requestFocus();
    }

    private void controlCenter() {
        Dialog dialog = new Dialog(activity, android.R.style.Theme_Translucent_NoTitleBar);
        LinearLayout panel = new LinearLayout(activity);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(18), dp(18), dp(18), dp(18));
        panel.setBackground(round(30, GradientDrawable.Orientation.TL_BR, 0xF0323A5C, 0xF0181A2E));
        TextView heading = new TextView(activity);
        heading.setText("Cozy");
        heading.setTextColor(Color.WHITE);
        heading.setTextSize(20);
        heading.setPadding(dp(8), 0, 0, dp(10));
        panel.addView(heading);

        GridLayout grid = new GridLayout(activity);
        grid.setColumnCount(2);
        tile(grid, dialog, "Talk to Nova", v -> actions.talk());
        tile(grid, dialog, "Wi-Fi", v -> actions.wifi());
        tile(grid, dialog, "Bluetooth", v -> actions.bluetooth());
        tile(grid, dialog, "Settings", v -> actions.settings());
        tile(grid, dialog, "Screensaver", v -> actions.screensaver());
        tile(grid, dialog, "Home options", v -> actions.homeOptions());
        inputs(id -> tileInput(grid, dialog, id));
        panel.addView(grid);

        ScrollView scroll = new ScrollView(activity);
        scroll.addView(panel);
        FrameLayout holder = new FrameLayout(activity);
        FrameLayout.LayoutParams side = new FrameLayout.LayoutParams(dp(336), -2, Gravity.TOP | Gravity.END);
        side.setMargins(0, dp(20), dp(32), dp(20));
        holder.addView(scroll, side);
        dialog.setContentView(holder);
        Window window = dialog.getWindow();
        window.setBackgroundDrawable(new ColorDrawable(0x66000000));
        window.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
        dialog.show();
        grid.getChildAt(0).requestFocus();
    }

    private void inputs(Consumer<TvInputInfo> each) {
        TvInputManager tv = (TvInputManager) activity.getSystemService(Activity.TV_INPUT_SERVICE);
        if (tv == null) return;
        for (TvInputInfo info : tv.getTvInputList()) {
            if (info.isPassthroughInput() && !info.isHidden(activity)) each.accept(info);
        }
    }

    private void tileInput(GridLayout grid, Dialog dialog, TvInputInfo info) {
        tile(grid, dialog, String.valueOf(info.loadLabel(activity)), v -> actions.input(info.getId()));
    }

    private void tile(GridLayout grid, Dialog dialog, String label, View.OnClickListener then) {
        TextView t = new TextView(activity);
        t.setText(label);
        t.setTextColor(Color.WHITE);
        t.setTextSize(14);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(8), dp(8), dp(8), dp(8));
        focusable(t, round(20, GradientDrawable.Orientation.TOP_BOTTOM, 0x38FFFFFF, 0x1FFFFFFF));
        t.setOnClickListener(v -> {
            dialog.dismiss();
            then.onClick(v);
        });
        GridLayout.LayoutParams cell = new GridLayout.LayoutParams();
        cell.width = dp(138);
        cell.height = dp(70);
        cell.setMargins(dp(6), dp(6), dp(6), dp(6));
        grid.addView(t, cell);
    }

    private void focusable(View v, GradientDrawable look) {
        v.setFocusable(true);
        v.setClickable(true);
        v.setBackground(look);
        v.setOnFocusChangeListener((view, has) -> {
            look.setStroke(has ? dp(3) : 0, Color.WHITE);
            view.animate().scaleX(has ? 1.08f : 1f).scaleY(has ? 1.08f : 1f).setDuration(150).start();
        });
    }

    private GradientDrawable round(int radius, GradientDrawable.Orientation way, int... colors) {
        GradientDrawable g = new GradientDrawable(way, colors);
        g.setCornerRadius(dp(radius));
        return g;
    }

    private int dp(int v) {
        return Math.round(v * d);
    }
}
