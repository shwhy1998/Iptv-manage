package config

import (
	"path/filepath"
	"testing"
)

func TestValidateRules(t *testing.T) {
	cfg := Default()
	cfg.Gateway = Gateway{
		BaseURL: "http://192.168.1.1:5140/",
		Token:   "abc123",
	}
	cfg.FCC = "10.0.0.8:9000"
	cfg.FCCType = "huawei"
	cfg.Channels = []Channel{
		{
			ID:    "ch-1",
			Name:  "CCTV-1",
			Group: "央视",
			Logo:  "builtin:CCTV-1.png",
			Lines: []Line{
				{Protocol: "rtp", Target: "239.1.2.3:1234", Label: "组播", Mode: "inherit"},
				{Protocol: "udp", Target: "10.0.0.1@239.1.2.4:1234", Label: "备用组播", Mode: "off"},
				{Protocol: "http", Target: "http://example.com/live/cctv1.m3u8", Label: "直连", Mode: "off"},
			},
		},
	}
	if err := cfg.Validate(); err != nil {
		t.Fatalf("expected valid config, got %v", err)
	}
	if cfg.Gateway.BaseURL != "http://192.168.1.1:5140" {
		t.Fatalf("expected trimmed gateway baseUrl, got %q", cfg.Gateway.BaseURL)
	}

	// Duplicate channel ID should fail
	dup := *cfg
	dup.Channels = append([]Channel{}, cfg.Channels[0], Channel{
		ID:    "ch-1",
		Name:  "CCTV-2",
		Group: "央视",
		Lines: []Line{{Protocol: "rtp", Target: "239.1.2.5:1234", Mode: "off"}},
	})
	if err := dup.Validate(); err == nil {
		t.Fatal("expected duplicate channel ID error")
	}

	// UDP with FCC should fail
	udpFcc := *cfg
	udpFcc.Channels = []Channel{{
		ID:   "ch-2",
		Name: "CCTV-2",
		Lines: []Line{{
			Protocol: "udp",
			Target:   "239.1.2.5:1234",
			Mode:     "inherit",
		}},
	}}
	if err := udpFcc.Validate(); err == nil {
		t.Fatal("expected UDP+FCC validation error")
	}

	// Invalid gateway URL should fail
	badGw := *cfg
	badGw.Gateway.BaseURL = "rtp://192.168.1.1:5140"
	if err := badGw.Validate(); err == nil {
		t.Fatal("expected invalid gateway url error")
	}
}

func TestAtomicSaveAndLoad(t *testing.T) {
	dir := t.TempDir()
	path := filepath.Join(dir, "settings.json")
	cfg := Default()
	cfg.Gateway.BaseURL = "http://192.168.1.1:5140"
	cfg.Channels = []Channel{{
		ID:    "sample",
		Name:  "东方卫视",
		Group: "卫视",
		Logo:  "uploaded:abc.png",
		Lines: []Line{{Protocol: "rtp", Target: "239.45.1.1:5140", Mode: "off"}},
	}}
	if err := Save(path, cfg); err != nil {
		t.Fatalf("save failed: %v", err)
	}
	loaded, err := Load(path)
	if err != nil {
		t.Fatalf("load failed: %v", err)
	}
	if len(loaded.Channels) != 1 || loaded.Channels[0].Name != "东方卫视" || loaded.Gateway.BaseURL != "http://192.168.1.1:5140" {
		t.Fatalf("unexpected loaded config: %+v", loaded)
	}
}

func TestDeviceGroupReferences(t *testing.T) {
	cfg := Default()
	cfg.Groups = []string{"空组"}
	cfg.Channels = []Channel{{ID: "1", Name: "新闻", Group: "频道隐式分组",
		Lines: []Line{{Protocol: "https", Target: "https://example.org/live"}}}}
	cfg.TvDevices = []TvDevice{
		{Name: "全部"},
		{Name: "限定", AllowedGroups: []string{"空组", "频道隐式分组"}},
	}
	if err := cfg.Validate(); err != nil {
		t.Fatal(err)
	}
	cfg.Groups = nil
	if err := cfg.Validate(); err == nil {
		t.Fatal("expected stale group reference to block replacement")
	}
	cfg.TvDevices[1].AllowedGroups = []string{"旧分组"}
	if err := cfg.Validate(); err == nil {
		t.Fatal("missing last group must not grant all channels")
	}
	path := filepath.Join(t.TempDir(), "settings.json")
	if err := Save(path, cfg); err != nil {
		t.Fatal(err)
	}
	loaded, err := Load(path)
	if err != nil {
		t.Fatal(err)
	}
	if len(loaded.Groups) != 1 || loaded.Groups[0] != "旧分组" ||
		len(loaded.TvDevices[1].AllowedGroups) != 1 || loaded.TvDevices[1].AllowedGroups[0] != "旧分组" ||
		len(loaded.TvDevices[0].AllowedGroups) != 0 {
		t.Fatal("legacy read must retain device filters without granting unrelated channels")
	}
	if err := loaded.Validate(); err != nil {
		t.Fatal(err)
	}
}
