package com.jhq.smsmonitor;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Notification actions and the muted-alarm refresh (T-035 A). Not exported. */
public class StopReceiver extends BroadcastReceiver {
    static final String ACTION_STOP = "com.jhq.smsmonitor.STOP_RINGING";
    static final String ACTION_CLOSE = "com.jhq.smsmonitor.CLOSE_ALARM";
    static final String ACTION_REFRESH = "com.jhq.smsmonitor.REFRESH_MUTED";

    @Override public void onReceive(Context c, Intent intent) {
        String action = intent.getAction();
        if (ACTION_CLOSE.equals(action)) AlarmService.close(c);
        else if (ACTION_REFRESH.equals(action)) refresh(c);
        else AlarmService.stop(c); // ACTION_STOP, and notifications posted by 0.2.0 without an action
    }

    /** Re-posts the muted notification (overtime label), or ends the alarm once it has expired. */
    static void refresh(Context c) {
        if (!Store.muted(c) || Store.active(c)) return;
        ParkingTool.expireIfDue(c);
        if (Store.muted(c)) Alerts.showMuted(c);
    }
}
