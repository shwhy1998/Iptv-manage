package epg

import (
	"bytes"
	"compress/gzip"
	"context"
	"encoding/json"
	"encoding/xml"
	"errors"
	"fmt"
	"io"
	"net/http"
	"os"
	"path/filepath"
	"sort"
	"strings"
	"sync"
	"time"
	_ "time/tzdata"

	"tvlab/internal/config"
	"tvlab/internal/logos"
	"tvlab/internal/playlist"
)

const (
	MaxDownloadBytes = 32 << 20 // 32 MiB
	MaxDecodedBytes  = 64 << 20 // 64 MiB
)

var shanghaiTZ = mustLoadShanghai()

func mustLoadShanghai() *time.Location {
	loc, err := time.LoadLocation("Asia/Shanghai")
	if err != nil {
		return time.FixedZone("CST", 8*3600)
	}
	return loc
}

type CacheFile struct {
	URL  string `json:"url"`
	Time string `json:"time"`
	XML  string `json:"xml"`
}

type GuideChannel struct {
	ID   string `json:"id"`
	Name string `json:"name"`
}

type Programme struct {
	Channel string `json:"channel"`
	Start   string `json:"start"`
	Stop    string `json:"stop"`
	Title   string `json:"title"`
	Desc    string `json:"desc,omitempty"`
}

type xmlEntry struct {
	id        string
	isChannel bool
	raw       string
}

type Guide struct {
	File       CacheFile
	Channels   []GuideChannel
	Entries    []xmlEntry
	Programmes map[string][]Programme // channelID -> programmes
}

type SourceReport struct {
	ID           string         `json:"id"`
	Name         string         `json:"name"`
	URL          string         `json:"url"`
	RefreshedAt  *string        `json:"refreshedAt"`
	Error        *string        `json:"error"`
	Channels     []GuideChannel `json:"channels"`
	MatchedCount int            `json:"matchedCount"`
}

type Manager struct {
	dataDir string
	client  *http.Client
	sem     chan struct{}

	mu      sync.RWMutex
	guides  map[string]*Guide
	pending map[string]*inflight
	results map[string]string // key(id|url) -> error message ("" means ok)
	onSwap  func()
}

type inflight struct {
	done chan struct{}
	err  string
}

func NewManager(dataDir string, client *http.Client, onSwap func()) *Manager {
	if client == nil {
		client = &http.Client{Timeout: 120 * time.Second}
	}
	_ = os.MkdirAll(filepath.Join(dataDir, "epg"), 0o755)
	return &Manager{
		dataDir: dataDir,
		client:  client,
		sem:     make(chan struct{}, 4),
		guides:  make(map[string]*Guide),
		pending: make(map[string]*inflight),
		results: make(map[string]string),
		onSwap:  onSwap,
	}
}

func (m *Manager) LoadCached(sources []config.Source) {
	m.mu.Lock()
	defer m.mu.Unlock()
	for _, src := range sources {
		if !config.ValidSourceID(src.ID) {
			continue
		}
		path := filepath.Join(m.dataDir, "epg", src.ID+".json")
		raw, err := os.ReadFile(path)
		if err != nil {
			continue
		}
		var cf CacheFile
		if err := json.Unmarshal(raw, &cf); err != nil {
			continue
		}
		if cf.URL != src.URL {
			continue
		}
		if guide, err := ParseGuide(cf); err == nil {
			m.guides[src.ID] = guide
		}
	}
}

func ParseGuide(cf CacheFile) (*Guide, error) {
	xmlStr := strings.TrimPrefix(cf.XML, "\ufeff")
	cf.XML = xmlStr
	dec := xml.NewDecoder(strings.NewReader(xmlStr))
	dec.Strict = false

	var (
		rootSeen   bool
		channels   []GuideChannel
		entries    []xmlEntry
		programmes = make(map[string][]Programme)
	)

	for {
		tok, err := dec.Token()
		if errors.Is(err, io.EOF) {
			break
		}
		if err != nil {
			return nil, fmt.Errorf("XMLTV 解析失败: %w", err)
		}
		start, ok := tok.(xml.StartElement)
		if !ok {
			continue
		}
		if !rootSeen {
			if start.Name.Local != "tv" {
				return nil, errors.New("节目单内容不是 XMLTV")
			}
			rootSeen = true
			continue
		}

		switch start.Name.Local {
		case "channel":
			var node struct {
				ID           string   `xml:"id,attr"`
				DisplayNames []string `xml:"display-name"`
				Inner        string   `xml:",innerxml"`
			}
			if err := dec.DecodeElement(&node, &start); err != nil {
				return nil, fmt.Errorf("解析 channel 失败: %w", err)
			}
			id := strings.TrimSpace(node.ID)
			if id == "" {
				continue
			}
			name := id
			for _, dn := range node.DisplayNames {
				if t := strings.TrimSpace(dn); t != "" {
					name = t
					break
				}
			}
			channels = append(channels, GuideChannel{ID: id, Name: name})
			entries = append(entries, xmlEntry{
				id:        id,
				isChannel: true,
				raw:       node.Inner,
			})

		case "programme":
			var node struct {
				Start   string   `xml:"start,attr"`
				Stop    string   `xml:"stop,attr"`
				Channel string   `xml:"channel,attr"`
				Titles  []string `xml:"title"`
				Descs   []string `xml:"desc"`
				Inner   string   `xml:",innerxml"`
				Attrs   []xml.Attr `xml:",any,attr"`
			}
			if err := dec.DecodeElement(&node, &start); err != nil {
				return nil, fmt.Errorf("解析 programme 失败: %w", err)
			}
			chID := strings.TrimSpace(node.Channel)
			if chID == "" {
				continue
			}
			var title, desc string
			for _, t := range node.Titles {
				if v := strings.TrimSpace(t); v != "" {
					title = v
					break
				}
			}
			for _, d := range node.Descs {
				if v := strings.TrimSpace(d); v != "" {
					desc = v
					break
				}
			}
			programmes[chID] = append(programmes[chID], Programme{
				Channel: chID,
				Start:   node.Start,
				Stop:    node.Stop,
				Title:   title,
				Desc:    desc,
			})
			// 重建不含 channel 属性的起始属性串，渲染时按映射后的 guide_id 注入
			var extraAttr strings.Builder
			if node.Start != "" {
				extraAttr.WriteString(` start="`)
				_ = xml.EscapeText(&extraAttr, []byte(node.Start))
				extraAttr.WriteByte('"')
			}
			if node.Stop != "" {
				extraAttr.WriteString(` stop="`)
				_ = xml.EscapeText(&extraAttr, []byte(node.Stop))
				extraAttr.WriteByte('"')
			}
			for _, a := range node.Attrs {
				if a.Name.Local == "start" || a.Name.Local == "stop" || a.Name.Local == "channel" {
					continue
				}
				extraAttr.WriteByte(' ')
				extraAttr.WriteString(a.Name.Local)
				extraAttr.WriteString(`="`)
				_ = xml.EscapeText(&extraAttr, []byte(a.Value))
				extraAttr.WriteByte('"')
			}
			entries = append(entries, xmlEntry{
				id:        chID,
				isChannel: false,
				raw:       extraAttr.String() + ">" + node.Inner,
			})
		default:
			if err := dec.Skip(); err != nil {
				return nil, err
			}
		}
	}

	if !rootSeen {
		return nil, errors.New("节目单内容不是 XMLTV")
	}
	if len(channels) == 0 {
		return nil, errors.New("XMLTV 中没有频道")
	}
	return &Guide{
		File:       cf,
		Channels:   channels,
		Entries:    entries,
		Programmes: programmes,
	}, nil
}

func (m *Manager) currentLocked(src config.Source) *Guide {
	g := m.guides[src.ID]
	if g != nil && g.File.URL == src.URL {
		return g
	}
	return nil
}

func (m *Manager) RenderXMLTV(cfg *config.Config) string {
	selected := make(map[string]map[string]struct{})
	for _, ch := range cfg.Channels {
		if ch.EpgSourceID != "" && ch.EpgID != "" {
			if selected[ch.EpgSourceID] == nil {
				selected[ch.EpgSourceID] = make(map[string]struct{})
			}
			selected[ch.EpgSourceID][ch.EpgID] = struct{}{}
		}
	}

	m.mu.RLock()
	defer m.mu.RUnlock()

	var defs strings.Builder
	var progs strings.Builder
	defs.WriteString("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<tv>")

	for _, src := range cfg.EpgSources {
		ids := selected[src.ID]
		if len(ids) == 0 {
			continue
		}
		guide := m.currentLocked(src)
		if guide == nil {
			continue
		}
		for _, entry := range guide.Entries {
			if _, ok := ids[entry.id]; !ok {
				continue
			}
			mappedID := playlist.GuideID(src, entry.id, cfg.EpgSources)
			if entry.isChannel {
				defs.WriteString(`<channel id="`)
				_ = xml.EscapeText(&defs, []byte(mappedID))
				defs.WriteString(`">`)
				defs.WriteString(entry.raw)
				defs.WriteString(`</channel>`)
			} else {
				progs.WriteString(`<programme channel="`)
				_ = xml.EscapeText(&progs, []byte(mappedID))
				progs.WriteByte('"')
				progs.WriteString(entry.raw)
				progs.WriteString(`</programme>`)
			}
		}
	}

	defs.WriteString(progs.String())
	defs.WriteString("</tv>")
	return defs.String()
}

func (m *Manager) Report(cfg *config.Config) []SourceReport {
	matchedBySource := make(map[string]int)
	for _, ch := range cfg.Channels {
		if ch.EpgSourceID != "" && ch.EpgID != "" {
			matchedBySource[ch.EpgSourceID]++
		}
	}

	m.mu.RLock()
	defer m.mu.RUnlock()

	out := make([]SourceReport, 0, len(cfg.EpgSources))
	for _, src := range cfg.EpgSources {
		item := SourceReport{
			ID:           src.ID,
			Name:         src.Name,
			URL:          src.URL,
			Channels:     []GuideChannel{},
			MatchedCount: matchedBySource[src.ID],
		}
		if g := m.currentLocked(src); g != nil {
			t := g.File.Time
			item.RefreshedAt = &t
			item.Channels = g.Channels
		}
		if errMsg, ok := m.results[src.ID+"|"+src.URL]; ok && errMsg != "" {
			msg := errMsg
			item.Error = &msg
		}
		out = append(out, item)
	}
	return out
}

// ProgramsToday 返回指定 EPG 源与频道在今日（北京时间）的节目单，用于管理台在线核对
func (m *Manager) ProgramsToday(src config.Source, channelID string, now time.Time) []Programme {
	m.mu.RLock()
	guide := m.currentLocked(src)
	m.mu.RUnlock()
	if guide == nil {
		return []Programme{}
	}
	all := guide.Programmes[channelID]
	if len(all) == 0 {
		return []Programme{}
	}
	today := now.In(shanghaiTZ).Format("20060102")
	var filtered []Programme
	for _, p := range all {
		if len(p.Start) >= 8 && p.Start[:8] == today {
			filtered = append(filtered, p)
		}
	}
	if len(filtered) == 0 {
		// 若今日无数据则返回前 20 条，避免用户误以为解析失败
		limit := len(all)
		if limit > 20 {
			limit = 20
		}
		filtered = append([]Programme(nil), all[:limit]...)
	}
	sort.Slice(filtered, func(i, j int) bool {
		return filtered[i].Start < filtered[j].Start
	})
	return filtered
}

// LatestUpdatedAt 返回所有已启用 EPG 源中最近的刷新时间戳
func (m *Manager) LatestUpdatedAt(cfg *config.Config) string {
	m.mu.RLock()
	defer m.mu.RUnlock()
	latest := ""
	for _, src := range cfg.EpgSources {
		if g := m.currentLocked(src); g != nil && g.File.Time > latest {
			latest = g.File.Time
		}
	}
	return latest
}

// ExportClientJSON 导出面向 TVLab TV 客户端的精简结构化节目单（按频道 ID 索引，包含今日与明日）
func (m *Manager) ExportClientJSON(cfg *config.Config, now time.Time) map[string][]Programme {
	sourceByID := make(map[string]config.Source, len(cfg.EpgSources))
	for _, s := range cfg.EpgSources {
		sourceByID[s.ID] = s
	}
	t := now.In(shanghaiTZ)
	today := t.Format("20060102")
	tomorrow := t.AddDate(0, 0, 1).Format("20060102")

	m.mu.RLock()
	defer m.mu.RUnlock()

	out := make(map[string][]Programme)
	for _, ch := range cfg.Channels {
		if ch.EpgSourceID == "" || ch.EpgID == "" {
			continue
		}
		src, ok := sourceByID[ch.EpgSourceID]
		if !ok {
			continue
		}
		g := m.currentLocked(src)
		if g == nil {
			continue
		}
		all := g.Programmes[ch.EpgID]
		if len(all) == 0 {
			continue
		}
		var list []Programme
		for _, p := range all {
			if len(p.Start) >= 8 && (p.Start[:8] == today || p.Start[:8] == tomorrow) {
				list = append(list, p)
			}
		}
		if len(list) == 0 {
			continue
		}
		sort.Slice(list, func(i, j int) bool {
			return list[i].Start < list[j].Start
		})
		out[ch.ID] = list
	}
	return out
}

// MatchChannel 按频道名在所有已缓存 EPG 源中自动匹配最佳 EPG 频道
func (m *Manager) MatchChannel(cfg *config.Config, channelName string) (sourceID, epgID string) {
	target := logos.NormalizeName(channelName)
	if target == "" {
		return "", ""
	}
	m.mu.RLock()
	defer m.mu.RUnlock()
	for _, src := range cfg.EpgSources {
		g := m.currentLocked(src)
		if g == nil {
			continue
		}
		for _, ch := range g.Channels {
			if logos.NormalizeName(ch.Name) == target || logos.NormalizeName(ch.ID) == target {
				return src.ID, ch.ID
			}
		}
	}
	return "", ""
}

func (m *Manager) RefreshOne(ctx context.Context, src config.Source) error {
	if !config.ValidSourceID(src.ID) {
		return errors.New("EPG 源 ID 无效")
	}
	key := src.ID + "|" + src.URL
	m.mu.Lock()
	if job, ok := m.pending[key]; ok {
		m.mu.Unlock()
		<-job.done
		if job.err != "" {
			return errors.New(job.err)
		}
		return nil
	}
	job := &inflight{done: make(chan struct{})}
	m.pending[key] = job
	m.mu.Unlock()

	guide, serialized, err := m.fetchAndParse(ctx, src)
	errMsg := ""
	if err != nil {
		errMsg = err.Error()
	} else {
		path := filepath.Join(m.dataDir, "epg", src.ID+".json")
		if writeErr := config.AtomicWrite(path, serialized); writeErr != nil {
			err = writeErr
			errMsg = writeErr.Error()
		}
	}

	m.mu.Lock()
	if err == nil {
		m.guides[src.ID] = guide
	}
	job.err = errMsg
	m.results[key] = errMsg
	delete(m.pending, key)
	close(job.done)
	m.mu.Unlock()

	if err == nil && m.onSwap != nil {
		m.onSwap()
	}
	return err
}

func (m *Manager) fetchAndParse(ctx context.Context, src config.Source) (*Guide, []byte, error) {
	if !config.HTTPURL(src.URL) {
		return nil, nil, errors.New("无效的 XMLTV 地址")
	}
	select {
	case m.sem <- struct{}{}:
		defer func() { <-m.sem }()
	case <-ctx.Done():
		return nil, nil, errors.New("下载已取消")
	}

	reqCtx, cancel := context.WithTimeout(ctx, 120*time.Second)
	defer cancel()
	req, err := http.NewRequestWithContext(reqCtx, http.MethodGet, src.URL, nil)
	if err != nil {
		return nil, nil, errors.New("EPG 地址无效")
	}
	resp, err := m.client.Do(req)
	if err != nil {
		return nil, nil, fmt.Errorf("下载失败: %w", err)
	}
	defer resp.Body.Close()
	if resp.StatusCode < 200 || resp.StatusCode >= 300 {
		return nil, nil, fmt.Errorf("远程服务器返回 HTTP %d", resp.StatusCode)
	}
	raw, err := io.ReadAll(io.LimitReader(resp.Body, MaxDownloadBytes+1))
	if err != nil {
		return nil, nil, fmt.Errorf("读取响应失败: %w", err)
	}
	if len(raw) > MaxDownloadBytes {
		return nil, nil, fmt.Errorf("下载内容超过 %d MiB", MaxDownloadBytes>>20)
	}
	if len(raw) >= 2 && raw[0] == 31 && raw[1] == 139 {
		gz, err := gzip.NewReader(bytes.NewReader(raw))
		if err != nil {
			return nil, nil, fmt.Errorf("gzip 解压失败: %w", err)
		}
		decoded, err := io.ReadAll(io.LimitReader(gz, MaxDecodedBytes+1))
		_ = gz.Close()
		if err != nil {
			return nil, nil, fmt.Errorf("gzip 读取失败: %w", err)
		}
		if len(decoded) > MaxDecodedBytes {
			return nil, nil, fmt.Errorf("解压后的节目单超过 %d MiB", MaxDecodedBytes>>20)
		}
		raw = decoded
	}

	cf := CacheFile{
		URL:  src.URL,
		Time: time.Now().UTC().Format("2006-01-02T15:04:05.000Z"),
		XML:  strings.TrimPrefix(string(raw), "\ufeff"),
	}
	guide, err := ParseGuide(cf)
	if err != nil {
		return nil, nil, err
	}
	serialized, err := json.Marshal(guide.File)
	if err != nil {
		return nil, nil, err
	}
	return guide, serialized, nil
}

func (m *Manager) PruneRemoved(cfg *config.Config) {
	keepID := make(map[string]struct{}, len(cfg.EpgSources))
	keepKey := make(map[string]struct{}, len(cfg.EpgSources))
	for _, s := range cfg.EpgSources {
		keepID[s.ID] = struct{}{}
		keepKey[s.ID+"|"+s.URL] = struct{}{}
	}
	m.mu.Lock()
	for id := range m.guides {
		if _, ok := keepID[id]; !ok {
			delete(m.guides, id)
			_ = os.Remove(filepath.Join(m.dataDir, "epg", id+".json"))
		}
	}
	for k := range m.results {
		if _, ok := keepKey[k]; !ok {
			delete(m.results, k)
		}
	}
	m.mu.Unlock()
}

func (m *Manager) WarmBackground(sources []config.Source) {
	for _, s := range sources {
		src := s
		go func() {
			_ = m.RefreshOne(context.Background(), src)
		}()
	}
}

// StartScheduler 按北京时间定时刷新，并在 NAS 休眠/重启错过刷新时间点时自动补刷
func (m *Manager) StartScheduler(ctx context.Context, getConfig func() *config.Config) {
	go func() {
		ticker := time.NewTicker(15 * time.Second)
		defer ticker.Stop()

		check := func() {
			cfg := getConfig()
			if len(cfg.EpgSources) == 0 {
				return
			}
			now := time.Now().In(shanghaiTZ)
			dueTime := latestScheduledTime(now, cfg.EpgRefreshTimes)

			var toRefresh []config.Source
			m.mu.RLock()
			for _, src := range cfg.EpgSources {
				g := m.currentLocked(src)
				if g == nil {
					toRefresh = append(toRefresh, src)
					continue
				}
				if !dueTime.IsZero() {
					if last, err := time.Parse(time.RFC3339Nano, g.File.Time); err == nil {
						if last.In(shanghaiTZ).Before(dueTime) {
							toRefresh = append(toRefresh, src)
						}
					}
				}
			}
			m.mu.RUnlock()
			m.WarmBackground(toRefresh)
		}

		// 启动立即检查一次（缺失缓存或错过刷新时间点立刻补刷）
		check()
		for {
			select {
			case <-ctx.Done():
				return
			case <-ticker.C:
				check()
			}
		}
	}()
}

// latestScheduledTime 返回 <= now 的最近一次计划刷新时间（北京时间）
func latestScheduledTime(now time.Time, times []string) time.Time {
	var best time.Time
	for _, dayOffset := range []int{0, -1} {
		day := now.AddDate(0, 0, dayOffset)
		for _, hhmm := range times {
			if len(hhmm) != 5 || hhmm[2] != ':' {
				continue
			}
			var h, min int
			if _, err := fmt.Sscanf(hhmm, "%d:%d", &h, &min); err != nil {
				continue
			}
			candidate := time.Date(day.Year(), day.Month(), day.Day(), h, min, 0, 0, shanghaiTZ)
			if !candidate.After(now) && candidate.After(best) {
				best = candidate
			}
		}
		if !best.IsZero() {
			break
		}
	}
	return best
}
