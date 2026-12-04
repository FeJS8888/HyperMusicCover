package com.os4.musiccover;

final class CardGestureTiming {
    private CardGestureTiming() {}

    static boolean isLyricsTap(long held, int timeout) {
        return held >= 0 && held < timeout;
    }

    static boolean outsideSlop(float dx, float dy, int slop) {
        return dx * dx + dy * dy > slop * slop;
    }
}
