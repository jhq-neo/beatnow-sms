package com.jhq.smsmonitor;

import android.app.ActivityManager;
import android.app.Service;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;

/** Exists only while an alarm is active. No idle service, timer, network or polling. */
public class AlarmService extends Service {
    static final String ACTION_START = "com.jhq.smsmonitor.START";
    private MediaPlayer player;
    private Vibrator vibrator;
    private AudioManager audio;
    private AudioFocusRequest focus;
    private PowerManager.WakeLock wakeLock;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean running;
    private boolean closing;
    private boolean vibrateSetting = AlarmPolicy.DEFAULT_VIBRATE;
    private boolean builtinSound;
    private boolean soundPending = true;
    private boolean soundPlaying;
    private boolean soundHeard;
    /** The alarm volume can change mid-alarm (e.g. turned to 0); re-check so "no sound means vibrate" holds. */
    private final Runnable volumeWatch = new Runnable() {
        @Override public void run() {
            if (closing) return;
            if (!soundPending) refreshSoundHeard();
            handler.postDelayed(this, VOLUME_CHECK_MS);
        }
    };
    private static final long VOLUME_CHECK_MS = 1000;
    private boolean vibrating;
    private long deadline;
    private boolean test;
    private final AudioAttributes attributes = new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build();

    static boolean launch(Context c, String sender, String body, boolean test) {
        return launch(c, sender, body, "", test, false);
    }

    static boolean launchSms(Context c, String sender, String body, String ruleNames) {
        return launch(c, sender, body, ruleNames, false, false);
    }

    static boolean resumePending(Context c) {
        SharedPreferences p = Store.prefs(c);
        return launch(c, p.getString("alarm_sender", p.getString("last_sender", "上次提醒")),
                p.getString("alarm_body", p.getString("last_body", "上次未处理的提醒")),
                p.getString(Store.ALARM_RULE_NAMES, ""), p.getBoolean("test", false), true);
    }

    private static boolean launch(Context c, String sender, String body, String ruleNames, boolean test, boolean resume) {
        Intent intent = new Intent(c, AlarmService.class).setAction(ACTION_START)
                .putExtra("sender", sender).putExtra("body", body).putExtra("test", test)
                .putExtra(Store.ALARM_RULE_NAMES, ruleNames)
                .putExtra("received_epoch", System.currentTimeMillis())
                .putExtra("received_elapsed", SystemClock.elapsedRealtime()).putExtra("resume", resume);
        try {
            c.startForegroundService(intent);
            return true;
        } catch (RuntimeException e) {
            rememberPending(c, intent);
            Store.error(c, "系统阻止后台响铃，请允许后台自启动与不限制省电，再试响。" + e.getClass().getSimpleName());
            Store.prefs(c).edit().putBoolean("pending", true).commit();
            Alerts.recovery(c, "系统限制后台启动，请点击打开并响铃");
            return false;
        }
    }

    private static void rememberPending(Context c, Intent intent) {
        if (intent == null || Store.active(c) || intent.getBooleanExtra("resume", false)) return;
        long received = intent.getLongExtra("received_epoch", System.currentTimeMillis());
        Store.prefs(c).edit().putString("alarm_sender", intent.getStringExtra("sender"))
                .putString("alarm_body", intent.getStringExtra("body"))
                .putString(Store.ALARM_RULE_NAMES, intent.getStringExtra(Store.ALARM_RULE_NAMES))
                .putBoolean("test", intent.getBooleanExtra("test", false)).putLong("alarm_started", received)
                .putLong("alarm_deadline", received + Countdown.WINDOW_MS)
                .putLong("alarm_deadline_elapsed", intent.getLongExtra("received_elapsed", SystemClock.elapsedRealtime()) + Countdown.WINDOW_MS).commit();
    }

    /**
     * Stop button (alarm page, notification, home and parking red cards): ends sound, vibration and the
     * volume boost. A real alarm stays open as MUTED with its countdown running (T-035 A); a trial ends.
     */
    static void stop(Context c) {
        SharedPreferences p = Store.prefs(c);
        boolean keep = Incident.keepAfterStop(p.getBoolean("test", false),
                p.getBoolean("active", false) || p.getBoolean("muted", false));
        // Persist before stopping: a sticky restart must never revive an acknowledged alarm.
        p.edit().putBoolean("active", false).putBoolean("pending", false).putBoolean("muted", keep).commit();
        silence(c);
        if (keep) Alerts.showMuted(c); else Alerts.clearMuted(c);
    }

    /** "关闭": ends the alarm completely, ringing or muted. */
    static void close(Context c) {
        Store.prefs(c).edit().putBoolean("active", false).putBoolean("pending", false).putBoolean("muted", false).commit();
        silence(c);
        Alerts.clearMuted(c);
    }

    private static void silence(Context c) {
        c.stopService(new Intent(c, AlarmService.class));
        restoreVolume(c);
        NotificationManager manager = c.getSystemService(NotificationManager.class);
        manager.cancel(Alerts.ID);
        manager.cancel(Alerts.ID + 1);
    }

    static void restoreVolume(Context c) {
        SharedPreferences p = Store.prefs(c);
        if (!p.contains("previous_volume")) return;
        AudioManager a = c.getSystemService(AudioManager.class);
        try {
            // Respect volume changes made by the user during an alarm.
            if (a.getStreamVolume(AudioManager.STREAM_ALARM) == p.getInt("boosted_volume", -1)) {
                a.setStreamVolume(AudioManager.STREAM_ALARM, p.getInt("previous_volume", 1), 0);
            }
            p.edit().remove("previous_volume").remove("boosted_volume").commit();
        } catch (RuntimeException e) {
            Store.error(c, "闹钟音量恢复失败，请在系统设置中检查。");
        }
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        boolean newAlarm = intent != null && ACTION_START.equals(intent.getAction());
        if (!newAlarm && !Store.active(this)) { stopSelf(); return START_NOT_STICKY; }
        boolean test = newAlarm ? intent.getBooleanExtra("test", false) : Store.prefs(this).getBoolean("test", false);
        if (newAlarm && !test && !Store.enabled(this)) { stopSelf(); return START_NOT_STICKY; }
        SharedPreferences stored = Store.prefs(this);
        boolean previousTest = stored.getBoolean("test", false);
        if (running && test && !previousTest) return START_STICKY;
        long storedRemaining = Countdown.remaining(stored.getLong("alarm_deadline", System.currentTimeMillis()),
                stored.getLong("alarm_deadline_elapsed", 0), System.currentTimeMillis(), SystemClock.elapsedRealtime());
        // Still ringing: same countdown (PRD: not extended). Muted or ended: new alarm, fresh 10 minutes (D-029).
        boolean continuing = Incident.keepDeadline(Store.active(this), previousTest, test);
        long deadline = continuing || !newAlarm || intent.getBooleanExtra("resume", false)
                ? System.currentTimeMillis() + storedRemaining
                : intent.getLongExtra("received_epoch", System.currentTimeMillis()) + Countdown.WINDOW_MS;
        this.deadline = deadline;
        this.test = test;
        // Promote immediately, before opening audio or touching persistent state.
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(Alerts.ID, Alerts.alarm(this, test, deadline), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
            else startForeground(Alerts.ID, Alerts.alarm(this, test, deadline));
        } catch (RuntimeException e) {
            rememberPending(this, intent);
            Store.prefs(this).edit().putBoolean("active", false).putBoolean("pending", true).commit();
            Store.error(this, "系统未允许前台警报，请检查后台运行及通知权限。" + e.getClass().getSimpleName());
            Alerts.recovery(this, "后台警报受限，请打开后重新响铃");
            stopSelf();
            return START_NOT_STICKY;
        }
        if (newAlarm) {
            SharedPreferences.Editor editor = Store.prefs(this).edit().putBoolean("active", true)
                    .putBoolean("pending", false).putBoolean("muted", false).putBoolean("test", test);
            if (!continuing && !intent.getBooleanExtra("resume", false)) {
                long received = intent.getLongExtra("received_epoch", System.currentTimeMillis());
                editor.putLong("alarm_started", received)
                        .putLong("alarm_deadline", received + Countdown.WINDOW_MS)
                        .putLong("alarm_deadline_elapsed", intent.getLongExtra("received_elapsed", SystemClock.elapsedRealtime()) + Countdown.WINDOW_MS);
            }
            // A trial must not replace an actual active incident.
            if (!running || !test) {
                editor.putString("alarm_sender", intent.getStringExtra("sender"))
                        .putString("alarm_body", intent.getStringExtra("body"))
                        .putString(Store.ALARM_RULE_NAMES, intent.getStringExtra(Store.ALARM_RULE_NAMES));
            }
            editor.commit();
            Alerts.clearMuted(this);
            // C: the full-screen intent only shows a banner while the phone is in use; inside our own app open the page directly.
            if (!test && !intent.getBooleanExtra("resume", false) && appInForeground()) {
                try { startActivity(Alerts.alarmPage(this)); } catch (RuntimeException ignored) { /* Banner remains. */ }
            }
        }
        scheduleOvertimeLabel();
        if (!running) {
            running = true;
            audio = getSystemService(AudioManager.class);
            wakeLock = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ParkingAlert:activeAlarm");
            wakeLock.acquire(); // Released on explicit stop/destruction. Required for continuous vibration/audio.
            // Settings are read once per alarm; absent keys keep the 0.1.0 behavior (AlarmPolicy defaults).
            SharedPreferences settings = Store.prefs(this);
            vibrateSetting = settings.getBoolean(AlarmPolicy.KEY_VIBRATE, AlarmPolicy.DEFAULT_VIBRATE);
            builtinSound = AlarmPolicy.sound(settings.getString(AlarmPolicy.KEY_SOUND, null)) == AlarmPolicy.Sound.BUILTIN;
            if (settings.getBoolean(AlarmPolicy.KEY_MAX_VOLUME, AlarmPolicy.DEFAULT_MAX_VOLUME)) boostVolume();
            updateVibration();
            focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                    .setAudioAttributes(attributes).setAcceptsDelayedFocusGain(true)
                    .setOnAudioFocusChangeListener(change -> {
                        if (closing) return;
                        if (change == AudioManager.AUDIOFOCUS_GAIN) {
                            if (player == null) startAudio();
                            else { try { player.start(); setSoundHeard(true); } catch (RuntimeException e) { retryAudio(); } }
                        } else if (player != null) {
                            try { if (player.isPlaying()) player.pause(); } catch (RuntimeException ignored) { }
                            setSoundHeard(false);
                        } else setSoundHeard(false);
                        if (change == AudioManager.AUDIOFOCUS_LOSS) handler.postDelayed(this::acquireFocus, 5000);
                    }, handler).build();
            acquireFocus();
            handler.postDelayed(volumeWatch, VOLUME_CHECK_MS);
        }
        return START_STICKY;
    }

    /** One of our activities is on screen (process importance FOREGROUND, not just the foreground service). */
    private static boolean appInForeground() {
        ActivityManager.RunningAppProcessInfo info = new ActivityManager.RunningAppProcessInfo();
        try { ActivityManager.getMyMemoryState(info); }
        catch (RuntimeException e) { return false; }
        return info.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND;
    }

    /** Switches the ringing notification to "已超时" when the countdown reaches zero. */
    private void scheduleOvertimeLabel() {
        handler.removeCallbacks(overtimeLabel);
        long left = deadline - System.currentTimeMillis();
        if (left > 0) handler.postDelayed(overtimeLabel, left + 500);
    }
    private final Runnable overtimeLabel = () -> {
        if (closing) return;
        try { getSystemService(NotificationManager.class).notify(Alerts.ID, Alerts.alarm(this, test, deadline)); }
        catch (RuntimeException ignored) { /* Alarm page and red cards still show the overtime. */ }
    };

    private void acquireFocus() {
        if (closing) return;
        int result = audio.requestAudioFocus(focus);
        if (result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) startAudio();
        else {
            setSoundHeard(false);
            Store.error(this, "声音暂被通话或其他音频占用；振动继续，请在挂断后检查。");
            if (result == AudioManager.AUDIOFOCUS_REQUEST_FAILED) handler.postDelayed(this::acquireFocus, 5000);
        }
    }

    private void boostVolume() {
        try {
            SharedPreferences p = Store.prefs(this);
            if (!p.contains("previous_volume")) p.edit()
                    .putInt("previous_volume", audio.getStreamVolume(AudioManager.STREAM_ALARM))
                    .putInt("boosted_volume", audio.getStreamMaxVolume(AudioManager.STREAM_ALARM)).commit();
            audio.setStreamVolume(AudioManager.STREAM_ALARM, audio.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0);
        } catch (RuntimeException e) {
            Store.error(this, "无法调高闹钟音量，请检查勿扰权限与闹钟音量；振动仍会继续。");
        }
    }

    /** Sound outcome is known after focus and playback start; until then vibration follows the setting only. */
    private void setSoundHeard(boolean playing) {
        soundPending = false;
        soundPlaying = playing;
        soundHeard = AlarmPolicy.soundHeard(soundPlaying, alarmVolume());
        updateVibration();
    }
    /** Called every second during an alarm; only acts when the heard/not-heard state changes. */
    private void refreshSoundHeard() {
        boolean heard = AlarmPolicy.soundHeard(soundPlaying, alarmVolume());
        if (heard != soundHeard) {
            soundHeard = heard;
            updateVibration();
        }
    }
    private int alarmVolume() {
        try { return audio.getStreamVolume(AudioManager.STREAM_ALARM); }
        catch (RuntimeException e) { return 1; }
    }
    /** D-019 #2: vibration off still vibrates while the alarm sound is not heard. */
    private void updateVibration() {
        boolean heard = soundPending || soundHeard;
        boolean want = AlarmPolicy.shouldVibrate(vibrateSetting, heard);
        if (want && !vibrating) startVibration();
        else if (!want && vibrating) stopVibration();
        Store.prefs(this).edit().putBoolean(AlarmPolicy.KEY_SOUND_ON, heard)
                .putBoolean(AlarmPolicy.KEY_VIBRATING, vibrating).apply();
    }

    private void startVibration() {
        try {
            if (vibrator == null) vibrator = Build.VERSION.SDK_INT >= 31 ? getSystemService(VibratorManager.class).getDefaultVibrator()
                    : getSystemService(Vibrator.class);
            vibrator.vibrate(VibrationEffect.createWaveform(new long[]{0, 700, 350, 700, 900}, 0), attributes);
            vibrating = true;
        } catch (RuntimeException e) { Store.error(this, "系统未允许振动，请检查系统设置。"); }
    }
    private void stopVibration() {
        if (vibrator != null) vibrator.cancel();
        vibrating = false;
    }

    private void startAudio() {
        if (closing) return;
        if (builtinSound) { fallbackAudio(); return; }
        if (player != null) { player.release(); player = null; }
        try {
            Uri sound = RingtoneManager.getActualDefaultRingtoneUri(this, RingtoneManager.TYPE_ALARM);
            player = new MediaPlayer();
            player.setAudioAttributes(attributes);
            player.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK);
            if (sound == null) { fallbackAudio(); return; }
            player.setDataSource(this, sound);
            player.setLooping(true);
            player.setOnErrorListener((mp, what, extra) -> { retryAudio(); return true; });
            player.setOnPreparedListener(mp -> { if (!closing) { mp.start(); setSoundHeard(true); } });
            player.prepareAsync();
        } catch (Exception e) { fallbackAudio(); }
    }

    private void retryAudio() {
        if (player != null) { player.release(); player = null; }
        setSoundHeard(false);
        handler.postDelayed(this::fallbackAudio, 1000);
    }

    private void fallbackAudio() {
        if (closing) return;
        if (player != null) { player.release(); player = null; }
        try (android.content.res.AssetFileDescriptor fd = getResources().openRawResourceFd(R.raw.siren)) {
            player = new MediaPlayer();
            player.setAudioAttributes(attributes);
            player.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK);
            player.setDataSource(fd.getFileDescriptor(), fd.getStartOffset(), fd.getLength());
            player.setLooping(true);
            player.setOnErrorListener((mp, what, extra) -> { retryAudio(); return true; });
            player.setOnPreparedListener(mp -> { if (!closing) { mp.start(); setSoundHeard(true); } });
            player.prepareAsync();
        } catch (Exception e) {
            setSoundHeard(false);
            Store.error(this, "声音播放失败，振动继续。请停止后重新试响并检查系统闹钟设置。");
        }
    }

    @Override public void onDestroy() {
        closing = true;
        handler.removeCallbacksAndMessages(null);
        if (player != null) { player.release(); player = null; }
        if (vibrator != null) vibrator.cancel();
        Store.prefs(this).edit().remove(AlarmPolicy.KEY_SOUND_ON).remove(AlarmPolicy.KEY_VIBRATING).apply();
        if (audio != null && focus != null) audio.abandonAudioFocusRequest(focus);
        if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        restoreVolume(this);
        stopForeground(STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }
}
