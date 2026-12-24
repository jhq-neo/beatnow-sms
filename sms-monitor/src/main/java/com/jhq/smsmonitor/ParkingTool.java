package com.jhq.smsmonitor;

import android.Manifest;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.SystemClock;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/** Parking entry points used by the tools home. Parking logic stays in this package. */
public final class ParkingTool {
    private ParkingTool() {}

    /** Same safety net the parking page has always run on resume: reconcile a killed alarm, restore volume. */
    public static void onHomeResume(Context c) {
        Store.reconcileStoppedService(c);
        if (!Store.active(c)) AlarmService.restoreVolume(c);
        expireIfDue(c);
    }

    /** Ringing right now (sound / vibration). */
    public static boolean isAlarming(Context c) { return Store.active(c); }

    /** Ringing, muted with the countdown running, or no alarm (T-035 A). Read-only. */
    public static Incident.State incident(Context c) {
        return Incident.state(Store.active(c), Store.muted(c), alarm(c).remaining);
    }

    /** Stop button: ends ringing, vibration and the volume boost; a real alarm keeps its countdown. */
    public static void stop(Context c) { AlarmService.stop(c); }

    /** "关闭": ends the alarm completely (red cards and notification go away). */
    public static void close(Context c) { AlarmService.close(c); }

    /** Ends a muted alarm whose countdown passed zero more than {@link Incident#LINGER_MS} ago. */
    public static void expireIfDue(Context c) {
        if (Store.muted(c) && !Store.active(c) && Incident.expired(alarm(c).remaining)) AlarmService.close(c);
    }

    public static Intent intent(Context c) { return new Intent(c, ParkingActivity.class); }

    public static Intent alarmPage(Context c) { return new Intent(c, AlarmActivity.class); }

    static boolean smsGranted(Context c) {
        return c.checkSelfPermission(Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED;
    }
    static boolean notificationsGranted(Context c) {
        NotificationManager manager = c.getSystemService(NotificationManager.class);
        NotificationChannel channel = manager.getNotificationChannel(Alerts.CHANNEL);
        return manager.areNotificationsEnabled() && (channel == null || channel.getImportance() != NotificationManager.IMPORTANCE_NONE);
    }
    /** Listening requires the switch, both permissions and at least one rule. */
    public static boolean listening(Context c) {
        return Store.enabled(c) && smsGranted(c) && notificationsGranted(c) && !Store.rules(Store.prefs(c)).isEmpty();
    }

    /** Epoch millis of the last matched SMS, or 0 when none is stored. */
    public static long lastReceived(Context c) { return Store.prefs(c).getLong("last_received", 0); }

    /** Current alarm as shown on the home banner and alarm page. */
    public static final class Alarm {
        public final String sender;
        public final String body;
        public final String ruleNames;
        public final long receivedAt;
        public final long remaining;
        public final boolean test;
        Alarm(String sender, String body, String ruleNames, long receivedAt, long remaining, boolean test) {
            this.sender = sender;
            this.body = body;
            this.ruleNames = ruleNames;
            this.receivedAt = receivedAt;
            this.remaining = remaining;
            this.test = test;
        }
    }
    public static Alarm alarm(Context c) {
        SharedPreferences p = Store.prefs(c);
        long now = System.currentTimeMillis();
        long remaining = p.contains("alarm_deadline")
                ? Countdown.remaining(p.getLong("alarm_deadline", now), p.getLong("alarm_deadline_elapsed", 0), now, SystemClock.elapsedRealtime())
                : Countdown.WINDOW_MS;
        return new Alarm(p.getString("alarm_sender", p.getString("last_sender", "")),
                p.getString("alarm_body", p.getString("last_body", "")),
                p.getString(Store.ALARM_RULE_NAMES, ""),
                p.getLong("alarm_started", p.getLong("last_received", 0)), remaining, p.getBoolean("test", false));
    }

    /** "14:32" */
    public static String clock(long epoch) { return new SimpleDateFormat("HH:mm", Locale.CHINA).format(new Date(epoch)); }
    /** "11月20日 14:32" */
    public static String dateTime(long epoch) { return new SimpleDateFormat("M月d日 HH:mm", Locale.CHINA).format(new Date(epoch)); }
    /** "今天 14:32" for today, otherwise "11月20日 14:32". */
    public static String dayTime(long epoch) {
        Calendar then = Calendar.getInstance();
        then.setTimeInMillis(epoch);
        Calendar now = Calendar.getInstance();
        boolean today = then.get(Calendar.YEAR) == now.get(Calendar.YEAR) && then.get(Calendar.DAY_OF_YEAR) == now.get(Calendar.DAY_OF_YEAR);
        return today ? "今天 " + clock(epoch) : dateTime(epoch);
    }
}
