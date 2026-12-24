package com.jhq.smsmonitor;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.AssetFileDescriptor;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import com.jhq.smsmonitor.common.Ui;
import com.jhq.smsmonitor.common.Ui.Font;

/** 铃声与振动 (design ParkingSettings; PRD section 4; D-019 #1 #2). */
public class ParkingSettingsActivity extends Activity {
    private static final long PREVIEW_MS = 5000;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable endPreview = () -> { stopPreview(); render(); };
    private MediaPlayer preview;
    private AlarmPolicy.Sound previewing;

    @Override protected void onResume() {
        super.onResume();
        render();
    }
    @Override protected void onPause() {
        stopPreview();
        super.onPause();
    }

    private SharedPreferences prefs() { return Store.prefs(this); }
    private AlarmPolicy.Sound sound() { return AlarmPolicy.sound(prefs().getString(AlarmPolicy.KEY_SOUND, null)); }
    private boolean maxVolume() { return prefs().getBoolean(AlarmPolicy.KEY_MAX_VOLUME, AlarmPolicy.DEFAULT_MAX_VOLUME); }
    private boolean vibrate() { return prefs().getBoolean(AlarmPolicy.KEY_VIBRATE, AlarmPolicy.DEFAULT_VIBRATE); }

    private void render() {
        if (isFinishing()) return;
        Ui.systemBars(this, R.color.background, !night());
        LinearLayout page = Ui.page(this, R.color.background);
        Ui.header(this, page, "铃声与振动", this::finish, 0, null, null);
        LinearLayout body = Ui.column(this, 16);
        body.setPadding(Ui.dp(this, 16), Ui.dp(this, 4), Ui.dp(this, 16), Ui.dp(this, 32));
        page.addView(body, Ui.fill());
        body.addView(soundCard(), Ui.fill());
        body.addView(switchCard(), Ui.fill());
        body.addView(trialCard(), Ui.fill());
    }

    private boolean night() {
        return (getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
    }

    // ---- 警报铃声: two choices, each with preview ----

    private View soundCard() {
        LinearLayout card = Ui.section(this, 12);
        card.setPadding(Ui.dp(this, 20), Ui.dp(this, 18), Ui.dp(this, 20), Ui.dp(this, 18));
        TextView title = Ui.label(this, "警报铃声", 17, R.color.text, Font.TITLE);
        if (Build.VERSION.SDK_INT >= 28) title.setAccessibilityHeading(true);
        card.addView(title);
        LinearLayout options = Ui.column(this, 8);
        options.addView(option(AlarmPolicy.Sound.SYSTEM, "系统闹钟铃声", "跟随系统的闹钟铃声设置"), Ui.fill());
        options.addView(option(AlarmPolicy.Sound.BUILTIN, "内置警报音", "离线可用，读取不到系统铃声时自动使用"), Ui.fill());
        card.addView(options, Ui.fill());
        return card;
    }

    private View option(AlarmPolicy.Sound value, String name, String description) {
        boolean selected = sound() == value;
        LinearLayout row = Ui.row(this, 12);
        row.setMinimumHeight(Ui.dp(this, 60));
        row.setPadding(Ui.dp(this, 14), 0, Ui.dp(this, 6), 0);
        row.setBackground(Ui.rounded(Ui.color(this, selected ? R.color.tint : R.color.surface), Ui.dp(this, 14),
                Ui.color(this, selected ? R.color.accent : R.color.line_strong), Ui.dp(this, selected ? 2 : 1.5f)));
        RadioButton radio = new RadioButton(this);
        radio.setChecked(selected);
        radio.setButtonTintList(android.content.res.ColorStateList.valueOf(Ui.color(this, R.color.accent)));
        radio.setClickable(false);
        radio.setFocusable(false);
        radio.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(radio, Ui.wrap());
        LinearLayout texts = Ui.column(this, 2);
        texts.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
        // Design: the selected option's title is navy.
        texts.addView(Ui.label(this, name, 16, selected ? R.color.accent : R.color.text, selected ? Font.MEDIUM : Font.BODY));
        texts.addView(Ui.label(this, description, 13, R.color.muted, Font.BODY));
        row.addView(texts, Ui.weighted());
        boolean playing = preview != null && previewing == value;
        FrameLayout play = Ui.iconButton(this, playing ? R.drawable.ic_stop : R.drawable.ic_play,
                (playing ? "停止试听" : "试听") + name, R.color.accent, () -> togglePreview(value));
        play.setBackground(Ui.rounded(Ui.color(this, selected ? R.color.surface : R.color.background), Ui.dp(this, 22), 0, 0));
        play.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)));
        row.addView(play);
        Ui.clickable(row, Ui.dp(this, 14), () -> {
            prefs().edit().putString(AlarmPolicy.KEY_SOUND, AlarmPolicy.store(value)).apply();
            render();
        });
        row.setContentDescription(name + "，" + description + (selected ? "，已选中" : "，未选中"));
        return row;
    }

    /** Plays the chosen tone for a few seconds at the current alarm volume (no boost). */
    private void togglePreview(AlarmPolicy.Sound value) {
        if (Store.active(this)) {
            Toast.makeText(this, "正在报警，暂时不能试听", Toast.LENGTH_SHORT).show();
            return;
        }
        boolean same = preview != null && previewing == value;
        stopPreview();
        if (!same) startPreview(value);
        render();
    }
    private void startPreview(AlarmPolicy.Sound value) {
        MediaPlayer player = new MediaPlayer();
        try {
            player.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
            Uri uri = value == AlarmPolicy.Sound.SYSTEM ? RingtoneManager.getActualDefaultRingtoneUri(this, RingtoneManager.TYPE_ALARM) : null;
            if (value == AlarmPolicy.Sound.SYSTEM && uri == null) {
                Toast.makeText(this, "读不到系统闹钟铃声，报警时会自动改用内置警报音", Toast.LENGTH_LONG).show();
            }
            if (uri != null) player.setDataSource(this, uri);
            else try (AssetFileDescriptor fd = getResources().openRawResourceFd(R.raw.siren)) {
                player.setDataSource(fd.getFileDescriptor(), fd.getStartOffset(), fd.getLength());
            }
            player.setLooping(true);
            player.setOnPreparedListener(MediaPlayer::start);
            player.setOnErrorListener((mp, what, extra) -> {
                Toast.makeText(this, "试听失败", Toast.LENGTH_SHORT).show();
                handler.post(endPreview);
                return true;
            });
            player.prepareAsync();
            preview = player;
            previewing = value;
            handler.postDelayed(endPreview, PREVIEW_MS);
        } catch (Exception e) {
            player.release();
            Toast.makeText(this, "试听失败", Toast.LENGTH_SHORT).show();
        }
    }
    private void stopPreview() {
        handler.removeCallbacks(endPreview);
        if (preview != null) {
            try { preview.release(); } catch (RuntimeException ignored) { }
            preview = null;
        }
        previewing = null;
    }

    // ---- Switches ----

    private View switchCard() {
        LinearLayout card = Ui.section(this, 0);
        card.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
        boolean max = maxVolume();
        card.addView(switchRow("报警时调到最大闹钟音量", "停止后恢复原音量", AlarmPolicy.KEY_MAX_VOLUME, max,
                max ? null : "已关闭：闹钟音量小时可能听不到警报"), Ui.fill());
        boolean vib = vibrate();
        card.addView(switchRow("循环振动", vib ? "通话或音频被打断时仍会振动" : "已关闭：平时不振动，声音被打断时仍会振动",
                AlarmPolicy.KEY_VIBRATE, vib, null), Ui.fill());
        return card;
    }
    /**
     * Title, description and switch on one row; the warning (when off) goes on its own full-width line below,
     * so the switch stays level with the title and the pill does not wrap (T-035 F).
     */
    private View switchRow(String name, String description, String key, boolean checked, String warning) {
        LinearLayout block = Ui.column(this, 0);
        block.setPadding(Ui.dp(this, 20), Ui.dp(this, 12), Ui.dp(this, 20), Ui.dp(this, 12));
        LinearLayout row = Ui.row(this, 12);
        row.setMinimumHeight(Ui.dp(this, 40));
        LinearLayout texts = Ui.column(this, 2);
        texts.addView(Ui.label(this, name, 16, R.color.text, Font.BODY));
        texts.addView(Ui.label(this, description, 13, R.color.muted, Font.BODY));
        row.addView(texts, Ui.weighted());
        Switch toggle = Ui.toggle(this, checked, name);
        toggle.setOnCheckedChangeListener((button, value) -> {
            prefs().edit().putBoolean(key, value).apply();
            render();
        });
        row.addView(toggle, Ui.wrap());
        block.addView(row, Ui.fill());
        if (warning != null) {
            // D-019 #1: red prompt when switched off; fixed light-red pill like the run-check states.
            TextView warn = Ui.pill(this, warning, R.color.danger, R.color.danger_soft, false);
            warn.setTypeface(Ui.typeface(Font.BODY));
            warn.setSingleLine(false);
            LinearLayout.LayoutParams params = Ui.wrap();
            params.topMargin = Ui.dp(this, 8);
            block.addView(warn, params);
        }
        return block;
    }

    // ---- 完整试响 (moved here from the parking page, PRD section 4) ----

    private View trialCard() {
        LinearLayout card = Ui.section(this, 12);
        card.setPadding(Ui.dp(this, 20), Ui.dp(this, 18), Ui.dp(this, 20), Ui.dp(this, 18));
        card.addView(Ui.outlinedButton(this, AlarmPolicy.trialLabel(maxVolume(), vibrate()), 56, 16, R.color.accent, 1.5f,
                R.color.accent, 17, Font.MEDIUM, R.drawable.ic_speaker, 22, this::confirmTrial),
                new LinearLayout.LayoutParams(-1, Ui.dp(this, 56)));
        card.addView(Ui.lineHeight(Ui.label(this, "按真实报警的方式响铃，可在报警页或通知栏停止，用来确认音量、振动和停止后恢复音量。",
                13, R.color.muted, Font.BODY), 1.6f));
        return card;
    }
    private void confirmTrial() {
        if (!ParkingTool.notificationsGranted(this)) {
            Toast.makeText(this, "请先在 beatnow 首页开启通知权限。", Toast.LENGTH_LONG).show();
            return;
        }
        // A trial would take over a real alarm that is still ringing or counting down (T-035 A).
        if (ParkingTool.incident(this) != Incident.State.NONE && !Store.prefs(this).getBoolean("test", false)) {
            Toast.makeText(this, "短信警报还没结束，请先在报警页关闭后再试响。", Toast.LENGTH_LONG).show();
            return;
        }
        stopPreview();
        boolean max = maxVolume();
        boolean vib = vibrate();
        new AlertDialog.Builder(this).setTitle(max ? "即将以最大闹钟音量试响" : "即将以当前闹钟音量试响")
                .setMessage("将持续响铃" + (vib ? "并振动" : "") + "，直到你手动停止。" + (max ? "停止后恢复原音量。" : "") + "请注意周围环境。")
                .setPositiveButton("开始试响", (d, w) -> {
                    Store.error(this, "");
                    if (AlarmService.launch(this, "本机试响", "这是一条模拟短信，用于确认响铃、振动和停止操作。", true))
                        startActivity(new Intent(this, AlarmActivity.class));
                }).setNegativeButton("取消", null).show();
    }
}
