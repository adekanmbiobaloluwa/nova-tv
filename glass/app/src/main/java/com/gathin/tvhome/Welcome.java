package com.gathin.tvhome;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;
import java.util.Calendar;

/** "Hello, Cozy", written across slow colours, then fading into Home. */
final class Welcome extends View {
    private static final long LENGTH_MS = 4200;
    private static final long AWAY_MS = 30 * 60 * 1000L;
    private static final int[] COLORS = {0xFF3A5BFF, 0xFFB04DFF, 0xFFFF4D9D, 0xFF1FB8C8};

    private static boolean greeted;
    private static long leftAt;

    private final Paint[] blobs = new Paint[COLORS.length];
    private final Paint hello = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix matrix = new Matrix();
    private final String greeting;
    private ValueAnimator clock;
    private float ms;

    /** Remembers when Home went out of sight. */
    static void leaving() {
        leftAt = SystemClock.elapsedRealtime();
    }

    /** True once on a fresh start, and again after a long time away. */
    static boolean due() {
        boolean due = !greeted || leftAt > 0 && SystemClock.elapsedRealtime() - leftAt > AWAY_MS;
        greeted = true;
        leftAt = 0;
        return due;
    }

    Welcome(Context c) {
        super(c);
        for (int i = 0; i < COLORS.length; i++) {
            blobs[i] = new Paint(Paint.ANTI_ALIAS_FLAG);
            blobs[i].setShader(new RadialGradient(0, 0, 1, COLORS[i], COLORS[i] & 0x00FFFFFF, Shader.TileMode.CLAMP));
        }
        hello.setColor(Color.WHITE);
        hello.setTextAlign(Paint.Align.CENTER);
        hello.setTypeface(Typeface.create("cursive", Typeface.BOLD));
        line.setColor(Color.WHITE);
        line.setTextAlign(Paint.Align.CENTER);
        line.setTypeface(c.getResources().getFont(R.font.outfit_light));
        int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        greeting = hour < 5 ? "Good night" : hour < 12 ? "Good morning" : hour < 17 ? "Good afternoon"
                : "Good evening";
    }

    void play(FrameLayout root) {
        root.addView(this, new FrameLayout.LayoutParams(-1, -1));
        clock = ValueAnimator.ofFloat(0, LENGTH_MS);
        clock.setDuration(LENGTH_MS);
        clock.setInterpolator(new LinearInterpolator());
        clock.addUpdateListener(a -> {
            ms = (float) a.getAnimatedValue();
            setAlpha(Math.min(1f, (LENGTH_MS - ms) / 700f));
            invalidate();
        });
        clock.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                remove();
            }
        });
        clock.start();
    }

    boolean isUp() {
        return getParent() != null;
    }

    void skip() {
        if (clock != null) clock.cancel();
        remove();
    }

    private void remove() {
        if (getParent() != null) ((ViewGroup) getParent()).removeView(this);
    }

    private static float ease(float t) {
        t = Math.max(0f, Math.min(1f, t));
        return t * t * (3f - 2f * t);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth(), h = getHeight();
        canvas.drawColor(0xFF0B0B1A);
        float t = ms / 1000f;
        float radius = w * 0.45f;
        for (int i = 0; i < blobs.length; i++) {
            float x = w * (0.2f + 0.2f * i) + (float) Math.sin(t * 0.8f + i * 1.9f) * w * 0.14f;
            float y = h * 0.5f + (float) Math.cos(t * 0.7f + i * 2.4f) * h * 0.34f;
            matrix.setScale(radius, radius);
            matrix.postTranslate(x, y);
            blobs[i].getShader().setLocalMatrix(matrix);
            blobs[i].setAlpha(170);
            canvas.drawCircle(x, y, radius, blobs[i]);
        }
        // The greeting appears from left to right, as if it were being written.
        hello.setTextSize(h * 0.2f);
        String words = "Hello, " + Names.user(getContext());
        // A long name shrinks to stay on screen.
        hello.setTextSize(Math.min(h * 0.2f, h * 0.2f * w * 0.86f / hello.measureText(words)));
        float wide = hello.measureText(words);
        float edge = (w - wide) / 2f - h * 0.03f + (wide + h * 0.06f) * ease((ms - 250f) / 1800f);
        canvas.save();
        canvas.clipRect(0, 0, edge, h);
        canvas.drawText(words, w / 2f, h * 0.53f, hello);
        canvas.restore();
        line.setTextSize(h * 0.042f);
        line.setAlpha((int) (220 * ease((ms - 1900f) / 700f)));
        canvas.drawText(greeting, w / 2f, h * 0.66f, line);
    }
}
