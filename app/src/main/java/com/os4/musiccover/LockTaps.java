package com.os4.musiccover;

import com.os4.musiccover.card.CardTouch;
import com.os4.musiccover.island.MiniPlayerRuntime;
import java.util.List;
import com.os4.musiccover.immersive.ImmersiveHost;
import android.content.Context;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

/**
 * Gestures on the lock screen: the two-finger tap that swaps the cover and the lyrics, and the
 * single-finger long press on the media card that toggles the cover, with the trail it keeps for
 * `op mini`.
 *
 * Carved out of Main as it was (2026-10-14, after ClockViews): every member moved whole with its
 * comments, references across the line prefixed with Main. or LockTaps., nothing else changed.
 */
public final class LockTaps {
    private LockTaps() {}

    // ---- two-finger gestures: lyrics tap and media-card cover long press
    /** Where the two fingers went down, and when; 0 = no candidate in progress. */
    static long sTwoDownAt;

    static float sTwoX0, sTwoY0, sTwoX1, sTwoY1;

    /** Keeps the card's one-finger collapse recognizer out of a two-finger gesture stream. */
    static boolean sTwoGesture;

    /** Replaced by the framework's own slop as soon as there is a context to ask. */
    static float sTwoSlop = 48f;

    /** The system cancelled this gesture. Watched on, not given up - see ACTION_CANCEL below. */
    static boolean sTwoCancelled;

    /** Diagnostics for `op twotap`: how many two-finger downs were seen, and what became of them. */
    static int sTwoSeen, sTwoFired;

    static String sTwoWhy = "nothing yet";

    static int sTwoMaxPointers;

    /**
     * A quick two-finger tap toggles lyrics. Preserve the OEM's intermediate CANCEL here;
     * single-finger holds are tracked separately and do stop on cancellation.
     */
    static void feedTwoFingerTap(MotionEvent ev) {
        if (ev.getPointerCount() > sTwoMaxPointers) sTwoMaxPointers = ev.getPointerCount();
        noteTwoAction(ev);
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                sTwoDownAt = 0L;
                sTwoCancelled = false;
                sTwoGesture = false;
                break;
            case MotionEvent.ACTION_CANCEL:
                // Not the end of the touch stream here, and not a reason to drop the candidate.
                // The lock screen cancels as soon as the second finger lands - measured trail
                // DdXuU, with no move in it at all (2026-09-16) - and then delivers the real
                // POINTER_UP and UP to this window anyway. Giving up on the cancel is what made
                // all eight two-finger taps of that recording do nothing. A gesture the system
                // has genuinely taken away is kept from firing by the slop and the long-press
                // timeout below, both of which still apply, and by the next DOWN clearing this.
                if (sTwoDownAt != 0L) sTwoCancelled = true;
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
                // This stays set through the OEM's intermediate CANCEL, until the next DOWN.
                sTwoGesture = true;
                if (ev.getPointerCount() != 2) {
                    // A third finger: not this gesture.
                    sTwoDownAt = 0L;
                    sTwoWhy = "a third finger (" + ev.getPointerCount() + ")";
                    break;
                }
                sTwoSeen++;
                sTwoWhy = "two fingers down";
                sTwoCancelled = false;
                sTwoDownAt = ev.getEventTime();
                sTwoX0 = ev.getX(0);
                sTwoY0 = ev.getY(0);
                sTwoX1 = ev.getX(1);
                sTwoY1 = ev.getY(1);
                if (Main.sAppCtx != null) {
                    sTwoSlop = android.view.ViewConfiguration.get(Main.sAppCtx).getScaledTouchSlop()
                            * 1.5f;
                }
                break;
            case MotionEvent.ACTION_MOVE:
                if (sTwoDownAt == 0L || ev.getPointerCount() < 2) break;
                if (moved(ev.getX(0), ev.getY(0), sTwoX0, sTwoY0)
                        || moved(ev.getX(1), ev.getY(1), sTwoX1, sTwoY1)) {
                    // A pinch, a two-finger swipe, a scroll: not a tap.
                    sTwoDownAt = 0L;
                    sTwoWhy = "moved more than " + Math.round(sTwoSlop) + "px";
                }
                break;
            case MotionEvent.ACTION_POINTER_UP:
            case MotionEvent.ACTION_UP:
                if (sTwoDownAt == 0L) break;
                long held = ev.getEventTime() - sTwoDownAt;
                sTwoDownAt = 0L;
                if (CardGestureTiming.isLyricsTap(held, ViewConfiguration.getLongPressTimeout())) {
                    onTwoFingerTap();
                } else {
                    sTwoWhy = "two-finger hold did not toggle lyrics";
                }
                break;
            default:
                break;
        }
    }

    // Only keep a copy of DOWN while a hold is pending. It supplies the correct source,
    // display and pointer id for the CANCEL sent to the card's ordinary touch targets.
    private static MotionEvent holdDown;
    private static View holdWindow;
    private static int holdSlop;
    private static boolean holdClaimed, sendingHoldCancel;
    static String lastHold = "none";
    static int holdCount;

    private static void cancelHold() {
        if (holdDown == null) return;
        Main.main().removeCallbacks(COVER_DEADLINE);
        holdDown.recycle();
        holdDown = null;
        holdWindow = null;
    }

    private static void armHold(View window, MotionEvent ev) {
        if (!Main.cardCoverGestureAt(ev.getRawX(), ev.getRawY())) return;
        holdWindow = window;
        holdDown = MotionEvent.obtain(ev);
        holdSlop = ViewConfiguration.get(window.getContext()).getScaledTouchSlop();
        Main.main().postAtTime(COVER_DEADLINE, ev.getEventTime() + ViewConfiguration.getLongPressTimeout());
    }

    private static final Runnable COVER_DEADLINE = () -> {
        MotionEvent down = holdDown;
        View window = holdWindow;
        if (down == null) return;
        holdDown = null;
        holdWindow = null;
        try {
            if (!window.isAttachedToWindow() || !Main.cardCoverGestureAt(down.getRawX(), down.getRawY())) return;
            String why = Main.toggleCoverByLongPress();
            if (why != null) { lastHold = why; return; }
            holdClaimed = true;
            holdCount++;
            lastHold = (android.os.SystemClock.uptimeMillis() - down.getEventTime())
                    + "ms haptic=" + coverHaptic(window);
            CardTouch.sCardTap.disarm();
            down.setAction(MotionEvent.ACTION_CANCEL);
            CardTouch.cardSwipe(down);
            sendingHoldCancel = true;
            window.dispatchTouchEvent(down);
        } catch (RuntimeException | LinkageError e) {
            Xp.w(Main.TAG + "card long press failed: " + e);
        } finally {
            sendingHoldCancel = false;
            down.recycle();
        }
    };

    /** Observe every physical event before any of the card/overlay routes can consume it. */
    private static boolean trackHold(MotionEvent ev) {
        int action = ev.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            holdClaimed = false;
            cancelHold();
        } else if (holdClaimed) {
            if (action == MotionEvent.ACTION_UP) holdClaimed = false;
            return true; // The child already got CANCEL; UP cannot also click or fold the card.
        } else if (holdDown != null && (action != MotionEvent.ACTION_MOVE || ev.getPointerCount() != 1
                || CardGestureTiming.outsideSlop(ev.getX() - holdDown.getX(),
                        ev.getY() - holdDown.getY(), holdSlop))) {
            cancelHold();
        }
        return false;
    }

    private static String coverHaptic(View view) {
        if (view == null || !view.isHapticFeedbackEnabled()) return "off";
        try {
            ClassLoader host = view.getContext().getClassLoader();
            int effect = Class.forName("miuix.view.HapticFeedbackConstants", true, host)
                    .getField("MIUI_LONG_PRESS").getInt(null);
            if (Boolean.TRUE.equals(Class.forName("miuix.view.HapticCompat", true, host)
                    .getMethod("performHapticFeedback", View.class, int.class)
                    .invoke(null, view, effect))) return "MIUI_LONG_PRESS";
        } catch (ReflectiveOperationException | LinkageError ignored) { }
        return view.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
                ? "system" : "off";
    }

    /** The last gesture's actions, in order, for `op twotap`. */
    static final StringBuilder sTwoTrail = new StringBuilder();

    /**
     * The last gesture that had a second finger in it, kept whole. The live trail is overwritten
     * by whatever is touched next, and a single tap on the way to reading it used to take the
     * only record of the gesture being diagnosed with it.
     */
    static String sTwoTrailLast = "";

    static void noteTwoAction(MotionEvent ev) {
        int a = ev.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) {
            if (sTwoTrail.indexOf("d") >= 0) sTwoTrailLast = sTwoTrail.toString();
            sTwoTrail.setLength(0);
        }
        if (a == MotionEvent.ACTION_MOVE && sTwoTrail.length() > 0
                && sTwoTrail.charAt(sTwoTrail.length() - 1) == 'm') {
            return;
        }
        if (sTwoTrail.length() > 40) return;
        sTwoTrail.append(a == MotionEvent.ACTION_DOWN ? "D"
                : a == MotionEvent.ACTION_POINTER_DOWN ? "d"
                : a == MotionEvent.ACTION_MOVE ? "m"
                : a == MotionEvent.ACTION_POINTER_UP ? "u"
                : a == MotionEvent.ACTION_UP ? "U"
                : a == MotionEvent.ACTION_CANCEL ? "X" : "?");
    }

    static boolean moved(float x, float y, float fromX, float fromY) {
        float dx = x - fromX, dy = y - fromY;
        return dx * dx + dy * dy > sTwoSlop * sTwoSlop;
    }

    /**
     * Swaps the cover and the lyrics on the lock screen, under the same guards as the cover's
     * own tap: only the lock screen itself, not the bouncer, the control centre or a shade
     * pulled down over an unlocked phone, and only while a track is on the card - there is
     * nothing to show without one.
     *
     * It is a view and not a setting: the app's switch and the state file are left alone, and
     * with the switch off the tap does nothing at all. See LockLyrics.toggleByTap.
     */
    static void onTwoFingerTap() {
        String why = Main.toggleLyricPage();
        if (why == null) sTwoFired++;
        else sTwoWhy = why;
    }

    // ---- double tap to sleep

    /** The OEM's own switch, System `gesture_wakeup`, kept here rather than asked per tap. */
    private static Boolean sSleepOn;
    private static boolean sSleepWatched;

    private static boolean doubleTapToSleepOn() {
        Boolean on = sSleepOn;
        if (on != null) return on;
        Context c = Main.sAppCtx;
        if (c == null) return false;
        if (!sSleepWatched) {
            sSleepWatched = true;
            try {
                Gen.observer(c.getContentResolver(),
                        android.provider.Settings.System.getUriFor("gesture_wakeup"), false,
                        new android.database.ContentObserver(Main.main()) {
                            @Override
                            public void onChange(boolean selfChange) {
                                Context cc = Main.sAppCtx;
                                sSleepOn = cc == null ? null : readSleepSetting(cc);
                            }
                        });
            } catch (Throwable t) {
                Xp.w(Main.TAG + "sleep setting watch failed: " + t);
            }
        }
        sSleepOn = readSleepSetting(c);
        return sSleepOn;
    }

    private static boolean readSleepSetting(Context c) {
        try {
            return android.provider.Settings.System.getInt(
                    c.getContentResolver(), "gesture_wakeup", 0) != 0;
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * The OEM decides double-tap-to-sleep in its own touch handling, which the views over the
     * lock screen take the gesture away from before it runs. Rather than decide it a second
     * time here, the events it would have missed are handed to its own DoubleTapHelper: it
     * sees the whole gesture and sleeps the screen itself, as it always did over the cover.
     */
    private static java.lang.ref.WeakReference<Object> sInjector;
    private static java.lang.reflect.Field sHelperField;
    private static java.lang.reflect.Method sHelperTouch;

    /**
     * Whether the OEM's own touch handling saw this gesture's DOWN.
     *
     * A gesture that reaches it was not taken by a view over the lock screen, so the OEM's
     * DoubleTapHelper already has it and feeding it again counts one tap twice: a single tap
     * on the cover read as a double and slept the screen (measured on the device, 2026-12-01).
     * Only the gestures the views do take - the pill's, the card's - are fed.
     */
    private static boolean sOemOwnsGesture;

    /** Installed with the tap hook: the OEM's injector is where its DoubleTapHelper lives. */
    static void hookInjector(ClassLoader cl) {
        try {
            Class<?> c = Xp.findClass("com.android.keyguard.injector.KeyguardPanelViewInjector", cl);
            Xp.hookAll("sysui.taps.injector", c, "onTouchEvent", chain -> {
                Object self = chain.getThisObject();
                Object held = sInjector == null ? null : sInjector.get();
                if (self != null && self != held) sInjector = new java.lang.ref.WeakReference<>(self);
                // Reaching here at the DOWN means no view took the gesture: the OEM decides it,
                // and the dispatch hook leaves it alone.
                try {
                    java.util.List<Object> a = chain.getArgs();
                    for (int i = 0; i < a.size(); i++) {
                        if (a.get(i) instanceof MotionEvent
                                && ((MotionEvent) a.get(i)).getActionMasked()
                                == MotionEvent.ACTION_DOWN) {
                            sOemOwnsGesture = true;
                            break;
                        }
                    }
                } catch (Throwable ignored) {
                }
                return chain.proceed();
            });
        } catch (Throwable t) {
            Xp.w(Main.TAG + "injector hook failed: " + t);
        }
    }

    /** The OEM's own double tap, fed the events it would otherwise never see. */
    static void feedOemDoubleTap(MotionEvent ev) {
        if (ev == null) return;
        // The OEM saw this gesture itself; handing it the same DOWN again would read as a
        // second tap and sleep the screen on a single tap.
        if (sOemOwnsGesture) return;
        // This runs on every event of a drag; the helper only decides on these three, and
        // asking the keyguard for anything per MOVE is wasted work.
        int action = ev.getActionMasked();
        if (action != MotionEvent.ACTION_DOWN && action != MotionEvent.ACTION_UP
                && action != MotionEvent.ACTION_CANCEL) return;
        if (!doubleTapToSleepOn()) return;
        // bouncerShown(), not bouncerUp(): the pad's view is kept rather than looked up through
        // the whole tree on every tap.
        if (!Main.screenOn() || !Main.keyguardShowing() || Main.bouncerShown()) return;
        Object inj = sInjector == null ? null : sInjector.get();
        if (inj == null) return;
        try {
            if (sHelperField == null) {
                java.lang.reflect.Field f = inj.getClass().getDeclaredField("doubleTapHelper");
                f.setAccessible(true);
                sHelperField = f;
            }
            Object helper = sHelperField.get(inj);
            if (helper == null) return;
            if (sHelperTouch == null) {
                java.lang.reflect.Method m = helper.getClass()
                        .getDeclaredMethod("onTouchEvent", MotionEvent.class);
                m.setAccessible(true);
                sHelperTouch = m;
            }
            sHelperTouch.invoke(helper, ev);
        } catch (Throwable t) {
            Xp.log(Main.TAG + "double tap feed failed: " + t);
        }
    }

    // ---- the island's own taps: a pair there opens the cover once and stops

    /** The OEM's double-tap window plus the measured margin used by its island touch route. */
    private static final long SLEEP_TAP_MS =
            android.view.ViewConfiguration.getDoubleTapTimeout() + 60L;
    private static long sIslandTapAt;
    private static float sIslandTapX, sIslandTapY;
    private static boolean sSwallowRest;
    private static float sIslandSlop = -1f;

    private static float islandSlop() {
        if (sIslandSlop < 0f) {
            Context c = Main.sAppCtx;
            sIslandSlop = c == null ? 100f
                    : android.view.ViewConfiguration.get(c).getScaledDoubleTapSlop();
        }
        return sIslandSlop;
    }

    /** A DOWN the island took. */
    static void noteIslandTapDown(float x, float y) {
        sIslandTapAt = android.os.SystemClock.uptimeMillis();
        sIslandTapX = x;
        sIslandTapY = y;
    }

    /**
     * The island's first tap already opened the cover; the second is taken and dropped, so it
     * neither sleeps the screen nor acts on the cover it opened.
     */
    static boolean takeIslandSecondTap(MotionEvent ev) {
        int action = ev.getActionMasked();
        if (sSwallowRest) {
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                sSwallowRest = false;
            }
            return true;
        }
        if (action != MotionEvent.ACTION_DOWN || sIslandTapAt == 0) return false;
        long now = android.os.SystemClock.uptimeMillis();
        boolean pair = now - sIslandTapAt <= SLEEP_TAP_MS
                && Math.hypot(ev.getRawX() - sIslandTapX, ev.getRawY() - sIslandTapY) <= islandSlop();
        sIslandTapAt = 0;
        if (!pair) return false;
        sSwallowRest = true;
        return true;
    }

    static void hookLockScreenTap(final ClassLoader cl) {
        // Lock-screen gestures are observed at the shade window so the two-finger gestures work
        // over the media card while ordinary one-finger taps continue through to the OEM.
        //
        // Hooked on the shade window's dispatch rather than a child view: this is where the full
        // stream passes before the OEM handles it. Gestures are only observed here, except for
        // the mini player's own routed gestures.
        try {
            Class<?> shade = Xp.findClass(
                    "com.android.systemui.shade.NotificationShadeWindowView", cl);
            Xp.hookAll("sysui.taps.shade_dispatch", shade, "dispatchTouchEvent", chain -> {
                MotionEvent ev = null;
                try {
                    java.util.List<Object> a = chain.getArgs();
                    if (!a.isEmpty() && a.get(0) instanceof MotionEvent) {
                        ev = (MotionEvent) a.get(0);
                    }
                } catch (Throwable ignored) {
                }
                if (sendingHoldCancel) return chain.proceed();
                if (ev != null) {
                    if (trackHold(ev)) return Boolean.TRUE;
                    // The injector hook sets this when the OEM's own handling gets the DOWN;
                    // the answer belongs to one gesture, so it is asked again at every DOWN.
                    if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) sOemOwnsGesture = false;
                    if (takeIslandSecondTap(ev)) return Boolean.TRUE;
                    // A touch on the lit lock screen counts as the user being there.
                    Main.touchKeepsAwake();
                    // Remember overlays at DOWN so later card gestures are ignored if they began
                    // on a control surface that has since moved away.
                    if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) {
                        Main.sGestureOnCentre = Main.controlCenterUp();
                        // The charging animation, for the same reason and at the same point: a
                        // tap on it is what dismisses it, and asking later would be asking after
                        // it had gone. See chargeAnimUp.
                        ChargeAnim.sGestureOnCharge = ChargeAnim.chargeAnimUp();
                    }
                    // A tap on the open immersive page's own target in its row - 高德's turn
                    // arrow - is the page's, and the row must not see it. See
                    // ImmersiveHost.routeTouch.
                    try {
                        if (ImmersiveHost.routeTouch(ev)) return Boolean.TRUE;
                    } catch (Throwable ignored) {
                    }
                    // The one case this hook does more than watch. Returning true without
                    // proceeding takes the gesture out of the dispatch entirely, which is the
                    // only way the artwork can mean something other than "open the player".
                    // A gesture that starts on the mini player is the mini player's alone: its
                    // swipe up would otherwise also be swipe-to-unlock.
                    try {
                        if (MiniPlayerRuntime.routeTouch(ev)) {
                            // The island takes its own taps: a pair there is not the OEM's.
                            if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) {
                                noteIslandTapDown(ev.getRawX(), ev.getRawY());
                            }
                            // Taken here, the gesture never reached the OEM: fed so the pill
                            // keeps double-tap-to-sleep. A pair that begins there has its
                            // second tap dropped above, so that one does not sleep.
                            feedOemDoubleTap(ev);
                            return Boolean.TRUE;
                        }
                    } catch (Throwable ignored) {
                    }
                    // A downward swipe on the media card folds it back into the mini player. Seen
                    // before the art tap, which it overrides; the moment it is recognised the
                    // rest of the tree gets a CANCEL, so the shade does not also start opening.
                    try {
                        boolean twoFingerInProgress = (sTwoGesture || ev.getPointerCount() > 1)
                                && ev.getActionMasked() != MotionEvent.ACTION_DOWN
                                && ev.getActionMasked() != MotionEvent.ACTION_UP
                                && ev.getActionMasked() != MotionEvent.ACTION_CANCEL;
                        int swipe = twoFingerInProgress
                                ? CardTouch.SWIPE_NONE : CardTouch.cardSwipe(ev);
                        if (swipe == CardTouch.SWIPE_FIRED) {
                            MotionEvent cancel = MotionEvent.obtain(ev);
                            cancel.setAction(MotionEvent.ACTION_CANCEL);
                            try {
                                feedTwoFingerTap(cancel);
                                chain.proceed(new Object[]{cancel});
                            } finally {
                                cancel.recycle();
                            }
                            return Boolean.TRUE;
                        }
                        if (swipe == CardTouch.SWIPE_HELD) return Boolean.TRUE;
                    } catch (Throwable t) {
                        MiniPlayerRuntime.noteTouch("card swipe failed: " + t);
                    }
                    // Deferred tap-vs-drag disambiguation for page button, title, and artwork:
                    // DOWN and MOVE flow through untouched so drags starting on those regions work;
                    // a stationary quick UP sends a synthetic CANCEL to the tree and runs our tap.
                    try {
                        if (handleCardTap(ev, chain)) return Boolean.TRUE;
                    } catch (Throwable ignored) {
                    }
                    feedTwoFingerTap(ev);
                    if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) {
                        armHold((View) chain.getThisObject(), ev);
                    }
                }
                // A gesture a view under this window took never reached the window's own
                // onTouchEvent, where the OEM decides double-tap-to-sleep: handed to it here.
                Object result = chain.proceed();
                if (Boolean.TRUE.equals(result)) feedOemDoubleTap(ev);
                return result;
            });
            hookInjector(cl);
            Xp.log(Main.TAG + "lock screen tap hooked");
        } catch (Throwable t) {
            Xp.w(Main.TAG + "lock screen tap hook failed: " + t);
        }
    }

    private static boolean handleCardTap(MotionEvent ev,
                                         io.github.libxposed.api.XposedInterface.Chain chain)
            throws Throwable {
        com.os4.musiccover.card.CardTapDisambiguator dis = CardTouch.sCardTap;
        int action = ev.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            float x = ev.getRawX(), y = ev.getRawY();
            com.os4.musiccover.card.CardTapDisambiguator.Target target =
                    com.os4.musiccover.card.CardTapDisambiguator.Target.NONE;
            if (Main.pageTapAt(x, y)) {
                target = com.os4.musiccover.card.CardTapDisambiguator.Target.PAGE;
            } else if (CardTouch.titleTapAt(x, y)) {
                target = com.os4.musiccover.card.CardTapDisambiguator.Target.TITLE;
            }
            dis.onDown(target, x, y, android.os.SystemClock.uptimeMillis());
            return false;
        }
        if (action == MotionEvent.ACTION_POINTER_DOWN) {
            dis.onPointerDown();
            return false;
        }
        if (action == MotionEvent.ACTION_MOVE) {
            if (dis.armedTarget() != com.os4.musiccover.card.CardTapDisambiguator.Target.NONE) {
                float slop = Main.sAppCtx != null
                        ? android.view.ViewConfiguration.get(Main.sAppCtx).getScaledTouchSlop()
                        : Main.ART_TAP_SLOP;
                dis.onMove(ev.getRawX(), ev.getRawY(), ev.getPointerCount(), slop);
            }
            return false;
        }
        if (action == MotionEvent.ACTION_CANCEL) {
            dis.disarm();
            return false;
        }
        if (action == MotionEvent.ACTION_UP) {
            com.os4.musiccover.card.CardTapDisambiguator.Target armed = dis.armedTarget();
            if (armed == com.os4.musiccover.card.CardTapDisambiguator.Target.NONE) return false;
            float x = ev.getRawX(), y = ev.getRawY();
            boolean inside = false;
            if (armed == com.os4.musiccover.card.CardTapDisambiguator.Target.PAGE) {
                inside = Main.pageTapAt(x, y);
            } else if (armed == com.os4.musiccover.card.CardTapDisambiguator.Target.TITLE) {
                inside = CardTouch.titleTapAt(x, y);
            }
            float slop = Main.sAppCtx != null
                    ? android.view.ViewConfiguration.get(Main.sAppCtx).getScaledTouchSlop()
                    : Main.ART_TAP_SLOP;
            com.os4.musiccover.card.CardTapDisambiguator.Result res = dis.onUp(
                    x, y, slop, inside, android.os.SystemClock.uptimeMillis(), Main.ART_TAP_MS);
            if (res.outcome == com.os4.musiccover.card.CardTapDisambiguator.Outcome.PASS) {
                return false;
            }
            MotionEvent cancel = MotionEvent.obtain(ev);
            cancel.setAction(MotionEvent.ACTION_CANCEL);
            try {
                feedTwoFingerTap(cancel);
                chain.proceed(new Object[]{cancel});
            } finally {
                cancel.recycle();
            }
            if (res.outcome == com.os4.musiccover.card.CardTapDisambiguator.Outcome.CONSUME_ACTION) {
                try {
                    if (res.target == com.os4.musiccover.card.CardTapDisambiguator.Target.PAGE) {
                        Main.onPageTap();
                    } else if (res.target == com.os4.musiccover.card.CardTapDisambiguator.Target.TITLE) {
                        CardTouch.onTitleTap();
                    }
                } catch (Throwable t) {
                    Xp.w(Main.TAG + "card tap action failed: " + t);
                }
            }
            // The tap is taken here, so the tree saw only the synthetic CANCEL: the real UP
            // goes to the OEM's helper, and a pair on the card can still sleep the screen.
            feedOemDoubleTap(ev);
            return true;
        }
        return false;
    }
}
