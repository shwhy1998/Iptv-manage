package server

import (
	"bytes"
	"compress/gzip"
	"context"
	"crypto/sha256"
	"encoding/base64"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"mime"
	"net/http"
	"net/url"
	"os"
	"path/filepath"
	"strconv"
	"strings"
	"sync"
	"time"

	"tvlab"
	"tvlab/internal/adb"
	"tvlab/internal/config"
	"tvlab/internal/epg"
	"tvlab/internal/logos"
	"tvlab/internal/playlist"
)

const (
	GatewayPrefix   = "/app/tvlab"
	MaxSettingsBody = 32 << 20
)

type representation struct {
	body     []byte
	etag     string
	mimeType string

	gzOnce sync.Once
	gzBody []byte
}

func newRepresentation(body []byte, mimeType string) *representation {
	sum := sha256.Sum256(body)
	return &representation{
		body:     body,
		etag:     `W/"` + base64.RawURLEncoding.EncodeToString(sum[:]) + `"`,
		mimeType: mimeType,
	}
}

func (r *representation) serve(w http.ResponseWriter, req *http.Request, allowGzip bool) {
	w.Header().Set("ETag", r.etag)
	w.Header().Set("Cache-Control", "no-cache")
	w.Header().Set("Content-Type", r.mimeType)
	if allowGzip {
		w.Header().Set("Vary", "Accept-Encoding")
	}

	if ifNoneMatchMatches(req.Header.Get("If-None-Match"), r.etag) {
		w.WriteHeader(http.StatusNotModified)
		return
	}

	payload := r.body
	if allowGzip && acceptsGzip(req.Header.Get("Accept-Encoding")) {
		r.gzOnce.Do(func() {
			var buf bytes.Buffer
			zw, _ := gzip.NewWriterLevel(&buf, 3)
			_, _ = zw.Write(r.body)
			_ = zw.Close()
			r.gzBody = buf.Bytes()
		})
		w.Header().Set("Content-Encoding", "gzip")
		payload = r.gzBody
	}

	w.WriteHeader(http.StatusOK)
	if req.Method != http.MethodHead {
		_, _ = w.Write(payload)
	}
}

func ifNoneMatchMatches(headerVal, etag string) bool {
	if headerVal == "" {
		return false
	}
	target := strings.TrimPrefix(etag, "W/")
	for _, part := range strings.Split(headerVal, ",") {
		tag := strings.TrimSpace(part)
		if tag == "*" || strings.TrimPrefix(tag, "W/") == target {
			return true
		}
	}
	return false
}

func acceptsGzip(headerVal string) bool {
	for _, item := range strings.Split(headerVal, ",") {
		parts := strings.Split(strings.TrimSpace(item), ";")
		if !strings.EqualFold(strings.TrimSpace(parts[0]), "gzip") {
			continue
		}
		ok := true
		for _, p := range parts[1:] {
			if qStr, found := strings.CutPrefix(strings.TrimSpace(p), "q="); found {
				q, err := strconv.ParseFloat(qStr, 64)
				if err != nil || q <= 0 || q > 1 {
					ok = false
				}
			}
		}
		if ok {
			return true
		}
	}
	return false
}

type RuntimeInfo struct {
	App             string `json:"app"`
	Port            int    `json:"port"`
	PublicBaseURL   string `json:"publicBaseUrl"`
	LANOrigin       string `json:"lanOrigin"`
	DiscoveryPort   int    `json:"discoveryPort"`
	DiscoveryActive bool   `json:"discoveryActive"`
	Version         string `json:"version"`
}

type App struct {
	dataDir    string
	port       int
	publicBase string
	version    string

	persistMu sync.Mutex

	stateMu        sync.RWMutex
	cfg            *config.Config
	cfgTag         string
	guideCache     *representation
	epgJSONCache   *representation
	playlistKey    string
	playlistCache  *representation
	rawPlayKey     string
	rawPlayCache   *representation
	bootstrapKey   string
	bootstrapCache *representation

	sseMu   sync.Mutex
	sseSubs map[chan string]struct{}

	fusionMu        sync.RWMutex
	hostedAPK       *HostedAPK
	pairing         *PairingCode
	clients         map[string]*ClientSession
	probes          map[string]ProbeResult
	discoveryPort   int
	discoveryActive bool

	Logos *logos.Manager
	EPG   *epg.Manager
	ADB   *adb.KeyStore
}

func NewApp(dataDir string, port int, publicBase string, appVersion string) (*App, error) {
	if err := os.MkdirAll(dataDir, 0o755); err != nil {
		return nil, err
	}
	cfgPath := filepath.Join(dataDir, "settings.json")
	cfg, err := config.Load(cfgPath)
	if err != nil {
		return nil, err
	}

	app := &App{
		dataDir:    dataDir,
		port:       port,
		publicBase: publicBase,
		version:    appVersion,
		cfg:        cfg,
		sseSubs:    make(map[chan string]struct{}),
		clients:    make(map[string]*ClientSession),
		probes:     make(map[string]ProbeResult),
	}
	app.hostedAPK = app.loadHostedAPK()
	app.Logos = logos.NewManager(dataDir, nil)
	app.EPG = epg.NewManager(dataDir, nil, app.invalidateGuideCache)
	app.ADB = adb.NewKeyStore(dataDir)

	tag, err := config.Tag(cfg)
	if err != nil {
		return nil, err
	}
	app.cfgTag = tag

	app.Logos.Prune(cfg)
	app.EPG.LoadCached(cfg.EpgSources)
	return app, nil
}

func (a *App) Config() *config.Config {
	a.stateMu.RLock()
	defer a.stateMu.RUnlock()
	return a.cfg
}

func (a *App) invalidateGuideCache() {
	a.stateMu.Lock()
	a.guideCache = nil
	a.epgJSONCache = nil
	a.stateMu.Unlock()
	a.broadcastEvent("epg")
}

func (a *App) broadcastEvent(kind string) {
	a.stateMu.RLock()
	rev := strings.Trim(a.cfgTag, `"`)
	a.stateMu.RUnlock()
	payload, _ := json.Marshal(map[string]string{
		"type":     kind,
		"revision": rev,
		"at":       time.Now().UTC().Format(time.RFC3339),
	})
	msg := string(payload)
	a.sseMu.Lock()
	for ch := range a.sseSubs {
		select {
		case ch <- msg:
		default:
		}
	}
	a.sseMu.Unlock()
}

func (a *App) StartBackground(ctx context.Context) {
	cfg := a.Config()
	var logoURLs []string
	for _, ch := range cfg.Channels {
		if config.HTTPURL(ch.Logo) {
			logoURLs = append(logoURLs, ch.Logo)
		}
	}
	a.Logos.WarmBackground(logoURLs, true)
	a.EPG.StartScheduler(ctx, a.Config)
	a.StartDiscovery(ctx)
}

func (a *App) GatewayHandler() http.Handler {
	return a.handler(true, false)
}

func (a *App) SubscriptionHandler() http.Handler {
	return a.handler(false, false)
}

func (a *App) DevHandler() http.Handler {
	return a.handler(false, true)
}

func isPublicClientPath(path string) bool {
	switch path {
	case "/playlist.m3u", "/playlist.raw.m3u", "/epg.xml",
		"/tv/version", "/tv/bootstrap", "/tv/epg.json", "/tv/events", "/tv/app.apk", "/tv/heartbeat", "/tv/pair":
		return true
	}
	return strings.HasPrefix(path, "/logos/")
}

func (a *App) handler(gateway bool, devMode bool) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("X-Content-Type-Options", "nosniff")
		reading := r.Method == http.MethodGet || r.Method == http.MethodHead
		path := r.URL.Path

		if gateway {
			uid := r.Header.Get("X-Trim-Userid")
			if uid == "" || !allDigits(uid) || r.Header.Get("X-Trim-Isadmin") != "true" {
				writeError(w, http.StatusForbidden, "请通过飞牛桌面使用管理员账号打开 TVLab")
				return
			}
			if path == GatewayPrefix && reading {
				loc := GatewayPrefix + "/"
				if r.URL.RawQuery != "" {
					loc += "?" + r.URL.RawQuery
				}
				w.Header().Set("Location", loc)
				w.WriteHeader(http.StatusPermanentRedirect)
				return
			}
			stripped, ok := strings.CutPrefix(path, GatewayPrefix)
			if !ok || !strings.HasPrefix(stripped, "/") {
				writeNotFound(w)
				return
			}
			path = stripped
		}

		isSub := isPublicClientPath(path)
		isClientPost := r.Method == http.MethodPost && (path == "/tv/heartbeat" || path == "/tv/pair")
		if !devMode {
			if (gateway && isSub) || (!gateway && !((reading && isSub && path != "/tv/heartbeat" && path != "/tv/pair") || isClientPost)) {
				writeNotFound(w)
				return
			}
		}

		if !reading {
			sfs := r.Header.Get("Sec-Fetch-Site")
			if sfs != "" && sfs != "same-origin" && sfs != "none" {
				writeError(w, http.StatusForbidden, "跨站请求已拒绝")
				return
			}
		}

		// 写入 / POST 接口
		switch {
		case r.Method == http.MethodPost && path == "/tv/heartbeat":
			a.handleTVHeartbeat(w, r)
			return
		case r.Method == http.MethodPost && path == "/tv/pair":
			a.handleTVPair(w, r)
			return
		case r.Method == http.MethodPost && path == "/api/pairing/create":
			a.handleCreatePairing(w, r)
			return
		case r.Method == http.MethodPost && path == "/api/apk/pull-repo":
			a.handlePullRepoAPK(w, r)
			return
		case r.Method == http.MethodPut && path == "/api/state":
			a.handleSaveState(w, r)
			return
		case r.Method == http.MethodPost && path == "/api/gateway/test":
			a.handleGatewayTest(w, r)
			return
		case r.Method == http.MethodPost && path == "/api/apk/upload":
			a.handleUploadAPK(w, r)
			return
		case r.Method == http.MethodDelete && path == "/api/apk":
			a.handleDeleteAPK(w, r)
			return
		case r.Method == http.MethodPost && path == "/api/channels/probe":
			a.handleProbeChannels(w, r)
			return
		case r.Method == http.MethodPost && path == "/api/adb/install-hosted-apk":
			a.handleADBInstallHostedAPK(w, r)
			return
		case r.Method == http.MethodPost && path == "/api/logos/refresh":
			results := a.Logos.RefreshAll(r.Context(), a.Config())
			writeJSON(w, http.StatusOK, map[string]any{"results": results})
			return
		case r.Method == http.MethodPost && path == "/api/logos/upload":
			a.handleUploadLogo(w, r)
			return
		case r.Method == http.MethodPost && path == "/api/logos/sync-repo":
			a.handleSyncLogoRepo(w, r)
			return
		case r.Method == http.MethodPost && path == "/api/logos/reset-repo":
			cat := a.Logos.ResetRepoSync()
			writeJSON(w, http.StatusOK, map[string]any{"catalog": cat})
			return
		case r.Method == http.MethodPost && path == "/api/epg/refresh":
			a.handleRefreshEPG(w, r)
			return
		case r.Method == http.MethodPost && path == "/api/import/parse":
			a.handleImportParse(w, r)
			return
		case r.Method == http.MethodPost && path == "/api/channels/auto-match":
			a.handleAutoMatch(w, r)
			return
		case r.Method == http.MethodPost && path == "/api/adb/test":
			a.handleADBTest(w, r)
			return
		case r.Method == http.MethodPost && path == "/api/adb/push-source":
			a.handleADBPushSource(w, r)
			return
		case r.Method == http.MethodPost && path == "/api/adb/launch":
			a.handleADBLaunch(w, r)
			return
		case r.Method == http.MethodPost && path == "/api/adb/install-apk":
			a.handleADBInstallAPK(w, r)
			return
		}
		if !reading {
			writeNotFound(w)
			return
		}

		// 只读接口
		switch {
		case path == "/api/state":
			a.stateMu.RLock()
			cfg, tag := a.cfg, a.cfgTag
			a.stateMu.RUnlock()
			a.fusionMu.RLock()
			discPort := a.discoveryPort
			discActive := a.discoveryActive
			a.fusionMu.RUnlock()
			writeJSON(w, http.StatusOK, map[string]any{
				"state":   cfg,
				"version": tag,
				"runtime": RuntimeInfo{
					App:             "TVLab",
					Port:            a.port,
					PublicBaseURL:   a.publicBase,
					LANOrigin:       a.DetectLANOrigin(),
					DiscoveryPort:   discPort,
					DiscoveryActive: discActive,
					Version:         a.version,
				},
			})
		case path == "/api/config/export":
			data, err := json.MarshalIndent(a.Config(), "", "  ")
			if err != nil {
				writeError(w, http.StatusInternalServerError, err.Error())
				return
			}
			w.Header().Set("Content-Type", "application/json; charset=utf-8")
			w.Header().Set("Content-Disposition", `attachment; filename="tvlab-settings.json"`)
			w.Header().Set("Cache-Control", "no-store")
			w.WriteHeader(http.StatusOK)
			if r.Method != http.MethodHead {
				_, _ = w.Write(data)
			}
		case path == "/api/epg":
			writeJSON(w, http.StatusOK, a.EPG.Report(a.Config()))
		case path == "/api/epg/programs":
			a.handleEPGPrograms(w, r)
		case path == "/api/logos":
			writeJSON(w, http.StatusOK, a.Logos.Report(a.Config()))
		case path == "/api/logos/builtin":
			writeJSON(w, http.StatusOK, a.Logos.Catalog())
		case path == "/api/apk":
			a.handleGetAPK(w, r)
		case path == "/api/pairing":
			a.handleGetPairing(w, r)
		case path == "/api/clients":
			writeJSON(w, http.StatusOK, map[string]any{"clients": a.ListClients()})
		case path == "/api/channels/probe":
			a.handleGetProbes(w, r)
		case path == "/api/playlist/preview":
			origin := a.resolvePreviewOrigin(r)
			cfg := a.Config()
			writeJSON(w, http.StatusOK, map[string]any{
				"origin":            origin,
				"gatewayConfigured": cfg.Gateway.BaseURL != "",
				"gatewayBaseUrl":    cfg.Gateway.BaseURL,
				"m3uUrl":            origin + "/playlist.m3u",
				"rawM3uUrl":         origin + "/playlist.raw.m3u",
				"epgUrl":            origin + "/epg.xml",
				"bootstrapUrl":      origin + "/tv/bootstrap",
				"epgJsonUrl":        origin + "/tv/epg.json",
				"content":           playlist.Render(cfg, origin, false),
				"rawContent":        playlist.Render(cfg, origin, true),
			})
		case path == "/epg.xml":
			a.serveEPGXML(w, r)
		case path == "/playlist.m3u":
			a.servePlaylistM3U(w, r, false)
		case path == "/playlist.raw.m3u":
			a.servePlaylistM3U(w, r, true)
		case path == "/tv/version":
			a.serveTVVersion(w, r)
		case path == "/tv/bootstrap":
			a.serveTVBootstrap(w, r)
		case path == "/tv/epg.json":
			a.serveTVEPGJSON(w, r)
		case path == "/tv/events":
			a.serveTVEvents(w, r)
		case path == "/tv/app.apk":
			a.serveHostedAPK(w, r)
		case strings.HasPrefix(path, "/api/logo-builtin/"):
			file := strings.TrimPrefix(path, "/api/logo-builtin/")
			file, err := url.PathUnescape(file)
			if err != nil {
				writeNotFound(w)
				return
			}
			b, mt, err := a.Logos.ReadBuiltin(file)
			if err != nil {
				writeNotFound(w)
				return
			}
			newRepresentation(b, mt).serve(w, r, false)
		case strings.HasPrefix(path, "/logos/") || strings.HasPrefix(path, "/api/logo-preview/"):
			a.serveChannelLogo(w, r, path)
		default:
			a.serveStatic(w, r, path)
		}
	})
}

func (a *App) handleSaveState(w http.ResponseWriter, r *http.Request) {
	ct := strings.TrimSpace(strings.Split(r.Header.Get("Content-Type"), ";")[0])
	if ct != "application/json" {
		writeError(w, http.StatusUnsupportedMediaType, "请使用 JSON 提交设置")
		return
	}
	body, err := io.ReadAll(io.LimitReader(r.Body, MaxSettingsBody+1))
	if err != nil {
		writeError(w, http.StatusBadRequest, "读取请求体失败")
		return
	}
	if len(body) > MaxSettingsBody {
		writeError(w, http.StatusRequestEntityTooLarge, "配置内容超过 32 MiB")
		return
	}

	a.persistMu.Lock()
	defer a.persistMu.Unlock()

	a.stateMu.RLock()
	currentTag := a.cfgTag
	oldCfg := a.cfg
	a.stateMu.RUnlock()

	if ifMatch := r.Header.Get("If-Match"); ifMatch != "" {
		matched := false
		for _, part := range strings.Split(ifMatch, ",") {
			t := strings.TrimSpace(part)
			if t == "*" || t == currentTag {
				matched = true
				break
			}
		}
		if !matched {
			writeError(w, http.StatusPreconditionFailed, "配置已在其他页面更新，请先刷新页面后再合并保存")
			return
		}
	}

	var obj map[string]json.RawMessage
	if err := json.Unmarshal(body, &obj); err != nil || obj == nil {
		writeError(w, http.StatusBadRequest, "配置不是有效的 JSON 对象")
		return
	}
	if _, ok := obj["epgRefreshTimes"]; !ok || string(obj["epgRefreshTimes"]) == "null" {
		b, _ := json.Marshal(oldCfg.EpgRefreshTimes)
		obj["epgRefreshTimes"] = b
	}
	reEncoded, _ := json.Marshal(obj)
	next := config.Default()
	if err := json.Unmarshal(reEncoded, next); err != nil {
		writeError(w, http.StatusBadRequest, "配置格式错误: "+err.Error())
		return
	}
	if err := next.Validate(); err != nil {
		writeError(w, http.StatusBadRequest, err.Error())
		return
	}
	nextTag, err := config.Tag(next)
	if err != nil {
		writeError(w, http.StatusInternalServerError, err.Error())
		return
	}
	if err := config.Save(filepath.Join(a.dataDir, "settings.json"), next); err != nil {
		writeError(w, http.StatusInternalServerError, "写入配置文件失败: "+err.Error())
		return
	}

	oldEpg := make(map[string]struct{}, len(oldCfg.EpgSources))
	for _, s := range oldCfg.EpgSources {
		oldEpg[s.ID+"|"+s.URL] = struct{}{}
	}
	var newEpg []config.Source
	for _, s := range next.EpgSources {
		if _, ok := oldEpg[s.ID+"|"+s.URL]; !ok {
			newEpg = append(newEpg, s)
		}
	}

	oldLogos := make(map[string]struct{})
	for _, ch := range oldCfg.Channels {
		if config.HTTPURL(ch.Logo) {
			oldLogos[ch.Logo] = struct{}{}
		}
	}
	var newLogos []string
	for _, ch := range next.Channels {
		if config.HTTPURL(ch.Logo) {
			if _, ok := oldLogos[ch.Logo]; !ok {
				newLogos = append(newLogos, ch.Logo)
			}
		}
	}

	a.stateMu.Lock()
	a.cfg = next
	a.cfgTag = nextTag
	a.guideCache = nil
	a.epgJSONCache = nil
	a.playlistKey = ""
	a.playlistCache = nil
	a.rawPlayKey = ""
	a.rawPlayCache = nil
	a.bootstrapKey = ""
	a.bootstrapCache = nil
	a.stateMu.Unlock()

	a.EPG.PruneRemoved(next)
	a.Logos.Prune(next)
	a.EPG.WarmBackground(newEpg)
	a.Logos.WarmBackground(newLogos, false)
	a.broadcastEvent("config")

	writeJSON(w, http.StatusOK, map[string]any{
		"saved":   true,
		"version": nextTag,
		"state":   next,
	})
}

func (a *App) handleGatewayTest(w http.ResponseWriter, r *http.Request) {
	var req struct {
		BaseURL string `json:"baseUrl"`
		Token   string `json:"token"`
	}
	if err := json.NewDecoder(io.LimitReader(r.Body, 4096)).Decode(&req); err != nil {
		writeError(w, http.StatusBadRequest, "请求格式错误")
		return
	}
	base := strings.TrimRight(strings.TrimSpace(req.BaseURL), "/")
	if base == "" {
		base = a.Config().Gateway.BaseURL
		if req.Token == "" {
			req.Token = a.Config().Gateway.Token
		}
	}
	if !config.HTTPURL(base) {
		writeError(w, http.StatusBadRequest, "请输入有效的转发网关地址，例如 http://192.168.1.1:5140")
		return
	}

	probeURL := base + "/status"
	if tok := strings.TrimSpace(req.Token); tok != "" {
		probeURL += "?r2h-token=" + url.QueryEscape(tok)
	}
	client := &http.Client{
		Timeout:   4 * time.Second,
		Transport: &http.Transport{Proxy: nil},
	}
	start := time.Now()
	httpReq, err := http.NewRequestWithContext(r.Context(), http.MethodGet, probeURL, nil)
	if err != nil {
		writeError(w, http.StatusBadRequest, "网关地址无效")
		return
	}
	resp, err := client.Do(httpReq)
	latencyMs := time.Since(start).Milliseconds()
	if err != nil {
		writeJSON(w, http.StatusOK, map[string]any{
			"ok":        false,
			"latencyMs": latencyMs,
			"detail":    fmt.Sprintf("无法连接到网关：%v", err),
		})
		return
	}
	defer resp.Body.Close()
	_, _ = io.Copy(io.Discard, io.LimitReader(resp.Body, 64<<10))

	if resp.StatusCode == http.StatusUnauthorized || resp.StatusCode == http.StatusForbidden {
		writeJSON(w, http.StatusOK, map[string]any{
			"ok":         false,
			"statusCode": resp.StatusCode,
			"latencyMs":  latencyMs,
			"detail":     fmt.Sprintf("网关拒绝访问 (HTTP %d)，请检查 r2h-token 配置", resp.StatusCode),
		})
		return
	}
	// rtp2httpd 默认 /status 返回 200；即便自定义了 status 路径返回 404，也说明端口 HTTP 可达
	detail := fmt.Sprintf("连接正常 (HTTP %d，%d ms)", resp.StatusCode, latencyMs)
	if resp.StatusCode == http.StatusNotFound {
		detail = fmt.Sprintf("网关端口可达 (HTTP 404，%d ms；可能修改了 status 路径)", latencyMs)
	}
	writeJSON(w, http.StatusOK, map[string]any{
		"ok":         resp.StatusCode < 500,
		"statusCode": resp.StatusCode,
		"latencyMs":  latencyMs,
		"detail":     detail,
	})
}

func (a *App) handleSyncLogoRepo(w http.ResponseWriter, r *http.Request) {
	var req struct {
		RepoURL string `json:"repoUrl"`
	}
	_ = json.NewDecoder(io.LimitReader(r.Body, 4096)).Decode(&req)
	repoURL := strings.TrimSpace(req.RepoURL)
	if repoURL == "" {
		repoURL = a.Config().LogoRepoURL
	}
	if repoURL == "" {
		repoURL = config.DefaultLogoRepoURL
	}
	cat, res, err := a.Logos.SyncFromRepo(r.Context(), repoURL)
	if err != nil {
		writeError(w, http.StatusBadGateway, err.Error())
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{
		"catalog": cat,
		"result":  res,
	})
}

func (a *App) handleUploadLogo(w http.ResponseWriter, r *http.Request) {
	body, err := io.ReadAll(io.LimitReader(r.Body, logos.MaxUploadLogoBytes+1))
	if err != nil {
		writeError(w, http.StatusBadRequest, "读取上传文件失败")
		return
	}
	ref, err := a.Logos.SaveUpload(body)
	if err != nil {
		writeError(w, http.StatusBadRequest, err.Error())
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{"logo": ref})
}

func (a *App) handleRefreshEPG(w http.ResponseWriter, r *http.Request) {
	targetID := r.URL.Query().Get("source")
	cfg := a.Config()
	var targets []config.Source
	for _, s := range cfg.EpgSources {
		if targetID == "" || s.ID == targetID {
			targets = append(targets, s)
		}
	}
	if len(targets) == 0 {
		writeError(w, http.StatusBadRequest, "没有可刷新的 EPG 源")
		return
	}
	var wg sync.WaitGroup
	var mu sync.Mutex
	var errs []string
	for _, src := range targets {
		wg.Add(1)
		go func(s config.Source) {
			defer wg.Done()
			if err := a.EPG.RefreshOne(r.Context(), s); err != nil {
				mu.Lock()
				errs = append(errs, fmt.Sprintf("%s：%s", s.Name, err.Error()))
				mu.Unlock()
			}
		}(src)
	}
	wg.Wait()
	if errs == nil {
		errs = []string{}
	}
	writeJSON(w, http.StatusOK, map[string]any{
		"sources": a.EPG.Report(a.Config()),
		"errors":  errs,
	})
}

func (a *App) handleEPGPrograms(w http.ResponseWriter, r *http.Request) {
	srcID := r.URL.Query().Get("source")
	epgID := r.URL.Query().Get("channel")
	cfg := a.Config()
	for _, s := range cfg.EpgSources {
		if s.ID == srcID {
			writeJSON(w, http.StatusOK, map[string]any{
				"programs": a.EPG.ProgramsToday(s, epgID, time.Now()),
			})
			return
		}
	}
	writeJSON(w, http.StatusOK, map[string]any{"programs": []any{}})
}

func (a *App) handleImportParse(w http.ResponseWriter, r *http.Request) {
	body, err := io.ReadAll(io.LimitReader(r.Body, 8<<20))
	if err != nil {
		writeError(w, http.StatusBadRequest, "读取导入文本失败")
		return
	}
	var req struct {
		Text               string `json:"text"`
		PreferBuiltinLogos *bool  `json:"preferBuiltinLogos"`
	}
	if err := json.Unmarshal(body, &req); err != nil {
		writeError(w, http.StatusBadRequest, "请求格式错误")
		return
	}
	preferBuiltin := true
	if req.PreferBuiltinLogos != nil {
		preferBuiltin = *req.PreferBuiltinLogos
	}
	cfg := a.Config()
	rep := playlist.ParseImport(req.Text, cfg.FCC)
	for i := range rep.Channels {
		if m := a.Logos.MatchBuiltin(rep.Channels[i].Name); m != "" {
			if preferBuiltin || rep.Channels[i].Logo == "" {
				rep.Channels[i].Logo = m
			}
		}
	}
	writeJSON(w, http.StatusOK, rep)
}

func (a *App) handleAutoMatch(w http.ResponseWriter, r *http.Request) {
	body, err := io.ReadAll(io.LimitReader(r.Body, 4<<20))
	if err != nil {
		writeError(w, http.StatusBadRequest, "读取请求失败")
		return
	}
	var req struct {
		MatchLogos bool `json:"matchLogos"`
		MatchEPG   bool `json:"matchEpg"`
		Overwrite  bool `json:"overwrite"`
	}
	if err := json.Unmarshal(body, &req); err != nil {
		writeError(w, http.StatusBadRequest, "请求格式错误")
		return
	}

	cfg := a.Config()
	type matchItem struct {
		ID          string `json:"id"`
		Logo        string `json:"logo,omitempty"`
		EpgSourceID string `json:"epgSourceId,omitempty"`
		EpgID       string `json:"epgId,omitempty"`
	}
	var updates []matchItem
	logoCount := 0
	epgCount := 0
	for _, ch := range cfg.Channels {
		item := matchItem{ID: ch.ID}
		changed := false
		if req.MatchLogos && (req.Overwrite || ch.Logo == "") {
			if m := a.Logos.MatchBuiltin(ch.Name); m != "" && m != ch.Logo {
				item.Logo = m
				logoCount++
				changed = true
			}
		}
		if req.MatchEPG && (req.Overwrite || ch.EpgID == "") {
			if sID, eID := a.EPG.MatchChannel(cfg, ch.Name); sID != "" && eID != "" && (sID != ch.EpgSourceID || eID != ch.EpgID) {
				item.EpgSourceID = sID
				item.EpgID = eID
				epgCount++
				changed = true
			}
		}
		if changed {
			updates = append(updates, item)
		}
	}
	if updates == nil {
		updates = []matchItem{}
	}
	writeJSON(w, http.StatusOK, map[string]any{
		"updates":   updates,
		"logoCount": logoCount,
		"epgCount":  epgCount,
	})
}

func (a *App) serveEPGXML(w http.ResponseWriter, r *http.Request) {
	a.stateMu.RLock()
	rep := a.guideCache
	cfg := a.cfg
	a.stateMu.RUnlock()

	if rep == nil {
		xmlStr := a.EPG.RenderXMLTV(cfg)
		rep = newRepresentation([]byte(xmlStr), "application/xml; charset=utf-8")
		a.stateMu.Lock()
		if a.cfg == cfg {
			a.guideCache = rep
		}
		a.stateMu.Unlock()
	}
	rep.serve(w, r, true)
}

func (a *App) resolveOrigin(r *http.Request) string {
	if a.publicBase != "" {
		return a.publicBase
	}
	host := r.Host
	if host == "" {
		host = fmt.Sprintf("127.0.0.1:%d", a.port)
	}
	return "http://" + host
}

func (a *App) resolvePreviewOrigin(r *http.Request) string {
	if a.publicBase != "" {
		return a.publicBase
	}
	host := r.Host
	if host == "" {
		return fmt.Sprintf("http://<NAS-IP>:%d", a.port)
	}
	hostname := host
	if idx := strings.LastIndex(host, ":"); idx > 0 && !strings.Contains(host[idx:], "]") {
		hostname = host[:idx]
	}
	return fmt.Sprintf("http://%s:%d", hostname, a.port)
}

func (a *App) servePlaylistM3U(w http.ResponseWriter, r *http.Request, rawMode bool) {
	origin := a.resolveOrigin(r)
	a.stateMu.RLock()
	cfg := a.cfg
	var rep *representation
	if rawMode {
		if a.rawPlayCache != nil && a.rawPlayKey == origin {
			rep = a.rawPlayCache
		}
	} else {
		if a.playlistCache != nil && a.playlistKey == origin {
			rep = a.playlistCache
		}
	}
	a.stateMu.RUnlock()

	if rep == nil {
		text := playlist.Render(cfg, origin, rawMode)
		rep = newRepresentation([]byte(text), "audio/x-mpegurl; charset=utf-8")
		a.stateMu.Lock()
		if a.cfg == cfg {
			if rawMode {
				a.rawPlayKey = origin
				a.rawPlayCache = rep
			} else {
				a.playlistKey = origin
				a.playlistCache = rep
			}
		}
		a.stateMu.Unlock()
	}

	if r.URL.Query().Has("download") {
		name := "tvlab.m3u"
		if rawMode {
			name = "tvlab-raw.m3u"
		}
		w.Header().Set("Content-Disposition", fmt.Sprintf(`attachment; filename="%s"`, name))
	}
	rep.serve(w, r, false)
}

func (a *App) serveTVVersion(w http.ResponseWriter, r *http.Request) {
	a.stateMu.RLock()
	cfg := a.cfg
	rev := strings.Trim(a.cfgTag, `"`)
	a.stateMu.RUnlock()

	origin := a.resolveOrigin(r)
	var apkPayload any
	if apk := a.GetHostedAPK(); apk != nil {
		apkPayload = map[string]any{
			"version": apk.Version,
			"size":    apk.Size,
			"sha256":  apk.SHA256,
			"url":     origin + "/tv/app.apk",
		}
	}

	writeJSON(w, http.StatusOK, map[string]any{
		"app":               "TVLab",
		"serverVersion":     a.version,
		"revision":          rev,
		"channelCount":      len(cfg.Channels),
		"onlineClients":     a.OnlineClientCount(),
		"epgUpdatedAt":      a.EPG.LatestUpdatedAt(cfg),
		"gatewayConfigured": cfg.Gateway.BaseURL != "",
		"apk":               apkPayload,
	})
}

func (a *App) serveTVBootstrap(w http.ResponseWriter, r *http.Request) {
	origin := a.resolveOrigin(r)
	clientID := strings.TrimSpace(r.URL.Query().Get("client"))
	a.stateMu.RLock()
	cfg := a.cfg
	rev := strings.Trim(a.cfgTag, `"`)
	var rep *representation
	if clientID == "" && a.bootstrapCache != nil && a.bootstrapKey == origin {
		rep = a.bootstrapCache
	}
	a.stateMu.RUnlock()

	if rep == nil {
		var allowedSet map[string]struct{}
		if clientID != "" {
			for _, dev := range cfg.TvDevices {
				if dev.ClientID == clientID && len(dev.AllowedGroups) > 0 {
					allowedSet = make(map[string]struct{}, len(dev.AllowedGroups))
					for _, g := range dev.AllowedGroups {
						allowedSet[g] = struct{}{}
					}
					break
				}
			}
		}

		type clientLine struct {
			Label    string `json:"label,omitempty"`
			Protocol string `json:"protocol"`
			URL      string `json:"url"`
			RawURL   string `json:"rawUrl"`
		}
		type clientChannel struct {
			ID      string       `json:"id"`
			Name    string       `json:"name"`
			Group   string       `json:"group"`
			LogoURL string       `json:"logoUrl,omitempty"`
			EpgID   string       `json:"epgId,omitempty"`
			Lines   []clientLine `json:"lines"`
		}

		sourceByID := make(map[string]config.Source, len(cfg.EpgSources))
		for _, s := range cfg.EpgSources {
			sourceByID[s.ID] = s
		}

		channels := make([]clientChannel, 0, len(cfg.Channels))
		groupSeen := make(map[string]struct{})
		groups := make([]string, 0, len(cfg.Groups))
		for _, g := range cfg.Groups {
			if g == "" {
				continue
			}
			if allowedSet != nil {
				if _, ok := allowedSet[g]; !ok {
					continue
				}
			}
			if _, ok := groupSeen[g]; !ok {
				groupSeen[g] = struct{}{}
				groups = append(groups, g)
			}
		}

		for _, ch := range cfg.Channels {
			if allowedSet != nil {
				if _, ok := allowedSet[ch.Group]; !ok {
					continue
				}
			}
			if ch.Group != "" {
				if _, ok := groupSeen[ch.Group]; !ok {
					groupSeen[ch.Group] = struct{}{}
					groups = append(groups, ch.Group)
				}
			}
			tvgID := ""
			if ch.EpgID != "" {
				if src, ok := sourceByID[ch.EpgSourceID]; ok {
					tvgID = playlist.GuideID(src, ch.EpgID, cfg.EpgSources)
				}
			}
			logoURL := ""
			if ch.Logo != "" {
				logoURL = origin + "/logos/" + url.PathEscape(ch.ID)
			}
			lines := make([]clientLine, 0, len(ch.Lines))
			for _, l := range ch.Lines {
				lines = append(lines, clientLine{
					Label:    l.Label,
					Protocol: l.Protocol,
					URL:      playlist.ResolveStreamURL(cfg, l),
					RawURL:   playlist.RawStreamURL(cfg, l),
				})
			}
			channels = append(channels, clientChannel{
				ID:      ch.ID,
				Name:    ch.Name,
				Group:   ch.Group,
				LogoURL: logoURL,
				EpgID:   tvgID,
				Lines:   lines,
			})
		}

		var apkPayload any
		if apk := a.GetHostedAPK(); apk != nil {
			apkPayload = map[string]any{
				"version": apk.Version,
				"size":    apk.Size,
				"sha256":  apk.SHA256,
				"url":     origin + "/tv/app.apk",
			}
		}

		payload := marshalJSONNoEscape(map[string]any{
			"app":           "TVLab",
			"serverVersion": a.version,
			"revision":      rev,
			"origin":        origin,
			"gateway": map[string]any{
				"configured": cfg.Gateway.BaseURL != "",
				"baseUrl":    cfg.Gateway.BaseURL,
			},
			"policy":       cfg.EffectivePolicy(clientID),
			"apk":          apkPayload,
			"playlistUrl":  origin + "/playlist.m3u",
			"epgUrl":       origin + "/epg.xml",
			"epgJsonUrl":   origin + "/tv/epg.json",
			"eventsUrl":    origin + "/tv/events",
			"heartbeatUrl": origin + "/tv/heartbeat",
			"groups":       groups,
			"channels":     channels,
		})
		rep = newRepresentation(payload, "application/json; charset=utf-8")
		if clientID == "" {
			a.stateMu.Lock()
			if a.cfg == cfg {
				a.bootstrapKey = origin
				a.bootstrapCache = rep
			}
			a.stateMu.Unlock()
		}
	}
	rep.serve(w, r, true)
}

func (a *App) serveTVEPGJSON(w http.ResponseWriter, r *http.Request) {
	a.stateMu.RLock()
	rep := a.epgJSONCache
	cfg := a.cfg
	a.stateMu.RUnlock()

	if rep == nil {
		payload, _ := json.Marshal(map[string]any{
			"updatedAt":  a.EPG.LatestUpdatedAt(cfg),
			"programmes": a.EPG.ExportClientJSON(cfg, time.Now()),
		})
		rep = newRepresentation(payload, "application/json; charset=utf-8")
		a.stateMu.Lock()
		if a.cfg == cfg {
			a.epgJSONCache = rep
		}
		a.stateMu.Unlock()
	}
	rep.serve(w, r, true)
}

func (a *App) serveTVEvents(w http.ResponseWriter, r *http.Request) {
	flusher, ok := w.(http.Flusher)
	if !ok {
		writeError(w, http.StatusInternalServerError, "不支持事件流")
		return
	}
	w.Header().Set("Content-Type", "text/event-stream; charset=utf-8")
	w.Header().Set("Cache-Control", "no-cache")
	w.Header().Set("Connection", "keep-alive")

	ch := make(chan string, 8)
	a.sseMu.Lock()
	a.sseSubs[ch] = struct{}{}
	a.sseMu.Unlock()
	defer func() {
		a.sseMu.Lock()
		delete(a.sseSubs, ch)
		a.sseMu.Unlock()
	}()

	a.stateMu.RLock()
	rev := strings.Trim(a.cfgTag, `"`)
	a.stateMu.RUnlock()
	hello, _ := json.Marshal(map[string]string{
		"type":     "hello",
		"revision": rev,
		"at":       time.Now().UTC().Format(time.RFC3339),
	})
	_, _ = fmt.Fprintf(w, "event: revision\ndata: %s\n\n", hello)
	flusher.Flush()

	ticker := time.NewTicker(25 * time.Second)
	defer ticker.Stop()
	for {
		select {
		case <-r.Context().Done():
			return
		case msg := <-ch:
			_, _ = fmt.Fprintf(w, "event: revision\ndata: %s\n\n", msg)
			flusher.Flush()
		case <-ticker.C:
			_, _ = fmt.Fprint(w, ": ping\n\n")
			flusher.Flush()
		}
	}
}

func (a *App) serveChannelLogo(w http.ResponseWriter, r *http.Request, path string) {
	idRaw := strings.TrimPrefix(path, "/logos/")
	if idRaw == path {
		idRaw = strings.TrimPrefix(path, "/api/logo-preview/")
	}
	id, err := url.PathUnescape(idRaw)
	if err != nil {
		writeNotFound(w)
		return
	}
	cfg := a.Config()
	var logoRef string
	found := false
	for _, ch := range cfg.Channels {
		if ch.ID == id {
			logoRef = ch.Logo
			found = true
			break
		}
	}
	if !found || logoRef == "" {
		writeNotFound(w)
		return
	}
	data, mt, pending, err := a.Logos.Resolve(logoRef)
	if pending {
		w.Header().Set("Content-Type", "text/plain; charset=utf-8")
		w.Header().Set("Cache-Control", "no-store")
		w.WriteHeader(http.StatusServiceUnavailable)
		_, _ = w.Write([]byte("台标尚未缓存"))
		return
	}
	if err != nil {
		if errors.Is(err, os.ErrNotExist) {
			writeNotFound(w)
			return
		}
		w.Header().Set("Content-Type", "text/plain; charset=utf-8")
		w.WriteHeader(http.StatusInternalServerError)
		_, _ = w.Write([]byte("无法读取台标缓存"))
		return
	}
	newRepresentation(data, mt).serve(w, r, false)
}

func (a *App) serveStatic(w http.ResponseWriter, r *http.Request, path string) {
	if path == "/favicon.png" {
		newRepresentation(tvlab.FaviconPNG, "image/png").serve(w, r, false)
		return
	}
	if path == "/" {
		path = "/index.html"
	}
	clean := strings.TrimPrefix(path, "/")
	if strings.Contains(clean, "..") {
		writeNotFound(w)
		return
	}
	data, err := tvlab.PublicFS.ReadFile("public/" + clean)
	if err != nil {
		writeNotFound(w)
		return
	}
	mt := mime.TypeByExtension(filepath.Ext(clean))
	if mt == "" {
		mt = "application/octet-stream"
	}
	newRepresentation(data, mt).serve(w, r, false)
}

func (a *App) handleADBTest(w http.ResponseWriter, r *http.Request) {
	var req struct {
		Address string `json:"address"`
	}
	if err := json.NewDecoder(io.LimitReader(r.Body, 4096)).Decode(&req); err != nil {
		writeError(w, http.StatusBadRequest, "请求体格式错误")
		return
	}
	ctx, cancel := context.WithTimeout(r.Context(), 35*time.Second)
	defer cancel()
	info, err := adb.TestConnection(ctx, req.Address, a.ADB)
	if err != nil {
		writeError(w, http.StatusBadGateway, err.Error())
		return
	}
	writeJSON(w, http.StatusOK, info)
}

func (a *App) handleADBPushSource(w http.ResponseWriter, r *http.Request) {
	var req struct {
		Address     string `json:"address"`
		PlaylistURL string `json:"playlistUrl"`
	}
	if err := json.NewDecoder(io.LimitReader(r.Body, 8192)).Decode(&req); err != nil {
		writeError(w, http.StatusBadRequest, "请求体格式错误")
		return
	}
	ctx, cancel := context.WithTimeout(r.Context(), 35*time.Second)
	defer cancel()
	out, err := adb.PushPlaylistSource(ctx, req.Address, a.ADB, req.PlaylistURL)
	if err != nil {
		writeError(w, http.StatusBadGateway, err.Error())
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{"ok": true, "output": out})
}

func (a *App) handleADBLaunch(w http.ResponseWriter, r *http.Request) {
	var req struct {
		Address    string `json:"address"`
		RefreshNow bool   `json:"refreshNow"`
	}
	if err := json.NewDecoder(io.LimitReader(r.Body, 4096)).Decode(&req); err != nil {
		writeError(w, http.StatusBadRequest, "请求体格式错误")
		return
	}
	ctx, cancel := context.WithTimeout(r.Context(), 35*time.Second)
	defer cancel()
	out, err := adb.LaunchTvplayer(ctx, req.Address, a.ADB, req.RefreshNow)
	if err != nil {
		writeError(w, http.StatusBadGateway, err.Error())
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{"ok": true, "output": out})
}

func (a *App) handleADBInstallAPK(w http.ResponseWriter, r *http.Request) {
	const maxAPK = 64 << 20
	r.Body = http.MaxBytesReader(w, r.Body, maxAPK+65536)
	if err := r.ParseMultipartForm(8 << 20); err != nil {
		writeError(w, http.StatusBadRequest, "解析 APK 上传表单失败（文件需小于 64 MiB）")
		return
	}
	address := r.FormValue("address")
	launch := r.FormValue("launch") != "false"
	file, _, err := r.FormFile("file")
	if err != nil {
		writeError(w, http.StatusBadRequest, "请选择要推送的 APK 文件")
		return
	}
	defer file.Close()
	apkBytes, err := io.ReadAll(io.LimitReader(file, maxAPK+1))
	if err != nil {
		writeError(w, http.StatusBadRequest, "读取 APK 文件失败")
		return
	}
	if len(apkBytes) > maxAPK {
		writeError(w, http.StatusRequestEntityTooLarge, "APK 文件超过 64 MiB")
		return
	}
	ctx, cancel := context.WithTimeout(r.Context(), 120*time.Second)
	defer cancel()
	out, err := adb.InstallAPK(ctx, address, a.ADB, apkBytes, launch)
	if err != nil {
		writeError(w, http.StatusBadGateway, err.Error())
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{"ok": true, "output": out})
}

func allDigits(s string) bool {
	for i := 0; i < len(s); i++ {
		if s[i] < '0' || s[i] > '9' {
			return false
		}
	}
	return len(s) > 0
}

func marshalJSONNoEscape(payload any) []byte {
	var buf bytes.Buffer
	enc := json.NewEncoder(&buf)
	enc.SetEscapeHTML(false)
	_ = enc.Encode(payload)
	return bytes.TrimSuffix(buf.Bytes(), []byte("\n"))
}

func writeJSON(w http.ResponseWriter, status int, payload any) {
	data := marshalJSONNoEscape(payload)
	w.Header().Set("Content-Type", "application/json; charset=utf-8")
	w.Header().Set("Cache-Control", "no-store")
	w.WriteHeader(status)
	_, _ = w.Write(data)
}

func writeError(w http.ResponseWriter, status int, msg string) {
	writeJSON(w, status, map[string]string{"error": msg})
}

func writeNotFound(w http.ResponseWriter) {
	w.Header().Set("Content-Type", "text/plain; charset=utf-8")
	w.Header().Set("Cache-Control", "no-store")
	w.WriteHeader(http.StatusNotFound)
	_, _ = w.Write([]byte("Not found"))
}
