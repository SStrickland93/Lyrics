package com.sstrickland.lyrics;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * Fetches a page for the web app when the radio's browser can't (the Sports panel's ESPN data, NHTSA recalls, lyrics translation and the News panel's feeds:
 * on some head units the WebView's own request fails with "Failed to fetch"). Only hosts on the
 * list below are allowed, so the page can't use this to reach anything else.
 */
final class WebFetch {
    interface Done { void result(int status, String body, String error); }

    private static final String[] ALLOWED = { "https://site.api.espn.com/", "https://api.nhtsa.gov/recalls/", "https://api.mymemory.translated.net/get?", "https://api.rss2json.com/v1/api.json?", "https://raw.githubusercontent.com/PokemonTCG/pokemon-tcg-data/master/", "https://api.tcgdex.net/v2/", "https://db.ygoprodeck.com/api/v7/" };

    static boolean allowed(String url) {
        if (url == null) return false;
        for (String a : ALLOWED) if (url.startsWith(a)) return true;
        return false;
    }

    static void get(final String url, final String userAgent, final Done done) {
        if (!allowed(url)) { done.result(0, "", "address not allowed"); return; }
        new Thread(new Runnable() { @Override public void run() {
            HttpURLConnection c = null;
            try {
                c = (HttpURLConnection) new URL(url).openConnection();
                c.setConnectTimeout(15000);
                c.setReadTimeout(20000);
                c.setRequestProperty("User-Agent", userAgent);
                c.setRequestProperty("Accept", "application/json");
                int code = c.getResponseCode();
                InputStream is = code < 400 ? c.getInputStream() : c.getErrorStream();
                ByteArrayOutputStream b = new ByteArrayOutputStream();
                if (is != null) {
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = is.read(buf)) > 0) b.write(buf, 0, n);
                    is.close();
                }
                done.result(code, new String(b.toByteArray(), StandardCharsets.UTF_8), null);
            } catch (Exception e) {
                String m = e.getMessage();
                done.result(0, "", e.getClass().getSimpleName() + (m == null ? "" : ": " + m));
            } finally {
                if (c != null) c.disconnect();
            }
        } }, "web-fetch").start();
    }
}
