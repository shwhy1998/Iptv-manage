package com.tvlab.tv;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputType;
import android.util.Log;
import android.view.*;
import android.widget.*;
import java.io.File;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * TVLab TV 主界面（与 TVLab Server 深度融合）：
 * - 免填地址：UDP 18788 局域网自动发现 + 6 位配对码一键绑定（PairingOverlayView）
 * - 原生协议：/tv/bootstrap 按电视下发分组与策略、/tv/epg.json 秒载节目单、/tv/events SSE 实时热更新
 * - 实时心跳：/tv/heartbeat 汇报在线与当前播放频道，管理台概览页实时可见
 * - 内网 OTA：/tv/version + /tv/app.apk 局域网高速下载与 SHA-256 校验安装
 * - 兼容独立 M3U 模式与手机浏览器配源，保留全硬解 4K + FFmpeg 音频内核
 */
public final class MainActivity extends Activity {
    private static final int[] REFRESH_HOURS = {0, 1, 3, 6, 12, 24};
    private static final long HEARTBEAT_INTERVAL_MS = 20_000L;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService netPool = Executors.newCachedThreadPool();

    private TvPrefs prefs;
    private LogoLoader logoLoader;
    private CatalogueCache cache;
    private CatalogueRepository catalogue;
    private PlayerController playerController;

    private FrameLayout root;
    private SurfaceView video;
    private TextView statusPill;
    private TextView digitHud;
    private InfoBarView infoBar;
    private ChannelDrawerView drawer;
    private ControlPanelView controlPanel;
    private TimeOverlayView timeOverlay;
    private PairingOverlayView pairingView;
    private WebConfigServer webConfigServer;
    private DebugApiServer debugApiServer;

    private Playlist playlist;
    private Playlist.Channel playing;
    private Playlist.Line playingLine;

    private String serverUrl = "";
    private String activeSource = "";
    private final ServerSync sync = new ServerSync();
    private boolean started;
    private int session;
    private int heartbeatId;
    private String heartbeatUrl = "";
    private String eventsUrl = "";
    private String appVersion = "1.0.0";
    private TvPolicy remotePolicy = new TvPolicy();
    private TvLabClient.ApkInfo pendingUpdate;
    private TvLabClient.EventStream eventStream;

    private long lastRefreshFinished;
    private long lastBackPressed;
    private boolean refreshFailed;
    private boolean reportRefresh;
    private boolean otaDownloading;

    private final StringBuilder digitBuffer = new StringBuilder();

    private final Runnable refreshClock = this::checkRefresh;
    private final Runnable heartbeatTick = this::sendHeartbeatAsync;
    private final Runnable hideInfo = () -> {
        infoBar.hide();
        if (timeOverlay != null) timeOverlay.setInfoVisible(false);
    };
    private final Runnable commitDigits = this::applyDigitJump;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().getDecorView().setSystemUiVisibility(5894);

        appVersion = resolveAppVersion();
        prefs = new TvPrefs(this);
        remotePolicy = prefs.cachedPolicy();
        logoLoader = new LogoLoader(this, dp(144));
        cache = new CatalogueCache(getCacheDir());
        catalogue = new CatalogueRepository(cache);

        root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);

        video = new SurfaceView(this);
        root.addView(video, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));

        statusPill = TvTheme.text(this, "", 16, TvTheme.INK);
        statusPill.setTypeface(TvTheme.MEDIUM);
        statusPill.setGravity(Gravity.CENTER);
        statusPill.setPadding(dp(22), dp(10), dp(22), dp(10));
        statusPill.setBackground(TvTheme.rounded(this, TvTheme.BG_GLASS, TvTheme.DIVIDER, 999, 1));
        statusPill.setVisibility(View.GONE);
        root.addView(statusPill, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));

        digitHud = TvTheme.text(this, "", 42, TvTheme.INK);
        digitHud.setTypeface(TvTheme.BOLD);
        digitHud.setFontFeatureSettings("tnum");
        digitHud.setPadding(dp(22), dp(10), dp(22), dp(10));
        digitHud.setBackground(TvTheme.rounded(this, TvTheme.BG_GLASS, TvTheme.ACCENT, 14, 2));
        FrameLayout.LayoutParams hudLp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.RIGHT);
        hudLp.topMargin = dp(28);
        hudLp.rightMargin = dp(32);
        digitHud.setVisibility(View.GONE);
        root.addView(digitHud, hudLp);

        infoBar = new InfoBarView(this, root, logoLoader);
        drawer = new ChannelDrawerView(this, root, logoLoader);
        timeOverlay = new TimeOverlayView(this, root);

        controlPanel = new ControlPanelView(this, root, new ControlPanelView.Listener() {
            @Override public void onSelectLine(Playlist.Line line) {
                if (playing != null) {
                    tune(playing, line, false);
                    refreshControlPanel();
                }
            }

            @Override public void onCycleAspect() {
                TvTheme.AspectMode next = prefs.aspectMode().next();
                prefs.setAspectMode(next);
                remotePolicy.aspectRatio = "auto";
                playerController.setAspectMode(next);
                refreshControlPanel();
            }

            @Override public void onToggleFavorite() {
                if (playing == null) return;
                prefs.toggleFavorite(playing);
                drawer.updateData(playlist, playing, prefs.favorites());
                refreshControlPanel();
                if (infoBar.isVisible()) renderInfo();
            }

            @Override public void onToggleSoftwareFallback() {
                boolean next = !prefs.allowSoftwareFallback();
                prefs.setAllowSoftwareFallback(next);
                playerController.setAllowSoftwareFallback(next);
                refreshControlPanel();
            }

            @Override public void onCycleRefreshInterval() {
                int cur = prefs.refreshIntervalHours();
                int idx = 0;
                for (int i = 0; i < REFRESH_HOURS.length; i++) {
                    if (REFRESH_HOURS[i] == cur) { idx = i; break; }
                }
                prefs.setRefreshIntervalHours(REFRESH_HOURS[(idx + 1) % REFRESH_HOURS.length]);
                refreshControlPanel();
            }

            @Override public void onToggleRefreshOnLaunch() {
                prefs.setRefreshOnLaunch(!prefs.refreshOnLaunch());
                refreshControlPanel();
            }

            @Override public void onToggleBootAutoStart() {
                prefs.setAutoStartOnBoot(!prefs.autoStartOnBoot());
                remotePolicy.autoStartOnBoot = "auto";
                refreshControlPanel();
            }

            @Override public void onCycleClockMode() {
                int next = (prefs.clockMode() + 1) % 3;
                prefs.setClockMode(next);
                remotePolicy.showClock = "auto";
                timeOverlay.setMode(next);
                refreshControlPanel();
            }

            @Override public void onRefreshNow() {
                controlPanel.close();
                if (timeOverlay != null) timeOverlay.setSuppressed(false);
                if (!serverUrl.isEmpty()) {
                    reportRefresh = true;
                    syncFromServer(true, true, false);
                    showStatus("正在从 TVLab 同步频道与 EPG…");
                } else if (!activeSource.isEmpty()) {
                    reportRefresh = true;
                    refreshLegacyM3U(true, true, false);
                    showStatus("正在刷新直播源与 EPG…");
                } else {
                    openPairingScreen(false);
                }
            }

            @Override public void onOpenPairing() {
                controlPanel.close();
                openPairingScreen(playlist != null);
            }

            @Override public void onCheckUpdate() {
                controlPanel.close();
                if (timeOverlay != null) timeOverlay.setSuppressed(false);
                checkUpdateNow(true);
            }

            @Override public void onStartOtaUpdate() {
                controlPanel.close();
                if (timeOverlay != null) timeOverlay.setSuppressed(false);
                startOtaDownload();
            }

            @Override public void onClose() {
                if (timeOverlay != null) timeOverlay.setSuppressed(false);
            }
        });

        pairingView = new PairingOverlayView(this, root, appVersion, prefs.clientId(), new PairingOverlayView.Listener() {
            @Override public void onSubmitPair(String serverBaseUrl, String code) {
                performPairing(serverBaseUrl, code);
            }

            @Override public void onRescan() {
                startLanDiscovery();
            }

            @Override public void onOpenManualAddress() {
                openManualServerDialog();
            }

            @Override public void onCancel() {
                if (timeOverlay != null) timeOverlay.setSuppressed(false);
            }
        });

        setContentView(root);

        playerController = new PlayerController(this, root, video, new PlayerController.Callback() {
            @Override public void onStatus(String message) {
                showStatus(message);
            }

            @Override public void onStreamMetaChanged(String res, String fps, String codec) {
                if (infoBar.isVisible()) infoBar.updateMeta(res, fps, codec);
            }

            @Override public void onLineAutoSwitched(Playlist.Channel channel, Playlist.Line newLine) {
                if (channel == playing) {
                    playingLine = newLine;
                    prefs.setLastChannelUrl(newLine.url);
                    int idx = channel.lines.indexOf(newLine);
                    if (idx >= 0) prefs.rememberLineIndex(channel, idx);
                    showInfo(true);
                    scheduleHeartbeatSoon();
                }
            }
        });
        playerController.setAllowSoftwareFallback(prefs.allowSoftwareFallback());
        applyRemotePolicy(remotePolicy, false);

        if (!handlePushIntent(getIntent(), true)) {
            serverUrl = prefs.serverUrl();
            activeSource = prefs.activeSource();
            if (!serverUrl.isEmpty()) {
                syncFromServer(true, true, true);
            } else if (!activeSource.isEmpty()) {
                boolean onLaunch = prefs.refreshOnLaunch();
                refreshLegacyM3U(onLaunch, onLaunch, true);
            } else {
                openPairingScreen(false);
            }
        }
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handlePushIntent(intent, false);
    }

    private boolean handlePushIntent(Intent intent, boolean onCreate) {
        if (intent == null) return false;

        // 支持 ADB / 自动化直接传入 server_url + pair_code（或免配直连 server_url）
        String pushedServer = intent.getStringExtra("server_url");
        String pushedCode = intent.getStringExtra("pair_code");
        if (pushedServer != null && !pushedServer.trim().isEmpty()) {
            String base = TvLabClient.normalizeServerBase(pushedServer);
            if (!base.isEmpty()) {
                if (pushedCode != null && pushedCode.trim().length() == 6) {
                    openPairingScreen(false);
                    pairingView.setManualServer(base);
                    performPairing(base, pushedCode.trim());
                } else {
                    activateServer(base);
                }
                return true;
            }
        }

        String pushedUrl = intent.getStringExtra("playlist_url");
        boolean saveSource = intent.getBooleanExtra("save_source", false);
        boolean autoRefresh = intent.getBooleanExtra("auto_refresh", false);
        boolean refreshNow = intent.getBooleanExtra("refresh_now", false);

        if (pushedUrl != null && !pushedUrl.trim().isEmpty()) {
            String normalized = normalizeUrl(pushedUrl.trim());
            if (normalized != null) {
                if (saveSource) {
                    prefs.upsertSource(normalized);
                    prefs.setActiveSource(normalized);
                }
                Toast.makeText(this, "已收到推送直播源", Toast.LENGTH_SHORT).show();
                activateLegacySource(normalized, autoRefresh || !onCreate);
                return true;
            }
        }
        if (refreshNow) {
            if (!serverUrl.isEmpty()) {
                reportRefresh = true;
                syncFromServer(true, true, false);
                Toast.makeText(this, "正在同步 TVLab 频道与 EPG", Toast.LENGTH_SHORT).show();
                return true;
            } else if (!activeSource.isEmpty()) {
                reportRefresh = true;
                refreshLegacyM3U(true, true, false);
                Toast.makeText(this, "正在远程刷新直播源", Toast.LENGTH_SHORT).show();
                return true;
            }
        }
        return false;
    }

    @Override protected void onStart() {
        super.onStart();
        started = true;
        playerController.open();
        timeOverlay.start();
        handler.postDelayed(refreshClock, 60_000);
        if (!serverUrl.isEmpty()) {
            startEventStream();
            scheduleHeartbeatSoon();
        }
        if ((getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
            if (debugApiServer == null) {
                debugApiServer = new DebugApiServer(new DebugApiServer.Bridge() {
                    @Override public String getStatusJson() { return playerController.statusJson(); }
                    @Override public PlayerController.TuneConfig getConfig() { return playerController.config(); }
                    @Override public String applyConfig(PlayerController.TuneConfig cfg, boolean reload) {
                        playerController.applyConfig(cfg, reload);
                        return playerController.statusJson();
                    }
                    @Override public String tuneByQuery(String query, int lineIdx) {
                        return debugTuneByQuery(query, lineIdx);
                    }
                    @Override public String reloadPlayer() {
                        playerController.reload();
                        return playerController.statusJson();
                    }
                });
            }
            debugApiServer.start();
        }
    }

    @Override protected void onStop() {
        started = false;
        session++;
        heartbeatId++;
        handler.removeCallbacks(refreshClock);
        handler.removeCallbacks(heartbeatTick);
        stopEventStream();
        timeOverlay.stop();
        if (webConfigServer != null) webConfigServer.stop();
        if (debugApiServer != null) debugApiServer.stop();
        playerController.release();
        super.onStop();
    }

    @Override protected void onDestroy() {
        sync.reset();
        handler.removeCallbacksAndMessages(null);
        stopEventStream();
        if (webConfigServer != null) webConfigServer.stop();
        if (debugApiServer != null) debugApiServer.stop();
        netPool.shutdownNow();
        catalogue.close();
        logoLoader.close();
        super.onDestroy();
    }

    // ==================== TVLab 自动发现、配对与原生同步 ====================

    private void openPairingScreen(boolean allowDismiss) {
        drawer.close();
        controlPanel.close();
        hideInfo.run();
        if (timeOverlay != null) timeOverlay.setSuppressed(true);
        showStatus("");
        pairingView.open(serverUrl, allowDismiss);
        startLanDiscovery();
    }

    private void startLanDiscovery() {
        pairingView.setScanning();
        netPool.execute(() -> {
            List<TvDiscovery.ServerCandidate> found = TvDiscovery.discover(this, 1800);
            handler.post(() -> {
                if (!isDestroyed()) pairingView.setDiscovered(found);
            });
        });
    }

    private void performPairing(String baseUrl, String code) {
        pairingView.setBusy(true, "正在与 TVLab 管理台配对…");
        String cid = prefs.clientId();
        String devName = prefs.deviceName();
        if (devName.isEmpty()) devName = Build.MODEL != null ? Build.MODEL : "TVLab TV";
        String model = (Build.MANUFACTURER != null ? Build.MANUFACTURER + " " : "") + (Build.MODEL != null ? Build.MODEL : "");
        String finalDevName = devName;
        netPool.execute(() -> {
            try {
                TvLabClient.PairResult res = TvLabClient.pair(baseUrl, code, cid, finalDevName, model.trim(), appVersion);
                handler.post(() -> {
                    if (isDestroyed()) return;
                    prefs.setServerUrl(baseUrl);
                    prefs.setDeviceName(res.deviceName);
                    prefs.savePolicy(res.policy);
                    applyRemotePolicy(res.policy, false);
                    pairingView.close();
                    if (timeOverlay != null) timeOverlay.setSuppressed(false);
                    Toast.makeText(this, "配对成功 · 已接入 " + shortHost(baseUrl), Toast.LENGTH_SHORT).show();
                    activateServer(baseUrl);
                });
            } catch (Exception err) {
                handler.post(() -> {
                    if (isDestroyed()) return;
                    pairingView.setBusy(false, "");
                    pairingView.setFeedback("配对失败：" + err.getMessage(), true);
                });
            }
        });
    }

    private void resetServerSession() {
        session++;
        heartbeatId++;
        handler.removeCallbacks(heartbeatTick);
        stopEventStream();
        sync.reset();
        pendingUpdate = null;
        eventsUrl = "";
        heartbeatUrl = "";
    }

    private void activateServer(String baseUrl) {
        resetServerSession();
        serverUrl = baseUrl;
        prefs.setServerUrl(baseUrl);
        eventsUrl = baseUrl + "/tv/events";
        heartbeatUrl = baseUrl + "/tv/heartbeat";
        playlist = null;
        playing = null;
        playingLine = null;
        playerController.stop();
        syncFromServer(true, true, true);
        startEventStream();
    }

    private void syncFromServer(boolean fetchChannels, boolean fetchEpg, boolean readCache) {
        if (serverUrl.isEmpty()) return;
        final String base = serverUrl;
        final String cid = prefs.clientId();
        final String cacheKey = "tvlab:" + base + ":" + cid;
        final int id = sync.begin(fetchChannels);
        if (id == 0) return;
        final Playlist existing = playlist;
        if (playlist == null) showStatus("正在连接 TVLab 管理台…");

        netPool.execute(() -> {
            Playlist latest = existing;
            if (readCache) {
                synchronized (cache) {
                    if (!sync.current(id)) return;
                    latest = cache.read(cacheKey);
                }
            }
            if (readCache && latest != null) {
                publishCatalogue(id, latest);
            }
            boolean failed = false;
            String epgJsonEndpoint = base + "/tv/epg.json";
            try {
                if (fetchChannels || latest == null) {
                    TvLabClient.BootstrapResult boot = TvLabClient.fetchBootstrap(base, cid);
                    if (boot.epgJsonUrl != null && !boot.epgJsonUrl.isEmpty()) epgJsonEndpoint = boot.epgJsonUrl;
                    if (!sync.current(id)) return;
                    if (!boot.playlist.channels.isEmpty() && latest != null && !latest.guide.isEmpty()) {
                        boot.playlist.guide.putAll(latest.guide);
                    }
                    latest = boot.playlist;
                    final TvPolicy nextPolicy = boot.policy;
                    final TvLabClient.ApkInfo apkInfo = boot.apk;
                    handler.post(() -> {
                        if (isDestroyed() || !sync.current(id)) return;
                        if (boot.eventsUrl != null && !boot.eventsUrl.isEmpty()) eventsUrl = boot.eventsUrl;
                        if (boot.heartbeatUrl != null && !boot.heartbeatUrl.isEmpty()) heartbeatUrl = boot.heartbeatUrl;
                        prefs.savePolicy(nextPolicy);
                        applyRemotePolicy(nextPolicy, true);
                        handleApkInfo(apkInfo, false);
                        applyCatalogue(boot.playlist);
                        sync.applied(id, boot.revision);
                    });
                    saveServerCache(id, cacheKey, latest);
                }
                if (fetchEpg && latest != null && !latest.channels.isEmpty() && sync.current(id)) {
                    try {
                        Map<String, List<Playlist.Programme>> epgMap = TvLabClient.fetchEpgJson(epgJsonEndpoint);
                        if (!epgMap.isEmpty()) {
                            Playlist updated = new Playlist();
                            updated.channels.addAll(latest.channels);
                            updated.guideUrl = latest.guideUrl;
                            updated.guide.putAll(epgMap);
                            latest = updated;
                            publishCatalogue(id, latest);
                            saveServerCache(id, cacheKey, latest);
                        }
                    } catch (Exception epgErr) {
                        Log.w("TVLabSync", "EPG JSON fetch failed", epgErr);
                    }
                }
            } catch (Exception err) {
                failed = true;
                Log.w("TVLabSync", "Bootstrap sync failed", err);
            }

            final boolean isFailed = failed;
            handler.post(() -> {
                if (isDestroyed() || !sync.current(id)) return;
                lastRefreshFinished = SystemClock.elapsedRealtime();
                refreshFailed = isFailed;
                if (playlist == null) {
                    showStatus(isFailed ? "无法连接 TVLab 管理台，按菜单键检查设置" : "");
                } else {
                    clearSyncStatus();
                }
                if (reportRefresh) {
                    reportRefresh = false;
                    Toast.makeText(this, isFailed ? "同步失败，请检查网络" : "频道与 EPG 已同步", Toast.LENGTH_SHORT).show();
                }
                boolean refreshEpg = sync.finish(id);
                if (isFailed) scheduleHeartbeat(HEARTBEAT_INTERVAL_MS);
                else scheduleHeartbeatSoon();
                if (refreshEpg && playlist != null && !playlist.channels.isEmpty()) syncFromServer(false, true, false);
            });
        });
    }

    private void saveServerCache(int id, String key, Playlist latest) {
        synchronized (cache) {
            if (!sync.current(id)) return;
            if (latest.channels.isEmpty()) cache.clear();
            else cache.write(key, latest);
        }
    }

    private void startEventStream() {
        stopEventStream();
        if (!started || serverUrl.isEmpty()) return;
        final int generation = session;
        String url = (eventsUrl != null && !eventsUrl.isEmpty()) ? eventsUrl : (serverUrl + "/tv/events");
        eventStream = new TvLabClient.EventStream(url, (type, rev) -> handler.post(() -> {
            if (!started || isDestroyed() || generation != session) return;
            if ("hello".equals(type)) {
                if (sync.needsChannels(rev)) {
                    syncFromServer(true, true, false);
                }
                return;
            }
            if ("epg".equals(type)) {
                syncFromServer(false, true, false);
            } else if ("apk".equals(type)) {
                checkUpdateNow(false);
            } else {
                syncFromServer(true, true, false);
            }
        }));
        eventStream.start();
    }

    private void stopEventStream() {
        if (eventStream != null) {
            eventStream.stop();
            eventStream = null;
        }
    }

    private void scheduleHeartbeatSoon() {
        scheduleHeartbeat(500L);
    }

    private void scheduleHeartbeat(long delay) {
        handler.removeCallbacks(heartbeatTick);
        if (started && !serverUrl.isEmpty()) handler.postDelayed(heartbeatTick, delay);
    }

    private void sendHeartbeatAsync() {
        handler.removeCallbacks(heartbeatTick);
        if (!started || serverUrl.isEmpty() || isDestroyed()) return;
        final int tick = ++heartbeatId;
        final int generation = sync.requestId();
        final String url = (heartbeatUrl != null && !heartbeatUrl.isEmpty()) ? heartbeatUrl : (serverUrl + "/tv/heartbeat");
        final String cid = prefs.clientId();
        final String devName = prefs.deviceName().isEmpty() ? (Build.MODEL != null ? Build.MODEL : "TVLab TV") : prefs.deviceName();
        final String model = (Build.MANUFACTURER != null ? Build.MANUFACTURER + " " : "") + (Build.MODEL != null ? Build.MODEL : "");
        final Playlist.Channel ch = playing;
        final Playlist.Line ln = playingLine;

        netPool.execute(() -> {
            try {
                TvLabClient.HeartbeatResult res = TvLabClient.sendHeartbeat(url, cid, devName, model.trim(), appVersion, ch, ln);
                handler.post(() -> {
                    if (!started || isDestroyed() || tick != heartbeatId || !sync.current(generation)) return;
                    if (sync.loading()) return;
                    prefs.savePolicy(res.policy);
                    applyRemotePolicy(res.policy, true);
                    if (sync.needsChannels(res.revision)) {
                        syncFromServer(true, true, false);
                    }
                    if (!res.apkVersion.isEmpty() && OtaUpdater.isNewerVersion(res.apkVersion, appVersion)
                        && (pendingUpdate == null || !res.apkVersion.equals(pendingUpdate.version))) {
                        checkUpdateNow(false);
                    }
                });
            } catch (Exception ignored) {
            } finally {
                handler.post(() -> {
                    if (started && tick == heartbeatId) scheduleHeartbeat(HEARTBEAT_INTERVAL_MS);
                });
            }
        });
    }

    private void applyRemotePolicy(TvPolicy policy, boolean updateLivePlayer) {
        this.remotePolicy = policy == null ? new TvPolicy() : policy;
        infoBar.setDisplayPolicy(remotePolicy.effectiveShowLogo(), remotePolicy.effectiveShowEpgProgress());
        drawer.setDisplayPolicy(remotePolicy.effectiveShowLogo(), remotePolicy.effectiveShowEpgProgress());
        timeOverlay.setMode(remotePolicy.effectiveClockMode(prefs));
        if (playerController != null) {
            playerController.setAspectMode(remotePolicy.effectiveAspect(prefs));
            playerController.setAutoSwitchLine(remotePolicy.effectiveAutoSwitchLine());
            if (updateLivePlayer) {
                playerController.setAudioMode(remotePolicy.effectiveAudioMode());
            }
        }
        refreshControlPanel();
    }

    // ==================== 内网 OTA 更新 ====================

    private void checkUpdateNow(boolean userInitiated) {
        if (serverUrl.isEmpty()) {
            if (userInitiated) Toast.makeText(this, "请先配对 TVLab 管理台", Toast.LENGTH_SHORT).show();
            return;
        }
        final String base = serverUrl;
        final int generation = session;
        netPool.execute(() -> {
            try {
                TvLabClient.ApkInfo info = TvLabClient.fetchHostedApk(base);
                handler.post(() -> {
                    if (!isDestroyed() && started && generation == session) handleApkInfo(info, userInitiated);
                });
            } catch (Exception err) {
                if (userInitiated) {
                    handler.post(() -> Toast.makeText(this, "检查更新失败：" + err.getMessage(), Toast.LENGTH_SHORT).show());
                }
            }
        });
    }

    private void handleApkInfo(TvLabClient.ApkInfo info, boolean userInitiated) {
        if (info != null && OtaUpdater.isNewerVersion(info.version, appVersion)) {
            boolean firstNotice = pendingUpdate == null || !info.version.equals(pendingUpdate.version);
            pendingUpdate = info;
            refreshControlPanel();
            if (userInitiated) {
                startOtaDownload();
            } else if (firstNotice) {
                Toast.makeText(this, "发现 TVLab v" + info.version + "，按菜单键可一键内网升级", Toast.LENGTH_LONG).show();
            }
        } else {
            pendingUpdate = null;
            refreshControlPanel();
            if (userInitiated) {
                Toast.makeText(this, "当前已是最新版本 v" + appVersion, Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void startOtaDownload() {
        if (pendingUpdate == null || otaDownloading) return;
        otaDownloading = true;
        final TvLabClient.ApkInfo target = pendingUpdate;
        showStatus("正在内网下载 TVLab v" + target.version + "…");
        OtaUpdater.downloadAndVerify(this, target, new OtaUpdater.Listener() {
            @Override public void onProgress(int percent) {
                handler.post(() -> {
                    if (!isDestroyed()) showStatus("正在下载 TVLab v" + target.version + " (" + percent + "%)");
                });
            }

            @Override public void onReady(File apkFile) {
                handler.post(() -> {
                    otaDownloading = false;
                    if (isDestroyed()) return;
                    showStatus("");
                    try {
                        OtaUpdater.promptInstall(MainActivity.this, apkFile);
                    } catch (Exception err) {
                        Toast.makeText(MainActivity.this, "启动安装界面失败：" + err.getMessage(), Toast.LENGTH_LONG).show();
                    }
                });
            }

            @Override public void onError(String message) {
                handler.post(() -> {
                    otaDownloading = false;
                    if (isDestroyed()) return;
                    showStatus("");
                    Toast.makeText(MainActivity.this, message, Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    private void openManualServerDialog() {
        Dialog dialog = makeGlassDialog();
        LinearLayout body = makeGlassBody("手动输入 TVLab 服务地址");
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setTextColor(TvTheme.INK);
        input.setHintTextColor(TvTheme.MUTED);
        input.setTextSize(16);
        input.setPadding(dp(12), dp(8), dp(12), dp(8));
        input.setBackground(TvTheme.focusableRow(this, 10));
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        input.setHint("例如 192.168.1.10:8787");
        input.setText(serverUrl);
        body.addView(input, new LinearLayout.LayoutParams(-1, dp(46)));

        TextView useForPair = makeGlassButton("填入并继续配对", () -> {
            String base = TvLabClient.normalizeServerBase(input.getText().toString().trim());
            if (base.isEmpty()) {
                input.setError("请输入有效的 HTTP 地址");
                return;
            }
            dialog.dismiss();
            pairingView.setManualServer(base);
        });
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(-1, dp(44));
        lp1.topMargin = dp(10);
        body.addView(useForPair, lp1);

        TextView directConnect = makeGlassButton("免配对直连此服务端", () -> {
            String base = TvLabClient.normalizeServerBase(input.getText().toString().trim());
            if (base.isEmpty()) {
                input.setError("请输入有效的 HTTP 地址");
                return;
            }
            dialog.dismiss();
            pairingView.close();
            if (timeOverlay != null) timeOverlay.setSuppressed(false);
            activateServer(base);
        });
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(-1, dp(44));
        lp2.topMargin = dp(6);
        body.addView(directConnect, lp2);

        TextView legacyM3u = makeGlassButton("使用独立 M3U 源 / 手机网页配源", () -> {
            dialog.dismiss();
            openSourceManager();
        });
        legacyM3u.setTextColor(TvTheme.MUTED);
        body.addView(legacyM3u, lp2);

        showGlassDialog(dialog, body, dp(460));
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE |
            WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
    }

    // ==================== 独立 M3U 兼容模式 ====================

    private void refreshLegacyM3U(boolean refreshList, boolean refreshGuide, boolean readCache) {
        if (sync.loading() || activeSource.isEmpty()) return;
        int id = sync.begin(true);
        String source = activeSource;
        Playlist existing = playlist;
        if (existing == null) showStatus("正在加载直播源…");
        catalogue.refresh(source, existing, refreshList, refreshGuide, readCache, new CatalogueRepository.Listener() {
            @Override public void onCatalogue(Playlist loaded) {
                publishCatalogue(id, loaded);
            }

            @Override public void onComplete(String result, boolean failed) {
                handler.post(() -> {
                    if (isDestroyed() || !sync.current(id)) return;
                    sync.finish(id);
                    lastRefreshFinished = SystemClock.elapsedRealtime();
                    refreshFailed = failed;
                    if (playlist == null) showStatus("直播源读取失败");
                    else clearSyncStatus();
                    if (reportRefresh) {
                        if (!refreshList || !refreshGuide) refreshLegacyM3U(true, true, false);
                        else {
                            reportRefresh = false;
                            Toast.makeText(MainActivity.this, result, Toast.LENGTH_SHORT).show();
                        }
                    }
                });
            }
        });
    }

    private void activateLegacySource(String source, boolean forceRefresh) {
        if (serverUrl.isEmpty() && source.equals(activeSource) && playlist != null && !forceRefresh) return;
        resetServerSession();
        serverUrl = "";
        prefs.setServerUrl("");
        prefs.setActiveSource(source);
        activeSource = source;
        reportRefresh = false;
        lastRefreshFinished = 0;
        refreshFailed = false;
        drawer.close();
        controlPanel.close();
        pairingView.close();
        hideInfo.run();
        playlist = null;
        playing = null;
        playingLine = null;
        playerController.stop();
        if (source.isEmpty()) {
            catalogue.clearCache();
            openPairingScreen(false);
        } else {
            refreshLegacyM3U(true, true, !forceRefresh);
        }
    }

    // ==================== 频道播放与调试 ====================

    private String debugTuneByQuery(String query, int lineIdx) {
        if (playlist == null || playlist.channels.isEmpty()) return "{\"error\":\"playlist empty\"}";
        Playlist.Channel target = null;
        String q = query == null ? "" : query.trim();
        try {
            int num = Integer.parseInt(q);
            for (Playlist.Channel c : playlist.channels) {
                if (c.number == num) { target = c; break; }
            }
        } catch (NumberFormatException ignored) {}
        if (target == null && !q.isEmpty()) {
            String ql = q.toLowerCase(Locale.ROOT);
            for (Playlist.Channel c : playlist.channels) {
                if (c.name != null && c.name.toLowerCase(Locale.ROOT).contains(ql)) {
                    target = c;
                    break;
                }
            }
        }
        if (target == null) return "{\"error\":\"channel not found\"}";
        int idx = Math.max(0, Math.min(lineIdx, target.lines.size() - 1));
        tune(target, target.lines.get(idx), false);
        return playerController.statusJson();
    }

    private void publishCatalogue(int id, Playlist loaded) {
        handler.post(() -> {
            if (!isDestroyed() && sync.current(id) && loaded != null) applyCatalogue(loaded);
        });
    }

    private void applyCatalogue(Playlist loaded) {
        if (loaded.channels.isEmpty()) {
            playerController.stop();
            playing = null;
            playingLine = null;
            playlist = loaded;
            hideInfo.run();
            drawer.close();
            drawer.updateData(playlist, null, prefs.favorites());
            refreshControlPanel();
            showStatus("暂无可播频道，请检查管理台的频道与可见分组");
            return;
        }
        String previous = playingLine == null ? prefs.lastChannelUrl() : playingLine.url;
        Playlist.Channel channel = loaded.channels.get(0);
        Playlist.Line line = channel.lines.get(prefs.rememberedLineIndex(channel));
        matchingLine: for (Playlist.Channel entry : loaded.channels) {
            for (Playlist.Line candidate : entry.lines) {
                if (previous.equals(candidate.url)) {
                    channel = entry;
                    line = candidate;
                    if (playing != null && !playing.serverId.isEmpty() && playing.serverId.equals(entry.serverId)) break matchingLine;
                }
            }
        }
        playlist = loaded;
        if (playingLine == null || !playingLine.url.equals(line.url)) {
            tune(channel, line, false);
        } else {
            playerController.updatePlayingChannel(channel, line);
            playing = channel;
            playingLine = line;
            if (infoBar.isVisible()) renderInfo();
            refreshControlPanel();
        }
        drawer.updateData(playlist, playing, prefs.favorites());
    }

    private void checkRefresh() {
        long now = SystemClock.elapsedRealtime();
        if (!serverUrl.isEmpty()) {
            // 服务端模式有 SSE + 心跳兜底，每 3 小时静默兜底同步一次 EPG
            if (now - lastRefreshFinished >= 3L * 3_600_000L && !sync.loading()) {
                syncFromServer(false, true, false);
            }
        } else {
            int hours = prefs.refreshIntervalHours();
            if (CatalogueRepository.refreshDue(hours, lastRefreshFinished, refreshFailed, now)) {
                refreshLegacyM3U(true, true, false);
            }
        }
        handler.postDelayed(refreshClock, 60_000);
    }

    private void tune(Playlist.Channel channel, boolean debounce) {
        if (channel == null || channel.lines.isEmpty()) return;
        Playlist.Line line = (channel == playing && playingLine != null)
            ? playingLine
            : channel.lines.get(prefs.rememberedLineIndex(channel));
        tune(channel, line, debounce);
    }

    private void tune(Playlist.Channel channel, Playlist.Line line, boolean debounce) {
        playing = channel;
        playingLine = line;
        prefs.setLastChannelUrl(line.url);
        int idx = channel.lines.indexOf(line);
        if (idx >= 0) prefs.rememberLineIndex(channel, idx);
        playerController.play(channel, line, debounce);
        showInfo(true);
        scheduleHeartbeatSoon();
    }

    private void stepChannel(int delta) {
        if (playlist == null || playlist.channels.isEmpty()) return;
        int effectiveDelta = remotePolicy.isReverseChannelOrder() ? -delta : delta;
        int cur = playing == null ? 0 : playlist.channels.indexOf(playing);
        int next = (cur + effectiveDelta + playlist.channels.size()) % playlist.channels.size();
        tune(playlist.channels.get(next), true);
    }

    private void quickNextLine() {
        if (playing == null || playing.lines.size() <= 1) {
            showInfo(true);
            return;
        }
        int idx = playing.lines.indexOf(playingLine);
        int next = (idx + 1) % playing.lines.size();
        Playlist.Line target = playing.lines.get(next);
        tune(playing, target, false);
    }

    private void showInfo(boolean autoHide) {
        if (playing == null) return;
        renderInfo();
        infoBar.show();
        if (timeOverlay != null) timeOverlay.setInfoVisible(true);
        handler.removeCallbacks(hideInfo);
        if (autoHide) handler.postDelayed(hideInfo, remotePolicy.effectiveOsdTimeoutMs());
    }

    private void renderInfo() {
        infoBar.bind(playlist, playing, playingLine, prefs.isFavorite(playing),
            playerController.metaRes(), playerController.metaFps(), playerController.metaCodec());
    }

    private void refreshControlPanel() {
        if (controlPanel != null && controlPanel.isOpen()) {
            controlPanel.refresh(playing, playingLine, prefs, remotePolicy, shortHost(serverUrl), pendingUpdate, appVersion);
        }
    }

    private void showStatus(String msg) {
        if (msg == null || msg.isEmpty()) {
            statusPill.setVisibility(View.GONE);
        } else {
            statusPill.setText(msg);
            statusPill.setVisibility(View.VISIBLE);
        }
    }

    private void clearSyncStatus() {
        if (statusPill.getVisibility() != View.VISIBLE) return;
        CharSequence text = statusPill.getText();
        if (text == null) {
            showStatus("");
            return;
        }
        String s = text.toString();
        if (s.startsWith("正在从 TVLab 同步") || s.startsWith("正在连接 TVLab")
            || s.startsWith("正在刷新直播源") || s.startsWith("正在加载直播源")) {
            showStatus("");
        }
    }

    private String resolveAppVersion() {
        try {
            PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
            if (pi != null && pi.versionName != null && !pi.versionName.isEmpty()) return pi.versionName;
        } catch (Exception ignored) {
        }
        return "1.0.0";
    }

    private static String shortHost(String url) {
        if (url == null || url.isEmpty()) return "";
        return url.replaceFirst("^https?://", "");
    }

    private int dp(int n) {
        return TvTheme.dp(this, n);
    }

    private String normalizeUrl(String raw) {
        String url = raw.contains("://") ? raw : "http://" + raw;
        Uri uri = Uri.parse(url);
        if (uri.getHost() == null || !("http".equals(uri.getScheme()) || "https".equals(uri.getScheme()))) {
            return null;
        }
        if (uri.getPath() == null || uri.getPath().isEmpty() || "/".equals(uri.getPath())) {
            url = uri.buildUpon().path("/playlist.m3u").build().toString();
        }
        return url;
    }

    // ==================== 数字键直达 ====================

    private void pushDigit(int digit) {
        if (playlist == null || playlist.channels.isEmpty()) return;
        if (digitBuffer.length() >= 3) digitBuffer.setLength(0);
        digitBuffer.append(digit);
        digitHud.setText(digitBuffer.toString());
        digitHud.setVisibility(View.VISIBLE);
        handler.removeCallbacks(commitDigits);
        handler.postDelayed(commitDigits, 1000);
    }

    private void applyDigitJump() {
        digitHud.setVisibility(View.GONE);
        if (digitBuffer.length() == 0 || playlist == null) return;
        int num;
        try { num = Integer.parseInt(digitBuffer.toString()); }
        catch (NumberFormatException ignored) { digitBuffer.setLength(0); return; }
        digitBuffer.setLength(0);
        if (num >= 1 && num <= playlist.channels.size()) {
            drawer.close();
            tune(playlist.channels.get(num - 1), false);
        }
    }

    // ==================== 手机网页配源与独立 M3U 管理 ====================

    private void openWebConfig() {
        if (webConfigServer == null) {
            webConfigServer = new WebConfigServer(url -> handler.post(() -> {
                String normalized = normalizeUrl(url);
                if (normalized == null) return;
                prefs.upsertSource(normalized);
                prefs.setActiveSource(normalized);
                Toast.makeText(this, "已接收直播源", Toast.LENGTH_SHORT).show();
                activateLegacySource(normalized, true);
            }));
        }
        try {
            webConfigServer.start();
        } catch (Exception e) {
            Toast.makeText(this, "配源服务启动失败：" + e.getMessage(), Toast.LENGTH_LONG).show();
            return;
        }
        Dialog dialog = makeGlassDialog();
        LinearLayout body = makeGlassBody("手机浏览器配源");
        TextView urlText = TvTheme.text(this, webConfigServer.displayUrl(), 24, TvTheme.ACCENT_BRIGHT);
        urlText.setTypeface(TvTheme.BOLD);
        urlText.setPadding(dp(8), dp(14), dp(8), dp(14));
        body.addView(urlText);

        TextView close = makeGlassButton("关闭服务", dialog::dismiss);
        body.addView(close, new LinearLayout.LayoutParams(-1, dp(44)));
        dialog.setOnDismissListener(d -> {
            if (webConfigServer != null) webConfigServer.stop();
        });
        showGlassDialog(dialog, body, dp(420));
        close.requestFocus();
    }

    private void openSourceManager() {
        List<String> sources = prefs.sources();
        Dialog dialog = makeGlassDialog();
        LinearLayout body = makeGlassBody("独立 M3U 源管理");

        ScrollView scroll = new ScrollView(this);
        scroll.setFocusable(false);
        LinearLayout list = TvTheme.column(this);
        scroll.addView(list);

        TextView addBtn = makeGlassButton("＋ 手动添加 M3U 地址", () -> {
            dialog.dismiss();
            openEditSource(null);
        });
        list.addView(addBtn, new LinearLayout.LayoutParams(-1, dp(44)));

        TextView webBtn = makeGlassButton("手机浏览器配源", () -> {
            dialog.dismiss();
            openWebConfig();
        });
        LinearLayout.LayoutParams webLp = new LinearLayout.LayoutParams(-1, dp(44));
        webLp.topMargin = dp(6);
        list.addView(webBtn, webLp);

        for (String src : sources) {
            boolean active = serverUrl.isEmpty() && src.equals(activeSource);
            TextView row = makeGlassButton((active ? "● " : "") + src, () -> {
                dialog.dismiss();
                openSourceActions(src);
            });
            if (active) row.setTextColor(TvTheme.LIVE);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(44));
            lp.topMargin = dp(6);
            list.addView(row, lp);
        }

        body.addView(scroll, new LinearLayout.LayoutParams(-1, Math.min(dp(260), (sources.size() + 1) * dp(52))));
        showGlassDialog(dialog, body, dp(460));
        addBtn.requestFocus();
    }

    private void openSourceActions(String src) {
        Dialog dialog = makeGlassDialog();
        LinearLayout body = makeGlassBody(src);
        TextView use = makeGlassButton("切换为此源", () -> {
            dialog.dismiss();
            activateLegacySource(src, false);
        });
        TextView edit = makeGlassButton("编辑地址", () -> {
            dialog.dismiss();
            openEditSource(src);
        });
        TextView del = makeGlassButton("删除此源", () -> {
            dialog.dismiss();
            List<String> list = prefs.sources();
            list.remove(src);
            prefs.saveSources(list);
            if (src.equals(activeSource)) activateLegacySource(list.isEmpty() ? "" : list.get(0), false);
            openSourceManager();
        });
        del.setTextColor(TvTheme.WARN);

        body.addView(use, new LinearLayout.LayoutParams(-1, dp(44)));
        LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(-1, dp(44));
        gap.topMargin = dp(6);
        body.addView(edit, gap);
        body.addView(del, gap);
        showGlassDialog(dialog, body, dp(420));
        use.requestFocus();
    }

    private void openEditSource(String previous) {
        Dialog dialog = makeGlassDialog();
        LinearLayout body = makeGlassBody(previous == null ? "添加独立 M3U 源" : "编辑直播源");
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setTextColor(TvTheme.INK);
        input.setHintTextColor(TvTheme.MUTED);
        input.setTextSize(16);
        input.setPadding(dp(12), dp(8), dp(12), dp(8));
        input.setBackground(TvTheme.focusableRow(this, 10));
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        input.setHint("http://192.168.1.10:8787/playlist.m3u");
        input.setText(previous == null ? "" : previous);
        body.addView(input, new LinearLayout.LayoutParams(-1, dp(46)));

        TextView save = makeGlassButton("保存并加载", () -> {
            String url = normalizeUrl(input.getText().toString().trim());
            if (url == null) {
                input.setError("请输入有效的 HTTP 地址");
                return;
            }
            dialog.dismiss();
            List<String> sources = prefs.sources();
            int idx = sources.indexOf(previous);
            if (idx >= 0) sources.set(idx, url);
            else sources.add(url);
            prefs.saveSources(sources);
            if (activeSource.isEmpty() || Objects.equals(activeSource, previous)) activateLegacySource(url, true);
            else openSourceManager();
        });
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(-1, dp(44));
        sLp.topMargin = dp(10);
        body.addView(save, sLp);

        showGlassDialog(dialog, body, dp(460));
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE |
            WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
    }

    private Dialog makeGlassDialog() {
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        return dialog;
    }

    private LinearLayout makeGlassBody(String title) {
        LinearLayout body = TvTheme.column(this);
        body.setPadding(dp(20), dp(18), dp(20), dp(18));
        body.setBackground(TvTheme.rounded(this, TvTheme.BG_GLASS, TvTheme.DIVIDER, 16, 1));
        if (title != null && !title.isEmpty()) {
            TextView tv = TvTheme.text(this, title, 18, TvTheme.INK);
            tv.setTypeface(TvTheme.BOLD);
            tv.setPadding(dp(4), 0, dp(4), dp(12));
            body.addView(tv);
            TvTheme.addDivider(this, body, 0);
            View spacer = new View(this);
            body.addView(spacer, new LinearLayout.LayoutParams(-1, dp(10)));
        }
        return body;
    }

    private TextView makeGlassButton(String label, Runnable action) {
        TextView btn = TvTheme.text(this, label, 15, TvTheme.INK);
        btn.setTypeface(TvTheme.MEDIUM);
        btn.setGravity(Gravity.CENTER_VERTICAL);
        btn.setPadding(dp(12), 0, dp(12), 0);
        btn.setBackground(TvTheme.focusableRow(this, 10));
        btn.setFocusable(true);
        btn.setOnClickListener(v -> action.run());
        return btn;
    }

    private void showGlassDialog(Dialog dialog, LinearLayout body, int widthPx) {
        dialog.setContentView(body);
        Window window = dialog.getWindow();
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        window.setDimAmount(0.55f);
        window.setGravity(Gravity.CENTER);
        window.getDecorView().setSystemUiVisibility(root.getSystemUiVisibility() | 5894);
        dialog.show();
        window.setLayout(widthPx, -2);
    }

    // ==================== 5 键电视遥控器分发 ====================

    @Override public boolean onKeyDown(int key, KeyEvent event) {
        if (pairingView.isOpen()) {
            return pairingView.onKeyDown(key, event);
        }
        if (controlPanel.isOpen()) {
            return controlPanel.onKeyDown(key, event);
        }

        if (key >= KeyEvent.KEYCODE_0 && key <= KeyEvent.KEYCODE_9) {
            if (event.getRepeatCount() == 0) pushDigit(key - KeyEvent.KEYCODE_0);
            return true;
        }

        switch (key) {
            case KeyEvent.KEYCODE_MENU:
                if (event.getRepeatCount() == 0) {
                    if (drawer.isOpen()) {
                        Playlist.Channel focused = drawer.focusedChannel();
                        if (focused != null) {
                            boolean added = prefs.toggleFavorite(focused);
                            drawer.updateData(playlist, playing, prefs.favorites());
                            Toast.makeText(this, added ? "★ " + focused.name : "取消收藏", Toast.LENGTH_SHORT).show();
                        }
                    } else {
                        hideInfo.run();
                        if (timeOverlay != null) timeOverlay.setSuppressed(true);
                        controlPanel.open(playing, playingLine, prefs, remotePolicy, shortHost(serverUrl), pendingUpdate, appVersion);
                    }
                }
                return true;

            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
                if (event.getRepeatCount() != 0) return true;
                if (drawer.isOpen()) {
                    if (drawer.isOnGroupColumn()) {
                        drawer.enterChannelColumn();
                    } else {
                        Playlist.Channel ch = drawer.focusedChannel();
                        drawer.close();
                        if (timeOverlay != null) timeOverlay.setSuppressed(false);
                        if (ch != null) tune(ch, false);
                    }
                } else if (playlist != null) {
                    hideInfo.run();
                    if (timeOverlay != null) timeOverlay.setSuppressed(true);
                    drawer.open(playlist, playing, prefs.favorites());
                } else {
                    if (timeOverlay != null) timeOverlay.setSuppressed(true);
                    controlPanel.open(playing, playingLine, prefs, remotePolicy, shortHost(serverUrl), pendingUpdate, appVersion);
                }
                return true;

            case KeyEvent.KEYCODE_DPAD_LEFT:
                if (drawer.isOpen()) {
                    drawer.moveHorizontal(-1);
                } else if (playlist != null) {
                    hideInfo.run();
                    if (timeOverlay != null) timeOverlay.setSuppressed(true);
                    drawer.open(playlist, playing, prefs.favorites());
                } else {
                    if (timeOverlay != null) timeOverlay.setSuppressed(true);
                    controlPanel.open(playing, playingLine, prefs, remotePolicy, shortHost(serverUrl), pendingUpdate, appVersion);
                }
                return true;

            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (drawer.isOpen()) {
                    drawer.moveHorizontal(1);
                } else if (event.getRepeatCount() == 0) {
                    quickNextLine();
                }
                return true;

            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_CHANNEL_UP:
                if (drawer.isOpen()) {
                    drawer.moveVertical(-1);
                } else {
                    stepChannel(-1);
                }
                return true;

            case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_CHANNEL_DOWN:
                if (drawer.isOpen()) {
                    drawer.moveVertical(1);
                } else {
                    stepChannel(1);
                }
                return true;

            case KeyEvent.KEYCODE_BACK:
                if (event.getRepeatCount() != 0) return true;
                if (drawer.isOpen()) {
                    drawer.close();
                    if (timeOverlay != null) timeOverlay.setSuppressed(false);
                } else if (infoBar.isVisible()) {
                    handler.removeCallbacks(hideInfo);
                    hideInfo.run();
                } else {
                    long now = SystemClock.elapsedRealtime();
                    if (now - lastBackPressed < 2000L) {
                        finish();
                    } else {
                        lastBackPressed = now;
                        Toast.makeText(this, "再按一次退出", Toast.LENGTH_SHORT).show();
                    }
                }
                return true;

            default:
                return super.onKeyDown(key, event);
        }
    }
}
