package com.gathin.tvhome;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Bitmap;
import java.util.List;
import java.util.ArrayList;
import android.widget.Toast;
import android.widget.ImageView;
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
import android.widget.TextClock;
import android.widget.TextView;
import java.util.function.Consumer;

/** The time and profile picture at the top right, which open Control Center. */
final class TopBar {
    interface Actions {
        void talk();
        void input(String id);
        void wifi();
        void bluetooth();
        void settings();
        void screensaver();
        void homeOptions();
        void nextPick();
        void freshPicks();
        void update();
        void briefing();
        void names();
        String phoneInfo();
    }

    private final Activity activity;
    private final Actions actions;
    private final float d;
    private final LinearLayout pill;
    private final TextView weather;

    TopBar(Activity activity, FrameLayout root, Actions actions) {
        this.activity = activity;
        this.actions = actions;
        d = activity.getResources().getDisplayMetrics().density;

        pill = new LinearLayout(activity);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setPadding(dp(12), dp(3), dp(3), dp(3));
        pill.setContentDescription(BuildConfig.PLAY ? "Control Center" : "Control Center. Hold OK to talk to " + Names.ai(activity) + ".");
        GradientDrawable look = round(18, GradientDrawable.Orientation.LEFT_RIGHT, 0xB3E6ECF4, 0xB3E6ECF4);
        focusable(pill, look);
        weather = new TextView(activity);
        weather.setTextColor(0xFF1E222B);
        weather.setTextSize(14);
        weather.setPadding(0, 0, dp(10), 0);
        weather.setVisibility(View.GONE);
        pill.addView(weather);
        TextClock clock = clock(0xFF1E222B);
        pill.addView(clock);
        View mine = face(28);
        pill.addView(mine, sized(28, 28, 8));
        // A new picture from the phone swaps in straight away.
        Avatar.changed = () -> pill.post(() -> {
            pill.removeViewAt(pill.getChildCount() - 1);
            pill.addView(face(28), sized(28, 28, 8));
        });
        pill.setOnClickListener(v -> controlCenter());
        if (!BuildConfig.PLAY) pill.setOnLongClickListener(v -> {
            actions.talk();
            return true;
        });

        FrameLayout.LayoutParams place = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
        place.topMargin = dp(24);
        place.rightMargin = dp(32);
        root.addView(pill, place);
    }

    void setWeather(String text) {
        weather.setText(text);
        weather.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);
    }

    View home() {
        return pill;
    }

    boolean hasFocus() {
        return pill.hasFocus();
    }

    private TextClock clock(int color) {
        TextClock clock = new TextClock(activity);
        clock.setFormat12Hour("h:mm");
        clock.setFormat24Hour("HH:mm");
        clock.setTextColor(color);
        clock.setTextSize(14);
        return clock;
    }

    private View face(int size) {
        Bitmap picture = Avatar.load(activity);
        if (picture != null) {
            ImageView image = new ImageView(activity);
            image.setImageBitmap(picture);
            image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            image.setBackground(round(size / 2, GradientDrawable.Orientation.TOP_BOTTOM, 0xFFDDE6FF, 0xFFB9C4F0));
            image.setClipToOutline(true);
            return image;
        }
        TextView face = new TextView(activity);
        face.setText(Names.user(activity).substring(0, Names.user(activity).offsetByCodePoints(0, 1)));
        face.setGravity(Gravity.CENTER);
        face.setTextColor(Color.WHITE);
        face.setTextSize(13);
        face.setBackground(round(size / 2, GradientDrawable.Orientation.TOP_BOTTOM, 0xFFFFB45A, 0xFFE8508A));
        return face;
    }

    private LinearLayout.LayoutParams sized(int w, int h, int left) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(w), dp(h));
        p.leftMargin = dp(left);
        return p;
    }

    /** The pop-up under the time: a status strip, then tiles of three sizes. */
    private void controlCenter() {
        Dialog dialog = new Dialog(activity, android.R.style.Theme_Translucent_NoTitleBar);
        LinearLayout column = new LinearLayout(activity);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setGravity(Gravity.END);
        column.setClipChildren(false);

        LinearLayout strip = new LinearLayout(activity);
        strip.setGravity(Gravity.CENTER_VERTICAL);
        strip.setPadding(dp(14), dp(3), dp(3), dp(3));
        strip.setBackground(round(18, GradientDrawable.Orientation.TOP_BOTTOM, 0xEB353B4A, 0xEB2A2F3D));
        strip.addView(clock(Color.WHITE));
        strip.addView(mark(R.drawable.ic_wifi), sized(16, 16, 14));
        strip.addView(mark(R.drawable.ic_bluetooth), sized(16, 16, 10));
        strip.addView(face(28), sized(28, 28, 14));
        column.addView(strip, new LinearLayout.LayoutParams(-2, -2));

        GridLayout grid = new GridLayout(activity);
        grid.setColumnCount(4);
        grid.setClipChildren(false);
        grid.setPadding(dp(8), dp(8), dp(8), dp(8));
        grid.setBackground(round(24, GradientDrawable.Orientation.TL_BR, 0xEB353B4A, 0xEB1D212D));
        controls(grid, dialog);
        LinearLayout.LayoutParams under = new LinearLayout.LayoutParams(-2, -2);
        under.topMargin = dp(8);
        column.addView(grid, under);

        TextView phone = new TextView(activity);
        phone.setText((BuildConfig.PLAY ? "" : actions.phoneInfo() + "\n") + "Weather: Open-Meteo.com   Movies: TMDB\n"
                + "This product uses the TMDB API but is not\nendorsed or certified by TMDB.");
        phone.setTextColor(Color.WHITE);
        phone.setTextSize(12);
        phone.setPadding(dp(16), dp(10), dp(16), dp(10));
        phone.setBackground(round(18, GradientDrawable.Orientation.TOP_BOTTOM, 0xEB353B4A, 0xEB2A2F3D));
        LinearLayout.LayoutParams below = new LinearLayout.LayoutParams(-2, -2);
        below.topMargin = dp(8);
        column.addView(phone, below);

        FrameLayout holder = new FrameLayout(activity);
        holder.setClipChildren(false);
        FrameLayout.LayoutParams side = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
        side.setMargins(0, dp(24), dp(32), 0);
        holder.addView(column, side);
        dialog.setContentView(holder);
        Window window = dialog.getWindow();
        window.setBackgroundDrawable(new ColorDrawable(0x26000000));
        window.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
        // The open panel has its own strip, so the small pill steps out of the way until it closes.
        pill.setVisibility(View.INVISIBLE);
        dialog.setOnDismissListener(closed -> {
            pill.setVisibility(View.VISIBLE);
            pill.requestFocus();
        });
        dialog.show();
        grid.getChildAt(0).requestFocus();
    }

    private void controls(GridLayout grid, Dialog dialog) {
        tile(grid, dialog, R.drawable.ic_moon, "Screensaver", 0, 0, 2, 2, v -> actions.screensaver());
        tile(grid, dialog, R.drawable.ic_wifi, "Wi-Fi", 0, 2, 1, 2, v -> actions.wifi());
        tile(grid, dialog, R.drawable.ic_bluetooth, "Bluetooth", 1, 2, 1, 2, v -> actions.bluetooth());
        if (!BuildConfig.PLAY) {
            tile(grid, dialog, R.drawable.ic_spark, "Talk to " + Names.ai(activity), 2, 0, 1, 2, v -> actions.talk());
        }
        View inputs = tile(grid, dialog, R.drawable.ic_input, "Inputs", 2, BuildConfig.PLAY ? 0 : 2, 1,
                BuildConfig.PLAY ? 4 : 2, null);
        inputs.setOnClickListener(v -> showInputs(grid, dialog));
        tile(grid, dialog, R.drawable.ic_settings, "Settings", 3, 0, 1, 1, v -> actions.settings());
        tile(grid, dialog, R.drawable.ic_home_settings, "Home options", 3, 1, 1, 1, v -> actions.homeOptions());
        tile(grid, dialog, R.drawable.ic_next, "Next movie", 3, 2, 1, 1, v -> actions.nextPick());
        tile(grid, dialog, R.drawable.ic_refresh, "New picks", 3, 3, 1, 1, v -> actions.freshPicks());
        tile(grid, dialog, R.drawable.ic_spark, "Briefing", 4, 0, 1, BuildConfig.PLAY ? 4 : 2, v -> actions.briefing());
        if (!BuildConfig.PLAY) tile(grid, dialog, R.drawable.ic_refresh, "Update", 4, 2, 1, 2, v -> actions.update());
        tile(grid, dialog, R.drawable.ic_home_settings, "Setup: names and tastes", 5, 0, 1, 4, v -> actions.names());
    }

    private void showInputs(GridLayout grid, Dialog dialog) {
        List<TvInputInfo> found = new ArrayList<>();
        inputs(found::add);
        if (found.isEmpty()) {
            Toast.makeText(activity, "No inputs found", Toast.LENGTH_SHORT).show();
            return;
        }
        grid.removeAllViews();
        for (int i = 0; i < found.size(); i++) {
            TvInputInfo info = found.get(i);
            tile(grid, dialog, R.drawable.ic_input, String.valueOf(info.loadLabel(activity)), i, 0, 1, 4,
                    v -> actions.input(info.getId()));
        }
        grid.getChildAt(0).requestFocus();
    }

    private ImageView mark(int icon) {
        ImageView image = new ImageView(activity);
        image.setImageResource(icon);
        return image;
    }

    private void inputs(Consumer<TvInputInfo> each) {
        TvInputManager tv = (TvInputManager) activity.getSystemService(Activity.TV_INPUT_SERVICE);
        if (tv == null) return;
        for (TvInputInfo info : tv.getTvInputList()) {
            if (info.isPassthroughInput() && !info.isHidden(activity)) each.accept(info);
        }
    }

    /** Big tiles stack icon over name, wide ones put them side by side, small ones show the icon only. */
    private View tile(GridLayout grid, Dialog dialog, int icon, String label, int row, int col, int rows,
            int cols, View.OnClickListener then) {
        boolean big = rows == 2, small = cols == 1;
        LinearLayout t = new LinearLayout(activity);
        t.setOrientation(big ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        t.setGravity(big || small ? Gravity.CENTER : Gravity.CENTER_VERTICAL);
        t.setPadding(big || small ? 0 : dp(12), 0, big || small ? 0 : dp(8), 0);
        t.setContentDescription(label);
        int size = big ? 44 : 22;
        t.addView(mark(icon), sized(size, size, 0));
        if (!small) {
            TextView name = new TextView(activity);
            name.setText(label);
            name.setTextColor(Color.WHITE);
            name.setTextSize(12);
            name.setMaxLines(2);
            if (big) name.setGravity(Gravity.CENTER_HORIZONTAL);
            name.setPadding(big ? 0 : dp(8), big ? dp(8) : 0, 0, 0);
            t.addView(name, new LinearLayout.LayoutParams(big ? -1 : -2, -2));
        }
        focusable(t, round(16, GradientDrawable.Orientation.TOP_BOTTOM, 0x2EFFFFFF, 0x1CFFFFFF));
        if (then != null) {
            t.setOnClickListener(v -> {
                dialog.dismiss();
                then.onClick(v);
            });
        }
        GridLayout.LayoutParams cell = new GridLayout.LayoutParams(GridLayout.spec(row, rows), GridLayout.spec(col, cols));
        cell.width = dp(60 * cols + 6 * (cols - 1));
        cell.height = dp(56 * rows + 6 * (rows - 1));
        cell.setMargins(dp(3), dp(3), dp(3), dp(3));
        grid.addView(t, cell);
        return t;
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
