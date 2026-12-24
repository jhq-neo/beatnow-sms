package com.jhq.smsmonitor;

/**
 * Alarm sound / volume / vibration settings (PRD section 4, design ParkingSettings, D-019 #1 #2).
 * Defaults equal the 0.1.0 behavior, so upgraded users hear and feel exactly what they had.
 */
public final class AlarmPolicy {
    private AlarmPolicy() {}

    /** New keys in the existing parking_alert preferences; absent keys mean the defaults below. */
    public static final String KEY_SOUND = "alarm_sound";
    public static final String KEY_MAX_VOLUME = "alarm_max_volume";
    public static final String KEY_VIBRATE = "alarm_vibrate";
    /** Runtime state published by AlarmService for the alarm page. */
    public static final String KEY_SOUND_ON = "alarm_sound_on";
    public static final String KEY_VIBRATING = "alarm_vibrating";

    public enum Sound { SYSTEM, BUILTIN }

    public static final Sound DEFAULT_SOUND = Sound.SYSTEM;
    public static final boolean DEFAULT_MAX_VOLUME = true;
    public static final boolean DEFAULT_VIBRATE = true;

    public static Sound sound(String stored) { return "builtin".equals(stored) ? Sound.BUILTIN : DEFAULT_SOUND; }
    public static String store(Sound sound) { return sound == Sound.BUILTIN ? "builtin" : "system"; }

    /**
     * D-019 #2: with vibration switched off, the alarm still vibrates whenever its sound is not heard
     * (audio focus lost to a call or another app, sound failed, or alarm volume at zero).
     */
    public static boolean shouldVibrate(boolean vibrateSetting, boolean soundHeard) {
        return vibrateSetting || !soundHeard;
    }

    /** The alarm sound is heard only while it is playing and the alarm volume is above zero. */
    public static boolean soundHeard(boolean playing, int alarmVolume) {
        return playing && alarmVolume > 0;
    }

    /** Alarm page state line, e.g. "响铃中 · 振动中", from what the service is actually doing. */
    public static String stateLine(boolean test, boolean soundHeard, boolean vibrating) {
        StringBuilder line = new StringBuilder(test ? "试响中 · " : "");
        line.append(soundHeard ? "响铃中" : "声音被占用");
        if (vibrating) line.append(" · 振动中");
        return line.toString();
    }

    /** Trial button text following the switches, e.g. "完整试响（最大音量 + 振动）". */
    public static String trialLabel(boolean maxVolume, boolean vibrate) {
        return "完整试响（" + (maxVolume ? "最大音量" : "当前音量") + (vibrate ? " + 振动" : "") + "）";
    }
}
