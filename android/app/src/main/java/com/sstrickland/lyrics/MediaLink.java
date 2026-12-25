package com.sstrickland.lyrics;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioPlaybackConfiguration;
import android.media.AudioTrack;
import android.media.MediaMetadata;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Build;
import android.os.Handler;
import android.os.SystemClock;
import android.view.KeyEvent;

import org.json.JSONObject;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.List;

/**
 * The app as an ordinary Android media player (a media session), so the radio's own media buttons, the
 * steering wheel, the lock screen and the radio's "now playing" card show the song and control Spotify
 * through the page (which works wherever Spotify plays: the radio, the phone or anywhere else).
 *
 * The page already sends the song once a second (LyricsNative.state); this only rebuilds what changed.
 *
 * Modes (Settings → Radio media buttons):
 *  - "auto": the session is there (song on the lock screen and the radio's media card), but the buttons go to
 *    whatever Android picks, which is the last app that played sound. If Spotify plays on the radio, its own
 *    session gets them, which is quickest.
 *  - "app": the buttons always come to this app. Android hands them to the app that last started playing
 *    sound, so a fraction of a second of silence is played whenever Spotify starts or changes song.
 *  - "off": no session.
 *
 * Also watches the radio's sound: when music starts after a quiet spell, the page is told
 * (lyricsMusicStarted), so it can come to the front if it's Spotify ("Open lyrics when Spotify starts").
 */
final class MediaLink {
    interface Out {
        void control(String what);
        void musicStarted(long quietMs);
    }

    private static final String ACTION = "com.sstrickland.lyrics.MEDIA";
    private static final String CHANNEL = "media";
    private static final int NOTE_ID = 41;
    static final String SPOTIFY = "com.spotify.music";

    private final Activity act;
    private final Out out;
    private final Handler handler;
    private MediaSession session;
    private String mode = "auto";
    private String id = "", title = "", artist = "", album = "", artUrl = "";
    private boolean playing = false, liked = false;
    private long dur = 0, posMs = 0, posAt = 0;
    private Bitmap art;
    private BroadcastReceiver noteReceiver;
    private Object playbackCb;               // AudioManager.AudioPlaybackCallback (API 26+)
    private boolean musicOn = false;
    private long musicOffAt = 0, claimAt = 0;
    private boolean claimOnce = false;       // the next claim runs in "auto" mode too (after a voice command)

    MediaLink(Activity act, Handler handler, Out out) {
        this.act = act;
        this.handler = handler;
        this.out = out;
        watchMusic();
    }

    /** "auto", "app" or "off". */
    void setMode(String m) {
        if (m == null || !(m.equals("app") || m.equals("off"))) m = "auto";
        if (m.equals(mode) && (session != null || m.equals("off"))) return;
        mode = m;
        if (m.equals("off")) { release(); return; }
        ensureSession();
        act.setMediaController(m.equals("app") ? session.getController() : null);   // keys while the app is on screen
        if (m.equals("app")) claimSoon(300);
        pushAll();
    }

    String mode() { return mode; }

    /** The page's state, once a second. */
    void update(JSONObject st) {
        if (session == null) return;
        String nid = st.optString("id", "");
        boolean np = st.optBoolean("playing", false);
        long npos = Math.round(st.optDouble("pos", 0) * 1000);
        boolean nl = st.optBoolean("liked", false);
        boolean songChanged = !nid.equals(id);
        if (songChanged || !st.optString("title", "").equals(title)) {
            id = nid;
            title = st.optString("title", "");
            artist = st.optString("artist", "");
            album = st.optString("album", "");
            dur = Math.round(st.optDouble("dur", 0) * 1000);
            String nu = st.optString("art", "");
            if (!nu.equals(artUrl)) { artUrl = nu; art = null; loadArt(nu); }
            pushMeta();
        }
        // The system works the position out from the last one and the speed, so only re-send when it jumps.
        long expect = posMs + (playing ? SystemClock.elapsedRealtime() - posAt : 0);
        boolean jumped = Math.abs(expect - npos) > 2500;
        if (np != playing || nl != liked || songChanged || jumped) {
            boolean started = np && (!playing || songChanged);
            playing = np; liked = nl; posMs = npos; posAt = SystemClock.elapsedRealtime();
            pushState();
            pushNote();
            if (started && mode.equals("app")) claimSoon(1500);
        }
    }

    private void ensureSession() {
        if (session != null) return;
        session = new MediaSession(act, "Lyrics");
        if (Build.VERSION.SDK_INT < 26) {
            //noinspection deprecation
            session.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS | MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
        }
        Intent open = new Intent(act, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        session.setSessionActivity(PendingIntent.getActivity(act, 1, open, piFlags()));
        session.setCallback(new MediaSession.Callback() {
            @Override public void onPlay() { out.control("play"); }
            @Override public void onPause() { out.control("pause"); }
            @Override public void onStop() { out.control("pause"); }
            @Override public void onSkipToNext() { out.control("next"); }
            @Override public void onSkipToPrevious() { out.control("prev"); }
            @Override public void onSeekTo(long ms) { out.control("seek:" + ms); }
            @Override public void onCustomAction(String action, android.os.Bundle extras) {
                if ("like".equals(action)) out.control("like");
            }
        }, handler);
        session.setActive(true);
        listenToNote();
    }

    private void pushAll() { pushMeta(); pushState(); pushNote(); }

    private void pushMeta() {
        if (session == null) return;
        MediaMetadata.Builder b = new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, id.isEmpty() ? "Lyrics" : title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, artist)
                .putString(MediaMetadata.METADATA_KEY_ALBUM, album)
                .putLong(MediaMetadata.METADATA_KEY_DURATION, dur);
        if (art != null) b.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, art);
        session.setMetadata(b.build());
    }

    private void pushState() {
        if (session == null) return;
        long actions = PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE
                | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS | PlaybackState.ACTION_STOP
                | (dur > 0 ? PlaybackState.ACTION_SEEK_TO : 0);
        PlaybackState.Builder b = new PlaybackState.Builder()
                .setActions(actions)
                .setState(id.isEmpty() ? PlaybackState.STATE_NONE : playing ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED,
                        posMs, playing ? 1f : 0f, posAt == 0 ? SystemClock.elapsedRealtime() : posAt);
        if (!id.isEmpty()) b.addCustomAction(new PlaybackState.CustomAction.Builder("like", liked ? "Liked" : "Like",
                liked ? android.R.drawable.star_big_on : android.R.drawable.star_big_off).build());
        session.setPlaybackState(b.build());
    }

    /* ---------- The notification: lock screen, the radio's media card, the pull-down shade ---------- */

    static boolean canNotify(Context c) {
        return Build.VERSION.SDK_INT < 33 || c.checkSelfPermission("android.permission.POST_NOTIFICATIONS") == PackageManager.PERMISSION_GRANTED;
    }

    private static int piFlags() {
        return PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
    }

    private void listenToNote() {
        if (noteReceiver != null) return;
        noteReceiver = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) {
                String w = i.getStringExtra("do");
                if (w != null) out.control(w);
            }
        };
        IntentFilter f = new IntentFilter(ACTION);
        try {
            if (Build.VERSION.SDK_INT >= 33) act.registerReceiver(noteReceiver, f, Context.RECEIVER_NOT_EXPORTED);
            else act.registerReceiver(noteReceiver, f);
        } catch (Exception e) { noteReceiver = null; }
    }

    private Notification.Action noteAction(int icon, String label, String what, int req) {
        Intent i = new Intent(ACTION).setPackage(act.getPackageName()).putExtra("do", what);
        @SuppressWarnings("deprecation")
        Notification.Action a = new Notification.Action(icon, label, PendingIntent.getBroadcast(act, req, i, piFlags()));
        return a;
    }

    @SuppressWarnings("deprecation")
    void pushNote() {
        NotificationManager nm = (NotificationManager) act.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        if (session == null || id.isEmpty() || !canNotify(act)) { nm.cancel(NOTE_ID); return; }
        try {
            Notification.Builder b;
            if (Build.VERSION.SDK_INT >= 26) {
                if (nm.getNotificationChannel(CHANNEL) == null) {
                    NotificationChannel ch = new NotificationChannel(CHANNEL, "Now playing", NotificationManager.IMPORTANCE_LOW);
                    ch.setShowBadge(false);
                    nm.createNotificationChannel(ch);
                }
                b = new Notification.Builder(act, CHANNEL);
            } else {
                b = new Notification.Builder(act).setPriority(Notification.PRIORITY_LOW);
            }
            b.setSmallIcon(playing ? android.R.drawable.ic_media_play : android.R.drawable.ic_media_pause)
                    .setContentTitle(title)
                    .setContentText(artist)
                    .setVisibility(Notification.VISIBILITY_PUBLIC)
                    .setOngoing(playing)
                    .setShowWhen(false)
                    .setOnlyAlertOnce(true)
                    .setContentIntent(session.getController().getSessionActivity())
                    .addAction(noteAction(android.R.drawable.ic_media_previous, "Previous", "prev", 11))
                    .addAction(playing ? noteAction(android.R.drawable.ic_media_pause, "Pause", "pause", 12)
                                       : noteAction(android.R.drawable.ic_media_play, "Play", "play", 12))
                    .addAction(noteAction(android.R.drawable.ic_media_next, "Next", "next", 13))
                    .setStyle(new Notification.MediaStyle().setMediaSession(session.getSessionToken()).setShowActionsInCompactView(0, 1, 2));
            if (art != null) b.setLargeIcon(art);
            nm.notify(NOTE_ID, b.build());
        } catch (Exception ignored) { }
    }

    /* ---------- Album art, once per song, small ---------- */

    private void loadArt(final String url) {
        if (url.isEmpty() || !url.startsWith("https://")) return;
        new Thread(new Runnable() { @Override public void run() {
            HttpURLConnection c = null;
            try {
                c = (HttpURLConnection) new URL(url).openConnection();
                c.setConnectTimeout(8000); c.setReadTimeout(8000);
                InputStream in = c.getInputStream();
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inPreferredConfig = Bitmap.Config.RGB_565;            // half the memory, fine for a cover
                final Bitmap bm = BitmapFactory.decodeStream(in, null, o);
                in.close();
                if (bm == null) return;
                handler.post(new Runnable() { @Override public void run() {
                    if (!url.equals(artUrl)) return;                      // the song moved on
                    art = bm; pushMeta(); pushNote();
                } });
            } catch (Exception ignored) {
            } finally { if (c != null) c.disconnect(); }
        } }, "media-art").start();
    }

    /* ---------- "This app" mode: be the app the buttons go to ---------- */

    private final Runnable claim = new Runnable() {
        @Override public void run() {
            boolean once = claimOnce;
            claimOnce = false;
            if (session == null || !(mode.equals("app") || (once && mode.equals("auto")))) return;
            claimAt = SystemClock.elapsedRealtime();
            if (Build.VERSION.SDK_INT < 26) {                          // older Android: the playing session gets them
                session.setActive(false); session.setActive(true);
                return;
            }
            // Android 8+ gives the buttons to the app that last started playing sound: 0.2 s of silence,
            // without asking for audio focus, so whatever is playing carries on untouched.
            try {
                int rate = 8000, n = rate / 5;
                final AudioTrack t = new AudioTrack.Builder()
                        .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                        .setAudioFormat(new AudioFormat.Builder().setSampleRate(rate).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                        .setBufferSizeInBytes(n * 2).setTransferMode(AudioTrack.MODE_STATIC).build();
                t.write(new short[n], 0, n);
                t.play();
                handler.postDelayed(new Runnable() { @Override public void run() {
                    try { t.stop(); } catch (Exception ignored) { }
                    t.release();
                } }, 600);
            } catch (Exception ignored) { }
        }
    };

    void claimSoon(long ms) {
        handler.removeCallbacks(claim);
        handler.postDelayed(claim, ms);
    }

    /** A voice command just finished. The speech recognizer's beeps make it the last app that played sound, so
     *  Android (and the radio) would send the steering-wheel buttons there, where skip and restart do nothing.
     *  Take them once, even in "auto": this app's session passes them on to Spotify wherever it plays. When
     *  Spotify next starts playing by itself, Android hands them back to it as usual. */
    void voiceDone() {
        if (session == null) return;
        claimOnce = true;
        claimSoon(1200);
    }

    /** The app came back on screen: take the buttons back if something else played meanwhile. */
    void resumed() { if (mode.equals("app")) claimSoon(800); }

    /* ---------- Start / wake the music on the radio ---------- */

    static boolean hasSpotify(Context c) {
        try { c.getPackageManager().getPackageInfo(SPOTIFY, 0); return true; } catch (Exception e) { return false; }
    }

    /** Presses "play" for the radio's last music app (Spotify, if that's what played last), as the steering wheel
     *  would. This app's own session steps aside for a moment so the press doesn't come straight back here. */
    void pressPlay() {
        AudioManager am = (AudioManager) act.getSystemService(Context.AUDIO_SERVICE);
        if (am == null) return;
        final boolean had = session != null;
        if (had) session.setActive(false);
        long now = SystemClock.uptimeMillis();
        am.dispatchMediaKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY, 0));
        am.dispatchMediaKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY, 0));
        if (had) handler.postDelayed(new Runnable() { @Override public void run() {
            if (session != null) { session.setActive(true); pushAll(); }
        } }, 1500);
    }

    /* ---------- Music starting on the radio (Android 8+) ---------- */

    private void watchMusic() {
        if (Build.VERSION.SDK_INT < 26) return;
        final AudioManager am = (AudioManager) act.getSystemService(Context.AUDIO_SERVICE);
        if (am == null) return;
        musicOn = anyMusic(am.getActivePlaybackConfigurations());
        musicOffAt = SystemClock.elapsedRealtime();
        AudioManager.AudioPlaybackCallback cb = new AudioManager.AudioPlaybackCallback() {
            @Override public void onPlaybackConfigChanged(List<AudioPlaybackConfiguration> configs) {
                boolean on = anyMusic(configs);
                if (on == musicOn) return;
                musicOn = on;
                long now = SystemClock.elapsedRealtime();
                if (!on) { musicOffAt = now; return; }
                if (now - claimAt < 3000) return;                        // our own moment of silence
                out.musicStarted(now - musicOffAt);
            }
        };
        try { am.registerAudioPlaybackCallback(cb, handler); playbackCb = cb; } catch (Exception ignored) { }
    }

    private static boolean anyMusic(List<AudioPlaybackConfiguration> configs) {
        if (configs == null || Build.VERSION.SDK_INT < 26) return false;
        for (AudioPlaybackConfiguration c : configs) {
            AudioAttributes a = c.getAudioAttributes();
            if (a != null && (a.getUsage() == AudioAttributes.USAGE_MEDIA || a.getUsage() == AudioAttributes.USAGE_UNKNOWN)) return true;
        }
        return false;
    }

    private void release() {
        handler.removeCallbacks(claim);
        NotificationManager nm = (NotificationManager) act.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) nm.cancel(NOTE_ID);
        if (noteReceiver != null) { try { act.unregisterReceiver(noteReceiver); } catch (Exception ignored) { } noteReceiver = null; }
        if (session != null) {
            act.setMediaController(null);
            session.setActive(false);
            session.release();
            session = null;
        }
    }

    void destroy() {
        release();
        if (playbackCb != null && Build.VERSION.SDK_INT >= 26) {
            AudioManager am = (AudioManager) act.getSystemService(Context.AUDIO_SERVICE);
            try { if (am != null) am.unregisterAudioPlaybackCallback((AudioManager.AudioPlaybackCallback) playbackCb); } catch (Exception ignored) { }
            playbackCb = null;
        }
    }
}
