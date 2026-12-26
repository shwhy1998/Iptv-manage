package server

import (
	"bytes"
	"context"
	"crypto/rand"
	"crypto/sha256"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net"
	"net/http"
	"os"
	"path/filepath"
	"sort"
	"strings"
	"sync"
	"time"

	"tvlab/internal/adb"
	"tvlab/internal/config"
	"tvlab/internal/playlist"
)

const (
	MaxHostedAPKBytes = 80 << 20 // 80 MiB
	MaxActiveClients  = 64
	ClientOnlineTTL   = 90 * time.Second
	PairingTTL        = 10 * time.Minute
)

type PairingCode struct {
	Code      string    `json:"code"`
	ExpiresAt string    `json:"expiresAt"`
	expiresAt time.Time
}

type HostedAPK struct {
	Version    string `json:"version"`
	Filename   string `json:"filename"`
	Size       int64  `json:"size"`
	SHA256     string `json:"sha256"`
	UploadedAt string `json:"uploadedAt"`
}

type ClientSession struct {
	ClientID    string `json:"clientId"`
	Name        string `json:"name,omitempty"`
	Model       string `json:"model,omitempty"`
	AppVersion  string `json:"appVersion,omitempty"`
	ChannelID   string `json:"channelId,omitempty"`
	ChannelName string `json:"channelName,omitempty"`
	LineLabel   string `json:"lineLabel,omitempty"`
	IP          string `json:"ip,omitempty"`
	LastSeenAt  string `json:"lastSeenAt"`
	Online      bool   `json:"online"`
	lastSeen    time.Time
}

type githubReleaseAsset struct {
	Name               string `json:"name"`
	Size               int64  `json:"size"`
	BrowserDownloadURL string `json:"browser_download_url"`
}

type githubRelease struct {
	TagName    string               `json:"tag_name"`
	Draft      bool                 `json:"draft"`
	Prerelease bool                 `json:"prerelease"`
	Assets     []githubReleaseAsset `json:"assets"`
}

func selectStableReleaseAPK(releases []githubRelease) (tag, name, url string) {
	for _, rel := range releases {
		if rel.Draft || rel.Prerelease {
			continue
		}
		for _, asset := range rel.Assets {
			if strings.HasSuffix(strings.ToLower(asset.Name), ".apk") && asset.BrowserDownloadURL != "" {
				return rel.TagName, asset.Name, asset.BrowserDownloadURL
			}
		}
	}
	return "", "", ""
}

func normalizeReleaseVersion(tag, filename string) string {
	ver := strings.TrimSpace(tag)
	for _, prefix := range []string{"tvlab-tv-v", "tv-v", "v"} {
		if strings.HasPrefix(ver, prefix) {
			ver = strings.TrimPrefix(ver, prefix)
			break
		}
	}
	if ver == "" {
		ver = extractVersionFromFilename(filename)
	}
	return ver
}

type ProbeResult struct {
	ChannelID string `json:"channelId"`
	OK        bool   `json:"ok"`
	LatencyMs int64  `json:"latencyMs"`
	Detail    string `json:"detail"`
	CheckedAt string `json:"checkedAt"`
}

func (a *App) apkDir() string {
	return filepath.Join(a.dataDir, "apk")
}

func (a *App) apkFilePath() string {
	return filepath.Join(a.apkDir(), "tvlab-tv.apk")
}

func (a *App) apkMetaPath() string {
	return filepath.Join(a.apkDir(), "meta.json")
}

func (a *App) loadHostedAPK() *HostedAPK {
	raw, err := os.ReadFile(a.apkMetaPath())
	if err != nil {
		return nil
	}
	var meta HostedAPK
	if err := json.Unmarshal(raw, &meta); err != nil || meta.Size <= 0 {
		return nil
	}
	if _, err := os.Stat(a.apkFilePath()); err != nil {
		return nil
	}
	return &meta
}

func (a *App) GetHostedAPK() *HostedAPK {
	a.fusionMu.RLock()
	defer a.fusionMu.RUnlock()
	if a.hostedAPK == nil {
		return nil
	}
	cp := *a.hostedAPK
	return &cp
}

func (a *App) handleGetAPK(w http.ResponseWriter, r *http.Request) {
	origin := a.resolvePreviewOrigin(r)
	apk := a.GetHostedAPK()
	if apk == nil {
		writeJSON(w, http.StatusOK, map[string]any{"apk": nil, "downloadUrl": ""})
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{
		"apk":         apk,
		"downloadUrl": origin + "/tv/app.apk",
	})
}

func (a *App) handleUploadAPK(w http.ResponseWriter, r *http.Request) {
	r.Body = http.MaxBytesReader(w, r.Body, MaxHostedAPKBytes+65536)
	if err := r.ParseMultipartForm(8 << 20); err != nil {
		writeError(w, http.StatusBadRequest, "解析 APK 上传表单失败（文件需小于 80 MiB）")
		return
	}
	ver := strings.TrimSpace(r.FormValue("version"))
	file, hdr, err := r.FormFile("file")
	if err != nil {
		writeError(w, http.StatusBadRequest, "请选择要托管的 APK 文件")
		return
	}
	defer file.Close()

	data, err := io.ReadAll(io.LimitReader(file, MaxHostedAPKBytes+1))
	if err != nil {
		writeError(w, http.StatusBadRequest, "读取 APK 文件失败")
		return
	}
	if len(data) == 0 {
		writeError(w, http.StatusBadRequest, "APK 文件为空")
		return
	}
	if len(data) > MaxHostedAPKBytes {
		writeError(w, http.StatusRequestEntityTooLarge, "APK 文件超过 80 MiB")
		return
	}
	// APK 本质是 ZIP 归档，校验 PK\x03\x04 魔数
	if len(data) < 4 || !bytes.Equal(data[:4], []byte{'P', 'K', 0x03, 0x04}) {
		writeError(w, http.StatusBadRequest, "上传文件不是有效的 APK 安装包")
		return
	}
	filename := filepath.Base(strings.TrimSpace(hdr.Filename))
	if filename == "" || filename == "." {
		filename = "TVLab-TV.apk"
	}
	if ver == "" {
		ver = extractVersionFromFilename(filename)
	}
	if ver == "" {
		ver = a.version
	}

	sum := sha256.Sum256(data)
	meta := &HostedAPK{
		Version:    ver,
		Filename:   filename,
		Size:       int64(len(data)),
		SHA256:     hex.EncodeToString(sum[:]),
		UploadedAt: time.Now().UTC().Format(time.RFC3339),
	}
	if err := os.MkdirAll(a.apkDir(), 0o755); err != nil {
		writeError(w, http.StatusInternalServerError, err.Error())
		return
	}
	if err := config.AtomicWrite(a.apkFilePath(), data); err != nil {
		writeError(w, http.StatusInternalServerError, "写入 APK 失败: "+err.Error())
		return
	}
	metaBytes, _ := json.MarshalIndent(meta, "", "  ")
	if err := config.AtomicWrite(a.apkMetaPath(), append(metaBytes, '\n')); err != nil {
		writeError(w, http.StatusInternalServerError, "写入 APK 元数据失败: "+err.Error())
		return
	}

	a.fusionMu.Lock()
	a.hostedAPK = meta
	a.fusionMu.Unlock()
	a.stateMu.Lock()
	a.bootstrapKey = ""
	a.bootstrapCache = nil
	a.stateMu.Unlock()
	a.broadcastEvent("apk")

	origin := a.resolvePreviewOrigin(r)
	writeJSON(w, http.StatusOK, map[string]any{
		"apk":         meta,
		"downloadUrl": origin + "/tv/app.apk",
	})
}

func (a *App) handleDeleteAPK(w http.ResponseWriter, r *http.Request) {
	_ = os.RemoveAll(a.apkDir())
	a.fusionMu.Lock()
	a.hostedAPK = nil
	a.fusionMu.Unlock()
	a.stateMu.Lock()
	a.bootstrapKey = ""
	a.bootstrapCache = nil
	a.stateMu.Unlock()
	a.broadcastEvent("apk")
	writeJSON(w, http.StatusOK, map[string]any{"deleted": true})
}

func (a *App) handlePullRepoAPK(w http.ResponseWriter, r *http.Request) {
	var req struct {
		Repo string `json:"repo"`
	}
	_ = json.NewDecoder(io.LimitReader(r.Body, 4096)).Decode(&req)
	repo := strings.TrimSpace(req.Repo)
	if repo == "" {
		repo = a.Config().ApkRepo
	}
	if repo == "" {
		repo = config.DefaultApkRepo
	}
	if !validGitHubRepo(repo) {
		writeError(w, http.StatusBadRequest, "仓库名格式应为 owner/repo，例如 shwhy1998/tvlab")
		return
	}

	client := &http.Client{Timeout: 45 * time.Second}
	apiURL := "https://api.github.com/repos/" + repo + "/releases?per_page=10"
	httpReq, err := http.NewRequestWithContext(r.Context(), http.MethodGet, apiURL, nil)
	if err != nil {
		writeError(w, http.StatusBadRequest, "仓库地址无效")
		return
	}
	httpReq.Header.Set("Accept", "application/vnd.github+json")
	httpReq.Header.Set("User-Agent", "TVLab-Server/1.0")
	resp, err := client.Do(httpReq)
	if err != nil {
		writeError(w, http.StatusBadGateway, fmt.Sprintf("访问 GitHub Releases 失败：%v", err))
		return
	}
	defer resp.Body.Close()
	if resp.StatusCode == http.StatusNotFound {
		writeError(w, http.StatusNotFound, fmt.Sprintf("未找到仓库 %s 或暂无任何 Release（二期发布 TVLab TV APK 后即可一键拉取）", repo))
		return
	}
	if resp.StatusCode < 200 || resp.StatusCode >= 300 {
		writeError(w, http.StatusBadGateway, fmt.Sprintf("GitHub API 返回 HTTP %d", resp.StatusCode))
		return
	}

	var releases []githubRelease
	if err := json.NewDecoder(io.LimitReader(resp.Body, 2<<20)).Decode(&releases); err != nil {
		writeError(w, http.StatusBadGateway, "解析 GitHub Release 数据失败")
		return
	}

	foundTag, foundName, foundURL := selectStableReleaseAPK(releases)
	if foundURL == "" {
		writeError(w, http.StatusNotFound, fmt.Sprintf("仓库 %s 暂未发布包含 .apk 的正式版本（等待二期发布后即可一键拉取）", repo))
		return
	}

	dlReq, err := http.NewRequestWithContext(r.Context(), http.MethodGet, foundURL, nil)
	if err != nil {
		writeError(w, http.StatusBadGateway, "APK 下载链接无效")
		return
	}
	dlReq.Header.Set("User-Agent", "TVLab-Server/1.0")
	dlResp, err := client.Do(dlReq)
	if err != nil {
		writeError(w, http.StatusBadGateway, fmt.Sprintf("下载 APK 失败：%v", err))
		return
	}
	defer dlResp.Body.Close()
	if dlResp.StatusCode < 200 || dlResp.StatusCode >= 300 {
		writeError(w, http.StatusBadGateway, fmt.Sprintf("下载 APK 返回 HTTP %d", dlResp.StatusCode))
		return
	}
	data, err := io.ReadAll(io.LimitReader(dlResp.Body, MaxHostedAPKBytes+1))
	if err != nil || len(data) == 0 || len(data) > MaxHostedAPKBytes || len(data) < 4 || !bytes.Equal(data[:4], []byte{'P', 'K', 0x03, 0x04}) {
		writeError(w, http.StatusBadGateway, "下载的 APK 文件无效或超过体积上限")
		return
	}

	ver := normalizeReleaseVersion(foundTag, foundName)
	if ver == "" {
		ver = "1.0.0"
	}
	if ver == "" {
		ver = a.version
	}
	sum := sha256.Sum256(data)
	meta := &HostedAPK{
		Version:    ver,
		Filename:   filepath.Base(foundName),
		Size:       int64(len(data)),
		SHA256:     hex.EncodeToString(sum[:]),
		UploadedAt: time.Now().UTC().Format(time.RFC3339),
	}
	if err := os.MkdirAll(a.apkDir(), 0o755); err != nil {
		writeError(w, http.StatusInternalServerError, err.Error())
		return
	}
	if err := config.AtomicWrite(a.apkFilePath(), data); err != nil {
		writeError(w, http.StatusInternalServerError, "写入 APK 失败")
		return
	}
	metaBytes, _ := json.MarshalIndent(meta, "", "  ")
	if err := config.AtomicWrite(a.apkMetaPath(), append(metaBytes, '\n')); err != nil {
		writeError(w, http.StatusInternalServerError, "写入 APK 元数据失败")
		return
	}
	a.fusionMu.Lock()
	a.hostedAPK = meta
	a.fusionMu.Unlock()
	a.stateMu.Lock()
	a.bootstrapKey = ""
	a.bootstrapCache = nil
	a.stateMu.Unlock()
	a.broadcastEvent("apk")

	origin := a.resolvePreviewOrigin(r)
	writeJSON(w, http.StatusOK, map[string]any{
		"apk":         meta,
		"downloadUrl": origin + "/tv/app.apk",
	})
}

func validGitHubRepo(s string) bool {
	owner, name, ok := strings.Cut(s, "/")
	if !ok || owner == "" || name == "" || strings.Contains(name, "/") {
		return false
	}
	return config.ValidSafeFilename(owner) && config.ValidSafeFilename(name)
}

// ==================== 6 位配对码接入 ====================

const pairAlphabet = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ"

func generatePairCode() string {
	buf := make([]byte, 6)
	_, _ = rand.Read(buf)
	out := make([]byte, 6)
	for i := 0; i < 6; i++ {
		out[i] = pairAlphabet[int(buf[i])%len(pairAlphabet)]
	}
	return string(out)
}

func (a *App) ensureActivePairing(forceNew bool) PairingCode {
	now := time.Now()
	a.fusionMu.Lock()
	defer a.fusionMu.Unlock()
	if !forceNew && a.pairing != nil && now.Before(a.pairing.expiresAt) {
		return *a.pairing
	}
	exp := now.Add(PairingTTL)
	p := &PairingCode{
		Code:      generatePairCode(),
		ExpiresAt: exp.UTC().Format(time.RFC3339),
		expiresAt: exp,
	}
	a.pairing = p
	return *p
}

func (a *App) handleGetPairing(w http.ResponseWriter, r *http.Request) {
	writeJSON(w, http.StatusOK, a.ensureActivePairing(false))
}

func (a *App) handleCreatePairing(w http.ResponseWriter, r *http.Request) {
	writeJSON(w, http.StatusOK, a.ensureActivePairing(true))
}

func (a *App) handleTVPair(w http.ResponseWriter, r *http.Request) {
	body, err := io.ReadAll(io.LimitReader(r.Body, 4096))
	if err != nil {
		writeError(w, http.StatusBadRequest, "读取配对请求失败")
		return
	}
	var req struct {
		Code       string `json:"code"`
		ClientID   string `json:"clientId"`
		Name       string `json:"name"`
		Model      string `json:"model"`
		AppVersion string `json:"appVersion"`
	}
	if err := json.Unmarshal(body, &req); err != nil {
		writeError(w, http.StatusBadRequest, "配对请求格式错误")
		return
	}
	code := strings.ToUpper(strings.ReplaceAll(strings.TrimSpace(req.Code), "-", ""))
	cid := strings.TrimSpace(req.ClientID)
	if len(code) != 6 || cid == "" || len(cid) > 64 {
		writeError(w, http.StatusBadRequest, "请提供有效的 6 位配对码与客户端 ID")
		return
	}

	now := time.Now()
	a.fusionMu.Lock()
	valid := a.pairing != nil && now.Before(a.pairing.expiresAt) && a.pairing.Code == code
	a.fusionMu.Unlock()
	if !valid {
		writeError(w, http.StatusForbidden, "配对码无效或已过期，请在管理台刷新配对码")
		return
	}

	ip, _, err := net.SplitHostPort(r.RemoteAddr)
	if err != nil {
		ip = r.RemoteAddr
	}
	devName := strings.TrimSpace(req.Name)
	if devName == "" {
		devName = strings.TrimSpace(req.Model)
	}
	if devName == "" {
		devName = "TVLab TV (" + cid + ")"
	}

	a.persistMu.Lock()
	a.stateMu.RLock()
	rawCfg, _ := json.Marshal(a.cfg)
	a.stateMu.RUnlock()

	next := config.Default()
	_ = json.Unmarshal(rawCfg, next)

	var matched config.TvDevice
	found := false
	for i := range next.TvDevices {
		if next.TvDevices[i].ClientID == cid {
			if next.TvDevices[i].Name == "" {
				next.TvDevices[i].Name = devName
			}
			matched = next.TvDevices[i]
			found = true
			break
		}
	}
	if !found {
		pol := next.ClientPolicy
		pol.Normalize()
		idBytes := make([]byte, 12)
		_, _ = rand.Read(idBytes)
		matched = config.TvDevice{
			ID:       hex.EncodeToString(idBytes),
			Name:     devName,
			ClientID: cid,
			Policy:   &pol,
		}
		next.TvDevices = append(next.TvDevices, matched)
	}
	next.Normalize()
	if err := config.Save(filepath.Join(a.dataDir, "settings.json"), next); err != nil {
		a.persistMu.Unlock()
		writeError(w, http.StatusInternalServerError, "保存配对设备失败")
		return
	}
	nextTag, _ := config.Tag(next)
	a.stateMu.Lock()
	a.cfg = next
	a.cfgTag = nextTag
	a.stateMu.Unlock()
	a.persistMu.Unlock()

	a.fusionMu.Lock()
	a.clients[cid] = &ClientSession{
		ClientID:   cid,
		Name:       matched.Name,
		Model:      strings.TrimSpace(req.Model),
		AppVersion: strings.TrimSpace(req.AppVersion),
		IP:         ip,
		LastSeenAt: now.UTC().Format(time.RFC3339),
		Online:     true,
		lastSeen:   now,
	}
	a.fusionMu.Unlock()

	writeJSON(w, http.StatusOK, map[string]any{
		"paired":   true,
		"device":   matched,
		"policy":   next.EffectivePolicy(cid),
		"revision": strings.Trim(nextTag, `"`),
	})
}

func (a *App) serveHostedAPK(w http.ResponseWriter, r *http.Request) {
	meta := a.GetHostedAPK()
	if meta == nil {
		writeNotFound(w)
		return
	}
	f, err := os.Open(a.apkFilePath())
	if err != nil {
		writeNotFound(w)
		return
	}
	defer f.Close()
	info, err := f.Stat()
	if err != nil {
		writeNotFound(w)
		return
	}
	w.Header().Set("Content-Type", "application/vnd.android.package-archive")
	w.Header().Set("Content-Disposition", fmt.Sprintf(`attachment; filename="%s"`, strings.ReplaceAll(meta.Filename, `"`, "")))
	w.Header().Set("ETag", `"`+meta.SHA256[:16]+`"`)
	http.ServeContent(w, r, meta.Filename, info.ModTime(), f)
}

func (a *App) handleADBInstallHostedAPK(w http.ResponseWriter, r *http.Request) {
	var req struct {
		Address string `json:"address"`
		Launch  *bool  `json:"launch"`
	}
	if err := json.NewDecoder(io.LimitReader(r.Body, 4096)).Decode(&req); err != nil {
		writeError(w, http.StatusBadRequest, "请求格式错误")
		return
	}
	meta := a.GetHostedAPK()
	if meta == nil {
		writeError(w, http.StatusBadRequest, "请先在「客户端」页上传托管新版 TVLab APK")
		return
	}
	apkBytes, err := os.ReadFile(a.apkFilePath())
	if err != nil {
		writeError(w, http.StatusInternalServerError, "读取托管 APK 失败")
		return
	}
	launch := true
	if req.Launch != nil {
		launch = *req.Launch
	}
	ctx, cancel := context.WithTimeout(r.Context(), 120*time.Second)
	defer cancel()
	out, err := adb.InstallAPK(ctx, req.Address, a.ADB, apkBytes, launch)
	if err != nil {
		writeError(w, http.StatusBadGateway, err.Error())
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{"ok": true, "version": meta.Version, "output": out})
}

func extractVersionFromFilename(name string) string {
	lower := strings.ToLower(name)
	for i := 0; i < len(lower); i++ {
		if lower[i] >= '0' && lower[i] <= '9' {
			j := i
			dots := 0
			for j < len(lower) && ((lower[j] >= '0' && lower[j] <= '9') || lower[j] == '.') {
				if lower[j] == '.' {
					dots++
				}
				j++
			}
			cand := strings.Trim(lower[i:j], ".")
			if dots >= 1 && len(cand) >= 3 {
				return cand
			}
			i = j
		}
	}
	return ""
}

// ==================== TV 客户端心跳与在线状态 ====================

func (a *App) handleTVHeartbeat(w http.ResponseWriter, r *http.Request) {
	body, err := io.ReadAll(io.LimitReader(r.Body, 4096))
	if err != nil {
		writeError(w, http.StatusBadRequest, "读取心跳数据失败")
		return
	}
	var req struct {
		ClientID    string `json:"clientId"`
		Name        string `json:"name"`
		Model       string `json:"model"`
		AppVersion  string `json:"appVersion"`
		ChannelID   string `json:"channelId"`
		ChannelName string `json:"channelName"`
		LineLabel   string `json:"lineLabel"`
	}
	if err := json.Unmarshal(body, &req); err != nil {
		writeError(w, http.StatusBadRequest, "心跳 JSON 格式错误")
		return
	}
	cid := strings.TrimSpace(req.ClientID)
	if cid == "" || len(cid) > 64 {
		writeError(w, http.StatusBadRequest, "clientId 无效")
		return
	}
	ip, _, err := net.SplitHostPort(r.RemoteAddr)
	if err != nil {
		ip = r.RemoteAddr
	}
	now := time.Now()
	model := strings.TrimSpace(req.Model)
	parsedIP := net.ParseIP(ip)
	isLoopback := parsedIP != nil && parsedIP.IsLoopback()

	a.fusionMu.Lock()
	for k, v := range a.clients {
		if k != cid && v.IP == ip {
			if now.Sub(v.lastSeen) > ClientOnlineTTL || (!isLoopback && model != "" && v.Model == model) {
				delete(a.clients, k)
			}
		}
	}
	if len(a.clients) >= MaxActiveClients {
		if _, exists := a.clients[cid]; !exists {
			// 淘汰最久未活跃客户端
			var oldestKey string
			var oldestTime time.Time
			for k, v := range a.clients {
				if oldestKey == "" || v.lastSeen.Before(oldestTime) {
					oldestKey = k
					oldestTime = v.lastSeen
				}
			}
			if oldestKey != "" {
				delete(a.clients, oldestKey)
			}
		}
	}
	a.clients[cid] = &ClientSession{
		ClientID:    cid,
		Name:        strings.TrimSpace(req.Name),
		Model:       model,
		AppVersion:  strings.TrimSpace(req.AppVersion),
		ChannelID:   strings.TrimSpace(req.ChannelID),
		ChannelName: strings.TrimSpace(req.ChannelName),
		LineLabel:   strings.TrimSpace(req.LineLabel),
		IP:          ip,
		LastSeenAt:  now.UTC().Format(time.RFC3339),
		Online:      true,
		lastSeen:    now,
	}
	a.fusionMu.Unlock()

	a.stateMu.RLock()
	cfg := a.cfg
	rev := strings.Trim(a.cfgTag, `"`)
	a.stateMu.RUnlock()

	apkVer := ""
	if apk := a.GetHostedAPK(); apk != nil {
		apkVer = apk.Version
	}
	writeJSON(w, http.StatusOK, map[string]any{
		"ok":            true,
		"revision":      rev,
		"serverVersion": a.version,
		"apkVersion":    apkVer,
		"policy":        cfg.EffectivePolicy(cid),
	})
}

func (a *App) ListClients() []ClientSession {
	now := time.Now()
	a.fusionMu.RLock()
	out := make([]ClientSession, 0, len(a.clients))
	for _, s := range a.clients {
		cp := *s
		cp.Online = now.Sub(s.lastSeen) <= ClientOnlineTTL
		out = append(out, cp)
	}
	a.fusionMu.RUnlock()
	sort.Slice(out, func(i, j int) bool {
		if out[i].Online != out[j].Online {
			return out[i].Online
		}
		return out[i].LastSeenAt > out[j].LastSeenAt
	})
	return out
}

func (a *App) OnlineClientCount() int {
	now := time.Now()
	a.fusionMu.RLock()
	defer a.fusionMu.RUnlock()
	cnt := 0
	for _, s := range a.clients {
		if now.Sub(s.lastSeen) <= ClientOnlineTTL {
			cnt++
		}
	}
	return cnt
}

// ==================== 无感线路健康体检 ====================

func (a *App) handleGetProbes(w http.ResponseWriter, r *http.Request) {
	a.fusionMu.RLock()
	out := make([]ProbeResult, 0, len(a.probes))
	for _, p := range a.probes {
		out = append(out, p)
	}
	a.fusionMu.RUnlock()
	writeJSON(w, http.StatusOK, map[string]any{"results": out})
}

func (a *App) handleProbeChannels(w http.ResponseWriter, r *http.Request) {
	var req struct {
		ChannelIDs []string `json:"channelIds"`
	}
	_ = json.NewDecoder(io.LimitReader(r.Body, 1<<20)).Decode(&req)

	cfg := a.Config()
	filter := make(map[string]struct{}, len(req.ChannelIDs))
	for _, id := range req.ChannelIDs {
		filter[id] = struct{}{}
	}

	var targets []config.Channel
	for _, ch := range cfg.Channels {
		if len(filter) == 0 {
			targets = append(targets, ch)
		} else if _, ok := filter[ch.ID]; ok {
			targets = append(targets, ch)
		}
	}
	if len(targets) == 0 {
		writeJSON(w, http.StatusOK, map[string]any{"results": []ProbeResult{}})
		return
	}

	client := &http.Client{
		Timeout:   4 * time.Second,
		Transport: &http.Transport{Proxy: nil},
	}
	sem := make(chan struct{}, 4)
	var wg sync.WaitGroup
	var mu sync.Mutex
	results := make([]ProbeResult, 0, len(targets))

	for _, ch := range targets {
		channel := ch
		wg.Add(1)
		go func() {
			defer wg.Done()
			select {
			case sem <- struct{}{}:
				defer func() { <-sem }()
			case <-r.Context().Done():
				return
			}
			res := probeChannel(r.Context(), client, cfg, channel)
			mu.Lock()
			results = append(results, res)
			mu.Unlock()
		}()
	}
	wg.Wait()

	a.fusionMu.Lock()
	for _, res := range results {
		a.probes[res.ChannelID] = res
	}
	a.fusionMu.Unlock()

	writeJSON(w, http.StatusOK, map[string]any{"results": results})
}

func probeChannel(ctx context.Context, client *http.Client, cfg *config.Config, ch config.Channel) ProbeResult {
	checkedAt := time.Now().UTC().Format(time.RFC3339)
	var lastErr string
	var lastLatency int64
	for _, line := range ch.Lines {
		u := playlist.ResolveStreamURL(cfg, line)
		if !config.HTTPURL(u) {
			lastErr = "未配置转发网关，无法探测 rtp/udp 组播"
			continue
		}
		ok, latency, detail := probeStreamURL(ctx, client, u)
		lastLatency = latency
		if ok {
			return ProbeResult{
				ChannelID: ch.ID,
				OK:        true,
				LatencyMs: latency,
				Detail:    detail,
				CheckedAt: checkedAt,
			}
		}
		lastErr = detail
	}
	if lastErr == "" {
		lastErr = "无线路"
	}
	return ProbeResult{
		ChannelID: ch.ID,
		OK:        false,
		LatencyMs: lastLatency,
		Detail:    lastErr,
		CheckedAt: checkedAt,
	}
}

func probeStreamURL(ctx context.Context, client *http.Client, rawURL string) (bool, int64, string) {
	reqCtx, cancel := context.WithTimeout(ctx, 3500*time.Millisecond)
	defer cancel()
	req, err := http.NewRequestWithContext(reqCtx, http.MethodGet, rawURL, nil)
	if err != nil {
		return false, 0, "地址无效"
	}
	start := time.Now()
	resp, err := client.Do(req)
	latency := time.Since(start).Milliseconds()
	if err != nil {
		if errors.Is(err, context.DeadlineExceeded) {
			return false, latency, "连接超时"
		}
		return false, latency, "无法连接"
	}
	defer resp.Body.Close()
	if resp.StatusCode < 200 || resp.StatusCode >= 300 {
		return false, latency, fmt.Sprintf("HTTP %d", resp.StatusCode)
	}
	buf := make([]byte, 1024)
	n, _ := io.ReadAtLeast(resp.Body, buf, 188)
	if n <= 0 {
		return false, latency, "无流数据"
	}
	sample := buf[:n]
	// MPEG-TS 同步字节 0x47
	if bytes.IndexByte(sample, 0x47) >= 0 {
		return true, latency, fmt.Sprintf("TS 流正常 (%d ms)", latency)
	}
	if bytes.Contains(sample, []byte("#EXTM3U")) {
		return true, latency, fmt.Sprintf("HLS 正常 (%d ms)", latency)
	}
	return true, latency, fmt.Sprintf("可访问 (%d ms)", latency)
}
