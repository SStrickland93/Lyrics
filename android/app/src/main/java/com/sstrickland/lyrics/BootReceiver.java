package com.sstrickland.lyrics;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.provider.Settings;

/**
 * "Open when the truck starts": when the radio finishes starting up, open the app. (The page then
 * resumes Spotify on your phone if "Resume Spotify on start" is on.) On Android 10 and later the app is only allowed to open
 * itself this way once "Display over other apps" is allowed for it.
 * Radios that sleep instead of shutting down don't send this; there the app is simply still open.
 */
public class BootReceiver extends BroadcastReceiver {
    static final String EXTRA_BOOT = "startedAtBoot";

    static SharedPreferences prefs(Context c) { return Updater.prefs(c); }
    static boolean autoStart(Context c) { return prefs(c).getBoolean("autoStart", true); }
    static boolean resumeMusic(Context c) { return prefs(c).getBoolean("resumeMusic", true); }

    /** Whether Android will let the app open itself at start-up. */
    static boolean canOpenItself(Context c) {
        return Build.VERSION.SDK_INT < 29 || Settings.canDrawOverlays(c);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        String a = intent.getAction();
        if (a == null || !(a.equals(Intent.ACTION_BOOT_COMPLETED) || a.endsWith(".QUICKBOOT_POWERON"))) return;
        if (!autoStart(context)) return;
        try {
            context.startActivity(new Intent(context, MainActivity.class)
                    .putExtra(EXTRA_BOOT, true)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP));
        } catch (Exception ignored) { }
    }
}
