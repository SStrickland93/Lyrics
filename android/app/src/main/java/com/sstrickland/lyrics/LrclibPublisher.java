package com.sstrickland.lyrics;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Shares lyrics you added in the app to LRCLIB (lrclib.net), so they work everywhere.
 * LRCLIB asks every publisher to solve a small proof-of-work puzzle first (its anti-spam check):
 * find a number that, added after the challenge text, gives a SHA-256 hash at or below the target.
 * The page can't send LRCLIB's publish token from the browser, so the app does it here.
 */
final class LrclibPublisher {
    interface Report { void status(String state, String message); }

    private static final String API = "https://lrclib.net/api/";

    static void publish(final String json, final String userAgent, final Report report) {
        new Thread(new Runnable() { @Override public void run() {
            try {
                JSONObject in = new JSONObject(json);
                JSONObject body = new JSONObject();
                body.put("trackName", in.getString("trackName"));
                body.put("artistName", in.getString("artistName"));
                body.put("albumName", in.optString("albumName", ""));
                body.put("duration", in.getLong("duration"));
                body.put("plainLyrics", in.getString("plainLyrics"));
                String synced = in.optString("syncedLyrics", "");
                if (in.isNull("syncedLyrics") || synced.isEmpty()) body.put("syncedLyrics", JSONObject.NULL);
                else body.put("syncedLyrics", synced);

                report.status("working", "Solving LRCLIB's anti-spam puzzle…");
                JSONObject ch = new JSONObject(post("request-challenge", null, null, userAgent, 200));
                String prefix = ch.getString("prefix");
                String nonce = solve(prefix, hex(ch.getString("target")));
                if (nonce == null) { report.status("error", "the puzzle took too long, try again"); return; }

                report.status("working", "Sending the lyrics to LRCLIB…");
                post("publish", body.toString(), prefix + ":" + nonce, userAgent, 201);
                report.status("done", "");
            } catch (Exception e) {
                String m = e.getMessage();
                report.status("error", m == null || m.isEmpty() ? "no connection" : m);
            }
        } }, "lrclib-publish").start();
    }

    /** Finds the nonce, spread over the phone's cores. Gives up after about four minutes (the challenge lasts five). */
    static String solve(final String prefix, final byte[] target) throws InterruptedException {
        final int threads = Math.max(1, Math.min(6, Runtime.getRuntime().availableProcessors()));
        final AtomicLong found = new AtomicLong(-1);
        final long deadline = System.currentTimeMillis() + 240000;
        Thread[] ts = new Thread[threads];
        for (int k = 0; k < threads; k++) {
            final int start = k;
            ts[k] = new Thread(new Runnable() { @Override public void run() {
                try {
                    MessageDigest sha = MessageDigest.getInstance("SHA-256");
                    byte[] pre = prefix.getBytes(StandardCharsets.UTF_8);
                    for (long n = start; found.get() < 0; n += threads) {
                        if ((n / threads) % 65536 == 0 && System.currentTimeMillis() > deadline) return;
                        sha.update(pre);
                        byte[] h = sha.digest(Long.toString(n).getBytes(StandardCharsets.UTF_8));
                        if (atMost(h, target)) { found.compareAndSet(-1, n); return; }
                    }
                } catch (Exception ignored) { }
            } }, "lrclib-pow-" + k);
            ts[k].start();
        }
        for (Thread t : ts) t.join();
        long n = found.get();
        return n < 0 ? null : Long.toString(n);
    }

    /** Hash <= target, compared byte by byte from the front (as LRCLIB and LRCGET do). */
    static boolean atMost(byte[] h, byte[] target) {
        for (int i = 0; i < h.length && i < target.length; i++) {
            int a = h[i] & 0xff, b = target[i] & 0xff;
            if (a < b) return true;
            if (a > b) return false;
        }
        return true;
    }

    static byte[] hex(String s) {
        byte[] out = new byte[s.length() / 2];
        for (int i = 0; i < out.length; i++) out[i] = (byte) Integer.parseInt(s.substring(i * 2, i * 2 + 2), 16);
        return out;
    }

    private static String post(String path, String json, String token, String userAgent, int want) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(API + path).openConnection();
        try {
            c.setRequestMethod("POST");
            c.setConnectTimeout(15000);
            c.setReadTimeout(30000);
            c.setRequestProperty("User-Agent", userAgent);
            c.setRequestProperty("Lrclib-Client", userAgent);
            if (token != null) c.setRequestProperty("X-Publish-Token", token);
            c.setDoOutput(true);
            byte[] out = json == null ? new byte[0] : json.getBytes(StandardCharsets.UTF_8);
            c.setRequestProperty("Content-Type", "application/json");
            c.setFixedLengthStreamingMode(out.length);
            OutputStream os = c.getOutputStream();
            os.write(out);
            os.close();
            int code = c.getResponseCode();
            InputStream is = code < 400 ? c.getInputStream() : c.getErrorStream();
            String text = read(is);
            if (code != want && !(code >= 200 && code < 300)) {
                String msg = "LRCLIB said " + code;
                try { msg = new JSONObject(text).optString("message", msg); } catch (Exception ignored) { }
                throw new Exception(msg);
            }
            return text;
        } finally {
            c.disconnect();
        }
    }

    private static String read(InputStream is) throws Exception {
        if (is == null) return "";
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = is.read(buf)) > 0) b.write(buf, 0, n);
        is.close();
        return new String(b.toByteArray(), StandardCharsets.UTF_8);
    }
}
