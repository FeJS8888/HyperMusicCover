package com.os4.musiccover.clock;

import android.os.Looper;
import android.os.SystemClock;
import android.view.Choreographer;
import android.view.View;
import com.os4.musiccover.Gen;
import com.os4.musiccover.Main;
import com.os4.musiccover.Settings;
import com.os4.musiccover.Xp;
import java.util.Map;
import java.util.WeakHashMap;

/** Final text/glass setters of the lock clock. Only the displayed ARGB is interpolated. */
public final class ClockInkFade {
    private ClockInkFade() {}
    private static final String[] SETTERS = {"setTextColor", "setGlassColor"};
    private static final class Channel {
        final InkRamp ramp = new InkRamp();
        int raw, wallpaper, lastCoverRaw;
        boolean hasWallpaper, hasCoverRaw;
    }
    private static final WeakHashMap<View, Channel[]> glyphs = new WeakHashMap<>();
    private static long finish, acceptUntil;
    private static boolean scheduled;
    private static View painting;
    private static int paintingKind, transitions, intermediateFrames;

    /** Called on the UI thread before the first repaint of a new scene. */
    public static void scene(boolean animate) {
        long now = SystemClock.uptimeMillis();
        finish = animate && Main.sScreenOn ? now + Main.fadeMsFor(Settings.SPRING.get()) : now;
        acceptUntil = finish > now ? finish + 1000 : 0; // includes the OEM's confirming extraction
        refreshTargets(now);
    }

    /** The new artwork, including a kept composition, is ready for display. */
    public static void artwork(int tint) {
        if (!Main.sCoverMode || tint == Main.sCoverTint) return;
        Main.sCoverTint = tint;
        long now = SystemClock.uptimeMillis();
        if (finish <= now) finish = now + 180; // wallpaper track crossfade
        acceptUntil = finish + 1000;
        refreshTargets(now);
    }

    public static boolean replaying(View v, int kind) { return painting == v && paintingKind == kind; }

    /** Called at the original setter. Do not create or replay an Android view off its UI thread. */
    public static int color(View v, int kind, int raw) {
        if (Looper.myLooper() != Looper.getMainLooper()) return raw;
        Channel[] channels = glyphs.get(v);
        if (channels == null) { channels = new Channel[2]; glyphs.put(v, channels); }
        Channel c = channels[kind];
        if (c == null) channels[kind] = c = new Channel();
        long now = SystemClock.uptimeMillis();
        c.raw = raw;
        if (Main.sScreenOn && Main.sCoverMode) { c.lastCoverRaw = raw; c.hasCoverRaw = true; }
        else if (Main.sScreenOn && (now > acceptUntil || !c.hasCoverRaw || raw != c.lastCoverRaw)) {
            c.wallpaper = raw; c.hasWallpaper = true;
        }
        aim(v, c, now);
        return c.ramp.sample(now);
    }

    private static void aim(View v, Channel c, long now) {
        int raw = !Main.sCoverMode && Main.sScreenOn && now < acceptUntil && c.hasWallpaper
                && c.hasCoverRaw && c.raw == c.lastCoverRaw ? c.wallpaper : c.raw;
        int target = Main.clockInkTarget(v, raw);
        if (!Main.sScreenOn || now >= acceptUntil || !v.isAttachedToWindow()) c.ramp.snap(target);
        else if (target != c.ramp.to || !c.ramp.initialized) {
            // A late palette correction gets a short blend too. Identical writes from the OEM's
            // own animation must not restart the ramp on every frame.
            long end = Math.max(finish, now + 100);
            c.ramp.aim(target, now, end);
            if (c.ramp.shown != target) { transitions++; schedule(); }
        }
    }

    private static void refreshTargets(long now) {
        for (Map.Entry<View, Channel[]> e : glyphs.entrySet()) {
            View v = e.getKey();
            if (v == null || !v.isAttachedToWindow()) continue;
            for (Channel c : e.getValue()) if (c != null) aim(v, c, now);
        }
    }

    private static void schedule() { if (!scheduled) { scheduled = true; Gen.frame(FRAME); } }
    private static final Choreographer.FrameCallback FRAME = nanos -> {
        scheduled = false;
        if (!Main.sScreenOn) { finish = acceptUntil = 0; return; }
        long now = SystemClock.uptimeMillis();
        boolean mid = false;
        for (Map.Entry<View, Channel[]> e : glyphs.entrySet()) {
            View v = e.getKey();
            if (v == null || !v.isAttachedToWindow()) continue;
            Channel[] channels = e.getValue();
            for (int kind = 0; kind < channels.length; kind++) {
                Channel c = channels[kind];
                if (c == null || c.ramp.shown == c.ramp.to) continue;
                int old = c.ramp.shown, next = c.ramp.sample(now);
                if (old != next) {
                    painting = v; paintingKind = kind;
                    try { Xp.callMethod(v, SETTERS[kind], next); }
                    catch (Throwable t) { c.ramp.snap(c.ramp.to); Xp.w("MCInk: " + t); }
                    finally { painting = null; }
                }
                if (next != c.ramp.to) { mid |= old != next; schedule(); }
            }
        }
        if (mid) intermediateFrames++;
    };
    public static String describe() { return "inkTransitions=" + transitions + " intermediateFrames=" + intermediateFrames; }
}
