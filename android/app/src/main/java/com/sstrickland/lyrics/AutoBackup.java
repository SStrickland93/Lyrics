package com.sstrickland.lyrics;

import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;

/**
 * Automatic backups. The user picks a folder once (a USB stick left in the radio is best) through Android's folder
 * picker; the permission is kept, so later backups are written there without asking. Files are named
 * lyrics-auto-YYYY-MM-DD-HHMM.json and only the newest few are kept. The newest is also kept inside the app
 * (survives the web view losing its storage, not "clear data" or a factory reset — that's what the folder is for).
 */
final class AutoBackup {
    private static final String PREFS = "autobackup", KEY = "tree", PREFIX = "lyrics-auto-";

    static Uri tree(Context c) {
        String s = c.getSharedPreferences(PREFS, 0).getString(KEY, null);
        return s == null ? null : Uri.parse(s);
    }

    /** Remembers the picked folder and keeps permission to write there. */
    static boolean remember(Context c, Uri uri) {
        try {
            c.getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        } catch (SecurityException e) { return false; }
        Uri old = tree(c);
        if (old != null && !old.equals(uri)) {
            try { c.getContentResolver().releasePersistableUriPermission(old, Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION); }
            catch (Exception ignored) { }
        }
        c.getSharedPreferences(PREFS, 0).edit().putString(KEY, uri.toString()).apply();
        return true;
    }

    static void forget(Context c) {
        Uri old = tree(c);
        if (old != null) {
            try { c.getContentResolver().releasePersistableUriPermission(old, Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION); }
            catch (Exception ignored) { }
        }
        c.getSharedPreferences(PREFS, 0).edit().remove(KEY).apply();
    }

    /** The folder's name as the picker showed it, or "" if none is set or it can't be reached right now. */
    static String folderName(Context c) {
        Uri t = tree(c);
        if (t == null) return "";
        Cursor q = null;
        try {
            Uri doc = DocumentsContract.buildDocumentUriUsingTree(t, DocumentsContract.getTreeDocumentId(t));
            q = c.getContentResolver().query(doc, new String[] { DocumentsContract.Document.COLUMN_DISPLAY_NAME }, null, null, null);
            if (q != null && q.moveToFirst()) return q.getString(0);
        } catch (Exception ignored) {
        } finally { if (q != null) q.close(); }
        return "?";
    }

    /** Writes one backup. Returns null when it worked, otherwise why not ("nofolder", "unreachable", "error"). */
    static String write(Context c, String json, String stamp, int keep) {
        writeLocal(c, json);
        Uri t = tree(c);
        if (t == null) return "nofolder";
        ContentResolver r = c.getContentResolver();
        try {
            String rootId = DocumentsContract.getTreeDocumentId(t);
            Uri parent = DocumentsContract.buildDocumentUriUsingTree(t, rootId);
            Uri file;
            try { file = DocumentsContract.createDocument(r, parent, "application/json", PREFIX + stamp + ".json"); }
            catch (Exception e) { return "unreachable"; }                    // stick unplugged, or the permission is gone
            if (file == null) return "unreachable";
            OutputStream out = r.openOutputStream(file);
            if (out == null) return "error";
            try { out.write(json.getBytes("UTF-8")); } finally { out.close(); }
            prune(r, t, rootId, keep);
            return null;
        } catch (Exception e) {
            return "error";
        }
    }

    /** Deletes all but the newest `keep` automatic backups (by name, which starts with the date). */
    private static void prune(ContentResolver r, Uri t, String rootId, int keep) {
        Cursor q = null;
        ArrayList<String[]> mine = new ArrayList<>();
        try {
            Uri kids = DocumentsContract.buildChildDocumentsUriUsingTree(t, rootId);
            q = r.query(kids, new String[] { DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME }, null, null, null);
            while (q != null && q.moveToNext()) {
                String name = q.getString(1);
                if (name != null && name.startsWith(PREFIX) && name.endsWith(".json")) mine.add(new String[] { name, q.getString(0) });
            }
        } catch (Exception ignored) {
        } finally { if (q != null) q.close(); }
        Collections.sort(mine, (a, b) -> b[0].compareTo(a[0]));
        for (int i = keep; i < mine.size(); i++) {
            try { DocumentsContract.deleteDocument(r, DocumentsContract.buildDocumentUriUsingTree(t, mine.get(i)[1])); }
            catch (Exception ignored) { }
        }
    }

    private static File local(Context c) { return new File(c.getFilesDir(), "auto-backup.json"); }

    private static void writeLocal(Context c, String json) {
        File tmp = new File(c.getFilesDir(), "auto-backup.tmp");
        try {
            FileOutputStream out = new FileOutputStream(tmp);
            try { out.write(json.getBytes("UTF-8")); } finally { out.close(); }
            if (!tmp.renameTo(local(c))) tmp.delete();
        } catch (Exception e) { tmp.delete(); }
    }

    /** The copy kept inside the app, or null. */
    static String readLocal(Context c) {
        File f = local(c);
        if (!f.exists()) return null;
        try {
            FileInputStream in = new FileInputStream(f);
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            try { byte[] b = new byte[16384]; int n; while ((n = in.read(b)) > 0) buf.write(b, 0, n); } finally { in.close(); }
            return buf.toString("UTF-8");
        } catch (Exception e) { return null; }
    }

    static long localTime(Context c) { File f = local(c); return f.exists() ? f.lastModified() : 0; }
}
