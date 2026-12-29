package com.gathin.tvhome;

import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.View;
import android.widget.ImageView;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * The clock screensaver's scene (layout dream_clock): the thin clock and date on black over a slow ambient
 * glow. Every minute the clock drifts to a new spot and the glow shifts colour, so nothing burns in.
 * Shared by ClockDream (the system screensaver) and ClockActivity (Home left idle).
 */
final class ClockScene {

    private static final long MOVE_MS = 60_000L;
    /** Deep, low-brightness glow colours; the glow is drawn at partial alpha on black. */
    private static final int[] PALETTE = {0xFF2B5CFF, 0xFF00A39A, 0xFF8A3FFC, 0xFFE0661B, 0xFFD6336C};

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Random random = new Random();
    private final View content;
    private final ImageView ambient;
    /** clock_wallpaper: Home's pictures and its saved place in them; null keeps the glow. */
    private List<File> pictures;
    private SharedPreferences rotation;
    private long interval;
    private String order;
    private Bitmap.Config bitmapConfig;
    private int dim;
    private String shown = "";
    private boolean decoding;
    private boolean running;
    private final GradientDrawable glow;
    private int colorIndex;
    private int glowColor;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            moveClock();
            if (pictures == null) shiftGlow(); else updatePicture();
            handler.postDelayed(this, MOVE_MS);
        }
    };

    /** root is the inflated dream_clock layout. */
    ClockScene(View root) {
        content = root.findViewById(R.id.dreamContent);
        ambient = root.findViewById(R.id.dreamAmbient);
        glow = new GradientDrawable();
        glow.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        ambient.setBackground(glow);
        ambient.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) ->
                glow.setGradientRadius((r - l) * 0.55f));
        colorIndex = random.nextInt(PALETTE.length);
        setGlow(PALETTE[colorIndex]);
    }

    /**
     * clock_wallpaper: the picture Home is showing goes behind the clock, darkened by clock_wallpaper_dim. Both read and
     * write the same saved place, so the rotation carries on here and Home comes back to the picture that was up.
     */
    void useHomeWallpaper(Context context) {
        Config cfg;
        try {
            cfg = Config.load(context);
        } catch (RuntimeException e) {
            return;   // the glow
        }
        if (!cfg.clockWallpaper || !cfg.wallpaperEnabled || cfg.wallpapers.isEmpty()) return;
        pictures = new ArrayList<>(cfg.wallpapers);
        rotation = context.getSharedPreferences("wallpaper_rotation", Context.MODE_PRIVATE);
        interval = cfg.wallpaperRotationMinutes * 60_000L;
        order = cfg.wallpaperOrder;
        bitmapConfig = cfg.wallpaperTrueColor ? Bitmap.Config.ARGB_8888 : Bitmap.Config.RGB_565;
        dim = (cfg.clockWallpaperDim * 255 / 100) << 24;
        ambient.setAlpha(0f);   // black until the picture fades in, rather than a flash of the glow
    }

    private void updatePicture() {
        if (!running || decoding) return;
        String previous = rotation.getString("image", "");
        File current = WallpaperRotation.find(pictures, previous);
        File next = current == null
                || WallpaperRotation.due(rotation.getLong("changed", 0), System.currentTimeMillis(), interval)
                ? WallpaperRotation.pick(pictures, previous, order, random) : current;
        if (next == null) {   // nothing readable: back to the glow
            pictures = null;
            ambient.setAlpha(1f);
            return;
        }
        if (next.getName().equals(shown)) return;
        decoding = true;
        DisplayMetrics screen = ambient.getResources().getDisplayMetrics();
        new Thread(() -> {
            Bitmap bitmap = WallpaperPlayer.decode(next, screen.widthPixels, screen.heightPixels, bitmapConfig);
            handler.post(() -> {
                decoding = false;
                if (!running) return;
                if (bitmap == null) {
                    pictures.remove(next);
                    updatePicture();
                    return;
                }
                shown = next.getName();
                if (!shown.equals(previous)) {
                    rotation.edit().putString("image", shown).putLong("changed", System.currentTimeMillis()).apply();
                }
                ambient.animate().alpha(0f).setDuration(ambient.getAlpha() > 0f ? 900 : 0).withEndAction(() -> {
                    ambient.setBackground(null);
                    ambient.setImageBitmap(bitmap);
                    ambient.setColorFilter(dim, android.graphics.PorterDuff.Mode.SRC_ATOP);
                    ambient.animate().alpha(1f).setDuration(1200).start();
                }).start();
            });
        }, "clock-wallpaper").start();
    }

    void start() {
        running = true;
        if (pictures != null) updatePicture();
        content.setAlpha(0f);
        content.post(() -> {
            placeClock();
            content.animate().alpha(1f).setDuration(1200).start();
        });
        handler.removeCallbacks(tick);
        handler.postDelayed(tick, MOVE_MS);
    }

    void stop() {
        running = false;
        handler.removeCallbacks(tick);
    }

    private void moveClock() {
        content.animate().alpha(0f).setDuration(900).withEndAction(() -> {
            placeClock();
            content.animate().alpha(1f).setDuration(1200).start();
        }).start();
    }

    /** A random spot that keeps the whole clock on screen, with the glow centred behind it. */
    private void placeClock() {
        View parent = (View) content.getParent();
        int maxX = Math.max(0, parent.getWidth() - content.getWidth());
        int maxY = Math.max(0, parent.getHeight() - content.getHeight());
        float x = maxX * (0.1f + 0.8f * random.nextFloat());
        float y = maxY * (0.1f + 0.8f * random.nextFloat());
        content.setX(x);
        content.setY(y);
        if (parent.getWidth() > 0 && parent.getHeight() > 0) {
            glow.setGradientCenter((x + content.getWidth() / 2f) / parent.getWidth(),
                    (y + content.getHeight() / 2f) / parent.getHeight());
        }
    }

    private void shiftGlow() {
        int from = glowColor;
        colorIndex = (colorIndex + 1) % PALETTE.length;
        ValueAnimator anim = ValueAnimator.ofObject(new ArgbEvaluator(), from, PALETTE[colorIndex]);
        anim.setDuration(8000);
        anim.addUpdateListener(a -> setGlow((int) a.getAnimatedValue()));
        anim.start();
    }

    private void setGlow(int color) {
        glowColor = color;
        int c = color & 0x00FFFFFF;
        glow.setColors(new int[]{0x40000000 | c, 0x14000000 | c, 0x00000000 | c});
    }
}
