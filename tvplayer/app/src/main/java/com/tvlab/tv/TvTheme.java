package com.tvlab.tv;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * TVLab TV 大屏视觉系统（与管理台一致的冷碳黑 + 青绿设计语言，适配 5 键遥控器）。
 */
final class TvTheme {
    // 核心冷碳黑 + 青绿色板（与 TVLab Web 管理台深色模式统一）
    static final int BG_CANVAS = 0xFF0F131A;      // 深冷碳黑画布
    static final int BG_GLASS = 0xF2141922;       // 主抽屉/面板冷碳玻璃底
    static final int BG_RAIL = 0xF60C1017;        // 左侧分组栏更深底色
    static final int BG_CARD = 0xF0171D27;        // 卡片/徽章底色
    static final int BG_CARD_HI = 0xF51D2431;     // 选中/抬升卡片底色
    static final int BG_CARD_SOLID = 0xFF171D27;  // 不透明卡片底色
    static final int BG_KEY = 0xFF1D2431;         // 遥控器按键底色
    static final int BG_FOCUS = 0x242DD4BF;       // 焦点青绿柔光底
    static final int BG_ACTIVE = 0x1C2DD4BF;      // 正在播放/高亮青绿底

    static final int INK = 0xFFEEF2F7;            // 主文字（柔和冷白）
    static final int INK_SOFT = 0xFFB4BFCF;       // 次级文字
    static final int MUTED = 0xFF7F8CA0;          // 弱化文字/辅助说明
    static final int MUTED_DIM = 0xFF5A6578;      // 已播节目等低对比文字
    static final int DIVIDER = 0x1FCBD5E1;        // 细微分割线
    static final int BORDER_STRONG = 0x33CBD5E1;  // 控件描边

    static final int ACCENT = 0xFF2DD4BF;         // 主色调：亮青绿
    static final int ACCENT_BRIGHT = 0xFF5EEAD4;  // 高亮青绿文字/光晕
    static final int ACCENT_DEEP = 0xFF0E7C7B;    // 深青绿渐变底
    static final int ACCENT_STROKE = 0x592DD4BF;  // 青绿柔光边框
    static final int LIVE = 0xFF4ADE80;           // 正在播出状态绿点
    static final int GOLD = 0xFFFBBF24;           // 收藏与 4K 超高清暖金
    static final int PURPLE = 0xFFA78BFA;         // HDR / HEVC 徽章紫
    static final int WARN = 0xFFF87171;           // 警告/错误珊瑚红

    static final Typeface REGULAR = Typeface.create("sans-serif", Typeface.NORMAL);
    static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    static final Typeface BOLD = Typeface.create("sans-serif", Typeface.BOLD);

    enum AspectMode {
        FIT("fit", "原始比例"),
        FILL("fill", "铺满全屏"),
        RATIO_16_9("16_9", "16:9"),
        RATIO_4_3("4_3", "4:3");

        final String key;
        final String label;

        AspectMode(String key, String label) {
            this.key = key;
            this.label = label;
        }

        AspectMode next() {
            AspectMode[] all = values();
            return all[(ordinal() + 1) % all.length];
        }

        static AspectMode fromKey(String key) {
            if (key == null) return FIT;
            if ("16:9".equals(key)) return RATIO_16_9;
            if ("4:3".equals(key)) return RATIO_4_3;
            for (AspectMode m : values()) {
                if (m.key.equals(key)) return m;
            }
            return FIT;
        }
    }

    private TvTheme() {
    }

    static int dp(Context ctx, int value) {
        return Math.round(value * ctx.getResources().getDisplayMetrics().density);
    }

    static LinearLayout column(Context ctx) {
        LinearLayout view = new LinearLayout(ctx);
        view.setOrientation(LinearLayout.VERTICAL);
        return view;
    }

    static LinearLayout row(Context ctx) {
        LinearLayout view = new LinearLayout(ctx);
        view.setOrientation(LinearLayout.HORIZONTAL);
        return view;
    }

    static TextView text(Context ctx, CharSequence value, float sizeSp, int color) {
        TextView tv = new TextView(ctx);
        tv.setText(value);
        tv.setTextSize(sizeSp);
        tv.setTextColor(color);
        tv.setTypeface(REGULAR);
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        return tv;
    }

    static TextView cinemaText(Context ctx, CharSequence value, float sizeSp, int color) {
        TextView tv = text(ctx, value, sizeSp, color);
        tv.setShadowLayer(dp(ctx, 4), 0, dp(ctx, 1), 0xCC000000);
        return tv;
    }

    static TextView pill(Context ctx, String label, int bgColor, int strokeColor, int textColor) {
        TextView tv = text(ctx, label, 12, textColor);
        tv.setTypeface(MEDIUM);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(ctx, 9), dp(ctx, 3), dp(ctx, 9), dp(ctx, 3));
        tv.setBackground(rounded(ctx, bgColor, strokeColor, 999, 1));
        return tv;
    }

    static GradientDrawable rounded(Context ctx, int fill, int stroke, int radiusDp, int strokeDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(ctx, radiusDp));
        if (stroke != Color.TRANSPARENT && strokeDp > 0) {
            d.setStroke(dp(ctx, strokeDp), stroke);
        }
        return d;
    }

    static GradientDrawable gradient(GradientDrawable.Orientation orientation, int[] colors, int radiusDp, Context ctx) {
        GradientDrawable d = new GradientDrawable(orientation, colors);
        if (radiusDp > 0) d.setCornerRadius(dp(ctx, radiusDp));
        return d;
    }

    static GradientDrawable focusPill(Context ctx, int radiusDp) {
        GradientDrawable d = new GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT,
            new int[]{0x2E2DD4BF, 0x140E7C7B});
        d.setCornerRadius(dp(ctx, radiusDp));
        d.setStroke(Math.max(1, dp(ctx, 1)), ACCENT_STROKE);
        return d;
    }

    static Drawable focusRowPill(Context ctx, int radiusDp) {
        GradientDrawable base = focusPill(ctx, radiusDp);
        GradientDrawable rail = rounded(ctx, ACCENT, Color.TRANSPARENT, 99, 0);
        LayerDrawable layer = new LayerDrawable(new Drawable[]{base, rail});
        layer.setLayerGravity(1, Gravity.LEFT | Gravity.FILL_VERTICAL);
        layer.setLayerWidth(1, Math.max(2, dp(ctx, 3)));
        layer.setLayerInset(1, dp(ctx, 3), dp(ctx, 6), 0, dp(ctx, 6));
        return layer;
    }

    static StateListDrawable focusableRow(Context ctx, int radiusDp) {
        StateListDrawable bg = new StateListDrawable();
        bg.addState(new int[]{android.R.attr.state_focused}, focusPill(ctx, radiusDp));
        bg.addState(new int[]{android.R.attr.state_selected}, rounded(ctx, BG_CARD_HI, 0x452DD4BF, radiusDp, 1));
        bg.addState(new int[0], rounded(ctx, Color.TRANSPARENT, Color.TRANSPARENT, radiusDp, 0));
        return bg;
    }

    static void addDivider(Context ctx, LinearLayout parent, int marginH) {
        View line = new View(ctx);
        line.setBackgroundColor(DIVIDER);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Math.max(1, dp(ctx, 1)));
        lp.leftMargin = dp(ctx, marginH);
        lp.rightMargin = dp(ctx, marginH);
        parent.addView(line, lp);
    }

    static void fadeIn(View view) {
        if (view.getVisibility() == View.VISIBLE && view.getAlpha() >= 0.99f) return;
        view.animate().cancel();
        view.setAlpha(0f);
        view.setVisibility(View.VISIBLE);
        view.animate().alpha(1f).setDuration(180).start();
    }

    static void fadeOut(View view) {
        if (view.getVisibility() != View.VISIBLE) return;
        view.animate().cancel();
        view.animate().alpha(0f).setDuration(150).withEndAction(() -> {
            view.setVisibility(View.GONE);
            view.setAlpha(1f);
        }).start();
    }
}
