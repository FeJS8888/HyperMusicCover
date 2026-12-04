package com.os4.musiccover.clock;

/** One glyph channel. A new destination starts at the colour already painted. */
final class InkRamp {
    int from, to, shown;
    long start, end;
    boolean initialized;

    void snap(int color) {
        from = to = shown = color;
        initialized = true;
        end = 0;
    }

    void aim(int color, long now, long finish) {
        if (!initialized || finish <= now) { snap(color); return; }
        if (color == to) return;
        from = shown;
        to = color;
        start = now;
        end = finish;
    }

    int sample(long now) {
        if (now >= end || from == to) return shown = to;
        float t = Math.max(0f, (now - start) / (float) (end - start));
        float u = 1f - t;
        t = 1f - u*u*u;  // the wallpaper fade's cubic ease-out
        int c = 0;
        for (int shift = 0; shift <= 24; shift += 8) {
            int a = from >>> shift & 255, b = to >>> shift & 255;
            c |= Math.round(a + (b - a) * t) << shift;
        }
        return shown = c;
    }
}
