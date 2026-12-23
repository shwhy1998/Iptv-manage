package com.tvlab.tv;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.*;

final class TvPrefs {
    private final SharedPreferences prefs;

    TvPrefs(Context context) {
        this.prefs = context.getSharedPreferences("tvlab", Context.MODE_PRIVATE);
    }

    String clientId() {
        String id = prefs.getString("client_id", "");
        if (id == null || id.isEmpty()) {
            id = "tv-" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
            prefs.edit().putString("client_id", id).apply();
        }
        return id;
    }

    String serverUrl() {
        return prefs.getString("server_url", "");
    }

    void setServerUrl(String url) {
        prefs.edit().putString("server_url", url == null ? "" : url.trim()).apply();
    }

    String deviceName() {
        return prefs.getString("device_name", "");
    }

    void setDeviceName(String name) {
        prefs.edit().putString("device_name", name == null ? "" : name.trim()).apply();
    }

    TvPolicy cachedPolicy() {
        String raw = prefs.getString("remote_policy", "");
        if (raw == null || raw.isEmpty()) return new TvPolicy();
        try {
            return TvPolicy.fromJson(new JSONObject(raw));
        } catch (Exception ignored) {
            return new TvPolicy();
        }
    }

    void savePolicy(TvPolicy policy) {
        if (policy == null) return;
        prefs.edit().putString("remote_policy", policy.toJson().toString()).apply();
    }

    String activeSource() {
        return prefs.getString("source", "");
    }

    void setActiveSource(String url) {
        prefs.edit().putString("source", url == null ? "" : url).apply();
    }

    List<String> sources() {
        List<String> result = new ArrayList<>();
        String saved = prefs.getString("sources", null);
        if (saved == null) {
            String cur = activeSource();
            if (!cur.isEmpty()) result.add(cur);
            return result;
        }
        try {
            JSONArray arr = new JSONArray(saved);
            for (int i = 0; i < arr.length(); i++) {
                String s = arr.optString(i, "").trim();
                if (!s.isEmpty()) result.add(s);
            }
        } catch (Exception ignored) {
        }
        return result;
    }

    void saveSources(List<String> sources) {
        prefs.edit().putString("sources", new JSONArray(new LinkedHashSet<>(sources)).toString()).apply();
    }

    void upsertSource(String url) {
        if (url == null || url.trim().isEmpty()) return;
        List<String> list = sources();
        if (!list.contains(url)) {
            list.add(url);
            saveSources(list);
        }
    }

    String lastChannelUrl() {
        return prefs.getString("channel_url", "");
    }

    void setLastChannelUrl(String url) {
        prefs.edit().putString("channel_url", url == null ? "" : url).apply();
    }

    boolean refreshOnLaunch() {
        return prefs.getBoolean("refresh_on_launch", true);
    }

    void setRefreshOnLaunch(boolean on) {
        prefs.edit().putBoolean("refresh_on_launch", on).apply();
    }

    int refreshIntervalHours() {
        return prefs.getInt("refresh_interval", 0);
    }

    void setRefreshIntervalHours(int hours) {
        prefs.edit().putInt("refresh_interval", hours).apply();
    }

    TvTheme.AspectMode aspectMode() {
        return TvTheme.AspectMode.fromKey(prefs.getString("aspect_mode", "fit"));
    }

    void setAspectMode(TvTheme.AspectMode mode) {
        prefs.edit().putString("aspect_mode", mode.key).apply();
    }

    /**
     * 小米电视 4（Amlogic Android 6.0）默认严格仅硬解：
     * 避免 4K HEVC 超高清触发 OMX.google.hevc.decoder 软解导致内存爆掉闪退。
     */
    boolean allowSoftwareFallback() {
        return prefs.getBoolean("sw_fallback_v2", false);
    }

    void setAllowSoftwareFallback(boolean on) {
        prefs.edit().putBoolean("sw_fallback_v2", on).apply();
    }

    Set<String> favorites() {
        Set<String> raw = prefs.getStringSet("favorites", null);
        return raw == null ? new LinkedHashSet<>() : new LinkedHashSet<>(raw);
    }

    boolean isFavorite(Playlist.Channel ch) {
        return ch != null && favorites().contains(ch.favKey());
    }

    boolean toggleFavorite(Playlist.Channel ch) {
        if (ch == null) return false;
        Set<String> favs = favorites();
        String key = ch.favKey();
        boolean added;
        if (favs.contains(key)) {
            favs.remove(key);
            added = false;
        } else {
            favs.add(key);
            added = true;
        }
        prefs.edit().putStringSet("favorites", favs).apply();
        return added;
    }

    int rememberedLineIndex(Playlist.Channel ch) {
        if (ch == null || ch.lines.size() <= 1) return 0;
        int idx = prefs.getInt("line_" + ch.favKey(), 0);
        return (idx >= 0 && idx < ch.lines.size()) ? idx : 0;
    }

    void rememberLineIndex(Playlist.Channel ch, int idx) {
        if (ch == null || ch.lines.size() <= 1) return;
        prefs.edit().putInt("line_" + ch.favKey(), idx).apply();
    }

    boolean autoStartOnBoot() {
        return prefs.getBoolean("auto_start_boot", false);
    }

    void setAutoStartOnBoot(boolean on) {
        prefs.edit().putBoolean("auto_start_boot", on).apply();
    }

    int clockMode() {
        return prefs.getInt("clock_mode", TimeOverlayView.MODE_WITH_INFO);
    }

    void setClockMode(int mode) {
        prefs.edit().putInt("clock_mode", mode).apply();
    }
}
