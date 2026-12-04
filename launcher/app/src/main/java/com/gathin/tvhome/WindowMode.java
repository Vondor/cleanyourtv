package com.gathin.tvhome;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;

import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * Fork: "window mode". Home shows only the wallpaper (the window view) at start-up, after the screen comes back
 * on, and after {@code window_mode_idle_s} seconds without a key. The first key press fades the clock, buttons and
 * tiles back in and is otherwise swallowed. Off unless the theme's config.json sets "window_mode": true.
 */
final class WindowMode {
    static final String WALLPAPER_TAG = "wallpaper";
    private static final long FADE_MS = 700;

    private final ViewGroup root;
    private final boolean enabled;
    private final long idleMs;
    private final Map<View, Float> saved = new HashMap<>();
    private java.util.function.Consumer<Boolean> sound;
    private boolean soundOn = true;

    /** Fork: told true while the bare window shows (play the video's own sound), false when the UI is back. */
    void setSoundListener(java.util.function.Consumer<Boolean> listener) { sound = listener; if (hidden) tellSound(true); }

    private void tellSound(boolean on) { if (sound != null && soundOn) sound.accept(on); else if (sound != null && !on) sound.accept(false); }
    private boolean hidden;
    private boolean swallowUp;
    private boolean resumed;
    private final Runnable hideLater = () -> hide(true);
    private final BroadcastReceiver screenOn = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { hide(false); }
    };

    /** The theme overlay's config.json, or null when there is none or it is not JSON. */
    static JSONObject themeJson(Context context) {
        try {
            File dir = Config.dir(context);
            File f = dir == null ? null : new File(dir, "config.json");
            if (f == null || !f.isFile() || f.length() >= 64 * 1024) return null;
            byte[] b = new byte[(int) f.length()];
            try (FileInputStream in = new FileInputStream(f)) { int n = 0; while (n < b.length) { int r = in.read(b, n, b.length - n); if (r < 0) break; n += r; } }
            return new JSONObject(new String(b, StandardCharsets.UTF_8));
        } catch (Exception e) {
            return null;
        }
    }

    /** A non-empty string key of the theme's config.json, or null. */
    static String themeString(Context context, String key) {
        JSONObject json = themeJson(context);
        String v = json == null ? "" : json.optString(key, "").trim();
        return v.isEmpty() ? null : v;
    }

    WindowMode(Context context, ViewGroup root) {
        this.root = root;
        boolean on = false;
        long idle = 60_000L;
        JSONObject json = themeJson(context);
        if (json != null) {
            on = json.optBoolean("window_mode", false);
            soundOn = json.optBoolean("window_mode_sound", true);
            idle = Math.max(0, json.optLong("window_mode_idle_s", 60)) * 1000L;
        }
        enabled = on;
        idleMs = idle;
        if (enabled) {
            try { context.registerReceiver(screenOn, new IntentFilter(Intent.ACTION_SCREEN_ON)); } catch (Exception ignored) { }
            root.post(() -> hide(false));   // also after a wallpaper change: a preview of the window
        }
    }

    void destroy(Context context) {
        root.getViewTreeObserver().removeOnPreDrawListener(keepHidden);
        root.removeCallbacks(hideLater);
        if (enabled) try { context.unregisterReceiver(screenOn); } catch (Exception ignored) { }
    }

    void onResume() { resumed = true; poke(); }

    void onPause() { resumed = false; root.removeCallbacks(hideLater); }

    /** Any user interaction restarts the idle countdown. */
    void poke() {
        root.removeCallbacks(hideLater);
        if (enabled && resumed && !hidden && idleMs > 0) root.postDelayed(hideLater, idleMs);
    }

    /** True when the key was used to bring the UI back (or is the matching release). */
    boolean consume(KeyEvent event) {
        if (!enabled) return false;
        int code = event.getKeyCode();
        if (code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_VOLUME_DOWN || code == KeyEvent.KEYCODE_VOLUME_MUTE) return false;
        if (hidden && event.getAction() == KeyEvent.ACTION_DOWN) { show(); swallowUp = true; return true; }
        if (swallowUp && event.getAction() == KeyEvent.ACTION_UP) { swallowUp = false; return true; }
        return false;
    }

    private void hide(boolean animate) {
        if (!enabled || hidden) return;
        hidden = true;
        tellSound(true);
        root.removeCallbacks(hideLater);
        for (int i = 0; i < root.getChildCount(); i++) {
            View v = root.getChildAt(i);
            if (WALLPAPER_TAG.equals(v.getTag())) continue;
            v.animate().cancel();
            saved.put(v, v.getAlpha());
            if (animate) v.animate().alpha(0f).setDuration(FADE_MS).start(); else v.setAlpha(0f);
        }
        root.getViewTreeObserver().removeOnPreDrawListener(keepHidden);
        if (!animate) root.getViewTreeObserver().addOnPreDrawListener(keepHidden);
        else root.postDelayed(() -> { if (hidden) root.getViewTreeObserver().addOnPreDrawListener(keepHidden); }, FADE_MS + 50);
        root.postDelayed(reapply, 900);
        root.postDelayed(reapply, 2500);
    }

    /** Views that animate themselves in after start-up (the glass highlight) are faded out again. */
    private final Runnable reapply = this::reapplyHide;
    /** While hidden, anything that fades itself back in (the glass focus highlight after a resume) is kept at 0. */
    private final android.view.ViewTreeObserver.OnPreDrawListener keepHidden = () -> { reapplyNow(); return true; };

    private void reapplyNow() {
        if (!hidden) return;
        for (int i = 0; i < root.getChildCount(); i++) {
            View v = root.getChildAt(i);
            if (WALLPAPER_TAG.equals(v.getTag()) || v.getAlpha() == 0f) continue;
            if (!saved.containsKey(v)) saved.put(v, v.getAlpha());
            v.animate().cancel();
            v.setAlpha(0f);
        }
    }

    private void reapplyHide() {
        if (!hidden) return;
        for (int i = 0; i < root.getChildCount(); i++) {
            View v = root.getChildAt(i);
            if (WALLPAPER_TAG.equals(v.getTag()) || v.getAlpha() == 0f) continue;
            if (!saved.containsKey(v)) saved.put(v, v.getAlpha());
            v.animate().cancel();
            v.animate().alpha(0f).setDuration(200).start();
        }
    }

    private void show() {
        tellSound(false);
        root.removeCallbacks(reapply);
        root.getViewTreeObserver().removeOnPreDrawListener(keepHidden);
        hidden = false;
        for (int i = 0; i < root.getChildCount(); i++) {
            View v = root.getChildAt(i);
            if (WALLPAPER_TAG.equals(v.getTag())) continue;
            v.animate().cancel();
            Float a = saved.get(v);
            v.animate().alpha(a == null ? 1f : a).setDuration(FADE_MS).start();
        }
        saved.clear();
        poke();
    }
}
