package com.sstrickland.lyrics;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * Keeps the app itself up to date. Every build of the app is published on GitHub as the "apk-latest"
 * release, next to a version.txt holding its version number. This class checks that number, downloads
 * a newer APK and hands it to Android's installer.
 *
 * Android always asks before an app installs anything. The first update shows the usual "Do you want to
 * install this update?" box. From then on this app is the one that installed itself, and on Android 12
 * and newer the following updates go in silently, while the app is in the background.
 */
final class Updater {

    static final String BASE = "https://github.com/SStrickland93/Lyrics/releases/download/apk-latest/";
    static final String ACTION_STATUS = "com.sstrickland.lyrics.INSTALL_STATUS";

    private static final String PREFS = "updater";
    private static final long CHECK_EVERY_MS = 3L * 60 * 60 * 1000;   // look for a new version every 3 hours
    private static volatile boolean busy = false;

    interface Callback { void onUpdateReady(); }
    /** Outcome of a check someone asked for: "latest", "ready" (downloaded, newer) or "error". */
    interface Result { void done(String status); }

    private Updater() { }

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    @SuppressWarnings("deprecation")
    static int installedVersion(Context c) {
        try {
            PackageInfo pi = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            return Build.VERSION.SDK_INT >= 28 ? (int) pi.getLongVersionCode() : pi.versionCode;
        } catch (PackageManager.NameNotFoundException e) {
            return 0;
        }
    }

    private static File apkFile(Context c) {
        File dir = c.getExternalFilesDir(null);   // readable by the installer on old Android versions
        if (dir == null) dir = c.getFilesDir();
        return new File(dir, "update.apk");
    }

    /** Version number of a downloaded APK, or 0 if it isn't a complete copy of this app. */
    @SuppressWarnings("deprecation")
    private static int archiveVersion(Context c, File f) {
        if (!f.isFile()) return 0;
        PackageInfo pi = c.getPackageManager().getPackageArchiveInfo(f.getAbsolutePath(), 0);
        if (pi == null || !c.getPackageName().equals(pi.packageName)) return 0;
        return Build.VERSION.SDK_INT >= 28 ? (int) pi.getLongVersionCode() : pi.versionCode;
    }

    /** The downloaded update, if there is one newer than what's installed. */
    static File readyApk(Context c) {
        File f = apkFile(c);
        if (archiveVersion(c, f) > installedVersion(c)) return f;
        if (f.exists()) f.delete();   // already installed, or a broken download
        return null;
    }

    /** True when Android will install our updates without asking (Android 12+, and we installed ourselves). */
    @SuppressWarnings("deprecation")
    static boolean canUpdateSilently(Context c) {
        if (Build.VERSION.SDK_INT < 31) return false;
        try {
            String installer = Build.VERSION.SDK_INT >= 30
                    ? c.getPackageManager().getInstallSourceInfo(c.getPackageName()).getInstallingPackageName()
                    : c.getPackageManager().getInstallerPackageName(c.getPackageName());
            return c.getPackageName().equals(installer);
        } catch (Exception e) {
            return false;
        }
    }

    /** Looks for a newer version in the background (at most every 3 hours unless forced). */
    static void check(final Context ctx, boolean force, final Callback cb) { check(ctx, force, cb, null); }

    /** Same, telling `res` how it went. Returns false if a check was already running (or not due). */
    static boolean check(final Context ctx, boolean force, final Callback cb, final Result res) {
        final Context c = ctx.getApplicationContext();
        final SharedPreferences p = prefs(c);
        long now = System.currentTimeMillis();
        if (busy || (!force && now - p.getLong("lastCheck", 0) < CHECK_EVERY_MS)) return false;
        busy = true;
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    int remote = Integer.parseInt(readText(BASE + "version.txt").trim());
                    p.edit().putLong("lastCheck", System.currentTimeMillis()).apply();
                    if (remote <= installedVersion(c)) { readyApk(c); if (res != null) res.done("latest"); return; }
                    File f = apkFile(c);
                    if (archiveVersion(c, f) < remote) {
                        File tmp = new File(f.getParentFile(), "update.part");
                        download(BASE + "Lyrics.apk", tmp);
                        if (!tmp.renameTo(f)) throw new IOException("rename failed");
                    }
                    // The APK and version.txt are uploaded one after the other, so make sure what we
                    // got really is newer before offering it.
                    boolean ready = readyApk(c) != null;
                    if (ready && cb != null) cb.onUpdateReady();
                    if (res != null) res.done(ready ? "ready" : "latest");
                } catch (Exception e) {
                    // No connection, or nothing published yet: try again at the next check.
                    if (res != null) res.done("error");
                } finally {
                    busy = false;
                }
            }
        }, "updater").start();
        return true;
    }

    /** Hands the downloaded APK to Android's installer. Runs the file copy in the background. */
    static void install(Context ctx, final File apk) {
        final Context c = ctx.getApplicationContext();
        prefs(c).edit().putLong("lastInstall", System.currentTimeMillis()).apply();
        if (Build.VERSION.SDK_INT < 24) {
            // Old Android: open the APK in the system installer directly.
            apk.setReadable(true, false);
            Intent i = new Intent(Intent.ACTION_VIEW)
                    .setDataAndType(Uri.fromFile(apk), "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try { c.startActivity(i); } catch (Exception ignored) { }
            return;
        }
        new Thread(new Runnable() {
            @Override public void run() {
                PackageInstaller.Session session = null;
                try {
                    PackageInstaller pi = c.getPackageManager().getPackageInstaller();
                    PackageInstaller.SessionParams params =
                            new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
                    params.setAppPackageName(c.getPackageName());
                    if (Build.VERSION.SDK_INT >= 31) {
                        params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
                    }
                    int id = pi.createSession(params);
                    session = pi.openSession(id);
                    try (InputStream in = new FileInputStream(apk);
                         OutputStream out = session.openWrite("lyrics.apk", 0, apk.length())) {
                        byte[] buf = new byte[65536];
                        int n;
                        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                        session.fsync(out);
                    }
                    int flags = PendingIntent.FLAG_UPDATE_CURRENT
                            | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
                    Intent status = new Intent(c, InstallReceiver.class).setAction(ACTION_STATUS);
                    PendingIntent pending = PendingIntent.getBroadcast(c, id, status, flags);
                    session.commit(pending.getIntentSender());
                } catch (Exception e) {
                    if (session != null) session.abandon();
                } finally {
                    if (session != null) session.close();
                }
            }
        }, "installer").start();
    }

    private static HttpURLConnection open(String url) throws IOException {
        HttpURLConnection con = (HttpURLConnection) new URL(url).openConnection();
        con.setInstanceFollowRedirects(true);   // GitHub redirects release files to its download server
        con.setConnectTimeout(15000);
        con.setReadTimeout(30000);
        con.setUseCaches(false);
        con.setRequestProperty("User-Agent", "LyricsApp-Updater");
        if (con.getResponseCode() != 200) {
            con.disconnect();
            throw new IOException("HTTP " + con.getResponseCode());
        }
        return con;
    }

    private static String readText(String url) throws IOException {
        HttpURLConnection con = open(url);
        try (BufferedReader r = new BufferedReader(new InputStreamReader(con.getInputStream(), "UTF-8"))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = r.readLine()) != null && sb.length() < 100) sb.append(line);
            return sb.toString();
        } finally {
            con.disconnect();
        }
    }

    private static void download(String url, File to) throws IOException {
        HttpURLConnection con = open(url);
        try (InputStream in = con.getInputStream(); OutputStream out = new FileOutputStream(to)) {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        } finally {
            con.disconnect();
        }
    }
}
