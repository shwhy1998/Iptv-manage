package com.tvlab.tv;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * TVLab TV 大屏视觉系统（与管理台一致的哑光碳灰黑 + 宇治抹茶绿设计语言，适配 5 键遥控器）。
 */
final class TvTheme {
    // 核心碳灰黑 + 抹茶绿色板（与 TVLab Web 管理台统一）
    static final int BG_CANVAS = 0xFF111214;      // 纯净哑光碳黑
    static final int BG_GLASS = 0xF0111214;       // 主抽屉/面板碳黑半透明底
    static final int BG_RAIL = 0xF60C0D0F;        // 左侧分组栏更深底色
    static final int BG_CARD = 0xEB181A1D;        // 卡片/徽章底色
    static final int BG_CARD_HI = 0xF222262B;     // 选中/抬升卡片底色
    static final int BG_FOCUS = 0x2B7CC568;       // 焦点抹茶绿柔光底
    static final int BG_ACTIVE = 0x247CC568;      // 正在播放抹茶绿底

    static final int INK = 0xFFF2F3F2;            // 主文字（柔和暖白）
    static final int INK_SOFT = 0xFFB8BEB9;       // 次级文字
    static final int MUTED = 0xFF7E8480;          // 弱化文字/已播节目
    static final int DIVIDER = 0x1AFFFFFF;        // 细微分割线
    static final int BORDER_STRONG = 0x26FFFFFF;  // 控件描边

    static final int ACCENT = 0xFF7CC568;         // 主色调：宇治抹茶绿
    static final int ACCENT_BRIGHT = 0xFF9AE088;  // 亮抹茶文字/高光
    static final int ACCENT_DEEP = 0xFF5DA44B;    // 深抹茶渐变底
    static final int ACCENT_STROKE = 0x597CC568;  // 抹茶柔光边框
    static final int LIVE = 0xFF7CC568;           // 正在播出绿点
    static final int GOLD = 0xFFD9A657;           // 收藏与 4K 超高清暖金
    static final int PURPLE = 0xFF9B8AC4;         // HDR / HEVC 徽章紫
    static final int WARN = 0xFFE5737D;           // 警告/错误珊瑚红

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
            new int[]{0x2E7CC568, 0x165DA44B});
        d.setCornerRadius(dp(ctx, radiusDp));
        d.setStroke(Math.max(1, dp(ctx, 1)), ACCENT_STROKE);
        return d;
    }

    static StateListDrawable focusableRow(Context ctx, int radiusDp) {
        StateListDrawable bg = new StateListDrawable();
        bg.addState(new int[]{android.R.attr.state_focused}, focusPill(ctx, radiusDp));
        bg.addState(new int[]{android.R.attr.state_selected}, rounded(ctx, BG_CARD_HI, 0x407CC568, radiusDp, 1));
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
