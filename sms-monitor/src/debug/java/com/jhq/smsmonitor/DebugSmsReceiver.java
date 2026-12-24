package com.jhq.smsmonitor;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** ADB-only replay of the application pipeline; does not emulate delivery by the modem. */
public class DebugSmsReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent intent) {
        String sender = intent.getStringExtra("sender");
        String body = intent.getStringExtra("body");
        long timestamp = intent.getLongExtra("sms_time", System.currentTimeMillis());
        // Simulated: rings normally but leaves the real last-hit record alone (T-035 G).
        boolean started = SmsReceiver.handleMessage(c, sender, body, timestamp, true);
        setResultCode(started ? 1 : 0);
        setResultData(started ? "matched: service requested" : "ignored, duplicate, disabled or start blocked");
    }
}
