package playlist

import (
	"fmt"
	"net/url"
	"regexp"
	"strings"

	"tvlab/internal/config"
)

// GuideID 生成与 EPG XML 中一致的频道 ID，避免多源冲突
func GuideID(source config.Source, id string, sources []config.Source) string {
	name := url.PathEscape(source.Name)
	dupName := false
	for _, s := range sources {
		if s.ID != source.ID && s.Name == source.Name {
			dupName = true
			break
		}
	}
	if dupName {
		return fmt.Sprintf("%s:%s:%s", name, source.ID, url.PathEscape(id))
	}
	return fmt.Sprintf("%s:%s", name, url.PathEscape(id))
}

func cleanAttr(v string) string {
	r := strings.NewReplacer(`"`, " ", "\r", " ", "\n", " ")
	return strings.TrimSpace(r.Replace(v))
}

// RawStreamURL 生成原始协议地址（rtp://、udp:// 或直连 http(s)://）
func RawStreamURL(cfg *config.Config, line config.Line) string {
	if line.Protocol == "http" || line.Protocol == "https" {
		return line.Target
	}
	var b strings.Builder
	b.WriteString(line.Protocol)
	b.WriteString("://")
	b.WriteString(line.Target)
	if fcc, fccType := cfg.FCCFor(line); fcc != "" {
		b.WriteString("/?fcc=")
		b.WriteString(fcc)
		if fccType == "huawei" {
			b.WriteString("&fcc-type=huawei")
		}
	}
	return b.String()
}

// ResolveStreamURL 生成最终可播放地址：组播线路自动拼装 rtp2httpd 转发网关，直连线路原样返回
func ResolveStreamURL(cfg *config.Config, line config.Line) string {
	if line.Protocol == "http" || line.Protocol == "https" {
		return line.Target
	}
	base := strings.TrimRight(strings.TrimSpace(cfg.Gateway.BaseURL), "/")
	if base == "" {
		return RawStreamURL(cfg, line)
	}
	var b strings.Builder
	b.WriteString(base)
	b.WriteString("/")
	b.WriteString(line.Protocol)
	b.WriteString("/")
	b.WriteString(line.Target)

	var params []string
	if fcc, fccType := cfg.FCCFor(line); fcc != "" {
		params = append(params, "fcc="+fcc)
		if fccType == "huawei" {
			params = append(params, "fcc-type=huawei")
		}
	}
	if tok := strings.TrimSpace(cfg.Gateway.Token); tok != "" {
		params = append(params, "r2h-token="+url.QueryEscape(tok))
	}
	if len(params) > 0 {
		b.WriteString("?")
		b.WriteString(strings.Join(params, "&"))
	}
	return b.String()
}

// Render 生成 M3U 订阅：rawMode=false 输出可直接播放的地址（通过转发网关），rawMode=true 输出原始组播地址
func Render(cfg *config.Config, origin string, rawMode bool) string {
	var b strings.Builder
	b.WriteString("#EXTM3U x-tvg-url=\"")
	b.WriteString(cleanAttr(origin + "/epg.xml"))
	b.WriteString("\"\n")

	sourceByID := make(map[string]config.Source, len(cfg.EpgSources))
	for _, s := range cfg.EpgSources {
		sourceByID[s.ID] = s
	}

	writeExtInf := func(tvgID, tvgName, logoURL, group, displayName string) {
		b.WriteString("#EXTINF:-1")
		attrs := [][2]string{
			{"tvg-id", tvgID},
			{"tvg-name", tvgName},
			{"tvg-logo", logoURL},
			{"group-title", group},
		}
		for _, pair := range attrs {
			if pair[1] != "" {
				b.WriteString(" ")
				b.WriteString(pair[0])
				b.WriteString("=\"")
				b.WriteString(cleanAttr(pair[1]))
				b.WriteString("\"")
			}
		}
		b.WriteString(",")
		b.WriteString(strings.NewReplacer("\r", " ", "\n", " ").Replace(displayName))
		b.WriteString("\n")
	}

	for _, ch := range cfg.Channels {
		tvgID := ""
		if ch.EpgID != "" {
			if src, ok := sourceByID[ch.EpgSourceID]; ok {
				tvgID = GuideID(src, ch.EpgID, cfg.EpgSources)
			}
		}
		logoURL := ""
		if ch.Logo != "" {
			logoURL = origin + "/logos/" + url.PathEscape(ch.ID)
		}

		if rawMode {
			writeExtInf(tvgID, ch.Name, logoURL, ch.Group, ch.Name)
			for _, line := range ch.Lines {
				b.WriteString(RawStreamURL(cfg, line))
				if line.Label != "" {
					b.WriteString("$")
					b.WriteString(line.Label)
				}
				b.WriteString("\n")
			}
			continue
		}

		multi := len(ch.Lines) > 1
		for _, line := range ch.Lines {
			display := ch.Name
			if multi && line.Label != "" {
				display = ch.Name + " " + line.Label
			}
			writeExtInf(tvgID, ch.Name, logoURL, ch.Group, display)
			b.WriteString(ResolveStreamURL(cfg, line))
			b.WriteString("\n")
		}
	}
	return b.String()
}

type ImportedChannel struct {
	Name  string        `json:"name"`
	Group string        `json:"group"`
	Logo  string        `json:"logo"`
	Lines []config.Line `json:"lines"`
}

type ParseReport struct {
	Channels []ImportedChannel `json:"channels"`
	Skipped  []string          `json:"skipped"`
}

var (
	reExtInfAttr   = regexp.MustCompile(`([a-zA-Z0-9_-]+)="([^"]*)"`)
	reMulticastURL = regexp.MustCompile(`(?i)^(rtp|udp)://([^\s/$?#]+)(?:/?\?([^\s$#]*))?(?:\$([^\r\n]*))?$`)
	reGatewayPath  = regexp.MustCompile(`(?i)^/(rtp|udp)/([^\s/$?#]+)$`)
)

// ParseImport 解析 M3U 或 TXT 频道列表，支持 rtp/udp、rtp2httpd 转发链接与 http(s) 直连流
func ParseImport(raw string, defaultFCC string) ParseReport {
	text := strings.TrimPrefix(raw, "\ufeff")
	lines := strings.Split(strings.ReplaceAll(text, "\r\n", "\n"), "\n")

	var ordered []ImportedChannel
	indexByKey := make(map[string]int)
	var skipped []string

	currentGroup := ""
	pendingName := ""
	pendingGroup := ""
	pendingLogo := ""
	hasPendingExtInf := false

	addLine := func(name, group, logo string, line config.Line) {
		name = strings.TrimSpace(strings.NewReplacer(",", " ", "/", " ").Replace(name))
		group = strings.TrimSpace(strings.ReplaceAll(group, "/", " "))
		if name == "" {
			return
		}
		key := group + "\x00" + name
		idx, exists := indexByKey[key]
		if !exists {
			idx = len(ordered)
			indexByKey[key] = idx
			ordered = append(ordered, ImportedChannel{
				Name:  name,
				Group: group,
				Logo:  logo,
				Lines: []config.Line{},
			})
		} else if ordered[idx].Logo == "" && logo != "" {
			ordered[idx].Logo = logo
		}
		for _, existing := range ordered[idx].Lines {
			if existing.Protocol == line.Protocol && existing.Target == line.Target {
				return
			}
		}
		if len(ordered[idx].Lines) == 0 && strings.TrimSpace(line.Label) == "" {
			line.Label = "高清"
		}
		ordered[idx].Lines = append(ordered[idx].Lines, line)
	}

	for lineNo, rawLine := range lines {
		s := strings.TrimSpace(rawLine)
		if s == "" || strings.HasPrefix(s, "#EXTM3U") {
			continue
		}
		if strings.HasPrefix(s, "#EXTINF") {
			hasPendingExtInf = true
			pendingName = ""
			pendingGroup = currentGroup
			pendingLogo = ""
			for _, m := range reExtInfAttr.FindAllStringSubmatch(s, -1) {
				k := strings.ToLower(m[1])
				v := strings.TrimSpace(m[2])
				switch k {
				case "group-title":
					pendingGroup = v
				case "tvg-logo":
					if config.HTTPURL(v) {
						pendingLogo = v
					}
				case "tvg-name":
					if pendingName == "" {
						pendingName = v
					}
				}
			}
			if comma := strings.LastIndex(s, ","); comma >= 0 {
				if tail := strings.TrimSpace(s[comma+1:]); tail != "" {
					pendingName = tail
				}
			}
			continue
		}
		if strings.HasPrefix(s, "#") {
			continue
		}
		if strings.HasSuffix(s, ",#genre#") {
			currentGroup = strings.TrimSpace(strings.TrimSuffix(s, ",#genre#"))
			hasPendingExtInf = false
			continue
		}
		lower := strings.ToLower(s)
		if hasPendingExtInf && (strings.HasPrefix(lower, "rtp://") || strings.HasPrefix(lower, "udp://") ||
			strings.HasPrefix(lower, "http://") || strings.HasPrefix(lower, "https://")) {
			line, ok := parseStreamLine(s, defaultFCC)
			if !ok {
				skipped = append(skipped, fmt.Sprintf("第 %d 行地址格式不支持: %s", lineNo+1, s))
				continue
			}
			addLine(pendingName, pendingGroup, pendingLogo, line)
			continue
		}
		if name, addr, ok := strings.Cut(s, ","); ok {
			hasPendingExtInf = false
			addr = strings.TrimSpace(addr)
			line, valid := parseStreamLine(addr, defaultFCC)
			if !valid {
				skipped = append(skipped, fmt.Sprintf("第 %d 行地址格式不支持: %s", lineNo+1, s))
				continue
			}
			addLine(name, currentGroup, "", line)
			continue
		}
		skipped = append(skipped, fmt.Sprintf("第 %d 行无法识别: %s", lineNo+1, s))
	}

	for i := range ordered {
		if len(ordered[i].Lines) > 1 {
			used := make(map[string]struct{})
			for j := range ordered[i].Lines {
				lbl := ordered[i].Lines[j].Label
				if lbl == "" {
					lbl = fmt.Sprintf("线路%d", j+1)
				}
				base := lbl
				for suffix := 2; ; suffix++ {
					if _, dup := used[lbl]; !dup {
						break
					}
					lbl = fmt.Sprintf("%s-%d", base, suffix)
				}
				used[lbl] = struct{}{}
				ordered[i].Lines[j].Label = lbl
			}
		}
	}

	return ParseReport{
		Channels: ordered,
		Skipped:  skipped,
	}
}

func parseStreamLine(raw string, defaultFCC string) (config.Line, bool) {
	trimmed := strings.TrimSpace(raw)
	if m := reMulticastURL.FindStringSubmatch(trimmed); len(m) > 0 {
		proto := strings.ToLower(m[1])
		target := m[2]
		if !config.ValidMulticastTarget(target) {
			return config.Line{}, false
		}
		return buildMulticastLine(proto, target, m[3], m[4], defaultFCC), true
	}

	// 支持 http(s)://...（自动识别 rtp2httpd /rtp/<multicast> 链接并还原为组播线路，其余作为直连流）
	addrPart, labelPart, _ := strings.Cut(trimmed, "$")
	label := cleanLabel(labelPart)
	if config.HTTPURL(addrPart) {
		u, err := url.Parse(addrPart)
		if err != nil {
			return config.Line{}, false
		}
		if gm := reGatewayPath.FindStringSubmatch(u.Path); len(gm) == 3 && config.ValidMulticastTarget(gm[2]) {
			return buildMulticastLine(strings.ToLower(gm[1]), gm[2], u.RawQuery, label, defaultFCC), true
		}
		return config.Line{
			Protocol: strings.ToLower(u.Scheme),
			Target:   addrPart,
			Label:    label,
			Mode:     "off",
		}, true
	}
	return config.Line{}, false
}

func cleanLabel(s string) string {
	return strings.TrimSpace(strings.NewReplacer("$", "", "/", "", "\r", "", "\n", "").Replace(s))
}

func buildMulticastLine(proto, target, queryStr, rawLabel, defaultFCC string) config.Line {
	line := config.Line{
		Protocol: proto,
		Target:   target,
		Label:    cleanLabel(rawLabel),
		Mode:     "off",
		FCC:      "",
		FCCType:  "telecom",
	}
	if proto == "rtp" {
		if queryStr != "" {
			q, _ := url.ParseQuery(queryStr)
			if fcc := strings.TrimSpace(q.Get("fcc")); fcc != "" {
				if fcc == defaultFCC && q.Get("fcc-type") == "" {
					line.Mode = "inherit"
				} else {
					line.Mode = "custom"
					line.FCC = fcc
					if strings.EqualFold(q.Get("fcc-type"), "huawei") {
						line.FCCType = "huawei"
					}
				}
			}
		} else if defaultFCC != "" {
			line.Mode = "inherit"
		}
	}
	return line
}
