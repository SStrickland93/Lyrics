package com.sstrickland.lyrics;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;

import androidx.browser.customtabs.CustomTabColorSchemeParams;
import androidx.browser.customtabs.CustomTabsClient;
import androidx.browser.customtabs.CustomTabsIntent;
import androidx.browser.customtabs.CustomTabsServiceConnection;
import androidx.browser.customtabs.CustomTabsSession;

/* YouTube in a panel beside the app. Google doesn't allow signing in to a Google account inside an app's own
   web view, so YouTube opens in Chrome's "Custom Tab" instead: Chrome's own window, with your Chrome sign-in.
   Recent Chrome shows it as a side sheet over the right part of the screen (or a bottom sheet on narrow
   screens), with the app still visible beside it. Fallbacks, in order: a full-screen Custom Tab, the YouTube
   app, any browser. The result ("sheet", "tab", "app", "browser" or "none") goes back to the page. */
final class YouTubeLauncher {
    interface Done { void done(String how); }

    static final int REQ_YT = 12;
    private static CustomTabsSession session;
    private static boolean binding;

    static void open(final Activity a, final String url, final Done done) {
        final String pkg = CustomTabsClient.getPackageName(a, null);
        if (pkg == null) { done.done(fallback(a, url)); return; }
        if (session != null) { done.done(launch(a, url, pkg, session)); return; }
        final Handler h = new Handler(Looper.getMainLooper());
        final boolean[] fired = { false };
        final Runnable late = new Runnable() {        // Chrome didn't connect in time: open it full screen
            @Override public void run() { if (fired[0]) return; fired[0] = true; done.done(launch(a, url, pkg, null)); }
        };
        h.postDelayed(late, 2000);
        if (binding) return;
        binding = true;
        boolean ok = false;
        try {
            ok = CustomTabsClient.bindCustomTabsService(a, pkg, new CustomTabsServiceConnection() {
                @Override public void onCustomTabsServiceConnected(ComponentName name, CustomTabsClient client) {
                    binding = false;
                    try { client.warmup(0); session = client.newSession(null); } catch (Exception e) { session = null; }
                    h.removeCallbacks(late);
                    if (!fired[0]) { fired[0] = true; done.done(launch(a, url, pkg, session)); }
                }
                @Override public void onServiceDisconnected(ComponentName name) { session = null; binding = false; }
            });
        } catch (Exception e) { ok = false; }
        if (!ok) { binding = false; h.removeCallbacks(late); if (!fired[0]) { fired[0] = true; done.done(launch(a, url, pkg, null)); } }
    }

    private static String launch(Activity a, String url, String pkg, CustomTabsSession s) {
        try {
            CustomTabsIntent.Builder b = s != null ? new CustomTabsIntent.Builder(s) : new CustomTabsIntent.Builder();
            b.setColorScheme(CustomTabsIntent.COLOR_SCHEME_DARK)
             .setDefaultColorSchemeParams(new CustomTabColorSchemeParams.Builder().setToolbarColor(Color.rgb(14, 21, 28)).build())
             .setShowTitle(true)
             .setUrlBarHidingEnabled(true);
            if (s != null) {
                DisplayMetrics dm = a.getResources().getDisplayMetrics();
                b.setInitialActivityWidthPx(Math.round(dm.widthPixels * 0.46f))      // side sheet on wide screens
                 .setInitialActivityHeightPx(Math.round(dm.heightPixels * 0.8f))    // bottom sheet on narrow ones
                 .setActivitySideSheetBreakpointDp(600)
                 .setActivitySideSheetDecorationType(CustomTabsIntent.ACTIVITY_SIDE_SHEET_DECORATION_TYPE_SHADOW)
                 .setToolbarCornerRadiusDp(16);
            }
            CustomTabsIntent t = b.build();
            t.intent.setPackage(pkg);
            t.intent.setData(Uri.parse(url));
            a.startActivityForResult(t.intent, REQ_YT);    // a partial (side or bottom) sheet needs ForResult
            return s != null ? "sheet" : "tab";
        } catch (Exception e) {
            return fallback(a, url);
        }
    }

    private static String fallback(Activity a, String url) {
        try {
            a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)).setPackage("com.google.android.youtube"));
            return "app";
        } catch (ActivityNotFoundException e) { /* no YouTube app */ } catch (Exception e) { }
        try {
            a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
            return "browser";
        } catch (Exception e) { return "none"; }
    }

    private YouTubeLauncher() {}
}
