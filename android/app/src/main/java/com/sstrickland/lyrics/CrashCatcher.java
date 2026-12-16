package com.sstrickland.lyrics;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.PrintWriter;
import java.io.StringWriter;

/**
 * Keeps the last app crash so the page can report it on the next start (Settings → Problem log, and Sentry
 * when crash reports are set up). The crash is saved straight away, then Android's own handler runs as usual.
 */
final class CrashCatcher {
    private static boolean installed;

    private CrashCatcher() { }

    static synchronized void install(Context ctx) {
        if (installed) return;
        installed = true;
        final Context app = ctx.getApplicationContext();
        final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            @Override public void uncaughtException(Thread t, Throwable e) {
                try {
                    StringWriter sw = new StringWriter();
                    e.printStackTrace(new PrintWriter(sw));
                    String s = sw.toString();
                    if (s.length() > 2000) s = s.substring(0, 2000);
                    prefs(app).edit().putString("last", "[" + t.getName() + "] " + s
                            + "\nApp " + Updater.installedVersion(app)).commit();   // commit: the process is about to die
                } catch (Throwable ignored) { }
                if (prev != null) prev.uncaughtException(t, e);
            }
        });
    }

    /** The saved crash, once (empty when there's none). */
    static String take(Context ctx) {
        SharedPreferences p = prefs(ctx);
        String s = p.getString("last", "");
        if (s.length() > 0) p.edit().remove("last").apply();
        return s;
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences("crash", Context.MODE_PRIVATE);
    }
}
