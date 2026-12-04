package com.os4.musiccover;

import org.junit.Test;
import static org.junit.Assert.*;

public class CardGestureTimingTest {
    @Test public void twoFingerHoldCannotAlsoToggleLyrics() {
        assertTrue(CardGestureTiming.isLyricsTap(299, 300));
        assertFalse(CardGestureTiming.isLyricsTap(300, 300));
        assertFalse(CardGestureTiming.isLyricsTap(650, 300));
        assertFalse(CardGestureTiming.isLyricsTap(-1, 300));
    }

    @Test public void diagonalDragCancelsButSmallJitterDoesNot() {
        assertFalse(CardGestureTiming.outsideSlop(3, -4, 5));
        assertTrue(CardGestureTiming.outsideSlop(-4, 4, 5));
    }
}
