package com.sstrickland.lyrics;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.DisplayCutout;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.Manifest;
import android.content.pm.PackageManager;
import android.provider.Settings;
import android.webkit.CookieManager;
import android.webkit.GeolocationPermissions;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONObject;

import java.io.File;
import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.io.InputStream;
import java.net.URISyntaxException;

/**
 * Wraps the lyrics page in its own app so it gets a launcher icon and can be switched to and from
 * other apps (like Google Maps) without losing its place. The page itself is loaded from GitHub Pages,
 * so updating the page updates the app. The app itself updates through {@link Updater}.
 */
public class MainActivity extends Activity implements Updater.Callback {

    private static final String START_URL = "https://sstrickland93.github.io/Lyrics/";
    private static final long RETRY_MS = 4000;
    private static final long UPDATE_CHECK_MS = 3L * 60 * 60 * 1000;
    private static final long PROMPT_EVERY_MS = 60L * 60 * 1000;          // ask at most once an hour
    private static final long FORCE_AFTER_MS = 24L * 60 * 60 * 1000;      // if never in the background

    private static final String OFFLINE_HTML =
            "<html><head><meta name='viewport' content='width=device-width,initial-scale=1'></head>"
            + "<body style='margin:0;height:100vh;display:flex;align-items:center;justify-content:center;"
            + "background:#101820;color:#f2efe6;font-family:sans-serif;text-align:center'>"
            + "<div><div style='font-size:28px;font-weight:600'>No connection</div>"
            + "<div style='margin-top:12px;color:#aab6c0;font-size:18px'>"
            + "Connect the radio to your hotspot or Wi-Fi. Retrying automatically.</div></div></body></html>";

    private WebView web;
    private FrameLayout rootView;
    private YouTubeWindow ytWin, webWin;   // webWin: the Google tab's window
    private Voice voice;
    private View customView;
    private WebChromeClient.CustomViewCallback customViewCallback;
    private boolean loadFailed = false;
    /** True while the main window shows our own page. Only then does the page get the bridge's powers: a sign-in
     *  page or any other site opened in the window can't reach the radio, the truck or the backups. */
    private volatile boolean onOurPage = false;
    private boolean ours() { return onOurPage; }
    private static boolean isOurUrl(String url) { return url != null && url.startsWith(START_URL); }
    private boolean resumed = false;
    private long updateReadySince = 0;
    private LyricsOverlay overlay;
    private MediaLink media;               // the app as a media player: radio buttons, steering wheel, lock screen
    private SongWatch songWatch;           // Spotify's song changes the moment they happen (Notification access)
    private GeolocationPermissions.Callback geoCallback;
    private String geoOrigin;
    private static final int REQ_LOCATION = 7;
    private static final int REQ_SAVE = 8, REQ_OPEN = 9, REQ_MIC = 10, REQ_TREE = 13, REQ_FILE = 14, REQ_NOTIFY = 15;
    private VoiceInput voiceIn;
    /** Steering-wheel buttons the page has given an action (key code), and whether it's learning a new one. */
    private final java.util.HashSet<Integer> keysMapped = new java.util.HashSet<Integer>();
    private boolean keyLearn = false;
    private final android.util.SparseArray<Long> keyDownAt = new android.util.SparseArray<Long>();
    private static final int REQ_BT = 11;
    private ObdLink obd;
    private Tune tune;
    // The radio's own media volume (the knob): the page's volume slider follows it and sets it.
    private android.content.BroadcastReceiver volWatch;
    private String pendingBackup;
    private static final long TICK_MS = 2000;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable retry = new Runnable() {
        @Override public void run() {
            if (loadFailed && web != null) web.loadUrl(START_URL);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        web = new WebView(this);
        web.setBackgroundColor(Color.parseColor("#101820"));

        // Car radios differ a lot in how their status bar, navigation bar and screen edges behave: some
        // draw them over the app without making room. So the app always lays out behind them and then
        // pads itself by exactly the space they take, which keeps the page inside the visible screen.
        FrameLayout root = new FrameLayout(this);
        rootView = root;
        root.setBackgroundColor(Color.parseColor("#101820"));
        root.addView(web, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(root, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        layOutBehindBars();
        watchWake();
        watchKeyboard(root);
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            @SuppressWarnings("deprecation")
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                int l = insets.getSystemWindowInsetLeft(), t = insets.getSystemWindowInsetTop();
                int r = insets.getSystemWindowInsetRight(), b = insets.getSystemWindowInsetBottom();
                if (Build.VERSION.SDK_INT >= 28) {
                    DisplayCutout c = insets.getDisplayCutout();
                    if (c != null) {
                        l = Math.max(l, c.getSafeInsetLeft()); t = Math.max(t, c.getSafeInsetTop());
                        r = Math.max(r, c.getSafeInsetRight()); b = Math.max(b, c.getSafeInsetBottom());
                    }
                }
                v.setPadding(l, t, r, b);
                handler.post(new Runnable() { @Override public void run() { kbCheck(false); } });   // the keyboard opening or closing
                return insets;
            }
        });

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);          // the page keeps its login and settings here
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setSupportMultipleWindows(false);
        // Radios often have a large system font size set. Left alone, the WebView blows every piece of
        // text up by that amount and the player no longer fits; the page sizes itself to the screen instead.
        s.setTextZoom(100);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(false);
        // Lets the page show which app version is installed (Settings > App version).
        s.setUserAgentString(s.getUserAgentString() + " LyricsApp/" + Updater.installedVersion(this));
        s.setGeolocationEnabled(true);          // the page's map shows where you are

        overlay = new LyricsOverlay(this, new LyricsOverlay.Actions() {
            @Override public void control(String what) {
                runJs("window.lyricsControl&&lyricsControl(" + JSONObject.quote(what) + ")");
            }
            @Override public void openApp() {
                startActivity(new Intent(MainActivity.this, MainActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));
            }
        });
        web.addJavascriptInterface(new Bridge(), "LyricsNative");
        media = new MediaLink(this, handler, new MediaLink.Out() {
            @Override public void control(String what) {
                runJs("window.lyricsControl&&lyricsControl(" + JSONObject.quote(what) + ")");
            }
            @Override public void musicStarted(long quietMs) {
                if (stopped) runJs("window.lyricsMusicStarted&&lyricsMusicStarted(" + quietMs + ")");
            }
        });
        media.setMode(BootReceiver.prefs(this).getString("mediaMode", "auto"));
        songWatch = new SongWatch(this, handler, new SongWatch.Out() {
            @Override public void changed(String pkg, String title, String artist) {
                runJs("window.lyricsSongHint&&lyricsSongHint(" + JSONObject.quote(title) + "," + JSONObject.quote(artist) + "," + JSONObject.quote(pkg) + ")");
            }
        });
        songWatch.start();

        CookieManager cm = CookieManager.getInstance();
        cm.setAcceptCookie(true);
        cm.setAcceptThirdPartyCookies(web, true);   // Spotify's login page needs these

        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return handleUrl(request.getUrl());
            }

            @Override
            public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
                onOurPage = isOurUrl(url);
            }

            @Override
            public void doUpdateVisitedHistory(WebView view, String url, boolean isReload) {
                onOurPage = isOurUrl(url);
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                onOurPage = isOurUrl(url);
                if (url != null && url.startsWith("https://")) {
                    loadFailed = false;
                    handler.removeCallbacks(retry);
                }
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (request.isForMainFrame()) showOffline();
            }
        });

        web.setWebChromeClient(new WebChromeClient() {
            // The map asks for your location: only our own page gets it, and only once Android allows it.
            @Override
            public void onGeolocationPermissionsShowPrompt(String origin, GeolocationPermissions.Callback callback) {
                if (origin == null || !START_URL.startsWith(origin.replaceAll("/+$", ""))) {
                    callback.invoke(origin, false, false);
                } else if (hasLocationPermission()) {
                    callback.invoke(origin, true, false);
                } else {
                    geoOrigin = origin; geoCallback = callback;
                    if (Build.VERSION.SDK_INT >= 23) requestPermissions(new String[] {
                            Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION }, REQ_LOCATION);
                }
            }

            // Lets the page's "Full screen" button work.
            @Override
            public void onShowCustomView(View view, CustomViewCallback callback) {
                if (customView != null) { callback.onCustomViewHidden(); return; }
                customView = view;
                customViewCallback = callback;
                addContentView(view, new ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                hideSystemBars(true);
            }

            @Override
            public void onHideCustomView() {
                if (customView == null) return;
                ((ViewGroup) customView.getParent()).removeView(customView);
                customView = null;
                if (customViewCallback != null) customViewCallback.onCustomViewHidden();
                hideSystemBars(false);
            }
        });

        web.loadUrl(START_URL);
        handler.postDelayed(periodicCheck, UPDATE_CHECK_MS);
        handler.postDelayed(new Runnable() { @Override public void run() { cacheCheck(false); } }, 30000);   // after start-up has settled
        takeBoot(getIntent());
    }

    /* ---------- Location for the map ---------- */

    private boolean hasLocationPermission() {
        return Build.VERSION.SDK_INT < 23
                || checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                || checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == REQ_BT) {
            boolean ok = results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED;
            runJs("window.lyricsObdPerm&&lyricsObdPerm(" + ok + ")");
            return;
        }
        if (requestCode == REQ_NOTIFY) {
            if (media != null) media.pushNote();
            runJs("window.lyricsMediaRow&&lyricsMediaRow()");
            return;
        }
        if (requestCode == REQ_MIC) {
            if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) startListening();
            else runJs("window.lyricsVoice&&lyricsVoice('error','perm')");
            return;
        }
        if (requestCode == REQ_LOCATION && geoCallback != null) {
            geoCallback.invoke(geoOrigin, hasLocationPermission(), false);
            geoCallback = null;
        }
    }

    /** Asks once by itself; when you tap Allow… in Settings after saying no, opens the app's notification settings. */
    private void askNotify(boolean tapped) {
        if (Build.VERSION.SDK_INT < 33 || MediaLink.canNotify(this)) return;
        boolean asked = BootReceiver.prefs(this).getBoolean("notifyAsked", false);
        if (!asked) {
            BootReceiver.prefs(this).edit().putBoolean("notifyAsked", true).apply();
            requestPermissions(new String[] { "android.permission.POST_NOTIFICATIONS" }, REQ_NOTIFY);
        } else if (tapped) {
            try {
                startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
            } catch (Exception ignored) { }
        }
    }

    private void comeToFront() {
        if (!stopped) return;
        try {
            startActivity(new Intent(this, MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | Intent.FLAG_ACTIVITY_SINGLE_TOP));
        } catch (Exception ignored) { }
    }

    /* ---------- Lyrics over other apps ---------- */

    /* ---------- Web cache ----------
       The WebView keeps map tiles, album art and the YouTube / Google pages on disk. When that cache passes
       CACHE_LIMIT it is emptied: checked 30 s after start-up and whenever the app goes to the background
       (at most every 6 hours). Emptying it changes nothing on screen: things are just fetched again
       the next time they're needed. Saved settings, keys, your lyrics and
       sign-ins are separate and are never touched. */
    private static final long CACHE_LIMIT = 150L * 1024 * 1024;
    private static final long CACHE_EVERY_MS = 6 * 3600 * 1000L;
    private long cacheCheckedAt = 0;
    private volatile boolean cacheBusy = false;

    private static long dirSize(File f, int depth) {
        if (f == null || !f.exists()) return 0;
        if (f.isFile()) return f.length();
        if (depth > 12) return 0;
        File[] kids = f.listFiles();
        long n = 0;
        if (kids != null) for (File k : kids) n += dirSize(k, depth + 1);
        return n;
    }

    /** Bytes in the app's caches: its cache folder (where newer WebViews keep theirs) and older WebViews' folders. */
    private long cacheBytes() {
        File data = new File(getApplicationInfo().dataDir);
        return dirSize(getCacheDir(), 0) + dirSize(new File(data, "app_webview/Cache"), 0)
                + dirSize(new File(data, "app_webview/Default/HTTP Cache"), 0) + dirSize(new File(data, "app_webview/GPUCache"), 0);
    }

    /** Measures the cache off the main thread; empties it if it's over the limit (or always, when force). */
    private void cacheCheck(final boolean force) {
        if (cacheBusy) return;
        cacheBusy = true;
        cacheCheckedAt = System.currentTimeMillis();
        new Thread(new Runnable() { @Override public void run() {
            final long before = cacheBytes();
            if (!force && before < CACHE_LIMIT) {
                cacheBusy = false;
                handler.post(new Runnable() { @Override public void run() { reportCache(before, false); } });
                return;
            }
            handler.post(new Runnable() { @Override public void run() {
                try { if (web != null) web.clearCache(true); } catch (Exception ignored) { }   // the whole app's web cache
                new Thread(new Runnable() { @Override public void run() {
                    try { Thread.sleep(1500); } catch (InterruptedException ignored) { }       // let the WebView finish
                    final long after = cacheBytes();
                    cacheBusy = false;
                    handler.post(new Runnable() { @Override public void run() { reportCache(after, true); } });
                } }).start();
            } });
        } }).start();
    }

    private void reportCache(long bytes, boolean cleared) {
        runJs("window.lyricsCacheInfo&&lyricsCacheInfo(" + bytes + "," + cleared + "," + (CACHE_LIMIT) + ")");
    }

    /* ---------- On-screen keyboard ----------
       The app is laid out behind the system bars, so Android doesn't shrink the page when the keyboard opens:
       the keyboard just covers the bottom of it (and the Spotify search results with it). So the app measures
       how much of the page the keyboard covers and tells the page (lyricsKeyboard, in CSS pixels), which keeps
       its lists and the box you're typing in above it. Measured on layout changes only, sent only when it changes. */
    private int kbLast = -1;

    private View kbRoot;
    private void watchKeyboard(final View root) {
        kbRoot = root;
        root.getViewTreeObserver().addOnGlobalLayoutListener(new android.view.ViewTreeObserver.OnGlobalLayoutListener() {
            @Override public void onGlobalLayout() { kbCheck(false); }
        });
    }

    /** How much of the page the on-screen keyboard covers, sent to the page when it changes (or always when
     *  asked). Two ways, the larger wins: the part of the window the keyboard leaves free, and on Android 11+
     *  the keyboard's own size. Full-screen apps on some radios get only one of them. */
    private void kbCheck(boolean always) {
        View root = kbRoot;
        if (web == null || root == null) return;
        android.graphics.Rect vis = new android.graphics.Rect();
        root.getWindowVisibleDisplayFrame(vis);
        int[] at = new int[2];
        web.getLocationOnScreen(at);
        int webBottom = at[1] + web.getHeight();
        int covered = webBottom - vis.bottom;
        int ime = 0;
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsets wi = root.getRootWindowInsets();
            if (wi != null) {
                ime = wi.getInsets(WindowInsets.Type.ime()).bottom;
                int[] r = new int[2];
                root.getLocationOnScreen(r);
                covered = Math.max(covered, webBottom - (r[1] + root.getHeight() - ime));
            }
        }
        float density = getResources().getDisplayMetrics().density;
        int css = covered > 80 * density ? Math.round(covered / density) : 0;   // smaller: a bar, not a keyboard
        if (css != kbLast || always) {
            kbLast = css;
            runJs("window.lyricsKeyboard&&lyricsKeyboard(" + css + "," + Math.round((vis.bottom - vis.top) / density) + "," + Math.round(ime / density) + ")");
        }
    }

    private void runJs(String js) {
        if (web != null) web.evaluateJavascript(js, null);
    }

    private void reportUpdate(String status) {
        runJs("window.lyricsUpdateStatus&&lyricsUpdateStatus('" + status + "'," + Updater.installedVersion(this) + ")");
    }

    /** What the page can call (window.LyricsNative). Runs on a background thread, so hops to the main one. */
    private final class Bridge {
        @JavascriptInterface
        public void state(final String json) {
            if (!ours()) return;
            handler.post(new Runnable() { @Override public void run() {
                try {
                    JSONObject st = new JSONObject(json);
                    overlay.setState(st);
                    if (media != null) media.update(st);
                } catch (Exception ignored) { }
            } });
        }

        /** Settings → Radio media buttons: "auto", "app" or "off" (see MediaLink). */
        @JavascriptInterface
        public String mediaMode() { if (!ours()) return ""; return BootReceiver.prefs(MainActivity.this).getString("mediaMode", "auto"); }

        @JavascriptInterface
        public void setMediaMode(final String m) {
            if (!ours()) return;
            BootReceiver.prefs(MainActivity.this).edit().putString("mediaMode", m).apply();
            handler.post(new Runnable() { @Override public void run() {
                if (media != null) media.setMode(m);
                if (!"off".equals(m)) askNotify(false);
            } });
        }

        /** Whether the song can show on the lock screen (Android 13 asks before an app shows notifications). */
        @JavascriptInterface
        public boolean mediaCard() { if (!ours()) return false; return MediaLink.canNotify(MainActivity.this); }

        @JavascriptInterface
        public void askMediaCard() { if (!ours()) return; handler.post(new Runnable() { @Override public void run() { askNotify(true); } }); }

        /** Settings → Show song changes instantly: "on", "noperm" or "none" (see SongWatch). */
        @JavascriptInterface
        public String songWatch() { if (!ours()) return ""; return songWatch == null ? "none" : songWatch.state(); }

        @JavascriptInterface
        public void askSongWatch() { if (!ours()) return; handler.post(new Runnable() { @Override public void run() { if (songWatch != null) songWatch.ask(); } }); }

        /** Whether Spotify is installed on the radio itself. */
        @JavascriptInterface
        public boolean hasSpotify() { if (!ours()) return false; return MediaLink.hasSpotify(MainActivity.this); }

        /** Press play for the radio's last music app, like the steering wheel's play button. */
        @JavascriptInterface
        public void pressPlay() { if (!ours()) return; handler.post(new Runnable() { @Override public void run() { if (media != null) media.pressPlay(); } }); }

        /** Open Spotify on the radio (so it signs in to Spotify Connect), then come back here after a few seconds. */
        @JavascriptInterface
        public boolean openSpotify() {
            if (!ours()) return false;
            Intent i = getPackageManager().getLaunchIntentForPackage(MediaLink.SPOTIFY);
            if (i == null) return false;
            final Intent go = i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            handler.post(new Runnable() { @Override public void run() {
                try { startActivity(go); } catch (Exception e) { return; }
                handler.postDelayed(new Runnable() { @Override public void run() { comeToFront(); } }, 5000);
            } });
            return true;
        }

        /** "Open lyrics when Spotify starts": bring the app to the front (needs "Display over other apps" on Android 10+). */
        @JavascriptInterface
        public boolean toFront() {
            if (!ours()) return false;
            if (!BootReceiver.canOpenItself(MainActivity.this)) return false;
            handler.post(new Runnable() { @Override public void run() { comeToFront(); } });
            return true;
        }

        /** Spoken directions: the page sends the words and how deep / fast to say them. */
        @JavascriptInterface
        public void speak(final String text, final float pitch, final float rate) {
            if (!ours()) return;
            handler.post(new Runnable() { @Override public void run() {
                if (voice == null) voice = new Voice(MainActivity.this);
                voice.speak(text, pitch, rate);
            } });
        }

        /** Whether the voice is still talking, so a weather warning can wait its turn instead of cutting in. */
        @JavascriptInterface
        public boolean speaking() {
            if (!ours()) return false;
            Voice v = voice;
            return v != null && v.speaking();
        }

        /** Settings → "Update now": check straight away and install a newer version right now. */
        @JavascriptInterface
        public void updateNow() {
            if (!ours()) return;
            handler.post(new Runnable() { @Override public void run() {
                boolean started = Updater.check(MainActivity.this, true, null, new Updater.Result() {
                    @Override public void done(final String status) {
                        handler.post(new Runnable() { @Override public void run() {
                            File apk = "ready".equals(status) ? Updater.readyApk(MainActivity.this) : null;
                            reportUpdate(apk != null ? "installing" : status);
                            if (apk != null) {                                         // asked for, so no waiting
                                Updater.prefs(MainActivity.this).edit().putLong("relaunchAt", System.currentTimeMillis()).apply();
                                Updater.install(MainActivity.this, apk);
                            }
                        } });
                    }
                });
                if (started) reportUpdate("checking");
                else reportUpdate("busy");
            } });
        }

        /** "Share to LRCLIB": publishes the lyrics you added for a song. Reports back to lyricsPublishResult(state, message). */
        @JavascriptInterface
        public void publishLyrics(final String json) {
            if (!ours()) return;
            String ua = "LyricsApp/" + Updater.installedVersion(MainActivity.this) + " (https://github.com/SStrickland93/Lyrics)";
            LrclibPublisher.publish(json, ua, new LrclibPublisher.Report() {
                @Override public void status(final String state, final String message) {
                    handler.post(new Runnable() { @Override public void run() {
                        runJs("window.lyricsPublishResult&&lyricsPublishResult(" + JSONObject.quote(state) + "," + JSONObject.quote(message) + ")");
                    } });
                }
            });
        }

        /** Fetch for the page when its own request fails (allowed hosts only). Answers lyricsFetchResult(id, status, body, error). */
        @JavascriptInterface
        public void fetchText(final String id, final String url) {
            if (!ours()) return;
            String ua = "Mozilla/5.0 (Linux; Android " + Build.VERSION.RELEASE + ") LyricsApp/" + Updater.installedVersion(MainActivity.this);
            WebFetch.get(url, ua, new WebFetch.Done() {
                @Override public void result(final int status, final String body, final String error) {
                    handler.post(new Runnable() { @Override public void run() {
                        runJs("window.lyricsFetchResult&&lyricsFetchResult(" + JSONObject.quote(id) + "," + status + "," +
                              JSONObject.quote(body) + "," + (error == null ? "null" : JSONObject.quote(error)) + ")");
                    } });
                }
            });
        }

        @JavascriptInterface
        public void stopSpeaking() {
            if (!ours()) return;
            handler.post(new Runnable() { @Override public void run() { if (voice != null) voice.stop(); } });
        }

        /** "on", "off", or "noperm" (on, but Android won't let it open itself without "Display over other apps"). */
        /** Settings → Backup → Save: Android's file picker asks where (USB stick, Downloads…), then it's written there. */
        @JavascriptInterface
        public void saveBackup(final String json, final String name) {
            if (!ours()) return;
            handler.post(new Runnable() { @Override public void run() {
                pendingBackup = json;
                Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("application/json").putExtra(Intent.EXTRA_TITLE, name);
                try { startActivityForResult(i, REQ_SAVE); }
                catch (ActivityNotFoundException e) { pendingBackup = null; backupResult("save", "nopicker", null); }
            } });
        }

        /** Automatic backup: pick the folder once (Android's folder picker); answers lyricsAutoBackup("folder", name). */
        @JavascriptInterface
        public void backupPickFolder() {
            if (!ours()) return;
            handler.post(new Runnable() { @Override public void run() {
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
                try { startActivityForResult(i, REQ_TREE); }
                catch (ActivityNotFoundException e) { autoBackupResult("folder", "nopicker", ""); }
            } });
        }

        /** The automatic backup folder's name, "" if none, "?" if it can't be reached right now. */
        @JavascriptInterface
        public String backupFolder() { if (!ours()) return ""; return AutoBackup.folderName(MainActivity.this); }

        @JavascriptInterface
        public void backupForget() { if (!ours()) return; AutoBackup.forget(MainActivity.this); }

        /** Writes an automatic backup; answers lyricsAutoBackup("write", status, detail). */
        @JavascriptInterface
        public void autoBackup(final String json, final String stamp) {
            if (!ours()) return;
            new Thread(new Runnable() { @Override public void run() {
                final String why = AutoBackup.write(MainActivity.this, json, stamp, 4);
                handler.post(new Runnable() { @Override public void run() { autoBackupResult("write", why == null ? "ok" : why, ""); } });
            } }).start();
        }

        /** When the copy kept inside the app was written (ms), or 0. */
        @JavascriptInterface
        public double localBackupTime() { if (!ours()) return 0; return AutoBackup.localTime(MainActivity.this); }

        /** Restores from the copy kept inside the app: answers lyricsBackupResult("open", ...). */
        @JavascriptInterface
        public void openLocalBackup() {
            if (!ours()) return;
            new Thread(new Runnable() { @Override public void run() {
                final String body = AutoBackup.readLocal(MainActivity.this);
                handler.post(new Runnable() { @Override public void run() { backupResult("open", body == null ? "error" : "ok", body); } });
            } }).start();
        }

        /** Settings → Backup → Restore: pick a backup file; its text goes back to the page. */
        @JavascriptInterface
        public void openBackup() {
            if (!ours()) return;
            handler.post(new Runnable() { @Override public void run() {
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
                try { startActivityForResult(i, REQ_OPEN); }
                catch (ActivityNotFoundException e) { backupResult("open", "nopicker", null); }
            } });
        }

        /** For "Save data: Auto": whether Android counts the current connection as metered (a phone hotspot usually is). */
        /** Voice commands: whether this radio has a speech recognizer at all. */
        @JavascriptInterface
        public boolean canListen() { if (!ours()) return false; return VoiceInput.available(MainActivity.this); }

        /** Listen once; asks for the microphone the first time. Results go to window.lyricsVoice. */
        /** Steering-wheel buttons: the key codes the page handles (comma-separated) and whether to report any
         *  button pressed (learning). Every other button keeps doing what it did before. */
        /** The page asks again how much the keyboard covers (when a search box is tapped). */
        @JavascriptInterface
        public void keyboardCheck() {
            if (!ours()) return;
            handler.post(new Runnable() { @Override public void run() { kbCheck(true); } });
        }

        @JavascriptInterface
        public void setKeys(final String codes, final boolean learn) {
            if (!ours()) return;
            handler.post(new Runnable() { @Override public void run() {
                keysMapped.clear();
                for (String c : (codes == null ? "" : codes).split(",")) {
                    try { if (c.trim().length() > 0) keysMapped.add(Integer.valueOf(c.trim())); } catch (NumberFormatException ignored) { }
                }
                keyLearn = learn;
            } });
        }

        @JavascriptInterface
        public void listen() { if (!ours()) return; handler.post(new Runnable() { @Override public void run() { startListening(); } }); }

        @JavascriptInterface
        public void stopListening() {
            if (!ours()) return;
            handler.post(new Runnable() { @Override public void run() { if (voiceIn != null) voiceIn.stop(); } });
        }

        /** Truck gauges: paired Bluetooth devices as JSON, or "perm" (asks for Bluetooth), "off", "nobt". */
        @JavascriptInterface
        public String obdDevices() {
            if (!ours()) return "";
            if (Build.VERSION.SDK_INT >= 31 && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
                handler.post(new Runnable() { @Override public void run() {
                    requestPermissions(new String[] { Manifest.permission.BLUETOOTH_CONNECT }, REQ_BT);
                } });
                return "perm";
            }
            return ObdLink.devices();
        }

        @JavascriptInterface
        public void obdConnect(final String addr) {
            if (!ours()) return;
            handler.post(new Runnable() { @Override public void run() {
                if (obd == null) obd = new ObdLink(new ObdLink.Out() {
                    @Override public void js(final String script) {
                        handler.post(new Runnable() { @Override public void run() { runJs(script); } });
                    }
                });
                obd.connect(addr);
            } });
        }

        @JavascriptInterface
        public void obdClear() {
            if (!ours()) return;
            handler.post(new Runnable() { @Override public void run() { if (obd != null) obd.clearCodes(); } });
        }

        @JavascriptInterface
        public void obdStop() {
            if (!ours()) return;
            handler.post(new Runnable() { @Override public void run() { if (obd != null) obd.stop(); } });
        }

        @JavascriptInterface
        public void youtube(final String url) {
            if (!ours()) return;
            handler.post(new Runnable() { @Override public void run() {
                YouTubeLauncher.open(MainActivity.this, url, new YouTubeLauncher.Done() {
                    @Override public void done(String how) { runJs("window.lyricsYouTube&&lyricsYouTube('" + how + "')"); }
                });
            } });
        }

        // YouTube in a window on the player (signed out); see YouTubeWindow.
        @JavascriptInterface
        public void ytShow(final String url, final double x, final double y, final double w, final double h, final double dpr) {
            if (!ours()) return;
            handler.post(new Runnable() { @Override public void run() {
                if (ytWin == null) ytWin = new YouTubeWindow(MainActivity.this, rootView, new YouTubeWindow.Host() {
                    @Override public void signIn() { runJs("window.lyricsYtSignIn&&lyricsYtSignIn()"); }
                });
                ytWin.show(url, (float) x, (float) y, (float) w, (float) h, (float) dpr);
            } });
        }

        @JavascriptInterface
        public void ytMove(final double x, final double y, final double w, final double h, final double dpr) {
            if (!ours()) return;
            handler.post(new Runnable() { @Override public void run() { if (ytWin != null) ytWin.move((float) x, (float) y, (float) w, (float) h, (float) dpr); } });
        }

        @JavascriptInterface
        public void ytHide() {
            if (!ours()) return;
            handler.post(new Runnable() { @Override public void run() { if (ytWin != null) ytWin.hide(); } });
        }

        // Google search in the same kind of window (any site, signed out); the page's Google tab.
        @JavascriptInterface
        public void webShow(final String url, final double x, final double y, final double w, final double h, final double dpr) {
            if (!ours()) return;
            handler.post(new Runnable() { @Override public void run() {
                if (webWin == null) webWin = new YouTubeWindow(MainActivity.this, rootView, new YouTubeWindow.Host() {
                    @Override public void signIn() { runJs("window.lyricsWebSignIn&&lyricsWebSignIn()"); }
                }, "https://www.google.com/", true);
                webWin.show(url, (float) x, (float) y, (float) w, (float) h, (float) dpr);
            } });
        }

        @JavascriptInterface
        public void webMove(final double x, final double y, final double w, final double h, final double dpr) {
            if (!ours()) return;
            handler.post(new Runnable() { @Override public void run() { if (webWin != null) webWin.move((float) x, (float) y, (float) w, (float) h, (float) dpr); } });
        }

        @JavascriptInterface
        public void webHide() {
            if (!ours()) return;
            handler.post(new Runnable() { @Override public void run() { if (webWin != null) webWin.hide(); } });
        }

        @JavascriptInterface
        public void webNav(final String what) {
            if (!ours()) return;
            handler.post(new Runnable() { @Override public void run() { if (webWin != null) webWin.nav(what); } });
        }

        @JavascriptInterface
        public void ytNav(final String what) {
            if (!ours()) return;
            handler.post(new Runnable() { @Override public void run() { if (ytWin != null) ytWin.nav(what); } });
        }

        @JavascriptInterface
        public void youtubeClose() {
            if (!ours()) return;
            handler.post(new Runnable() { @Override public void run() { try { finishActivity(YouTubeLauncher.REQ_YT); } catch (Exception e) { } } });
        }

        /** The radio's media volume, the one the knob turns: {"cur":14,"max":40}. */
        @JavascriptInterface
        public String radioVolume() {
            if (!ours()) return "";
            try {
                android.media.AudioManager am = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
                watchVolume();
                return "{\"cur\":" + am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC) + ",\"max\":" + am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC) + "}";
            } catch (Exception e) { return ""; }
        }

        /** Sets the radio's media volume (0 to max from radioVolume). */
        @JavascriptInterface
        public void setRadioVolume(int level) {
            if (!ours()) return;
            try {
                android.media.AudioManager am = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
                int max = am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC);
                am.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, Math.max(0, Math.min(max, level)), 0);
            } catch (Exception ignored) { }
        }

        /** Tune button: Bass / Mid / Treble / Bass boost for the radio's sound. JSON from the page. */
        @JavascriptInterface
        public void tuneSet(String json) {
            if (!ours()) return;
            synchronized (MainActivity.this) { if (tune == null) tune = new Tune(MainActivity.this); }
            tune.set(json);
        }

        /** What the radio's equalizer supports (bands, range, whether it reaches all sound). */
        @JavascriptInterface
        public String tuneInfo() {
            if (!ours()) return "";
            synchronized (MainActivity.this) { if (tune == null) tune = new Tune(MainActivity.this); }
            return tune.info();
        }

        /** Tune → Import: pick any file; it goes back to the page as base64 (presets can be binary, e.g. Winamp .eqf). */
        @JavascriptInterface
        public void openFileB64() {
            if (!ours()) return;
            handler.post(new Runnable() { @Override public void run() {
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
                try { startActivityForResult(i, REQ_FILE); }
                catch (ActivityNotFoundException e) { runJs("window.lyricsFileResult&&lyricsFileResult('nopicker','','')"); }
            } });
        }

        /** Tune → Fader: the radio's apps (name and package), so you can pick its sound / DSP app once. */
        @JavascriptInterface
        public String launcherApps() {
            if (!ours()) return "";
            org.json.JSONArray out = new org.json.JSONArray();
            try {
                android.content.pm.PackageManager pm = getPackageManager();
                Intent q = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
                for (android.content.pm.ResolveInfo r : pm.queryIntentActivities(q, 0)) {
                    String pkg = r.activityInfo.packageName;
                    if (pkg.equals(getPackageName())) continue;
                    org.json.JSONObject o = new org.json.JSONObject();
                    o.put("pkg", pkg); o.put("cls", r.activityInfo.name); o.put("name", String.valueOf(r.loadLabel(pm)));
                    out.put(o);
                }
            } catch (Exception ignored) { }
            return out.toString();
        }

        /** Opens one of the radio's apps (from launcherApps). */
        @JavascriptInterface
        public boolean openApp(String pkg, String cls) {
            if (!ours()) return false;
            try {
                Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                        .setClassName(pkg, cls).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i); return true;
            } catch (Exception e) {
                try { Intent i = getPackageManager().getLaunchIntentForPackage(pkg); if (i == null) return false; startActivity(i); return true; }
                catch (Exception e2) { return false; }
            }
        }

        /** Opens the radio's own equalizer screen, if it has one. */
        @JavascriptInterface
        public boolean tuneSystem() {
            if (!ours()) return false;
            Intent i = new Intent(android.media.audiofx.AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL);
            i.putExtra(android.media.audiofx.AudioEffect.EXTRA_AUDIO_SESSION, 0);
            i.putExtra(android.media.audiofx.AudioEffect.EXTRA_PACKAGE_NAME, getPackageName());
            i.putExtra(android.media.audiofx.AudioEffect.EXTRA_CONTENT_TYPE, android.media.audiofx.AudioEffect.CONTENT_TYPE_MUSIC);
            try { startActivity(i); return true; } catch (Exception e) { return false; }
        }

        /** Screen brightness for this app's window, 0.01-1, or below 0 to follow the system setting. */
        @JavascriptInterface
        public void setBrightness(final float level) {
            if (!ours()) return;
            handler.post(new Runnable() {
                @Override
                public void run() {
                    android.view.WindowManager.LayoutParams lp = getWindow().getAttributes();
                    lp.screenBrightness = level < 0 ? android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE : Math.max(0.01f, Math.min(1f, level));
                    getWindow().setAttributes(lp);
                }
            });
        }

        @JavascriptInterface
        public boolean metered() {
            if (!ours()) return false;
            try {
                android.net.ConnectivityManager cm = (android.net.ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
                return cm != null && cm.isActiveNetworkMetered();
            } catch (Exception e) { return false; }
        }

        @JavascriptInterface
        public String autoStart() {
            if (!ours()) return "";
            if (!BootReceiver.autoStart(MainActivity.this)) return "off";
            return BootReceiver.canOpenItself(MainActivity.this) ? "on" : "noperm";
        }

        @JavascriptInterface
        public void setAutoStart(final boolean on) {
            if (!ours()) return;
            BootReceiver.prefs(MainActivity.this).edit().putBoolean("autoStart", on).apply();
            if (on && !BootReceiver.canOpenItself(MainActivity.this)) handler.post(new Runnable() { @Override public void run() { askOverlayPermission(); } });
        }

        @JavascriptInterface
        public boolean resumeMusic() { if (!ours()) return false; return BootReceiver.resumeMusic(MainActivity.this); }

        @JavascriptInterface
        public void setResumeMusic(boolean on) { if (!ours()) return; BootReceiver.prefs(MainActivity.this).edit().putBoolean("resumeMusic", on).apply(); }

        /** True once, if the radio starting up opened the app in the last two minutes. */
        @JavascriptInterface
        public boolean startedAtBoot() {
            if (!ours()) return false;
            boolean b = bootAt > 0 && System.currentTimeMillis() - bootAt < 120000;
            bootAt = 0;
            return b;
        }

        /** Settings: how big the web cache is (reported to lyricsCacheInfo), or empty it now. */
        @JavascriptInterface
        public void cacheInfo() { if (!ours()) return; handler.post(new Runnable() { @Override public void run() { cacheCheck(false); } }); }

        @JavascriptInterface
        public void cacheClear() { if (!ours()) return; handler.post(new Runnable() { @Override public void run() { cacheCheck(true); } }); }

        @JavascriptInterface
        public String overlay() {
            if (!ours()) return "";
            if (!overlay.enabled()) return "off";
            return LyricsOverlay.permitted(MainActivity.this) ? "on" : "noperm";
        }

        @JavascriptInterface
        public void setOverlay(final boolean on) {
            if (!ours()) return;
            handler.post(new Runnable() { @Override public void run() {
                overlay.setEnabled(on);
                if (on && !LyricsOverlay.permitted(MainActivity.this)) askOverlayPermission();
            } });
        }
    }

    private void startListening() {
        if (Build.VERSION.SDK_INT >= 23 && checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[] { Manifest.permission.RECORD_AUDIO }, REQ_MIC);
            return;
        }
        if (voice != null) voice.stop();                                   // don't listen to ourselves
        if (voiceIn == null) voiceIn = new VoiceInput(this, new VoiceInput.Out() {
            @Override public void js(String script) { runJs(script); }
            @Override public void ended() { if (media != null) media.voiceDone(); }
        });
        voiceIn.start();
    }

    /** The steering-wheel / radio voice button, when the radio passes it to the app on screen. */
    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        int k = e.getKeyCode();
        // Buttons given an action in Settings → Steering-wheel buttons (never Back or the volume keys):
        // the page gets the press on release, with whether it was held (0.6 s or more).
        boolean reserved = k == KeyEvent.KEYCODE_BACK || k == KeyEvent.KEYCODE_VOLUME_UP || k == KeyEvent.KEYCODE_VOLUME_DOWN
                || k == KeyEvent.KEYCODE_VOLUME_MUTE || k == KeyEvent.KEYCODE_HOME || k == KeyEvent.KEYCODE_POWER || k == KeyEvent.KEYCODE_UNKNOWN
                // typing keys stay with the keyboard
                || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER || k == KeyEvent.KEYCODE_DEL || k == KeyEvent.KEYCODE_FORWARD_DEL
                || k == KeyEvent.KEYCODE_TAB || k == KeyEvent.KEYCODE_SPACE || k == KeyEvent.KEYCODE_ESCAPE
                || (k >= KeyEvent.KEYCODE_0 && k <= KeyEvent.KEYCODE_9) || (k >= KeyEvent.KEYCODE_A && k <= KeyEvent.KEYCODE_Z);
        if (!reserved && (keyLearn || keysMapped.contains(k))) {
            if (e.getAction() == KeyEvent.ACTION_DOWN) {
                if (e.getRepeatCount() == 0) keyDownAt.put(k, e.getEventTime());
            } else if (e.getAction() == KeyEvent.ACTION_UP) {
                Long d = keyDownAt.get(k);
                keyDownAt.remove(k);
                boolean held = d != null && e.getEventTime() - d >= 600;
                runJs("window.lyricsKey&&lyricsKey(" + k + "," + JSONObject.quote(KeyEvent.keyCodeToString(k)) + "," + held + ")");
            }
            return true;
        }
        if (k == KeyEvent.KEYCODE_VOICE_ASSIST || k == KeyEvent.KEYCODE_SEARCH) {
            if (e.getAction() == KeyEvent.ACTION_UP && VoiceInput.available(this)) startListening();
            return true;
        }
        return super.dispatchKeyEvent(e);
    }

    private void autoBackupResult(String kind, String status, String detail) {
        runJs("window.lyricsAutoBackup&&lyricsAutoBackup(" + JSONObject.quote(kind) + "," + JSONObject.quote(status) + "," + JSONObject.quote(detail) + ")");
    }

    private void backupResult(String kind, String status, String body) {
        runJs("window.lyricsBackupResult&&lyricsBackupResult(" + JSONObject.quote(kind) + "," + JSONObject.quote(status) + "," +
              (body == null ? "null" : JSONObject.quote(body)) + ")");
    }

    @Override
    protected void onActivityResult(final int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == YouTubeLauncher.REQ_YT) { runJs("window.lyricsYouTubeClosed&&lyricsYouTubeClosed()"); return; }
        if (requestCode == REQ_TREE) {
            final Uri tree = resultCode == RESULT_OK && data != null ? data.getData() : null;
            if (tree == null) { autoBackupResult("folder", "cancel", ""); return; }
            new Thread(new Runnable() { @Override public void run() {
                final boolean ok = AutoBackup.remember(MainActivity.this, tree);
                final String name = ok ? AutoBackup.folderName(MainActivity.this) : "";
                handler.post(new Runnable() { @Override public void run() { autoBackupResult("folder", ok ? "ok" : "error", name); } });
            } }).start();
            return;
        }
        if (requestCode == REQ_FILE) {
            final Uri uri = resultCode == RESULT_OK && data != null ? data.getData() : null;
            if (uri == null) { runJs("window.lyricsFileResult&&lyricsFileResult('cancel','','')"); return; }
            new Thread(new Runnable() { @Override public void run() {
                String st = "ok", b64 = "", name = "";
                try {
                    InputStream in = getContentResolver().openInputStream(uri);
                    if (in == null) throw new Exception("no stream");
                    ByteArrayOutputStream buf = new ByteArrayOutputStream();
                    try {
                        byte[] b = new byte[8192]; int n;
                        while ((n = in.read(b)) > 0) { buf.write(b, 0, n); if (buf.size() > 1024 * 1024) throw new Exception("too big"); }
                    } finally { in.close(); }
                    b64 = android.util.Base64.encodeToString(buf.toByteArray(), android.util.Base64.NO_WRAP);
                    String last = uri.getLastPathSegment();
                    name = last == null ? "" : last.replaceAll("^.*[/:]", "");
                } catch (Exception e) { st = "error"; }
                final String js = "window.lyricsFileResult&&lyricsFileResult(" + org.json.JSONObject.quote(st) + "," + org.json.JSONObject.quote(b64) + "," + org.json.JSONObject.quote(name) + ")";
                handler.post(new Runnable() { @Override public void run() { runJs(js); } });
            } }).start();
            return;
        }
        if (requestCode != REQ_SAVE && requestCode != REQ_OPEN) return;
        final String kind = requestCode == REQ_SAVE ? "save" : "open";
        final Uri uri = resultCode == RESULT_OK && data != null ? data.getData() : null;
        final String json = pendingBackup;
        pendingBackup = null;
        if (uri == null || (requestCode == REQ_SAVE && json == null)) { backupResult(kind, "cancel", null); return; }
        new Thread(new Runnable() { @Override public void run() {
            String status = "ok", body = null;
            try {
                if (requestCode == REQ_SAVE) {
                    OutputStream out = getContentResolver().openOutputStream(uri);
                    if (out == null) throw new Exception("no stream");
                    try { out.write(json.getBytes("UTF-8")); } finally { out.close(); }
                } else {
                    InputStream in = getContentResolver().openInputStream(uri);
                    if (in == null) throw new Exception("no stream");
                    ByteArrayOutputStream buf = new ByteArrayOutputStream();
                    try {
                        byte[] b = new byte[16384]; int n;
                        while ((n = in.read(b)) > 0) { buf.write(b, 0, n); if (buf.size() > 20 * 1024 * 1024) throw new Exception("too big"); }
                    } finally { in.close(); }
                    body = buf.toString("UTF-8");
                }
            } catch (Exception e) { status = "error"; }
            final String st = status, bd = body;
            handler.post(new Runnable() { @Override public void run() { backupResult(kind, st, bd); } });
        } }).start();
    }

    /** Android's "Display over other apps" switch for this app. */
    private void askOverlayPermission() {
        if (Build.VERSION.SDK_INT < 23) return;
        try {
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())));
        } catch (ActivityNotFoundException e) {
            try { startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)); }
            catch (ActivityNotFoundException ignored) { }
        }
    }

    /** While the strip is up, keep the page following Spotify (its own timers slow down in the background). */
    private final Runnable overlayTick = new Runnable() {
        @Override public void run() {
            if (overlay == null || !overlay.isShowing()) return;
            runJs("window.lyricsTick&&lyricsTick()");
            handler.postDelayed(this, TICK_MS);
        }
    };

    @Override
    protected void onStart() {
        super.onStart();
        stopped = false;
        handler.removeCallbacks(overlayTick);
        if (overlay != null) overlay.hide();
    }

    /* ---------- Opened again while running ---------- */

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        takeBoot(intent);
    }

    /* ---------- Opened by the radio starting up ---------- */

    private long bootAt = 0;

    /* Radios that sleep instead of shutting down (most of them, this one included) never send BOOT_COMPLETED
       when the truck starts: they wake up to their own home screen with this app still running behind it.
       So while the app is running it listens for the screen coming back on after being off for over a
       minute (the truck being started again, not the DIMN button) and comes back to the front itself,
       a couple of seconds later and once more a few seconds after that, since the radio's own home screen
       can come up late. Uses the same "Open when the truck starts" setting and permission as start-up. */
    private android.content.BroadcastReceiver wakeWatch;
    private long screenOffAt = 0;
    private int wakeTries = 0;
    private final Runnable wakeFront = new Runnable() {
        @Override public void run() {
            if (resumed || wakeTries <= 0) return;
            wakeTries--;
            try {
                startActivity(new Intent(MainActivity.this, MainActivity.class)
                        .putExtra(BootReceiver.EXTRA_BOOT, wakeTries == 1)   // the page resumes Spotify once, not twice
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | Intent.FLAG_ACTIVITY_SINGLE_TOP));
            } catch (Exception ignored) { }
            if (wakeTries > 0) handler.postDelayed(this, 4500);
        }
    };

    private void watchWake() {
        if (wakeWatch != null) return;
        wakeWatch = new android.content.BroadcastReceiver() {
            @Override public void onReceive(android.content.Context c, Intent i) {
                String a = i.getAction();
                if (Intent.ACTION_SCREEN_OFF.equals(a)) { screenOffAt = System.currentTimeMillis(); handler.removeCallbacks(wakeFront); return; }
                if (!Intent.ACTION_SCREEN_ON.equals(a)) return;
                long off = screenOffAt == 0 ? 0 : System.currentTimeMillis() - screenOffAt;
                screenOffAt = 0;
                if (off < 60000 || resumed) return;
                if (!BootReceiver.autoStart(MainActivity.this) || !BootReceiver.canOpenItself(MainActivity.this)) return;
                wakeTries = 2;
                handler.removeCallbacks(wakeFront);
                handler.postDelayed(wakeFront, 2500);
            }
        };
        android.content.IntentFilter f = new android.content.IntentFilter(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_SCREEN_OFF);
        try {
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(wakeWatch, f, android.content.Context.RECEIVER_EXPORTED);
            else registerReceiver(wakeWatch, f);
        } catch (Exception e) { wakeWatch = null; }
    }

    /* Start-up guard: the radio's own start-up list (Spotify, say) can open other apps a few seconds after
       this one, and the last to open ends up on top. For 30 s after the truck starts, come back to the front
       if something else takes over (up to 4 times), unless you touched this app first: then switching away
       is your choice and it's left alone. */
    private long guardUntil = 0;
    private boolean stopped = true;
    private int guardLeft = 0;
    private final Runnable guardFront = new Runnable() {
        @Override public void run() {
            if (resumed || !stopped || guardLeft <= 0 || System.currentTimeMillis() > guardUntil) return;
            if (!BootReceiver.canOpenItself(MainActivity.this)) return;
            guardLeft--;
            try {
                startActivity(new Intent(MainActivity.this, MainActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | Intent.FLAG_ACTIVITY_SINGLE_TOP));
            } catch (Exception ignored) { }
        }
    };
    private void startGuard() {
        guardUntil = System.currentTimeMillis() + 30000;
        guardLeft = 4;
        handler.removeCallbacks(guardFront);
        handler.postDelayed(guardFront, 6000);     // in case the other app came up before this one did
    }
    @Override
    public boolean dispatchTouchEvent(android.view.MotionEvent ev) {
        if (guardUntil != 0) { guardUntil = 0; handler.removeCallbacks(guardFront); }
        return super.dispatchTouchEvent(ev);
    }

    private void takeBoot(Intent intent) {
        if (intent == null || !intent.getBooleanExtra(BootReceiver.EXTRA_BOOT, false)) return;
        intent.removeExtra(BootReceiver.EXTRA_BOOT);                       // not again after a rotation
        bootAt = System.currentTimeMillis();
        startGuard();
        runJs("window.lyricsBooted&&lyricsBooted()");                    // already open (radio woke): tell the page
    }

    /* ---------- App updates ---------- */

    private final Runnable periodicCheck = new Runnable() {
        @Override public void run() {
            Updater.check(MainActivity.this, false, MainActivity.this);
            handler.postDelayed(this, UPDATE_CHECK_MS);
        }
    };

    @Override
    public void onUpdateReady() {
        handler.post(new Runnable() { @Override public void run() { maybeInstallUpdate(false); } });
    }

    /**
     * Installs a downloaded update at a sensible moment. A silent update closes the app, so it waits
     * until the app is in the background (or, if the app is never left, a day). An update Android has
     * to ask about is offered while the app is on screen, at most once an hour, so it never nags.
     */
    private void maybeInstallUpdate(boolean goingToBackground) {
        File apk = Updater.readyApk(this);
        if (apk == null) { updateReadySince = 0; return; }
        long now = System.currentTimeMillis();
        if (updateReadySince == 0) updateReadySince = now;
        if (Updater.canUpdateSilently(this)) {
            if (goingToBackground || !resumed || now - updateReadySince > FORCE_AFTER_MS) Updater.install(this, apk);
        } else if (resumed && now - Updater.prefs(this).getLong("lastInstall", 0) > PROMPT_EVERY_MS) {
            Updater.install(this, apk);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        if (media != null) media.resumed();
        if (songWatch != null) { songWatch.start(); runJs("window.lyricsSongWatchRow&&lyricsSongWatchRow()"); }
        maybeInstallUpdate(false);
        Updater.check(this, false, this);
    }

    @Override
    protected void onPause() {
        resumed = false;
        super.onPause();
    }

    @Override
    protected void onStop() {
        super.onStop();
        stopped = true;
        if (guardLeft > 0 && System.currentTimeMillis() < guardUntil) {   // another app covered this one right after start-up
            handler.removeCallbacks(guardFront);                          // (not a permission box: that only pauses it)
            handler.postDelayed(guardFront, 2000);
        }
        if (overlay != null && overlay.enabled() && !isFinishing()) {
            runJs("window.lyricsResync&&lyricsResync()");
            overlay.show();
            handler.removeCallbacks(overlayTick);
            handler.postDelayed(overlayTick, TICK_MS);
        }
        maybeInstallUpdate(true);
        if (System.currentTimeMillis() - cacheCheckedAt > CACHE_EVERY_MS) cacheCheck(false);
    }

    /** Returns true if the app handled the URL itself (the WebView should not load it). */
    private boolean handleUrl(Uri uri) {
        String scheme = uri.getScheme() == null ? "" : uri.getScheme();

        if (scheme.equals("intent")) {
            // The page's Maps button sends an intent: link. Open the app, or fall back to the web page.
            try {
                Intent intent = Intent.parseUri(uri.toString(), Intent.URI_INTENT_SCHEME);
                intent.addCategory(Intent.CATEGORY_BROWSABLE);
                intent.setComponent(null);
                intent.setSelector(null);
                try {
                    startActivity(intent);
                } catch (ActivityNotFoundException e) {
                    String fallback = intent.getStringExtra("browser_fallback_url");
                    if (fallback != null) openExternal(Uri.parse(fallback));
                }
            } catch (URISyntaxException ignored) { }
            return true;
        }

        if (scheme.equals("http") || scheme.equals("https")) {
            String host = uri.getHost() == null ? "" : uri.getHost();
            String path = uri.getPath() == null ? "" : uri.getPath();
            // Google Maps web links open in the Maps app if it's installed.
            if ((host.equals("www.google.com") || host.equals("google.com")) && path.startsWith("/maps")) {
                openExternal(uri);
                return true;
            }
            return false;   // everything else (the lyrics page, Spotify's login) stays inside the app
        }

        if (scheme.equals("comgooglemaps") || scheme.equals("geo") || scheme.equals("google.navigation")
                || scheme.equals("mailto") || scheme.equals("tel") || scheme.equals("market")) {
            openExternal(uri);
            return true;
        }
        return true;   // block anything unexpected
    }

    private void openExternal(Uri uri) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE));
        } catch (ActivityNotFoundException ignored) { }
    }

    private void showOffline() {
        loadFailed = true;
        web.loadDataWithBaseURL(null, OFFLINE_HTML, "text/html", "UTF-8", null);
        handler.removeCallbacks(retry);
        handler.postDelayed(retry, RETRY_MS);
    }

    private static final int LAYOUT_BEHIND_BARS = View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN;

    @SuppressWarnings("deprecation")
    private void layOutBehindBars() {
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
        } else {
            getWindow().getDecorView().setSystemUiVisibility(LAYOUT_BEHIND_BARS);
        }
        if (Build.VERSION.SDK_INT >= 28) {
            WindowManager.LayoutParams lp = getWindow().getAttributes();
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            getWindow().setAttributes(lp);
        }
    }

    @SuppressWarnings("deprecation")
    private void hideSystemBars(boolean hide) {
        View decor = getWindow().getDecorView();
        decor.setSystemUiVisibility(hide
                ? View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                  | View.SYSTEM_UI_FLAG_FULLSCREEN | LAYOUT_BEHIND_BARS
                : LAYOUT_BEHIND_BARS);
        if (!hide) layOutBehindBars();
    }

    /** Back never closes the app: it just steps out of full screen, or sends the app to the background. */
    @SuppressWarnings("deprecation")
    @Override
    public void onBackPressed() {
        if (customView != null) {
            web.getWebChromeClient().onHideCustomView();
        } else if (ytWin != null && ytWin.back()) {
            // stepped back inside the YouTube window
        } else if (webWin != null && webWin.back()) {
            // stepped back inside the Google window
        } else if (!onOurPage && !loadFailed && web != null) {
            // another site took over the window (a link): Back returns to the app
            if (web.canGoBack()) web.goBack(); else web.loadUrl(START_URL);
        } else {
            moveTaskToBack(true);
        }
    }

    /** Tells the page whenever the radio's media volume changes (the knob, steering-wheel buttons, the slider). */
    private void watchVolume() {
        if (volWatch != null) return;
        handler.post(new Runnable() { @Override public void run() {
            if (volWatch != null) return;
            volWatch = new android.content.BroadcastReceiver() {
                @Override public void onReceive(android.content.Context c, Intent i) {
                    if (i.getIntExtra("android.media.EXTRA_VOLUME_STREAM_TYPE", -1) != android.media.AudioManager.STREAM_MUSIC) return;
                    try {
                        android.media.AudioManager am = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
                        runJs("window.lyricsRadioVol&&lyricsRadioVol(" + am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC) + ","
                                + am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC) + ")");
                    } catch (Exception ignored) { }
                }
            };
            android.content.IntentFilter f = new android.content.IntentFilter("android.media.VOLUME_CHANGED_ACTION");
            try {
                if (Build.VERSION.SDK_INT >= 33) registerReceiver(volWatch, f, android.content.Context.RECEIVER_EXPORTED);
                else registerReceiver(volWatch, f);
            } catch (Exception e) { volWatch = null; }
        } });
    }

    @Override
    protected void onDestroy() {
        if (volWatch != null) { try { unregisterReceiver(volWatch); } catch (Exception ignored) { } volWatch = null; }
        if (wakeWatch != null) { try { unregisterReceiver(wakeWatch); } catch (Exception ignored) { } wakeWatch = null; }
        handler.removeCallbacksAndMessages(null);
        if (overlay != null) overlay.hide();
        if (media != null) { media.destroy(); media = null; }
        if (songWatch != null) { songWatch.stop(); songWatch = null; }
        if (voice != null) { voice.shutdown(); voice = null; }
        if (voiceIn != null) { voiceIn.destroy(); voiceIn = null; }
        if (obd != null) { obd.stop(); obd = null; }
        if (tune != null) { tune.release(); tune = null; }
        if (ytWin != null) { ytWin.destroy(); ytWin = null; }
        if (webWin != null) { webWin.destroy(); webWin = null; }
        if (web != null) { web.destroy(); web = null; }
        super.onDestroy();
    }
}
