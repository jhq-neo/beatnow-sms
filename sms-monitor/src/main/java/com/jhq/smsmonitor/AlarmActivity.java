package com.jhq.smsmonitor;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.jhq.smsmonitor.common.Ui;
import com.jhq.smsmonitor.common.Ui.Font;

/** Full-screen red alarm page (design Alarm; PRD section 4). */
public class AlarmActivity extends Activity {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private TextView normalLabel;
    private TextView overtimePill;
    private TextView overtimeLabel;
    private TextView countdown;
    private boolean seenOpen;
    private Incident.State shown;
    private final SharedPreferences.OnSharedPreferenceChangeListener listener = (p, key) -> {
        if ("active".equals(key) || "muted".equals(key) || "alarm_body".equals(key) || "pending".equals(key)
                || Store.ALARM_RULE_NAMES.equals(key)
                || AlarmPolicy.KEY_SOUND_ON.equals(key) || AlarmPolicy.KEY_VIBRATING.equals(key)) runOnUiThread(this::render);
    };
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            ParkingTool.expireIfDue(AlarmActivity.this);
            Incident.State state = ParkingTool.incident(AlarmActivity.this);
            if (state == Incident.State.NONE && seenOpen) { finish(); return; }
            if (state != shown) render();
            showCountdown(ParkingTool.alarm(AlarmActivity.this).remaining);
            handler.postDelayed(this, 1000);
        }
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true);
            setTurnScreenOn(true);
        } else {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        }
        render();
    }
    @Override protected void onNewIntent(Intent intent) { super.onNewIntent(intent); setIntent(intent); render(); }
    @Override protected void onResume() {
        super.onResume();
        Store.reconcileStoppedService(this);
        Store.prefs(this).registerOnSharedPreferenceChangeListener(listener);
        render();
        handler.post(tick);
    }
    @Override protected void onPause() {
        handler.removeCallbacks(tick);
        Store.prefs(this).unregisterOnSharedPreferenceChangeListener(listener);
        super.onPause();
    }

    private void render() {
        Incident.State incident = ParkingTool.incident(this);
        shown = incident;
        if (incident != Incident.State.NONE) seenOpen = true;
        boolean active = incident == Incident.State.RINGING;
        boolean muted = incident == Incident.State.MUTED;
        boolean pending = !active && !muted && Store.prefs(this).getBoolean("pending", false);
        ParkingTool.Alarm alarm = ParkingTool.alarm(this);
        if (active) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        Ui.systemBars(this, R.color.danger, false);
        LinearLayout page = Ui.page(this, R.color.danger);
        page.setPadding(Ui.dp(this, 24), Ui.dp(this, 32), Ui.dp(this, 24), Ui.dp(this, 32));

        // Header: bell tile, alarm title, state line.
        LinearLayout header = Ui.row(this, 12);
        header.addView(Ui.iconTile(this, R.drawable.ic_bell, 48, 16, 26, R.color.on_danger_overlay, R.color.on_danger));
        LinearLayout titles = Ui.column(this, 2);
        TextView title = Ui.label(this, "短信警报", 26, R.color.on_danger, Font.TITLE_BOLD);
        if (Build.VERSION.SDK_INT >= 28) title.setAccessibilityHeading(true);
        titles.addView(title);
        // What the alarm service is actually doing (sound heard, vibrating), not a fixed text.
        SharedPreferences p = Store.prefs(this);
        String state = active ? AlarmPolicy.stateLine(alarm.test, p.getBoolean(AlarmPolicy.KEY_SOUND_ON, true),
                p.getBoolean(AlarmPolicy.KEY_VIBRATING, true))
                : muted ? "已停止响铃 · 倒计时继续" : pending ? "已被系统中断" : "已停止";
        titles.addView(Ui.label(this, state, 15, R.color.on_danger, Font.BODY));
        header.addView(titles, Ui.weighted());
        page.addView(header, Ui.fill());

        // Middle: countdown, centered in the remaining height.
        LinearLayout middle = Ui.column(this, 8);
        middle.setGravity(Gravity.CENTER);
        normalLabel = centered(Ui.label(this, "收信后参考倒计时", 17, R.color.on_danger, Font.MEDIUM));
        middle.addView(normalLabel, Ui.wrap());
        overtimePill = centered(Ui.label(this, active ? "10 分钟已到，仍在响铃" : "10 分钟已到", 17, R.color.danger, Font.MEDIUM));
        overtimePill.setPadding(Ui.dp(this, 14), Ui.dp(this, 4), Ui.dp(this, 14), Ui.dp(this, 4));
        overtimePill.setBackground(Ui.rounded(Ui.color(this, R.color.on_danger), Ui.dp(this, 999), 0, 0));
        middle.addView(overtimePill, Ui.wrap());
        overtimeLabel = centered(Ui.label(this, "已超时", 17, R.color.on_danger, Font.MEDIUM));
        LinearLayout.LayoutParams overtimeParams = Ui.wrap();
        overtimeParams.topMargin = Ui.dp(this, 8);
        middle.addView(overtimeLabel, overtimeParams);
        countdown = centered(Ui.tabular(Ui.label(this, "", 104, R.color.on_danger, Font.BOLD)));
        countdown.setLetterSpacing(2f / 104f);
        countdown.setIncludeFontPadding(false);
        countdown.setMaxLines(1);
        countdown.setAutoSizeTextTypeUniformWithConfiguration(40, 104, 2, TypedValue.COMPLEX_UNIT_SP);
        countdown.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_NONE);
        middle.addView(countdown, Ui.fill());
        TextView note = centered(Ui.lineHeight(Ui.label(this, "从本机 " + ParkingTool.clock(alarm.receivedAt)
                + " 收到短信算起，短信可能有延迟，仅供参考", 14, R.color.on_danger, Font.BODY), 1.6f));
        note.setMaxWidth(Ui.dp(this, 300));
        middle.addView(note, Ui.wrap());
        page.addView(middle, new LinearLayout.LayoutParams(-1, 0, 1f));
        showCountdown(alarm.remaining);

        // Bottom: SMS card, stop button, footnote.
        LinearLayout bottom = Ui.column(this, 20);
        LinearLayout sms = Ui.column(this, 8);
        sms.setPadding(Ui.dp(this, 18), Ui.dp(this, 16), Ui.dp(this, 18), Ui.dp(this, 16));
        sms.setBackground(Ui.rounded(Ui.color(this, R.color.danger_deep), Ui.dp(this, 18), 0, 0));
        LinearLayout meta = Ui.row(this, 8);
        meta.addView(Ui.tabular(Ui.label(this, alarm.test ? "本机试响" : alarm.sender, 14, R.color.on_danger, Font.MEDIUM)), Ui.weighted());
        if (alarm.receivedAt > 0) meta.addView(Ui.tabular(Ui.label(this, ParkingTool.dayTime(alarm.receivedAt), 14, R.color.on_danger, Font.BODY)), Ui.wrap());
        sms.addView(meta, Ui.fill());
        if (!alarm.ruleNames.isEmpty()) sms.addView(Ui.label(this, "命中规则　" + alarm.ruleNames, 14, R.color.on_danger, Font.BODY));
        sms.addView(Ui.lineHeight(Ui.label(this, alarm.body.isEmpty() ? "请在短信应用中查看原文" : alarm.body,
                18, R.color.on_danger, Font.BODY), 1.6f), Ui.fill());
        bottom.addView(sms, Ui.fill());

        // T-035 A: stop ends the ringing only; the countdown stays until "关闭" (or 10 minutes after timeout).
        String action = active ? "停止响铃" : muted ? "关闭" : pending ? "重新响铃" : "关闭";
        Runnable onAction = active ? () -> { ParkingTool.stop(this); render(); }
                : muted ? () -> { ParkingTool.close(this); finish(); }
                : pending ? () -> AlarmService.resumePending(this) : this::finish;
        bottom.addView(Ui.filledButton(this, action, 76, 22, R.color.on_danger, R.color.danger, 24, Font.BOLD,
                active ? R.drawable.ic_stop : 0, 26, onAction), new LinearLayout.LayoutParams(-1, Ui.dp(this, 76)));
        String footer = active ? "返回或锁屏不会停止；也可在通知栏停止响铃"
                : muted ? "倒计时继续；超时 10 分钟后自动结束，也可现在关闭"
                : pending ? "系统中断了上次警报，点上面的按钮重新响铃" : "警报已停止";
        bottom.addView(centered(Ui.lineHeight(Ui.label(this, footer, 14, R.color.on_danger, Font.BODY), 1.6f)), Ui.fill());
        page.addView(bottom, Ui.fill());
    }

    private static TextView centered(TextView view) {
        view.setGravity(Gravity.CENTER);
        return view;
    }

    /** Normal: label + mm:ss. Overtime (PRD 4): pill, "已超时", +mm:ss. */
    private void showCountdown(long remaining) {
        if (countdown == null) return;
        boolean over = Countdown.overtime(remaining);
        normalLabel.setVisibility(over ? View.GONE : View.VISIBLE);
        overtimePill.setVisibility(over ? View.VISIBLE : View.GONE);
        overtimeLabel.setVisibility(over ? View.VISIBLE : View.GONE);
        countdown.setText(Countdown.displaySigned(remaining));
        countdown.setContentDescription((over ? "已超时 " : "参考倒计时 ") + Countdown.display(remaining));
    }
}
