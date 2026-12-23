package com.tvlab.tv;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 仅在 Debug 构建下启用的局域网实时调试接口（端口 18924）：
 * - GET /status           查看当前频道、播放状态、缓冲毫秒、首帧耗时、报错及全部可调参数
 * - GET /logs?n=200       直接拉取电视本进程最近 N 行 logcat 日志（无需电脑开 adb logcat）
 * - GET /set?k=v&reload=1 热修改播放器参数并立刻重载 ExoPlayer，无需重新编译装包
 * - GET /tune?ch=东方&line=0 远程切台/切线
 * - GET /reload           重建播放器并重播当前频道
 * - GET /reset            恢复默认参数并重载
 */
final class DebugApiServer {
    interface Bridge {
        String getStatusJson();
        PlayerController.TuneConfig getConfig();
        String applyConfig(PlayerController.TuneConfig cfg, boolean reload);
        String tuneByQuery(String query, int lineIdx);
        String reloadPlayer();
    }

    static final int PORT = 18924;

    private final Bridge bridge;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private ServerSocket serverSocket;
    private Thread acceptThread;
    private volatile boolean running;

    DebugApiServer(Bridge bridge) {
        this.bridge = bridge;
    }

    void start() {
        if (running) return;
        try {
            ServerSocket ss = new ServerSocket();
            ss.setReuseAddress(true);
            ss.bind(new InetSocketAddress(PORT));
            serverSocket = ss;
            running = true;
            acceptThread = new Thread(this::serveLoop, "TvplayerDebugApi");
            acceptThread.setDaemon(true);
            acceptThread.start();
            Log.i("IptvPlayback", "Debug API listening on port " + PORT);
        } catch (IOException e) {
            Log.w("IptvPlayback", "Failed to start Debug API on port " + PORT, e);
        }
    }

    void stop() {
        running = false;
        if (serverSocket != null) {
            try { serverSocket.close(); } catch (IOException ignored) {}
            serverSocket = null;
        }
    }

    private void serveLoop() {
        while (running && serverSocket != null) {
            try (Socket sock = serverSocket.accept()) {
                sock.setSoTimeout(5000);
                handleClient(sock);
            } catch (IOException ignored) {
            }
        }
    }

    private void handleClient(Socket sock) throws IOException {
        BufferedReader reader = new BufferedReader(new InputStreamReader(sock.getInputStream(), StandardCharsets.UTF_8));
        String reqLine = reader.readLine();
        if (reqLine == null || reqLine.isEmpty()) return;
        String[] parts = reqLine.split(" ");
        String method = parts.length > 0 ? parts[0] : "GET";
        String target = parts.length > 1 ? parts[1] : "/";

        int contentLen = 0;
        for (String line; (line = reader.readLine()) != null && !line.isEmpty();) {
            int colon = line.indexOf(':');
            if (colon > 0 && "content-length".equalsIgnoreCase(line.substring(0, colon).trim())) {
                try { contentLen = Integer.parseInt(line.substring(colon + 1).trim()); } catch (NumberFormatException ignored) {}
            }
        }

        String body = "";
        if ("POST".equalsIgnoreCase(method) && contentLen > 0 && contentLen < 16384) {
            char[] buf = new char[contentLen];
            int read = 0;
            while (read < contentLen) {
                int n = reader.read(buf, read, contentLen - read);
                if (n < 0) break;
                read += n;
            }
            body = new String(buf, 0, read);
        }

        String path = target;
        String query = "";
        int q = target.indexOf('?');
        if (q >= 0) {
            path = target.substring(0, q);
            query = target.substring(q + 1);
        }
        Map<String, String> params = parseParams(query);
        if (!body.isEmpty()) params.putAll(parseParams(body));

        if ("/logs".equals(path)) {
            int n = parseInt(params.get("n"), 200);
            if (n < 20) n = 20;
            if (n > 2000) n = 2000;
            writeResponse(sock.getOutputStream(), "text/plain; charset=utf-8", readRecentLogs(n));
            return;
        }

        String json;
        if ("/status".equals(path) || "/".equals(path)) {
            json = runOnMain(bridge::getStatusJson);
        } else if ("/set".equals(path) || "/config".equals(path)) {
            json = runOnMain(() -> {
                PlayerController.TuneConfig cfg = bridge.getConfig();
                if (params.containsKey("minBufferMs")) cfg.minBufferMs = parseInt(params.get("minBufferMs"), cfg.minBufferMs);
                if (params.containsKey("maxBufferMs")) cfg.maxBufferMs = parseInt(params.get("maxBufferMs"), cfg.maxBufferMs);
                if (params.containsKey("playbackBufferMs")) cfg.playbackBufferMs = parseInt(params.get("playbackBufferMs"), cfg.playbackBufferMs);
                if (params.containsKey("rebufferMs")) cfg.rebufferMs = parseInt(params.get("rebufferMs"), cfg.rebufferMs);
                if (params.containsKey("targetBufferMB")) cfg.targetBufferMB = parseInt(params.get("targetBufferMB"), cfg.targetBufferMB);
                if (params.containsKey("prioritizeTime")) cfg.prioritizeTime = parseBool(params.get("prioritizeTime"), cfg.prioritizeTime);
                if (params.containsKey("debounceMs")) cfg.debounceMs = parseInt(params.get("debounceMs"), (int) cfg.debounceMs);
                if (params.containsKey("tsSearchPackets")) cfg.tsSearchPackets = parseInt(params.get("tsSearchPackets"), cfg.tsSearchPackets);
                if (params.containsKey("resilientTs")) cfg.resilientTs = parseBool(params.get("resilientTs"), cfg.resilientTs);
                if (params.containsKey("fallbackAudioFormat")) cfg.fallbackAudioFormat = parseBool(params.get("fallbackAudioFormat"), cfg.fallbackAudioFormat);
                if (params.containsKey("audioMode")) cfg.audioMode = params.get("audioMode");
                if (params.containsKey("exceedCapabilities")) cfg.exceedCapabilities = parseBool(params.get("exceedCapabilities"), cfg.exceedCapabilities);
                if (params.containsKey("connectTimeoutMs")) cfg.connectTimeoutMs = parseInt(params.get("connectTimeoutMs"), cfg.connectTimeoutMs);
                if (params.containsKey("readTimeoutMs")) cfg.readTimeoutMs = parseInt(params.get("readTimeoutMs"), cfg.readTimeoutMs);
                boolean reload = parseBool(params.get("reload"), true);
                return bridge.applyConfig(cfg, reload);
            });
        } else if ("/reset".equals(path)) {
            json = runOnMain(() -> bridge.applyConfig(new PlayerController.TuneConfig(), true));
        } else if ("/reload".equals(path)) {
            json = runOnMain(bridge::reloadPlayer);
        } else if ("/tune".equals(path)) {
            String ch = params.get("ch");
            int line = parseInt(params.get("line"), 0);
            json = runOnMain(() -> bridge.tuneByQuery(ch == null ? "" : ch, line));
        } else {
            json = "{\"error\":\"unknown endpoint\",\"endpoints\":[\"/status\",\"/logs?n=200\",\"/set?...\",\"/tune?ch=...\",\"/reload\",\"/reset\"]}";
        }
        writeResponse(sock.getOutputStream(), "application/json; charset=utf-8", json);
    }

    private interface Supplier<T> {
        T get();
    }

    private String runOnMain(Supplier<String> task) {
        AtomicReference<String> ref = new AtomicReference<>("{\"error\":\"timeout\"}");
        CountDownLatch latch = new CountDownLatch(1);
        mainHandler.post(() -> {
            try {
                ref.set(task.get());
            } catch (Throwable t) {
                ref.set("{\"error\":\"" + String.valueOf(t.getMessage()).replace("\"", "'") + "\"}");
            } finally {
                latch.countDown();
            }
        });
        try { latch.await(3, TimeUnit.SECONDS); } catch (InterruptedException ignored) {}
        return ref.get();
    }

    private static String readRecentLogs(int lines) {
        Process proc = null;
        try {
            proc = Runtime.getRuntime().exec(new String[]{"logcat", "-d", "-v", "time", "-t", String.valueOf(lines)});
            BufferedReader br = new BufferedReader(new InputStreamReader(proc.getInputStream(), StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (String l; (l = br.readLine()) != null;) {
                sb.append(l).append('\n');
            }
            return sb.toString();
        } catch (Throwable t) {
            return "logcat failed: " + t.getMessage() + "\n";
        } finally {
            if (proc != null) proc.destroy();
        }
    }

    private static Map<String, String> parseParams(String raw) {
        Map<String, String> map = new HashMap<>();
        if (raw == null || raw.isEmpty()) return map;
        for (String pair : raw.split("&")) {
            int eq = pair.indexOf('=');
            if (eq > 0) {
                try {
                    String k = URLDecoder.decode(pair.substring(0, eq), StandardCharsets.UTF_8.name()).trim();
                    String v = URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8.name()).trim();
                    map.put(k, v);
                } catch (Exception ignored) {}
            }
        }
        return map;
    }

    private static int parseInt(String s, int def) {
        if (s == null || s.isEmpty()) return def;
        try { return Integer.parseInt(s); } catch (NumberFormatException e) { return def; }
    }

    private static boolean parseBool(String s, boolean def) {
        if (s == null || s.isEmpty()) return def;
        if ("1".equals(s) || "true".equalsIgnoreCase(s)) return true;
        if ("0".equals(s) || "false".equalsIgnoreCase(s)) return false;
        return def;
    }

    private static void writeResponse(OutputStream out, String contentType, String body) throws IOException {
        byte[] bytes = (body == null ? "" : body).getBytes(StandardCharsets.UTF_8);
        String hdr = "HTTP/1.1 200 OK\r\nContent-Type: " + contentType
            + "\r\nContent-Length: " + bytes.length
            + "\r\nAccess-Control-Allow-Origin: *\r\nConnection: close\r\n\r\n";
        out.write(hdr.getBytes(StandardCharsets.US_ASCII));
        out.write(bytes);
        out.flush();
    }
}
