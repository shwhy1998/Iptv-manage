package config

import (
	"crypto/sha256"
	"encoding/base64"
	"encoding/json"
	"errors"
	"fmt"
	"net"
	"net/url"
	"os"
	"path/filepath"
	"slices"
	"strconv"
	"strings"
)

const (
	DefaultLogoRepoURL = "https://raw.githubusercontent.com/shwhy1998/tvlab/main/logo"
	DefaultApkRepo     = "shwhy1998/tvlab"
)

type Gateway struct {
	BaseURL string `json:"baseUrl"`
	Token   string `json:"token,omitempty"`
}

// ClientPolicy 管理台下发给 TVLab TV 客户端的远程配置（"auto" 或 0 表示保持电视本地设置）
type ClientPolicy struct {
	AspectRatio        string `json:"aspectRatio"`        // auto, fit, fill, 16:9, 4:3
	AudioDecoder       string `json:"audioDecoder"`       // auto, ffmpeg, system
	ChannelSwitchOrder string `json:"channelSwitchOrder"` // auto, normal, reverse
	AutoSwitchLine     string `json:"autoSwitchLine"`     // auto, on, off
	ShowClock          string `json:"showClock"`          // auto, on, off
	ShowLogo           string `json:"showLogo"`           // auto, on, off
	ShowEpgProgress    string `json:"showEpgProgress"`    // auto, on, off
	AutoStartOnBoot    string `json:"autoStartOnBoot"`    // auto, on, off
	OsdTimeoutSec      int    `json:"osdTimeoutSec"`      // 0=auto, 3..15
}

type Config struct {
	Gateway         Gateway      `json:"gateway"`
	ClientPolicy    ClientPolicy `json:"clientPolicy"`
	ApkRepo         string       `json:"apkRepo"`
	LogoRepoURL     string       `json:"logoRepoUrl"`
	Channels        []Channel    `json:"channels"`
	Groups          []string     `json:"groups,omitempty"`
	EpgSources      []Source     `json:"epgSources"`
	EpgRefreshTimes []string     `json:"epgRefreshTimes"`
	FCC             string       `json:"fcc"`
	FCCType         string       `json:"fccType"`
	TvDevices       []TvDevice   `json:"tvDevices,omitempty"`
}

type TvDevice struct {
	ID            string        `json:"id"`
	Name          string        `json:"name"`
	ClientID      string        `json:"clientId,omitempty"`
	Address       string        `json:"address,omitempty"`
	AllowedGroups []string      `json:"allowedGroups,omitempty"`
	Policy        *ClientPolicy `json:"policy,omitempty"`
	PlaylistURL   string        `json:"playlistUrl,omitempty"`
}

type Channel struct {
	ID          string `json:"id"`
	Name        string `json:"name"`
	Group       string `json:"group"`
	Logo        string `json:"logo"`
	EpgID       string `json:"epgId"`
	EpgSourceID string `json:"epgSourceId"`
	Lines       []Line `json:"lines"`
}

type Line struct {
	Protocol string `json:"protocol"` // rtp, udp, http, https
	Target   string `json:"target"`
	Label    string `json:"label"`
	Mode     string `json:"mode"` // inherit, custom, off
	FCC      string `json:"fcc"`
	FCCType  string `json:"fccType"` // telecom, huawei
}

type Source struct {
	ID   string `json:"id"`
	Name string `json:"name"`
	URL  string `json:"url"`
}

func DefaultRefreshTimes() []string {
	return []string{"00:40", "06:40", "13:40", "18:40"}
}

func DefaultClientPolicy() ClientPolicy {
	return ClientPolicy{
		AspectRatio:        "auto",
		AudioDecoder:       "ffmpeg",
		ChannelSwitchOrder: "auto",
		AutoSwitchLine:     "on",
		ShowClock:          "on",
		ShowLogo:           "on",
		ShowEpgProgress:    "on",
		AutoStartOnBoot:    "auto",
		OsdTimeoutSec:      5,
	}
}

func Default() *Config {
	return &Config{
		Gateway:         Gateway{},
		ClientPolicy:    DefaultClientPolicy(),
		ApkRepo:         DefaultApkRepo,
		LogoRepoURL:     DefaultLogoRepoURL,
		Channels:        []Channel{},
		Groups:          []string{},
		EpgSources:      []Source{},
		EpgRefreshTimes: DefaultRefreshTimes(),
		FCC:             "",
		FCCType:         "telecom",
		TvDevices:       []TvDevice{},
	}
}

func Load(path string) (*Config, error) {
	raw, err := os.ReadFile(path)
	if err != nil {
		if errors.Is(err, os.ErrNotExist) {
			return Default(), nil
		}
		return nil, err
	}
	trimmed := strings.TrimPrefix(string(raw), "\ufeff")
	cfg := Default()
	if err := json.Unmarshal([]byte(trimmed), cfg); err != nil {
		return nil, fmt.Errorf("配置 JSON 解析失败: %w", err)
	}
	cfg.Normalize()
	// Older versions could rename or delete a group without updating devices.
	// Keep those restrictions editable as empty groups instead of granting all.
	for _, group := range cfg.missingDeviceGroups() {
		if strings.TrimSpace(group) != "" {
			cfg.Groups = append(cfg.Groups, group)
		}
	}
	return cfg, nil
}

func (c *Config) missingDeviceGroups() []string {
	known := make(map[string]bool, len(c.Groups))
	for _, group := range c.Groups {
		known[group] = true
	}
	for _, ch := range c.Channels {
		known[ch.Group] = true
	}
	var missing []string
	for _, device := range c.TvDevices {
		for _, group := range device.AllowedGroups {
			if !known[group] {
				missing = append(missing, group)
				known[group] = true
			}
		}
	}
	return missing
}

func normEnum(val string, allowed []string, fallback string) string {
	v := strings.TrimSpace(strings.ToLower(val))
	for _, a := range allowed {
		if v == a {
			return v
		}
	}
	return fallback
}

func (p *ClientPolicy) Normalize() {
	def := DefaultClientPolicy()
	p.AspectRatio = normEnum(p.AspectRatio, []string{"auto", "fit", "fill", "16:9", "4:3"}, def.AspectRatio)
	p.AudioDecoder = normEnum(p.AudioDecoder, []string{"auto", "ffmpeg", "system"}, def.AudioDecoder)
	p.ChannelSwitchOrder = normEnum(p.ChannelSwitchOrder, []string{"auto", "normal", "reverse"}, def.ChannelSwitchOrder)
	p.AutoSwitchLine = normEnum(p.AutoSwitchLine, []string{"auto", "on", "off"}, def.AutoSwitchLine)
	p.ShowClock = normEnum(p.ShowClock, []string{"auto", "on", "off"}, def.ShowClock)
	p.ShowLogo = normEnum(p.ShowLogo, []string{"auto", "on", "off"}, def.ShowLogo)
	p.ShowEpgProgress = normEnum(p.ShowEpgProgress, []string{"auto", "on", "off"}, def.ShowEpgProgress)
	p.AutoStartOnBoot = normEnum(p.AutoStartOnBoot, []string{"auto", "on", "off"}, def.AutoStartOnBoot)
	if p.OsdTimeoutSec < 0 || p.OsdTimeoutSec > 30 {
		p.OsdTimeoutSec = def.OsdTimeoutSec
	}
}

func (c *Config) Normalize() {
	c.Gateway.BaseURL = strings.TrimRight(strings.TrimSpace(c.Gateway.BaseURL), "/")
	c.Gateway.Token = strings.TrimSpace(c.Gateway.Token)
	c.ClientPolicy.Normalize()
	c.ApkRepo = strings.TrimSpace(c.ApkRepo)
	if c.ApkRepo == "" {
		c.ApkRepo = DefaultApkRepo
	}
	c.LogoRepoURL = strings.TrimRight(strings.TrimSpace(c.LogoRepoURL), "/")
	if c.LogoRepoURL == "" {
		c.LogoRepoURL = DefaultLogoRepoURL
	}
	if c.Channels == nil {
		c.Channels = []Channel{}
	}
	for i := range c.Channels {
		if c.Channels[i].Lines == nil {
			c.Channels[i].Lines = []Line{}
		}
		for j := range c.Channels[i].Lines {
			l := &c.Channels[i].Lines[j]
			l.Protocol = strings.ToLower(strings.TrimSpace(l.Protocol))
			l.Target = strings.TrimSpace(l.Target)
			l.Label = strings.TrimSpace(l.Label)
			if l.Protocol == "http" || l.Protocol == "https" {
				l.Mode = "off"
				l.FCC = ""
				l.FCCType = ""
			} else if l.FCCType == "" {
				l.FCCType = "telecom"
			}
		}
	}
	if c.EpgSources == nil {
		c.EpgSources = []Source{}
	}
	if len(c.EpgRefreshTimes) == 0 {
		c.EpgRefreshTimes = DefaultRefreshTimes()
	}
	if c.FCCType == "" {
		c.FCCType = "telecom"
	}
	if c.TvDevices == nil {
		c.TvDevices = []TvDevice{}
	}
	for i := range c.TvDevices {
		c.TvDevices[i].Name = strings.TrimSpace(c.TvDevices[i].Name)
		c.TvDevices[i].ClientID = strings.TrimSpace(c.TvDevices[i].ClientID)
		c.TvDevices[i].Address = strings.TrimSpace(c.TvDevices[i].Address)
		c.TvDevices[i].PlaylistURL = strings.TrimSpace(c.TvDevices[i].PlaylistURL)
		if c.TvDevices[i].Policy != nil {
			c.TvDevices[i].Policy.Normalize()
		}
	}
}

// EffectivePolicy 返回指定客户端的生效远程配置（优先设备专属配置，否则回退默认策略）
func (c *Config) EffectivePolicy(clientID string) ClientPolicy {
	if clientID != "" {
		for _, d := range c.TvDevices {
			if d.ClientID == clientID && d.Policy != nil {
				return *d.Policy
			}
		}
	}
	return c.ClientPolicy
}

func Save(path string, cfg *Config) error {
	data, err := json.MarshalIndent(cfg, "", "  ")
	if err != nil {
		return err
	}
	data = append(data, '\n')
	return AtomicWrite(path, data)
}

func Tag(cfg *Config) (string, error) {
	data, err := json.Marshal(cfg)
	if err != nil {
		return "", err
	}
	sum := sha256.Sum256(data)
	return `"` + base64.RawURLEncoding.EncodeToString(sum[:]) + `"`, nil
}

func (c *Config) FCCFor(line Line) (string, string) {
	if line.Protocol != "rtp" {
		return "", ""
	}
	switch line.Mode {
	case "inherit":
		return c.FCC, c.FCCType
	case "custom":
		return line.FCC, line.FCCType
	default:
		return "", ""
	}
}

func (c *Config) Validate() error {
	c.Normalize()

	if missing := c.missingDeviceGroups(); len(missing) > 0 {
		return fmt.Errorf("电视设备仍引用不存在的分组「%s」，请先调整可见分组", missing[0])
	}
	if c.Gateway.BaseURL != "" && !HTTPURL(c.Gateway.BaseURL) {
		return errors.New("转发网关地址需为有效的 HTTP(S) 地址，例如 http://192.168.1.1:5140")
	}
	if c.LogoRepoURL != "" && !HTTPURL(c.LogoRepoURL) {
		return errors.New("台标仓库地址需为有效的 HTTP(S) 地址")
	}
	if len(c.EpgRefreshTimes) == 0 {
		return errors.New("请至少填写一个 24 小时制刷新时间，例如 06:40")
	}
	for _, t := range c.EpgRefreshTimes {
		if !validHHMM(t) {
			return errors.New("请至少填写一个 24 小时制刷新时间，例如 06:40")
		}
	}
	slices.Sort(c.EpgRefreshTimes)
	c.EpgRefreshTimes = slices.Compact(c.EpgRefreshTimes)

	sources := make(map[string]struct{}, len(c.EpgSources))
	for _, s := range c.EpgSources {
		if !ValidSourceID(s.ID) {
			return errors.New("EPG 源 ID 无效或重复")
		}
		if _, dup := sources[s.ID]; dup {
			return errors.New("EPG 源 ID 无效或重复")
		}
		sources[s.ID] = struct{}{}
		if strings.TrimSpace(s.Name) == "" || !HTTPURL(s.URL) {
			return errors.New("请输入 EPG 源名称和有效的 XMLTV 地址")
		}
	}

	if c.FCC != "" && !validIPv4Port(c.FCC) {
		return errors.New("默认 FCC 地址应为 IPv4:端口")
	}

	channelIDs := make(map[string]struct{}, len(c.Channels))
	routes := make(map[string]struct{})
	for _, ch := range c.Channels {
		if strings.TrimSpace(ch.ID) == "" || strings.ContainsAny(ch.ID, "/\\") {
			return errors.New("频道 ID 不能为空或包含斜杠")
		}
		if _, dup := channelIDs[ch.ID]; dup {
			return fmt.Errorf("频道 ID 重复: %s", ch.ID)
		}
		channelIDs[ch.ID] = struct{}{}

		if ch.EpgSourceID != "" {
			if _, ok := sources[ch.EpgSourceID]; !ok {
				return errors.New("频道关联的 EPG 源不存在")
			}
		}
		if strings.TrimSpace(ch.Name) == "" || strings.ContainsAny(ch.Name, ",/") {
			return errors.New("频道名不能为空或包含逗号、斜杠")
		}
		if strings.Contains(ch.Group, "/") {
			return errors.New("分组名不能包含斜杠")
		}
		if len(ch.Lines) == 0 {
			return fmt.Errorf("请给 %s 添加线路", ch.Name)
		}
		if !validLogoRef(ch.Logo) {
			return errors.New("请使用内置台标、HTTP 台标或上传图片")
		}

		for _, line := range ch.Lines {
			switch line.Protocol {
			case "rtp", "udp":
				if !validMulticastTarget(line.Target) {
					return fmt.Errorf("无效的组播地址 %s", line.Target)
				}
				if line.Mode == "custom" && !validIPv4Port(line.FCC) {
					return errors.New("线路 FCC 地址应为 IPv4:端口")
				}
				if line.Protocol == "udp" && (line.Mode == "custom" || (line.Mode == "inherit" && c.FCC != "")) {
					return errors.New("FCC 仅用于 RTP 线路，UDP 线路请选择关闭 FCC")
				}
			case "http", "https":
				if !HTTPURL(line.Target) {
					return fmt.Errorf("无效的直连地址 %s", line.Target)
				}
			default:
				return fmt.Errorf("无效的协议 %s", line.Protocol)
			}

			if len(ch.Lines) > 1 && line.Label == "" {
				return fmt.Errorf("请为 %s 的每条线路填写标签", ch.Name)
			}
			if strings.ContainsAny(line.Label, "$/\r\n") {
				return errors.New("线路标签不能包含美元符号、斜杠或换行")
			}

			parts := make([]string, 0, 3)
			if ch.Group != "" {
				parts = append(parts, ch.Group)
			}
			parts = append(parts, ch.Name)
			if line.Label != "" {
				parts = append(parts, line.Label)
			}
			route := strings.Join(parts, "/")
			if _, dup := routes[route]; dup {
				return fmt.Errorf("频道线路路径重复 %s", route)
			}
			routes[route] = struct{}{}
		}
	}
	return nil
}

func HTTPURL(raw string) bool {
	u, err := url.Parse(raw)
	if err != nil {
		return false
	}
	return (u.Scheme == "http" || u.Scheme == "https") && u.Host != ""
}

func ValidSourceID(id string) bool {
	if id == "" {
		return false
	}
	for i := 0; i < len(id); i++ {
		b := id[i]
		if !((b >= 'a' && b <= 'z') || (b >= '0' && b <= '9') || b == '-') {
			return false
		}
	}
	return true
}

func ValidSafeFilename(name string) bool {
	if name == "" || strings.ContainsAny(name, `/\`) || name == "." || name == ".." {
		return false
	}
	for i := 0; i < len(name); i++ {
		b := name[i]
		ok := (b >= 'a' && b <= 'z') || (b >= 'A' && b <= 'Z') || (b >= '0' && b <= '9') || b == '-' || b == '_' || b == '.'
		if !ok {
			return false
		}
	}
	return true
}

func validLogoRef(logo string) bool {
	if logo == "" || HTTPURL(logo) {
		return true
	}
	if name, ok := strings.CutPrefix(logo, "builtin:"); ok {
		return ValidSafeFilename(name)
	}
	if name, ok := strings.CutPrefix(logo, "uploaded:"); ok {
		return ValidSafeFilename(name)
	}
	return false
}

func validHHMM(v string) bool {
	if len(v) != 5 || v[2] != ':' {
		return false
	}
	h, err1 := strconv.Atoi(v[:2])
	m, err2 := strconv.Atoi(v[3:])
	return err1 == nil && err2 == nil && h >= 0 && h <= 23 && m >= 0 && m <= 59
}

func validIPv4Port(v string) bool {
	host, portStr, ok := strings.Cut(v, ":")
	if !ok || host == "" || portStr == "" || len(portStr) > 5 {
		return false
	}
	ip := net.ParseIP(host)
	if ip == nil || ip.To4() == nil {
		return false
	}
	for i := 0; i < len(portStr); i++ {
		if portStr[i] < '0' || portStr[i] > '9' {
			return false
		}
	}
	port, err := strconv.Atoi(portStr)
	return err == nil && port >= 1 && port <= 65535
}

func ValidMulticastTarget(v string) bool {
	return validMulticastTarget(v)
}

func validMulticastTarget(v string) bool {
	target := v
	if sender, rest, ok := strings.Cut(v, "@"); ok {
		ip := net.ParseIP(sender)
		if ip == nil || ip.To4() == nil {
			return false
		}
		target = rest
	}
	if !validIPv4Port(target) {
		return false
	}
	host, _, _ := strings.Cut(target, ":")
	ip := net.ParseIP(host).To4()
	return ip != nil && ip.IsMulticast()
}

func AtomicWrite(path string, bytes []byte) error {
	dir := filepath.Dir(path)
	if err := os.MkdirAll(dir, 0o755); err != nil {
		return err
	}
	tmp, err := os.CreateTemp(dir, ".tmp-*")
	if err != nil {
		return err
	}
	tmpPath := tmp.Name()
	cleanup := true
	defer func() {
		if cleanup {
			_ = os.Remove(tmpPath)
		}
	}()
	if _, err := tmp.Write(bytes); err != nil {
		_ = tmp.Close()
		return err
	}
	if err := tmp.Sync(); err != nil {
		_ = tmp.Close()
		return err
	}
	if err := tmp.Close(); err != nil {
		return err
	}
	if err := os.Rename(tmpPath, path); err != nil {
		return err
	}
	cleanup = false
	return nil
}
