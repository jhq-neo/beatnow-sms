package com.jhq.smsmonitor;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent intent) {
        String action = intent.getAction();
        if (!Intent.ACTION_BOOT_COMPLETED.equals(action) && !Intent.ACTION_LOCKED_BOOT_COMPLETED.equals(action)
                && !Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) return;
        // Manifest SMS receiver is already registered by Android, no idle process needed.
        // Android 15 forbids starting mediaPlayback foreground services from BOOT_COMPLETED.
        if (Store.active(c)) {
            Store.prefs(c).edit().putBoolean("active", false).putBoolean("pending", true).commit();
            AlarmService.restoreVolume(c);
        }
        if (!Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) {
            Store.prefs(c).edit().remove("alarm_deadline_elapsed").commit();
        }
        // A muted alarm's notification and refresh alarms do not survive a reboot; post them again (or end it if due).
        StopReceiver.refresh(c);
        if (Store.prefs(c).getBoolean("pending", false)) {
            Alerts.recovery(c, "重启或更新中断了上次警报，请打开确认并重新响铃");
        }
    }
}
