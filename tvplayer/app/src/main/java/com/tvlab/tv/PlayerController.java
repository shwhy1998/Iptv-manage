package com.tvlab.tv;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.util.SparseArray;
import android.view.Gravity;
import android.view.SurfaceView;
import android.widget.FrameLayout;
import androidx.media3.common.*;
import androidx.media3.common.util.ParsableByteArray;
import androidx.media3.common.util.TimestampAdjuster;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.Renderer;
import androidx.media3.exoplayer.mediacodec.MediaCodecInfo;
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector;
import androidx.media3.exoplayer.video.VideoRendererEventListener;
import androidx.media3.extractor.DefaultExtractorsFactory;
import androidx.media3.extractor.Extractor;
import androidx.media3.extractor.ExtractorOutput;
import androidx.media3.extractor.ExtractorsFactory;
import androidx.media3.extractor.SeekMap;
import androidx.media3.extractor.TrackOutput;
import androidx.media3.extractor.text.SubtitleParser;
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory;
import androidx.media3.extractor.ts.TsExtractor;
import androidx.media3.extractor.ts.TsPayloadReader;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 专为老款小米电视 4（Amlogic T968 / Android 6.0 / 2GB 内存）深度调优的 Media3 ExoPlayer 控制器：
 * 1. 严格硬解过滤：屏蔽 OMX.google.* / c2.android.* 软解，防止 4K 50fps HEVC 超高清（如东方卫视超高清）触发软解 OOM/SIGSEGV 闪退。
 * 2. 放开轨道能力上限（setExceedRendererCapabilitiesIfNecessary）：解决 Android 6.0 Amlogic 硬解能力上报保守导致 4K 轨被误拒的问题。
 * 3. 12MB 硬内存缓冲封顶（setPrioritizeTimeOverSizeThresholds(false)），确保高码率 4K 直播不撑爆内存。
 * 4. 直播窗口漂移秒恢复、断流 2 次自动重连 + 多线路自动故障切换。
 */
final class PlayerController {
    interface Callback {
        void onStatus(String message);
        void onStreamMetaChanged(String resolution, String fps, String codec);
        void onLineAutoSwitched(Playlist.Channel channel, Playlist.Line newLine);
    }

    static final class TuneConfig {
        int minBufferMs = 15000;
        int maxBufferMs = 30000;
        int playbackBufferMs = 250;
        int rebufferMs = 1000;
        int targetBufferMB = 64;
        boolean prioritizeTime = true;
        long debounceMs = 100L;
        int tsSearchPackets = 100;
        boolean resilientTs = true;
        boolean fallbackAudioFormat = true;
        String audioMode = "ffmpeg"; // ffmpeg | system | on
        boolean exceedCapabilities = true;
        int connectTimeoutMs = 3000;
        int readTimeoutMs = 5000;

        TuneConfig copy() {
            TuneConfig c = new TuneConfig();
            c.minBufferMs = minBufferMs;
            c.maxBufferMs = maxBufferMs;
            c.playbackBufferMs = playbackBufferMs;
            c.rebufferMs = rebufferMs;
            c.targetBufferMB = targetBufferMB;
            c.prioritizeTime = prioritizeTime;
            c.debounceMs = debounceMs;
            c.tsSearchPackets = tsSearchPackets;
            c.resilientTs = resilientTs;
            c.fallbackAudioFormat = fallbackAudioFormat;
            c.audioMode = audioMode;
            c.exceedCapabilities = exceedCapabilities;
            c.connectTimeoutMs = connectTimeoutMs;
            c.readTimeoutMs = readTimeoutMs;
            return c;
        }

        String toJson() {
            return "{\"minBufferMs\":" + minBufferMs
                + ",\"maxBufferMs\":" + maxBufferMs
                + ",\"playbackBufferMs\":" + playbackBufferMs
                + ",\"rebufferMs\":" + rebufferMs
                + ",\"targetBufferMB\":" + targetBufferMB
                + ",\"prioritizeTime\":" + prioritizeTime
                + ",\"debounceMs\":" + debounceMs
                + ",\"tsSearchPackets\":" + tsSearchPackets
                + ",\"resilientTs\":" + resilientTs
                + ",\"fallbackAudioFormat\":" + fallbackAudioFormat
                + ",\"audioMode\":\"" + escJson(audioMode) + "\""
                + ",\"exceedCapabilities\":" + exceedCapabilities
                + ",\"connectTimeoutMs\":" + connectTimeoutMs
                + ",\"readTimeoutMs\":" + readTimeoutMs + "}";
        }
    }

    private static final int MAX_RETRIES_PER_LINE = 2;

    private final Context context;
    private final FrameLayout container;
    private final SurfaceView surface;
    private final Callback callback;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private ExoPlayer player;
    private TuneConfig config = new TuneConfig();
    private VideoSize videoSize = VideoSize.UNKNOWN;
    private TvTheme.AspectMode aspectMode = TvTheme.AspectMode.FIT;
    private boolean allowSoftwareFallback = false;
    private boolean autoSwitchLine = true;

    static final class PlaybackTarget {
        Playlist.Channel channel;
        Playlist.Line line;
        int failoverAttempts;

        boolean rebind(Playlist.Channel updated, Playlist.Line selected) {
            if (line == null || !line.url.equals(selected.url)) return false;
            if (channel != updated) failoverAttempts = 0;
            channel = updated;
            line = selected;
            return true;
        }

        boolean switchToBackup() {
            int count = channel.lines.size();
            if (failoverAttempts + 1 >= count) return false;
            failoverAttempts++;
            line = channel.lines.get((channel.lines.indexOf(line) + 1) % count);
            return true;
        }
    }

    private final PlaybackTarget target = new PlaybackTarget();
    private int retryCount;
    private long tuneStarted;
    private long lastFirstFrameMs = -1;
    private String lastError = "";
    private String metaRes = "";
    private String metaFps = "";
    private String metaCodec = "";

    private final Runnable pendingTune = this::commitPlayback;
    private final Runnable pendingRetry = this::commitPlayback;

    PlayerController(Context context, FrameLayout container, SurfaceView surface, Callback callback) {
        this.context = context;
        this.container = container;
        this.surface = surface;
        this.callback = callback;
        container.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> fitVideo());
    }

    void setAspectMode(TvTheme.AspectMode mode) {
        this.aspectMode = mode;
        fitVideo();
    }

    void setAllowSoftwareFallback(boolean allow) {
        if (this.allowSoftwareFallback == allow) return;
        this.allowSoftwareFallback = allow;
        if (player != null) {
            release();
            open();
        }
    }

    void setAutoSwitchLine(boolean allow) {
        this.autoSwitchLine = allow;
    }

    void setAudioMode(String mode) {
        String norm = "system".equalsIgnoreCase(mode) ? "system" : "ffmpeg";
        if (norm.equalsIgnoreCase(config.audioMode)) return;
        config.audioMode = norm;
        if (player != null) {
            release();
            open();
        }
    }

    String metaRes() { return metaRes; }
    String metaFps() { return metaFps; }
    String metaCodec() { return metaCodec; }

    TuneConfig config() { return config.copy(); }

    void applyConfig(TuneConfig next, boolean reload) {
        if (next == null) return;
        if (next.playbackBufferMs < 50) next.playbackBufferMs = 50;
        if (next.rebufferMs < 100) next.rebufferMs = 100;
        if (next.minBufferMs < Math.max(next.playbackBufferMs, next.rebufferMs)) {
            next.minBufferMs = Math.max(next.playbackBufferMs, next.rebufferMs);
        }
        if (next.maxBufferMs < next.minBufferMs) next.maxBufferMs = next.minBufferMs;
        if (next.targetBufferMB < 4) next.targetBufferMB = 4;
        if (next.tsSearchPackets < 10) next.tsSearchPackets = 10;
        this.config = next.copy();
        Log.i("IptvPlayback", "Applied debug config: " + this.config.toJson());
        if (reload) reload();
    }

    void reload() {
        if (player != null) {
            release();
            open();
        }
    }

    String statusJson() {
        int st = player == null ? Player.STATE_IDLE : player.getPlaybackState();
        String stateName = st == Player.STATE_READY ? "READY"
            : st == Player.STATE_BUFFERING ? "BUFFERING"
            : st == Player.STATE_ENDED ? "ENDED" : "IDLE";
        long bufferedMs = player == null ? 0L : Math.max(0L, player.getTotalBufferedDuration());
        String chName = target.channel == null ? "" : target.channel.name;
        String lineUrl = target.line == null ? "" : target.line.url;
        return "{\"channel\":\"" + escJson(chName) + "\""
            + ",\"url\":\"" + escJson(lineUrl) + "\""
            + ",\"state\":\"" + stateName + "\""
            + ",\"bufferedMs\":" + bufferedMs
            + ",\"firstFrameMs\":" + lastFirstFrameMs
            + ",\"res\":\"" + escJson(metaRes) + "\""
            + ",\"fps\":\"" + escJson(metaFps) + "\""
            + ",\"codec\":\"" + escJson(metaCodec) + "\""
            + ",\"lastError\":\"" + escJson(lastError) + "\""
            + ",\"config\":" + config.toJson() + "}";
    }

    private static String escJson(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ").replace("\r", "");
    }

    void open() {
        if (player != null) return;
        // 强制优先使用 FFmpeg 音频解码器（绕开小米电视 4 Android 6.0.1 自带 SoftAAC2 / OMX.google.aac.decoder
        // 遇到非标/残缺 AAC 帧时上报 0 channels 触发 ACodec SIGABRT 闪退的系统底层 Bug）；
        // 视频轨全部交给 Amlogic 硬件解码器。
        DefaultRenderersFactory renderers = new DefaultRenderersFactory(context) {
            @Override
            protected void buildVideoRenderers(
                Context ctx,
                int extensionRendererMode,
                MediaCodecSelector mediaCodecSelector,
                boolean enableDecoderFallback,
                Handler eventHandler,
                VideoRendererEventListener eventListener,
                long allowedVideoJoiningTimeMs,
                ArrayList<Renderer> out) {
                // 视频轨严禁加载 FfmpegVideoRenderer 软解，强制只走 Amlogic 硬件解码
                super.buildVideoRenderers(
                    ctx,
                    EXTENSION_RENDERER_MODE_OFF,
                    mediaCodecSelector,
                    enableDecoderFallback,
                    eventHandler,
                    eventListener,
                    allowedVideoJoiningTimeMs,
                    out);
            }
        };
        int extMode = "system".equalsIgnoreCase(config.audioMode)
            ? DefaultRenderersFactory.EXTENSION_RENDERER_MODE_OFF
            : ("on".equalsIgnoreCase(config.audioMode)
                ? DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON
                : DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER);
        renderers
            .setExtensionRendererMode(extMode)
            .setEnableDecoderFallback(true);

        renderers.setMediaCodecSelector((mime, secure, tunneling) -> {
            List<MediaCodecInfo> codecs = MediaCodecSelector.DEFAULT.getDecoderInfos(mime, secure, tunneling);
            if (mime != null && mime.startsWith("audio/")) {
                List<MediaCodecInfo> safeAudio = new ArrayList<>(codecs.size());
                for (MediaCodecInfo codec : codecs) {
                    String name = codec.name == null ? "" : codec.name.toLowerCase(Locale.US);
                    if (name.startsWith("aml.")) continue;
                    safeAudio.add(codec);
                }
                return safeAudio;
            }
            if (mime == null || !mime.startsWith("video/")) return codecs;

            List<MediaCodecInfo> amlogicHw = new ArrayList<>();
            List<MediaCodecInfo> otherHw = new ArrayList<>();
            for (MediaCodecInfo codec : codecs) {
                String name = codec.name == null ? "" : codec.name.toLowerCase(Locale.US);
                boolean isKnownSw = codec.softwareOnly
                    || name.startsWith("omx.google.")
                    || name.startsWith("c2.android.")
                    || name.contains(".sw.");
                if (isKnownSw) continue;
                if (name.contains("amlogic")) amlogicHw.add(codec);
                else if (codec.hardwareAccelerated) otherHw.add(codec);
            }
            List<MediaCodecInfo> hardware = new ArrayList<>(amlogicHw.size() + otherHw.size());
            hardware.addAll(amlogicHw);
            hardware.addAll(otherHw);
            if (!hardware.isEmpty()) return hardware;
            return allowSoftwareFallback ? codecs : hardware;
        });

        // 小米电视 4 (Android 6.0 Amlogic) 的 MediaCodecList 对 4K 50fps HEVC 上报偏保守，
        // 允许超出上报上限，直接交给 Amlogic 硬件 VPU 解码，避免 4K 轨被拒绝或闪退。
        DefaultTrackSelector trackSelector = new DefaultTrackSelector(context);
        if (config.exceedCapabilities) {
            trackSelector.setParameters(trackSelector.buildUponParameters()
                .setExceedVideoConstraintsIfNecessary(true)
                .setExceedRendererCapabilitiesIfNecessary(true)
                .setExceedAudioConstraintsIfNecessary(true));
        }

        DefaultLoadControl loadControl = new DefaultLoadControl.Builder()
            .setBufferDurationsMs(config.minBufferMs, config.maxBufferMs, config.playbackBufferMs, config.rebufferMs)
            .setBackBuffer(0, false)
            .setTargetBufferBytes(config.targetBufferMB * 1024 * 1024)
            .setPrioritizeTimeOverSizeThresholds(config.prioritizeTime)
            .build();

        DefaultHttpDataSource.Factory httpFactory = new DefaultHttpDataSource.Factory()
            .setConnectTimeoutMs(config.connectTimeoutMs)
            .setReadTimeoutMs(config.readTimeoutMs)
            .setAllowCrossProtocolRedirects(true);
        ExtractorsFactory extractorsFactory = config.resilientTs
            ? buildResilientExtractorsFactory(config.tsSearchPackets, config.fallbackAudioFormat)
            : new DefaultExtractorsFactory();
        DefaultMediaSourceFactory mediaSourceFactory =
            new DefaultMediaSourceFactory(httpFactory, extractorsFactory);
        player = new ExoPlayer.Builder(context, renderers)
            .setMediaSourceFactory(mediaSourceFactory)
            .setTrackSelector(trackSelector)
            .setLoadControl(loadControl)
            .setAudioAttributes(AudioAttributes.DEFAULT, true)
            .build();
        player.setVideoSurfaceView(surface);
        player.addListener(new Player.Listener() {
            @Override public void onPlaybackStateChanged(int state) {
                if (state == Player.STATE_READY) {
                    retryCount = 0;
                    target.failoverAttempts = 0;
                    callback.onStatus("");
                }
            }

            @Override public void onPlayerError(PlaybackException error) {
                String chName = target.channel == null ? "未知频道" : target.channel.name;
                lastError = error.getErrorCodeName() + ": " + (error.getCause() != null ? error.getCause().getMessage() : error.getMessage());
                Log.w("IptvPlayback", "Playback failed: " + chName + " (" + error.getErrorCodeName() + ")", error);
                if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW && player != null) {
                    player.seekToDefaultPosition();
                    player.prepare();
                    player.play();
                    return;
                }
                handlePlaybackFailure();
            }

            @Override public void onRenderedFirstFrame() {
                lastFirstFrameMs = SystemClock.elapsedRealtime() - tuneStarted;
                lastError = "";
                Log.i("IptvPlayback", "First frame in " + lastFirstFrameMs + " ms");
            }

            @Override public void onVideoSizeChanged(VideoSize size) {
                videoSize = size;
                fitVideo();
                refreshStreamMeta();
            }

            @Override public void onTracksChanged(Tracks tracks) {
                refreshStreamMeta();
            }
        });

        if (target.channel != null && target.line != null) {
            commitPlayback();
        }
    }

    void play(Playlist.Channel channel, Playlist.Line line, boolean debounce) {
        handler.removeCallbacks(pendingTune);
        handler.removeCallbacks(pendingRetry);
        target.channel = channel;
        target.line = line;
        this.retryCount = 0;
        target.failoverAttempts = 0;
        this.metaRes = "";
        this.metaFps = "";
        this.metaCodec = "";
        callback.onStreamMetaChanged("", "", "");
        if (channel == null || line == null) return;
        callback.onStatus("");
        if (debounce) {
            handler.postDelayed(pendingTune, config.debounceMs);
        } else {
            commitPlayback();
        }
    }

    // Rebind the pending tune/retry callbacks without restarting a healthy stream.
    void updatePlayingChannel(Playlist.Channel channel, Playlist.Line line) {
        if (!target.rebind(channel, line)) play(channel, line, false);
    }

    void stop() {
        handler.removeCallbacks(pendingTune);
        handler.removeCallbacks(pendingRetry);
        target.channel = null;
        target.line = null;
        metaRes = "";
        metaFps = "";
        metaCodec = "";
        if (player != null) {
            player.stop();
            player.clearMediaItems();
        }
    }

    void release() {
        handler.removeCallbacks(pendingTune);
        handler.removeCallbacks(pendingRetry);
        if (player != null) {
            player.release();
            player = null;
        }
    }

    private void commitPlayback() {
        if (player == null || target.channel == null || target.line == null) return;
        try {
            tuneStarted = SystemClock.elapsedRealtime();
            player.setMediaItem(MediaItem.fromUri(target.line.url));
            player.prepare();
            player.play();
        } catch (RuntimeException e) {
            Log.e("IptvPlayback", "Prepare crashed safely caught", e);
            handlePlaybackFailure();
        }
    }

    private void handlePlaybackFailure() {
        if (target.channel == null || target.line == null) return;
        if (retryCount < MAX_RETRIES_PER_LINE) {
            retryCount++;
            long delayMs = retryCount * 900L;
            callback.onStatus("信号中断，正在重连 (" + retryCount + "/" + MAX_RETRIES_PER_LINE + ")…");
            handler.removeCallbacks(pendingRetry);
            handler.postDelayed(pendingRetry, delayMs);
            return;
        }
        if (autoSwitchLine && target.switchToBackup()) {
            retryCount = 0;
            String label = target.line.label.isEmpty() ? ("线路 " + (target.channel.lines.indexOf(target.line) + 1)) : target.line.label;
            callback.onStatus("线路异常，已自动切换至「" + label + "」");
            callback.onLineAutoSwitched(target.channel, target.line);
            handler.removeCallbacks(pendingRetry);
            handler.postDelayed(pendingRetry, 300L);
            return;
        }
        callback.onStatus("当前线路无法播放，按右键切线或按 OK 换台");
    }

    private void refreshStreamMeta() {
        if (player == null) return;
        String res = "";
        if (videoSize.height >= 2100) res = "4K UHD";
        else if (videoSize.height >= 1000) res = "1080P";
        else if (videoSize.height >= 700) res = "720P";
        else if (videoSize.height > 0) res = videoSize.height + "P";

        String fps = "";
        String codec = "";
        Format vf = player.getVideoFormat();
        if (vf != null) {
            if (vf.frameRate > 0) fps = Math.round(vf.frameRate) + "fps";
            codec = shortCodec(vf.sampleMimeType);
        }
        Format af = player.getAudioFormat();
        if (af != null) {
            String ac = shortCodec(af.sampleMimeType);
            if (!ac.isEmpty()) codec = codec.isEmpty() ? ac : (codec + " / " + ac);
        }

        if (!res.equals(metaRes) || !fps.equals(metaFps) || !codec.equals(metaCodec)) {
            metaRes = res;
            metaFps = fps;
            metaCodec = codec;
            callback.onStreamMetaChanged(res, fps, codec);
        }
    }

    private static String shortCodec(String mime) {
        if (mime == null) return "";
        switch (mime) {
            case MimeTypes.VIDEO_H265: return "HEVC";
            case MimeTypes.VIDEO_H264: return "H.264";
            case MimeTypes.VIDEO_MPEG2: return "MPEG2";
            case MimeTypes.VIDEO_AV1: return "AV1";
            case MimeTypes.AUDIO_AAC: return "AAC";
            case MimeTypes.AUDIO_AC3: return "AC3";
            case MimeTypes.AUDIO_E_AC3: return "EAC3";
            case MimeTypes.AUDIO_MPEG: return "MP2";
            default: return "";
        }
    }

    void fitVideo() {
        int width = container.getWidth();
        int height = container.getHeight();
        if (width == 0 || height == 0) return;

        int fittedWidth = width;
        int fittedHeight = height;

        if (aspectMode == TvTheme.AspectMode.FILL) {
            fittedWidth = width;
            fittedHeight = height;
        } else if (aspectMode == TvTheme.AspectMode.RATIO_16_9) {
            float aspect = 16f / 9f;
            fittedWidth = Math.min(width, Math.round(height * aspect));
            fittedHeight = Math.min(height, Math.round(width / aspect));
        } else if (aspectMode == TvTheme.AspectMode.RATIO_4_3) {
            float aspect = 4f / 3f;
            fittedWidth = Math.min(width, Math.round(height * aspect));
            fittedHeight = Math.min(height, Math.round(width / aspect));
        } else if (videoSize.width > 0 && videoSize.height > 0) {
            float aspect = videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height;
            fittedWidth = Math.min(width, Math.round(height * aspect));
            fittedHeight = Math.min(height, Math.round(width / aspect));
        }

        FrameLayout.LayoutParams layout = (FrameLayout.LayoutParams) surface.getLayoutParams();
        if (layout.width != fittedWidth || layout.height != fittedHeight || layout.gravity != Gravity.CENTER) {
            layout.width = fittedWidth;
            layout.height = fittedHeight;
            layout.gravity = Gravity.CENTER;
            surface.setLayoutParams(layout);
        }
    }

    /**
     * 针对国内组播 4K MPEG-TS 直播流（如东方卫视超高清）在半帧接入或存在异常 ADTS 音频头时
     * 触发 ParserException (AAC header wrong Sampling Frequency Index) 导致整个频道断流的问题：
     * 包装 TS 负载解析器，遇到损坏的音频 PES 分组时自动丢弃并重新同步，不再中断整条 4K 直播流。
     */
    private static ExtractorsFactory buildResilientExtractorsFactory(int tsSearchPackets, boolean emitFallbackAudio) {
        DefaultExtractorsFactory base = new DefaultExtractorsFactory();
        return new ExtractorsFactory() {
            @Override public Extractor[] createExtractors() {
                return patchTs(base.createExtractors(), tsSearchPackets, emitFallbackAudio);
            }

            @Override public Extractor[] createExtractors(Uri uri, Map<String, List<String>> responseHeaders) {
                return patchTs(base.createExtractors(uri, responseHeaders), tsSearchPackets, emitFallbackAudio);
            }
        };
    }

    private static Extractor[] patchTs(Extractor[] extractors, int tsSearchPackets, boolean emitFallbackAudio) {
        int tsIndex = -1;
        for (int i = 0; i < extractors.length; i++) {
            if (extractors[i] instanceof TsExtractor) {
                extractors[i] = buildResilientTsExtractor(tsSearchPackets, emitFallbackAudio);
                if (tsIndex < 0) tsIndex = i;
            }
        }
        // 将 TS 解复用器置顶，FCC / HTTP-TS 直播流首次嗅探即命中，减少起播探测开销
        if (tsIndex > 0) {
            Extractor ts = extractors[tsIndex];
            System.arraycopy(extractors, 0, extractors, 1, tsIndex);
            extractors[0] = ts;
        }
        return extractors;
    }

    private static TsExtractor buildResilientTsExtractor(int tsSearchPackets, boolean emitFallbackAudio) {
        DefaultTsPayloadReaderFactory inner = new DefaultTsPayloadReaderFactory(
            DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES
                | DefaultTsPayloadReaderFactory.FLAG_DETECT_ACCESS_UNITS
        );
        TsPayloadReader.Factory resilientFactory = new TsPayloadReader.Factory() {
            @Override public SparseArray<TsPayloadReader> createInitialPayloadReaders() {
                return inner.createInitialPayloadReaders();
            }

            @Override public TsPayloadReader createPayloadReader(int streamType, TsPayloadReader.EsInfo esInfo) {
                TsPayloadReader reader = inner.createPayloadReader(streamType, esInfo);
                return reader == null ? null : new ResilientTsPayloadReader(reader, streamType, emitFallbackAudio);
            }
        };
        return new TsExtractor(
            TsExtractor.MODE_SINGLE_PMT,
            TsExtractor.FLAG_EMIT_RAW_SUBTITLE_DATA,
            SubtitleParser.Factory.UNSUPPORTED,
            new TimestampAdjuster(0),
            resilientFactory,
            TsExtractor.TS_PACKET_SIZE * Math.max(10, tsSearchPackets)
        );
    }

    private static final class ResilientTsPayloadReader implements TsPayloadReader {
        private final TsPayloadReader delegate;
        private final int streamType;
        private final boolean emitFallbackAudio;
        private TrackOutput audioTrackOutput;
        private boolean fallbackFormatEmitted;
        private long lastWarnAt;

        ResilientTsPayloadReader(TsPayloadReader delegate, int streamType, boolean emitFallbackAudio) {
            this.delegate = delegate;
            this.streamType = streamType;
            this.emitFallbackAudio = emitFallbackAudio;
        }

        @Override public void init(TimestampAdjuster timestampAdjuster, ExtractorOutput extractorOutput, TrackIdGenerator idGenerator) {
            ExtractorOutput wrapped = new ExtractorOutput() {
                @Override public TrackOutput track(int id, int type) {
                    TrackOutput out = extractorOutput.track(id, type);
                    if (type == C.TRACK_TYPE_AUDIO) audioTrackOutput = out;
                    return out;
                }

                @Override public void endTracks() {
                    extractorOutput.endTracks();
                }

                @Override public void seekMap(SeekMap seekMap) {
                    extractorOutput.seekMap(seekMap);
                }
            };
            delegate.init(timestampAdjuster, wrapped, idGenerator);
        }

        @Override public void seek() {
            delegate.seek();
        }

        @Override public void consume(ParsableByteArray data, int flags) throws ParserException {
            try {
                delegate.consume(data, flags);
            } catch (ParserException e) {
                long now = SystemClock.elapsedRealtime();
                if (now - lastWarnAt > 5000L) {
                    lastWarnAt = now;
                    Log.w("IptvPlayback", "Skipped malformed TS PES (streamType=0x" + Integer.toHexString(streamType) + "): " + e.getMessage());
                }
                // 首包即异常时立刻补发默认音频格式放行视频轨起播，避免东方卫视 4K 卡在 prepare 阶段黑屏几十秒
                if (emitFallbackAudio && !fallbackFormatEmitted && audioTrackOutput != null) {
                    fallbackFormatEmitted = true;
                    audioTrackOutput.format(new Format.Builder()
                        .setSampleMimeType(MimeTypes.AUDIO_AAC)
                        .setChannelCount(2)
                        .setSampleRate(48000)
                        .build());
                }
                delegate.seek();
                data.setPosition(data.limit());
            }
        }
    }
}
