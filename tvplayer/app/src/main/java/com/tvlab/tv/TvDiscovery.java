package com.tvlab.tv;

import android.content.Context;
import android.net.wifi.WifiManager;
import android.os.Build;
import org.json.JSONObject;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * TVLab 局域网免配 UDP 自动发现客户端（对接服务端 UDP 18788）：
 * 向全网段广播 + 各网卡子网广播（及模拟器宿主机 10.0.2.2）发送探测包，秒级发现 TVLab 管理台。
 */
final class TvDiscovery {
    static final int DISCOVERY_PORT = 18788;
    static final String PROBE_MAGIC = "TVLAB_DISCOVER_V1";

    static final class ServerCandidate {
        final String name;
        final String version;
        final String baseUrl;
        final int port;

        ServerCandidate(String name, String version, String baseUrl, int port) {
            this.name = name;
            this.version = version;
            this.baseUrl = baseUrl;
            this.port = port;
        }
    }

    private TvDiscovery() {
    }

    static ServerCandidate parseResponse(String jsonText) {
        if (jsonText == null || jsonText.trim().isEmpty()) return null;
        try {
            JSONObject obj = new JSONObject(jsonText.trim());
            if (!"tvlab".equalsIgnoreCase(obj.optString("service", ""))) return null;
            String baseUrl = obj.optString("baseUrl", "").trim();
            while (baseUrl.endsWith("/")) baseUrl = baseUrl.substring(0, baseUrl.length() - 1);
            if (!baseUrl.startsWith("http://") && !baseUrl.startsWith("https://")) return null;
            String name = obj.optString("name", "TVLab").trim();
            if (name.isEmpty()) name = "TVLab";
            String version = obj.optString("version", "").trim();
            int port = obj.optInt("port", 8787);
            return new ServerCandidate(name, version, baseUrl, port);
        } catch (Exception ignored) {
            return null;
        }
    }

    static List<ServerCandidate> discover(Context ctx, int timeoutMs) {
        return discover(ctx, DISCOVERY_PORT, timeoutMs, null);
    }

    static List<ServerCandidate> discover(Context ctx, int port, int timeoutMs, List<InetAddress> extraTargets) {
        Map<String, ServerCandidate> found = new LinkedHashMap<>();
        WifiManager.MulticastLock lock = acquireMulticastLock(ctx);
        DatagramSocket socket = null;
        try {
            socket = new DatagramSocket();
            socket.setBroadcast(true);
            socket.setSoTimeout(Math.max(250, Math.min(timeoutMs, 600)));

            byte[] probe = PROBE_MAGIC.getBytes(StandardCharsets.UTF_8);
            List<InetAddress> targets = collectTargets(extraTargets);
            for (InetAddress target : targets) {
                try {
                    socket.send(new DatagramPacket(probe, probe.length, target, port));
                } catch (Exception ignored) {
                }
            }

            long deadline = System.currentTimeMillis() + Math.max(400, timeoutMs);
            byte[] buf = new byte[2048];
            while (System.currentTimeMillis() < deadline) {
                DatagramPacket pkt = new DatagramPacket(buf, buf.length);
                try {
                    socket.receive(pkt);
                    String body = new String(pkt.getData(), pkt.getOffset(), pkt.getLength(), StandardCharsets.UTF_8);
                    ServerCandidate cand = parseResponse(body);
                    if (cand != null) {
                        // 若通过模拟器 10.0.2.2 收到回复，直接保留宿主机返回地址（若为 127.0.0.1 则改写为回复源 IP）
                        String base = cand.baseUrl;
                        if (base.contains("://127.0.0.1") && pkt.getAddress() != null) {
                            base = "http://" + pkt.getAddress().getHostAddress() + ":" + cand.port;
                            cand = new ServerCandidate(cand.name, cand.version, base, cand.port);
                        }
                        found.put(cand.baseUrl, cand);
                    }
                } catch (SocketTimeoutException ignored) {
                    if (!found.isEmpty()) break;
                }
            }
        } catch (Exception ignored) {
        } finally {
            if (socket != null) socket.close();
            releaseMulticastLock(lock);
        }
        return new ArrayList<>(found.values());
    }

    private static List<InetAddress> collectTargets(List<InetAddress> extraTargets) {
        Set<InetAddress> targets = new LinkedHashSet<>();
        if (extraTargets != null) targets.addAll(extraTargets);
        try {
            targets.add(InetAddress.getByName("255.255.255.255"));
        } catch (Exception ignored) {
        }
        try {
            Enumeration<NetworkInterface> ifaces = NetworkInterface.getNetworkInterfaces();
            while (ifaces != null && ifaces.hasMoreElements()) {
                NetworkInterface iface = ifaces.nextElement();
                if (!iface.isUp() || iface.isLoopback()) continue;
                for (InterfaceAddress ia : iface.getInterfaceAddresses()) {
                    InetAddress bcast = ia.getBroadcast();
                    if (bcast != null) targets.add(bcast);
                }
            }
        } catch (Exception ignored) {
        }
        if (isEmulator()) {
            try {
                targets.add(InetAddress.getByName("10.0.2.2"));
            } catch (Exception ignored) {
            }
        }
        return new ArrayList<>(targets);
    }

    static boolean isEmulator() {
        try {
            String fp = Build.FINGERPRINT;
            String model = Build.MODEL;
            String prod = Build.PRODUCT;
            return (fp != null && (fp.contains("generic") || fp.contains("emulator")))
                || (model != null && (model.contains("Emulator") || model.contains("sdk_g") || model.contains("Android SDK")))
                || (prod != null && (prod.contains("sdk_") || prod.contains("emulator")));
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static WifiManager.MulticastLock acquireMulticastLock(Context ctx) {
        if (ctx == null) return null;
        try {
            WifiManager wm = (WifiManager) ctx.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            if (wm == null) return null;
            WifiManager.MulticastLock lock = wm.createMulticastLock("tvlab-discovery");
            lock.setReferenceCounted(false);
            lock.acquire();
            return lock;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void releaseMulticastLock(WifiManager.MulticastLock lock) {
        if (lock == null) return;
        try {
            if (lock.isHeld()) lock.release();
        } catch (Throwable ignored) {
        }
    }
}
