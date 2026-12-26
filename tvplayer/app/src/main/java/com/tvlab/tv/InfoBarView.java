package com.tvlab.tv;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * TVLab 悬浮影院信息胶囊（Floating Carbon Glass Dock）：
 * 底部居中圆角悬浮卡片，彻底隔绝台标/字幕透底干扰，左侧无框台标，右侧三层精简信息与抹茶进度条。
 */
final class InfoBarView {
    private final Context ctx;
    private final LogoLoader logoLoader;
    private final SimpleDateFormat clock = new SimpleDateFormat("HH:mm", Locale.getDefault());

    final LinearLayout root;
    private final FrameLayout logoBox;
    private final ImageView logoImg;
    private final TextView logoMonogram;
    private final TextView chName;
    private final TextView chSub;
    private final TextView favStar;
    private final LinearLayout badgeRow;
    private final TextView resPill;
    private final TextView fpsPill;
    private final TextView codecPill;
    private final TextView linePill;

    private final View liveDot;
    private final TextView nowTitle;
    private final TextView nowTime;
    private final TextView nextTitle;
    private final FrameLayout progressTrack;
    private final View progressFill;

    private boolean showLogo = true;
    private boolean showProgress = true;

    InfoBarView(Context ctx, FrameLayout parent, LogoLoader logoLoader) {
        this.ctx = ctx;
        this.logoLoader = logoLoader;

        root = TvTheme.row(ctx);
        root.setGravity(Gravity.CENTER_VERTICAL);
        root.setPadding(dp(22), dp(16), dp(24), dp(16));
        root.setBackground(TvTheme.rounded(ctx, 0xEE141922, TvTheme.BORDER_STRONG, 18, 1));

        // 左侧：无框台标光学槽（仅在无图时显示低饱和首字占位）
        logoBox = new FrameLayout(ctx);
        logoImg = new ImageView(ctx);
        logoImg.setScaleType(ImageView.ScaleType.FIT_CENTER);
        logoBox.addView(logoImg, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        logoMonogram = TvTheme.text(ctx, "TV", 14, TvTheme.INK_SOFT);
        logoMonogram.setTypeface(TvTheme.BOLD);
        logoMonogram.setGravity(Gravity.CENTER);
        logoMonogram.setBackground(TvTheme.rounded(ctx, TvTheme.BG_CARD_HI, TvTheme.DIVIDER, 10, 1));
        logoBox.addView(logoMonogram, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        LinearLayout.LayoutParams logoLp = new LinearLayout.LayoutParams(dp(92), dp(54));
        logoLp.rightMargin = dp(22);
        root.addView(logoBox, logoLp);

        // 右侧主体列
        LinearLayout content = TvTheme.column(ctx);

        // 第 1 行：频道名 + 分组/线路副标 + 收藏星标 + 右对齐画质/编码胶囊
        LinearLayout topRow = TvTheme.row(ctx);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        chName = TvTheme.text(ctx, "", 22, TvTheme.INK);
        chName.setTypeface(TvTheme.BOLD);
        LinearLayout.LayoutParams nameLp = new LinearLayout.LayoutParams(-2, -2);
        nameLp.rightMargin = dp(10);
        topRow.addView(chName, nameLp);

        favStar = TvTheme.text(ctx, "★", 16, TvTheme.GOLD);
        LinearLayout.LayoutParams starLp = new LinearLayout.LayoutParams(-2, -2);
        starLp.rightMargin = dp(10);
        topRow.addView(favStar, starLp);

        chSub = TvTheme.text(ctx, "", 13, TvTheme.MUTED);
        topRow.addView(chSub, new LinearLayout.LayoutParams(0, -2, 1));

        badgeRow = TvTheme.row(ctx);
        badgeRow.setGravity(Gravity.CENTER_VERTICAL);
        resPill = addPill(badgeRow, TvTheme.BG_CARD_HI, TvTheme.ACCENT_STROKE, TvTheme.ACCENT_BRIGHT);
        fpsPill = addPill(badgeRow, TvTheme.BG_CARD_HI, TvTheme.DIVIDER, TvTheme.INK_SOFT);
        codecPill = addPill(badgeRow, 0x2AA78BFA, TvTheme.PURPLE, 0xFFE9D5FF);
        linePill = addPill(badgeRow, TvTheme.BG_ACTIVE, TvTheme.ACCENT_STROKE, TvTheme.ACCENT_BRIGHT);
        topRow.addView(badgeRow, new LinearLayout.LayoutParams(-2, -2));

        content.addView(topRow, new LinearLayout.LayoutParams(-1, -2));

        // 第 2 行：绿点 + 当前节目 + 时间段 + 下档节目
        LinearLayout nowRow = TvTheme.row(ctx);
        nowRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams nowRowLp = new LinearLayout.LayoutParams(-1, -2);
        nowRowLp.topMargin = dp(8);

        liveDot = new View(ctx);
        liveDot.setBackground(TvTheme.rounded(ctx, TvTheme.LIVE, Color.TRANSPARENT, 99, 0));
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(7), dp(7));
        dotLp.rightMargin = dp(8);
        nowRow.addView(liveDot, dotLp);

        nowTitle = TvTheme.text(ctx, "正在直播", 15, TvTheme.INK);
        nowTitle.setTypeface(TvTheme.MEDIUM);
        LinearLayout.LayoutParams ntLp = new LinearLayout.LayoutParams(0, -2, 1);
        ntLp.rightMargin = dp(14);
        nowRow.addView(nowTitle, ntLp);

        nowTime = TvTheme.text(ctx, "", 12.5f, TvTheme.INK_SOFT);
        nowTime.setFontFeatureSettings("tnum");
        LinearLayout.LayoutParams tmLp = new LinearLayout.LayoutParams(-2, -2);
        tmLp.rightMargin = dp(14);
        nowRow.addView(nowTime, tmLp);

        nextTitle = TvTheme.text(ctx, "", 12.5f, TvTheme.MUTED);
        nextTitle.setMaxWidth(dp(260));
        nowRow.addView(nextTitle, new LinearLayout.LayoutParams(-2, -2));

        content.addView(nowRow, nowRowLp);

        // 第 3 行：克制细长的抹茶进度条
        progressTrack = new FrameLayout(ctx);
        progressTrack.setBackground(TvTheme.rounded(ctx, 0x26FFFFFF, Color.TRANSPARENT, 99, 0));
        progressFill = new View(ctx);
        progressFill.setBackground(TvTheme.gradient(
            GradientDrawable.Orientation.LEFT_RIGHT,
            new int[]{TvTheme.ACCENT_DEEP, TvTheme.ACCENT_BRIGHT},
            99, ctx));
        progressTrack.addView(progressFill, new FrameLayout.LayoutParams(0, -1));
        LinearLayout.LayoutParams trackLp = new LinearLayout.LayoutParams(-1, dp(3));
        trackLp.topMargin = dp(10);
        content.addView(progressTrack, trackLp);

        root.addView(content, new LinearLayout.LayoutParams(0, -2, 1));

        FrameLayout.LayoutParams rootLp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        rootLp.leftMargin = dp(36);
        rootLp.rightMargin = dp(36);
        rootLp.bottomMargin = dp(24);
        parent.addView(root, rootLp);
        root.setVisibility(View.GONE);
    }

    void setDisplayPolicy(boolean showLogo, boolean showProgress) {
        this.showLogo = showLogo;
        this.showProgress = showProgress;
    }

    private TextView addPill(LinearLayout parent, int bg, int stroke, int textColor) {
        TextView tv = TvTheme.pill(ctx, "", bg, stroke, textColor);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.leftMargin = dp(6);
        tv.setVisibility(View.GONE);
        parent.addView(tv, lp);
        return tv;
    }

    void bind(Playlist playlist, Playlist.Channel ch, Playlist.Line line, boolean isFav,
              String res, String fps, String codec) {
        if (ch == null) return;
        chName.setText(ch.name);
        favStar.setVisibility(isFav ? View.VISIBLE : View.GONE);

        String lineLabel = (line != null && !line.label.isEmpty()) ? line.label : "";
        String subText = ch.group + (lineLabel.isEmpty() ? "" : " · " + lineLabel);
        chSub.setText(subText);

        logoBox.setVisibility(showLogo ? View.VISIBLE : View.GONE);
        if (showLogo) {
            logoMonogram.setText(monogram(ch.name));
            if (ch.logo != null && !ch.logo.isEmpty()) {
                logoLoader.bind(logoImg, ch, View.GONE, () ->
                    logoMonogram.setVisibility(logoImg.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE));
                logoMonogram.setVisibility(logoImg.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
            } else {
                logoImg.setVisibility(View.GONE);
                logoMonogram.setVisibility(View.VISIBLE);
            }
        }

        updateMeta(res, fps, codec);

        if (ch.lines.size() > 1) {
            int idx = Math.max(0, ch.lines.indexOf(line));
            linePill.setText("线路 " + (idx + 1) + "/" + ch.lines.size());
            linePill.setVisibility(View.VISIBLE);
        } else {
            linePill.setVisibility(View.GONE);
        }

        Playlist.Programme current = playlist == null ? null : playlist.programme(ch, false);
        Playlist.Programme next = playlist == null ? null : playlist.programme(ch, true);
        if (current != null) {
            nowTitle.setText(current.title);
            nowTime.setText(clock.format(new Date(current.start)) + " – " + clock.format(new Date(current.end)));
            nowTime.setVisibility(View.VISIBLE);
            if (showProgress) {
                float progress = current.progress(System.currentTimeMillis());
                progressTrack.setVisibility(View.VISIBLE);
                progressTrack.post(() -> {
                    int w = progressTrack.getWidth();
                    if (w > 0) {
                        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) progressFill.getLayoutParams();
                        lp.width = Math.max(dp(4), Math.round(w * progress));
                        progressFill.setLayoutParams(lp);
                    }
                });
            } else {
                progressTrack.setVisibility(View.GONE);
            }
        } else {
            nowTitle.setText("正在直播");
            nowTime.setVisibility(View.GONE);
            progressTrack.setVisibility(View.GONE);
        }

        if (next != null) {
            nextTitle.setText("下档 " + clock.format(new Date(next.start)) + " " + next.title);
            nextTitle.setVisibility(View.VISIBLE);
        } else {
            nextTitle.setVisibility(View.GONE);
        }
    }

    void updateMeta(String res, String fps, String codec) {
        if (res != null && !res.isEmpty()) {
            resPill.setText(res);
            boolean is4k = res.contains("4K");
            resPill.setTextColor(is4k ? TvTheme.GOLD : TvTheme.ACCENT_BRIGHT);
            resPill.setBackground(TvTheme.rounded(ctx, is4k ? 0x2AFBBF24 : TvTheme.BG_ACTIVE,
                is4k ? TvTheme.GOLD : TvTheme.ACCENT_STROKE, 999, 1));
            resPill.setVisibility(View.VISIBLE);
        } else {
            resPill.setVisibility(View.GONE);
        }
        setPill(fpsPill, fps);
        setPill(codecPill, codec);
    }

    private void setPill(TextView tv, String val) {
        if (val != null && !val.isEmpty()) {
            tv.setText(val);
            tv.setVisibility(View.VISIBLE);
        } else {
            tv.setVisibility(View.GONE);
        }
    }

    private static String monogram(String name) {
        if (name == null || name.trim().isEmpty()) return "TV";
        String s = name.trim();
        return s.length() <= 3 ? s : s.substring(0, 2);
    }

    void show() {
        TvTheme.fadeIn(root);
    }

    void hide() {
        TvTheme.fadeOut(root);
    }

    boolean isVisible() {
        return root.getVisibility() == View.VISIBLE;
    }

    private int dp(int n) {
        return TvTheme.dp(ctx, n);
    }
}
