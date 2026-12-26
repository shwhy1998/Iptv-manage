package com.tvlab.tv;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.Enumeration;

/**
 * 零依赖嵌入式手机网页配源服务：
 * 电视开启后显示 http://<电视IP>:<端口>，手机浏览器打开即可粘贴 M3U 地址，告别遥控器打字。
 */
final class WebConfigServer {
    interface Callback {
        void onUrlSubmitted(String url);
    }

    private final Callback callback;
    private ServerSocket serverSocket;
    private Thread acceptThread;
    private volatile boolean running;
    private int port;

    WebConfigServer(Callback callback) {
        this.callback = callback;
    }

    int start() throws IOException {
        stop();
        IOException lastErr = null;
        for (int p = 9528; p < 9538; p++) {
            try {
                serverSocket = new ServerSocket(p);
                port = p;
                break;
            } catch (IOException e) {
                lastErr = e;
            }
        }
        if (serverSocket == null) {
            if (lastErr != null) throw lastErr;
            serverSocket = new ServerSocket(0);
            port = serverSocket.getLocalPort();
        }
        running = true;
        acceptThread = new Thread(this::serveLoop, "TVLabWebConfig");
        acceptThread.setDaemon(true);
        acceptThread.start();
        return port;
    }

    void stop() {
        running = false;
        if (serverSocket != null) {
            try { serverSocket.close(); } catch (IOException ignored) {}
            serverSocket = null;
        }
    }

    String displayUrl() {
        return "http://" + localLanIP() + ":" + port;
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

        int contentLen = 0;
        for (String line; (line = reader.readLine()) != null && !line.isEmpty();) {
            int colon = line.indexOf(':');
            if (colon > 0 && "content-length".equalsIgnoreCase(line.substring(0, colon).trim())) {
                try { contentLen = Integer.parseInt(line.substring(colon + 1).trim()); } catch (NumberFormatException ignored) {}
            }
        }

        if ("POST".equalsIgnoreCase(method) && contentLen > 0 && contentLen < 8192) {
            char[] bodyChars = new char[contentLen];
            int read = 0;
            while (read < contentLen) {
                int n = reader.read(bodyChars, read, contentLen - read);
                if (n < 0) break;
                read += n;
            }
            String body = new String(bodyChars, 0, read);
            String submitted = extractParam(body, "url");
            if (submitted != null && !submitted.isEmpty()) {
                callback.onUrlSubmitted(submitted);
                writeHtml(sock.getOutputStream(),
                    "<h2>推送成功</h2><p>电视正在加载并保存直播源，可关闭本页。</p>");
                return;
            }
            writeHtml(sock.getOutputStream(), "<h2>地址为空</h2><p><a href='/'>返回重试</a></p>");
            return;
        }

        writeHtml(sock.getOutputStream(),
            "<h2>TVLab 手机配源</h2>"
                + "<form method='post' action='/save'>"
                + "<input name='url' type='url' required placeholder='http://网关IP:5140/playlist.m3u' "
                + "style='width:100%;padding:12px;font-size:16px;box-sizing:border-box;border-radius:8px;border:1px solid #344156;background:#171d27;color:#eef2f7'>"
                + "<button type='submit' style='margin-top:14px;width:100%;padding:12px;font-size:16px;border:0;border-radius:8px;background:#0e7c7b;color:#fff'>发送到电视</button>"
                + "</form>");
    }

    private static String extractParam(String form, String key) {
        for (String pair : form.split("&")) {
            int eq = pair.indexOf('=');
            if (eq > 0 && key.equals(pair.substring(0, eq))) {
                try {
                    return URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8.name()).trim();
                } catch (Exception ignored) {}
            }
        }
        return "";
    }

    private static void writeHtml(OutputStream out, String bodyHtml) throws IOException {
        String html = "<!doctype html><html><head><meta charset='utf-8'><meta name='viewport' content='width=device-width,initial-scale=1'>"
            + "<title>TVLab 配源</title></head>"
            + "<body style='font-family:sans-serif;background:#0f131a;color:#eef2f7;max-width:460px;margin:40px auto;padding:0 18px'>"
            + bodyHtml + "</body></html>";
        byte[] bytes = html.getBytes(StandardCharsets.UTF_8);
        String hdr = "HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: "
            + bytes.length + "\r\nConnection: close\r\n\r\n";
        out.write(hdr.getBytes(StandardCharsets.US_ASCII));
        out.write(bytes);
        out.flush();
    }

    static String localLanIP() {
        try {
            Enumeration<NetworkInterface> ifaces = NetworkInterface.getNetworkInterfaces();
            while (ifaces != null && ifaces.hasMoreElements()) {
                NetworkInterface nif = ifaces.nextElement();
                if (!nif.isUp() || nif.isLoopback()) continue;
                Enumeration<InetAddress> addrs = nif.getInetAddresses();
                while (addrs.hasMoreElements()) {
                    InetAddress addr = addrs.nextElement();
                    if (addr instanceof Inet4Address && !addr.isLoopbackAddress()) {
                        return addr.getHostAddress();
                    }
                }
            }
        } catch (Exception ignored) {}
        return "电视IP";
    }
}
