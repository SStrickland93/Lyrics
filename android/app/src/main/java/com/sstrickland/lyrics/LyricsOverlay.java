package com.sstrickland.lyrics;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * A thin strip that floats over other apps (Google Maps, mostly) while the Lyrics app is in the
 * background: the current and next lyric line, play/pause, next, and a button back to the app.
 * The page sends the song, its lyrics and the playback position; this keeps time between updates.
 * The strip can be dragged anywhere, and remembers where it was left.
 */
final class LyricsOverlay {

    interface Actions {
        void control(String what);   // "toggle" or "next"
        void openApp();
    }

    private final Context ctx;
    private final Actions actions;
    private final WindowManager wm;
    private final SharedPreferences prefs;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private LinearLayout root;
    private TextView nowView, nextView;
    private ImageView playView;
    private WindowManager.LayoutParams lp;
    private boolean showing = false;

    // Song state from the page.
    private String songId = "", title = "", artist = "";
    private double[] times = new double[0];
    private String[] texts = new String[0];
    private boolean playing = false, hasState = false;
    private double basePos = 0, duration = 0;
    private long baseAt = 0;
    private int shownIdx = -2;
    private String shownNow = null;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            render();
            if (showing) handler.postDelayed(this, 200);
        }
    };

    LyricsOverlay(Context c, Actions a) {
        ctx = c.getApplicationContext();
        actions = a;
        wm = (WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
        prefs = ctx.getSharedPreferences("overlay", Context.MODE_PRIVATE);
    }

    static boolean permitted(Context c) {
        return Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(c);
    }

    boolean enabled() { return prefs.getBoolean("enabled", false); }
    void setEnabled(boolean on) { prefs.edit().putBoolean("enabled", on).apply(); if (!on) hide(); }
    boolean hasSong() { return hasState && songId.length() > 0; }

    /** New state from the page (a JSON object; "lines" only comes when the song or its lyrics change). */
    void setState(JSONObject st) {
        String id = st.optString("id", "");
        if (!id.equals(songId)) { times = new double[0]; texts = new String[0]; }
        songId = id;
        title = st.optString("title", "");
        artist = st.optString("artist", "");
        playing = st.optBoolean("playing", false);
        basePos = st.optDouble("pos", 0);
        duration = st.optDouble("dur", 0);
        baseAt = SystemClock.elapsedRealtime();
        JSONArray lines = st.optJSONArray("lines");
        if (lines != null) {
            int n = lines.length();
            times = new double[n];
            texts = new String[n];
            for (int i = 0; i < n; i++) {
                JSONArray l = lines.optJSONArray(i);
                times[i] = l == null ? 0 : l.optDouble(0, 0);
                texts[i] = l == null ? "" : l.optString(1, "");
            }
        }
        hasState = true;
        shownIdx = -2;
        if (showing) render();
    }

    private double position() {
        double p = basePos + (playing ? (SystemClock.elapsedRealtime() - baseAt) / 1000.0 : 0);
        return duration > 0 ? Math.min(p, duration + 30) : p;
    }

    private int dp(float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, ctx.getResources().getDisplayMetrics());
    }

    private ImageView button(int icon, String label, View.OnClickListener click) {
        ImageView b = new ImageView(ctx);
        b.setImageResource(icon);
        b.setContentDescription(label);
        b.setColorFilter(Color.WHITE);
        b.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        int p = dp(10);
        b.setPadding(p, p, p, p);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(0x26FFFFFF);
        b.setBackground(bg);
        b.setOnClickListener(click);
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(dp(48), dp(48));
        l.leftMargin = dp(8);
        b.setLayoutParams(l);
        return b;
    }

    private void build() {
        root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.HORIZONTAL);
        root.setGravity(Gravity.CENTER_VERTICAL);
        int p = dp(10);
        root.setPadding(dp(16), p, p, p);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(18));
        bg.setColor(0xEB101820);
        bg.setStroke(dp(1), 0x33FFFFFF);
        root.setBackground(bg);
        if (Build.VERSION.SDK_INT >= 21) root.setElevation(dp(8));

        LinearLayout text = new LinearLayout(ctx);
        text.setOrientation(LinearLayout.VERTICAL);
        nowView = new TextView(ctx);
        nowView.setTextColor(0xFFF2EFE6);
        nowView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        nowView.setTypeface(nowView.getTypeface(), android.graphics.Typeface.BOLD);
        nowView.setSingleLine(true);
        nowView.setEllipsize(TextUtils.TruncateAt.END);
        nextView = new TextView(ctx);
        nextView.setTextColor(0xFF8E9BA6);
        nextView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        nextView.setSingleLine(true);
        nextView.setEllipsize(TextUtils.TruncateAt.END);
        text.addView(nowView);
        text.addView(nextView);
        root.addView(text, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        playView = button(android.R.drawable.ic_media_pause, "Play or pause", new View.OnClickListener() {
            @Override public void onClick(View v) {
                // Show the change straight away; the page confirms it a moment later.
                basePos = position(); baseAt = SystemClock.elapsedRealtime(); playing = !playing;
                render();
                actions.control("toggle");
            }
        });
        root.addView(playView);
        root.addView(button(android.R.drawable.ic_media_next, "Next song", new View.OnClickListener() {
            @Override public void onClick(View v) { actions.control("next"); }
        }));
        ImageView open = button(R.mipmap.ic_launcher, "Back to Lyrics", new View.OnClickListener() {
            @Override public void onClick(View v) { actions.openApp(); }
        });
        open.clearColorFilter();
        open.setPadding(dp(4), dp(4), dp(4), dp(4));
        root.addView(open);
        root.addView(button(android.R.drawable.ic_menu_close_clear_cancel, "Hide until you open Lyrics again", new View.OnClickListener() {
            @Override public void onClick(View v) { hide(); }
        }));

        // Drag the strip by its text.
        text.setOnTouchListener(new View.OnTouchListener() {
            float downX, downY; int startX, startY; boolean moved;
            final int slop = ViewConfiguration.get(ctx).getScaledTouchSlop();
            @Override public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = e.getRawX(); downY = e.getRawY(); startX = lp.x; startY = lp.y; moved = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float dx = e.getRawX() - downX, dy = e.getRawY() - downY;
                        if (!moved && Math.abs(dx) + Math.abs(dy) < slop) return true;
                        moved = true;
                        lp.x = startX + (int) dx; lp.y = startY + (int) dy;
                        try { wm.updateViewLayout(root, lp); } catch (Exception ignored) { }
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (moved) prefs.edit().putInt("x", lp.x).putInt("y", lp.y).apply();
                        else actions.openApp();   // a plain tap on the words opens the app
                        return true;
                }
                return false;
            }
        });

        @SuppressWarnings("deprecation")
        int type = Build.VERSION.SDK_INT >= 26
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
        DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
        int width = Math.min((int) (dm.widthPixels * 0.62f), dp(760));
        lp = new WindowManager.LayoutParams(width, WindowManager.LayoutParams.WRAP_CONTENT, type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.x = prefs.getInt("x", (dm.widthPixels - width) / 2);
        lp.y = prefs.getInt("y", dm.heightPixels - dp(190));
        // Keep it on screen if the screen size changed since it was last moved.
        lp.x = Math.max(0, Math.min(lp.x, dm.widthPixels - dp(120)));
        lp.y = Math.max(0, Math.min(lp.y, dm.heightPixels - dp(70)));
    }

    void show() {
        if (showing || !permitted(ctx) || !hasSong()) return;
        if (root == null) build();
        try {
            wm.addView(root, lp);
            showing = true;
            shownIdx = -2; shownNow = null;
            handler.post(tick);
        } catch (Exception e) {
            showing = false;
        }
    }

    void hide() {
        handler.removeCallbacks(tick);
        if (!showing) return;
        showing = false;
        try { wm.removeView(root); } catch (Exception ignored) { }
    }

    boolean isShowing() { return showing; }

    private void render() {
        if (root == null) return;
        playView.setImageResource(playing ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play);
        String now, next;
        if (times.length > 0) {
            double pos = position();
            int idx = -1;
            for (int i = 0; i < times.length; i++) { if (times[i] <= pos) idx = i; else break; }
            if (idx == shownIdx && shownNow != null) return;
            shownIdx = idx;
            now = idx >= 0 && texts[idx].length() > 0 ? texts[idx] : "♪";
            next = idx + 1 < texts.length ? texts[idx + 1] : "";
            if (idx < 0) { now = title; next = texts.length > 0 ? texts[0] : artist; }
        } else {
            now = title.length() > 0 ? title : "Lyrics";
            next = artist.length() > 0 ? artist + (playing ? "" : " · paused") : "";
        }
        if (now.equals(shownNow) && next.contentEquals(nextView.getText())) return;
        shownNow = now;
        nowView.setText(now);
        nextView.setText(next);
        nextView.setVisibility(next.length() > 0 ? View.VISIBLE : View.GONE);
    }
}
