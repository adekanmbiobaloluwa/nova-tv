package com.gathin.tvhome;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.Intent;
import android.content.res.Resources;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import java.util.List;

/**
 * Restart and Turn off for the power button on Home. Only the system may restart a TV; what an accessibility service
 * may do is open Android's power menu and press Restart on it. Opening it is not enough: on a Sony X900E (Android
 * TV 9) a container around the menu's buttons takes the focus, so a remote can choose nothing there.
 *
 * It gets no events and no keys (xml/power_menu_service.xml), and looks at the screen only for the few seconds after
 * Restart was chosen on Home, and then only at the system's own windows. While it is off, the power button opens the
 * settings screen that has Restart on it instead.
 *
 * Enable with POWER_MENU_SERVICE=1 build-and-install.sh, or in the TV's accessibility settings.
 */
public class PowerMenuService extends AccessibilityService {

    private static final String SYSTEM_UI = "com.android.systemui";
    private static final long LOOK_EVERY_MS = 150;
    private static final int LOOKS = 20;

    /** The running service; the launcher shares its process and its main thread. */
    private static PowerMenuService running;

    private final Handler handler = new Handler(Looper.getMainLooper());

    static boolean isRunning() {
        return running != null;
    }

    /** Standby, as the remote's power button; Android 9 and later. */
    static boolean canTurnOff() {
        return running != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P;
    }

    static void turnOff() {
        if (canTurnOff()) running.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN);
    }

    /** Opens the system power menu and presses Restart on it; runs failed if that menu or its Restart never shows. */
    static void restart(Runnable failed) {
        if (running == null || !running.performGlobalAction(GLOBAL_ACTION_POWER_DIALOG)) {
            failed.run();
            return;
        }
        running.pressRestart(LOOKS, failed);
    }

    private void pressRestart(int looks, Runnable failed) {
        handler.postDelayed(() -> {
            // Android caches the windows and refreshes them from events, which this service does not get: the list would
            // stay the one from before the menu opened. Setting the info again, unchanged, clears that cache.
            AccessibilityServiceInfo info = getServiceInfo();
            if (info != null) setServiceInfo(info);
            // All windows: the power menu is a system overlay, and not what getRootInActiveWindow() answers with.
            for (AccessibilityWindowInfo window : getWindows()) {
                if (window.getType() != AccessibilityWindowInfo.TYPE_SYSTEM) continue;
                AccessibilityNodeInfo menu = window.getRoot();
                if (menu != null && SYSTEM_UI.contentEquals(String.valueOf(menu.getPackageName()))
                        && press(menu, restartLabel())) return;
            }
            if (looks > 1) {
                pressRestart(looks - 1, failed);
                return;
            }
            performGlobalAction(GLOBAL_ACTION_BACK);   // the menu a remote cannot use
            handler.postDelayed(failed, 400);
        }, LOOK_EVERY_MS);
    }

    /** The system's own word for it, in the TV's language. */
    private static String restartLabel() {
        Resources system = Resources.getSystem();
        int id = system.getIdentifier("global_action_restart", "string", "android");
        return id == 0 ? "Restart" : system.getString(id);
    }

    /** Presses the button with exactly this label; the menu also has Power off, so a near match will not do. */
    private static boolean press(AccessibilityNodeInfo menu, String label) {
        List<AccessibilityNodeInfo> found = menu.findAccessibilityNodeInfosByText(label);
        for (AccessibilityNodeInfo node : found) {
            if (node.getText() == null || !label.contentEquals(node.getText())) continue;
            for (AccessibilityNodeInfo n = node; n != null; n = n.getParent()) {
                if (n.isClickable()) return n.performAction(AccessibilityNodeInfo.ACTION_CLICK);
            }
        }
        return false;
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        running = this;
    }

    @Override
    public boolean onUnbind(Intent intent) {
        handler.removeCallbacksAndMessages(null);
        running = null;
        return super.onUnbind(intent);
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
    }

    @Override
    public void onInterrupt() {
    }
}
