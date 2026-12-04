package com.os4.musiccover;

/** Separates the existing quick lyrics tap from the card-only cover long press. */
final class TwoFingerGesturePolicy {
    enum Action { NONE, LYRICS_TAP, COVER_LONG_PRESS }

    private TwoFingerGesturePolicy() {}

    static Action classify(long heldMs, long longPressTimeoutMs, boolean bothStartedOnCard) {
        if (heldMs < 0L) return Action.NONE;
        if (heldMs <= longPressTimeoutMs) return Action.LYRICS_TAP;
        return bothStartedOnCard ? Action.COVER_LONG_PRESS : Action.NONE;
    }
}
