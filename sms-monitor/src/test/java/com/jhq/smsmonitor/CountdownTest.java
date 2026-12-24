package com.jhq.smsmonitor;

import org.junit.Test;
import static org.junit.Assert.*;

public class CountdownTest {
    @Test public void startsAtTenMinutes() { assertEquals("10:00", Countdown.display(Countdown.WINDOW_MS)); }
    @Test public void secondsTickDown() { assertEquals("09:59", Countdown.display(599000)); }
    @Test public void positiveFractionDoesNotClaimExpired() { assertEquals("00:01", Countdown.display(1)); }
    @Test public void zeroIsZero() { assertEquals("00:00", Countdown.display(0)); }
    @Test public void overtimeKeepsCounting() { assertEquals("01:05", Countdown.display(-65000)); }
    @Test public void clockChangeDoesNotExtendCurrentBootDeadline() {
        assertEquals(30000, Countdown.remaining(999999, 150000, 100, 120000));
    }
    @Test public void rebootUsesSavedEpochDeadline() { assertEquals(-60000, Countdown.remaining(600000, 0, 660000, 1000)); }
    @Test public void tenMinutesLaterHasExpired() { assertEquals(0, Countdown.remaining(0, 600000, 0, 600000)); }
    @Test public void signedShowsPlainTimeWhileInWindow() { assertEquals("06:48", Countdown.displaySigned(408000)); }
    @Test public void signedShowsPlusOnceOvertime() { assertEquals("+01:26", Countdown.displaySigned(-86000)); }
    @Test public void signedExactlyAtZeroIsOvertime() {
        assertTrue(Countdown.overtime(0));
        assertEquals("+00:00", Countdown.displaySigned(0));
    }
}
