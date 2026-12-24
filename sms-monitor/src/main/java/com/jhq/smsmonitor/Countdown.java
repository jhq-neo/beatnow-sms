package com.jhq.smsmonitor;

/** Uses a monotonic clock within one boot, wall time only after a reboot. */
public final class Countdown {
    public static final long WINDOW_MS = 10 * 60 * 1000L;
    private Countdown() {}
    public static long remaining(long epochDeadline, long elapsedDeadline, long nowEpoch, long nowElapsed) {
        return elapsedDeadline > 0 ? elapsedDeadline - nowElapsed : epochDeadline - nowEpoch;
    }
    public static String display(long remaining) {
        // Ceiling for time left; floor for overtime. Never show 00:00 as if still in time.
        long totalSeconds = remaining > 0 ? (remaining + 999) / 1000 : Math.abs(remaining) / 1000;
        return String.format(java.util.Locale.ROOT, "%02d:%02d", totalSeconds / 60, totalSeconds % 60);
    }
    public static boolean overtime(long remaining) { return remaining <= 0; }
    /** PRD section 4: "已超时 +mm:ss" once the reference window has passed. */
    public static String displaySigned(long remaining) {
        return (overtime(remaining) ? "+" : "") + display(remaining);
    }
}
