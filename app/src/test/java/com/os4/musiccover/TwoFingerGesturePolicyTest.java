package com.os4.musiccover;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class TwoFingerGesturePolicyTest {
    @Test public void quickTwoFingerTapStillSwitchesLyricsAnywhere() {
        assertEquals(TwoFingerGesturePolicy.Action.LYRICS_TAP,
                TwoFingerGesturePolicy.classify(300L, 500L, false));
        assertEquals(TwoFingerGesturePolicy.Action.LYRICS_TAP,
                TwoFingerGesturePolicy.classify(500L, 500L, true));
    }

    @Test public void longPressSwitchesCoverOnlyWhenBothFingersStartedOnSongCard() {
        assertEquals(TwoFingerGesturePolicy.Action.COVER_LONG_PRESS,
                TwoFingerGesturePolicy.classify(501L, 500L, true));
        assertEquals(TwoFingerGesturePolicy.Action.NONE,
                TwoFingerGesturePolicy.classify(501L, 500L, false));
    }

    @Test public void invalidElapsedTimeDoesNothing() {
        assertEquals(TwoFingerGesturePolicy.Action.NONE,
                TwoFingerGesturePolicy.classify(-1L, 500L, true));
    }
}
