# Changelog

## tv-v1.0.2 (2026-12-23)

### 修复
- **TVLab TV 客户端**：修复点击「立即同步频道与 EPG」同步成功后，屏幕中央「正在从 TVLab 同步频道与 EPG…」提示不自动消失的问题（独立 M3U 刷新模式一并修复）。

## v1.0.1 (2026-12-23)

### 修复
- **TVLab TV 客户端**：修复 `AndroidManifest.xml` 中 `android.intent.action.MAIN` 拼写错误导致小米电视等设备桌面不显示应用图标的问题。
- **TVLab Server 管理台**：修复从 GitHub Releases 拉取电视端 APK 时未跳过 `Prerelease` 预发布版本的问题。

## v1.0.0 (2026-12-23)

### 新增
- **TVLab Server 管理台（Go 1.24 零依赖）**：
  - 支持配置无状态 `rtp2httpd` 转发网关（含认证令牌与在线连通性检测），自动拼装组播转 HTTP + FCC 可播地址，并兼容直连 HTTP(S) 线路混排。
  - 提供专属融合客户端协议：`/tv/pair`（6 位配对码）、`/tv/bootstrap`（结构化频道/分组/策略下发）、`/tv/epg.json`、`/tv/events`（SSE 实时推送）、`/tv/heartbeat`（在线状态与正在播放频道回报）、`/tv/version` 与 `/tv/app.apk`（内网 OTA 托管与 GitHub Release 拉取）。
  - 内置 UDP `18788` 局域网自动发现广播，电视端免填 IP 与端口即可发现服务。
  - 全新碳灰黑 + 抹茶绿单深色管理界面，整合为「概览 · 频道 · 设备 · 设置」四页，支持按单台电视独立配置可见分组与解码/界面策略、内置 83 张仓库驱动台标库在线同步、一键智能匹配与 JSON 备份恢复。
- **TVLab TV 客户端（Android TV APK，双 ABI）**：
  - 全新 `com.tvlab.tv` 客户端（`armeabi-v7a` + `arm64-v8a`），兼容 Android 6.0 / 小米电视 4（视频强制硬解 + FFmpeg 音频解码）。
  - 支持 UDP 18788 自动发现 + 遥控器 6 位配对码绑定、悬浮玻璃大屏视觉（信息条、三栏频道/EPG 抽屉、快捷控制面板、时钟浮窗）、远程策略实时生效与内网 OTA 升级。
- **飞牛 fnOS 打包适配**：
  - 统一应用标识为 `tvlab`（网关 `/app/tvlab/`），支持 x86-64 / ARM64 双架构；打包脚本自动规整 tar POSIX `0755` 权限、LF 换行与 `manifest` MD5 校验。

### 修改
- 项目由 `Iptv-manage` 正式更名为 **`TVLab`**，以 `1.0.0` 全新版本线起算，管理台与电视端实现控制面与数据面解耦融合。

### 移除
- 移除旧版 1.x Rust 数据兼容逻辑与旧 `iptv-manager` / `com.iptv.tv` 遗留标识。
