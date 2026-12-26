package com.tvlab.tv;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/**
 * 屏幕右上角悬浮碳黑时钟胶囊：支持 0=隐藏 / 1=跟随信息栏 / 2=常驻显示；
 * 当频道抽屉、控制面板或配对界面打开时自动退让隐藏，避免视觉重叠。
 */
final class TimeOverlayView {
    static final int MODE_HIDDEN = 0;
    static final int MODE_WITH_INFO = 1;
    static final int MODE_ALWAYS = 2;

    private static final String[] WEEKDAYS = {"", "周日", "周一", "周二", "周三", "周四", "周五", "周六"};

    final LinearLayout root;
    private final TextView tvDate;
    private final TextView tvTime;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final SimpleDateFormat timeFmt = new SimpleDateFormat("HH:mm", Locale.ROOT);
    private final SimpleDateFormat dateFmt = new SimpleDateFormat("MM/dd", Locale.ROOT);

    private int mode = MODE_WITH_INFO;
    private boolean infoVisible;
    private boolean suppressed;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            refresh();
            handler.postDelayed(this, 1000L);
        }
    };

    TimeOverlayView(Context ctx, FrameLayout parent) {
        root = TvTheme.column(ctx);
        root.setGravity(Gravity.END);
        root.setPadding(TvTheme.dp(ctx, 14), TvTheme.dp(ctx, 7), TvTheme.dp(ctx, 14), TvTheme.dp(ctx, 7));
        root.setBackground(TvTheme.rounded(ctx, 0xB8141922, TvTheme.BORDER_STRONG, 12, 1));

        tvDate = TvTheme.text(ctx, "", 11.5f, TvTheme.INK_SOFT);
        tvDate.setFontFeatureSettings("tnum");
        tvTime = TvTheme.text(ctx, "", 24, TvTheme.INK);
        tvTime.setTypeface(TvTheme.BOLD);
        tvTime.setFontFeatureSettings("tnum");

        root.addView(tvDate);
        root.addView(tvTime);

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.RIGHT);
        lp.topMargin = TvTheme.dp(ctx, 20);
        lp.rightMargin = TvTheme.dp(ctx, 28);
        parent.addView(root, lp);
        root.setVisibility(View.GONE);
    }

    void setMode(int mode) {
        this.mode = mode;
        refresh();
    }

    void setInfoVisible(boolean visible) {
        this.infoVisible = visible;
        refresh();
    }

    void setSuppressed(boolean suppressed) {
        this.suppressed = suppressed;
        refresh();
    }

    void start() {
        handler.removeCallbacks(tick);
        handler.post(tick);
    }

    void stop() {
        handler.removeCallbacks(tick);
    }

    private void refresh() {
        boolean show = !suppressed && (mode == MODE_ALWAYS || (mode == MODE_WITH_INFO && infoVisible));
        if (!show) {
            root.setVisibility(View.GONE);
            return;
        }
        Date now = new Date();
        Calendar cal = Calendar.getInstance();
        cal.setTime(now);
        int dow = cal.get(Calendar.DAY_OF_WEEK);
        String wd = (dow >= 1 && dow <= 7) ? WEEKDAYS[dow] : "";
        tvDate.setText(dateFmt.format(now) + " " + wd);
        tvTime.setText(timeFmt.format(now));
        root.setVisibility(View.VISIBLE);
    }

    static String modeLabel(int mode) {
        switch (mode) {
            case MODE_ALWAYS: return "常驻显示";
            case MODE_WITH_INFO: return "随信息栏";
            default: return "关闭";
        }
    }
}
