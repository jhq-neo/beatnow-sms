package com.jhq.smsmonitor;

import java.util.ArrayList;
import java.util.List;

/**
 * Pure logic for the "运行检查" card (PRD section 4, design ParkingHome).
 * Six PRD items plus the alarm volume switch (D-019 #1); items that need action come first, otherwise PRD order is kept.
 * T-035 E: autostart is read from the HyperOS app op when the system allows it; otherwise it shows a neutral
 * "无法自动检测，请确认" (not counted as a problem) until the user taps "我已设置". Power counts as OK once the
 * app is exempt from battery optimization (the phone test showed HyperOS "无限制" puts the app on that list).
 */
public final class ParkingChecks {
    private ParkingChecks() {}

    public enum Kind { SMS, NOTIFICATIONS, AUTOSTART, POWER, FULL_SCREEN, DND, VOLUME }

    public static final class Input {
        public boolean sms;
        public boolean notifications;
        /** HyperOS autostart as read from the system: TRUE allowed, FALSE denied, null when it cannot be read. */
        public Boolean autostartAllowed;
        /** The user tapped "我已设置" for autostart (only used when it cannot be read). */
        public boolean autostartConfirmed;
        public boolean ignoringBatteryOptimizations;
        /** True when the full-screen alarm is allowed, or not restricted on this Android version. */
        public boolean fullScreen;
        /** Do Not Disturb set to total silence, which blocks alarms. */
        public boolean dndTotalSilence;
        /** Do Not Disturb policy lets alarms through. */
        public boolean dndAllowsAlarms;
        /** "报警时调到最大闹钟音量" is on (D-019 #1: off counts as needing attention). */
        public boolean maxVolume = true;
    }

    public static final class Item {
        public final Kind kind;
        public final String name;
        public final boolean ok;
        public final String state;
        /** Button text for items that need action, e.g. "去设置". */
        public final String action;
        /** The app cannot verify this item; the user confirms it. */
        public final boolean manual;
        /** Neither OK nor a problem: the app cannot read it and the user has not confirmed it yet (neutral, not red). */
        public final boolean unknown;
        Item(Kind kind, String name, boolean ok, String state, String action, boolean manual) {
            this(kind, name, ok, state, action, manual, false);
        }
        Item(Kind kind, String name, boolean ok, String state, String action, boolean manual, boolean unknown) {
            this.kind = kind; this.name = name; this.ok = ok; this.state = state; this.action = action;
            this.manual = manual; this.unknown = unknown;
        }
    }

    public static List<Item> evaluate(Input in) {
        List<Item> all = new ArrayList<>();
        all.add(new Item(Kind.SMS, "短信权限", in.sms, in.sms ? "已允许" : "未允许 · 应用无法接收新短信", "去开启", false));
        all.add(new Item(Kind.NOTIFICATIONS, "通知权限", in.notifications,
                in.notifications ? "已允许" : "未允许 · 报警通知和通知栏停止不可用", "去开启", false));
        if (in.autostartAllowed != null) {
            all.add(new Item(Kind.AUTOSTART, "后台自启动", in.autostartAllowed,
                    in.autostartAllowed ? "已允许" : "未允许 · 收到短信时可能无法响铃", "去设置", false));
        } else if (in.autostartConfirmed) {
            all.add(new Item(Kind.AUTOSTART, "后台自启动", true, "已确认", "去设置", true));
        } else {
            all.add(new Item(Kind.AUTOSTART, "后台自启动", false, "无法自动检测，请确认", "去设置", true, true));
        }
        all.add(new Item(Kind.POWER, "省电策略", in.ignoringBatteryOptimizations,
                in.ignoringBatteryOptimizations ? "不限制" : "未关闭电池优化", "去设置", false));
        all.add(new Item(Kind.FULL_SCREEN, "锁屏全屏提醒", in.fullScreen,
                in.fullScreen ? "已允许" : "未授予 · 仍可从通知进入报警页", "去开启", false));
        boolean dnd = !in.dndTotalSilence && in.dndAllowsAlarms;
        String dndState = dnd ? "已配置" : in.dndTotalSilence ? "完全静音会挡住闹钟" : "勿扰时未放行闹钟";
        all.add(new Item(Kind.DND, "勿扰模式允许闹钟", dnd, dndState, "去设置", false));
        all.add(new Item(Kind.VOLUME, "报警音量", in.maxVolume,
                in.maxVolume ? "调到最大" : "未调到最大 · 音量小时可能听不到", "去设置", false));

        List<Item> ordered = new ArrayList<>();
        for (Item item : all) if (!item.ok && !item.unknown) ordered.add(item);
        for (Item item : all) if (item.unknown) ordered.add(item);
        for (Item item : all) if (item.ok) ordered.add(item);
        return ordered;
    }

    /** Problems (red). Items waiting for the user's confirmation are not counted. */
    public static int needCount(List<Item> items) {
        int count = 0;
        for (Item item : items) if (!item.ok && !item.unknown) count++;
        return count;
    }

    /** Items the app cannot read and the user has not confirmed (neutral). */
    public static int unknownCount(List<Item> items) {
        int count = 0;
        for (Item item : items) if (item.unknown) count++;
        return count;
    }

    /** Problems plus unconfirmed items: anything that should open the details list. */
    public static int attentionCount(List<Item> items) { return needCount(items) + unknownCount(items); }

    /**
     * HyperOS / MIUI app-op mode for autostart (op 10008): MODE_ALLOWED (0) means allowed, MODE_IGNORED (1)
     * or MODE_ERRORED (2) denied; anything else (including MIUI's own values) cannot be interpreted: null.
     */
    public static Boolean autostartFromMode(int mode) {
        if (mode == 0) return Boolean.TRUE;
        if (mode == 1 || mode == 2) return Boolean.FALSE;
        return null;
    }

    /** "6 项 · 4 项正常" */
    public static String detailSummary(List<Item> items) {
        int ok = 0;
        for (Item item : items) if (item.ok) ok++;
        return items.size() + " 项 · " + ok + " 项正常";
    }

    /** Badge text: "2 项需处理", "1 项待确认" or "全部正常". */
    public static String badge(List<Item> items) {
        int need = needCount(items);
        if (need > 0) return need + " 项需处理";
        int unknown = unknownCount(items);
        return unknown > 0 ? unknown + " 项待确认" : "全部正常";
    }
}
