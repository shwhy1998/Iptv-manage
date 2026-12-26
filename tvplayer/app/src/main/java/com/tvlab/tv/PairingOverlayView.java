package com.tvlab.tv;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

/**
 * TVLab TV 全屏遥控配对引导页（与管理台一致的哑光碳灰黑 + 抹茶绿对称架构）：
 * - 顶栏：TVLab 品牌 + 版本 + 实时局域网发现状态 + 本机设备 ID
 * - 中部：左右两张严格等高（368dp）碳黑卡片齐顶齐底，底排 40dp 按钮基线完全一致
 *   左卡（340dp）：局域网自动发现服务端信息 + 重新扫描 / 手动地址
 *   右卡（502dp）：6 位配对码槽位 + 8×4 精简遥控键盘 + 退格 / 清空 / 连接配对
 * - 底栏：居中遥控器按键提示
 */
final class PairingOverlayView {
    interface Listener {
        void onSubmitPair(String serverBaseUrl, String code);
        void onRescan();
        void onOpenManualAddress();
        void onCancel();
    }

    private static final String[] KEY_ROWS = {
        "23456789",
        "ABCDEFGH",
        "JKLMNPQR",
        "STUVWXYZ"
    };

    private static final int FOCUS_KEYS = 0;      // 8×4 键盘区（row 0..3, col 0..7）
    private static final int FOCUS_ACTIONS = 1;   // 右卡底栏 3 键：0=退格, 1=清空, 2=连接配对
    private static final int FOCUS_LEFT = 2;      // 左卡底栏 2 键：0=重新扫描, 1=手动地址

    private final Context ctx;
    private final Listener listener;

    final FrameLayout root;
    private final View statusDot;
    private final TextView discoveryStatus;
    private final TextView serverTitle;
    private final TextView serverUrlText;
    private final TextView serverSubText;
    private final TextView[] codeSlots = new TextView[6];
    private final TextView feedbackText;

    private final TextView[][] keyButtons = new TextView[4][8];
    private final TextView[] actionButtons = new TextView[3];
    private final TextView[] leftButtons = new TextView[2];

    private final StringBuilder code = new StringBuilder();
    private final List<TvDiscovery.ServerCandidate> candidates = new ArrayList<>();
    private String selectedServerUrl = "";
    private boolean canDismiss;
    private boolean busy;

    private int focusZone = FOCUS_KEYS;
    private int keyRow = 0;
    private int keyCol = 0;
    private int actionCol = 2;
    private int leftCol = 0;

    PairingOverlayView(Context ctx, FrameLayout parent, String versionName, String clientId, Listener listener) {
        this.ctx = ctx;
        this.listener = listener;

        root = new FrameLayout(ctx);
        root.setBackgroundColor(TvTheme.BG_CANVAS);
        root.setVisibility(View.GONE);

        LinearLayout outer = TvTheme.column(ctx);
        outer.setGravity(Gravity.CENTER_HORIZONTAL);

        // ==================== 顶栏（860dp 通栏，与管理台顶栏呼应） ====================
        LinearLayout topBar = TvTheme.row(ctx);
        topBar.setGravity(Gravity.CENTER_VERTICAL);

        ImageView icon = new ImageView(ctx);
        icon.setImageResource(R.mipmap.ic_launcher);
        LinearLayout.LayoutParams icoLp = new LinearLayout.LayoutParams(dp(32), dp(32));
        icoLp.rightMargin = dp(10);
        topBar.addView(icon, icoLp);

        TextView brandTitle = TvTheme.text(ctx, "TVLab", 22, TvTheme.INK);
        brandTitle.setTypeface(TvTheme.BOLD);
        LinearLayout.LayoutParams btLp = new LinearLayout.LayoutParams(-2, -2);
        btLp.rightMargin = dp(10);
        topBar.addView(brandTitle, btLp);

        TextView verPill = TvTheme.pill(ctx, "v" + versionName, TvTheme.BG_CARD, TvTheme.DIVIDER, TvTheme.MUTED);
        topBar.addView(verPill);

        topBar.addView(new View(ctx), new LinearLayout.LayoutParams(0, 1, 1));

        LinearLayout statusPill = TvTheme.row(ctx);
        statusPill.setGravity(Gravity.CENTER_VERTICAL);
        statusPill.setPadding(dp(12), dp(6), dp(12), dp(6));
        statusPill.setBackground(TvTheme.rounded(ctx, TvTheme.BG_CARD, TvTheme.DIVIDER, 999, 1));
        statusDot = new View(ctx);
        statusDot.setBackground(TvTheme.rounded(ctx, TvTheme.GOLD, Color.TRANSPARENT, 99, 0));
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(7), dp(7));
        dotLp.rightMargin = dp(7);
        statusPill.addView(statusDot, dotLp);
        discoveryStatus = TvTheme.text(ctx, "正在搜索局域网服务…", 12, TvTheme.INK_SOFT);
        discoveryStatus.setTypeface(TvTheme.MEDIUM);
        statusPill.addView(discoveryStatus);
        LinearLayout.LayoutParams spLp = new LinearLayout.LayoutParams(-2, -2);
        spLp.rightMargin = dp(10);
        topBar.addView(statusPill, spLp);

        TextView cidPill = TvTheme.pill(ctx, clientId, TvTheme.BG_CARD, TvTheme.DIVIDER, TvTheme.MUTED);
        cidPill.setTypeface(Typeface.MONOSPACE);
        topBar.addView(cidPill);

        outer.addView(topBar, new LinearLayout.LayoutParams(dp(860), dp(36)));

        // ==================== 中部：左右两张严格等高卡片（368dp） ====================
        LinearLayout bodyRow = TvTheme.row(ctx);
        LinearLayout.LayoutParams bodyLp = new LinearLayout.LayoutParams(dp(860), dp(368));
        bodyLp.topMargin = dp(18);

        // ----- 左卡（340×368dp）：局域网服务 -----
        LinearLayout leftCard = TvTheme.column(ctx);
        leftCard.setPadding(dp(22), dp(20), dp(22), dp(20));
        leftCard.setBackground(TvTheme.rounded(ctx, TvTheme.BG_CARD, TvTheme.DIVIDER, 16, 1));
        LinearLayout.LayoutParams lcLp = new LinearLayout.LayoutParams(dp(340), -1);
        lcLp.rightMargin = dp(18);

        TextView leftHead = TvTheme.text(ctx, "连接 TVLab 管理台", 16, TvTheme.INK);
        leftHead.setTypeface(TvTheme.BOLD);
        leftCard.addView(leftHead);

        TextView leftDesc = new TextView(ctx);
        leftDesc.setText("在电脑或手机打开管理台「设备」页，将页面上的 6 位配对码输入右侧即可自动绑定，无需手填地址。");
        leftDesc.setTextSize(12.5f);
        leftDesc.setTextColor(TvTheme.MUTED);
        leftDesc.setLineSpacing(dp(4), 1.0f);
        LinearLayout.LayoutParams ldLp = new LinearLayout.LayoutParams(-1, -2);
        ldLp.topMargin = dp(8);
        ldLp.bottomMargin = dp(16);
        leftCard.addView(leftDesc, ldLp);

        // 内嵌服务端发现卡片
        LinearLayout serverBox = TvTheme.column(ctx);
        serverBox.setPadding(dp(16), dp(14), dp(16), dp(14));
        serverBox.setBackground(TvTheme.rounded(ctx, 0xFF11161F, TvTheme.DIVIDER, 12, 1));

        TextView svTag = TvTheme.text(ctx, "目标服务端", 11.5f, TvTheme.MUTED);
        svTag.setTypeface(TvTheme.MEDIUM);
        serverBox.addView(svTag);

        serverTitle = TvTheme.text(ctx, "正在搜索局域网…", 17, TvTheme.INK);
        serverTitle.setTypeface(TvTheme.BOLD);
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(-1, -2);
        stLp.topMargin = dp(6);
        serverBox.addView(serverTitle, stLp);

        serverUrlText = TvTheme.text(ctx, "UDP 18788 自动发现", 12.5f, TvTheme.ACCENT_BRIGHT);
        serverUrlText.setTypeface(Typeface.MONOSPACE);
        LinearLayout.LayoutParams suLp = new LinearLayout.LayoutParams(-1, -2);
        suLp.topMargin = dp(4);
        serverBox.addView(serverUrlText, suLp);

        serverSubText = TvTheme.text(ctx, "同局域网免配直连，跨网段可点下方手动输入", 11.5f, TvTheme.MUTED);
        LinearLayout.LayoutParams ssLp = new LinearLayout.LayoutParams(-1, -2);
        ssLp.topMargin = dp(10);
        serverBox.addView(serverSubText, ssLp);

        leftCard.addView(serverBox, new LinearLayout.LayoutParams(-1, -2));

        // 弹性留白，让左卡底排按钮与右卡底排按钮绝对齐平
        leftCard.addView(new View(ctx), new LinearLayout.LayoutParams(-1, 0, 1));

        LinearLayout leftActions = TvTheme.row(ctx);
        leftButtons[0] = makePillButton("重新扫描");
        leftButtons[1] = makePillButton("手动输入地址");
        LinearLayout.LayoutParams lb0 = new LinearLayout.LayoutParams(0, dp(40), 1);
        lb0.rightMargin = dp(10);
        leftActions.addView(leftButtons[0], lb0);
        leftActions.addView(leftButtons[1], new LinearLayout.LayoutParams(0, dp(40), 1));
        leftCard.addView(leftActions, new LinearLayout.LayoutParams(-1, -2));

        bodyRow.addView(leftCard, lcLp);

        // ----- 右卡（502×368dp）：6 位配对码 + 8×4 键盘 -----
        LinearLayout rightCard = TvTheme.column(ctx);
        rightCard.setPadding(dp(22), dp(20), dp(22), dp(20));
        rightCard.setBackground(TvTheme.rounded(ctx, TvTheme.BG_CARD, TvTheme.DIVIDER, 16, 1));
        LinearLayout.LayoutParams rcLp = new LinearLayout.LayoutParams(0, -1, 1);

        LinearLayout padHeadRow = TvTheme.row(ctx);
        padHeadRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView padHead = TvTheme.text(ctx, "输入 6 位配对码", 16, TvTheme.INK);
        padHead.setTypeface(TvTheme.BOLD);
        padHeadRow.addView(padHead, new LinearLayout.LayoutParams(0, -2, 1));
        feedbackText = TvTheme.text(ctx, "输满 6 位自动连接", 12, TvTheme.MUTED);
        padHeadRow.addView(feedbackText);
        rightCard.addView(padHeadRow, new LinearLayout.LayoutParams(-1, -2));

        // 6 个配对码槽位（3 + 间隔 + 3）
        LinearLayout slotRow = TvTheme.row(ctx);
        slotRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams slotRowLp = new LinearLayout.LayoutParams(-1, -2);
        slotRowLp.topMargin = dp(14);
        slotRowLp.bottomMargin = dp(14);
        for (int i = 0; i < 6; i++) {
            TextView slot = TvTheme.text(ctx, "", 22, TvTheme.ACCENT_BRIGHT);
            slot.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
            slot.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(0, dp(46), 1);
            if (i < 5) slp.rightMargin = dp(i == 2 ? 14 : 7);
            codeSlots[i] = slot;
            slotRow.addView(slot, slp);
        }
        rightCard.addView(slotRow, slotRowLp);

        // 8×4 精简字母数字键盘
        for (int r = 0; r < 4; r++) {
            LinearLayout row = TvTheme.row(ctx);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
            if (r > 0) rlp.topMargin = dp(6);
            String chars = KEY_ROWS[r];
            for (int c = 0; c < 8; c++) {
                TextView btn = TvTheme.text(ctx, String.valueOf(chars.charAt(c)), 15, TvTheme.INK);
                btn.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
                btn.setGravity(Gravity.CENTER);
                LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, dp(36), 1);
                if (c < 7) blp.rightMargin = dp(6);
                keyButtons[r][c] = btn;
                row.addView(btn, blp);
            }
            rightCard.addView(row, rlp);
        }

        // 弹性留白，底排 40dp 按钮与左卡严格齐平
        rightCard.addView(new View(ctx), new LinearLayout.LayoutParams(-1, 0, 1));

        LinearLayout actRow = TvTheme.row(ctx);
        actionButtons[0] = makePillButton("退格");
        actionButtons[1] = makePillButton("清空");
        actionButtons[2] = makePillButton("连接配对");
        LinearLayout.LayoutParams a0 = new LinearLayout.LayoutParams(0, dp(40), 1);
        a0.rightMargin = dp(8);
        LinearLayout.LayoutParams a1 = new LinearLayout.LayoutParams(0, dp(40), 1);
        a1.rightMargin = dp(8);
        actRow.addView(actionButtons[0], a0);
        actRow.addView(actionButtons[1], a1);
        actRow.addView(actionButtons[2], new LinearLayout.LayoutParams(0, dp(40), 1.4f));
        rightCard.addView(actRow, new LinearLayout.LayoutParams(-1, -2));

        bodyRow.addView(rightCard, rcLp);
        outer.addView(bodyRow, bodyLp);

        // ==================== 底栏提示 ====================
        TextView remoteHint = TvTheme.text(ctx, "方向键移动焦点  ·  确认键输入  ·  返回键退格或退出", 12, TvTheme.MUTED);
        remoteHint.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams hintLp = new LinearLayout.LayoutParams(-2, -2);
        hintLp.topMargin = dp(14);
        outer.addView(remoteHint, hintLp);

        FrameLayout.LayoutParams outerLp = new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER);
        root.addView(outer, outerLp);
        parent.addView(root, new FrameLayout.LayoutParams(-1, -1));
        refreshVisuals();
    }

    private TextView makePillButton(String label) {
        TextView tv = TvTheme.text(ctx, label, 13.5f, TvTheme.INK);
        tv.setTypeface(TvTheme.MEDIUM);
        tv.setGravity(Gravity.CENTER);
        return tv;
    }

    void open(String currentServerUrl, boolean allowDismiss) {
        this.canDismiss = allowDismiss;
        this.busy = false;
        this.code.setLength(0);
        if (currentServerUrl != null && !currentServerUrl.isEmpty() && selectedServerUrl.isEmpty()) {
            selectedServerUrl = currentServerUrl;
            serverTitle.setText("当前已绑定管理台");
            serverUrlText.setText(currentServerUrl);
            serverSubText.setText("可直接重新配对，或点下方扫描/更换地址");
            discoveryStatus.setText("已就绪");
            statusDot.setBackground(TvTheme.rounded(ctx, TvTheme.ACCENT, Color.TRANSPARENT, 99, 0));
        }
        this.focusZone = FOCUS_KEYS;
        this.keyRow = 0;
        this.keyCol = 0;
        setFeedback("输满 6 位自动连接", false);
        refreshVisuals();
        TvTheme.fadeIn(root);
    }

    void close() {
        TvTheme.fadeOut(root);
    }

    boolean isOpen() {
        return root.getVisibility() == View.VISIBLE;
    }

    void setScanning() {
        statusDot.setBackground(TvTheme.rounded(ctx, TvTheme.GOLD, Color.TRANSPARENT, 99, 0));
        discoveryStatus.setText("正在搜索局域网服务…");
        discoveryStatus.setTextColor(TvTheme.INK_SOFT);
    }

    void setDiscovered(List<TvDiscovery.ServerCandidate> found) {
        candidates.clear();
        if (found != null) candidates.addAll(found);
        if (!candidates.isEmpty()) {
            TvDiscovery.ServerCandidate first = candidates.get(0);
            selectedServerUrl = first.baseUrl;
            statusDot.setBackground(TvTheme.rounded(ctx, TvTheme.ACCENT, Color.TRANSPARENT, 99, 0));
            discoveryStatus.setText("已自动发现局域网服务");
            discoveryStatus.setTextColor(TvTheme.ACCENT_BRIGHT);
            serverTitle.setText(first.name + (first.version.isEmpty() ? "" : " v" + first.version));
            serverUrlText.setText(first.baseUrl);
            serverSubText.setText("已通过 UDP 18788 自动定位，输码即连");
        } else if (selectedServerUrl.isEmpty()) {
            statusDot.setBackground(TvTheme.rounded(ctx, TvTheme.WARN, Color.TRANSPARENT, 99, 0));
            discoveryStatus.setText("未自动发现服务");
            discoveryStatus.setTextColor(TvTheme.WARN);
            serverTitle.setText("未搜到局域网服务");
            serverUrlText.setText("请点下方「手动输入地址」");
            serverSubText.setText("确认电视与 TVLab 管理台处于同一局域网");
        }
    }

    void setManualServer(String url) {
        selectedServerUrl = url;
        statusDot.setBackground(TvTheme.rounded(ctx, TvTheme.ACCENT, Color.TRANSPARENT, 99, 0));
        discoveryStatus.setText("已指定手动地址");
        discoveryStatus.setTextColor(TvTheme.ACCENT_BRIGHT);
        serverTitle.setText("TVLab 管理台");
        serverUrlText.setText(url);
        serverSubText.setText("请输入管理台「设备」页显示的 6 位配对码");
    }

    void setBusy(boolean busy, String msg) {
        this.busy = busy;
        setFeedback(msg, false);
        refreshVisuals();
    }

    void setFeedback(String msg, boolean isError) {
        feedbackText.setText(msg == null ? "" : msg);
        feedbackText.setTextColor(isError ? TvTheme.WARN : (busy ? TvTheme.ACCENT_BRIGHT : TvTheme.MUTED));
    }

    boolean onKeyDown(int keyCode, KeyEvent event) {
        if (!isOpen()) return false;
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            if (event.getRepeatCount() == 0 && !busy) {
                if (code.length() > 0) {
                    backspace();
                } else if (canDismiss) {
                    close();
                    listener.onCancel();
                }
            }
            return true;
        }
        if (busy) return true;

        char direct = mapDirectChar(keyCode);
        if (direct != 0) {
            appendChar(direct);
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_DEL) {
            backspace();
            return true;
        }

        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_UP:
                moveUp();
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                moveDown();
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
                moveLeft();
                return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                moveRight();
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
                if (event.getRepeatCount() == 0) activateFocused();
                return true;
            default:
                return true;
        }
    }

    private char mapDirectChar(int keyCode) {
        if (keyCode >= KeyEvent.KEYCODE_2 && keyCode <= KeyEvent.KEYCODE_9) {
            return (char) ('2' + (keyCode - KeyEvent.KEYCODE_2));
        }
        if (keyCode >= KeyEvent.KEYCODE_A && keyCode <= KeyEvent.KEYCODE_Z) {
            char c = (char) ('A' + (keyCode - KeyEvent.KEYCODE_A));
            if (c != 'I' && c != 'O') return c;
        }
        return 0;
    }

    private void moveUp() {
        if (focusZone == FOCUS_KEYS) {
            if (keyRow > 0) keyRow--;
            else { focusZone = FOCUS_ACTIONS; actionCol = 2; }
        } else if (focusZone == FOCUS_ACTIONS) {
            focusZone = FOCUS_KEYS;
            keyRow = 3;
            keyCol = actionCol == 0 ? 1 : (actionCol == 1 ? 3 : 6);
        }
        refreshVisuals();
    }

    private void moveDown() {
        if (focusZone == FOCUS_KEYS) {
            if (keyRow < 3) keyRow++;
            else {
                focusZone = FOCUS_ACTIONS;
                actionCol = keyCol < 3 ? 0 : (keyCol < 5 ? 1 : 2);
            }
        } else if (focusZone == FOCUS_ACTIONS) {
            focusZone = FOCUS_KEYS;
            keyRow = 0;
        }
        refreshVisuals();
    }

    private void moveLeft() {
        if (focusZone == FOCUS_KEYS) {
            if (keyCol > 0) keyCol--;
            else { focusZone = FOCUS_LEFT; leftCol = 1; }
        } else if (focusZone == FOCUS_ACTIONS) {
            if (actionCol > 0) actionCol--;
            else { focusZone = FOCUS_LEFT; leftCol = 1; }
        } else if (focusZone == FOCUS_LEFT) {
            if (leftCol > 0) leftCol--;
        }
        refreshVisuals();
    }

    private void moveRight() {
        if (focusZone == FOCUS_LEFT) {
            if (leftCol < 1) leftCol++;
            else { focusZone = FOCUS_KEYS; keyCol = 0; }
        } else if (focusZone == FOCUS_KEYS) {
            if (keyCol < 7) keyCol++;
        } else if (focusZone == FOCUS_ACTIONS) {
            if (actionCol < 2) actionCol++;
        }
        refreshVisuals();
    }

    private void activateFocused() {
        if (focusZone == FOCUS_KEYS) {
            appendChar(KEY_ROWS[keyRow].charAt(keyCol));
        } else if (focusZone == FOCUS_ACTIONS) {
            if (actionCol == 0) backspace();
            else if (actionCol == 1) { code.setLength(0); setFeedback("已清空，请重新输入", false); refreshVisuals(); }
            else submitPair();
        } else if (focusZone == FOCUS_LEFT) {
            if (leftCol == 0) listener.onRescan();
            else listener.onOpenManualAddress();
        }
    }

    private void appendChar(char c) {
        if (code.length() >= 6) return;
        code.append(c);
        refreshVisuals();
        if (code.length() == 6) {
            if (!selectedServerUrl.isEmpty()) {
                submitPair();
            } else {
                focusZone = FOCUS_LEFT;
                leftCol = 1;
                setFeedback("请先点「手动输入地址」", true);
                refreshVisuals();
            }
        }
    }

    private void backspace() {
        if (code.length() > 0) {
            code.deleteCharAt(code.length() - 1);
            refreshVisuals();
        }
    }

    private void submitPair() {
        if (selectedServerUrl.isEmpty()) {
            setFeedback("请先扫描或手动输入地址", true);
            return;
        }
        if (code.length() != 6) {
            setFeedback("请输入完整 6 位配对码", true);
            return;
        }
        listener.onSubmitPair(selectedServerUrl, code.toString());
    }

    private void refreshVisuals() {
        int len = code.length();
        for (int i = 0; i < 6; i++) {
            boolean filled = i < len;
            boolean active = i == len;
            codeSlots[i].setText(filled ? String.valueOf(code.charAt(i)) : "");
            int stroke = active ? TvTheme.ACCENT : (filled ? TvTheme.ACCENT_STROKE : TvTheme.DIVIDER);
            int bg = filled ? TvTheme.BG_ACTIVE : 0xFF11161F;
            codeSlots[i].setBackground(TvTheme.rounded(ctx, bg, stroke, 9, active ? 2 : 1));
        }

        for (int r = 0; r < 4; r++) {
            for (int c = 0; c < 8; c++) {
                boolean focused = focusZone == FOCUS_KEYS && keyRow == r && keyCol == c;
                keyButtons[r][c].setBackground(focused
                    ? TvTheme.focusPill(ctx, 8)
                    : TvTheme.rounded(ctx, TvTheme.BG_KEY, TvTheme.DIVIDER, 8, 1));
                keyButtons[r][c].setTextColor(focused ? TvTheme.ACCENT_BRIGHT : TvTheme.INK);
            }
        }

        for (int i = 0; i < 3; i++) {
            boolean focused = focusZone == FOCUS_ACTIONS && actionCol == i;
            boolean primary = i == 2;
            GradientDrawable bg;
            if (focused) {
                bg = TvTheme.focusPill(ctx, 10);
            } else if (primary) {
                bg = TvTheme.rounded(ctx, TvTheme.BG_ACTIVE, TvTheme.ACCENT_STROKE, 10, 1);
            } else {
                bg = TvTheme.rounded(ctx, TvTheme.BG_KEY, TvTheme.DIVIDER, 10, 1);
            }
            actionButtons[i].setBackground(bg);
            actionButtons[i].setTextColor((focused || primary) ? TvTheme.ACCENT_BRIGHT : TvTheme.INK_SOFT);
        }

        for (int i = 0; i < 2; i++) {
            boolean focused = focusZone == FOCUS_LEFT && leftCol == i;
            leftButtons[i].setBackground(focused
                ? TvTheme.focusPill(ctx, 10)
                : TvTheme.rounded(ctx, TvTheme.BG_KEY, TvTheme.DIVIDER, 10, 1));
            leftButtons[i].setTextColor(focused ? TvTheme.ACCENT_BRIGHT : TvTheme.INK_SOFT);
        }
    }

    private int dp(int n) {
        return TvTheme.dp(ctx, n);
    }
}
