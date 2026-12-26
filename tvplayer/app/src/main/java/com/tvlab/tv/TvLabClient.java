package com.tvlab.tv;

import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.*;

/**
 * TVLab Server 原生协议客户端：
 * - POST /tv/pair：6 位配对码绑定电视
 * - GET  /tv/bootstrap?client=<id>：拉取按设备过滤的频道、台标、线路与独立策略
 * - GET  /tv/epg.json：拉取精简结构化今日/明日节目单
 * - POST /tv/heartbeat：上报实时播放频道与在线状态并接收策略更新
 * - GET  /tv/events：SSE 实时订阅服务端配置/EPG/APK 变更
 * - GET  /tv/version：检查内网托管 APK 新版本
 */
final class TvLabClient {
    static final class ApkInfo {
        final String version;
        final long size;
        final String sha256;
        final String url;

        ApkInfo(String version, long size, String sha256, String url) {
            this.version = version;
            this.size = size;
            this.sha256 = sha256;
            this.url = url;
        }
    }

    static final class PairResult {
        final String deviceName;
        final TvPolicy policy;
        final String revision;

        PairResult(String deviceName, TvPolicy policy, String revision) {
            this.deviceName = deviceName;
            this.policy = policy;
            this.revision = revision;
        }
    }

    static final class BootstrapResult {
        final Playlist playlist;
        final TvPolicy policy;
        final ApkInfo apk;
        final String revision;
        final String epgJsonUrl;
        final String eventsUrl;
        final String heartbeatUrl;

        BootstrapResult(Playlist playlist, TvPolicy policy, ApkInfo apk, String revision,
                        String epgJsonUrl, String eventsUrl, String heartbeatUrl) {
            this.playlist = playlist;
            this.policy = policy;
            this.apk = apk;
            this.revision = revision;
            this.epgJsonUrl = epgJsonUrl;
            this.eventsUrl = eventsUrl;
            this.heartbeatUrl = heartbeatUrl;
        }
    }

    static final class HeartbeatResult {
        final String revision;
        final String apkVersion;
        final TvPolicy policy;

        HeartbeatResult(String revision, String apkVersion, TvPolicy policy) {
            this.revision = revision;
            this.apkVersion = apkVersion;
            this.policy = policy;
        }
    }

    interface EventListener {
        void onEvent(String type, String revision);
    }

    private TvLabClient() {
    }

    static String normalizeServerBase(String raw) {
        if (raw == null) return "";
        String s = raw.trim();
        if (s.isEmpty()) return "";
        if (!s.contains("://")) s = "http://" + s;
        try {
            URL u = new URL(s);
            if (!"http".equalsIgnoreCase(u.getProtocol()) && !"https".equalsIgnoreCase(u.getProtocol())) return "";
            String host = u.getHost();
            if (host == null || host.isEmpty()) return "";
            int port = u.getPort();
            return port > 0
                ? u.getProtocol().toLowerCase(Locale.ROOT) + "://" + host + ":" + port
                : u.getProtocol().toLowerCase(Locale.ROOT) + "://" + host;
        } catch (Exception ignored) {
            return "";
        }
    }

    static PairResult pair(String serverBase, String code, String clientId,
                           String name, String model, String appVersion) throws IOException {
        JSONObject req = new JSONObject();
        try {
            req.put("code", code == null ? "" : code.trim().toUpperCase(Locale.ROOT));
            req.put("clientId", clientId);
            req.put("name", name == null ? "" : name);
            req.put("model", model == null ? "" : model);
            req.put("appVersion", appVersion == null ? "" : appVersion);
        } catch (Exception e) {
            throw new IOException("构造配对请求失败", e);
        }
        String body = postJson(serverBase + "/tv/pair", req.toString(), 6000, 8000);
        try {
            JSONObject obj = new JSONObject(body);
            JSONObject dev = obj.optJSONObject("device");
            String devName = dev != null ? dev.optString("name", name) : name;
            TvPolicy policy = TvPolicy.fromJson(obj.optJSONObject("policy"));
            String rev = obj.optString("revision", "");
            return new PairResult(devName, policy, rev);
        } catch (Exception e) {
            throw new IOException("解析配对结果失败", e);
        }
    }

    static BootstrapResult fetchBootstrap(String serverBase, String clientId) throws IOException {
        String url = serverBase + "/tv/bootstrap";
        if (clientId != null && !clientId.isEmpty()) {
            url += "?client=" + URLEncoder.encode(clientId, "UTF-8");
        }
        String body = getText(url, 6000, 12000);
        return parseBootstrap(body, serverBase);
    }

    static BootstrapResult parseBootstrap(String body, String fallbackBase) throws IOException {
        try {
            JSONObject obj = new JSONObject(body);
            String origin = obj.optString("origin", fallbackBase);
            if (origin == null || origin.isEmpty()) origin = fallbackBase;
            while (origin.endsWith("/")) origin = origin.substring(0, origin.length() - 1);

            Playlist pl = new Playlist();
            pl.guideUrl = obj.optString("epgUrl", "");
            JSONArray channels = obj.optJSONArray("channels");
            if (channels != null) {
                for (int i = 0; i < channels.length(); i++) {
                    JSONObject c = channels.optJSONObject(i);
                    if (c == null) continue;
                    Playlist.Channel ch = new Playlist.Channel();
                    ch.serverId = c.optString("id", "");
                    ch.id = c.optString("epgId", "");
                    ch.name = c.optString("name", "").trim();
                    ch.group = c.optString("group", "").trim();
                    if (ch.group.isEmpty()) ch.group = "未分组";
                    ch.logo = c.optString("logoUrl", "").trim();
                    JSONArray lines = c.optJSONArray("lines");
                    if (lines != null) {
                        for (int j = 0; j < lines.length(); j++) {
                            JSONObject l = lines.optJSONObject(j);
                            if (l == null) continue;
                            String streamUrl = l.optString("url", "").trim();
                            if (streamUrl.isEmpty()) continue;
                            String label = l.optString("label", "").trim();
                            ch.lines.add(new Playlist.Line(streamUrl, label));
                        }
                    }
                    if (!ch.lines.isEmpty()) {
                        if (ch.name.isEmpty()) ch.name = "频道 " + (pl.channels.size() + 1);
                        ch.number = pl.channels.size() + 1;
                        pl.channels.add(ch);
                    }
                }
            }
            // An explicit empty array revokes the previous catalogue. Malformed replies do not.
            if (channels == null || (channels.length() > 0 && pl.channels.isEmpty())) {
                throw new IOException("服务端暂未配置可播频道");
            }

            TvPolicy policy = TvPolicy.fromJson(obj.optJSONObject("policy"));
            ApkInfo apk = parseApk(obj.optJSONObject("apk"));
            String rev = obj.optString("revision", "");
            String epgJsonUrl = obj.optString("epgJsonUrl", origin + "/tv/epg.json");
            String eventsUrl = obj.optString("eventsUrl", origin + "/tv/events");
            String heartbeatUrl = obj.optString("heartbeatUrl", origin + "/tv/heartbeat");
            return new BootstrapResult(pl, policy, apk, rev, epgJsonUrl, eventsUrl, heartbeatUrl);
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("解析 TVLab 引导数据失败: " + e.getMessage(), e);
        }
    }

    static Map<String, List<Playlist.Programme>> fetchEpgJson(String epgJsonUrl) throws IOException {
        String body = getText(epgJsonUrl, 6000, 15000);
        return parseEpgJson(body);
    }

    static Map<String, List<Playlist.Programme>> parseEpgJson(String body) throws IOException {
        Map<String, List<Playlist.Programme>> result = new HashMap<>();
        try {
            JSONObject root = new JSONObject(body);
            JSONObject progs = root.optJSONObject("programmes");
            if (progs == null) return result;
            SimpleDateFormat fmtWithTz = new SimpleDateFormat("yyyyMMddHHmmss Z", Locale.ROOT);
            SimpleDateFormat fmtNoTz = new SimpleDateFormat("yyyyMMddHHmmss", Locale.ROOT);
            fmtNoTz.setTimeZone(TimeZone.getTimeZone("Asia/Shanghai"));
            Iterator<String> keys = progs.keys();
            while (keys.hasNext()) {
                String chKey = keys.next();
                JSONArray arr = progs.optJSONArray(chKey);
                if (arr == null || arr.length() == 0) continue;
                List<Playlist.Programme> list = new ArrayList<>(arr.length());
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject item = arr.optJSONObject(i);
                    if (item == null) continue;
                    String title = item.optString("title", "").trim();
                    long start = parseEpgTime(item.optString("start", ""), fmtWithTz, fmtNoTz);
                    long stop = parseEpgTime(item.optString("stop", ""), fmtWithTz, fmtNoTz);
                    if (!title.isEmpty() && start > 0 && stop > start) {
                        list.add(new Playlist.Programme(start, stop, title));
                    }
                }
                if (!list.isEmpty()) {
                    Collections.sort(list, (a, b) -> Long.compare(a.start, b.start));
                    result.put(chKey, list);
                }
            }
            return result;
        } catch (Exception e) {
            throw new IOException("解析 EPG JSON 失败", e);
        }
    }

    static HeartbeatResult sendHeartbeat(String heartbeatUrl, String clientId, String name, String model,
                                         String appVersion, Playlist.Channel playing, Playlist.Line line) throws IOException {
        JSONObject req = new JSONObject();
        try {
            req.put("clientId", clientId);
            req.put("name", name == null ? "" : name);
            req.put("model", model == null ? "" : model);
            req.put("appVersion", appVersion == null ? "" : appVersion);
            req.put("channelId", playing != null ? playing.serverId : "");
            req.put("channelName", playing != null ? playing.name : "");
            req.put("lineLabel", line != null ? line.label : "");
        } catch (Exception e) {
            throw new IOException("构造心跳数据失败", e);
        }
        String body = postJson(heartbeatUrl, req.toString(), 4000, 6000);
        try {
            JSONObject obj = new JSONObject(body);
            return new HeartbeatResult(
                obj.optString("revision", ""),
                obj.optString("apkVersion", ""),
                TvPolicy.fromJson(obj.optJSONObject("policy"))
            );
        } catch (Exception e) {
            throw new IOException("解析心跳响应失败", e);
        }
    }

    static ApkInfo fetchHostedApk(String serverBase) throws IOException {
        String body = getText(serverBase + "/tv/version", 4000, 6000);
        try {
            JSONObject obj = new JSONObject(body);
            return parseApk(obj.optJSONObject("apk"));
        } catch (Exception e) {
            throw new IOException("检查版本失败", e);
        }
    }

    private static ApkInfo parseApk(JSONObject apk) {
        if (apk == null) return null;
        String ver = apk.optString("version", "").trim();
        String url = apk.optString("url", "").trim();
        if (ver.isEmpty() || url.isEmpty()) return null;
        return new ApkInfo(ver, apk.optLong("size", 0), apk.optString("sha256", "").trim(), url);
    }

    private static long parseEpgTime(String raw, SimpleDateFormat fmtWithTz, SimpleDateFormat fmtNoTz) {
        if (raw == null) return 0;
        String s = raw.trim();
        if (s.length() < 14) return 0;
        try {
            if (s.length() > 14) return fmtWithTz.parse(s).getTime();
            return fmtNoTz.parse(s.substring(0, 14)).getTime();
        } catch (Exception ignored) {
            try {
                return fmtNoTz.parse(s.substring(0, 14)).getTime();
            } catch (Exception ignored2) {
                return 0;
            }
        }
    }

    private static String getText(String urlStr, int connectMs, int readMs) throws IOException {
        try (InputStream in = HttpStreams.open(new URL(urlStr), connectMs, readMs, null)) {
            return readAllUtf8(in);
        }
    }

    private static String postJson(String urlStr, String jsonBody, int connectMs, int readMs) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        conn.setConnectTimeout(connectMs);
        conn.setReadTimeout(readMs);
        conn.setRequestMethod("POST");
        conn.setDoOutput(true);
        conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
        conn.setRequestProperty("Accept", "application/json");
        byte[] payload = jsonBody.getBytes(StandardCharsets.UTF_8);
        conn.setFixedLengthStreamingMode(payload.length);
        try {
            try (OutputStream out = conn.getOutputStream()) {
                out.write(payload);
            }
            int code = conn.getResponseCode();
            InputStream stream = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
            String resp = stream == null ? "" : readAllUtf8(stream);
            if (code >= 400) {
                String msg = extractError(resp, "HTTP " + code);
                throw new IOException(msg);
            }
            return resp;
        } finally {
            conn.disconnect();
        }
    }

    private static String extractError(String resp, String fallback) {
        if (resp == null || resp.trim().isEmpty()) return fallback;
        try {
            JSONObject obj = new JSONObject(resp);
            String err = obj.optString("error", "").trim();
            if (!err.isEmpty()) return err;
        } catch (Exception ignored) {
        }
        return fallback;
    }

    private static String readAllUtf8(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        for (int n; (n = in.read(buf)) >= 0;) {
            out.write(buf, 0, n);
        }
        return out.toString("UTF-8");
    }

    /**
     * 后台 SSE 事件订阅流（监听服务端配置、EPG、APK 变更并实时热同步）。
     */
    static final class EventStream {
        private final String eventsUrl;
        private final EventListener listener;
        private volatile boolean stopped;
        private volatile HttpURLConnection activeConn;
        private Thread thread;

        EventStream(String eventsUrl, EventListener listener) {
            this.eventsUrl = eventsUrl;
            this.listener = listener;
        }

        synchronized void start() {
            if (thread != null || eventsUrl == null || eventsUrl.isEmpty()) return;
            stopped = false;
            thread = new Thread(this::loop, "TVLabEventStream");
            thread.setDaemon(true);
            thread.start();
        }

        synchronized void stop() {
            stopped = true;
            HttpURLConnection c = activeConn;
            if (c != null) {
                try { c.disconnect(); } catch (Exception ignored) {}
            }
            if (thread != null) {
                thread.interrupt();
                thread = null;
            }
        }

        private void loop() {
            long backoffMs = 2000L;
            while (!stopped) {
                HttpURLConnection conn = null;
                try {
                    conn = (HttpURLConnection) new URL(eventsUrl).openConnection();
                    activeConn = conn;
                    conn.setConnectTimeout(6000);
                    conn.setReadTimeout(45000);
                    conn.setRequestProperty("Accept", "text/event-stream");
                    conn.setRequestProperty("Cache-Control", "no-cache");
                    if (conn.getResponseCode() != 200) {
                        throw new IOException("SSE HTTP " + conn.getResponseCode());
                    }
                    backoffMs = 2000L;
                    try (BufferedReader reader = new BufferedReader(
                        new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                        String line;
                        while (!stopped && (line = reader.readLine()) != null) {
                            if (line.startsWith("data:")) {
                                String data = line.substring(5).trim();
                                if (data.startsWith("{")) {
                                    JSONObject obj = new JSONObject(data);
                                    String type = obj.optString("type", "");
                                    String rev = obj.optString("revision", "");
                                    if (!type.isEmpty() && listener != null) {
                                        listener.onEvent(type, rev);
                                    }
                                }
                            }
                        }
                    }
                } catch (Exception ignored) {
                } finally {
                    activeConn = null;
                    if (conn != null) conn.disconnect();
                }
                if (stopped) break;
                try {
                    Thread.sleep(backoffMs);
                } catch (InterruptedException e) {
                    break;
                }
                backoffMs = Math.min(backoffMs * 2, 15000L);
            }
        }
    }
}
