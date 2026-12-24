package com.jhq.smsmonitor;

import org.junit.Test;
import static org.junit.Assert.*;

public class ParkingStatusTest {
    @Test public void alarmingOnlyWhenFlagSetAndServiceRunning() {
        assertTrue(ParkingStatus.decide(true, true));
    }
    @Test public void staleFlagWithoutServiceIsNotAlarming() {
        assertFalse(ParkingStatus.decide(true, false));
    }
    @Test public void serviceWithoutFlagIsNotAlarming() {
        // Service briefly alive while stopping, or promoted but not yet marked active.
        assertFalse(ParkingStatus.decide(false, true));
    }
    @Test public void idleIsNotAlarming() {
        assertFalse(ParkingStatus.decide(false, false));
    }
}
