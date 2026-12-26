package com.tvlab.tv;

import android.content.Context;
import android.graphics.Color;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import java.text.SimpleDateFormat;
import java.util.*;

/**
 * TVLab 悬浮三栏频道与今日 EPG 抽屉（Floating Carbon Glass Sheet）：
 * 左侧留 20dp 呼吸边距的圆角哑光碳黑面板，三栏顶栏严格齐平，右侧留出 22% 直播画面；
 * 去掉竖向绿条装饰，采用干净圆角胶囊焦点 + 无框台标 + 清晰过去/当前/未来 EPG 层次。
 */
final class ChannelDrawerView {
    static final String GROUP_FAVORITES = "★ 我的收藏";
    static final String GROUP_ALL = "全部频道";

    private static final int COL_GROUPS = 0;
    private static final int COL_CHANNELS = 1;
    private static final int COL_EPG = 2;

    private final Context ctx;
    private final LogoLoader logoLoader;
    private final SimpleDateFormat clock = new SimpleDateFormat("HH:mm", Locale.getDefault());

    final LinearLayout root;
    private final ListView groupListView;
    private final ListView channelListView;
    private final ListView epgListView;
    private final TextView channelHeaderTitle;
    private final TextView channelHeaderCount;
    private final TextView epgHeaderName;
    private final TextView epgHeaderTag;

    private final List<String> groups = new ArrayList<>();
    private final Map<String, Integer> groupCounts = new HashMap<>();
    private final List<Playlist.Channel> shownChannels = new ArrayList<>();
    private final List<Playlist.Programme> shownEpg = new ArrayList<>();

    private Playlist playlist;
    private Playlist.Channel playing;
    private Set<String> favorites = new LinkedHashSet<>();

    private int activeCol = COL_CHANNELS;
    private int groupIndex = 0;
    private int channelIndex = 0;
    private int epgIndex = 0;
    private boolean showLogo = true;
    private boolean showProgress = true;

    private final BaseAdapter groupAdapter;
    private final BaseAdapter channelAdapter;
    private final BaseAdapter epgAdapter;

    ChannelDrawerView(Context ctx, FrameLayout parent, LogoLoader logoLoader) {
        this.ctx = ctx;
        this.logoLoader = logoLoader;

        root = TvTheme.row(ctx);
        root.setBackground(TvTheme.rounded(ctx, TvTheme.BG_GLASS, TvTheme.BORDER_STRONG, 18, 1));
        root.setClipToOutline(true);
        root.setVisibility(View.GONE);

        // ===== 第 1 栏：分组导航（176dp）=====
        LinearLayout col1 = TvTheme.column(ctx);
        col1.setBackgroundColor(0x800C1017);
        col1.setPadding(dp(12), dp(14), dp(12), dp(14));

        LinearLayout brandHead = TvTheme.row(ctx);
        brandHead.setGravity(Gravity.CENTER_VERTICAL);
        brandHead.setPadding(dp(6), 0, dp(6), 0);
        ImageView ico = new ImageView(ctx);
        ico.setImageResource(R.mipmap.ic_launcher);
        LinearLayout.LayoutParams icoLp = new LinearLayout.LayoutParams(dp(22), dp(22));
        icoLp.rightMargin = dp(8);
        brandHead.addView(ico, icoLp);
        TextView brand = TvTheme.text(ctx, "TVLab", 16, TvTheme.INK);
        brand.setTypeface(TvTheme.BOLD);
        brandHead.addView(brand);
        col1.addView(brandHead, new LinearLayout.LayoutParams(-1, dp(40)));

        TvTheme.addDivider(ctx, col1, 4);
        View sp1 = new View(ctx);
        col1.addView(sp1, new LinearLayout.LayoutParams(-1, dp(10)));

        groupListView = makeListView();
        col1.addView(groupListView, new LinearLayout.LayoutParams(-1, 0, 1));
        root.addView(col1, new LinearLayout.LayoutParams(dp(176), -1));

        addVerticalSep(root);

        // ===== 第 2 栏：频道列表（330dp）=====
        LinearLayout col2 = TvTheme.column(ctx);
        col2.setPadding(dp(14), dp(14), dp(14), dp(14));

        LinearLayout chHead = TvTheme.row(ctx);
        chHead.setGravity(Gravity.CENTER_VERTICAL);
        chHead.setPadding(dp(6), 0, dp(4), 0);
        channelHeaderTitle = TvTheme.text(ctx, "频道列表", 17, TvTheme.INK);
        channelHeaderTitle.setTypeface(TvTheme.BOLD);
        chHead.addView(channelHeaderTitle, new LinearLayout.LayoutParams(0, -2, 1));
        channelHeaderCount = TvTheme.pill(ctx, "0", TvTheme.BG_CARD_HI, TvTheme.DIVIDER, TvTheme.MUTED);
        chHead.addView(channelHeaderCount);
        col2.addView(chHead, new LinearLayout.LayoutParams(-1, dp(40)));

        TvTheme.addDivider(ctx, col2, 4);
        View sp2 = new View(ctx);
        col2.addView(sp2, new LinearLayout.LayoutParams(-1, dp(10)));

        channelListView = makeListView();
        col2.addView(channelListView, new LinearLayout.LayoutParams(-1, 0, 1));
        root.addView(col2, new LinearLayout.LayoutParams(dp(330), -1));

        addVerticalSep(root);

        // ===== 第 3 栏：今日节目单 EPG（剩余宽度）=====
        LinearLayout col3 = TvTheme.column(ctx);
        col3.setPadding(dp(14), dp(14), dp(16), dp(14));

        LinearLayout epgHead = TvTheme.row(ctx);
        epgHead.setGravity(Gravity.CENTER_VERTICAL);
        epgHead.setPadding(dp(6), 0, dp(4), 0);
        epgHeaderName = TvTheme.text(ctx, "今日节目单", 16, TvTheme.INK);
        epgHeaderName.setTypeface(TvTheme.BOLD);
        epgHead.addView(epgHeaderName, new LinearLayout.LayoutParams(0, -2, 1));
        epgHeaderTag = TvTheme.pill(ctx, "今日 EPG", TvTheme.BG_CARD_HI, TvTheme.DIVIDER, TvTheme.MUTED);
        epgHead.addView(epgHeaderTag);
        col3.addView(epgHead, new LinearLayout.LayoutParams(-1, dp(40)));

        TvTheme.addDivider(ctx, col3, 4);
        View sp3 = new View(ctx);
        col3.addView(sp3, new LinearLayout.LayoutParams(-1, dp(10)));

        epgListView = makeListView();
        col3.addView(epgListView, new LinearLayout.LayoutParams(-1, 0, 1));
        root.addView(col3, new LinearLayout.LayoutParams(0, -1, 1));

        groupAdapter = new GroupAdapter();
        channelAdapter = new ChannelAdapter();
        epgAdapter = new EpgAdapter();
        groupListView.setAdapter(groupAdapter);
        channelListView.setAdapter(channelAdapter);
        epgListView.setAdapter(epgAdapter);

        int screenW = ctx.getResources().getDisplayMetrics().widthPixels;
        int drawerWidth = Math.min(screenW - dp(196), Math.max(dp(740), Math.round(screenW * 0.78f)));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(drawerWidth, -1, Gravity.LEFT);
        lp.leftMargin = dp(20);
        lp.topMargin = dp(20);
        lp.bottomMargin = dp(20);
        parent.addView(root, lp);
    }

    private void addVerticalSep(LinearLayout parent) {
        View sep = new View(ctx);
        sep.setBackgroundColor(TvTheme.DIVIDER);
        parent.addView(sep, new LinearLayout.LayoutParams(Math.max(1, dp(1)), -1));
    }

    void setDisplayPolicy(boolean showLogo, boolean showProgress) {
        this.showLogo = showLogo;
        this.showProgress = showProgress;
        if (isOpen()) channelAdapter.notifyDataSetChanged();
    }

    private ListView makeListView() {
        ListView lv = new ListView(ctx);
        lv.setDivider(null);
        lv.setDividerHeight(dp(5));
        lv.setVerticalScrollBarEnabled(false);
        lv.setFocusable(false);
        lv.setChoiceMode(AbsListView.CHOICE_MODE_NONE);
        return lv;
    }

    void updateData(Playlist playlist, Playlist.Channel playing, Set<String> favorites) {
        this.playlist = playlist;
        this.playing = playing;
        this.favorites = favorites == null ? new LinkedHashSet<>() : new LinkedHashSet<>(favorites);
        rebuildGroups();
        if (isOpen()) {
            rebuildChannels(false);
            rebuildEpg();
        }
    }

    void open(Playlist playlist, Playlist.Channel playing, Set<String> favorites) {
        this.playlist = playlist;
        this.playing = playing;
        this.favorites = favorites == null ? new LinkedHashSet<>() : new LinkedHashSet<>(favorites);
        rebuildGroups();
        if (groups.isEmpty()) return;

        groupIndex = 0;
        if (playing != null) {
            int gIdx = groups.indexOf(playing.group);
            if (gIdx >= 0) groupIndex = gIdx;
        }
        activeCol = COL_CHANNELS;
        rebuildChannels(true);
        rebuildEpg();
        TvTheme.fadeIn(root);
        scrollAll();
    }

    void close() {
        TvTheme.fadeOut(root);
    }

    boolean isOpen() {
        return root.getVisibility() == View.VISIBLE;
    }

    Playlist.Channel focusedChannel() {
        if (shownChannels.isEmpty() || channelIndex < 0 || channelIndex >= shownChannels.size()) return null;
        return shownChannels.get(channelIndex);
    }

    void moveVertical(int delta) {
        if (!isOpen()) return;
        if (activeCol == COL_GROUPS && !groups.isEmpty()) {
            groupIndex = (groupIndex + delta + groups.size()) % groups.size();
            rebuildChannels(true);
            rebuildEpg();
            scrollAll();
        } else if (activeCol == COL_CHANNELS && !shownChannels.isEmpty()) {
            channelIndex = (channelIndex + delta + shownChannels.size()) % shownChannels.size();
            rebuildEpg();
            channelAdapter.notifyDataSetChanged();
            channelListView.setSelectionFromTop(channelIndex, dp(140));
        } else if (activeCol == COL_EPG && !shownEpg.isEmpty()) {
            epgIndex = Math.max(0, Math.min(shownEpg.size() - 1, epgIndex + delta));
            epgAdapter.notifyDataSetChanged();
            epgListView.setSelectionFromTop(epgIndex, dp(130));
        }
    }

    void moveHorizontal(int delta) {
        if (!isOpen()) return;
        int next = Math.max(COL_GROUPS, Math.min(COL_EPG, activeCol + delta));
        if (next == COL_EPG && shownEpg.isEmpty()) return;
        if (next == activeCol) return;
        activeCol = next;
        groupAdapter.notifyDataSetChanged();
        channelAdapter.notifyDataSetChanged();
        epgAdapter.notifyDataSetChanged();
    }

    boolean isOnGroupColumn() {
        return activeCol == COL_GROUPS;
    }

    void enterChannelColumn() {
        activeCol = COL_CHANNELS;
        groupAdapter.notifyDataSetChanged();
        channelAdapter.notifyDataSetChanged();
    }

    private void rebuildGroups() {
        groups.clear();
        groupCounts.clear();
        if (playlist == null || playlist.channels.isEmpty()) return;

        int favCount = 0;
        Map<String, Integer> ordered = new LinkedHashMap<>();
        for (Playlist.Channel ch : playlist.channels) {
            if (favorites.contains(ch.favKey())) favCount++;
            Integer c = ordered.get(ch.group);
            ordered.put(ch.group, c == null ? 1 : c + 1);
        }
        if (favCount > 0) {
            groups.add(GROUP_FAVORITES);
            groupCounts.put(GROUP_FAVORITES, favCount);
        }
        groups.add(GROUP_ALL);
        groupCounts.put(GROUP_ALL, playlist.channels.size());
        for (Map.Entry<String, Integer> e : ordered.entrySet()) {
            groups.add(e.getKey());
            groupCounts.put(e.getKey(), e.getValue());
        }
        if (groupIndex >= groups.size()) groupIndex = Math.max(0, groups.size() - 1);
    }

    private void rebuildChannels(boolean focusPlaying) {
        shownChannels.clear();
        if (playlist == null || groups.isEmpty()) {
            groupAdapter.notifyDataSetChanged();
            channelAdapter.notifyDataSetChanged();
            return;
        }
        String g = groups.get(groupIndex);
        channelHeaderTitle.setText(g);
        for (Playlist.Channel ch : playlist.channels) {
            if (GROUP_FAVORITES.equals(g)) {
                if (favorites.contains(ch.favKey())) shownChannels.add(ch);
            } else if (GROUP_ALL.equals(g) || g.equals(ch.group)) {
                shownChannels.add(ch);
            }
        }
        channelHeaderCount.setText(shownChannels.size() + " 频道");
        if (focusPlaying) {
            int idx = playing == null ? -1 : shownChannels.indexOf(playing);
            channelIndex = idx >= 0 ? idx : 0;
        } else if (channelIndex >= shownChannels.size()) {
            channelIndex = Math.max(0, shownChannels.size() - 1);
        }
        groupAdapter.notifyDataSetChanged();
        channelAdapter.notifyDataSetChanged();
    }

    private void rebuildEpg() {
        shownEpg.clear();
        epgIndex = 0;
        Playlist.Channel focused = focusedChannel();
        if (focused == null || playlist == null) {
            epgHeaderName.setText("今日节目单");
            epgAdapter.notifyDataSetChanged();
            return;
        }
        epgHeaderName.setText(focused.name);

        List<Playlist.Programme> today = playlist.todayProgrammes(focused);
        shownEpg.addAll(today);
        long now = System.currentTimeMillis();
        for (int i = 0; i < shownEpg.size(); i++) {
            Playlist.Programme p = shownEpg.get(i);
            if (p.start <= now && p.end > now) {
                epgIndex = i;
                break;
            }
        }
        epgAdapter.notifyDataSetChanged();
        if (!shownEpg.isEmpty()) {
            epgListView.setSelectionFromTop(epgIndex, dp(110));
        }
    }

    private void scrollAll() {
        if (!groups.isEmpty()) groupListView.setSelectionFromTop(groupIndex, dp(100));
        if (!shownChannels.isEmpty()) {
            channelListView.setSelectionFromTop(channelIndex, channelIndex == 0 ? 0 : dp(140));
        }
        if (!shownEpg.isEmpty()) epgListView.setSelectionFromTop(epgIndex, dp(110));
    }

    // ==================== Adapters ====================

    private final class GroupAdapter extends BaseAdapter {
        @Override public int getCount() { return groups.size(); }
        @Override public Object getItem(int pos) { return groups.get(pos); }
        @Override public long getItemId(int pos) { return pos; }

        @Override public View getView(int pos, View convert, ViewGroup parent) {
            LinearLayout row = TvTheme.row(ctx);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(12), dp(10), dp(12), dp(10));

            boolean selected = pos == groupIndex;
            boolean focused = selected && activeCol == COL_GROUPS;
            if (focused) {
                row.setBackground(TvTheme.focusRowPill(ctx, 10));
            } else if (selected) {
                row.setBackground(TvTheme.rounded(ctx, TvTheme.BG_CARD_HI, TvTheme.DIVIDER, 10, 1));
            } else {
                row.setBackgroundColor(Color.TRANSPARENT);
            }

            String g = groups.get(pos);
            boolean isFav = GROUP_FAVORITES.equals(g);
            int textColor = focused ? TvTheme.ACCENT_BRIGHT
                : (selected ? (isFav ? TvTheme.GOLD : TvTheme.INK)
                : (isFav ? TvTheme.GOLD : TvTheme.INK_SOFT));
            TextView title = TvTheme.text(ctx, g, 14.5f, textColor);
            if (selected) title.setTypeface(TvTheme.BOLD);
            row.addView(title, new LinearLayout.LayoutParams(0, -2, 1));

            Integer cnt = groupCounts.get(g);
            TextView count = TvTheme.text(ctx, cnt == null ? "" : String.valueOf(cnt), 12,
                focused ? TvTheme.ACCENT_BRIGHT : TvTheme.MUTED);
            count.setFontFeatureSettings("tnum");
            row.addView(count);
            return row;
        }
    }

    private final class ChannelAdapter extends BaseAdapter {
        @Override public int getCount() { return shownChannels.size(); }
        @Override public Object getItem(int pos) { return shownChannels.get(pos); }
        @Override public long getItemId(int pos) { return pos; }

        @Override public View getView(int pos, View convert, ViewGroup parent) {
            Playlist.Channel ch = shownChannels.get(pos);
            boolean selected = pos == channelIndex;
            boolean focused = selected && activeCol == COL_CHANNELS;
            boolean isPlaying = ch == playing;
            boolean isFav = favorites.contains(ch.favKey());

            LinearLayout row = TvTheme.row(ctx);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(12), dp(10), dp(12), dp(10));
            if (focused) {
                row.setBackground(TvTheme.focusRowPill(ctx, 12));
            } else if (isPlaying) {
                row.setBackground(TvTheme.rounded(ctx, TvTheme.BG_ACTIVE, Color.TRANSPARENT, 12, 0));
            } else if (selected) {
                row.setBackground(TvTheme.rounded(ctx, TvTheme.BG_CARD_HI, TvTheme.DIVIDER, 12, 1));
            } else {
                row.setBackgroundColor(Color.TRANSPARENT);
            }

            if (showLogo) {
                FrameLayout logoWrap = new FrameLayout(ctx);
                TextView mono = TvTheme.text(ctx, ch.name.length() > 2 ? ch.name.substring(0, 2) : ch.name, 11, TvTheme.INK_SOFT);
                mono.setTypeface(TvTheme.MEDIUM);
                mono.setGravity(Gravity.CENTER);
                mono.setBackground(TvTheme.rounded(ctx, TvTheme.BG_CARD_HI, TvTheme.DIVIDER, 8, 1));
                logoWrap.addView(mono, new FrameLayout.LayoutParams(-1, -1));
                if (ch.logo != null && !ch.logo.isEmpty()) {
                    ImageView iv = new ImageView(ctx);
                    iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                    logoWrap.addView(iv, new FrameLayout.LayoutParams(-1, -1));
                    logoLoader.bind(iv, ch, View.GONE, () ->
                        mono.setVisibility(iv.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE));
                    mono.setVisibility(iv.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
                }
                LinearLayout.LayoutParams logoLp = new LinearLayout.LayoutParams(dp(50), dp(30));
                logoLp.rightMargin = dp(12);
                row.addView(logoWrap, logoLp);
            }

            LinearLayout info = TvTheme.column(ctx);

            // 第一行：频道名 + 收藏星标 + 多线/播放指示
            LinearLayout nameLine = TvTheme.row(ctx);
            nameLine.setGravity(Gravity.CENTER_VERTICAL);
            TextView name = TvTheme.text(ctx, ch.name, 15, focused || isPlaying ? TvTheme.INK : TvTheme.INK_SOFT);
            if (focused || isPlaying) name.setTypeface(TvTheme.BOLD);
            nameLine.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
            if (isFav) {
                TextView star = TvTheme.text(ctx, "★", 12, TvTheme.GOLD);
                LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(-2, -2);
                sLp.leftMargin = dp(6);
                nameLine.addView(star, sLp);
            }
            boolean hasLines = ch.lines.size() > 1;
            if (isPlaying) {
                View liveDot = new View(ctx);
                liveDot.setBackground(TvTheme.rounded(ctx, TvTheme.LIVE, Color.TRANSPARENT, 99, 0));
                LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(dp(7), dp(7));
                lLp.leftMargin = dp(8);
                nameLine.addView(liveDot, lLp);
            }
            info.addView(nameLine);

            // 第二行：当前节目 + 多线路角标
            Playlist.Programme cur = playlist == null ? null : playlist.programme(ch, false);
            LinearLayout progLine = TvTheme.row(ctx);
            progLine.setGravity(Gravity.CENTER_VERTICAL);
            TextView prog = TvTheme.text(ctx, cur == null ? "直播中" : cur.title, 12,
                focused || isPlaying ? TvTheme.INK_SOFT : TvTheme.MUTED);
            progLine.addView(prog, new LinearLayout.LayoutParams(0, -2, 1));
            if (hasLines) {
                TextView lineBadge = TvTheme.text(ctx, ch.lines.size() + " 线", 10, TvTheme.INK_SOFT);
                lineBadge.setGravity(Gravity.CENTER);
                lineBadge.setPadding(dp(5), dp(1), dp(5), dp(1));
                lineBadge.setBackground(TvTheme.rounded(ctx, 0x22FFFFFF, Color.TRANSPARENT, 6, 0));
                LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(-2, -2);
                bLp.leftMargin = dp(8);
                progLine.addView(lineBadge, bLp);
            }
            LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(-1, -2);
            pLp.topMargin = dp(3);
            info.addView(progLine, pLp);

            // 第三行：迷你进度条
            if (showProgress && cur != null) {
                float pct = Math.max(0f, Math.min(1f, cur.progress(System.currentTimeMillis())));
                int fillWeight = Math.max(20, Math.round(pct * 1000f));
                LinearLayout miniTrack = TvTheme.row(ctx);
                miniTrack.setWeightSum(1000f);
                miniTrack.setBackground(TvTheme.rounded(ctx, 0x22FFFFFF, Color.TRANSPARENT, 99, 0));
                View miniFill = new View(ctx);
                miniFill.setBackground(TvTheme.rounded(ctx, isPlaying || focused ? TvTheme.ACCENT : 0x992DD4BF, Color.TRANSPARENT, 99, 0));
                miniTrack.addView(miniFill, new LinearLayout.LayoutParams(0, -1, fillWeight));
                if (fillWeight < 1000) {
                    miniTrack.addView(new View(ctx), new LinearLayout.LayoutParams(0, -1, 1000 - fillWeight));
                }
                LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(-1, dp(2));
                tLp.topMargin = dp(5);
                info.addView(miniTrack, tLp);
            }

            row.addView(info, new LinearLayout.LayoutParams(0, -2, 1));
            return row;
        }
    }

    private final class EpgAdapter extends BaseAdapter {
        @Override public int getCount() { return Math.max(1, shownEpg.size()); }
        @Override public Object getItem(int pos) { return shownEpg.isEmpty() ? null : shownEpg.get(pos); }
        @Override public long getItemId(int pos) { return pos; }

        @Override public View getView(int pos, View convert, ViewGroup parent) {
            if (shownEpg.isEmpty()) {
                TextView empty = TvTheme.text(ctx, "暂无今日节目单", 13.5f, TvTheme.MUTED);
                empty.setPadding(dp(8), dp(24), dp(8), dp(24));
                return empty;
            }
            Playlist.Programme p = shownEpg.get(pos);
            long now = System.currentTimeMillis();
            boolean isLive = p.start <= now && p.end > now;
            boolean isPast = p.end <= now;
            boolean focused = pos == epgIndex && activeCol == COL_EPG;

            LinearLayout row = TvTheme.column(ctx);
            row.setPadding(dp(11), dp(8), dp(11), dp(8));
            if (focused) {
                row.setBackground(TvTheme.focusRowPill(ctx, 10));
            } else if (isLive) {
                row.setBackground(TvTheme.rounded(ctx, TvTheme.BG_ACTIVE, TvTheme.ACCENT_STROKE, 10, 1));
            } else {
                row.setBackgroundColor(Color.TRANSPARENT);
            }

            LinearLayout top = TvTheme.row(ctx);
            top.setGravity(Gravity.CENTER_VERTICAL);
            int timeColor = isLive ? TvTheme.ACCENT_BRIGHT : (isPast ? TvTheme.MUTED_DIM : TvTheme.MUTED);
            TextView time = TvTheme.text(ctx, clock.format(new Date(p.start)) + " – " + clock.format(new Date(p.end)), 11.5f, timeColor);
            time.setFontFeatureSettings("tnum");
            top.addView(time, new LinearLayout.LayoutParams(0, -2, 1));
            if (isLive) {
                TextView tag = TvTheme.text(ctx, "● 正在播出", 10.5f, TvTheme.ACCENT_BRIGHT);
                tag.setTypeface(TvTheme.BOLD);
                top.addView(tag);
            }
            row.addView(top);

            int titleColor = (isLive || focused) ? TvTheme.INK : (isPast ? TvTheme.MUTED_DIM : TvTheme.INK_SOFT);
            TextView title = TvTheme.text(ctx, p.title, 13.5f, titleColor);
            if (isLive || focused) title.setTypeface(TvTheme.MEDIUM);
            LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(-1, -2);
            tLp.topMargin = dp(2);
            row.addView(title, tLp);
            return row;
        }
    }

    private int dp(int n) {
        return TvTheme.dp(ctx, n);
    }
}
