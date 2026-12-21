package com.sstrickland.lyrics;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Build;
import android.os.Handler;
import android.provider.Settings;

import java.util.ArrayList;
import java.util.List;

/**
 * Sees the song change the moment Spotify (on the radio) or the radio's Bluetooth music changes it, instead of
 * waiting for the page's next check with Spotify's web API (every 5 s, 10 s on Save data). Spotify's own
 * buttons, the steering wheel in "Auto" mode and a skip on the phone all change the song without going through
 * the app, so this is the only quick way to hear about them.
 *
 * Needs "Notification access" for this app (Settings → Show song changes instantly); without it nothing runs.
 * Only the song's title and artist are passed on, to the page (lyricsSongHint).
 */
final class SongWatch {
    interface Out { void changed(String pkg, String title, String artist); }

    private final Activity act;
    private final Handler handler;
    private final Out out;
    private MediaSessionManager msm;
    private MediaSessionManager.OnActiveSessionsChangedListener sessionsCb;
    private final List<MediaController> watched = new ArrayList<>();
    private final List<MediaController.Callback> callbacks = new ArrayList<>();

    SongWatch(Activity act, Handler handler, Out out) {
        this.act = act;
        this.handler = handler;
        this.out = out;
    }

    private ComponentName listener() { return new ComponentName(act, SongListener.class); }

    /** "on", "noperm" (not allowed yet) or "none" (Android too old). */
    String state() {
        if (Build.VERSION.SDK_INT < 21) return "none";
        return allowed() ? "on" : "noperm";
    }

    boolean allowed() {
        String list = Settings.Secure.getString(act.getContentResolver(), "enabled_notification_listeners");
        return list != null && list.contains(listener().flattenToString());
    }

    /** Opens Android's Notification access screen. */
    void ask() {
        try { act.startActivity(new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")); }
        catch (ActivityNotFoundException e) {
            try { act.startActivity(new Intent(Settings.ACTION_SETTINGS)); } catch (ActivityNotFoundException ignored) { }
        }
    }

    /** Starts watching if allowed (called at start and whenever the app comes back to the front). */
    void start() {
        if (Build.VERSION.SDK_INT < 21 || sessionsCb != null || !allowed()) return;
        try {
            msm = (MediaSessionManager) act.getSystemService(Context.MEDIA_SESSION_SERVICE);
            if (msm == null) return;
            sessionsCb = new MediaSessionManager.OnActiveSessionsChangedListener() {
                @Override public void onActiveSessionsChanged(List<MediaController> list) { watch(list); }
            };
            msm.addOnActiveSessionsChangedListener(sessionsCb, listener(), handler);
            watch(msm.getActiveSessions(listener()));
        } catch (SecurityException e) {
            sessionsCb = null;                                   // access was taken away again
        }
    }

    private void watch(List<MediaController> list) {
        unwatchAll();
        if (list == null) return;
        for (final MediaController c : list) {
            final String pkg = c.getPackageName();
            if (pkg == null || pkg.equals(act.getPackageName())) continue;   // our own session copies Spotify's
            MediaController.Callback cb = new MediaController.Callback() {
                private String last = key(c.getMetadata());
                @Override public void onMetadataChanged(MediaMetadata md) {
                    String k = key(md);
                    if (k == null || k.equals(last)) return;     // Spotify re-sends the same song when its art loads
                    last = k;
                    out.changed(pkg, md.getString(MediaMetadata.METADATA_KEY_TITLE), artistOf(md));
                }
                @Override public void onPlaybackStateChanged(PlaybackState st) {
                    if (st == null) return;
                    int s = st.getState();
                    if (s == PlaybackState.STATE_SKIPPING_TO_NEXT || s == PlaybackState.STATE_SKIPPING_TO_PREVIOUS) out.changed(pkg, "", "");
                }
            };
            try { c.registerCallback(cb, handler); watched.add(c); callbacks.add(cb); } catch (Exception ignored) { }
        }
    }

    private static String key(MediaMetadata md) {
        if (md == null) return null;
        String t = md.getString(MediaMetadata.METADATA_KEY_TITLE);
        if (t == null || t.isEmpty()) return null;
        return t + "\u0000" + artistOf(md);
    }

    private static String artistOf(MediaMetadata md) {
        String a = md.getString(MediaMetadata.METADATA_KEY_ARTIST);
        if (a == null || a.isEmpty()) a = md.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST);
        return a == null ? "" : a;
    }

    private void unwatchAll() {
        for (int i = 0; i < watched.size(); i++) { try { watched.get(i).unregisterCallback(callbacks.get(i)); } catch (Exception ignored) { } }
        watched.clear(); callbacks.clear();
    }

    void stop() {
        unwatchAll();
        if (msm != null && sessionsCb != null) { try { msm.removeOnActiveSessionsChangedListener(sessionsCb); } catch (Exception ignored) { } }
        sessionsCb = null;
    }
}
