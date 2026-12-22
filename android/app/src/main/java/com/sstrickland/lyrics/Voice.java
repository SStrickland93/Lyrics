package com.sstrickland.lyrics;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;

import java.util.Locale;

/**
 * Spoken turn directions, using the radio's own text-to-speech voice (no data, no account).
 * While it talks, other audio (Spotify) is turned down, then back up when it's done.
 */
final class Voice {

    private final AudioManager audio;
    private TextToSpeech tts;
    private boolean ready = false;
    private String pending = null;
    private float pendingPitch = 1f, pendingRate = 1f;
    private AudioFocusRequest focus;

    Voice(Context c) {
        final Context ctx = c.getApplicationContext();
        audio = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        tts = new TextToSpeech(ctx, new TextToSpeech.OnInitListener() {
            @Override public void onInit(int status) {
                if (status != TextToSpeech.SUCCESS || tts == null) return;
                try { tts.setLanguage(Locale.US); } catch (Exception ignored) { }
                if (Build.VERSION.SDK_INT >= 21) {
                    tts.setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
                }
                tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                    @Override public void onStart(String id) { }
                    @Override public void onDone(String id) { release(); }
                    @Override public void onError(String id) { release(); }
                });
                ready = true;
                if (pending != null) { speak(pending, pendingPitch, pendingRate); pending = null; }
            }
        });
    }

    /** Says the text now, replacing anything still being said. */
    @SuppressWarnings("deprecation")
    void speak(String text, float pitch, float rate) {
        if (text == null || text.isEmpty()) return;
        if (!ready) { pending = text; pendingPitch = pitch; pendingRate = rate; return; }
        tts.setPitch(Math.max(0.3f, Math.min(pitch, 2f)));
        tts.setSpeechRate(Math.max(0.5f, Math.min(rate, 2f)));
        requestFocus();
        if (Build.VERSION.SDK_INT >= 21) {
            tts.speak(text, TextToSpeech.QUEUE_FLUSH, new Bundle(), "dir");
        } else {
            java.util.HashMap<String, String> p = new java.util.HashMap<>();
            p.put(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, "dir");
            tts.speak(text, TextToSpeech.QUEUE_FLUSH, p);
        }
    }

    /** True while something is being said (or waiting to be said before the engine is ready). */
    boolean speaking() {
        if (!ready) return pending != null;
        try { return tts != null && tts.isSpeaking(); } catch (Exception e) { return false; }
    }

    void stop() { if (tts != null) tts.stop(); release(); }

    void shutdown() {
        stop();
        if (tts != null) { tts.shutdown(); tts = null; }
        ready = false;
    }

    @SuppressWarnings("deprecation")
    private void requestFocus() {
        if (audio == null) return;
        if (Build.VERSION.SDK_INT >= 26) {
            if (focus == null) {
                focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                        .setAudioAttributes(new AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                        .build();
            }
            audio.requestAudioFocus(focus);
        } else {
            audio.requestAudioFocus(null, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK);
        }
    }

    @SuppressWarnings("deprecation")
    private void release() {
        if (audio == null) return;
        if (Build.VERSION.SDK_INT >= 26) { if (focus != null) audio.abandonAudioFocusRequest(focus); }
        else audio.abandonAudioFocus(null);
    }
}
