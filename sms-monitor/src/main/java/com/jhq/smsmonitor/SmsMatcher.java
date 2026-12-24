package com.jhq.smsmonitor;

import java.util.ArrayList;
import java.util.List;

/** Pure matching logic: no inbox access, network, or Android dependencies. */
public final class SmsMatcher {
    static final Rule DEFAULT_RULE = new Rule("12123", "12123 挪车提醒", "12123#", "请#驶离\n请#挪车\n请#移车");

    record Rule(String id, String name, String number, String content) {}

    private SmsMatcher() {}

    public static String normalizeSender(String sender) {
        if (sender == null) return "";
        String result = sender.replaceAll("[\\s\\-()]", "");
        if (result.startsWith("+86")) result = result.substring(3);
        else if (result.startsWith("0086")) result = result.substring(4);
        return result;
    }

    static boolean validNumber(String pattern) {
        return normalizeSender(pattern).matches("[0-9#]+");
    }

    static List<String> matchingNames(List<Rule> rules, String sender, String body) {
        List<String> names = new ArrayList<>();
        String number = normalizeSender(sender);
        if (body == null || !number.matches("[0-9]+")) return names;
        for (Rule rule : rules) {
            // The sender is numeric, so its wildcard can only consume digits.
            if (matchesNumber(number, normalizeSender(rule.number())) && matchesContent(body, rule.content())) {
                names.add(rule.name());
            }
        }
        return names;
    }

    private static boolean matchesNumber(String number, String pattern) {
        String[] parts = pattern.split("#", -1);
        if (parts.length == 1) return number.equals(pattern);
        String prefix = parts[0];
        String suffix = parts[parts.length - 1];
        if (!number.startsWith(prefix) || !number.endsWith(suffix)) return false;
        // Reserve the prefix and suffix, including when they would overlap.
        int end = findParts(number, parts, 1, parts.length - 1, prefix.length());
        return end >= 0 && end <= number.length() - suffix.length();
    }

    private static boolean matchesContent(String body, String content) {
        for (String line : content.split("\\r\\n|\\r|\\n")) {
            String condition = line.trim();
            if (condition.isEmpty()) continue;
            String[] parts = condition.split("#", -1);
            if (findParts(body, parts, 0, parts.length, 0) >= 0) return true;
        }
        return false;
    }

    /** Find literal parts in order without backtracking across wildcards. */
    private static int findParts(String value, String[] parts, int first, int limit, int from) {
        for (int i = first; i < limit; i++) {
            int index = value.indexOf(parts[i], from);
            if (index < 0) return -1;
            from = index + parts[i].length();
        }
        return from;
    }
}
