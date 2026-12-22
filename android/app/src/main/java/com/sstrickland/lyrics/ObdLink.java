package com.sstrickland.lyrics;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Truck gauges from an ELM327 OBD-II adapter over classic Bluetooth (the common cheap ones; pair it
 * in Android's Bluetooth settings first). Reads engine speed, road speed, coolant, fuel level, load,
 * intake air, battery voltage and the check-engine light / trouble codes (with the freeze frame: what the engine
 * was doing when the code set), and sends them to the page
 * about once a second (window.lyricsObd(json)). Only reads: it never clears codes or changes anything.
 * If the adapter can't be reached (truck off, adapter asleep), it tries again after 15 s, then waits longer
 * each time (30 s, then 1, 2, 4 and 5 minutes): each try makes the radio's Bluetooth search for the adapter, and on
 * many radios that briefly interrupts Bluetooth music from the phone. When the adapter answers but the truck
 * doesn't (key off), the link is kept and the truck is asked again every 20 s instead of reconnecting.
 */
final class ObdLink {
    interface Out { void js(String script); }

    private static final UUID SPP = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");
    private final Out out;
    private volatile boolean run;
    private volatile boolean clearReq;

    /** Asks the adapter to clear the trouble codes (mode 04) on its next cycle. */
    void clearCodes() { clearReq = true; }
    private volatile BluetoothSocket sock;
    private Thread thread;

    ObdLink(Out out) { this.out = out; }

    /** Paired devices as [{name, addr}], or "nobt" if there is no Bluetooth, or "perm" if not allowed. */
    static String devices() {
        try {
            BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter();
            if (a == null) return "nobt";
            if (!a.isEnabled()) return "off";
            Set<BluetoothDevice> set = a.getBondedDevices();
            JSONArray arr = new JSONArray();
            if (set != null) for (BluetoothDevice d : set) {
                JSONObject o = new JSONObject();
                o.put("name", d.getName() == null ? "" : d.getName());
                o.put("addr", d.getAddress());
                arr.put(o);
            }
            return arr.toString();
        } catch (SecurityException e) {
            return "perm";
        } catch (Exception e) {
            return "nobt";
        }
    }

    boolean running() { return run; }

    synchronized void connect(final String addr) {
        stop();
        run = true;
        thread = new Thread(new Runnable() { @Override public void run() { loop(addr); } }, "obd");
        thread.start();
    }

    synchronized void stop() {
        run = false;
        closeSock();
        if (thread != null) { thread.interrupt(); thread = null; }
    }

    private void closeSock() {
        BluetoothSocket s = sock;
        sock = null;
        if (s != null) try { s.close(); } catch (Exception ignored) { }
    }

    private void state(String st, String msg) {
        try {
            JSONObject o = new JSONObject();
            o.put("state", st);
            if (msg != null) o.put("msg", msg);
            send(o);
        } catch (Exception ignored) { }
    }

    private void send(JSONObject o) {
        if (!run && !"off".equals(o.optString("state"))) return;
        out.js("window.lyricsObd&&lyricsObd(" + JSONObject.quote(o.toString()) + ")");
    }

    private volatile boolean linked;

    private void loop(String addr) {
        int misses = 0;
        while (run) {
            linked = false;
            try {
                noEcu = false;
                state("connecting", null);
                session(addr);
            } catch (InterruptedException e) {
                break;
            } catch (SecurityException e) {
                state("error", "perm");
                break;
            } catch (Exception e) {
                if (run && !noEcu) state("retry", e.getMessage() == null ? "" : e.getMessage());
            } finally {
                closeSock();
            }
            misses = linked ? 0 : misses + 1;                 // couldn't reach the adapter: wait longer each time
            long wait = Math.min(300000L, 15000L << Math.min(5, Math.max(0, misses - 1)));
            try { Thread.sleep(wait); } catch (InterruptedException e) { break; }
        }
        run = false;
        state("off", null);
    }

    private boolean noEcu;
    private InputStream in;
    private OutputStream os;

    private void session(String addr) throws Exception {
        BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter();
        if (a == null || !a.isEnabled()) throw new IOException("Bluetooth is off");
        try { a.cancelDiscovery(); } catch (SecurityException ignored) { }
        BluetoothDevice d = a.getRemoteDevice(addr);
        BluetoothSocket s;
        try {
            s = d.createRfcommSocketToServiceRecord(SPP);
            sock = s;
            s.connect();
        } catch (IOException first) {
            closeSock();
            if (!run) throw new InterruptedException();
            s = d.createInsecureRfcommSocketToServiceRecord(SPP);
            sock = s;
            s.connect();
        }
        in = s.getInputStream();
        os = s.getOutputStream();
        linked = true;

        cmd("ATZ", 4000);
        cmd("ATE0", 1500); cmd("ATL0", 1500); cmd("ATS0", 1500); cmd("ATH0", 1500); cmd("ATSP0", 1500);
        String probe = cmd("0100", 12000);
        while (!clean(probe).contains("4100")) {
            // adapter is there, truck isn't answering (ignition off?): keep the link and ask again in 20 s
            noEcu = true;
            state("noecu", null);
            Thread.sleep(20000);
            if (!run) throw new InterruptedException();
            probe = cmd("0100", 12000);
        }
        noEcu = false;
        String dpn = clean(cmd("ATDPN", 1500)).replace("A", "");
        boolean can = dpn.length() > 0 && "6789".indexOf(dpn.charAt(dpn.length() - 1)) >= 0;

        int cycle = 0;
        JSONObject v = new JSONObject();
        int[] fails = new int[256];
        pid(v, "51", "fuelType", fails);                                // 1 petrol, 4 diesel, ... (for fuel economy)
        // Battery health: while the key is on but the engine isn't running, the battery voltage is read several
        // times a second (the adapter answers that itself), so the dip while the starter cranks is caught. When the
        // engine starts, the lowest reading of the last 8 s goes out as crankV, and the voltage before it as restV.
        boolean engineOff = false;
        long offSince = 0;
        java.util.ArrayDeque<double[]> volts = new java.util.ArrayDeque<>();
        while (run) {
            long t0 = System.currentTimeMillis();
            if (cycle % 10 == 0) { fails[0x0C] = 0; fails[0x0D] = 0; }    // speed and rpm can drop out while cranking: keep asking
            pid(v, "0C", "rpm", fails);
            int rpm = v.has("rpm") ? v.optInt("rpm", -1) : -1;
            if (rpm < 300 && engineOff && t0 - offSince > 180000) {
                Thread.sleep(4000);                       // key on for a while without starting: ask less often
            } else if (rpm < 300) {
                if (!engineOff) offSince = t0;
                engineOff = true;
                long until = t0 + 800;
                while (run && System.currentTimeMillis() < until) {
                    double x = atrv(600);
                    long now = System.currentTimeMillis();
                    if (x > 0) volts.addLast(new double[] { now, x });
                    while (!volts.isEmpty() && now - volts.peekFirst()[0] > 30000) volts.removeFirst();
                    Thread.sleep(60);
                }
            } else if (engineOff && rpm >= 400) {
                engineOff = false;
                long now = System.currentTimeMillis();
                double crank = 99, rest = 0;
                for (double[] smp : volts) { if (now - smp[0] <= 8000) crank = Math.min(crank, smp[1]); else rest = Math.max(rest, smp[1]); }
                if (crank < 99) {
                    v.put("crankV", crank); v.put("crankAt", now);
                    if (rest > 0) v.put("restV", rest); else v.remove("restV");
                }
                volts.clear();
            }
            pid(v, "0D", "kmh", fails);
            pid(v, "5E", "fuelLh", fails);                              // fuel used per hour, if the truck reports it
            if (fails[0x5E] >= 3) pid(v, "10", "maf", fails);            // otherwise air flow (fuel is worked out from it)
            if (cycle % 5 == 0) {
                pid(v, "05", "coolC", fails);
                pid(v, "2F", "fuel", fails);
                pid(v, "04", "load", fails);
                pid(v, "0F", "intakeC", fails);
                double x = atrv(1500);
                if (x > 0) v.put("volts", x);
            }
            boolean check = cycle % 60 == 0;
            if (clearReq) {
                clearReq = false;
                String r = clean(cmd("04", 8000));
                v.put("cleared", r.contains("44") ? System.currentTimeMillis() : -System.currentTimeMillis());   // negative: it refused
                check = true;
            }
            if (check) {
                pid(v, "21", "milKm", fails);                           // km driven with the light on
                pid(v, "31", "clrKm", fails);                           // km since the codes were last cleared
                pid(v, "A6", "odoKm", fails);                           // odometer (newer trucks only)
                String st = clean(cmd("0101", 3000));
                int i = st.indexOf("4101");
                if (i >= 0 && st.length() >= i + 6) {
                    int A = Integer.parseInt(st.substring(i + 4, i + 6), 16);
                    v.put("mil", (A & 0x80) != 0);
                    v.put("nCodes", A & 0x7F);
                    v.put("codes", (A & 0x7F) > 0 ? codes(cmd("03", 5000), can, "43") : new JSONArray());
                }
                v.put("pending", codes(cmd("07", 5000), can, "47"));    // seen once, not (yet) bad enough for the light
                JSONArray cs = v.optJSONArray("codes");
                String key = cs == null ? "" : cs.toString();
                if (cs == null || cs.length() == 0) { v.remove("ff"); ffFor = null; ffTry = null; }
                else if (!key.equals(ffFor)) {                          // new set of codes: read the freeze frame once
                    if (!key.equals(ffTry)) { ffTry = key; ffTries = 0; }
                    if (ffTries++ < 3) {
                        JSONObject f = freeze();
                        if (f != null) { v.put("ff", f); ffFor = key; }
                    }
                }
            }
            if (can && cycle % 30 == 15) tires(v, cycle % 60 == 15);
            else if (can) toyota(v, cycle);
            v.put("state", "connected");
            v.put("at", System.currentTimeMillis());
            send(v);
            cycle++;
            long wait = 1000 - (System.currentTimeMillis() - t0);
            if (wait > 0) Thread.sleep(wait);
        }
    }

    /* Freeze frame (mode 02, frame 0): what the engine was doing when the code that turned the light on was set.
       PID 02 names that code; the other values are the same PIDs as live data, saved by the engine computer at that
       moment. Sent as ff = {c, rpm, kmh, coolC, load, intakeC, thr, fuelSys, stft, ltft, kpa, runS, at}; values the
       truck didn't save are left out. Read once for each new set of stored codes (up to 3 tries). */
    private String ffFor, ffTry;
    private int ffTries;
    private static final String[] FF_PIDS = { "0C", "0D", "05", "04", "0F", "11", "03", "06", "07", "0B", "1F" };
    private static final String[] FF_KEYS = { "rpm", "kmh", "coolC", "load", "intakeC", "thr", "fuelSys", "stft", "ltft", "kpa", "runS" };

    private JSONObject freeze() throws Exception {
        String r = clean(cmd("020200", 2500));
        int i = r.indexOf("420200");
        if (i < 0 || r.length() < i + 10) return null;
        String c = r.substring(i + 6, i + 10);
        if (c.equals("0000") || !c.matches("[0-9A-F]{4}")) return null;     // no freeze frame stored
        int n = Integer.parseInt(c.substring(0, 1), 16);
        JSONObject f = new JSONObject();
        f.put("c", "PCBU".charAt(n >> 2) + String.valueOf(n & 3) + c.substring(1));
        for (int k = 0; k < FF_PIDS.length; k++) {
            String pid = FF_PIDS[k];
            String a = clean(cmd("02" + pid + "00", 1500));
            int j = a.indexOf("42" + pid + "00");
            if (j < 0 || a.length() < j + 8 || !a.substring(j + 6, j + 8).matches("[0-9A-F]{2}")) continue;
            int A = Integer.parseInt(a.substring(j + 6, j + 8), 16);
            int B = a.length() >= j + 10 && a.substring(j + 8, j + 10).matches("[0-9A-F]{2}") ? Integer.parseInt(a.substring(j + 8, j + 10), 16) : -1;
            String key = FF_KEYS[k];
            switch (pid) {
                case "0C": if (B >= 0) f.put(key, (A * 256 + B) / 4); break;
                case "1F": if (B >= 0) f.put(key, A * 256 + B); break;              // seconds since the engine started
                case "05": case "0F": f.put(key, A - 40); break;
                case "04": case "11": f.put(key, Math.round(A * 100 / 255.0)); break;
                case "06": case "07": f.put(key, Math.round((A - 128) * 100 / 128.0)); break;   // fuel trim, %
                default: f.put(key, A); break;                                  // 0D km/h, 0B kPa, 03 fuel system bits
            }
        }
        f.put("at", System.currentTimeMillis());
        return f;
    }

    /* Tire pressures and temperatures from Toyota's tire pressure computer (CAN id 750, extended address 2A,
       answers on 758). Two request styles: 21 30 / 21 16 (Tacoma 2016-2023) and 22 1005 / 22 1004 (2005-2015 and
       2024+). Request bytes and scaling from the OBDb Toyota-Tacoma signal set (CC BY-SA 4.0). Read-only requests;
       the adapter is set back to normal OBD afterwards. A truck that answers neither is left alone after 3 tries. */
    private int tireMode = 0, tireFails = 0;

    private void tires(JSONObject v, boolean temps) throws Exception {
        if (tireMode < 0) return;
        try {
            cmd("ATSH750", 1000); cmd("ATCEA2A", 1000); cmd("ATCRA758", 1000); cmd("ATST96", 1000);
            cmd("ATFCSH750", 1000); cmd("ATFCSD2A300000", 1000); cmd("ATFCSM1", 1000);
            int[] p = null;
            int mode = tireMode;
            if (mode != 2) { p = isoTp(cmd("2130", 3000), new int[] { 0x61, 0x30 }); if (p != null && p.length >= 4) mode = 1; else p = null; }
            if (p == null && mode != 1) { p = isoTp(cmd("221005", 3000), new int[] { 0x62, 0x10, 0x05 }); if (p != null && p.length >= 8) mode = 2; else p = null; }
            if (p == null) { if (++tireFails >= 3 && tireMode == 0) tireMode = -1; return; }
            tireMode = mode; tireFails = 0;
            // Order on the page: front left, front right, rear left, rear right, spare.
            JSONArray psi = new JSONArray(), tc = new JSONArray();
            int[] at = mode == 1 ? new int[] { 0, 1, 2, 3, 4 } : new int[] { 5, 1, 7, 3, 9 };      // 22 1005: FR, RR, FL, RL, spare at odd bytes
            for (int k = 0; k < 5; k++) {
                int i = at[k];
                if (i >= p.length) { psi.put(JSONObject.NULL); continue; }
                double x = mode == 1 ? (p[i] / 58.0 - 0.5) * 14.5038 : p[i] / 4.125 - 5.6969697;
                if (p[i] == 0 || x <= 0.5 || x > 57) psi.put(JSONObject.NULL); else psi.put(Math.round(x * 10) / 10.0);
            }
            v.put("tirePsi", psi);
            if (temps) {
                int[] t = mode == 1 ? isoTp(cmd("2116", 3000), new int[] { 0x61, 0x16 }) : isoTp(cmd("221004", 3000), new int[] { 0x62, 0x10, 0x04 });
                int[] ot = mode == 1 ? new int[] { 0, 1, 2, 3, 4 } : new int[] { 2, 0, 3, 1, 4 };   // 22 1004: FR, RR, FL, RL, spare
                if (t != null) {
                    for (int k = 0; k < 5; k++) { int i = ot[k]; if (i >= t.length || t[i] == 0 || t[i] == 255) tc.put(JSONObject.NULL); else tc.put(t[i] - 40); }
                    v.put("tireC", tc);
                }
            }
            v.put("tireAt", System.currentTimeMillis());
        } finally {
            cmd("ATFCSM0", 1000); cmd("ATCEA", 1000); cmd("ATCRA", 1000); cmd("ATST32", 1000); cmd("ATSH7DF", 1000);
        }
    }

    /* Toyota extras, from the OBDb Toyota-Tacoma signal set (CC BY-SA 4.0), checked against its recorded 2019 answers:
       transmission fluid temperature in the pan and after the torque converter (CAN 701, 22 1627 / 22 1628, every
       5 s) and, while moving, the four wheel speeds and traction control activity from the ABS/VSC computer
       (CAN 7B0, 21 03 / 21 5A, every 2 s). Each request that the truck never answers is dropped after 3 misses. */
    private final int[] tyFails = new int[4];

    private int[] tyAsk(int n, String req, int[] head) throws Exception {
        if (tyFails[n] >= 3) return null;
        int[] r = isoTp(cmd(req, 1200), head);
        if (r == null) tyFails[n]++; else tyFails[n] = 0;
        return r;
    }

    private void toyota(JSONObject v, int cycle) throws Exception {
        boolean trans = cycle % 5 == 2 && (tyFails[0] < 3 || tyFails[1] < 3);
        boolean moving = v.optInt("kmh", 0) > 3;
        boolean wheels = moving && cycle % 2 == 1 && (tyFails[2] < 3 || tyFails[3] < 3);
        if (!moving) { v.remove("whl"); v.remove("trc"); }
        if (!trans && !wheels) return;
        try {
            if (trans) {
                cmd("ATSH701", 1000); cmd("ATCRA709", 1000);
                int[] a = tyAsk(0, "221627", new int[] { 0x62, 0x16, 0x27 });
                if (a != null && a.length >= 2) v.put("atfF", Math.round(((a[0] << 8 | a[1]) * 0.00703125 - 40) * 10) / 10.0); else v.remove("atfF");
                int[] b = tyAsk(1, "221628", new int[] { 0x62, 0x16, 0x28 });
                if (b != null && b.length >= 2) v.put("tcF", Math.round(((b[0] << 8 | b[1]) * 0.00703125 - 40) * 10) / 10.0); else v.remove("tcF");
            }
            if (wheels) {
                cmd("ATSH7B0", 1000); cmd("ATCRA7B8", 1000);
                int[] w = tyAsk(2, "2103", new int[] { 0x61, 0x03 });
                if (w != null && w.length >= 4) {                            // FR, FL, RR, RL in 1.28 km/h steps
                    JSONArray k = new JSONArray();
                    k.put(w[1] * 1.28); k.put(w[0] * 1.28); k.put(w[3] * 1.28); k.put(w[2] * 1.28);   // sent as FL, FR, RL, RR
                    v.put("whl", k);
                } else v.remove("whl");
                int[] t = tyAsk(3, "215A", new int[] { 0x61, 0x5A });
                if (t != null && t.length >= 2) {
                    JSONObject o = new JSONObject();
                    o.put("on", (t[0] & 0x80) != 0); o.put("eng", (t[0] & 0x40) != 0); o.put("brk", (t[0] & 0x20) != 0);
                    JSONArray k = new JSONArray();                              // which wheels VSC is braking: FL, FR, RL, RR
                    k.put((t[1] & 0x40) != 0); k.put((t[1] & 0x80) != 0); k.put((t[1] & 0x10) != 0); k.put((t[1] & 0x20) != 0);
                    o.put("w", k);
                    v.put("trc", o);
                } else v.remove("trc");
            }
        } finally {
            cmd("ATCRA", 1000); cmd("ATSH7DF", 1000);
        }
    }

    /** The data bytes after `head` in an answer, whether the adapter passed the CAN frames through raw (with or
        without the extended address byte) or already joined them ("0: ...", "1: ..." lines). Raw frames are put back
        together the ISO-TP way: a first frame starts a new message (the truck sometimes repeats one, or a piece of
        an earlier answer arrives first), following frames add to it, and the padding past the stated length is
        dropped. The last complete message that starts with `head` wins. Null if there's none. */
    static int[] isoTp(String raw, int[] head) {
        java.util.ArrayList<int[]> msgs = new java.util.ArrayList<>();
        java.util.ArrayList<Boolean> whole = new java.util.ArrayList<>();          // all of its stated length arrived
        String[] lines = raw.toUpperCase().split("[\\r\\n]+");
        boolean joined = false;
        for (String line : lines) if (line.replaceAll("\\s", "").matches("^[0-9A-F]:.*")) joined = true;
        java.util.ArrayList<Integer> cur = null;
        int len = -1;
        for (String line : lines) {
            String l = line.replaceAll("\\s", "");
            if (joined) {
                if (l.matches("^[0-9A-F]:.*")) l = l.substring(2); else if (l.matches("^[0-9A-F]{3}$")) continue;
            }
            if (!l.matches("^([0-9A-F]{2})+$")) continue;
            int[] b = new int[l.length() / 2];
            for (int i = 0; i < b.length; i++) b[i] = Integer.parseInt(l.substring(i * 2, i * 2 + 2), 16);
            if (joined) { if (cur == null) cur = new java.util.ArrayList<>(); for (int x : b) cur.add(x); continue; }
            int s = b.length > 1 && b[0] == 0x2A ? 1 : 0;                    // the extended address
            if (s >= b.length) continue;
            int pci = b[s] >> 4;
            if (pci == 0 && (b[s] & 15) > 0) {                                // single frame: a whole message
                int n = b[s] & 15; int[] m = new int[Math.min(n, b.length - s - 1)];
                for (int i = 0; i < m.length; i++) m[i] = b[s + 1 + i];
                msgs.add(m); whole.add(true); cur = null; continue;
            }
            if (pci == 1 && s + 1 < b.length) {                               // first frame: start over
                if (cur != null) { msgs.add(toArr(cur, len)); whole.add(len < 0 || cur.size() >= len); }
                len = ((b[s] & 15) << 8) | b[s + 1]; cur = new java.util.ArrayList<>();
                for (int i = s + 2; i < b.length; i++) cur.add(b[i]);
                continue;
            }
            if (pci == 2 && cur != null) { for (int i = s + 1; i < b.length; i++) cur.add(b[i]); continue; }
            if (cur == null) { cur = new java.util.ArrayList<>(); len = -1; }   // already formatted by the adapter
            for (int i = s; i < b.length; i++) cur.add(b[i]);
        }
        if (cur != null) { msgs.add(toArr(cur, joined ? -1 : len)); whole.add(joined || len < 0 || cur.size() >= len); }
        for (int pass = 0; pass < 2; pass++)                                    // complete messages first, then any
        for (int k = msgs.size() - 1; k >= 0; k--) {
            if (pass == 0 && !whole.get(k)) continue;
            int[] m = msgs.get(k);
            for (int i = 0; i + head.length <= m.length; i++) {
                boolean ok = true;
                for (int j = 0; j < head.length; j++) if (m[i + j] != head[j]) { ok = false; break; }
                if (ok) { int[] out = new int[m.length - i - head.length]; System.arraycopy(m, i + head.length, out, 0, out.length); return out; }
            }
        }
        return null;
    }

    private static int[] toArr(java.util.ArrayList<Integer> a, int len) {
        int n = len >= 0 ? Math.min(len, a.size()) : a.size();
        int[] out = new int[n];
        for (int i = 0; i < n; i++) out[i] = a.get(i);
        return out;
    }

    /** Reads one mode-01 value; a value the truck never answers is skipped after a few tries. */
    /** The battery voltage as the adapter measures it (ATRV), or 0. */
    private double atrv(int ms) throws Exception {
        Matcher m = Pattern.compile("(\\d+\\.\\d)").matcher(cmd("ATRV", ms));
        return m.find() ? Double.parseDouble(m.group(1)) : 0;
    }

    private void pid(JSONObject v, String pid, String key, int[] fails) throws Exception {
        int n = Integer.parseInt(pid, 16);
        if (fails[n] >= 3) return;
        String r = clean(cmd("01" + pid, 2500));
        int i = r.indexOf("41" + pid);
        if (i < 0 || r.length() < i + 6) { fails[n]++; v.remove(key); return; }
        fails[n] = 0;
        int A = Integer.parseInt(r.substring(i + 4, i + 6), 16);
        int B = r.length() >= i + 8 ? Integer.parseInt(r.substring(i + 6, i + 8), 16) : 0;
        if (pid.equals("A6")) {
            if (r.length() < i + 12) { fails[n]++; v.remove(key); return; }
            v.put(key, Long.parseLong(r.substring(i + 4, i + 12), 16) / 10.0);
            return;
        }
        switch (pid) {
            case "0C": v.put(key, (A * 256 + B) / 4); break;
            case "0D": v.put(key, A); break;
            case "05": case "0F": v.put(key, A - 40); break;
            case "2F": case "04": v.put(key, Math.round(A * 100 / 255.0)); break;
            case "10": v.put(key, (A * 256 + B) / 100.0); break;           // grams of air per second
            case "5E": v.put(key, (A * 256 + B) / 20.0); break;            // litres of fuel per hour
            case "51": v.put(key, A); break;
            case "21": case "31": v.put(key, A * 256 + B); break;
            default: break;
        }
    }

    /** Trouble codes from a mode-03 (stored, "43") or mode-07 (pending, "47") answer, e.g. "P0301". */
    static JSONArray codes(String raw, boolean can, String head) {
        JSONArray out = new JSONArray();
        StringBuilder hex = new StringBuilder();
        for (String line : raw.toUpperCase().split("[\\r\\n]+")) {
            String l = line.replaceAll("\\s", "");
            if (l.matches("^[0-9A-F]:.*")) l = l.substring(2);           // multi-frame CAN: "0:4302..."
            else if (l.matches("^[0-9A-F]{3}$")) continue;               // multi-frame byte count
            if (!l.matches("^[0-9A-F]+$")) continue;
            hex.append(l);
        }
        String h = hex.toString();
        int i = h.indexOf(head);
        if (i < 0) return out;
        String body = h.substring(i + 2);
        if (can && body.length() >= 2) body = body.substring(2);       // CAN: first byte is how many codes
        String letters = "PCBU";
        for (int p = 0; p + 4 <= body.length(); p += 4) {
            String c = body.substring(p, p + 4);
            if (c.equals("0000")) continue;
            int n = Integer.parseInt(c.substring(0, 1), 16);
            out.put(letters.charAt(n >> 2) + String.valueOf(n & 3) + c.substring(1));
        }
        return out;
    }

    private static String clean(String s) { return s.toUpperCase().replaceAll("SEARCHING\\.*", "").replaceAll("\\s", ""); }

    /** Sends one command and reads up to the ELM's '>' prompt. */
    private String cmd(String c, int timeoutMs) throws Exception {
        if (!run) throw new InterruptedException();
        while (in.available() > 0) in.read();                          // drop anything left over
        os.write((c + "\r").getBytes("US-ASCII"));
        os.flush();
        StringBuilder sb = new StringBuilder();
        long end = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < end) {
            if (!run) throw new InterruptedException();
            if (in.available() > 0) {
                int b = in.read();
                if (b < 0) throw new IOException("adapter closed");
                if (b == '>') return sb.toString().trim();
                sb.append((char) b);
            } else Thread.sleep(10);
        }
        return sb.toString().trim();
    }
}
