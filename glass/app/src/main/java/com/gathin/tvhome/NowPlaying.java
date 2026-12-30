package com.gathin.tvhome;

import android.app.Activity;
import android.widget.ImageView;
import android.view.ViewOutlineProvider;
import android.graphics.drawable.ColorDrawable;
import android.graphics.Outline;
import android.graphics.BitmapFactory;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.net.URLConnection;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * The music screen: takes the movie picks' place while something is playing. With Spotify connected it shows the
 * cover and song. For other apps it offers the buttons only, sent as the remote's media keys.
 */
final class NowPlaying {
    private static final long CHECK_MS = 1500;
    /** Paused music stays on screen this long. */
    private static final long KEEP_MS = 10 * 60 * 1000L;
    private final Activity activity;
    private final MovieShelf movies;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ImageView background, cover;
    private final TextView label, title, artist;
    private final Consumer<Bitmap> frostSink;
    private final Spotify spotify;
    private final ExecutorService web = Executors.newSingleThreadExecutor();
    private Spotify.Track track;
    private String artUrl = "";
    private boolean asking;
    private long lastPlaying;
    private final LinearLayout panel;
    private final TextView play;
    private final BooleanSupplier novaBusy;
    private boolean showing;
    private long pausedAt;
    private int soundChecks;

    private final Runnable check = new Runnable() {
        @Override
        public void run() {
            update();
            handler.postDelayed(this, CHECK_MS);
        }
    };

    NowPlaying(Activity activity, FrameLayout root, int backIndex, MovieShelf movies, BooleanSupplier novaBusy,
            Consumer<Bitmap> frostSink) {
        this.frostSink = frostSink;
        spotify = new Spotify(activity);
        this.activity = activity;
        this.movies = movies;
        this.novaBusy = novaBusy;

        background = new ImageView(activity);
        background.setScaleType(ImageView.ScaleType.FIT_XY);
        background.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF2B2F77, 0xFF6B2C7E, 0xFF12121F}));
        background.setForeground(new ColorDrawable(0x55000000));
        background.setVisibility(View.GONE);
        root.addView(background, backIndex, new FrameLayout.LayoutParams(-1, -1));

        panel = new LinearLayout(activity);
        panel.setGravity(Gravity.BOTTOM);
        panel.setClipChildren(false);
        panel.setVisibility(View.GONE);

        cover = new ImageView(activity);
        cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
        cover.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View v, Outline outline) {
                outline.setRoundRect(0, 0, v.getWidth(), v.getHeight(), dp(18));
            }
        });
        cover.setClipToOutline(true);
        cover.setVisibility(View.GONE);
        LinearLayout.LayoutParams square = new LinearLayout.LayoutParams(dp(180), dp(180));
        square.rightMargin = dp(24);
        panel.addView(cover, square);

        LinearLayout words = new LinearLayout(activity);
        words.setOrientation(LinearLayout.VERTICAL);
        words.setClipChildren(false);
        label = text(12);
        label.setAlpha(.7f);
        title = text(30);
        artist = text(17);
        artist.setAlpha(.85f);
        words.addView(label);
        words.addView(title);
        words.addView(artist);
        LinearLayout buttons = new LinearLayout(activity);
        buttons.setPadding(0, dp(14), 0, 0);
        buttons.setClipChildren(false);
        buttons.addView(button("Previous", v -> key(KeyEvent.KEYCODE_MEDIA_PREVIOUS)));
        play = button("Pause", v -> key(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE));
        buttons.addView(play);
        buttons.addView(button("Next", v -> key(KeyEvent.KEYCODE_MEDIA_NEXT)));
        words.addView(buttons);
        panel.addView(words, new LinearLayout.LayoutParams(dp(520), -2));

        FrameLayout.LayoutParams place = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START);
        place.leftMargin = dp(48);
        place.bottomMargin = (int) (activity.getResources().getDisplayMetrics().heightPixels * 0.36f);
        root.addView(panel, place);
    }

    void start() {
        handler.removeCallbacks(check);
        handler.post(check);
    }

    void stop() {
        handler.removeCallbacks(check);
    }

    boolean isShowing() {
        return showing;
    }

    boolean hasFocus() {
        return panel.hasFocus();
    }

    void setCovered(float amount) {
        panel.setAlpha(Math.max(0f, 1f - amount * 2f));
        if (showing) panel.setVisibility(panel.getAlpha() > 0.05f ? View.VISIBLE : View.INVISIBLE);
    }

    /** Up from the dock reaches the music buttons; Down or Back returns. */
    boolean handleKey(KeyEvent e, boolean dockFocused, Runnable toDock) {
        int code = e.getKeyCode();
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
        if (panel.hasFocus() && (code == KeyEvent.KEYCODE_DPAD_DOWN || code == KeyEvent.KEYCODE_BACK)) {
            if (code == KeyEvent.KEYCODE_BACK ? !down : down) toDock.run();
            return true;
        }
        if (down && code == KeyEvent.KEYCODE_DPAD_UP && dockFocused && panel.getVisibility() == View.VISIBLE) {
            play.requestFocus();
            return true;
        }
        return false;
    }

    /** Asks Spotify first; other music apps are noticed by their sound. */
    private void update() {
        if (BuildConfig.PLAY || !spotify.connected()) {
            apply(null, null);
            return;
        }
        if (asking) return;
        asking = true;
        final String had = artUrl;
        web.execute(() -> {
            Spotify.Track found = null;
            Bitmap picture = null;
            try {
                found = spotify.now();
                if (found != null && !found.art.isEmpty() && !found.art.equals(had)) picture = download(found.art);
            } catch (Exception ignored) {
                // Offline or signed out: fall back to the plain card.
            }
            final Spotify.Track result = found;
            final Bitmap art = picture;
            handler.post(() -> {
                asking = false;
                apply(result, art);
            });
        });
    }

    private void apply(Spotify.Track found, Bitmap art) {
        AudioManager audio = (AudioManager) activity.getSystemService(Activity.AUDIO_SERVICE);
        // Nova's own voice is sound too, so ignore it. Two checks in a row skips short clicks.
        soundChecks = audio.isMusicActive() && !novaBusy.getAsBoolean() ? soundChecks + 1 : 0;
        boolean sound = soundChecks >= 2;
        long now = SystemClock.elapsedRealtime();
        // A paused Spotify song counts only for a while after it last played.
        if (found != null && found.playing) lastPlaying = now;
        boolean useSpotify = found != null
                && (found.playing || !sound && lastPlaying > 0 && now - lastPlaying < KEEP_MS);
        track = useSpotify ? found : null;
        boolean playing = useSpotify ? found.playing : sound;
        if (playing) pausedAt = 0;
        if (!useSpotify && !sound && !(showing && pausedAt > 0 && now - pausedAt < KEEP_MS)) {
            hide();
            return;
        }
        play.setText(playing ? "Pause" : "Play");
        boolean first = !showing;
        if (first) {
            showing = true;
            movies.setAway(true);
            panel.setVisibility(panel.getAlpha() > 0.05f ? View.VISIBLE : View.INVISIBLE);
            background.setVisibility(View.VISIBLE);
        }
        label.setText(useSpotify ? "NOW PLAYING  •  SPOTIFY" : "NOW PLAYING");
        title.setText(useSpotify ? found.title : "Music is playing");
        artist.setText(useSpotify ? found.artist : "");
        if (!useSpotify) {
            clearArt();
        } else if (art != null) {
            artUrl = found.art;
            cover.setImageBitmap(art);
            cover.setVisibility(View.VISIBLE);
            Bitmap frost = Frost.of(art);
            background.setImageBitmap(frost);
            frostSink.accept(frost);
        }
    }

    private void clearArt() {
        artUrl = "";
        cover.setVisibility(View.GONE);
        cover.setImageDrawable(null);
        background.setImageDrawable(null);
    }

    private static Bitmap download(String url) throws IOException {
        URLConnection c = new URL(url).openConnection();
        c.setConnectTimeout(8000);
        c.setReadTimeout(8000);
        try (InputStream in = c.getInputStream()) {
            return BitmapFactory.decodeStream(in);
        }
    }

    private void hide() {
        if (!showing) return;
        showing = false;
        pausedAt = 0;
        lastPlaying = 0;
        clearArt();
        background.setVisibility(View.GONE);
        panel.setVisibility(View.GONE);
        movies.setAway(false);
    }

    private void key(int code) {
        boolean toggle = code == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE;
        boolean pausing = toggle && "Pause".contentEquals(play.getText());
        if (toggle) {
            play.setText(pausing ? "Play" : "Pause");
            pausedAt = pausing ? SystemClock.elapsedRealtime() : 0;
            soundChecks = 0;
        }
        if (track == null) {
            press(code);
            return;
        }
        web.execute(() -> {
            try {
                if (pausing) spotify.pause();
                else if (toggle) spotify.play();
                else if (code == KeyEvent.KEYCODE_MEDIA_NEXT) spotify.next();
                else spotify.previous();
            } catch (Exception e) {
                handler.post(() -> press(code));
            }
        });
    }

    private void press(int code) {
        AudioManager audio = (AudioManager) activity.getSystemService(Activity.AUDIO_SERVICE);
        audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, code));
        audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, code));
    }

    private TextView text(int size) {
        TextView t = new TextView(activity);
        t.setTextSize(size);
        t.setTextColor(Color.WHITE);
        t.setTypeface(activity.getResources().getFont(R.font.outfit_medium));
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    private TextView button(String name, View.OnClickListener action) {
        TextView b = text(13);
        b.setText(name);
        b.setPadding(dp(18), dp(8), dp(18), dp(8));
        b.setFocusable(true);
        b.setOnClickListener(action);
        b.setBackground(pill(false));
        b.setOnFocusChangeListener((v, on) -> {
            b.setBackground(pill(on));
            b.setTextColor(on ? 0xFF111111 : Color.WHITE);
            b.animate().scaleX(on ? 1.08f : 1f).scaleY(on ? 1.08f : 1f).setDuration(180).start();
        });
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
        p.rightMargin = dp(10);
        b.setLayoutParams(p);
        return b;
    }

    private GradientDrawable pill(boolean focused) {
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(22));
        g.setColor(focused ? Color.WHITE : 0x33FFFFFF);
        if (!focused) g.setStroke(dp(1), 0x99FFFFFF);
        return g;
    }

    private int dp(int v) {
        return Math.round(v * activity.getResources().getDisplayMetrics().density);
    }
}
