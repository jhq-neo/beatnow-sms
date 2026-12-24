package com.jhq.smsmonitor;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import com.jhq.smsmonitor.common.Ui;
import com.jhq.smsmonitor.common.Ui.Font;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** The editable rule list embedded in the SMS monitoring page. */
final class SmsRulesCard {
    private static final String NEW_RULE = "new";
    final LinearLayout view;
    private final Activity activity;
    private final SharedPreferences prefs;
    private final Runnable onRulesChanged;
    private final LinearLayout rows;
    private final TextView empty;
    private RuleRow newRule;

    SmsRulesCard(Activity activity, Bundle drafts, Runnable onRulesChanged) {
        this.activity = activity;
        this.prefs = Store.prefs(activity);
        this.onRulesChanged = onRulesChanged;
        Store.initializeRules(prefs);
        view = Ui.section(activity, 8);
        LinearLayout title = Ui.row(activity, 8);
        TextView heading = Ui.label(activity, "触发规则", 17, R.color.text, Font.TITLE);
        if (Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
        title.addView(heading, Ui.weighted());
        TextView add = Ui.label(activity, "＋", 24, R.color.accent, Font.MEDIUM);
        add.setGravity(Gravity.CENTER);
        add.setContentDescription("添加规则");
        Ui.clickable(add, Ui.dp(activity, 12), this::addRule);
        Ui.announceAsButton(add);
        title.addView(add, new LinearLayout.LayoutParams(Ui.dp(activity, 48), Ui.dp(activity, 48)));
        view.addView(title, Ui.fill());

        rows = Ui.column(activity, 8);
        view.addView(rows, Ui.fill());
        empty = Ui.label(activity, "暂无规则 · 点 ＋ 添加", 15, R.color.muted, Font.BODY);
        view.addView(empty, Ui.fill());
        if (drafts != null && drafts.containsKey(NEW_RULE)) {
            newRule = new RuleRow(null, drafts.getBundle(NEW_RULE));
            rows.addView(newRule, Ui.fill());
        }
        for (SmsMatcher.Rule rule : Store.rules(prefs)) {
            rows.addView(new RuleRow(rule, drafts == null ? null : drafts.getBundle(rule.id())), Ui.fill());
        }
        showEmptyState();
    }

    Bundle saveDrafts() {
        Bundle drafts = new Bundle();
        for (int i = 0; i < rows.getChildCount(); i++) {
            RuleRow row = (RuleRow) rows.getChildAt(i);
            if (row.editor == null) continue;
            Bundle draft = new Bundle();
            draft.putString("name", row.name.getText().toString());
            draft.putString("number", row.number.getText().toString());
            draft.putString("content", row.content.getText().toString());
            draft.putBoolean("open", row.editor.getVisibility() == View.VISIBLE);
            drafts.putBundle(row.rule == null ? NEW_RULE : row.rule.id(), draft);
        }
        return drafts;
    }

    private void addRule() {
        if (newRule == null) {
            newRule = new RuleRow(null, null);
            rows.addView(newRule, 0, Ui.fill());
        }
        newRule.showEditor(true);
        showEmptyState();
    }

    private void showEmptyState() {
        empty.setVisibility(rows.getChildCount() == 0 ? View.VISIBLE : View.GONE);
        rows.setVisibility(rows.getChildCount() == 0 ? View.GONE : View.VISIBLE);
    }

    private void dismissEditor(RuleRow row) {
        View focus = row.findFocus();
        if (focus instanceof EditText) {
            activity.getSystemService(InputMethodManager.class).hideSoftInputFromWindow(focus.getWindowToken(), 0);
            focus.clearFocus();
        }
    }

    private void removeRow(RuleRow row) {
        dismissEditor(row);
        rows.removeView(row);
        if (row == newRule) newRule = null;
        showEmptyState();
    }

    private void deleteRule(RuleRow row) {
        new AlertDialog.Builder(activity).setTitle("删除规则『" + row.rule.name() + "』？")
                .setNegativeButton("取消", null)
                .setPositiveButton("删除", (dialog, which) -> {
                    List<SmsMatcher.Rule> list = new ArrayList<>(Store.rules(prefs));
                    list.removeIf(rule -> rule.id().equals(row.rule.id()));
                    if (!writeRules(list)) return;
                    removeRow(row);
                    onRulesChanged.run();
                }).show();
    }

    private boolean writeRules(List<SmsMatcher.Rule> list) {
        if (Store.writeRules(prefs, list)) return true;
        Toast.makeText(activity, "规则保存失败，请重试。", Toast.LENGTH_LONG).show();
        return false;
    }

    private final class RuleRow extends LinearLayout {
        private final SmsMatcher.Rule rule;
        private final String title;
        private final LinearLayout header;
        private final ImageView arrow;
        private LinearLayout editor;
        private EditText name;
        private EditText number;
        private EditText content;

        RuleRow(SmsMatcher.Rule rule, Bundle draft) {
            super(activity);
            this.rule = rule;
            title = rule == null ? "新增规则" : rule.name();
            setOrientation(VERTICAL);
            setBackground(Ui.rounded(Ui.color(activity, R.color.background), Ui.dp(activity, 12),
                    Ui.color(activity, R.color.line), Ui.dp(activity, 1)));
            header = Ui.row(activity, 8);
            header.setMinimumHeight(Ui.dp(activity, 50));
            header.setPadding(Ui.dp(activity, 14), Ui.dp(activity, 8), Ui.dp(activity, 14), Ui.dp(activity, 8));
            header.addView(Ui.label(activity, title, 16, R.color.text, Font.BOLD), Ui.weighted());
            arrow = Ui.icon(activity, R.drawable.ic_chevron_right, 20, R.color.muted);
            header.addView(arrow);
            Ui.clickable(header, Ui.dp(activity, 12), () -> showEditor(editor == null || editor.getVisibility() != View.VISIBLE));
            Ui.announceAsButton(header);
            addView(header, Ui.fill());

            if (draft != null) {
                buildEditor();
                name.setText(draft.getString("name", ""));
                number.setText(draft.getString("number", ""));
                content.setText(draft.getString("content", ""));
            }
            showEditor(draft != null && draft.getBoolean("open"));
        }

        void showEditor(boolean expanded) {
            if (expanded && editor == null) buildEditor();
            if (editor != null) {
                if (!expanded) dismissEditor(this);
                editor.setVisibility(expanded ? View.VISIBLE : View.GONE);
            }
            // The same chevron points right when collapsed and down when expanded.
            arrow.setRotation(expanded ? 90 : 0);
            header.setContentDescription(title + (expanded ? "，收起" : "，展开"));
        }

        private void buildEditor() {
            editor = Ui.column(activity, 10);
            editor.setPadding(Ui.dp(activity, 14), 0, Ui.dp(activity, 14), Ui.dp(activity, 14));
            name = field("规则名称", rule == null ? "" : rule.name(), InputType.TYPE_CLASS_TEXT);
            number = field("号码", rule == null ? "" : rule.number(), InputType.TYPE_CLASS_PHONE);
            content = field("内容", rule == null ? "" : rule.content(), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
            content.setMinLines(2);
            content.setGravity(Gravity.TOP | Gravity.START);
            editor.addView(Ui.label(activity, "# 可匹配任意长度的一段内容。每行一个匹配条件。", 13, R.color.muted, Font.BODY));

            LinearLayout actions = Ui.row(activity, 10);
            int secondary = rule == null ? R.color.muted : R.color.danger;
            actions.addView(Ui.outlinedButton(activity, rule == null ? "取消" : "删除", 48, 10, secondary, 1,
                    secondary, 15, Font.MEDIUM, 0, 0, () -> {
                        if (rule == null) removeRow(this); else deleteRule(this);
                    }), Ui.weighted());
            actions.addView(Ui.filledButton(activity, "保存", 48, 10, R.color.accent, R.color.on_accent,
                    15, Font.MEDIUM, 0, 0, this::saveRule), Ui.weighted());
            editor.addView(actions, Ui.fill());
            addView(editor, Ui.fill());
        }

        private EditText field(String label, String value, int inputType) {
            LinearLayout group = Ui.column(activity, 2);
            EditText input = new EditText(activity);
            input.setId(View.generateViewId());
            input.setInputType(inputType);
            input.setText(value);
            input.setTextColor(Ui.color(activity, R.color.text));
            input.setTextSize(16);
            input.setMinHeight(Ui.dp(activity, 48));
            input.setPadding(Ui.dp(activity, 12), Ui.dp(activity, 8), Ui.dp(activity, 12), Ui.dp(activity, 8));
            input.setBackground(Ui.rounded(Ui.color(activity, R.color.surface), Ui.dp(activity, 8),
                    Ui.color(activity, R.color.line_strong), Ui.dp(activity, 1)));
            TextView labelView = Ui.label(activity, label, 14, R.color.text, Font.MEDIUM);
            labelView.setLabelFor(input.getId());
            group.addView(labelView, Ui.fill());
            group.addView(input, Ui.fill());
            editor.addView(group, Ui.fill());
            return input;
        }

        private void saveRule() {
            String ruleName = name.getText().toString().trim();
            String ruleNumber = number.getText().toString().trim();
            String ruleContent = content.getText().toString().trim();
            if (ruleName.isEmpty()) { name.setError("请输入规则名称"); name.requestFocus(); return; }
            if (!SmsMatcher.validNumber(ruleNumber)) { number.setError("请输入号码，或用 # 匹配多位数字"); number.requestFocus(); return; }
            if (ruleContent.isEmpty()) { content.setError("请输入短信内容"); content.requestFocus(); return; }

            List<SmsMatcher.Rule> list = new ArrayList<>(Store.rules(prefs));
            SmsMatcher.Rule updated = new SmsMatcher.Rule(rule == null ? UUID.randomUUID().toString() : rule.id(),
                    ruleName, ruleNumber, ruleContent);
            if (rule == null) list.add(0, updated);
            else {
                int position = list.indexOf(rule);
                if (position < 0) {
                    Toast.makeText(activity, "规则已更改，请重新打开 beatnow。", Toast.LENGTH_LONG).show();
                    return;
                }
                list.set(position, updated);
            }
            if (!writeRules(list)) return;
            int rowIndex = rows.indexOfChild(this);
            removeRow(this);
            rows.addView(new RuleRow(updated, null), rowIndex, Ui.fill());
            showEmptyState();
            onRulesChanged.run();
        }
    }
}
