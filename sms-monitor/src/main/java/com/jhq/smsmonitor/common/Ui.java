package com.jhq.smsmonitor.common;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import com.jhq.smsmonitor.R;

/** Shared paper-journal UI kit. Sizes follow docs/ui-design/source (CSS px = dp, font px = sp). */
public final class Ui {
    private Ui() {}

    /** Font roles used by the design: sans 400/500/700, serif 500/700 for titles. */
    public enum Font { BODY, MEDIUM, BOLD, TITLE, TITLE_BOLD }

    public static int dp(Context c, float value) { return Math.round(value * c.getResources().getDisplayMetrics().density); }
    public static int color(Context c, int resource) { return c.getColor(resource); }

    public static Typeface typeface(Font font) {
        boolean serif = font == Font.TITLE || font == Font.TITLE_BOLD;
        int weight = font == Font.BODY ? 400 : font == Font.MEDIUM || font == Font.TITLE ? 500 : 700;
        Typeface base = serif ? Typeface.SERIF : Typeface.SANS_SERIF;
        if (Build.VERSION.SDK_INT >= 28) return Typeface.create(base, weight, false);
        return Typeface.create(base, weight >= 600 ? Typeface.BOLD : Typeface.NORMAL);
    }

    // ---- Page scaffolding ----

    /** Scrolling page with the given background; content has no padding (pages add their own). */
    public static LinearLayout page(Activity a, int backgroundRes) {
        return page(a, backgroundRes, false);
    }

    public static LinearLayout page(Activity a, int backgroundRes, boolean resizeForKeyboard) {
        // Pages redraw by replacing the content view; keep the reader's scroll position.
        android.view.ViewGroup root = a.findViewById(android.R.id.content);
        int keepScrollY = root != null && root.getChildCount() > 0 && root.getChildAt(0) instanceof ScrollView
                ? root.getChildAt(0).getScrollY() : 0;
        ScrollView scroll = new ScrollView(a);
        if (keepScrollY > 0) scroll.post(() -> scroll.scrollTo(0, keepScrollY));
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        scroll.setBackgroundColor(color(a, backgroundRes));
        if (Build.VERSION.SDK_INT >= 30) {
            a.getWindow().setDecorFitsSystemWindows(false);
            scroll.setOnApplyWindowInsetsListener((view, insets) -> {
                int types = WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout();
                if (resizeForKeyboard) types |= WindowInsets.Type.ime();
                android.graphics.Insets bars = insets.getInsets(types);
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
                return insets;
            });
        }
        LinearLayout content = column(a, 0);
        scroll.addView(content, new ScrollView.LayoutParams(-1, -2));
        a.setContentView(scroll);
        return content;
    }

    /** Colors the system bars; light icons on dark/red backgrounds. */
    @SuppressWarnings("deprecation")
    public static void systemBars(Activity a, int colorRes, boolean darkIcons) {
        Window w = a.getWindow();
        w.setStatusBarColor(color(a, colorRes));
        w.setNavigationBarColor(color(a, colorRes));
        if (Build.VERSION.SDK_INT >= 30) {
            // T-035 B: Window.getInsetsController() throws on HyperOS when called before the decor view exists
            // (AlarmActivity renders in onCreate). getDecorView() creates it first.
            WindowInsetsController controller = w.getDecorView().getWindowInsetsController();
            if (controller != null) {
                int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                controller.setSystemBarsAppearance(darkIcons ? mask : 0, mask);
            }
        } else {
            View decor = w.getDecorView();
            int flags = decor.getSystemUiVisibility() & ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            if (Build.VERSION.SDK_INT >= 27) flags &= ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            if (darkIcons) {
                flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                if (Build.VERSION.SDK_INT >= 27) flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            }
            decor.setSystemUiVisibility(flags);
        }
    }

    /** 64dp top bar: optional back button, serif title (22sp/500), optional right action. */
    public static LinearLayout header(Activity a, LinearLayout parent, String title, Runnable back,
                                      int actionIcon, String actionDescription, Runnable action) {
        LinearLayout bar = row(a, 4);
        bar.setMinimumHeight(dp(a, 64));
        bar.setPadding(dp(a, back == null ? 20 : 4), 0, dp(a, 4), 0);
        if (back != null) bar.addView(iconButton(a, R.drawable.ic_back, "返回", R.color.text, back));
        TextView name = label(a, title, 22, R.color.text, Font.TITLE);
        if (Build.VERSION.SDK_INT >= 28) name.setAccessibilityHeading(true);
        bar.addView(name, weighted());
        if (action != null) bar.addView(iconButton(a, actionIcon, actionDescription, R.color.text, action));
        parent.addView(bar, new LinearLayout.LayoutParams(-1, dp(a, 64)));
        return bar;
    }

    // ---- Layout helpers ----

    public static LinearLayout column(Context c, int gapDp) {
        LinearLayout view = new LinearLayout(c);
        view.setOrientation(LinearLayout.VERTICAL);
        if (gapDp > 0) view.setDividerDrawable(gapDrawable(c, gapDp));
        if (gapDp > 0) view.setShowDividers(LinearLayout.SHOW_DIVIDER_MIDDLE);
        return view;
    }
    public static LinearLayout row(Context c, int gapDp) {
        LinearLayout view = new LinearLayout(c);
        view.setOrientation(LinearLayout.HORIZONTAL);
        view.setGravity(Gravity.CENTER_VERTICAL);
        if (gapDp > 0) view.setDividerDrawable(gapDrawable(c, gapDp));
        if (gapDp > 0) view.setShowDividers(LinearLayout.SHOW_DIVIDER_MIDDLE);
        return view;
    }
    private static Drawable gapDrawable(Context c, int gapDp) {
        GradientDrawable gap = new GradientDrawable();
        gap.setColor(0);
        gap.setSize(dp(c, gapDp), dp(c, gapDp));
        return gap;
    }
    public static LinearLayout.LayoutParams weighted() { return new LinearLayout.LayoutParams(0, -2, 1f); }
    public static LinearLayout.LayoutParams fill() { return new LinearLayout.LayoutParams(-1, -2); }
    public static LinearLayout.LayoutParams wrap() { return new LinearLayout.LayoutParams(-2, -2); }

    public static GradientDrawable rounded(int fill, float radiusPx, int stroke, int strokeWidthPx) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(fill);
        bg.setCornerRadius(radiusPx);
        if (strokeWidthPx > 0) bg.setStroke(strokeWidthPx, stroke);
        return bg;
    }

    /** Paper card: surface fill, 1dp line border, 14dp radius, 20dp padding. */
    public static LinearLayout section(Context c, int gapDp) {
        LinearLayout card = column(c, gapDp);
        card.setBackground(rounded(color(c, R.color.surface), dp(c, 14), color(c, R.color.line), Math.max(1, dp(c, 1))));
        card.setPadding(dp(c, 20), dp(c, 20), dp(c, 20), dp(c, 20));
        card.setElevation(dp(c, 1) / 2f);
        if (Build.VERSION.SDK_INT >= 28) {
            // Design: box-shadow rgba(42,38,30,0.06), a warm shadow instead of the default black one.
            card.setOutlineSpotShadowColor(color(c, R.color.shadow));
            card.setOutlineAmbientShadowColor(color(c, R.color.shadow));
        }
        return card;
    }

    /** Makes a view clickable with a ripple clipped to the given corner radius. */
    public static void clickable(View v, float radiusPx, Runnable action) {
        GradientDrawable mask = rounded(0xFFFFFFFF, radiusPx, 0, 0);
        v.setForeground(new RippleDrawable(ColorStateList.valueOf(color(v.getContext(), R.color.ripple)), null, mask));
        v.setClickable(true);
        v.setFocusable(true);
        v.setOnClickListener(x -> action.run());
    }
    /** Announces a custom view as a button to accessibility services. */
    public static void announceAsButton(View v) {
        v.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName(Button.class.getName());
            }
        });
    }

    // ---- Text ----

    public static TextView label(Context c, CharSequence text, float sp, int colorRes, Font font) {
        TextView view = new TextView(c);
        view.setText(text);
        view.setTextSize(sp);
        view.setTextColor(color(c, colorRes));
        view.setTypeface(typeface(font));
        view.setIncludeFontPadding(true);
        return view;
    }
    /** Sets CSS-like line height (multiple of the text size). */
    public static TextView lineHeight(TextView view, float multiple) {
        view.setLineSpacing(0, multiple);
        return view;
    }
    /** Tabular (fixed-width) digits, as the design's font-variant-numeric: tabular-nums. */
    public static TextView tabular(TextView view) {
        view.setFontFeatureSettings("tnum");
        return view;
    }

    /** Rounded pill label (13sp/500, 4dp x 10dp padding), optional leading dot. */
    public static TextView pill(Context c, String text, int fgRes, int bgRes, boolean dot) {
        TextView view = label(c, text, 13, fgRes, Font.MEDIUM);
        view.setSingleLine(true);
        view.setEllipsize(TextUtils.TruncateAt.END);
        view.setGravity(Gravity.CENTER_VERTICAL);
        view.setPadding(dp(c, 10), dp(c, 4), dp(c, 10), dp(c, 4));
        view.setBackground(rounded(color(c, bgRes), dp(c, 999), 0, 0));
        if (dot) {
            GradientDrawable d = new GradientDrawable();
            d.setShape(GradientDrawable.OVAL);
            d.setColor(color(c, fgRes));
            d.setSize(dp(c, 8), dp(c, 8));
            view.setCompoundDrawablesRelativeWithIntrinsicBounds(d, null, null, null);
            view.setCompoundDrawablePadding(dp(c, 6));
        }
        return view;
    }

    // ---- Icons ----

    public static ImageView icon(Context c, int iconRes, int sizeDp, int colorRes) {
        ImageView view = new ImageView(c);
        view.setImageResource(iconRes);
        view.setImageTintList(ColorStateList.valueOf(color(c, colorRes)));
        view.setLayoutParams(new LinearLayout.LayoutParams(dp(c, sizeDp), dp(c, sizeDp)));
        view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return view;
    }
    /** Rounded square holding a 24dp icon (44dp/14dp radius on home cards). */
    public static FrameLayout iconTile(Context c, int iconRes, int sizeDp, int radiusDp, int iconSizeDp, int bgRes, int iconColorRes) {
        FrameLayout tile = new FrameLayout(c);
        tile.setBackground(rounded(color(c, bgRes), dp(c, radiusDp), 0, 0));
        ImageView image = icon(c, iconRes, iconSizeDp, iconColorRes);
        tile.addView(image, new FrameLayout.LayoutParams(dp(c, iconSizeDp), dp(c, iconSizeDp), Gravity.CENTER));
        tile.setLayoutParams(new LinearLayout.LayoutParams(dp(c, sizeDp), dp(c, sizeDp)));
        tile.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return tile;
    }
    /** 48dp round touch target with a 24dp icon. */
    public static FrameLayout iconButton(Context c, int iconRes, String description, int colorRes, Runnable action) {
        FrameLayout button = new FrameLayout(c);
        button.addView(icon(c, iconRes, 24, colorRes), new FrameLayout.LayoutParams(dp(c, 24), dp(c, 24), Gravity.CENTER));
        button.setContentDescription(description);
        clickable(button, dp(c, 24), action);
        announceAsButton(button);
        button.setLayoutParams(new LinearLayout.LayoutParams(dp(c, 48), dp(c, 48)));
        return button;
    }

    // ---- Controls ----

    /** Filled button drawn exactly as the design (height, radius, colors, optional leading icon). */
    public static LinearLayout filledButton(Context c, String text, int heightDp, int radiusDp, int bgRes, int fgRes,
                                            float textSp, Font font, int iconRes, int iconSizeDp, Runnable action) {
        LinearLayout button = row(c, iconRes != 0 ? (iconSizeDp >= 26 ? 10 : 8) : 0);
        button.setGravity(Gravity.CENTER);
        button.setMinimumHeight(dp(c, heightDp));
        button.setPadding(dp(c, 14), 0, dp(c, 14), 0);
        button.setBackground(rounded(color(c, bgRes), dp(c, radiusDp), 0, 0));
        if (iconRes != 0) button.addView(icon(c, iconRes, iconSizeDp, fgRes));
        TextView label = label(c, text, textSp, fgRes, font);
        label.setGravity(Gravity.CENTER);
        button.addView(label, wrap());
        button.setContentDescription(text);
        clickable(button, dp(c, radiusDp), action);
        announceAsButton(button);
        return button;
    }

    /** Outlined button (e.g. 完整试响, 测试连接): surface fill with a colored border. */
    public static LinearLayout outlinedButton(Context c, String text, int heightDp, int radiusDp, int borderRes, float borderDp,
                                              int fgRes, float textSp, Font font, int iconRes, int iconSizeDp, Runnable action) {
        LinearLayout button = filledButton(c, text, heightDp, radiusDp, R.color.surface, fgRes, textSp, font, iconRes, iconSizeDp, action);
        button.setBackground(rounded(color(c, R.color.surface), dp(c, radiusDp), color(c, borderRes), Math.max(1, dp(c, borderDp))));
        return button;
    }

    /** Switch drawn as the design: 56x32 track, 24dp thumb inset 4dp. */
    public static Switch toggle(Context c, boolean checked, String description) {
        Switch s = new Switch(c);
        s.setText(null);
        s.setShowText(false);
        s.setContentDescription(description);
        GradientDrawable track = rounded(0xFFFFFFFF, dp(c, 16), 0, 0);
        track.setSize(dp(c, 56), dp(c, 32));
        s.setTrackDrawable(track);
        s.setTrackTintList(new ColorStateList(new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{color(c, R.color.accent), color(c, R.color.switch_off)}));
        GradientDrawable knob = new GradientDrawable();
        knob.setShape(GradientDrawable.OVAL);
        knob.setColor(0xFFFFFFFF);
        knob.setSize(dp(c, 24), dp(c, 24));
        LayerDrawable thumb = new LayerDrawable(new Drawable[]{knob});
        int inset = dp(c, 4);
        thumb.setLayerInset(0, inset, inset, inset, inset);
        s.setThumbDrawable(thumb);
        s.setThumbTintList(ColorStateList.valueOf(color(c, R.color.switch_thumb)));
        s.setSwitchMinWidth(dp(c, 56));
        s.setBackground(new ColorDrawable(0));
        s.setChecked(checked);
        return s;
    }

    // ---- Legacy helpers kept for screens not yet redrawn ----

    public static LinearLayout screen(Activity a) {
        LinearLayout content = page(a, R.color.background);
        content.setPadding(dp(a, 24), dp(a, 24), dp(a, 24), dp(a, 32));
        return content;
    }
    public static TextView text(Activity a, LinearLayout parent, String text, int size, int color, boolean bold) {
        TextView view = label(a, text, size, color, bold ? Font.BOLD : Font.BODY);
        view.setLineSpacing(dp(a, 3), 1.05f);
        parent.addView(view, fill());
        return view;
    }
    public static void gap(Activity a, LinearLayout parent, int size) {
        View view = new View(a);
        parent.addView(view, new LinearLayout.LayoutParams(1, dp(a, size)));
        view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    }
    public static LinearLayout card(Activity a, LinearLayout parent, int color) {
        LinearLayout view = column(a, 0);
        view.setPadding(dp(a, 20), dp(a, 20), dp(a, 20), dp(a, 20));
        view.setBackground(rounded(color(a, color), dp(a, 14), color(a, R.color.line), Math.max(1, dp(a, 1))));
        parent.addView(view, fill());
        return view;
    }
    public static Button button(Activity a, LinearLayout parent, String text, boolean primary, Runnable action) {
        return button(a, parent, text, primary ? R.color.accent : R.color.surface,
                primary ? R.color.on_accent : R.color.text, action);
    }
    /** Light button for use on a red alarm/error surface: light fill, red text, same in both themes. */
    public static Button dangerButton(Activity a, LinearLayout parent, String text, Runnable action) {
        return button(a, parent, text, R.color.on_danger, R.color.danger, action);
    }
    private static Button button(Activity a, LinearLayout parent, String text, int background, int foreground, Runnable action) {
        Button b = new Button(a);
        b.setText(text);
        b.setTextSize(16);
        b.setAllCaps(false);
        b.setGravity(Gravity.CENTER);
        b.setMinHeight(dp(a, 56));
        b.setPadding(dp(a, 12), dp(a, 12), dp(a, 12), dp(a, 12));
        b.setTextColor(color(a, foreground));
        b.setBackgroundTintList(ColorStateList.valueOf(color(a, background)));
        LinearLayout.LayoutParams params = fill();
        params.topMargin = dp(a, 8);
        parent.addView(b, params);
        b.setOnClickListener(v -> action.run());
        return b;
    }
}
