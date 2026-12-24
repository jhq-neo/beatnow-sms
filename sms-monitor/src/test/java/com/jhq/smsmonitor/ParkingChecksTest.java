package com.jhq.smsmonitor;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class ParkingChecksTest {
    private static ParkingChecks.Input allOk() {
        ParkingChecks.Input in = new ParkingChecks.Input();
        in.sms = true; in.notifications = true; in.autostartAllowed = true;
        in.ignoringBatteryOptimizations = true; in.fullScreen = true;
        in.dndTotalSilence = false; in.dndAllowsAlarms = true;
        return in;
    }

    @Test public void allOkHasNothingToDo() {
        List<ParkingChecks.Item> items = ParkingChecks.evaluate(allOk());
        assertEquals(7, items.size());
        assertEquals(0, ParkingChecks.needCount(items));
        assertEquals("全部正常", ParkingChecks.badge(items));
        assertEquals("7 项 · 7 项正常", ParkingChecks.detailSummary(items));
        assertEquals(ParkingChecks.Kind.SMS, items.get(0).kind);
        assertEquals(ParkingChecks.Kind.VOLUME, items.get(6).kind);
    }

    @Test public void designExampleListsNeedsFirst() {
        ParkingChecks.Input in = allOk();
        in.autostartAllowed = false;
        in.fullScreen = false;
        List<ParkingChecks.Item> items = ParkingChecks.evaluate(in);
        assertEquals("2 项需处理", ParkingChecks.badge(items));
        assertEquals("7 项 · 5 项正常", ParkingChecks.detailSummary(items));
        assertEquals(ParkingChecks.Kind.AUTOSTART, items.get(0).kind);
        assertEquals("未允许 · 收到短信时可能无法响铃", items.get(0).state);
        assertEquals("去设置", items.get(0).action);
        assertEquals(ParkingChecks.Kind.FULL_SCREEN, items.get(1).kind);
        assertEquals("去开启", items.get(1).action);
        assertEquals(ParkingChecks.Kind.SMS, items.get(2).kind);
    }

    @Test public void readableAutostartNeedsNoConfirmation() {
        ParkingChecks.Input in = allOk();
        in.autostartConfirmed = false;
        ParkingChecks.Item item = find(ParkingChecks.evaluate(in), ParkingChecks.Kind.AUTOSTART);
        assertTrue(item.ok);
        assertFalse(item.manual);
        assertEquals("已允许", item.state);
    }

    @Test public void unreadableAutostartIsNeutralNotRed() {
        ParkingChecks.Input in = allOk();
        in.autostartAllowed = null;
        List<ParkingChecks.Item> items = ParkingChecks.evaluate(in);
        ParkingChecks.Item item = items.get(0);
        assertEquals(ParkingChecks.Kind.AUTOSTART, item.kind);
        assertTrue(item.unknown);
        assertTrue(item.manual);
        assertFalse(item.ok);
        assertEquals("无法自动检测，请确认", item.state);
        assertEquals(0, ParkingChecks.needCount(items));
        assertEquals(1, ParkingChecks.attentionCount(items));
        assertEquals("1 项待确认", ParkingChecks.badge(items));
        assertEquals("7 项 · 6 项正常", ParkingChecks.detailSummary(items));
    }

    @Test public void confirmedUnreadableAutostartIsOk() {
        ParkingChecks.Input in = allOk();
        in.autostartAllowed = null;
        in.autostartConfirmed = true;
        List<ParkingChecks.Item> items = ParkingChecks.evaluate(in);
        ParkingChecks.Item item = find(items, ParkingChecks.Kind.AUTOSTART);
        assertTrue(item.ok);
        assertTrue(item.manual);
        assertEquals("已确认", item.state);
        assertEquals("全部正常", ParkingChecks.badge(items));
    }

    @Test public void problemsComeBeforeUnconfirmedItems() {
        ParkingChecks.Input in = allOk();
        in.autostartAllowed = null;
        in.sms = false;
        List<ParkingChecks.Item> items = ParkingChecks.evaluate(in);
        assertEquals(ParkingChecks.Kind.SMS, items.get(0).kind);
        assertEquals(ParkingChecks.Kind.AUTOSTART, items.get(1).kind);
        assertEquals("1 项需处理", ParkingChecks.badge(items));
        assertEquals(2, ParkingChecks.attentionCount(items));
    }

    @Test public void autostartModes() {
        assertEquals(Boolean.TRUE, ParkingChecks.autostartFromMode(0));
        assertEquals(Boolean.FALSE, ParkingChecks.autostartFromMode(1));
        assertEquals(Boolean.FALSE, ParkingChecks.autostartFromMode(2));
        assertNull(ParkingChecks.autostartFromMode(3));
        assertNull(ParkingChecks.autostartFromMode(5));
    }

    @Test public void batteryExemptionIsEnoughForPower() {
        ParkingChecks.Input in = allOk();
        ParkingChecks.Item ok = find(ParkingChecks.evaluate(in), ParkingChecks.Kind.POWER);
        assertTrue(ok.ok);
        assertFalse(ok.manual);
        assertEquals("不限制", ok.state);
        in.ignoringBatteryOptimizations = false;
        ParkingChecks.Item item = ParkingChecks.evaluate(in).get(0);
        assertEquals(ParkingChecks.Kind.POWER, item.kind);
        assertEquals("未关闭电池优化", item.state);
        assertFalse(item.manual);
    }

    private static ParkingChecks.Item find(List<ParkingChecks.Item> items, ParkingChecks.Kind kind) {
        for (ParkingChecks.Item item : items) if (item.kind == kind) return item;
        throw new AssertionError(kind);
    }

    @Test public void totalSilenceBlocksAlarms() {
        ParkingChecks.Input in = allOk();
        in.dndTotalSilence = true;
        ParkingChecks.Item item = ParkingChecks.evaluate(in).get(0);
        assertEquals(ParkingChecks.Kind.DND, item.kind);
        assertEquals("完全静音会挡住闹钟", item.state);
    }

    @Test public void dndPolicyWithoutAlarms() {
        ParkingChecks.Input in = allOk();
        in.dndAllowsAlarms = false;
        assertEquals("勿扰时未放行闹钟", ParkingChecks.evaluate(in).get(0).state);
    }

    @Test public void missingPermissionsCount() {
        ParkingChecks.Input in = allOk();
        in.sms = false;
        in.notifications = false;
        List<ParkingChecks.Item> items = ParkingChecks.evaluate(in);
        assertEquals(2, ParkingChecks.needCount(items));
        assertEquals(ParkingChecks.Kind.SMS, items.get(0).kind);
        assertEquals(ParkingChecks.Kind.NOTIFICATIONS, items.get(1).kind);
    }

    @Test public void maxVolumeOffNeedsAttention() {
        ParkingChecks.Input in = allOk();
        in.maxVolume = false;
        List<ParkingChecks.Item> items = ParkingChecks.evaluate(in);
        assertEquals("1 项需处理", ParkingChecks.badge(items));
        assertEquals(ParkingChecks.Kind.VOLUME, items.get(0).kind);
        assertEquals("未调到最大 · 音量小时可能听不到", items.get(0).state);
    }
}
