package com.jhq.smsmonitor;

import android.app.ActivityManager;
import android.content.Context;
import java.util.List;

/**
 * Read-only parking alarm status for other tools (architecture 1.4.4, T-010 / D-013 PC4, D-024).
 * beatnow checks it before ringing a class bell so a bell never interrupts a parking alarm.
 *
 * <ul>
 *   <li>Strictly read-only: no preference writes, no reconcile, no volume changes.</li>
 *   <li>Reads device-protected storage, so it works before and after the first unlock.</li>
 *   <li>A trial alarm counts as alarming.</li>
 *   <li>Any error while reading returns true (skip the bell rather than risk interrupting an alarm).</li>
 * </ul>
 */
public final class ParkingStatus {
    private ParkingStatus() {}

    public static boolean isAlarming(Context context) {
        try {
            return decide(Store.active(context), alarmServiceRunning(context));
        } catch (RuntimeException e) {
            return true;
        }
    }

    /**
     * The stored "active" flag alone can be stale (process killed before onDestroy); requiring the
     * alarm service to be running as well keeps a stale flag from silencing bells indefinitely.
     */
    public static boolean decide(boolean active, boolean serviceRunning) {
        return active && serviceRunning;
    }

    /** Same check Store.reconcileStoppedService uses; still reports this app's own services. */
    @SuppressWarnings("deprecation")
    private static boolean alarmServiceRunning(Context context) {
        ActivityManager manager = context.getSystemService(ActivityManager.class);
        List<ActivityManager.RunningServiceInfo> services = manager.getRunningServices(Integer.MAX_VALUE);
        if (services == null) return false;
        for (ActivityManager.RunningServiceInfo info : services) {
            if (AlarmService.class.getName().equals(info.service.getClassName())) return true;
        }
        return false;
    }
}
