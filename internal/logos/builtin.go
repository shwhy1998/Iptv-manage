package logos

import (
	"encoding/json"
	"io/fs"
	"path/filepath"
	"regexp"
	"sort"
	"strings"

	"tvlab"
	"tvlab/internal/config"
)

type BuiltinLogo struct {
	File    string   `json:"file"`
	Name    string   `json:"name"`
	Aliases []string `json:"aliases,omitempty"`
}

type CatalogFile struct {
	Version int           `json:"version"`
	Items   []BuiltinLogo `json:"items"`
}

type CatalogSnapshot struct {
	Source   string        `json:"source"` // "embedded" | "repo"
	RepoURL  string        `json:"repoUrl,omitempty"`
	SyncedAt string        `json:"syncedAt,omitempty"`
	Items    []BuiltinLogo `json:"items"`
}

var (
	reQualitySuffix = regexp.MustCompile(`(?i)(超高清|高清|标清|蓝光|全高清|FHD|UHD|HD|SD|1080P|720P|50FPS|25FPS|HDR|H\.?265|HEVC)$`)
	reCCTVNum       = regexp.MustCompile(`(?i)^cctv[-_\s]*(\d+\+?|4k)`)
	reStripPunct    = regexp.MustCompile(`[\s\-_·•\.\(\)（）\[\]【】]+`)
)

// NormalizeName 将频道名归一化用于台标和 EPG 智能匹配
func NormalizeName(raw string) string {
	s := strings.TrimSpace(raw)
	if s == "" {
		return ""
	}
	for {
		upper := strings.ToUpper(s)
		if strings.HasPrefix(upper, "CCTV") && strings.HasSuffix(upper, "4K") {
			break
		}
		next := strings.TrimSpace(reQualitySuffix.ReplaceAllString(s, ""))
		if next == s || next == "" {
			break
		}
		s = next
	}
	if m := reCCTVNum.FindStringSubmatch(s); len(m) == 2 {
		return "CCTV" + strings.ToUpper(m[1])
	}
	s = reStripPunct.ReplaceAllString(s, "")
	return strings.ToUpper(s)
}

func isLogoImageFilename(name string) bool {
	if !config.ValidSafeFilename(name) {
		return false
	}
	switch strings.ToLower(filepath.Ext(name)) {
	case ".png", ".jpg", ".jpeg", ".webp", ".gif":
		return true
	default:
		return false
	}
}

func fallbackDisplayName(filename string) string {
	base := strings.TrimSuffix(filename, filepath.Ext(filename))
	base = strings.ReplaceAll(base, "_", " ")
	return strings.TrimSpace(base)
}

func ParseCatalogJSON(raw []byte) ([]BuiltinLogo, error) {
	trimmed := strings.TrimPrefix(string(raw), "\ufeff")
	var cf CatalogFile
	if err := json.Unmarshal([]byte(trimmed), &cf); err != nil {
		return nil, err
	}
	seen := make(map[string]struct{}, len(cf.Items))
	out := make([]BuiltinLogo, 0, len(cf.Items))
	for _, item := range cf.Items {
		file := strings.TrimSpace(item.File)
		if !isLogoImageFilename(file) {
			continue
		}
		if _, dup := seen[file]; dup {
			continue
		}
		seen[file] = struct{}{}
		name := strings.TrimSpace(item.Name)
		if name == "" {
			name = fallbackDisplayName(file)
		}
		var aliases []string
		for _, a := range item.Aliases {
			if t := strings.TrimSpace(a); t != "" {
				aliases = append(aliases, t)
			}
		}
		out = append(out, BuiltinLogo{File: file, Name: name, Aliases: aliases})
	}
	return out, nil
}

// LoadEmbeddedCatalog 读取编译时从仓库 logo/ 嵌入的 catalog.json，并自动补齐未在清单中登记的图片文件
func LoadEmbeddedCatalog() []BuiltinLogo {
	available := make(map[string]struct{})
	entries, err := fs.ReadDir(tvlab.BuiltinLogosFS, "logo")
	if err == nil {
		for _, e := range entries {
			if e.IsDir() {
				continue
			}
			if isLogoImageFilename(e.Name()) {
				available[e.Name()] = struct{}{}
			}
		}
	}

	var items []BuiltinLogo
	seen := make(map[string]struct{})
	if raw, err := tvlab.BuiltinLogosFS.ReadFile("logo/catalog.json"); err == nil {
		if parsed, err := ParseCatalogJSON(raw); err == nil {
			for _, item := range parsed {
				if _, ok := available[item.File]; !ok {
					continue
				}
				seen[item.File] = struct{}{}
				items = append(items, item)
			}
		}
	}

	var extras []string
	for file := range available {
		if _, ok := seen[file]; !ok {
			extras = append(extras, file)
		}
	}
	sort.Strings(extras)
	for _, file := range extras {
		items = append(items, BuiltinLogo{
			File: file,
			Name: fallbackDisplayName(file),
		})
	}
	return items
}

func BuildMatchIndex(items []BuiltinLogo) map[string]string {
	idx := make(map[string]string, len(items)*3)
	for _, item := range items {
		if k := NormalizeName(item.Name); k != "" {
			idx[k] = item.File
		}
		for _, alias := range item.Aliases {
			if k := NormalizeName(alias); k != "" {
				idx[k] = item.File
			}
		}
		if k := NormalizeName(fallbackDisplayName(item.File)); k != "" {
			if _, exists := idx[k]; !exists {
				idx[k] = item.File
			}
		}
	}
	return idx
}

var (
	embeddedCatalog = LoadEmbeddedCatalog()
	embeddedIndex   = BuildMatchIndex(embeddedCatalog)
)

// MatchBuiltin 使用编译内置目录做无状态匹配（默认回退）；运行时优先使用 Manager.MatchBuiltin
func MatchBuiltin(channelName string) string {
	key := NormalizeName(channelName)
	if key == "" {
		return ""
	}
	if file, ok := embeddedIndex[key]; ok {
		return "builtin:" + file
	}
	return ""
}
