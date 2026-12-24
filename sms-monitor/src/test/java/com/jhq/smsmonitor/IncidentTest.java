package com.jhq.smsmonitor;

import org.junit.Test;
import static org.junit.Assert.*;

public class IncidentTest {
    private static final long MIN = 60_000L;

    @Test public void ringingWinsOverEverything() {
        assertEquals(Incident.State.RINGING, Incident.state(true, false, 5 * MIN));
        assertEquals(Incident.State.RINGING, Incident.state(true, true, -30 * MIN));
    }

    @Test public void mutedKeepsCountdownAndOvertime() {
        assertEquals(Incident.State.MUTED, Incident.state(false, true, 5 * MIN));
        assertEquals(Incident.State.MUTED, Incident.state(false, true, 0));
        assertEquals(Incident.State.MUTED, Incident.state(false, true, -9 * MIN));
    }

    @Test public void mutedEndsTenMinutesAfterTimeout() {
        assertEquals(Incident.State.MUTED, Incident.state(false, true, -10 * MIN + 1));
        assertEquals(Incident.State.NONE, Incident.state(false, true, -10 * MIN));
        assertTrue(Incident.expired(-10 * MIN));
        assertFalse(Incident.expired(-10 * MIN + 1));
    }

    @Test public void nothingOpen() {
        assertEquals(Incident.State.NONE, Incident.state(false, false, 5 * MIN));
    }

    @Test public void stopSilencesRealAlarmButEndsTrial() {
        assertTrue(Incident.keepAfterStop(false, true));
        assertFalse(Incident.keepAfterStop(true, true));
        assertFalse(Incident.keepAfterStop(false, false));
    }

    @Test public void newSmsWhileRingingKeepsTheCountdown() {
        assertTrue(Incident.keepDeadline(true, false, false));
    }

    /** D-029: after the user muted the alarm, a new matching SMS is a new alarm with a fresh 10 minutes. */
    @Test public void newSmsAfterMutingStartsAFreshCountdown() {
        assertEquals(Incident.State.MUTED, Incident.state(false, true, 4 * MIN));
        assertFalse(Incident.keepDeadline(false, false, false));
    }

    @Test public void newSmsAfterTheAlarmEndedStartsFresh() {
        assertFalse(Incident.keepDeadline(false, false, false));
    }

    @Test public void realSmsReplacingTrialStartsFresh() {
        assertFalse(Incident.keepDeadline(true, true, false));
        assertTrue(Incident.keepDeadline(true, true, true));
    }
}
