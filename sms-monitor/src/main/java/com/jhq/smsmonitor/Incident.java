package com.jhq.smsmonitor;

/**
 * Life of one parking alarm (T-035 A). Pure, unit-tested.
 *
 * <ul>
 *   <li>RINGING: sound, vibration and the volume boost run until the user taps stop.</li>
 *   <li>MUTED: the user stopped the ringing of a real alarm; the 10-minute reference countdown keeps
 *       running on the alarm page, the home and parking red cards and the notification, and shows
 *       "已超时 +mm:ss" once it passes zero.</li>
 *   <li>NONE: no alarm. A muted alarm ends when the user taps "关闭", or by itself
 *       {@link #LINGER_MS} after the countdown reached zero.</li>
 * </ul>
 * A trial alarm has no real countdown: stopping it ends it. A new matching SMS while the alarm is still
 * ringing keeps the same countdown (PRD: not extended); after it was muted, a new SMS starts a new
 * alarm with a fresh 10 minutes (D-029).
 */
public final class Incident {
    /** How long a muted alarm stays visible after its countdown reached zero. */
    public static final long LINGER_MS = 10 * 60 * 1000L;

    public enum State { NONE, RINGING, MUTED }

    private Incident() {}

    /** @param remaining reference countdown left in ms (negative once overtime) */
    public static State state(boolean active, boolean muted, long remaining) {
        if (active) return State.RINGING;
        if (muted && !expired(remaining)) return State.MUTED;
        return State.NONE;
    }

    /** A muted alarm ends by itself this long after the countdown reached zero. */
    public static boolean expired(long remaining) { return remaining <= -LINGER_MS; }

    /** Stop keeps a real alarm open (muted, countdown running); a trial simply ends. */
    public static boolean keepAfterStop(boolean test, boolean wasOpen) { return wasOpen && !test; }

    /**
     * Whether a newly ringing alarm keeps the stored countdown. Only while the alarm is still ringing
     * (PRD line 82, "not extended"); after the user muted it, a new SMS is a new alarm with a fresh
     * 10 minutes from that SMS (D-029). A real SMS replacing a trial also starts fresh.
     */
    public static boolean keepDeadline(boolean active, boolean previousTest, boolean newTest) {
        return active && !(previousTest && !newTest);
    }
}
