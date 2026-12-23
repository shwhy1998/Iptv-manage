# TVLab

局域网 IPTV 一体化控制中枢与大屏播放器：**飞牛 fnOS 管理台（TVLab Server）** + **Android TV 客户端（TVLab TV）**。

[Releases 下载](https://github.com/shwhy1998/tvlab/releases) · [快速上手](#快速上手) · [内置台标库](./logo/) · [飞牛打包说明](./fnos/README.md) · [更新日志](./CHANGELOG.md)

## 使用说明

- **运行环境**：管理台支持 **飞牛 fnOS 1.1.3100+**（`x86-64` / `ARM64`）；客户端支持 **Android TV 6.0+**（双 ABI：`armeabi-v7a` + `arm64-v8a`）。
- **定位边界**：本项目只做频道管理、台标/EPG 聚合、大屏播放与设备策略控制，**不提供直播源，也不内置组播转发**；播放运营商组播需搭配 `rtp2httpd` 等无状态转发网关（可部署在路由器或局域网任意设备）。

## 核心特性

### 管理台（TVLab Server）

- **转发网关解耦**：配置 `rtp2httpd` 网关地址与默认 FCC（电信 / 华为）并在线测试连通性，自动拼装组播可播地址，支持组播与 HTTP(S) 单播混排。
- **自动发现与按设备管控**：内置 UDP `18788` 局域网广播与 6 位配对码绑定；可为每台电视独立设置可见分组、画面比例、音频解码、换台方向、故障切备线、时钟/台标/EPG 显示与开机自启，保存后经 SSE 秒级生效。
- **台标与节目单**：内置 83 张常用央视、卫视与地方台标（支持从仓库同步更新、本地上传与一键匹配）；支持多 XMLTV 来源定时刷新、错点补刷、M3U/TXT 批量导入与 JSON 整库备份。
- **内网装机与 OTA**：内置 ADB-over-TCP 首次装机工具，并支持拉取 GitHub Releases 或本地上传 APK，供局域网电视内网高速更新。
- **权限隔离与第三方兼容**：管理界面与 `/api/*` 仅通过飞牛统一网关鉴权访问；局域网服务端口（默认 `8787`）只开放客户端与订阅路径，同时兼容第三方播放器。

### 客户端（TVLab TV）

- **老旧硬件兼容**：基于 Media3 ExoPlayer + FFmpeg 音频解码，视频硬解、音频软硬协同，实机兼容小米电视 4（Android 6.0）。
- **遥控器大屏交互**：启动自动发现同局域网管理台，输入 6 位配对码即可观看；提供悬浮信息条、三栏频道/EPG 抽屉、快捷控制面板与开机自动检测内网 OTA。

## 快速上手

1. **安装管理台**：在 [Releases](https://github.com/shwhy1998/tvlab/releases) 下载 `TVLab-<版本>-fnOS.fpk`，在飞牛应用中心手动安装并按需调整服务端口（默认 `8787`）。
2. **配置网关与频道**：从飞牛桌面以管理员身份打开 TVLab：
   - 在 **设置 → 基础与网络** 填写 `rtp2httpd` 网关地址（如 `http://192.168.1.1:5140`）与默认 FCC，点击「测试连通性」；
   - 在 **设置 → EPG 节目单** 添加 XMLTV 来源并刷新；
   - 在 **频道** 页批量导入 M3U/TXT 或恢复 JSON 备份，并用「一键匹配」补全内置台标与 EPG。
3. **绑定电视**：在 **设备** 页用「ADB 首次装机」或 U 盘安装 [Releases](https://github.com/shwhy1998/tvlab/releases) 中的 `TVLab-TV.apk`；打开电视端自动发现服务，输入网页上的 6 位配对码即可开看。

## 局域网开放路径（默认端口 `8787`）

| 路径 | 用途 |
| --- | --- |
| `/playlist.m3u`、`/playlist.raw.m3u` | 第三方播放器订阅（前者已拼装网关可直接播放，后者为原始组播地址） |
| `/epg.xml`、`/logos/<id>` | 精简 XMLTV 节目单与频道台标（支持 ETag / Gzip） |
| `/tv/pair`、`/tv/bootstrap`、`/tv/epg.json`、`/tv/events`、`/tv/heartbeat` | TVLab TV 配对、频道策略下发、今日节目单、SSE 实时推送与在线心跳 |
| `/tv/version`、`/tv/app.apk` | TVLab TV 版本检测与内网 OTA 安装包下载 |

## 本地开发与构建

```bash
# 运行 Go 后端单测
go test ./...

# 本地调试模式（Windows / Linux，开放管理台与客户端接口）
DEV_MODE=1 PORT=18787 DATA_DIR=./data go run ./cmd/tvlab-server

# 构建双 ABI Android TV 调试包
cd tvplayer && ./gradlew :app:testDebugUnitTest :app:assembleDebug
```

## 鸣谢

- [rtp2httpd](https://github.com/stackia/rtp2httpd) — 高性能无状态组播转 HTTP / FCC 转发引擎
- [AndroidX Media3](https://github.com/androidx/media) & [Jellyfin Media3 FFmpeg Decoder](https://github.com/jellyfin/jellyfin-androidx-media) — 电视端播放与音频解码支持
- [飞牛 fnOS](https://www.fnnas.com/) — 私有云系统与应用运行环境
