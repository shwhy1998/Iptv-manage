package com.tvlab.tv;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.util.Log;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;

/**
 * TVLab 内网 OTA 升级器：
 * 通过管理台托管的 /tv/app.apk 高速下载、校验 SHA-256 后吊起系统安装界面（遥控器按一次确认即完成升级）。
 */
final class OtaUpdater {
    interface Listener {
        void onProgress(int percent);
        void onReady(File apkFile);
        void onError(String message);
    }

    private OtaUpdater() {
    }

    static boolean isNewerVersion(String remote, String local) {
        if (remote == null || remote.trim().isEmpty()) return false;
        if (local == null || local.trim().isEmpty()) return true;
        int[] r = parseSemver(remote);
        int[] l = parseSemver(local);
        int len = Math.max(r.length, l.length);
        for (int i = 0; i < len; i++) {
            int rv = i < r.length ? r[i] : 0;
            int lv = i < l.length ? l[i] : 0;
            if (rv != lv) return rv > lv;
        }
        return false;
    }

    private static int[] parseSemver(String raw) {
        String clean = raw.trim();
        if (clean.startsWith("v") || clean.startsWith("V")) clean = clean.substring(1);
        int dash = clean.indexOf('-');
        if (dash >= 0) clean = clean.substring(0, dash);
        String[] parts = clean.split("\\.");
        int[] out = new int[parts.length];
        for (int i = 0; i < parts.length; i++) {
            try {
                out[i] = Integer.parseInt(parts[i].replaceAll("[^0-9]", ""));
            } catch (Exception ignored) {
                out[i] = 0;
            }
        }
        return out;
    }

    static long parseContentLength(String header, long fallback) {
        if (header != null) {
            String clean = header.trim();
            if (!clean.isEmpty()) {
                try {
                    long parsed = Long.parseLong(clean);
                    if (parsed > 0L) return parsed;
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return Math.max(0L, fallback);
    }

    static boolean useContentUri(int sdkInt) {
        return sdkInt >= Build.VERSION_CODES.N;
    }

    static File resolveWritableOtaDir(File externalCacheDir, File internalCacheDir, boolean preferExternal) {
        if (preferExternal && externalCacheDir != null) {
            File extOta = new File(externalCacheDir, "ota");
            if (canWriteDir(extOta)) return extOta;
        }
        File intOta = new File(internalCacheDir, "ota");
        if (!intOta.exists()) intOta.mkdirs();
        return intOta;
    }

    private static boolean canWriteDir(File dir) {
        if (!(dir.isDirectory() || dir.mkdirs())) return false;
        File probe = new File(dir, ".write-test");
        try (FileOutputStream out = new FileOutputStream(probe)) {
            out.write(1);
            return true;
        } catch (IOException ignored) {
            return false;
        } finally {
            if (probe.exists()) probe.delete();
        }
    }

    private static File resolveOtaDir(Context ctx) {
        boolean preferExternal = !useContentUri(Build.VERSION.SDK_INT);
        File extCache = (preferExternal && Environment.MEDIA_MOUNTED.equals(Environment.getExternalStorageState()))
            ? ctx.getExternalCacheDir()
            : null;
        return resolveWritableOtaDir(extCache, ctx.getCacheDir(), preferExternal);
    }

    private static void ensureReadableForLegacyInstaller(Context ctx, File apkFile) {
        apkFile.setReadable(true, false);
        File parent = apkFile.getParentFile();
        if (parent != null) {
            parent.setReadable(true, false);
            parent.setExecutable(true, false);
            File cacheDir = ctx.getCacheDir();
            if (cacheDir != null && cacheDir.equals(parent.getParentFile())) {
                cacheDir.setExecutable(true, false);
            }
        }
    }

    static void downloadAndVerify(Context ctx, TvLabClient.ApkInfo apk, Listener listener) {
        Thread t = new Thread(() -> {
            File dir = resolveOtaDir(ctx);
            if (!dir.exists()) dir.mkdirs();
            File tmp = new File(dir, "tvlab-update.apk.tmp");
            File target = new File(dir, "tvlab-update.apk");
            HttpURLConnection conn = null;
            try {
                conn = (HttpURLConnection) new URL(apk.url).openConnection();
                conn.setConnectTimeout(6000);
                conn.setReadTimeout(20000);
                int code = conn.getResponseCode();
                if (code != 200) {
                    listener.onError("下载失败：HTTP " + code);
                    return;
                }
                long total = parseContentLength(conn.getHeaderField("Content-Length"), apk.size);
                MessageDigest md = MessageDigest.getInstance("SHA-256");
                long downloaded = 0;
                int lastPct = -1;
                try (InputStream in = conn.getInputStream();
                     FileOutputStream out = new FileOutputStream(tmp)) {
                    byte[] buf = new byte[16384];
                    for (int n; (n = in.read(buf)) >= 0;) {
                        out.write(buf, 0, n);
                        md.update(buf, 0, n);
                        downloaded += n;
                        if (total > 0) {
                            int pct = (int) Math.min(100, (downloaded * 100L) / total);
                            if (pct != lastPct) {
                                lastPct = pct;
                                listener.onProgress(pct);
                            }
                        }
                    }
                }
                if (apk.sha256 != null && !apk.sha256.isEmpty()) {
                    String actual = hex(md.digest());
                    if (!actual.equalsIgnoreCase(apk.sha256)) {
                        tmp.delete();
                        listener.onError("安装包 SHA-256 校验失败");
                        return;
                    }
                }
                if (target.exists()) target.delete();
                if (!tmp.renameTo(target)) {
                    listener.onError("写入安装包缓存失败");
                    return;
                }
                if (!useContentUri(Build.VERSION.SDK_INT)) {
                    ensureReadableForLegacyInstaller(ctx, target);
                }
                listener.onReady(target);
            } catch (Exception e) {
                Log.w("TVLabOta", "OTA download failed", e);
                tmp.delete();
                listener.onError("下载安装包失败：" + e.getMessage());
            } finally {
                if (conn != null) conn.disconnect();
            }
        }, "TVLabOtaDownload");
        t.setDaemon(true);
        t.start();
    }

    static void promptInstall(Context ctx, File apkFile) {
        Intent intent = new Intent(Intent.ACTION_VIEW);
        Uri uri;
        if (useContentUri(Build.VERSION.SDK_INT)) {
            uri = OtaFileProvider.uriForApk(ctx.getPackageName());
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } else {
            ensureReadableForLegacyInstaller(ctx, apkFile);
            uri = Uri.fromFile(apkFile);
        }
        intent.setDataAndType(uri, "application/vnd.android.package-archive");
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        ctx.startActivity(intent);
    }

    private static String hex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) sb.append(String.format("%02x", b));
        return sb.toString();
    }
}
