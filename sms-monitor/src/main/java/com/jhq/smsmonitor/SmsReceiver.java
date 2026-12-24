package com.jhq.smsmonitor;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.provider.Telephony;
import android.telephony.SmsMessage;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class SmsReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        if (!Telephony.Sms.Intents.SMS_RECEIVED_ACTION.equals(intent.getAction()) || !Store.enabled(context)) return;
        SmsMessage[] parts = Telephony.Sms.Intents.getMessagesFromIntent(intent);
        if (parts == null) return;
        Map<String, StringBuilder> bodies = new LinkedHashMap<>();
        Map<String, Long> timestamps = new LinkedHashMap<>();
        for (SmsMessage part : parts) {
            if (part == null || part.getOriginatingAddress() == null) continue;
            String sender = part.getOriginatingAddress();
            bodies.computeIfAbsent(sender, ignored -> new StringBuilder())
                    .append(part.getMessageBody() == null ? "" : part.getMessageBody());
            timestamps.putIfAbsent(sender, part.getTimestampMillis());
        }
        for (Map.Entry<String, StringBuilder> entry : bodies.entrySet()) {
            handleMessage(context, entry.getKey(), entry.getValue().toString(), timestamps.get(entry.getKey()));
        }
    }

    static boolean handleMessage(Context context, String sender, String body, long timestamp) {
        return handleMessage(context, sender, body, timestamp, false);
    }

    /**
     * @param simulated ADB replay (debug build only): rings like a real SMS but never replaces the real
     *     "最近命中" record and keeps its own duplicate check (T-035 G)
     */
    static boolean handleMessage(Context context, String sender, String body, long timestamp, boolean simulated) {
        if (!Store.enabled(context)) return false;
        SharedPreferences prefs = Store.prefs(context);
        Store.initializeRules(prefs);
        List<String> matches = SmsMatcher.matchingNames(Store.rules(prefs), sender, body);
        if (matches.isEmpty()) return false;
        String ruleNames = String.join("、", matches);
        String key = Store.fingerprint(sender, body, timestamp);
        String fingerprintKey = simulated ? "simulated_fingerprint" : "last_fingerprint";
        if (key.equals(prefs.getString(fingerprintKey, ""))) return false;
        if (simulated) Store.error(context, "");
        else prefs.edit().putString("last_sender", sender).putString("last_body", body)
                .putString(Store.LAST_RULE_NAMES, ruleNames)
                .putLong("last_received", System.currentTimeMillis()).putString("error", "").commit();
        // Only mark delivered after Android accepts the service start, so failed delivery can retry.
        if (AlarmService.launchSms(context, sender, body, ruleNames)) {
            prefs.edit().putString(fingerprintKey, key).commit();
            return true;
        }
        return false;
    }
}
