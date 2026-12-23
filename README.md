# TVLab

一体化局域网 IPTV 控制中枢与大屏播放器：**飞牛 fnOS 管理台（TVLab Server）** + **Android TV 客户端（TVLab TV）**。
`rtp2httpd` 仅作纯无状态组播转发引擎，由 **TVLab Server** 统一维护频道、线路、台标、EPG、转发网关与每台电视的独立策略，通过局域网自动发现和 6 位配对码直连 **TVLab TV**，同时继续向第三方播放器输出标准 M3U / XMLTV。

[下载 Releases](https://github.com/shwhy1998/tvlab/releases) · [快速上手](#快速上手) · [频道台标库](./logo/) · [飞牛打包说明](./fnos/README.md)

## 核心特性

| 模块 | 说明 |
| --- | --- |
| 控制面与转发解耦 | 在管理台配置 `rtp2httpd` 转发网关地址（不限部署位置）与默认 FCC（电信 / 华为），自动拼装可播流地址；支持 RTP/UDP 组播与 HTTP(S) 单播线路混排。 |
| 局域网自动发现 + 配对码 | 服务内置 UDP `18788` 自动发现，电视打开 TVLab TV 无需手填 IP/端口，输入管理台 6 位配对码即可完成绑定。 |
| 按电视独立远程策略 | 每台绑定电视可在管理台单独设置可见频道分组、画面比例、音频解码偏好、换台方向、自动切备线、时钟/台标/EPG 显示与开机自启，保存后通过 SSE 秒级生效。 |
| 内网 OTA 托管与 ADB 装机 | 管理台支持从 GitHub Releases 拉取或本地上传 APK，电视端启动自动检测并走内网高速下载更新；内置纯 Go ADB-over-TCP 工具方便首次装机。 |
| 仓库驱动内置台标库 | 编译内嵌 83 张常用央视、卫视与地方台标（`logo/catalog.json` + `logo/*.png`），支持在线同步仓库增删改、远程缓存、本地上传与一键智能匹配。 |
| 电子节目单（EPG） | 支持多 XMLTV 来源、北京时间定时刷新与关机错点补刷；管理台与电视端三栏抽屉均可直接查看今日节目单与当前播放进度。 |
| TVLab TV 大屏体验 | 专为遥控器与老旧硬件优化（兼容 Android 6.0 / 小米电视 4：视频硬解 + FFmpeg 音频），双 ABI（`armeabi-v7a` + `arm64-v8a`），与管理台同源碳灰抹茶深色悬浮 UI。 |
| 第三方播放器兼容 | 局域网服务端口（默认 `8787`）同时提供标准 `/playlist.m3u`（已拼装网关可直接播放）、`/playlist.raw.m3u`（原始组播）与 `/epg.xml`。 |

## 快速上手

1. **安装飞牛管理台**
   支持飞牛 fnOS 1.1.3100+（x86-64 / ARM64）。在 [Releases](https://github.com/shwhy1998/tvlab/releases) 下载 `TVLab-1.0.0-fnOS.fpk` 手动安装，安装向导可自定义服务端口（默认 `8787`）。
2. **配置转发网关与频道**
   从飞牛桌面以管理员身份打开 TVLab：
   - 在 **设置 → 基础与网络** 填入 `rtp2httpd` 转发网关地址（如 `http://192.168.1.1:5140`）与默认 FCC，点击「测试连通性」确认正常；
   - 在 **设置 → EPG 节目单** 添加 XMLTV 来源并刷新；
   - 在 **频道** 页新建、批量导入 M3U/TXT 或直接导入 JSON 备份，并用「一键匹配」补全内置台标和 EPG。
3. **连接 TVLab TV**
   在 **设备** 页用「ADB 首次装机」或 U 盘安装 `TVLab-TV.apk`；电视打开后自动发现同局域网 TVLab 服务，输入网页上的 **6 位配对码** 即可开看并受控于管理台。

## 系统架构

```mermaid
flowchart LR
    Admin["管理员浏览器"] -->|"飞牛统一网关 /app/tvlab"| Server["TVLab Server (Go)"]
    Epg["XMLTV & 仓库台标"] -->|"缓存与同步"| Server
    Server -->|"UDP 18788 发现 / /tv/* & SSE"| TV["TVLab TV (Android TV)"]
    Server -->|"/playlist.m3u & /epg.xml"| Third["第三方播放器"]
    Multicast["运营商 RTP/UDP 组播 + FCC"] --> Proxy["rtp2httpd (无状态转发)"]
    Proxy -->|"HTTP 流"| TV
    Proxy -->|"HTTP 流"| Third
```

管理台为单个纯 Go 标准库静态二进制（零第三方依赖），静态前端与内置台标编译内嵌。管理页与 `/api/*` 仅通过飞牛统一网关（Unix Socket）提供并校验管理员身份；局域网服务端口（默认 `8787`）仅开放客户端与订阅路径：

| 路径 | 用途 |
| --- | --- |
| `/tv/pair`、`POST /tv/heartbeat` | 电视 6 位配对绑定与在线播放状态心跳。 |
| `/tv/bootstrap`、`/tv/epg.json`、`/tv/events` | 电视结构化频道/策略下发、今日节目单 JSON 与 SSE 实时变更推送。 |
| `/tv/version`、`/tv/app.apk` | 客户端版本探针与内网 OTA 安装包下载。 |
| `/playlist.m3u`、`/playlist.raw.m3u`、`/epg.xml`、`/logos/<id>` | 标准 M3U、原始组播 M3U、精简 XMLTV 与频道台标（支持 ETag / Gzip）。 |

## 本地开发与构建

```bash
# 运行 Go 后端单元测试
go test ./...

# 本地开发模式（Windows / Linux，开放管理台与客户端接口）
DEV_MODE=1 PORT=18787 DATA_DIR=./data go run ./cmd/tvlab-server

# 构建双 ABI Android TV APK
cd tvplayer && ./gradlew :app:testDebugUnitTest :app:assembleDebug
```

仓库包含两条独立 GitHub Actions 发布流水线：
- **飞牛 FPK**（`.github/workflows/fnos-release.yml`）：读取根目录 `VERSION`，跑测试、交叉编译 x86-64 / ARM64、执行启动冒烟测试并发布 `TVLab-<VERSION>-fnOS.fpk`。
- **TVLab TV APK**（`.github/workflows/tvplayer-release.yml`）：读取 `tvplayer/VERSION`，跑 JUnit 单测、构建双 ABI Release APK 并签名发布 `TVLab-TV.apk`。
