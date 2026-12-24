package com.jhq.smsmonitor;

import org.junit.Test;
import static org.junit.Assert.*;

public class AlarmPolicyTest {
    @Test public void defaultsMatchPreviousBehavior() {
        assertEquals(AlarmPolicy.Sound.SYSTEM, AlarmPolicy.sound(null));
        assertTrue(AlarmPolicy.DEFAULT_MAX_VOLUME);
        assertTrue(AlarmPolicy.DEFAULT_VIBRATE);
    }
    @Test public void soundRoundTrips() {
        assertEquals(AlarmPolicy.Sound.BUILTIN, AlarmPolicy.sound(AlarmPolicy.store(AlarmPolicy.Sound.BUILTIN)));
        assertEquals(AlarmPolicy.Sound.SYSTEM, AlarmPolicy.sound(AlarmPolicy.store(AlarmPolicy.Sound.SYSTEM)));
        assertEquals(AlarmPolicy.Sound.SYSTEM, AlarmPolicy.sound("unknown"));
    }
    @Test public void vibrationOnAlwaysVibrates() {
        assertTrue(AlarmPolicy.shouldVibrate(true, true));
        assertTrue(AlarmPolicy.shouldVibrate(true, false));
    }
    @Test public void vibrationOffStillVibratesWhenSoundIsNotHeard() {
        assertFalse(AlarmPolicy.shouldVibrate(false, true));
        assertTrue(AlarmPolicy.shouldVibrate(false, false));
    }
    @Test public void stateLineFollowsActualState() {
        assertEquals("响铃中 · 振动中", AlarmPolicy.stateLine(false, true, true));
        assertEquals("响铃中", AlarmPolicy.stateLine(false, true, false));
        assertEquals("声音被占用 · 振动中", AlarmPolicy.stateLine(false, false, true));
        assertEquals("试响中 · 响铃中 · 振动中", AlarmPolicy.stateLine(true, true, true));
    }
    @Test public void trialLabelFollowsSwitches() {
        assertEquals("完整试响（最大音量 + 振动）", AlarmPolicy.trialLabel(true, true));
        assertEquals("完整试响（当前音量 + 振动）", AlarmPolicy.trialLabel(false, true));
        assertEquals("完整试响（最大音量）", AlarmPolicy.trialLabel(true, false));
    }
    @Test public void volumeTurnedToZeroMidAlarmStartsVibrationEvenWhenSwitchedOff() {
        // Both "max volume" and "vibrate" off; the user turns the alarm volume to 0 while it rings.
        assertTrue(AlarmPolicy.soundHeard(true, 5));
        assertFalse(AlarmPolicy.shouldVibrate(false, AlarmPolicy.soundHeard(true, 5)));
        assertFalse(AlarmPolicy.soundHeard(true, 0));
        assertTrue(AlarmPolicy.shouldVibrate(false, AlarmPolicy.soundHeard(true, 0)));
        // Volume restored: vibration stops again.
        assertFalse(AlarmPolicy.shouldVibrate(false, AlarmPolicy.soundHeard(true, 2)));
        // Not playing at all (focus lost) is never heard.
        assertFalse(AlarmPolicy.soundHeard(false, 7));
    }
}
