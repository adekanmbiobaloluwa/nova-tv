package com.gathin.tvhome;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.widget.Toast;
import java.io.*;
import java.net.URL;
import java.net.URLConnection;

/** Downloads the newest Nova Glass from its release page and hands it to Android to install. */
final class Updater {
    private static final String BASE = "https://github.com/adekanmbiobaloluwa/nova-tv/releases/download/glass/";
    private static final String RESULT = "com.cozy.novaglass.UPDATE_RESULT";

    private final Activity activity;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean busy, listening;

    Updater(Activity activity) {
        this.activity = activity;
    }

    void run() {
        if (busy) return;
        if (!activity.getPackageManager().canRequestPackageInstalls()) {
            tell("Allow Nova Glass to install updates, then choose Update again");
            try {
                activity.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + activity.getPackageName())));
            } catch (RuntimeException e) {
                activity.startActivity(new Intent(Settings.ACTION_SETTINGS));
            }
            return;
        }
        busy = true;
        tell("Checking for an update...");
        new Thread(() -> {
            try {
                long latest = Long.parseLong(text(BASE + "version.txt").trim());
                long mine = activity.getPackageManager().getPackageInfo(activity.getPackageName(), 0)
                        .getLongVersionCode();
                if (latest <= mine) {
                    tell("You already have the newest version");
                } else {
                    tell("Downloading the update...");
                    install();
                }
            } catch (Exception e) {
                tell("Update failed: " + e.getMessage());
            } finally {
                handler.post(() -> busy = false);
            }
        }).start();
    }

    private static URLConnection open(String url) throws IOException {
        URLConnection c = new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        c.setUseCaches(false);
        return c;
    }

    private static String text(String url) throws IOException {
        try (BufferedReader in = new BufferedReader(new InputStreamReader(open(url).getInputStream()))) {
            return String.valueOf(in.readLine());
        }
    }

    /** Android checks that the download is signed with the same key, and asks before installing it. */
    private void install() throws IOException {
        listen();
        PackageInstaller installer = activity.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params =
                new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(activity.getPackageName());
        int id = installer.createSession(params);
        try (PackageInstaller.Session session = installer.openSession(id)) {
            try (InputStream in = open(BASE + "nova-glass.apk").getInputStream();
                    OutputStream out = session.openWrite("nova", 0, -1)) {
                byte[] buf = new byte[65536];
                for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
                session.fsync(out);
            }
            int flags = PendingIntent.FLAG_UPDATE_CURRENT
                    | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
            session.commit(PendingIntent.getBroadcast(activity, id,
                    new Intent(RESULT).setPackage(activity.getPackageName()), flags).getIntentSender());
        }
    }

    private synchronized void listen() {
        if (listening) return;
        listening = true;
        BroadcastReceiver receiver = new BroadcastReceiver() {
            @Override
            @SuppressWarnings("deprecation")
            public void onReceive(Context c, Intent i) {
                int status = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
                if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                    Intent ask = i.getParcelableExtra(Intent.EXTRA_INTENT);
                    if (ask != null) activity.startActivity(ask);
                } else if (status != PackageInstaller.STATUS_SUCCESS) {
                    tell("Update not installed: " + i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE));
                }
            }
        };
        if (Build.VERSION.SDK_INT >= 33) {
            activity.registerReceiver(receiver, new IntentFilter(RESULT), Context.RECEIVER_NOT_EXPORTED);
        } else {
            activity.registerReceiver(receiver, new IntentFilter(RESULT));
        }
    }

    private void tell(String message) {
        handler.post(() -> Toast.makeText(activity, message, Toast.LENGTH_LONG).show());
    }
}
