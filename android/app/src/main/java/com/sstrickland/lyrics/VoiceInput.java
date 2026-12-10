package com.sstrickland.lyrics;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.os.Bundle;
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
 * Must be used on the main thread.
 */
final class VoiceInput implements RecognitionListener {
    interface Out { void js(String script); }

    private final Activity act;
    private final Out out;
    private SpeechRecognizer sr;
    private boolean focused;
    private final AudioManager.OnAudioFocusChangeListener focusListener = new AudioManager.OnAudioFocusChangeListener() {
        @Override public void onAudioFocusChange(int change) { }
    };

    VoiceInput(Activity act, Out out) { this.act = act; this.out = out; }

    static boolean available(Context c) {
        try { return SpeechRecognizer.isRecognitionAvailable(c); } catch (Exception e) { return false; }
    }

    void start() {
        try {
            if (sr == null) { sr = SpeechRecognizer.createSpeechRecognizer(act); sr.setRecognitionListener(this); }
            else sr.cancel();
            Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US")
                    .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
                    .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, act.getPackageName());
            focus(true);
            sr.startListening(i);
            send("listening", null);
        } catch (Exception e) {
            focus(false);
            send("error", "start");
        }
    }

    void stop() {
        try { if (sr != null) sr.cancel(); } catch (Exception ignored) { }
        focus(false);
        send("idle", null);
    }

    void destroy() {
        try { if (sr != null) sr.destroy(); } catch (Exception ignored) { }
        sr = null;
        focus(false);
    }

    @SuppressWarnings("deprecation")
    private void focus(boolean on) {
        AudioManager am = (AudioManager) act.getSystemService(Context.AUDIO_SERVICE);
        if (am == null || on == focused) return;
        try {
            if (on) focused = am.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
            else { am.abandonAudioFocus(focusListener); focused = false; }
        } catch (Exception ignored) { }
    }

    private void send(String state, String data) {
        out.js("window.lyricsVoice&&lyricsVoice(" + JSONObject.quote(state) + "," + (data == null ? "null" : JSONObject.quote(data)) + ")");
    }

    private static ArrayList<String> heard(Bundle b) {
        ArrayList<String> l = b == null ? null : b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        return l == null ? new ArrayList<String>() : l;
    }

    @Override public void onReadyForSpeech(Bundle params) { send("ready", null); }
    @Override public void onBeginningOfSpeech() { }
    @Override public void onRmsChanged(float rmsdB) { }
    @Override public void onBufferReceived(byte[] buffer) { }
    @Override public void onEndOfSpeech() { }
    @Override public void onEvent(int eventType, Bundle params) { }

    @Override public void onPartialResults(Bundle b) {
        ArrayList<String> l = heard(b);
        if (!l.isEmpty()) send("partial", l.get(0));
    }

    @Override public void onResults(Bundle b) {
        focus(false);
        send("result", new JSONArray(heard(b)).toString());
    }

    @Override public void onError(int error) {
        focus(false);
        send("error", String.valueOf(error));
    }
}
