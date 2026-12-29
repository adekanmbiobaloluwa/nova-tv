package com.gathin.tvhome;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;

/**
 * The music screen: takes the movie picks' place while a music app is playing. With notification access it
 * shows the cover and song; without it, only the buttons, which work through the remote's media keys.
 */
final class NowPlaying {
    private static final long CHECK_MS = 1500;
    /** Paused music stays on screen this long. */
    private static final long KEEP_MS = 10 * 60 * 1000L;
    private static final List<String> MUSIC = Arrays.asList("com.spotify.tv.android", "com.spotify.music",
            "com.google.android.youtube.tvmusic", "com.google.android.apps.youtube.music",
            "com.amazon.music.tv", "com.amazon.music", "com.apple.android.music", "deezer.android.tv",
            "com.aspiro.tidal", "com.audiomack", "com.afmobi.boomplayer", "tunein.player");

    private final Activity activity;
    private final MovieShelf movies;
    private final Consumer<Bitmap> frostSink;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ImageView background, cover;
    private final LinearLayout panel;
    private final TextView label, title, artist, play, access;
    private MediaController current;
    private Bitmap shownArt;
    private boolean showing;
    private long lastPlaying;
    private int soundChecks;

    private final Runnable check = new Runnable() {
        @Override
        public void run() {
            update();
            handler.postDelayed(this, CHECK_MS);
        }
    };

    NowPlaying(Activity activity, FrameLayout root, int backIndex, MovieShelf movies, Consumer<Bitmap> frostSink) {
        this.activity = activity;
        this.movies = movies;
        this.frostSink = frostSink;

        background = new ImageView(activity);
        background.setScaleType(ImageView.ScaleType.FIT_XY);
        background.setBackgroundColor(0xFF141428);
        background.setForeground(new ColorDrawable(0x66000000));
        background.setVisibility(View.GONE);
        root.addView(background, backIndex, new FrameLayout.LayoutParams(-1, -1));

        panel = new LinearLayout(activity);
        panel.setGravity(Gravity.BOTTOM);
        panel.setClipChildren(false);
        panel.setVisibility(View.GONE);

        cover = new ImageView(activity);
        cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
        cover.setBackgroundColor(0x33FFFFFF);
        cover.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View v, Outline outline) {
                outline.setRoundRect(0, 0, v.getWidth(), v.getHeight(), dp(18));
            }
        });
        cover.setClipToOutline(true);
        panel.addView(cover, new LinearLayout.LayoutParams(dp(180), dp(180)));

        LinearLayout words = new LinearLayout(activity);
        words.setOrientation(LinearLayout.VERTICAL);
        words.setPadding(dp(24), 0, 0, 0);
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
        access = button("Show song and cover", v -> askAccess());
        buttons.addView(access);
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

    /** The music app's session, or null. Throws when notification access has not been given. */
    private MediaController session() {
        MediaSessionManager manager = (MediaSessionManager) activity.getSystemService(Activity.MEDIA_SESSION_SERVICE);
        MediaController paused = null;
        for (MediaController c : manager.getActiveSessions(new ComponentName(activity, NowPlayingService.class))) {
            if (!isMusic(c.getPackageName()) || c.getMetadata() == null) continue;
            if (isPlaying(c)) return c;
            if (paused == null) paused = c;
        }
        return paused;
    }

    private static boolean isPlaying(MediaController c) {
        PlaybackState state = c.getPlaybackState();
        return state != null && (state.getState() == PlaybackState.STATE_PLAYING
                || state.getState() == PlaybackState.STATE_BUFFERING);
    }

    private boolean isMusic(String id) {
        if (MUSIC.contains(id)) return true;
        try {
            return activity.getPackageManager().getApplicationInfo(id, 0).category == ApplicationInfo.CATEGORY_AUDIO;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    private void update() {
        boolean allowed = true;
        current = null;
        try {
            current = session();
        } catch (SecurityException e) {
            allowed = false;
        }
        AudioManager audio = (AudioManager) activity.getSystemService(Activity.AUDIO_SERVICE);
        boolean playing;
        if (allowed) {
            playing = current != null && isPlaying(current);
        } else {
            // Without access all we know is that something is making sound; two checks in a row skips clicks.
            soundChecks = audio.isMusicActive() ? soundChecks + 1 : 0;
            playing = soundChecks >= 2;
        }
        long now = SystemClock.elapsedRealtime();
        if (playing) lastPlaying = now;
        boolean recent = lastPlaying > 0 && now - lastPlaying < KEEP_MS;
        if (!(playing || recent && (!allowed || current != null))) {
            hide();
            return;
        }
        play.setText(playing ? "Pause" : "Play");
        access.setVisibility(allowed ? View.GONE : View.VISIBLE);
        Bitmap art = null;
        if (current != null) {
            MediaMetadata data = current.getMetadata();
            label.setText("NOW PLAYING  •  " + appName(current.getPackageName()));
            title.setText(data.getText(MediaMetadata.METADATA_KEY_TITLE));
            artist.setText(data.getText(MediaMetadata.METADATA_KEY_ARTIST));
            art = data.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
            if (art == null) art = data.getBitmap(MediaMetadata.METADATA_KEY_ART);
            if (art == null) art = data.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
        } else {
            label.setText("NOW PLAYING");
            title.setText("Music is playing");
            artist.setText("");
        }
        boolean first = !showing;
        if (first) {
            showing = true;
            movies.setAway(true);
            background.setVisibility(View.VISIBLE);
            panel.setVisibility(panel.getAlpha() > 0.05f ? View.VISIBLE : View.INVISIBLE);
        }
        // Each read gives a new copy of the cover, so compare the pictures and not the objects.
        if (first || (art == null ? shownArt != null : !art.sameAs(shownArt))) {
            shownArt = art;
            cover.setImageBitmap(art);
            cover.setVisibility(art == null ? View.GONE : View.VISIBLE);
            Bitmap frost = art == null ? null : Frost.of(art);
            background.setImageBitmap(frost);
            if (frost != null) frostSink.accept(frost);
        }
    }

    private String appName(String id) {
        PackageManager pm = activity.getPackageManager();
        try {
            return pm.getApplicationLabel(pm.getApplicationInfo(id, 0)).toString();
        } catch (PackageManager.NameNotFoundException e) {
            return "";
        }
    }

    private void hide() {
        if (!showing) return;
        showing = false;
        shownArt = null;
        background.setVisibility(View.GONE);
        panel.setVisibility(View.GONE);
        movies.setAway(false);
    }

    private void key(int code) {
        AudioManager audio = (AudioManager) activity.getSystemService(Activity.AUDIO_SERVICE);
        audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, code));
        audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, code));
        if (code == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) {
            boolean pausing = "Pause".contentEquals(play.getText());
            play.setText(pausing ? "Play" : "Pause");
            if (pausing) lastPlaying = SystemClock.elapsedRealtime();
        }
    }

    private void askAccess() {
        try {
            activity.startActivity(new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (RuntimeException e) {
            title.setText("This TV hides that setting");
        }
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
