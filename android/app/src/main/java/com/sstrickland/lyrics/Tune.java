package com.sstrickland.lyrics;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.audiofx.AudioEffect;
import android.media.audiofx.BassBoost;
import android.media.audiofx.DynamicsProcessing;
import android.os.Build;
import android.media.audiofx.Equalizer;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.Map;

/**
 * Bass / Mid / Treble and Bass boost for everything the radio plays (the Tune button).
 *
 * Uses Android's own sound effects. They are attached to the radio's whole output (audio session 0),
 * and also to any player that announces its own session (Spotify and most players do this so that
 * equalizer apps can reach them). Some radios refuse effects on the whole output; then only players
 * that announce themselves are tuned, and info() says so.
 *
 * Bass, Mid and Treble are gains in millibels (100 = 1 dB) at about 100 Hz, 1 kHz and 8 kHz; every band
 * of the radio's equalizer gets a gain drawn smoothly between those three points, so it works whatever
 * number of bands the radio has. An imported preset adds its own curve ("curve": [[Hz, mB], ...]) under them.
 *
 * Balance (left / right) uses DynamicsProcessing, Android 9 and newer: the far side is turned down, by up to
 * 30 dB at the end of the slider, and fully off at 100. Front / rear fade is done by the radio's amplifier and
 * isn't reachable from apps.
 */
final class Tune {
    private static final int PRIORITY = 100;

    private final Context ctx;
    private final Map<Integer, Equalizer> eqs = new HashMap<>();
    private final Map<Integer, BassBoost> bbs = new HashMap<>();
    private final Map<Integer, Object> dps = new HashMap<>();   // DynamicsProcessing, kept as Object for minSdk 21
    private double[][] curve = new double[0][];
    private int balance = 0;
    private boolean on = false, globalOk = false, registered = false;
    private int bass = 0, mid = 0, treble = 0, boost = 0;
    private String lastErr = "";

    private final BroadcastReceiver sessions = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            int id = i.getIntExtra(AudioEffect.EXTRA_AUDIO_SESSION, AudioEffect.ERROR);
            if (id <= 0) return;
            if (AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION.equals(i.getAction())) {
                attach(id); apply();
            } else {
                detach(id);
            }
        }
    };

    Tune(Context c) { ctx = c.getApplicationContext(); }

    /** Takes the page's settings: {"on":true,"bass":600,"mid":0,"treble":300,"boost":500}. */
    synchronized void set(String json) {
        try {
            JSONObject o = new JSONObject(json);
            on = o.optBoolean("on", false);
            bass = clampMb(o.optInt("bass", 0));
            mid = clampMb(o.optInt("mid", 0));
            treble = clampMb(o.optInt("treble", 0));
            boost = Math.max(0, Math.min(1000, o.optInt("boost", 0)));
            balance = Math.max(-100, Math.min(100, o.optInt("balance", 0)));
            JSONArray c = o.optJSONArray("curve");
            double[][] pts = new double[c == null ? 0 : c.length()][];
            for (int i = 0; i < pts.length; i++) { JSONArray pt = c.getJSONArray(i); pts[i] = new double[] { Math.log10(Math.max(10, pt.getDouble(0))), pt.getDouble(1) }; }
            java.util.Arrays.sort(pts, new java.util.Comparator<double[]>() { @Override public int compare(double[] a, double[] b) { return Double.compare(a[0], b[0]); } });
            curve = pts;
        } catch (Exception e) { return; }
        if (on) start();
        apply();
    }

    /** What the radio supports, for the panel: {"ok":..,"global":..,"sessions":n,"bands":[Hz..],"min":mB,"max":mB,"boost":..,"err":".."} */
    synchronized String info() {
        JSONObject o = new JSONObject();
        try {
            if (on) start();
            Equalizer eq = anyEq(), temp = null;
            if (eq == null && !on) {   // not tuning yet: open one just to read the bands
                try { temp = new Equalizer(0, 0); eq = temp; } catch (Throwable t) { lastErr = String.valueOf(t.getMessage()); }
            }
            o.put("ok", eq != null);
            o.put("global", globalOk);
            o.put("sessions", eqs.size() - (globalOk ? 1 : 0));
            o.put("boost", !bbs.isEmpty());
            o.put("balance", Build.VERSION.SDK_INT >= 28);
            o.put("balanceOk", !dps.isEmpty());
            o.put("android", Build.VERSION.SDK_INT);
            o.put("err", lastErr);
            if (eq != null) {
                JSONArray bands = new JSONArray();
                for (short b = 0; b < eq.getNumberOfBands(); b++) bands.put(eq.getCenterFreq(b) / 1000);
                o.put("bands", bands);
                short[] r = eq.getBandLevelRange();
                o.put("min", r[0]); o.put("max", r[1]);
            }
            if (temp != null) temp.release();
        } catch (Exception ignored) { }
        return o.toString();
    }

    synchronized void release() {
        if (registered) { try { ctx.unregisterReceiver(sessions); } catch (Exception ignored) { } registered = false; }
        for (Integer id : eqs.keySet().toArray(new Integer[0])) detach(id);
        globalOk = false;
    }

    private void start() {
        if (!registered) {
            IntentFilter f = new IntentFilter();
            f.addAction(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION);
            f.addAction(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION);
            try {
                // Players send these to everyone, so the receiver has to accept broadcasts from other apps.
                if (android.os.Build.VERSION.SDK_INT >= 33) ctx.registerReceiver(sessions, f, Context.RECEIVER_EXPORTED);
                else ctx.registerReceiver(sessions, f);
                registered = true;
            } catch (Exception ignored) { }
        }
        if (!eqs.containsKey(0)) globalOk = attach(0);
    }

    private boolean attach(int session) {
        if (eqs.containsKey(session)) return true;
        try {
            Equalizer eq = new Equalizer(PRIORITY, session);
            eqs.put(session, eq);
        } catch (Throwable t) {
            lastErr = String.valueOf(t.getMessage());
            return false;
        }
        try { bbs.put(session, new BassBoost(PRIORITY, session)); } catch (Throwable ignored) { }
        return true;
    }

    private void detach(int session) {
        Equalizer eq = eqs.remove(session);
        BassBoost bb = bbs.remove(session);
        dpRelease(session);
        try { if (eq != null) eq.release(); } catch (Throwable ignored) { }
        try { if (bb != null) bb.release(); } catch (Throwable ignored) { }
    }

    private Equalizer anyEq() {
        Equalizer g = eqs.get(0);
        if (g != null) return g;
        for (Equalizer e : eqs.values()) return e;
        return null;
    }

    private void apply() {
        for (Map.Entry<Integer, Equalizer> en : eqs.entrySet()) {
            Equalizer eq = en.getValue();
            try {
                if (!on) { eq.setEnabled(false); continue; }
                short[] r = eq.getBandLevelRange();
                for (short b = 0; b < eq.getNumberOfBands(); b++) {
                    int g = gainAt(eq.getCenterFreq(b) / 1000.0);
                    eq.setBandLevel(b, (short) Math.max(r[0], Math.min(r[1], g)));
                }
                eq.setEnabled(true);
            } catch (Throwable ignored) { }
            applyBalance(en.getKey());
            BassBoost bb = bbs.get(en.getKey());
            if (bb != null) try {
                if (on && boost > 0 && bb.getStrengthSupported()) { bb.setStrength((short) boost); bb.setEnabled(true); }
                else bb.setEnabled(false);
            } catch (Throwable ignored) { }
        }
    }

    private void applyBalance(int session) {
        if (Build.VERSION.SDK_INT < 28) return;
        if (!on || balance == 0) { dpRelease(session); return; }
        try {
            DynamicsProcessing dp = (DynamicsProcessing) dps.get(session);
            if (dp == null) {
                DynamicsProcessing.Config cfg = new DynamicsProcessing.Config.Builder(DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                        2, false, 0, false, 0, false, 0, false).build();
                dp = new DynamicsProcessing(PRIORITY, session, cfg);
                dps.put(session, dp);
            }
            float cut = Math.abs(balance) >= 100 ? -80f : -30f * Math.abs(balance) / 100f;
            dp.setInputGainbyChannel(0, balance > 0 ? cut : 0f);   // left is turned down when balance leans right
            dp.setInputGainbyChannel(1, balance < 0 ? cut : 0f);
            dp.setEnabled(true);
        } catch (Throwable t) { lastErr = String.valueOf(t.getMessage()); dpRelease(session); }
    }

    private void dpRelease(int session) {
        Object dp = dps.remove(session);
        if (dp != null && Build.VERSION.SDK_INT >= 28) try { ((DynamicsProcessing) dp).release(); } catch (Throwable ignored) { }
    }

    /** Gain for a band: the imported curve (if any) plus Bass / Mid / Treble. */
    private int gainAt(double hz) {
        return (int) Math.round(curveAt(Math.log10(Math.max(20, hz)))) + bmtAt(hz);
    }

    private double curveAt(double x) {
        double[][] c = curve;
        if (c.length == 0) return 0;
        if (x <= c[0][0]) return c[0][1];
        if (x >= c[c.length - 1][0]) return c[c.length - 1][1];
        for (int i = 1; i < c.length; i++) if (x <= c[i][0]) {
            double f = c[i][0] == c[i - 1][0] ? 0 : (x - c[i - 1][0]) / (c[i][0] - c[i - 1][0]);
            return c[i - 1][1] + (c[i][1] - c[i - 1][1]) * f;
        }
        return 0;
    }

    /** Bass / Mid / Treble: straight lines between 100 Hz, 1 kHz and 8 kHz on a log scale. */
    private int bmtAt(double hz) {
        double x = Math.log10(Math.max(20, hz));
        double a = Math.log10(100), m = Math.log10(1000), t = Math.log10(8000);
        if (x <= a) return bass;
        if (x >= t) return treble;
        if (x <= m) return (int) Math.round(bass + (mid - bass) * (x - a) / (m - a));
        return (int) Math.round(mid + (treble - mid) * (x - m) / (t - m));
    }

    private static int clampMb(int v) { return Math.max(-1500, Math.min(1500, v)); }
}
