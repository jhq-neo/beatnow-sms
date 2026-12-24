package com.jhq.smsmonitor;

import android.content.Context;
import android.content.SharedPreferences;
import android.app.ActivityManager;
import android.util.Log;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

public final class Store {
    private static final String SMS_RULES = "sms_rules";
    static final String LAST_RULE_NAMES = "last_rule_names";
    static final String ALARM_RULE_NAMES = "alarm_rule_names";

    private Store() {}
    public static SharedPreferences prefs(Context context) {
        return context.createDeviceProtectedStorageContext()
                .getSharedPreferences("parking_alert", Context.MODE_PRIVATE);
    }
    public static boolean enabled(Context c) { return prefs(c).getBoolean("enabled", false); }

    /** Seed once when monitoring is first used, including on an upgrade from the fixed matcher. */
    static void initializeRules(SharedPreferences p) {
        if (!p.contains(SMS_RULES)) writeRules(p, Collections.singletonList(SmsMatcher.DEFAULT_RULE));
    }

    static List<SmsMatcher.Rule> rules(SharedPreferences p) {
        String saved = p.getString(SMS_RULES, null);
        // An absent key is a fresh install or an upgrade. A saved empty array is intentional.
        if (saved == null) return Collections.singletonList(SmsMatcher.DEFAULT_RULE);
        try {
            JSONArray encoded = new JSONArray(saved);
            List<SmsMatcher.Rule> rules = new ArrayList<>(encoded.length());
            for (int i = 0; i < encoded.length(); i++) {
                JSONObject item = encoded.getJSONObject(i);
                rules.add(new SmsMatcher.Rule(item.getString("id"), item.getString("name"),
                        item.getString("number"), item.getString("content")));
            }
            return rules;
        } catch (JSONException e) {
            Log.w("SmsRules", "Could not read saved SMS rules");
            return Collections.emptyList();
        }
    }

    static boolean writeRules(SharedPreferences p, List<SmsMatcher.Rule> rules) {
        JSONArray encoded = new JSONArray();
        try {
            for (SmsMatcher.Rule rule : rules) {
                encoded.put(new JSONObject().put("id", rule.id()).put("name", rule.name())
                        .put("number", rule.number()).put("content", rule.content()));
            }
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        String previous = p.getString(SMS_RULES, null);
        if (p.edit().putString(SMS_RULES, encoded.toString()).commit()) return true;
        p.edit().putString(SMS_RULES, previous).apply();
        return false;
    }
    /** Ringing: the alarm service plays sound / vibrates. */
    public static boolean active(Context c) { return prefs(c).getBoolean("active", false); }
    /** A real alarm whose ringing was stopped while its countdown keeps running (T-035 A). */
    public static boolean muted(Context c) { return prefs(c).getBoolean("muted", false); }
    @SuppressWarnings("deprecation")
    public static void reconcileStoppedService(Context c) {
        if (!active(c)) return;
        ActivityManager manager = c.getSystemService(ActivityManager.class);
        for (ActivityManager.RunningServiceInfo info : manager.getRunningServices(Integer.MAX_VALUE)) {
            if (AlarmService.class.getName().equals(info.service.getClassName())) return;
        }
        prefs(c).edit().putBoolean("active", false).putBoolean("pending", true).commit();
        AlarmService.restoreVolume(c);
        error(c, "上次警报已被系统中断，请打开待处理记录确认。");
    }
    public static String fingerprint(String sender, String body, long smsTime) {
        try {
            byte[] bytes = MessageDigest.getInstance("SHA-256").digest(
                    (sender + "\n" + smsTime + "\n" + body).getBytes(StandardCharsets.UTF_8));
            StringBuilder result = new StringBuilder();
            for (byte b : bytes) result.append(String.format("%02x", b & 255));
            return result.toString();
        } catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
    public static void error(Context c, String message) {
        prefs(c).edit().putString("error", message).commit();
    }
}
