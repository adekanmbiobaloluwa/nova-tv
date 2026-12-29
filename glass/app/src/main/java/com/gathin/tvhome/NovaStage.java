package com.gathin.tvhome;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** The live Nova screen: a dimmed page, colours flowing along the bottom, and the words being said. */
final class NovaStage extends FrameLayout {
    private final Glow glow;
    private final TextView heard, said;

    NovaStage(Context c) {
        super(c);
        float d = c.getResources().getDisplayMetrics().density;
        setBackgroundColor(0x99050510);
        glow = new Glow(c);
        addView(glow, new LayoutParams(-1, (int) (260 * d), Gravity.BOTTOM));
        LinearLayout words = new LinearLayout(c);
        words.setOrientation(LinearLayout.VERTICAL);
        heard = line(c, 18, 0xB3FFFFFF);
        said = line(c, 28, Color.WHITE);
        words.addView(heard);
        words.addView(said);
        LayoutParams low = new LayoutParams((int) (720 * d), -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        low.bottomMargin = (int) (110 * d);
        addView(words, low);
        setVisibility(GONE);
    }

    private static TextView line(Context c, int sp, int color) {
        TextView t = new TextView(c);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setGravity(Gravity.CENTER);
        t.setShadowLayer(8f, 0f, 2f, 0xCC000000);
        return t;
    }

    void show(String question, String answer) {
        heard.setText(question);
        said.setText(answer);
        if (getVisibility() != VISIBLE) {
            setAlpha(0f);
            setVisibility(VISIBLE);
            animate().alpha(1f).setDuration(250).start();
        }
        glow.postInvalidateOnAnimation();
    }

    void hide() {
        setVisibility(GONE);
    }

    /** How lively the colours are, 0 to 1. */
    void level(float value) {
        glow.target = Math.max(0f, Math.min(1f, value));
    }

    private static final class Glow extends View {
        private static final int[] COLORS = {0xFF3A8DFF, 0xFFB04DFF, 0xFFFF4D9D, 0xFF35E0D0, 0xFFFFA04D};
        private final Paint[] paints = new Paint[COLORS.length];
        private final Matrix matrix = new Matrix();
        float target = 0.2f;
        private float level = 0.2f;

        Glow(Context c) {
            super(c);
            for (int i = 0; i < COLORS.length; i++) {
                paints[i] = new Paint(Paint.ANTI_ALIAS_FLAG);
                paints[i].setShader(new RadialGradient(0, 0, 1, COLORS[i], COLORS[i] & 0x00FFFFFF,
                        Shader.TileMode.CLAMP));
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            level += (target - level) * 0.18f;
            float t = SystemClock.uptimeMillis() / 1000f;
            int w = getWidth(), h = getHeight();
            for (int i = 0; i < paints.length; i++) {
                float x = w * (0.1f + 0.2f * i) + (float) Math.sin(t * (0.9f + i * 0.23f) + i) * w * 0.12f;
                float rx = w * 0.2f;
                float ry = h * (0.3f + 0.55f * level + 0.1f * (float) Math.sin(t * 2.3f + i * 1.7f));
                matrix.setScale(rx, ry);
                matrix.postTranslate(x, h);
                paints[i].getShader().setLocalMatrix(matrix);
                canvas.drawRect(x - rx, h - ry, x + rx, h, paints[i]);
            }
            if (isShown()) postInvalidateOnAnimation();
        }
    }
}
