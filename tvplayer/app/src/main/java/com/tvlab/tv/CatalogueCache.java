package com.tvlab.tv;

import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * 使用 JSON + Gzip 原子文件持久化频道与 EPG 缓存，避免 Java Serializable 在版本升级后反序列化失败。
 */
final class CatalogueCache {
    private static final int SCHEMA_VERSION = 2;
    private final File file;
    private final File tempFile;

    CatalogueCache(File directory) {
        this.file = new File(directory, "catalogue.json.gz");
        this.tempFile = new File(directory, "catalogue.json.gz.tmp");
    }

    Playlist read(String source) {
        if (!file.exists()) return null;
        try (InputStream in = new GZIPInputStream(new BufferedInputStream(new FileInputStream(file)));
             ByteArrayOutputStream buf = new ByteArrayOutputStream()) {
            byte[] chunk = new byte[8192];
            for (int n; (n = in.read(chunk)) != -1;) buf.write(chunk, 0, n);
            JSONObject root = new JSONObject(buf.toString(StandardCharsets.UTF_8.name()));
            if (root.optInt("v", 0) != SCHEMA_VERSION) return null;
            if (!source.equals(root.optString("source", ""))) return null;

            Playlist playlist = new Playlist();
            String guideUrl = root.optString("guideUrl", "");
            playlist.guideUrl = guideUrl.isEmpty() ? null : guideUrl;

            JSONArray chArr = root.optJSONArray("channels");
            if (chArr != null) {
                for (int i = 0; i < chArr.length(); i++) {
                    JSONObject o = chArr.getJSONObject(i);
                    Playlist.Channel ch = new Playlist.Channel();
                    ch.number = i + 1;
                    ch.serverId = o.optString("sid", "");
                    ch.id = o.optString("id", "");
                    ch.name = o.optString("name", "");
                    ch.group = o.optString("group", "未分组");
                    ch.logo = o.optString("logo", "");
                    JSONArray lArr = o.optJSONArray("lines");
                    if (lArr != null) {
                        for (int j = 0; j < lArr.length(); j++) {
                            JSONObject lo = lArr.getJSONObject(j);
                            ch.lines.add(new Playlist.Line(lo.optString("url", ""), lo.optString("label", "")));
                        }
                    }
                    if (!ch.lines.isEmpty()) playlist.channels.add(ch);
                }
            }
            if (playlist.channels.isEmpty()) return null;

            JSONObject guideObj = root.optJSONObject("guide");
            if (guideObj != null) {
                Iterator<String> keys = guideObj.keys();
                while (keys.hasNext()) {
                    String k = keys.next();
                    JSONArray pArr = guideObj.optJSONArray(k);
                    if (pArr == null) continue;
                    List<Playlist.Programme> list = new ArrayList<>(pArr.length());
                    for (int i = 0; i < pArr.length(); i++) {
                        JSONObject po = pArr.getJSONObject(i);
                        list.add(new Playlist.Programme(po.optLong("s"), po.optLong("e"), po.optString("t", "")));
                    }
                    playlist.guide.put(k, list);
                }
            }
            return playlist;
        } catch (Exception ignored) {
            return null;
        }
    }

    void write(String source, Playlist playlist) {
        try {
            JSONObject root = new JSONObject();
            root.put("v", SCHEMA_VERSION);
            root.put("source", source);
            if (playlist.guideUrl != null) root.put("guideUrl", playlist.guideUrl);

            JSONArray chArr = new JSONArray();
            for (Playlist.Channel ch : playlist.channels) {
                JSONObject o = new JSONObject();
                if (ch.serverId != null && !ch.serverId.isEmpty()) o.put("sid", ch.serverId);
                o.put("id", ch.id);
                o.put("name", ch.name);
                o.put("group", ch.group);
                o.put("logo", ch.logo);
                JSONArray lArr = new JSONArray();
                for (Playlist.Line l : ch.lines) {
                    JSONObject lo = new JSONObject();
                    lo.put("url", l.url);
                    lo.put("label", l.label);
                    lArr.put(lo);
                }
                o.put("lines", lArr);
                chArr.put(o);
            }
            root.put("channels", chArr);

            JSONObject guideObj = new JSONObject();
            for (Map.Entry<String, List<Playlist.Programme>> entry : playlist.guide.entrySet()) {
                JSONArray pArr = new JSONArray();
                for (Playlist.Programme p : entry.getValue()) {
                    JSONObject po = new JSONObject();
                    po.put("s", p.start);
                    po.put("e", p.end);
                    po.put("t", p.title);
                    pArr.put(po);
                }
                guideObj.put(entry.getKey(), pArr);
            }
            root.put("guide", guideObj);

            byte[] bytes = root.toString().getBytes(StandardCharsets.UTF_8);
            File parent = file.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            try (OutputStream out = new GZIPOutputStream(new BufferedOutputStream(new FileOutputStream(tempFile)))) {
                out.write(bytes);
            }
            if (!tempFile.renameTo(file)) {
                if (file.exists()) file.delete();
                tempFile.renameTo(file);
            }
        } catch (Exception ignored) {
            tempFile.delete();
        }
    }

    void clear() {
        file.delete();
        tempFile.delete();
    }
}
