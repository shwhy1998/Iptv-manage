package com.tvlab.tv;

import android.content.Context;
import android.graphics.Color;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

/**
 * TVLab 右侧悬浮碳黑玻璃快捷控制面板（20dp 四周呼吸留白，一屏完整展示无截断）：
 * 聚焦高频电视操作（切线 / 收藏 / 比例 / 解码 / 时钟 / 自启 / 同步 / 配对 / 内网升级），
 * 独立 M3U 与网页配源收纳进配对界面的手动入口，避免日常菜单拥挤。
 */
final class ControlPanelView {
    interface Listener {
        void onSelectLine(Playlist.Line line);
        void onCycleAspect();
        void onToggleFavorite();
        void onToggleSoftwareFallback();
        void onCycleRefreshInterval();
        void onToggleRefreshOnLaunch();
        void onToggleBootAutoStart();
        void onCycleClockMode();
        void onRefreshNow();
        void onOpenPairing();
        void onCheckUpdate();
        void onStartOtaUpdate();
        void onClose();
    }

    private static final class RowItem {
        final String label;
        final String value;
        final int valueColor;
        final Runnable action;

        RowItem(String label, String value, int valueColor, Runnable action) {
            this.label = label;
            this.value = value;
            this.valueColor = valueColor;
            this.action = action;
        }
    }

    private final Context ctx;
    private final Listener listener;

    final LinearLayout root;
    private final TextView headerTitle;
    private final TextView headerSub;
    private final ScrollView scrollView;
    private final LinearLayout contentBox;

    private final List<RowItem> items = new ArrayList<>();
    private final List<LinearLayout> itemViews = new ArrayList<>();
    private int selectedIndex = 0;

    ControlPanelView(Context ctx, FrameLayout parent, Listener listener) {
        this.ctx = ctx;
        this.listener = listener;

        root = TvTheme.column(ctx);
        root.setPadding(dp(18), dp(18), dp(18), dp(14));
        root.setBackground(TvTheme.rounded(ctx, TvTheme.BG_GLASS, TvTheme.BORDER_STRONG, 18, 1));
        root.setVisibility(View.GONE);

        headerTitle = TvTheme.text(ctx, "快捷控制", 20, TvTheme.INK);
        headerTitle.setTypeface(TvTheme.BOLD);
        headerTitle.setPadding(dp(4), 0, dp(4), 0);
        root.addView(headerTitle);

        headerSub = TvTheme.text(ctx, "TVLab", 12.5f, TvTheme.MUTED);
        headerSub.setPadding(dp(4), 0, dp(4), 0);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(-1, -2);
        subLp.topMargin = dp(3);
        subLp.bottomMargin = dp(12);
        root.addView(headerSub, subLp);

        TvTheme.addDivider(ctx, root, 4);

        scrollView = new ScrollView(ctx);
        scrollView.setVerticalScrollBarEnabled(false);
        scrollView.setFocusable(false);
        contentBox = TvTheme.column(ctx);
        contentBox.setPadding(0, dp(6), 0, dp(4));
        scrollView.addView(contentBox);
        root.addView(scrollView, new LinearLayout.LayoutParams(-1, 0, 1));

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(dp(356), -1, Gravity.RIGHT);
        lp.topMargin = dp(20);
        lp.bottomMargin = dp(20);
        lp.rightMargin = dp(20);
        parent.addView(root, lp);
    }

    void open(Playlist.Channel playing, Playlist.Line playingLine, TvPrefs prefs,
              TvPolicy policy, String serverHost, TvLabClient.ApkInfo pendingUpdate, String appVersion) {
        selectedIndex = 0;
        render(playing, playingLine, prefs, policy, serverHost, pendingUpdate, appVersion);
        TvTheme.fadeIn(root);
    }

    void refresh(Playlist.Channel playing, Playlist.Line playingLine, TvPrefs prefs,
                 TvPolicy policy, String serverHost, TvLabClient.ApkInfo pendingUpdate, String appVersion) {
        if (!isOpen()) return;
        render(playing, playingLine, prefs, policy, serverHost, pendingUpdate, appVersion);
    }

    void close() {
        TvTheme.fadeOut(root);
    }

    boolean isOpen() {
        return root.getVisibility() == View.VISIBLE;
    }

    boolean onKeyDown(int key, KeyEvent event) {
        if (!isOpen()) return false;
        switch (key) {
            case KeyEvent.KEYCODE_BACK:
            case KeyEvent.KEYCODE_MENU:
                if (event.getRepeatCount() == 0) {
                    close();
                    listener.onClose();
                }
                return true;
            case KeyEvent.KEYCODE_DPAD_UP:
                if (!items.isEmpty()) {
                    selectedIndex = (selectedIndex - 1 + items.size()) % items.size();
                    updateFocus();
                }
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (!items.isEmpty()) {
                    selectedIndex = (selectedIndex + 1) % items.size();
                    updateFocus();
                }
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (event.getRepeatCount() == 0 && selectedIndex >= 0 && selectedIndex < items.size()) {
                    items.get(selectedIndex).action.run();
                }
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
                if (event.getRepeatCount() == 0) {
                    close();
                    listener.onClose();
                }
                return true;
            default:
                return true;
        }
    }

    private void render(Playlist.Channel playing, Playlist.Line playingLine, TvPrefs prefs,
                        TvPolicy policy, String serverHost, TvLabClient.ApkInfo pendingUpdate, String appVersion) {
        items.clear();
        itemViews.clear();
        contentBox.removeAllViews();

        TvPolicy pol = policy == null ? new TvPolicy() : policy;
        boolean paired = serverHost != null && !serverHost.isEmpty();

        headerTitle.setText(playing != null ? playing.name : "TVLab 快捷控制");
        headerSub.setText(playing != null
            ? playing.group
            : (paired ? "TVLab 已连接" : "未绑定 TVLab 管理台"));

        if (pendingUpdate != null) {
            addSectionLabel("发现新版本");
            addItem("内网升级 v" + pendingUpdate.version, "立即安装", TvTheme.ACCENT_BRIGHT,
                listener::onStartOtaUpdate);
        }

        // ===== 分区 1：当前频道 =====
        if (playing != null) {
            addSectionLabel("当前频道");
            if (playing.lines.size() > 1) {
                for (int i = 0; i < playing.lines.size(); i++) {
                    Playlist.Line line = playing.lines.get(i);
                    boolean active = line == playingLine;
                    String label = line.label.isEmpty() ? ("线路 " + (i + 1)) : ("线路 " + (i + 1) + " · " + line.label);
                    addItem(label, active ? "播放中" : "切换", active ? TvTheme.ACCENT_BRIGHT : TvTheme.MUTED,
                        () -> listener.onSelectLine(line));
                }
            }
            boolean isFav = prefs.isFavorite(playing);
            addItem("收藏频道", isFav ? "★ 已收藏" : "☆ 未收藏", isFav ? TvTheme.GOLD : TvTheme.MUTED,
                listener::onToggleFavorite);
            TvTheme.AspectMode effAspect = pol.effectiveAspect(prefs);
            String aspectSuffix = !"auto".equals(pol.aspectRatio) ? " (远程)" : "";
            addItem("画面比例", effAspect.label + aspectSuffix, TvTheme.ACCENT_BRIGHT, listener::onCycleAspect);
        }

        // ===== 分区 2：播放与界面 =====
        addSectionLabel("播放与界面");
        boolean sw = prefs.allowSoftwareFallback();
        addItem("视频解码", sw ? "硬解+软解兜底" : "纯硬解 (推荐)", sw ? TvTheme.GOLD : TvTheme.ACCENT_BRIGHT,
            listener::onToggleSoftwareFallback);

        int clockMode = pol.effectiveClockMode(prefs);
        String clockSuffix = !"auto".equals(pol.showClock) ? " (远程)" : "";
        addItem("右上角时钟", TimeOverlayView.modeLabel(clockMode) + clockSuffix,
            clockMode == 0 ? TvTheme.MUTED : TvTheme.ACCENT_BRIGHT, listener::onCycleClockMode);

        boolean boot = pol.effectiveAutoStartOnBoot(prefs);
        addItem("开机自启", boot ? "开启" : "关闭", boot ? TvTheme.ACCENT_BRIGHT : TvTheme.MUTED,
            listener::onToggleBootAutoStart);

        if (!paired) {
            int hours = prefs.refreshIntervalHours();
            addItem("定时刷新源", hours == 0 ? "关闭" : ("每 " + hours + " 小时"),
                hours > 0 ? TvTheme.ACCENT_BRIGHT : TvTheme.MUTED, listener::onCycleRefreshInterval);
            boolean launchRef = prefs.refreshOnLaunch();
            addItem("启动时刷新", launchRef ? "开启" : "关闭", launchRef ? TvTheme.ACCENT_BRIGHT : TvTheme.MUTED,
                listener::onToggleRefreshOnLaunch);
        }

        // ===== 分区 3：TVLab 服务端 =====
        addSectionLabel("TVLab 服务");
        addItem("立即同步频道与 EPG", "同步", TvTheme.ACCENT_BRIGHT, listener::onRefreshNow);
        addItem("服务端与配对", paired ? "更换 / 重配" : "去配对",
            paired ? TvTheme.INK_SOFT : TvTheme.GOLD, listener::onOpenPairing);
        if (paired) {
            addItem("检查内网更新", "v" + appVersion, TvTheme.MUTED, listener::onCheckUpdate);
        }

        if (selectedIndex >= items.size()) selectedIndex = Math.max(0, items.size() - 1);
        updateFocus();
    }

    private void addSectionLabel(String title) {
        TextView tv = TvTheme.text(ctx, title, 11.5f, TvTheme.MUTED);
        tv.setTypeface(TvTheme.BOLD);
        tv.setLetterSpacing(0.05f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(8);
        lp.bottomMargin = dp(4);
        lp.leftMargin = dp(6);
        contentBox.addView(tv, lp);
    }

    private void addItem(String label, String value, int valueColor, Runnable action) {
        RowItem item = new RowItem(label, value, valueColor, action);
        items.add(item);

        LinearLayout row = TvTheme.row(ctx);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), dp(9), dp(12), dp(9));

        TextView left = TvTheme.text(ctx, label, 14, TvTheme.INK);
        row.addView(left, new LinearLayout.LayoutParams(0, -2, 1));

        TextView right = TvTheme.text(ctx, value, 12.5f, valueColor);
        right.setTypeface(TvTheme.MEDIUM);
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(-2, -2);
        rLp.leftMargin = dp(10);
        row.addView(right, rLp);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(4);
        contentBox.addView(row, lp);
        itemViews.add(row);
    }

    private void updateFocus() {
        for (int i = 0; i < itemViews.size(); i++) {
            LinearLayout row = itemViews.get(i);
            boolean sel = i == selectedIndex;
            row.setBackground(sel
                ? TvTheme.focusRowPill(ctx, 10)
                : TvTheme.rounded(ctx, TvTheme.BG_CARD, Color.TRANSPARENT, 10, 0));
            if (sel) {
                row.post(() -> scrollView.requestChildRectangleOnScreen(row,
                    new android.graphics.Rect(0, 0, row.getWidth(), row.getHeight() + dp(16)), false));
            }
        }
    }

    private int dp(int n) {
        return TvTheme.dp(ctx, n);
    }
}
