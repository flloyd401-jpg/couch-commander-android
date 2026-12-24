package com.tookus.irremote;

/**
 * Pure animation policy for Couch Commander UI motion (v6.7).
 *
 * Tasteful and cheap: short 200-300ms decelerate transitions, a capped
 * list stagger, and no infinite/looping animations anywhere (zero
 * battery cost when idle). Everything is gated by the in-app
 * Animations toggle AND the system animator duration scale — a scale
 * of 0 (developer options / reduced motion) disables all of it.
 * Kept Android-free so tools/TestAnim.java can verify the policy.
 */
public final class AnimProtocol {
    private AnimProtocol() {}

    // Navigation directions for the push-over screen transition.
    public static final int DIR_NONE = 0;
    public static final int DIR_FORWARD = 1;  // new screen pushes in from the right
    public static final int DIR_BACK = -1;    // new screen pushes in from the left

    public static final long SCREEN_MS = 260;   // push-over screen transition
    public static final long ENTER_MS = 240;    // list/card/hero entrance
    public static final long PRESS_MS = 90;     // button/card press feedback
    public static final long DIALOG_MS = 200;   // dialog fade/scale
    public static final long STAGGER_STEP_MS = 28;
    public static final int STAGGER_MAX = 7;    // items past this share the last delay
    public static final float PRESS_SCALE = 0.97f;
    public static final float CARD_PRESS_SCALE = 0.985f;
    /** Old screen drifts this fraction of the width opposite the push
     *  (parallax), instead of sliding fully off — the classic push-over. */
    public static final float EXIT_PARALLAX = 0.28f;

    /** Animations run only when the user toggle is on and the system
     *  animator duration scale is non-zero (reduced motion). A NaN or
     *  negative scale from a weird ROM is treated as reduced motion. */
    public static boolean enabled(boolean prefOn, float animatorScale) {
        return prefOn && animatorScale > 0f;
    }

    /** Should this content swap animate as a screen transition?
     *  Same-screen rebuilds (theme change, rename, reorder refresh)
     *  never slide — they would feel like navigation that didn't happen. */
    public static boolean shouldAnimateScreen(boolean enabled, boolean isRefresh,
                                              boolean hasOldScreen, int widthPx) {
        return enabled && !isRefresh && hasOldScreen && widthPx > 0;
    }

    /** Resolve the push direction: an explicit request (back button /
     *  system back) wins; otherwise infer from home-ness — leaving home
     *  is forward, returning home is back, home-to-home (room switch)
     *  is a fade/rise (DIR_NONE), deeper-to-deeper defaults forward. */
    public static int resolveDirection(int requested, boolean wasHome, boolean isHome) {
        if (requested == DIR_FORWARD || requested == DIR_BACK) return requested;
        if (wasHome && isHome) return DIR_NONE;
        if (!wasHome && isHome) return DIR_BACK;
        return DIR_FORWARD;
    }

    /** Starting X offset for the incoming screen. */
    public static float enterOffsetX(int direction, int widthPx) {
        return direction * Math.max(0, widthPx);
    }

    /** Ending X offset for the outgoing screen (parallax drift). */
    public static float exitOffsetX(int direction, int widthPx) {
        return -direction * Math.max(0, widthPx) * EXIT_PARALLAX;
    }

    /** Stagger delay for the i-th entering item, capped so long lists
     *  don't take forever to settle. Negative index = no delay. */
    public static long staggerDelayMs(int index) {
        if (index <= 0) return 0;
        return Math.min(index, STAGGER_MAX) * STAGGER_STEP_MS;
    }

    /** Total entrance time for a list of n items (for sanity caps). */
    public static long entranceTotalMs(int itemCount) {
        if (itemCount <= 0) return 0;
        return ENTER_MS + staggerDelayMs(itemCount - 1);
    }
}
