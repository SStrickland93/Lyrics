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
 * intake air, battery voltage and the check-engine light / trouble codes, and sends them to the page
 * about once a second (window.lyricsObd(json)). Only reads: it never clears codes or changes anything.
 * If the adapter can't be reached (truck off), it keeps trying every 15 s until stopped.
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

    private void loop(String addr) {
        while (run) {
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
            try { Thread.sleep(15000); } catch (InterruptedException e) { break; }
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

        cmd("ATZ", 4000);
        cmd("ATE0", 1500); cmd("ATL0", 1500); cmd("ATS0", 1500); cmd("ATH0", 1500); cmd("ATSP0", 1500);
        String probe = cmd("0100", 12000);
        if (!clean(probe).contains("4100")) {
            noEcu = true;
            state("noecu", null);                         // adapter is there, truck isn't answering (ignition off?)
            throw new IOException("no answer from the truck");
        }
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
        java.util.ArrayDeque<double[]> volts = new java.util.ArrayDeque<>();
        while (run) {
            long t0 = System.currentTimeMillis();
            if (cycle % 10 == 0) { fails[0x0C] = 0; fails[0x0D] = 0; }    // speed and rpm can drop out while cranking: keep asking
            pid(v, "0C", "rpm", fails);
            int rpm = v.has("rpm") ? v.optInt("rpm", -1) : -1;
            if (rpm < 300) {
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
            }
            v.put("state", "connected");
            v.put("at", System.currentTimeMillis());
            send(v);
            cycle++;
            long wait = 1000 - (System.currentTimeMillis() - t0);
            if (wait > 0) Thread.sleep(wait);
        }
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
