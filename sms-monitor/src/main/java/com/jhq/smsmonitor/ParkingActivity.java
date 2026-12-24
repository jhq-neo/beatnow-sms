package com.jhq.smsmonitor;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.AppOpsManager;
import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Paint;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.Process;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import com.jhq.smsmonitor.common.Ui;
import com.jhq.smsmonitor.common.Ui.Font;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/** Parking tool page (design ParkingHome; PRD section 4): status → checks → rules → last SMS. */
public class ParkingActivity extends Activity {
    private static final String KEY_EXPANDED = "checks_expanded";
    private static final String KEY_RULE_DRAFTS = "rule_drafts";
    private SmsRulesCard rulesCard;
    private TextView monitorState;
    private boolean enabling;
    private boolean expanded;
    /** First resume of a fresh page: open the check details when something needs attention (T-035 E). */
    private boolean autoExpand;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Incident.State shownIncident = Incident.State.NONE;
    private TextView alarmLabel;
    private TextView alarmCountdown;
    /**
     * T-035 D: the page used to redraw only from the preference callback, and in the phone test it kept the
     * normal view while the alarm rang. Like the home page, it now also checks the alarm state every second
     * while visible and redraws when ringing / muted / ended changes; the red card's countdown ticks here too.
     */
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            ParkingTool.expireIfDue(ParkingActivity.this);
            if (ParkingTool.incident(ParkingActivity.this) != shownIncident) render();
            else showAlarmCountdown();
            handler.postDelayed(this, 1000);
        }
    };
    private long lastCheck;
    private List<ParkingChecks.Item> checks;
    private final SharedPreferences.OnSharedPreferenceChangeListener listener = (p, key) -> {
        if ("active".equals(key) || "muted".equals(key) || "error".equals(key) || "pending".equals(key)
                || "last_received".equals(key) || Store.LAST_RULE_NAMES.equals(key)) runOnUiThread(this::render);
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        Alerts.channels(this);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        rulesCard = new SmsRulesCard(this, state == null ? null : state.getBundle(KEY_RULE_DRAFTS), this::updateMonitorState);
        expanded = state != null && state.getBoolean(KEY_EXPANDED, false);
        autoExpand = state == null;
    }
    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putBoolean(KEY_EXPANDED, expanded);
        out.putBundle(KEY_RULE_DRAFTS, rulesCard.saveDrafts());
    }
    @Override protected void onResume() {
        super.onResume();
        Store.reconcileStoppedService(this);
        Store.prefs(this).registerOnSharedPreferenceChangeListener(listener);
        if (!Store.active(this)) AlarmService.restoreVolume(this);
        ParkingTool.expireIfDue(this);
        runChecks();
        if (autoExpand && ParkingChecks.attentionCount(checks) > 0) expanded = true;
        autoExpand = false;
        render();
        handler.post(tick);
    }
    @Override protected void onPause() {
        handler.removeCallbacks(tick);
        Store.prefs(this).unregisterOnSharedPreferenceChangeListener(listener);
        super.onPause();
    }
    /** PRD 3: back from a tool always returns to the tools home. */
    @Override public void onBackPressed() { goHome(); }
    private void goHome() {
        finish();
    }

    boolean smsGranted() { return ParkingTool.smsGranted(this); }
    boolean notificationsGranted() { return ParkingTool.notificationsGranted(this); }

    private void render() {
        if (isFinishing()) return;
        SharedPreferences p = Store.prefs(this);
        // Keep the live editors when an SMS or a permission change redraws the page.
        View focusedEditor = rulesCard.view.findFocus();
        ViewGroup oldParent = (ViewGroup) rulesCard.view.getParent();
        if (oldParent != null) oldParent.removeView(rulesCard.view);
        Ui.systemBars(this, R.color.background, !night());
        LinearLayout page = Ui.page(this, R.color.background, true);
        Ui.header(this, page, "beatnow", null, R.drawable.ic_settings, "铃声与振动设置",
                () -> startActivity(new Intent(this, ParkingSettingsActivity.class)));
        LinearLayout body = Ui.column(this, 16);
        body.setPadding(Ui.dp(this, 16), Ui.dp(this, 4), Ui.dp(this, 16), Ui.dp(this, 32));
        page.addView(body, Ui.fill());

        shownIncident = ParkingTool.incident(this);
        alarmLabel = null;
        alarmCountdown = null;
        if (shownIncident != Incident.State.NONE) body.addView(alarmCard(shownIncident == Incident.State.RINGING), Ui.fill());
        else if (p.getBoolean("pending", false)) body.addView(pendingCard(), Ui.fill());
        body.addView(listenCard(p), Ui.fill());
        String error = p.getString("error", "");
        if (!error.isEmpty()) body.addView(errorCard(error), Ui.fill());
        body.addView(checkCard(), Ui.fill());
        body.addView(rulesCard.view, Ui.fill());
        body.addView(recentCard(p), Ui.fill());
        if (focusedEditor != null) focusedEditor.requestFocus();
    }

    private boolean night() {
        return (getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
    }

    // ---- Alarm / interrupted / error states (not in the design; red fill per PRD 13, D-025) ----

    private View alarmCard(boolean ringing) {
        LinearLayout card = redCard();
        ParkingTool.Alarm alarm = ParkingTool.alarm(this);
        card.addView(Ui.label(this, alarm.test ? "试响中" : ringing ? "短信警报响铃中" : "已停止响铃 · 倒计时继续",
                18, R.color.on_danger, Font.BOLD));
        LinearLayout row = Ui.row(this, 0);
        alarmLabel = Ui.label(this, "", 14, R.color.on_danger, Font.BODY);
        row.addView(alarmLabel, Ui.weighted());
        alarmCountdown = Ui.tabular(Ui.label(this, "", 32, R.color.on_danger, Font.BOLD));
        row.addView(alarmCountdown, Ui.wrap());
        card.addView(row, Ui.fill());
        showAlarmCountdown();
        // T-035 A: stop ends the ringing only; "关闭" ends the alarm and its countdown.
        card.addView(Ui.filledButton(this, ringing ? "停止响铃" : "关闭", 56, 16, R.color.on_danger, R.color.danger, 17, Font.BOLD, 0, 0,
                () -> { if (ringing) ParkingTool.stop(this); else ParkingTool.close(this); render(); }),
                new LinearLayout.LayoutParams(-1, Ui.dp(this, 56)));
        card.addView(link("打开报警页", () -> startActivity(ParkingTool.alarmPage(this))), centeredWrap());
        return card;
    }
    private void showAlarmCountdown() {
        if (alarmCountdown == null) return;
        long remaining = ParkingTool.alarm(this).remaining;
        alarmLabel.setText(Countdown.overtime(remaining) ? "已超时" : "参考倒计时");
        alarmCountdown.setText(Countdown.displaySigned(remaining));
    }
    private View pendingCard() {
        LinearLayout card = redCard();
        card.addView(Ui.label(this, "上次警报被系统中断", 18, R.color.on_danger, Font.BOLD));
        card.addView(Ui.lineHeight(Ui.label(this, "打开报警页确认，需要时可重新响铃。", 15, R.color.on_danger, Font.BODY), 1.6f));
        card.addView(Ui.filledButton(this, "打开报警页", 56, 16, R.color.on_danger, R.color.danger, 17, Font.BOLD, 0, 0,
                () -> startActivity(ParkingTool.alarmPage(this))), new LinearLayout.LayoutParams(-1, Ui.dp(this, 56)));
        return card;
    }
    private View errorCard(String error) {
        LinearLayout card = redCard();
        card.addView(Ui.lineHeight(Ui.label(this, error, 15, R.color.on_danger, Font.BODY), 1.6f));
        return card;
    }
    private LinearLayout redCard() {
        LinearLayout card = Ui.column(this, 14);
        card.setPadding(Ui.dp(this, 20), Ui.dp(this, 20), Ui.dp(this, 20), Ui.dp(this, 20));
        card.setBackground(Ui.rounded(Ui.color(this, R.color.danger), Ui.dp(this, 14), 0, 0));
        return card;
    }
    private TextView link(String text, Runnable action) {
        TextView view = Ui.label(this, text, 14, R.color.on_danger, Font.BODY);
        view.setPaintFlags(view.getPaintFlags() | Paint.UNDERLINE_TEXT_FLAG);
        view.setGravity(Gravity.CENTER);
        view.setMinHeight(Ui.dp(this, 44));
        Ui.clickable(view, Ui.dp(this, 8), action);
        Ui.announceAsButton(view);
        return view;
    }
    private static LinearLayout.LayoutParams centeredWrap() {
        LinearLayout.LayoutParams params = Ui.wrap();
        params.gravity = Gravity.CENTER_HORIZONTAL;
        return params;
    }

    // ---- Card 1: listening switch ----

    private View listenCard(SharedPreferences p) {
        LinearLayout card = Ui.section(this, 16);
        LinearLayout top = Ui.row(this, 16);
        LinearLayout texts = Ui.column(this, 4);
        texts.addView(Ui.label(this, "监控新短信", 18, R.color.text, Font.MEDIUM));
        boolean enabled = Store.enabled(this);
        monitorState = Ui.label(this, "", 14, R.color.muted, Font.MEDIUM);
        monitorState.setCompoundDrawablePadding(Ui.dp(this, 6));
        updateMonitorState();
        texts.addView(monitorState);
        top.addView(texts, Ui.weighted());
        Switch toggle = Ui.toggle(this, enabled, "监控新短信");
        toggle.setOnCheckedChangeListener((button, checked) -> {
            if (checked) {
                enabling = true;
                if (smsGranted() && notificationsGranted()) {
                    p.edit().putBoolean("enabled", true).commit();
                    render();
                } else requestNeededPermissions();
            } else {
                p.edit().putBoolean("enabled", false).commit();
                ParkingTool.close(this);
                render();
            }
        });
        top.addView(toggle, Ui.wrap());
        card.addView(top, Ui.fill());
        card.addView(Ui.lineHeight(Ui.label(this, "收到符合规则的短信时持续响铃，可在报警页或通知栏停止。",
                15, R.color.muted, Font.BODY), 1.6f));
        return card;
    }

    private void updateMonitorState() {
        boolean enabled = Store.enabled(this);
        boolean hasPermissions = smsGranted() && notificationsGranted();
        boolean hasRules = !Store.rules(Store.prefs(this)).isEmpty();
        String state;
        if (!enabled) state = "未开启";
        else if (!hasPermissions) state = "未生效 · 请查看运行检查";
        else if (!hasRules) state = "未生效 · 请添加规则";
        else state = "监控中";
        int color = enabled && hasPermissions && hasRules ? R.color.accent : R.color.muted;
        monitorState.setText(state);
        monitorState.setTextColor(Ui.color(this, color));
        monitorState.setCompoundDrawablesRelativeWithIntrinsicBounds(dot(color), null, null, null);
    }
    private android.graphics.drawable.GradientDrawable dot(int colorRes) {
        android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
        d.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        d.setColor(Ui.color(this, colorRes));
        d.setSize(Ui.dp(this, 8), Ui.dp(this, 8));
        return d;
    }

    // ---- Card 2: run checks ----

    private void runChecks() {
        ParkingChecks.Input in = new ParkingChecks.Input();
        SharedPreferences p = Store.prefs(this);
        in.sms = smsGranted();
        in.notifications = notificationsGranted();
        in.autostartAllowed = miuiAutostart();
        in.autostartConfirmed = p.getBoolean("confirm_autostart", false);
        in.ignoringBatteryOptimizations = getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(getPackageName());
        in.maxVolume = p.getBoolean(AlarmPolicy.KEY_MAX_VOLUME, AlarmPolicy.DEFAULT_MAX_VOLUME);
        NotificationManager manager = getSystemService(NotificationManager.class);
        in.fullScreen = Build.VERSION.SDK_INT < 34 || manager.canUseFullScreenIntent();
        in.dndTotalSilence = manager.getCurrentInterruptionFilter() == NotificationManager.INTERRUPTION_FILTER_NONE;
        in.dndAllowsAlarms = true;
        if (Build.VERSION.SDK_INT >= 28) {
            try {
                in.dndAllowsAlarms = (manager.getNotificationPolicy().priorityCategories
                        & NotificationManager.Policy.PRIORITY_CATEGORY_ALARMS) != 0;
            } catch (RuntimeException ignored) { /* Policy unreadable: do not report a problem we cannot see. */ }
        }
        checks = ParkingChecks.evaluate(in);
        lastCheck = System.currentTimeMillis();
    }

    /**
     * HyperOS / MIUI keeps the autostart switch in app op 10008. AppOpsManager.checkOpNoThrow(int, int, String)
     * is not public API, so it is read by reflection and any failure means "cannot be read" (null): the check
     * then asks the user to confirm instead of reporting a problem.
     */
    private Boolean miuiAutostart() {
        if (!"xiaomi".equalsIgnoreCase(Build.MANUFACTURER)) return null;
        try {
            AppOpsManager ops = getSystemService(AppOpsManager.class);
            Method check = AppOpsManager.class.getMethod("checkOpNoThrow", int.class, int.class, String.class);
            Object mode = check.invoke(ops, 10008, Process.myUid(), getPackageName());
            return mode instanceof Integer ? ParkingChecks.autostartFromMode((Integer) mode) : null;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    private View checkCard() {
        LinearLayout card = Ui.section(this, 14);
        LinearLayout top = Ui.row(this, 12);
        LinearLayout titles = Ui.column(this, 2);
        titles.addView(heading("运行检查"));
        long ago = System.currentTimeMillis() - lastCheck;
        titles.addView(Ui.label(this, "上次检测：" + (ago < 60_000 ? "刚刚" : ParkingTool.clock(lastCheck)), 13, R.color.muted, Font.BODY));
        top.addView(titles, Ui.weighted());
        int need = ParkingChecks.needCount(checks);
        int unknown = ParkingChecks.unknownCount(checks);
        top.addView(need > 0 ? Ui.pill(this, ParkingChecks.badge(checks), R.color.danger, R.color.danger_soft, false)
                : unknown > 0 ? Ui.pill(this, ParkingChecks.badge(checks), R.color.muted, R.color.background, false)
                : Ui.pill(this, ParkingChecks.badge(checks), R.color.accent, R.color.tint, false), Ui.wrap());
        card.addView(top, Ui.fill());

        card.addView(Ui.filledButton(this, "一键检测", 56, 16, R.color.accent, R.color.on_accent, 17, Font.MEDIUM,
                R.drawable.ic_shield_check, 22, () -> {
                    runChecks();
                    if (ParkingChecks.attentionCount(checks) > 0) expanded = true; // show which items are left
                    render();
                    Toast.makeText(this, "检测完成：" + ParkingChecks.badge(checks), Toast.LENGTH_SHORT).show();
                }), new LinearLayout.LayoutParams(-1, Ui.dp(this, 56)));

        // "检测明细" toggle row spans the card edge to edge, with a top border.
        LinearLayout toggle = Ui.row(this, 8);
        toggle.setMinimumHeight(Ui.dp(this, 48));
        toggle.setPadding(Ui.dp(this, 20), Ui.dp(this, 4), Ui.dp(this, 20), 0);
        toggle.setBackground(topBorder());
        toggle.addView(Ui.label(this, "检测明细", 15, R.color.text, Font.BODY), Ui.weighted());
        toggle.addView(Ui.label(this, ParkingChecks.detailSummary(checks), 14, R.color.muted, Font.BODY), Ui.wrap());
        toggle.addView(Ui.icon(this, expanded ? R.drawable.ic_chevron_up : R.drawable.ic_chevron_down, 20, R.color.muted));
        Ui.clickable(toggle, 0, () -> { expanded = !expanded; render(); });
        toggle.setContentDescription("检测明细，" + ParkingChecks.detailSummary(checks) + (expanded ? "，已展开" : "，已收起"));
        Ui.announceAsButton(toggle);
        LinearLayout.LayoutParams toggleParams = Ui.fill();
        toggleParams.leftMargin = -Ui.dp(this, 20);
        toggleParams.rightMargin = -Ui.dp(this, 20);
        toggleParams.bottomMargin = -Ui.dp(this, 8);
        card.addView(toggle, toggleParams);

        if (expanded) {
            LinearLayout list = Ui.column(this, 0);
            for (ParkingChecks.Item item : checks)
                list.addView(item.ok ? okRow(item) : item.unknown ? unknownRow(item) : needRow(item), Ui.fill());
            LinearLayout.LayoutParams listParams = Ui.fill();
            listParams.leftMargin = -Ui.dp(this, 20);
            listParams.rightMargin = -Ui.dp(this, 20);
            card.addView(list, listParams);
        }
        return card;
    }
    private android.graphics.drawable.Drawable topBorder() {
        android.graphics.drawable.GradientDrawable line = new android.graphics.drawable.GradientDrawable();
        line.setColor(Ui.color(this, R.color.line));
        android.graphics.drawable.LayerDrawable layer = new android.graphics.drawable.LayerDrawable(
                new android.graphics.drawable.Drawable[]{line});
        layer.setLayerGravity(0, Gravity.TOP | Gravity.FILL_HORIZONTAL);
        layer.setLayerHeight(0, Math.max(1, Ui.dp(this, 1)));
        return layer;
    }

    private View needRow(ParkingChecks.Item item) {
        LinearLayout row = Ui.row(this, 12);
        row.setMinimumHeight(Ui.dp(this, 48));
        row.setPadding(Ui.dp(this, 20), Ui.dp(this, 12), Ui.dp(this, 20), Ui.dp(this, 12));
        row.addView(Ui.icon(this, R.drawable.ic_alert, 22, R.color.danger));
        LinearLayout texts = Ui.column(this, 2);
        texts.addView(Ui.label(this, item.name, 16, R.color.text, Font.BODY));
        // Red on the fixed light-red pill reads the same in both themes (PRD 13, D-025).
        TextView state = Ui.pill(this, item.state, R.color.danger, R.color.danger_soft, false);
        state.setTypeface(Ui.typeface(Font.BODY));
        state.setSingleLine(false);
        texts.addView(state, Ui.wrap());
        row.addView(texts, Ui.weighted());
        TextView fix = Ui.label(this, item.action, 15, R.color.accent, Font.MEDIUM);
        fix.setGravity(Gravity.CENTER);
        fix.setMinWidth(Ui.dp(this, 64));
        fix.setPadding(Ui.dp(this, 14), 0, Ui.dp(this, 14), 0);
        fix.setBackground(Ui.rounded(Ui.color(this, R.color.tint), Ui.dp(this, 20), 0, 0));
        Ui.clickable(fix, Ui.dp(this, 20), () -> fix(item));
        fix.setContentDescription(item.action + "：" + item.name);
        Ui.announceAsButton(fix);
        row.addView(fix, new LinearLayout.LayoutParams(-2, Ui.dp(this, 40)));
        return row;
    }
    /** Cannot be read and not yet confirmed: neutral row with "去设置" and "我已设置" right on it (T-035 E). */
    private View unknownRow(ParkingChecks.Item item) {
        LinearLayout row = Ui.column(this, 10);
        row.setPadding(Ui.dp(this, 20), Ui.dp(this, 12), Ui.dp(this, 20), Ui.dp(this, 12));
        LinearLayout top = Ui.row(this, 12);
        top.addView(Ui.icon(this, R.drawable.ic_alert, 22, R.color.muted));
        LinearLayout texts = Ui.column(this, 2);
        texts.addView(Ui.label(this, item.name, 16, R.color.text, Font.BODY));
        texts.addView(Ui.label(this, item.state, 14, R.color.muted, Font.BODY));
        top.addView(texts, Ui.weighted());
        row.addView(top, Ui.fill());
        LinearLayout buttons = Ui.row(this, 10);
        buttons.setPadding(Ui.dp(this, 34), 0, 0, 0);
        buttons.addView(smallButton(item.action, item.action + "：" + item.name, () -> fix(item)), Ui.weighted());
        buttons.addView(smallButton("我已设置", "我已设置：" + item.name, () -> {
            Store.prefs(this).edit().putBoolean("confirm_autostart", true).commit();
            runChecks();
            render();
        }), Ui.weighted());
        row.addView(buttons, Ui.fill());
        return row;
    }
    private TextView smallButton(String text, String description, Runnable action) {
        TextView button = Ui.label(this, text, 15, R.color.accent, Font.MEDIUM);
        button.setGravity(Gravity.CENTER);
        button.setMinHeight(Ui.dp(this, 40));
        button.setBackground(Ui.rounded(Ui.color(this, R.color.tint), Ui.dp(this, 20), 0, 0));
        Ui.clickable(button, Ui.dp(this, 20), action);
        button.setContentDescription(description);
        Ui.announceAsButton(button);
        return button;
    }
    private View okRow(ParkingChecks.Item item) {
        LinearLayout row = Ui.row(this, 12);
        row.setPadding(Ui.dp(this, 20), Ui.dp(this, 10), Ui.dp(this, 20), Ui.dp(this, 10));
        row.addView(Ui.icon(this, R.drawable.ic_check, 22, R.color.accent));
        row.addView(Ui.label(this, item.name, 16, R.color.text, Font.BODY), Ui.weighted());
        row.addView(Ui.label(this, item.state, 14, R.color.muted, Font.BODY), Ui.wrap());
        // Manual items stay reachable so a mistaken "我已设置" can be undone.
        if (item.manual) {
            row.setMinimumHeight(Ui.dp(this, 48));
            Ui.clickable(row, 0, () -> fix(item));
            row.setContentDescription(item.name + "，" + item.state);
            Ui.announceAsButton(row);
        }
        return row;
    }

    private void fix(ParkingChecks.Item item) {
        switch (item.kind) {
            case SMS: permissionInfo(); break;
            case NOTIFICATIONS:
                openSettings(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
                break;
            case AUTOSTART:
                // Readable: go straight to the system page. Confirmed by hand: offer to undo the confirmation.
                if (item.manual && item.ok) {
                    confirmDialog("后台自启动", "这台手机不让 App 读取自启动开关，你之前已确认设置好。如需重新设置，点「去设置」。",
                            "confirm_autostart", this::openAutostart);
                } else openAutostart();
                break;
            case POWER:
                if (!getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(getPackageName())) {
                    openSettings(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + getPackageName())));
                } else appSettings();
                break;
            case FULL_SCREEN:
                if (Build.VERSION.SDK_INT >= 34) openSettings(new Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:" + getPackageName())));
                else appSettings();
                break;
            case DND:
                new AlertDialog.Builder(this).setTitle("勿扰模式允许闹钟")
                        .setMessage("警报使用闹钟音量。请在系统勿扰设置中允许闹钟；“完全静音”会挡住闹钟。App 不会更改你的勿扰规则。")
                        .setPositiveButton("去设置", (d, w) -> openSettings(new Intent("android.settings.ZEN_MODE_SETTINGS")))
                        .setNeutralButton("勿扰访问权限", (d, w) -> openSettings(new Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)))
                        .setNegativeButton("关闭", null).show();
                break;
            case VOLUME:
                startActivity(new Intent(this, ParkingSettingsActivity.class));
                break;
        }
    }
    /** D-019 #3: items the app cannot read are confirmed by the user and then no longer counted. */
    private void confirmDialog(String title, String message, String key, Runnable openSettings) {
        boolean confirmed = Store.prefs(this).getBoolean(key, false);
        new AlertDialog.Builder(this).setTitle(title).setMessage(message)
                .setPositiveButton("去设置", (d, w) -> openSettings.run())
                .setNeutralButton(confirmed ? "改为未确认" : "我已设置", (d, w) -> {
                    Store.prefs(this).edit().putBoolean(key, !confirmed).commit();
                    runChecks();
                    render();
                })
                .setNegativeButton("关闭", null).show();
    }
    private void openAutostart() {
        if (Build.MANUFACTURER.equalsIgnoreCase("xiaomi")) {
            openSettings(new Intent().setComponent(new ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity")));
        } else appSettings();
    }

    // ---- Card 4: last matched SMS ----

    private View recentCard(SharedPreferences p) {
        LinearLayout card = Ui.section(this, 12);
        long received = p.getLong("last_received", 0);
        LinearLayout top = Ui.row(this, 0);
        top.addView(heading("最近命中短信"), Ui.weighted());
        if (received > 0) {
            View delete = Ui.iconButton(this, R.drawable.ic_trash, "删除最近记录", R.color.muted, () -> confirmDelete(p));
            delete.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)));
            top.addView(delete);
        }
        card.addView(top, Ui.fill());
        if (received == 0) {
            card.addView(Ui.label(this, "尚未收到符合规则的短信", 15, R.color.muted, Font.BODY));
            return card;
        }
        LinearLayout meta = Ui.row(this, 8);
        meta.addView(Ui.tabular(Ui.label(this, p.getString("last_sender", ""), 14, R.color.muted, Font.BODY)), Ui.weighted());
        meta.addView(Ui.tabular(Ui.label(this, ParkingTool.dateTime(received), 14, R.color.muted, Font.BODY)), Ui.wrap());
        card.addView(meta, Ui.fill());
        String ruleNames = p.getString(Store.LAST_RULE_NAMES, "");
        if (!ruleNames.isEmpty()) card.addView(Ui.label(this, "命中规则　" + ruleNames, 14, R.color.muted, Font.MEDIUM));
        card.addView(Ui.lineHeight(Ui.label(this, p.getString("last_body", ""), 16, R.color.text, Font.BODY), 1.7f));
        card.addView(Ui.label(this, "仅保存在本机，不上传", 13, R.color.muted, Font.BODY));
        return card;
    }
    private void confirmDelete(SharedPreferences p) {
        new AlertDialog.Builder(this).setTitle("删除最近短信记录？")
                .setMessage("仅删除 App 内保存的最近提醒，不影响短信收件箱。")
                .setPositiveButton("删除", (d, w) -> {
                    if (ParkingTool.incident(this) != Incident.State.NONE) {
                        Toast.makeText(this, "请先关闭警报，再删除记录", Toast.LENGTH_LONG).show();
                        return;
                    }
                    ParkingTool.close(this);
                    p.edit().remove("last_sender").remove("last_body").remove("last_received")
                            .remove(Store.LAST_RULE_NAMES).remove(Store.ALARM_RULE_NAMES)
                            .remove("alarm_sender").remove("alarm_body").remove("alarm_started")
                            .remove("alarm_deadline").remove("alarm_deadline_elapsed").commit();
                    render();
                }).setNegativeButton("取消", null).show();
    }

    private TextView heading(String text) {
        TextView view = Ui.label(this, text, 17, R.color.text, Font.TITLE);
        if (Build.VERSION.SDK_INT >= 28) view.setAccessibilityHeading(true);
        return view;
    }

    // ---- Permissions and settings (unchanged behavior) ----

    private void permissionInfo() {
        new AlertDialog.Builder(this).setTitle("允许接收短信")
                .setMessage("收到新短信时，应用会在本机检查是否符合触发规则，仅保存最近一条命中短信。不读取历史短信，也不会发送或上传短信。")
                .setPositiveButton(smsGranted() ? "应用设置" : "授予权限", (d, w) -> {
                    if (smsGranted()) appSettings(); else requestNeededPermissions();
                }).setNegativeButton("取消", null).show();
    }
    private void requestNeededPermissions() {
        ArrayList<String> permissions = new ArrayList<>();
        if (!smsGranted()) permissions.add(Manifest.permission.RECEIVE_SMS);
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            permissions.add(Manifest.permission.POST_NOTIFICATIONS);
        if (!permissions.isEmpty()) requestPermissions(permissions.toArray(new String[0]), 10);
        else { appSettings(); render(); }
    }
    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] grants) {
        super.onRequestPermissionsResult(request, permissions, grants);
        if (request == 10) {
            if (enabling && smsGranted() && notificationsGranted()) Store.prefs(this).edit().putBoolean("enabled", true).commit();
            else if (!smsGranted() || !notificationsGranted()) Toast.makeText(this, "需要短信与通知权限；若已拒绝，请在应用设置中开启。", Toast.LENGTH_LONG).show();
            enabling = false;
            runChecks();
            render();
        }
    }
    private void appSettings() { openSettings(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))); }
    private void openSettings(Intent intent) {
        try { startActivity(intent); }
        catch (RuntimeException e) {
            try { startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))); }
            catch (RuntimeException ignored) { Toast.makeText(this, "请在系统设置中搜索本应用", Toast.LENGTH_LONG).show(); }
        }
    }
}
