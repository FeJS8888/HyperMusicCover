package com.os4.musiccover.cover;

/** Decisions shared by cache hits and downloaded candidates. */
final class ArtworkQuality {
    static boolean undersized(int width, int target) {
        return width > 0 && (long) width * 4 < (long) target * 3;
    }

    static boolean improves(int w, int h, int cw, int ch) {
        return w > 0 && h > 0 && cw >= w * 1.25 && ch >= h * 1.25
                && Math.abs((double) cw * h / ((double) ch * w) - 1) < .025;
    }

    // Compare corresponding regions, not just a dominant colour. Tolerate JPEG noise;
    // reject a different edition even when it shares most of the background.
    static boolean matches(int[] a, int[] b) {
        if (a.length == 0 || a.length != b.length) return false;
        int sum = 0, outliers = 0;
        for (int i = 0; i < a.length; i++) {
            int d = 0;
            for (int shift = 0; shift <= 24; shift += 8)
                d += Math.abs(((a[i] >>> shift) & 255) - ((b[i] >>> shift) & 255));
            sum += d;
            if (d > 70) outliers++;
        }
        return sum <= 21 * a.length && outliers * 20 <= a.length;
    }
}
