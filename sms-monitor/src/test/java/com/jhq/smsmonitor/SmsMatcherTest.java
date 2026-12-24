package com.jhq.smsmonitor;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class SmsMatcherTest {
    private static final String WARNING = "【深圳交警】您的小型汽车粤B00000于某路未按规定停放已被记录，将依法予以处罚。并请立即驶离，未驶离的，将依法拖移，谢谢配合！";
    private static final String PENALTY = "【深圳交警】您的车辆被交通技术监控设备记录了『违法停车、交警通告处罚500元的』的违法行为。请于收到本告知之日起30日内接受处理。";

    @Test public void screenshotWarningRings() { assertTrue(matchesPreset("121234403", WARNING)); }
    @Test public void screenshotPenaltyDoesNotRing() { assertFalse(matchesPreset("121234403", PENALTY)); }
    @Test public void urgentWarningCanAlsoMentionPenalty() { assertTrue(matchesPreset("12123", WARNING)); }
    @Test public void extendedNumberWorks() { assertTrue(matchesPreset("12123987654", WARNING)); }
    @Test public void plusCountryCodeWorks() { assertTrue(matchesPreset("+86121234403", WARNING)); }
    @Test public void internationalCountryCodeWorks() { assertTrue(matchesPreset("0086121234403", WARNING)); }
    @Test public void formattedNumberWorks() { assertTrue(matchesPreset(" 12123-4403 ", WARNING)); }
    @Test public void otherSendersNeverRing() { assertFalse(matchesPreset("106912123", WARNING)); }
    @Test public void senderMustStartWithPrefix() { assertFalse(matchesPreset("9912123", WARNING)); }
    @Test public void alphanumericSenderRejected() { assertFalse(matchesPreset("12123evil", WARNING)); }
    @Test public void nullSenderRejected() { assertFalse(matchesPreset(null, WARNING)); }
    @Test public void nullBodyRejected() { assertFalse(matchesPreset("12123", null)); }
    @Test public void otpDoesNotRing() { assertFalse(matchesPreset("12123", "您的验证码为123456，请勿泄露。")); }
    @Test public void movingServiceOtpDoesNotRing() { assertFalse(matchesPreset("12123", "您的挪车服务验证码为123456，请勿泄露。")); }
    @Test public void completedServiceWithPoliteRequestDoesNotRing() { assertFalse(matchesPreset("12123", "挪车服务已完成，请评价本次服务。")); }
    @Test public void ordinaryTrafficNoticeDoesNotRing() { assertFalse(matchesPreset("12123", "请于30日内处理闯红灯违法行为。")); }
    @Test public void warningWithTimeWindowRings() { assertTrue(matchesPreset("12123", "您的车辆违法停车，请于10分钟内驶离。")); }
    @Test public void movedRequestRings() { assertTrue(matchesPreset("12123", "【交管】有车主请求您尽快挪车。")); }
    @Test public void vehicleMoveRequestRings() { assertTrue(matchesPreset("12123", "请及时移车，避免影响通行。")); }
    @Test public void newlinesInLongSmsAreHandled() { assertTrue(matchesPreset("12123", "未按规定\n停放，请立即\n驶离。")); }
    @Test public void reminderOfCompletedMoveDoesNotRing() { assertFalse(matchesPreset("12123", "您的挪车服务已完成。")); }
    @Test public void historicalPenaltyMentionsMoveWithoutRequestDoesNotRing() { assertFalse(matchesPreset("12123", "车辆违法停车后未驶离，已处罚。")); }

    @Test public void rulesRequireBothFieldsAndReturnAllMatchedNames() {
        List<SmsMatcher.Rule> rules = List.of(new SmsMatcher.Rule("a", "值班告警", "+86 (106)-00", "值班告警#服务异常"),
                new SmsMatcher.Rule("b", "服务告警", "106#", "其他条件\r\n\r\n服务异常"),
                new SmsMatcher.Rule("c", "其他号码", "10601", "服务异常"),
                new SmsMatcher.Rule("d", "其他内容", "10600", "服务恢复"));
        assertEquals(List.of("值班告警", "服务告警"), SmsMatcher.matchingNames(rules, "008610600", "【值班告警】\n服务异常。"));
        assertEquals(List.of("服务告警"), SmsMatcher.matchingNames(rules, "106000", "值班告警服务异常"));
        assertEquals(List.of("值班告警", "服务告警"), SmsMatcher.matchingNames(rules, "10600", "值班告警服务异常"));
    }

    @Test public void numberWildcardsMatchDigitsWithoutOverlappingTheLiteralParts() {
        List<SmsMatcher.Rule> rules = List.of(new SmsMatcher.Rule("a", "联络号码", "11##11#3", "匹配"));
        assertEquals(List.of("联络号码"), SmsMatcher.matchingNames(rules, "11113", "匹配"));
        assertEquals(List.of("联络号码"), SmsMatcher.matchingNames(rules, "119911003", "匹配"));
        assertTrue(SmsMatcher.matchingNames(rules, "1113", "匹配").isEmpty());
        assertTrue(SmsMatcher.matchingNames(rules, "11A113", "匹配").isEmpty());
        assertTrue(SmsMatcher.matchingNames(rules, "111130", "匹配").isEmpty());
    }

    @Test public void punctuationIsLiteralAndEmptyListMatchesNothing() {
        List<SmsMatcher.Rule> rules = List.of(new SmsMatcher.Rule("a", "值班", "10600", "\n  \n[警报]#*."));
        assertEquals(List.of("值班"), SmsMatcher.matchingNames(rules, "10600", "【[警报] 未确认*.】"));
        assertTrue(SmsMatcher.matchingNames(rules, "10600", "警报严重").isEmpty());
        assertTrue(SmsMatcher.matchingNames(List.of(), "12123", WARNING).isEmpty());
    }

    private static boolean matchesPreset(String sender, String body) {
        return !SmsMatcher.matchingNames(List.of(SmsMatcher.DEFAULT_RULE), sender, body).isEmpty();
    }
}
