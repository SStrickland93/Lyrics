package com.sstrickland.lyrics;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

/* YouTube in a window on the player: a second web view laid exactly over a box the page leaves for it
   (the page sends that box's position in CSS pixels). YouTube won't load inside the page itself (it refuses
   frames), and Google doesn't allow signing in to an account inside an app's web view, so this window is
   signed out: YouTube's general Home, search and videos. Its "Sign in" opens the signed-in Chrome panel
   instead. Links that try to leave YouTube (to the YouTube app, other sites) are ignored. */
final class YouTubeWindow {
    interface Host { void signIn(); }

    private final Activity act;
    private final FrameLayout root;
    private final Host host;
    private WebView view;
    private View full;                                   // a video in full screen
    private WebChromeClient.CustomViewCallback fullDone;

    private final String home;
    private final boolean anySite;                       // the Google window: results may go to any site

    YouTubeWindow(Activity act, FrameLayout root, Host host) { this(act, root, host, "https://m.youtube.com/", false); }
    /** The same window for general web browsing (the Google tab): any http(s) site, still signed out. */
    YouTubeWindow(Activity act, FrameLayout root, Host host, String home, boolean anySite) {
        this.act = act; this.root = root; this.host = host; this.home = home; this.anySite = anySite;
    }

    @SuppressLint("SetJavaScriptEnabled")
    private void create() {
        view = new WebView(act);
        view.setBackgroundColor(Color.BLACK);
        WebSettings s = view.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setSupportMultipleWindows(false);
        s.setTextZoom(100);
        s.setMediaPlaybackRequiresUserGesture(true);
        if (Build.VERSION.SDK_INT >= 21) CookieManager.getInstance().setAcceptThirdPartyCookies(view, true);
        view.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return block(r.getUrl()); }
            @SuppressWarnings("deprecation")
            @Override public boolean shouldOverrideUrlLoading(WebView v, String url) { return block(Uri.parse(url)); }
        });
        view.setWebChromeClient(new WebChromeClient() {
            @Override public void onShowCustomView(View v, CustomViewCallback cb) {
                if (full != null) { cb.onCustomViewHidden(); return; }
                full = v; fullDone = cb;
                v.setBackgroundColor(Color.BLACK);
                root.addView(v, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            }
            @Override public void onHideCustomView() { leaveFull(); }
        });
        root.addView(view, new FrameLayout.LayoutParams(1, 1));
    }

    /** true = don't load it here. */
    private boolean block(Uri u) {
        String scheme = u.getScheme() == null ? "" : u.getScheme(), h = u.getHost() == null ? "" : u.getHost();
        if (!scheme.equals("https") && !scheme.equals("http")) return true;          // intent:, vnd.youtube: (the YouTube app)
        if (h.equals("accounts.google.com") || h.endsWith(".accounts.google.com")) { host.signIn(); return true; }
        if (anySite) return false;
        return !(h.equals("youtube.com") || h.endsWith(".youtube.com") || h.equals("youtu.be")
                 || h.endsWith(".google.com") || h.equals("google.com"));         // consent pages live on google.com
    }

    private void leaveFull() {
        if (full == null) return;
        root.removeView(full);
        full = null;
        if (fullDone != null) { try { fullDone.onCustomViewHidden(); } catch (Exception e) { } fullDone = null; }
    }

    void show(String url, float x, float y, float w, float h, float dpr) {
        if (view == null) { create(); view.loadUrl(url); }
        move(x, y, w, h, dpr);
        view.setVisibility(View.VISIBLE);
        view.onResume();
    }

    void move(float x, float y, float w, float h, float dpr) {
        if (view == null) return;
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Math.max(1, Math.round(w * dpr)), Math.max(1, Math.round(h * dpr)));
        lp.leftMargin = Math.round(x * dpr);
        lp.topMargin = Math.round(y * dpr);
        view.setLayoutParams(lp);
    }

    /** Out of sight (another screen is over it, or you closed it): pause any video, keep the page for next time. */
    void hide() {
        if (view == null) return;
        leaveFull();
        view.evaluateJavascript("document.querySelectorAll('video').forEach(function(v){v.pause()})", null);
        view.setVisibility(View.GONE);
        view.onPause();
    }

    void nav(String what) {
        if (view == null) return;
        if ("back".equals(what)) { if (view.canGoBack()) view.goBack(); }
        else if ("home".equals(what)) view.loadUrl(home);
        else if (what != null && (what.startsWith("https://") || what.startsWith("http://")) && !block(Uri.parse(what))) view.loadUrl(what);   // News: "Read article"
    }

    /** The radio's Back button: leave full screen, else go back a page. true if it did something. */
    boolean back() {
        if (full != null) { leaveFull(); return true; }
        if (view != null && view.getVisibility() == View.VISIBLE && view.canGoBack()) { view.goBack(); return true; }
        return false;
    }

    void destroy() {
        leaveFull();
        if (view != null) { root.removeView(view); view.destroy(); view = null; }
    }
}
