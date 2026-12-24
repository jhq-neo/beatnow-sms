package com.jhq.smsmonitor;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

final class Alerts {
    /** Foreground notification while ringing (removed with the service). */
    static final int ID = 12123;
    /** Recovery notice (ID + 1). Muted alarm with the countdown still running (T-035 A). */
    static final int MUTED_ID = ID + 2;
    static final String CHANNEL = "parking_alarm_v1";
    private static final int REQUEST_OPEN = 1;
    private static final int REQUEST_STOP = 2;
    private static final int REQUEST_AT_DEADLINE = 3;
    private static final int REQUEST_AT_EXPIRY = 4;
    private static final int REQUEST_CLOSE = 5;
    private Alerts() {}

    static void channels(Context c) {
        NotificationChannel channel = new NotificationChannel(CHANNEL, "短信警报", NotificationManager.IMPORTANCE_HIGH);
        channel.setDescription("收到符合规则的短信时显示警报，通知栏内可停止响铃");
        channel.setSound(null, null);
        channel.enableVibration(false);
        channel.setLockscreenVisibility(Notification.VISIBILITY_PRIVATE);
        c.getSystemService(NotificationManager.class).createNotificationChannel(channel);
    }

    static PendingIntent open(Context c) {
        return PendingIntent.getActivity(c, REQUEST_OPEN, alarmPage(c),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
    static Intent alarmPage(Context c) {
        return new Intent(c, AlarmActivity.class).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
    }
    private static PendingIntent broadcast(Context c, int request, String action) {
        return PendingIntent.getBroadcast(c, request, new Intent(c, StopReceiver.class).setAction(action),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /** Ringing notification; full-screen intent opens the alarm page when the phone is locked or idle. */
    static Notification alarm(Context c, boolean test, long deadline) {
        channels(c);
        boolean over = System.currentTimeMillis() >= deadline;
        String title = test ? "试响中 · 请手动停止"
                : over ? "短信警报 · 仍在响铃" : "收到符合规则的短信";
        return base(c, title, deadline, over)
                .setFullScreenIntent(open(c), true)
                .addAction(new Notification.Action.Builder(null, "停止响铃", broadcast(c, REQUEST_STOP, StopReceiver.ACTION_STOP)).build())
                .build();
    }

    /**
     * Muted alarm: countdown (then overtime) keeps showing with a "关闭" action. Refreshed at the deadline
     * so the notification switches to overtime, and removed {@link Incident#LINGER_MS} after it.
     */
    static void showMuted(Context c) {
        try {
            channels(c);
            ParkingTool.Alarm alarm = ParkingTool.alarm(c);
            long now = System.currentTimeMillis();
            long deadline = now + alarm.remaining;
            long expiry = deadline + Incident.LINGER_MS;
            if (now >= expiry) { clearMuted(c); return; }
            boolean over = now >= deadline;
            Notification n = base(c, over ? "已超时 · 已停止响铃" : "已停止响铃 · 倒计时继续", deadline, over)
                    .setTimeoutAfter(expiry - now)
                    .addAction(new Notification.Action.Builder(null, "关闭", broadcast(c, REQUEST_CLOSE, StopReceiver.ACTION_CLOSE)).build())
                    .build();
            c.getSystemService(NotificationManager.class).notify(MUTED_ID, n);
            AlarmManager alarms = c.getSystemService(AlarmManager.class);
            // Inexact alarms: no extra permission; a short delay only postpones the overtime label / cleanup.
            if (!over) alarms.set(AlarmManager.RTC, deadline, broadcast(c, REQUEST_AT_DEADLINE, StopReceiver.ACTION_REFRESH));
            alarms.set(AlarmManager.RTC, expiry, broadcast(c, REQUEST_AT_EXPIRY, StopReceiver.ACTION_REFRESH));
        } catch (RuntimeException ignored) { /* The alarm page and red cards still show the countdown. */ }
    }

    static void clearMuted(Context c) {
        try {
            c.getSystemService(NotificationManager.class).cancel(MUTED_ID);
            AlarmManager alarms = c.getSystemService(AlarmManager.class);
            alarms.cancel(broadcast(c, REQUEST_AT_DEADLINE, StopReceiver.ACTION_REFRESH));
            alarms.cancel(broadcast(c, REQUEST_AT_EXPIRY, StopReceiver.ACTION_REFRESH));
        } catch (RuntimeException ignored) { }
    }

    /** Countdown to the deadline, or once over, time elapsed since it (shown next to "已超时"). */
    private static Notification.Builder base(Context c, String title, long deadline, boolean over) {
        return new Notification.Builder(c, CHANNEL)
                .setSmallIcon(R.drawable.ic_alarm)
                .setContentTitle(title)
                .setContentText(over ? "10 分钟参考时间已到，右侧为已超时时长" : "收信后 10 分钟参考倒计时")
                .setWhen(deadline).setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(!over)
                .setCategory(Notification.CATEGORY_ALARM)
                .setVisibility(Notification.VISIBILITY_PRIVATE)
                .setOngoing(true).setOnlyAlertOnce(true)
                .setContentIntent(open(c));
    }

    static void recovery(Context c, String reason) {
        try {
            channels(c);
            Notification n = new Notification.Builder(c, CHANNEL).setSmallIcon(R.drawable.ic_alarm)
                    .setContentTitle("短信警报已中断")
                    .setContentText(reason).setContentIntent(open(c)).setAutoCancel(true)
                    .setCategory(Notification.CATEGORY_ALARM).build();
            c.getSystemService(NotificationManager.class).notify(ID + 1, n);
        } catch (RuntimeException ignored) { /* Permission status remains visible in the app. */ }
    }
}
