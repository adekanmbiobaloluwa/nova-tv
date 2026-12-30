package com.gathin.tvhome;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/** First-run setup: who is watching, what they call their AI, and their city. Kept on the TV. */
final class Names {
    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("names", Context.MODE_PRIVATE);
    }

    static boolean done(Context c) {
        return prefs(c).contains("user");
    }

    static String user(Context c) {
        return prefs(c).getString("user", "Cozy");
    }

    static String ai(Context c) {
        return prefs(c).getString("ai", "Nova");
    }

    /** Names go into web pages and the AI's instructions, so markup and quotes are dropped. */
    static String clean(String typed, String fallback) {
        String name = typed.replaceAll("[<>&\"'\\\\\\p{Cntrl}]", "").trim();
        return name.isEmpty() ? fallback : name;
    }

    /** The setup screen. {@code after} runs once the names are saved; Back keeps the ones shown. */
    static void ask(Activity a, Runnable after) {
        float d = a.getResources().getDisplayMetrics().density;
        Dialog dialog = new Dialog(a, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        LinearLayout page = new LinearLayout(a);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setGravity(Gravity.CENTER_HORIZONTAL);
        page.setPadding(0, (int) (40 * d), 0, 0);
        page.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF1B2A5E, 0xFF3B1F5C, 0xFF0B0B18}));
        page.addView(label(a, "Welcome. Let's make this TV yours.", 28));
        page.addView(label(a, "What should the welcome screen call you?", 15));
        EditText user = field(a, d, user(a), EditorInfo.IME_ACTION_NEXT);
        page.addView(user, new LinearLayout.LayoutParams((int) (360 * d), -2));
        page.addView(label(a, "What would you like to call your AI?", 15));
        EditText ai = field(a, d, ai(a), EditorInfo.IME_ACTION_NEXT);
        page.addView(ai, new LinearLayout.LayoutParams((int) (360 * d), -2));

        page.addView(label(a, "Which city are you in? (for the weather)", 15));
        String had = Living.prefs(a).getString("city", "");
        EditText city = field(a, d, had.isEmpty() ? "Lagos" : had, EditorInfo.IME_ACTION_DONE);
        city.setFilters(new InputFilter[]{new InputFilter.LengthFilter(60)});
        page.addView(city, new LinearLayout.LayoutParams((int) (360 * d), -2));

        TextView go = label(a, "Continue", 17);
        go.setPadding((int) (48 * d), (int) (10 * d), (int) (48 * d), (int) (10 * d));
        go.setFocusable(true);
        go.setClickable(true);
        GradientDrawable pill = new GradientDrawable();
        pill.setCornerRadius(24 * d);
        pill.setColor(0x33FFFFFF);
        go.setBackground(pill);
        go.setOnFocusChangeListener((v, on) -> {
            pill.setColor(on ? Color.WHITE : 0x33FFFFFF);
            go.setTextColor(on ? 0xFF111111 : Color.WHITE);
        });
        go.setOnClickListener(v -> dialog.dismiss());
        LinearLayout.LayoutParams below = new LinearLayout.LayoutParams(-2, -2);
        below.topMargin = (int) (24 * d);
        page.addView(go, below);

        dialog.setOnDismissListener(closed -> {
            prefs(a).edit().putString("user", clean(user.getText().toString(), "Friend"))
                    .putString("ai", clean(ai.getText().toString(), "Nova")).apply();
            saveCity(a, city.getText().toString().trim());
            after.run();
        });
        ScrollView scroll = new ScrollView(a);
        scroll.setFillViewport(true);
        scroll.addView(page);
        dialog.setContentView(scroll);
        dialog.show();
        user.requestFocus();
    }

    /** Looks the city up in the background; the weather follows within a minute. */
    private static void saveCity(Activity a, String city) {
        if (city.isEmpty() || city.equalsIgnoreCase(Living.prefs(a).getString("city", ""))) return;
        new Thread(() -> {
            String problem = Living.setCity(a, city);
            if (problem == null) problem = Living.update(a);
            if (problem == null) return;
            String words = problem;
            a.runOnUiThread(() -> Toast.makeText(a, words, Toast.LENGTH_LONG).show());
        }).start();
    }

    private static TextView label(Context c, String words, int sp) {
        TextView t = new TextView(c);
        t.setText(words);
        t.setTextSize(sp);
        t.setTextColor(Color.WHITE);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, sp > 20 ? 0 : 36, 0, 12);
        return t;
    }

    private static EditText field(Context c, float d, String value, int action) {
        EditText e = new EditText(c);
        e.setText(value);
        e.setSelectAllOnFocus(true);
        e.setSingleLine(true);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        e.setImeOptions(action);
        e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(16)});
        e.setTextColor(Color.WHITE);
        e.setGravity(Gravity.CENTER);
        return e;
    }
}
