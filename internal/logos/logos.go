package logos

import (
	"bytes"
	"context"
	"crypto/sha256"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"image"
	_ "image/gif"
	_ "image/jpeg"
	_ "image/png"
	"io"
	"net/http"
	"net/url"
	"os"
	"path/filepath"
	"strings"
	"sync"
	"time"

	"tvlab"
	"tvlab/internal/config"
)

const (
	MaxRemoteLogoBytes = 4 << 20 // 4 MiB
	MaxUploadLogoBytes = 2 << 20 // 2 MiB
	MaxCatalogBytes    = 2 << 20 // 2 MiB
	MaxLogoDimension   = 4096
)

type Status struct {
	ID     string `json:"id"`
	Source string `json:"source"`
	Error  string `json:"error"`
}

type SyncResult struct {
	Total      int      `json:"total"`
	Downloaded int      `json:"downloaded"`
	Removed    int      `json:"removed"`
	Failed     []string `json:"failed"`
	SyncedAt   string   `json:"syncedAt"`
	RepoURL    string   `json:"repoUrl"`
}

type repoMeta struct {
	RepoURL  string `json:"repoUrl"`
	SyncedAt string `json:"syncedAt"`
}

type Manager struct {
	dataDir string
	client  *http.Client
	sem     chan struct{}

	mu      sync.RWMutex
	pending map[string]*inflight
	results map[string]string // url -> "" (ok) or error message

	catalogSource string
	repoURL       string
	syncedAt      string
	catalogItems  []BuiltinLogo
	matchIndex    map[string]string
}

type inflight struct {
	done chan struct{}
	err  string
}

func NewManager(dataDir string, client *http.Client) *Manager {
	if client == nil {
		client = &http.Client{Timeout: 15 * time.Second}
	}
	_ = os.MkdirAll(filepath.Join(dataDir, "logos", "cache"), 0o755)
	_ = os.MkdirAll(filepath.Join(dataDir, "logos", "uploaded"), 0o755)
	m := &Manager{
		dataDir: dataDir,
		client:  client,
		sem:     make(chan struct{}, 4),
		pending: make(map[string]*inflight),
		results: make(map[string]string),
	}
	m.reloadCatalog()
	return m
}

func (m *Manager) repoDir() string {
	return filepath.Join(m.dataDir, "logos", "repo")
}

func (m *Manager) reloadCatalog() {
	m.mu.Lock()
	defer m.mu.Unlock()

	rawCat, err := os.ReadFile(filepath.Join(m.repoDir(), "catalog.json"))
	if err == nil {
		if items, perr := ParseCatalogJSON(rawCat); perr == nil && len(items) > 0 {
			var valid []BuiltinLogo
			for _, item := range items {
				if _, serr := os.Stat(filepath.Join(m.repoDir(), item.File)); serr == nil {
					valid = append(valid, item)
					continue
				}
				if _, eerr := tvlab.BuiltinLogosFS.ReadFile("logo/" + item.File); eerr == nil {
					valid = append(valid, item)
				}
			}
			if len(valid) > 0 {
				var meta repoMeta
				if rawMeta, merr := os.ReadFile(filepath.Join(m.repoDir(), "meta.json")); merr == nil {
					_ = json.Unmarshal(rawMeta, &meta)
				}
				m.catalogSource = "repo"
				m.repoURL = meta.RepoURL
				m.syncedAt = meta.SyncedAt
				m.catalogItems = valid
				m.matchIndex = BuildMatchIndex(valid)
				return
			}
		}
	}

	m.catalogSource = "embedded"
	m.repoURL = ""
	m.syncedAt = ""
	m.catalogItems = append([]BuiltinLogo(nil), embeddedCatalog...)
	m.matchIndex = BuildMatchIndex(m.catalogItems)
}

func (m *Manager) Catalog() CatalogSnapshot {
	m.mu.RLock()
	defer m.mu.RUnlock()
	return CatalogSnapshot{
		Source:   m.catalogSource,
		RepoURL:  m.repoURL,
		SyncedAt: m.syncedAt,
		Items:    append([]BuiltinLogo(nil), m.catalogItems...),
	}
}

func (m *Manager) MatchBuiltin(channelName string) string {
	key := NormalizeName(channelName)
	if key == "" {
		return ""
	}
	m.mu.RLock()
	file, ok := m.matchIndex[key]
	m.mu.RUnlock()
	if ok {
		return "builtin:" + file
	}
	return ""
}

// SyncFromRepo 从配置的仓库地址拉取 catalog.json 和台标图片，支持增删改并即时生效
func (m *Manager) SyncFromRepo(ctx context.Context, repoBaseURL string) (CatalogSnapshot, SyncResult, error) {
	base := strings.TrimRight(strings.TrimSpace(repoBaseURL), "/")
	if !config.HTTPURL(base) {
		return m.Catalog(), SyncResult{}, errors.New("台标仓库地址无效")
	}

	catURL := base + "/catalog.json"
	catBody, err := m.fetchBytes(ctx, catURL, MaxCatalogBytes, 20*time.Second)
	if err != nil {
		return m.Catalog(), SyncResult{}, fmt.Errorf("拉取仓库台标目录失败: %w", err)
	}
	items, err := ParseCatalogJSON(catBody)
	if err != nil {
		return m.Catalog(), SyncResult{}, fmt.Errorf("解析 catalog.json 失败: %w", err)
	}
	if len(items) == 0 {
		return m.Catalog(), SyncResult{}, errors.New("仓库 catalog.json 中没有有效台标条目")
	}

	if err := os.MkdirAll(m.repoDir(), 0o755); err != nil {
		return m.Catalog(), SyncResult{}, err
	}

	var wg sync.WaitGroup
	var resMu sync.Mutex
	downloaded := 0
	var failed []string
	keep := make(map[string]struct{}, len(items)+2)
	keep["catalog.json"] = struct{}{}
	keep["meta.json"] = struct{}{}

	for _, item := range items {
		keep[item.File] = struct{}{}
		it := item
		wg.Add(1)
		go func() {
			defer wg.Done()
			select {
			case m.sem <- struct{}{}:
				defer func() { <-m.sem }()
			case <-ctx.Done():
				resMu.Lock()
				failed = append(failed, it.File+": 已取消")
				resMu.Unlock()
				return
			}
			imgURL := base + "/" + url.PathEscape(it.File)
			data, derr := m.fetchBytes(ctx, imgURL, MaxRemoteLogoBytes, 20*time.Second)
			if derr != nil {
				resMu.Lock()
				failed = append(failed, fmt.Sprintf("%s: %v", it.File, derr))
				resMu.Unlock()
				return
			}
			if _, _, verr := ValidateImage(data, MaxRemoteLogoBytes); verr != nil {
				resMu.Lock()
				failed = append(failed, fmt.Sprintf("%s: %v", it.File, verr))
				resMu.Unlock()
				return
			}
			if werr := config.AtomicWrite(filepath.Join(m.repoDir(), it.File), data); werr != nil {
				resMu.Lock()
				failed = append(failed, fmt.Sprintf("%s: %v", it.File, werr))
				resMu.Unlock()
				return
			}
			resMu.Lock()
			downloaded++
			resMu.Unlock()
		}()
	}
	wg.Wait()

	if downloaded == 0 && len(failed) == len(items) {
		return m.Catalog(), SyncResult{}, fmt.Errorf("台标图片全部下载失败（示例：%s）", failed[0])
	}

	removed := 0
	if entries, rerr := os.ReadDir(m.repoDir()); rerr == nil {
		for _, e := range entries {
			if e.IsDir() {
				continue
			}
			if _, ok := keep[e.Name()]; !ok {
				if os.Remove(filepath.Join(m.repoDir(), e.Name())) == nil {
					removed++
				}
			}
		}
	}

	syncedAt := time.Now().UTC().Format("2006-01-02T15:04:05Z")
	cleanCat, _ := json.MarshalIndent(CatalogFile{Version: 1, Items: items}, "", "  ")
	if err := config.AtomicWrite(filepath.Join(m.repoDir(), "catalog.json"), append(cleanCat, '\n')); err != nil {
		return m.Catalog(), SyncResult{}, err
	}
	metaBytes, _ := json.MarshalIndent(repoMeta{RepoURL: base, SyncedAt: syncedAt}, "", "  ")
	_ = config.AtomicWrite(filepath.Join(m.repoDir(), "meta.json"), append(metaBytes, '\n'))

	m.reloadCatalog()
	if failed == nil {
		failed = []string{}
	}
	return m.Catalog(), SyncResult{
		Total:      len(items),
		Downloaded: downloaded,
		Removed:    removed,
		Failed:     failed,
		SyncedAt:   syncedAt,
		RepoURL:    base,
	}, nil
}

// ResetRepoSync 清除本地同步的仓库台标覆盖，回退到二进制内置台标库
func (m *Manager) ResetRepoSync() CatalogSnapshot {
	_ = os.RemoveAll(m.repoDir())
	m.reloadCatalog()
	return m.Catalog()
}

func (m *Manager) fetchBytes(ctx context.Context, rawURL string, maxBytes int, timeout time.Duration) ([]byte, error) {
	reqCtx, cancel := context.WithTimeout(ctx, timeout)
	defer cancel()
	req, err := http.NewRequestWithContext(reqCtx, http.MethodGet, rawURL, nil)
	if err != nil {
		return nil, err
	}
	req.Header.Set("User-Agent", "TVLab-Server/1.0")
	resp, err := m.client.Do(req)
	if err != nil {
		return nil, err
	}
	defer resp.Body.Close()
	if resp.StatusCode < 200 || resp.StatusCode >= 300 {
		return nil, fmt.Errorf("HTTP %d", resp.StatusCode)
	}
	data, err := io.ReadAll(io.LimitReader(resp.Body, int64(maxBytes)+1))
	if err != nil {
		return nil, err
	}
	if len(data) > maxBytes {
		return nil, fmt.Errorf("体积超过 %d MiB", maxBytes>>20)
	}
	return data, nil
}

func DetectImageType(data []byte) (mimeType string, ext string, ok bool) {
	switch {
	case bytes.HasPrefix(data, []byte{0x89, 'P', 'N', 'G', '\r', '\n', 0x1a, '\n'}):
		return "image/png", ".png", true
	case bytes.HasPrefix(data, []byte{0xff, 0xd8, 0xff}):
		return "image/jpeg", ".jpg", true
	case bytes.HasPrefix(data, []byte("GIF87a")) || bytes.HasPrefix(data, []byte("GIF89a")):
		return "image/gif", ".gif", true
	case len(data) >= 12 && bytes.HasPrefix(data, []byte("RIFF")) && bytes.Equal(data[8:12], []byte("WEBP")):
		return "image/webp", ".webp", true
	default:
		return "", "", false
	}
}

func ValidateImage(data []byte, maxBytes int) (mimeType string, ext string, err error) {
	if len(data) == 0 {
		return "", "", errors.New("图片内容为空")
	}
	if len(data) > maxBytes {
		return "", "", fmt.Errorf("图片体积超过 %d MiB", maxBytes>>20)
	}
	mimeType, ext, ok := DetectImageType(data)
	if !ok {
		return "", "", errors.New("台标需为 PNG、JPEG、WebP 或 GIF 图片")
	}
	if mimeType != "image/webp" {
		cfg, _, decErr := image.DecodeConfig(bytes.NewReader(data))
		if decErr != nil {
			return "", "", fmt.Errorf("台标图片无效: %w", decErr)
		}
		if cfg.Width <= 0 || cfg.Height <= 0 || cfg.Width > MaxLogoDimension || cfg.Height > MaxLogoDimension {
			return "", "", errors.New("台标尺寸超限（最大 4096x4096）")
		}
	}
	return mimeType, ext, nil
}

// SaveUpload 将上传图片保存到 logos/uploaded/<sha256><ext>，返回 "uploaded:<filename>"
func (m *Manager) SaveUpload(data []byte) (string, error) {
	_, ext, err := ValidateImage(data, MaxUploadLogoBytes)
	if err != nil {
		return "", err
	}
	sum := sha256.Sum256(data)
	filename := hex.EncodeToString(sum[:16]) + ext
	target := filepath.Join(m.dataDir, "logos", "uploaded", filename)
	if _, statErr := os.Stat(target); statErr != nil {
		if err := config.AtomicWrite(target, data); err != nil {
			return "", err
		}
	}
	return "uploaded:" + filename, nil
}

func (m *Manager) ReadBuiltin(file string) ([]byte, string, error) {
	if !isLogoImageFilename(file) {
		return nil, "", os.ErrNotExist
	}
	m.mu.RLock()
	useRepo := m.catalogSource == "repo"
	m.mu.RUnlock()

	if useRepo {
		if b, err := os.ReadFile(filepath.Join(m.repoDir(), file)); err == nil {
			if mt, _, ok := DetectImageType(b); ok {
				return b, mt, nil
			}
		}
	}
	data, err := tvlab.BuiltinLogosFS.ReadFile("logo/" + file)
	if err != nil {
		return nil, "", err
	}
	mt, _, ok := DetectImageType(data)
	if !ok {
		mt = "image/png"
	}
	return data, mt, nil
}

func (m *Manager) Resolve(logoRef string) (data []byte, mimeType string, pending bool, err error) {
	if logoRef == "" {
		return nil, "", false, os.ErrNotExist
	}
	if file, ok := strings.CutPrefix(logoRef, "builtin:"); ok {
		b, mt, err := m.ReadBuiltin(file)
		return b, mt, false, err
	}
	if file, ok := strings.CutPrefix(logoRef, "uploaded:"); ok {
		if !config.ValidSafeFilename(file) {
			return nil, "", false, os.ErrNotExist
		}
		b, err := os.ReadFile(filepath.Join(m.dataDir, "logos", "uploaded", file))
		if err != nil {
			return nil, "", false, err
		}
		mt, _, ok := DetectImageType(b)
		if !ok {
			return nil, "", false, os.ErrNotExist
		}
		return b, mt, false, nil
	}
	if config.HTTPURL(logoRef) {
		b, mt, err := m.readCachedRemote(logoRef)
		if errors.Is(err, os.ErrNotExist) {
			return nil, "", true, nil
		}
		return b, mt, false, err
	}
	return nil, "", false, os.ErrNotExist
}

func cacheKey(rawURL string) string {
	sum := sha256.Sum256([]byte(rawURL))
	return hex.EncodeToString(sum[:])
}

func (m *Manager) remoteCachePath(rawURL string) string {
	return filepath.Join(m.dataDir, "logos", "cache", cacheKey(rawURL))
}

func (m *Manager) readCachedRemote(rawURL string) ([]byte, string, error) {
	b, err := os.ReadFile(m.remoteCachePath(rawURL))
	if err != nil {
		return nil, "", os.ErrNotExist
	}
	mt, _, ok := DetectImageType(b)
	if !ok {
		return nil, "", os.ErrNotExist
	}
	return b, mt, nil
}

func (m *Manager) Prune(cfg *config.Config) {
	keepCache := make(map[string]struct{})
	keepUploaded := make(map[string]struct{})
	for _, ch := range cfg.Channels {
		if config.HTTPURL(ch.Logo) {
			keepCache[cacheKey(ch.Logo)] = struct{}{}
		} else if name, ok := strings.CutPrefix(ch.Logo, "uploaded:"); ok {
			keepUploaded[name] = struct{}{}
		}
	}

	if entries, err := os.ReadDir(filepath.Join(m.dataDir, "logos", "cache")); err == nil {
		for _, e := range entries {
			if e.IsDir() {
				continue
			}
			name := e.Name()
			if len(name) == 64 && isLowerHex(name) {
				if _, ok := keepCache[name]; !ok {
					_ = os.Remove(filepath.Join(m.dataDir, "logos", "cache", name))
				}
			}
		}
	}

	if entries, err := os.ReadDir(filepath.Join(m.dataDir, "logos", "uploaded")); err == nil {
		for _, e := range entries {
			if e.IsDir() {
				continue
			}
			if _, ok := keepUploaded[e.Name()]; !ok {
				_ = os.Remove(filepath.Join(m.dataDir, "logos", "uploaded", e.Name()))
			}
		}
	}

	m.mu.Lock()
	for u := range m.results {
		if _, ok := keepCache[cacheKey(u)]; !ok {
			delete(m.results, u)
		}
	}
	m.mu.Unlock()
}

func isLowerHex(s string) bool {
	for i := 0; i < len(s); i++ {
		c := s[i]
		if !((c >= '0' && c <= '9') || (c >= 'a' && c <= 'f')) {
			return false
		}
	}
	return true
}

func (m *Manager) FetchOne(ctx context.Context, rawURL string) string {
	m.mu.Lock()
	if job, ok := m.pending[rawURL]; ok {
		m.mu.Unlock()
		<-job.done
		return job.err
	}
	job := &inflight{done: make(chan struct{})}
	m.pending[rawURL] = job
	m.mu.Unlock()

	errMsg := m.downloadAndStore(ctx, rawURL)

	m.mu.Lock()
	job.err = errMsg
	m.results[rawURL] = errMsg
	delete(m.pending, rawURL)
	close(job.done)
	m.mu.Unlock()
	return errMsg
}

func (m *Manager) downloadAndStore(ctx context.Context, rawURL string) string {
	if !config.HTTPURL(rawURL) {
		return "无效的台标地址"
	}
	select {
	case m.sem <- struct{}{}:
		defer func() { <-m.sem }()
	case <-ctx.Done():
		return "下载已取消"
	}

	body, err := m.fetchBytes(ctx, rawURL, MaxRemoteLogoBytes, 12*time.Second)
	if err != nil {
		return fmt.Sprintf("下载失败: %v", err)
	}
	if _, _, err := ValidateImage(body, MaxRemoteLogoBytes); err != nil {
		return err.Error()
	}
	if err := config.AtomicWrite(m.remoteCachePath(rawURL), body); err != nil {
		return "保存台标缓存失败"
	}
	return ""
}

func (m *Manager) WarmBackground(urls []string, onlyMissing bool) {
	if len(urls) == 0 {
		return
	}
	seen := make(map[string]struct{}, len(urls))
	go func() {
		for _, u := range urls {
			if !config.HTTPURL(u) {
				continue
			}
			if _, dup := seen[u]; dup {
				continue
			}
			seen[u] = struct{}{}
			if onlyMissing {
				if _, _, err := m.readCachedRemote(u); err == nil {
					continue
				}
			}
			go m.FetchOne(context.Background(), u)
		}
	}()
}

func (m *Manager) RefreshAll(ctx context.Context, cfg *config.Config) []Status {
	unique := make(map[string]struct{})
	for _, ch := range cfg.Channels {
		if config.HTTPURL(ch.Logo) {
			unique[ch.Logo] = struct{}{}
		}
	}
	var wg sync.WaitGroup
	var mu sync.Mutex
	errMap := make(map[string]string, len(unique))
	for u := range unique {
		wg.Add(1)
		go func(target string) {
			defer wg.Done()
			msg := m.FetchOne(ctx, target)
			mu.Lock()
			errMap[target] = msg
			mu.Unlock()
		}(u)
	}
	wg.Wait()

	out := make([]Status, 0)
	for _, ch := range cfg.Channels {
		if config.HTTPURL(ch.Logo) {
			out = append(out, Status{
				ID:     ch.ID,
				Source: ch.Logo,
				Error:  errMap[ch.Logo],
			})
		}
	}
	return out
}

func (m *Manager) Report(cfg *config.Config) []Status {
	m.mu.RLock()
	defer m.mu.RUnlock()
	out := make([]Status, 0)
	for _, ch := range cfg.Channels {
		if !config.HTTPURL(ch.Logo) {
			continue
		}
		if msg, ok := m.results[ch.Logo]; ok {
			out = append(out, Status{ID: ch.ID, Source: ch.Logo, Error: msg})
		}
	}
	return out
}
