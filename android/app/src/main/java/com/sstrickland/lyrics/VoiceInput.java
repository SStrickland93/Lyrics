package com.sstrickland.lyrics;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;

/**
 * Voice commands: listens once with Android's speech recognizer and hands what it heard to the page
 * (window.lyricsVoice(state, data)), which decides what to do. While listening, the music is paused
 * (short audio focus) so the microphone can hear you; it carries on once listening ends.
 *
 * Every listen ends, whatever the recognizer does: a fresh recognizer each time (a reused one can stay
 * "busy" after a bad run), and a watchdog that gives up if it never gets ready (5 s) or never answers
 * (15 s after it's ready). The music's audio focus is always handed back, because while this app holds
 * it the radio treats it as the one playing, and the steering-wheel skip/restart buttons stop reaching Spotify.
 *
 * Errors carry what the microphone did, so the page can log it: "<code>|<ready 0/1>|<speech 0/1>|<loudest dB>".
 * Must be used on the main thread.
 */
final class VoiceInput {
    interface Out {
        void js(String script);
        /** Listening is over (result, error, stop or watchdog) and the music's focus is handed back. */
        void ended();
    }

    private static final long READY_MS = 5000, ANSWER_MS = 15000;

    private final Activity act;
    private final Out out;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private SpeechRecognizer sr;
    private boolean focused, listening, ready, speech;
    private float loudest = -100f;
    private Object focusReq;                 // AudioFocusRequest (API 26+)
    private final AudioManager.OnAudioFocusChangeListener focusListener = new AudioManager.OnAudioFocusChangeListener() {
        @Override public void onAudioFocusChange(int change) { }
    };
    private final Runnable watchdog = new Runnable() {
        @Override public void run() {
            if (!listening) return;
            finish("error", ready ? "timeout" : "stuck");
        }
    };

    VoiceInput(Activity act, Out out) { this.act = act; this.out = out; }

    static boolean available(Context c) {
        try { return SpeechRecognizer.isRecognitionAvailable(c); } catch (Exception e) { return false; }
    }

    void start() {
        drop();                                                    // never reuse one: it can stay busy
        listening = true; ready = false; speech = false; loudest = -100f;
        try {
            sr = SpeechRecognizer.createSpeechRecognizer(act);
            sr.setRecognitionListener(new Listener(sr));          // a late call from an old one is ignored
            Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US")
                    .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
                    .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, act.getPackageName());
            focus(true);
            sr.startListening(i);
            handler.removeCallbacks(watchdog);
            handler.postDelayed(watchdog, READY_MS);
            send("listening", null);
        } catch (Exception e) {
            finish("error", "start");
        }
    }

    void stop() { finish("idle", null); }

    void destroy() {
        handler.removeCallbacks(watchdog);
        listening = false;
        drop();
        focus(false);
    }

    /** Ends this listen once: recognizer gone, focus back, the page told, the app told. */
    private void finish(String state, String data) {
        boolean was = listening;
        listening = false;
        handler.removeCallbacks(watchdog);
        drop();
        focus(false);
        if ("error".equals(state)) data = data + "|" + (ready ? 1 : 0) + "|" + (speech ? 1 : 0) + "|" + Math.round(loudest);
        send(state, data);
        if (was) out.ended();
    }

    private void drop() {
        if (sr == null) return;
        SpeechRecognizer r = sr;
        sr = null;
        try { r.cancel(); } catch (Exception ignored) { }
        try { r.destroy(); } catch (Exception ignored) { }
    }

    @SuppressWarnings("deprecation")
    private void focus(boolean on) {
        AudioManager am = (AudioManager) act.getSystemService(Context.AUDIO_SERVICE);
        if (am == null || on == focused) return;
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                if (focusReq == null) focusReq = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                        .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                        .setOnAudioFocusChangeListener(focusListener, handler).build();
                if (on) focused = am.requestAudioFocus((AudioFocusRequest) focusReq) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
                else { am.abandonAudioFocusRequest((AudioFocusRequest) focusReq); focused = false; }
            } else {
                if (on) focused = am.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC,
                        AudioManager.AUDIOFOCUS_GAIN_TRANSIENT) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
                else { am.abandonAudioFocus(focusListener); focused = false; }
            }
        } catch (Exception e) { if (!on) focused = false; }
    }

    private void send(String state, String data) {
        out.js("window.lyricsVoice&&lyricsVoice(" + JSONObject.quote(state) + "," + (data == null ? "null" : JSONObject.quote(data)) + ")");
    }

    private static ArrayList<String> heard(Bundle b) {
        ArrayList<String> l = b == null ? null : b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        return l == null ? new ArrayList<String>() : l;
    }

    private final class Listener implements RecognitionListener {
        private final SpeechRecognizer r;
        Listener(SpeechRecognizer r) { this.r = r; }
        private boolean mine() { return listening && r == sr; }

        @Override public void onReadyForSpeech(Bundle params) {
            if (!mine()) return;
            ready = true;
            handler.removeCallbacks(watchdog);
            handler.postDelayed(watchdog, ANSWER_MS);
            send("ready", null);
        }
        @Override public void onBeginningOfSpeech() { if (mine()) speech = true; }
        @Override public void onRmsChanged(float rmsdB) { if (mine() && rmsdB > loudest) loudest = rmsdB; }
        @Override public void onBufferReceived(byte[] buffer) { }
        @Override public void onEndOfSpeech() { }
        @Override public void onEvent(int eventType, Bundle params) { }

        @Override public void onPartialResults(Bundle b) {
            if (!mine()) return;
            ArrayList<String> l = heard(b);
            if (!l.isEmpty()) send("partial", l.get(0));
        }

        @Override public void onResults(Bundle b) {
            if (!mine()) return;
            finish("result", new JSONArray(heard(b)).toString());
        }

        @Override public void onError(int error) {
            if (!mine()) return;
            finish("error", String.valueOf(error));
        }
    }
}
