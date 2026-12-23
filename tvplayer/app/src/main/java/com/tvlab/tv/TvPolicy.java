package com.tvlab.tv;

import org.json.JSONObject;

/**
 * TVLab 服务端按单台电视下发的远程策略：
 * 字段为 "auto"（或 osdTimeoutSec=0）时尊重电视本地设置，否则优先生效服务端下发值。
 */
final class TvPolicy {
    String aspectRatio = "auto";        // auto | fit | fill | 16:9 | 4:3
    String audioDecoder = "auto";       // auto | ffmpeg | system
    String channelSwitchOrder = "auto"; // auto | normal | reverse
    String autoSwitchLine = "auto";     // auto | on | off
    String showClock = "auto";          // auto | on | off
    String showLogo = "auto";           // auto | on | off
    String showEpgProgress = "auto";    // auto | on | off
    String autoStartOnBoot = "auto";    // auto | on | off
    int osdTimeoutSec = 0;              // 0=auto, 3..15

    static TvPolicy fromJson(JSONObject obj) {
        TvPolicy p = new TvPolicy();
        if (obj == null) return p;
        p.aspectRatio = opt(obj, "aspectRatio", "auto");
        p.audioDecoder = opt(obj, "audioDecoder", "auto");
        p.channelSwitchOrder = opt(obj, "channelSwitchOrder", "auto");
        p.autoSwitchLine = opt(obj, "autoSwitchLine", "auto");
        p.showClock = opt(obj, "showClock", "auto");
        p.showLogo = opt(obj, "showLogo", "auto");
        p.showEpgProgress = opt(obj, "showEpgProgress", "auto");
        p.autoStartOnBoot = opt(obj, "autoStartOnBoot", "auto");
        int sec = obj.optInt("osdTimeoutSec", 0);
        p.osdTimeoutSec = (sec >= 3 && sec <= 15) ? sec : 0;
        return p;
    }

    JSONObject toJson() {
        JSONObject obj = new JSONObject();
        try {
            obj.put("aspectRatio", aspectRatio);
            obj.put("audioDecoder", audioDecoder);
            obj.put("channelSwitchOrder", channelSwitchOrder);
            obj.put("autoSwitchLine", autoSwitchLine);
            obj.put("showClock", showClock);
            obj.put("showLogo", showLogo);
            obj.put("showEpgProgress", showEpgProgress);
            obj.put("autoStartOnBoot", autoStartOnBoot);
            obj.put("osdTimeoutSec", osdTimeoutSec);
        } catch (Exception ignored) {
        }
        return obj;
    }

    TvTheme.AspectMode effectiveAspect(TvPrefs prefs) {
        if (!"auto".equals(aspectRatio)) return TvTheme.AspectMode.fromKey(aspectRatio);
        return prefs.aspectMode();
    }

    String effectiveAudioMode() {
        if ("system".equals(audioDecoder)) return "system";
        return "ffmpeg";
    }

    boolean isReverseChannelOrder() {
        return "reverse".equals(channelSwitchOrder);
    }

    boolean effectiveAutoSwitchLine() {
        return !"off".equals(autoSwitchLine);
    }

    int effectiveClockMode(TvPrefs prefs) {
        if ("on".equals(showClock)) return TimeOverlayView.MODE_ALWAYS;
        if ("off".equals(showClock)) return TimeOverlayView.MODE_HIDDEN;
        return prefs.clockMode();
    }

    boolean effectiveShowLogo() {
        return !"off".equals(showLogo);
    }

    boolean effectiveShowEpgProgress() {
        return !"off".equals(showEpgProgress);
    }

    boolean effectiveAutoStartOnBoot(TvPrefs prefs) {
        if ("on".equals(autoStartOnBoot)) return true;
        if ("off".equals(autoStartOnBoot)) return false;
        return prefs.autoStartOnBoot();
    }

    long effectiveOsdTimeoutMs() {
        return osdTimeoutSec > 0 ? osdTimeoutSec * 1000L : 4800L;
    }

    private static String opt(JSONObject obj, String key, String fallback) {
        String val = obj.optString(key, "").trim();
        return val.isEmpty() ? fallback : val;
    }
}
