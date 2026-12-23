package epg

import (
	"strings"
	"testing"
	"time"

	"tvlab/internal/config"
)

func TestParseAndRenderXMLTV(t *testing.T) {
	sampleXML := `<?xml version="1.0" encoding="UTF-8"?>
<tv>
  <channel id="cctv1"><display-name>CCTV-1 综合</display-name></channel>
  <channel id="unused"><display-name>未关联频道</display-name></channel>
  <programme start="20261220190000 +0800" stop="20261220193000 +0800" channel="cctv1">
    <title>新闻联播</title>
  </programme>
  <programme start="20261220190000 +0800" stop="20261220193000 +0800" channel="unused">
    <title>不应出现</title>
  </programme>
</tv>`

	mgr := NewManager(t.TempDir(), nil, nil)
	guide, err := ParseGuide(CacheFile{
		URL:  "https://example.test/epg.xml",
		Time: "2026-12-20T01:00:00.000Z",
		XML:  sampleXML,
	})
	if err != nil {
		t.Fatalf("ParseGuide failed: %v", err)
	}
	mgr.guides["src1"] = guide

	cfg := config.Default()
	cfg.EpgSources = []config.Source{{ID: "src1", Name: "测试源", URL: "https://example.test/epg.xml"}}
	cfg.Channels = []config.Channel{{
		ID:          "ch1",
		Name:        "CCTV-1",
		EpgSourceID: "src1",
		EpgID:       "cctv1",
		Lines:       []config.Line{{Protocol: "rtp", Target: "239.1.2.3:1234", Mode: "off"}},
	}}

	xmlOut := mgr.RenderXMLTV(cfg)
	if !strings.Contains(xmlOut, "新闻联播") {
		t.Fatalf("expected associated programme in xmltv: %s", xmlOut)
	}
	if strings.Contains(xmlOut, "不应出现") {
		t.Fatalf("unexpected unassociated programme in xmltv: %s", xmlOut)
	}

	// 今日节目预览
	now := time.Date(2026, 12, 20, 19, 10, 0, 0, shanghaiTZ)
	progs := mgr.ProgramsToday(cfg.EpgSources[0], "cctv1", now)
	if len(progs) != 1 || progs[0].Title != "新闻联播" {
		t.Fatalf("unexpected today programs: %+v", progs)
	}

	// 智能匹配
	sID, eID := mgr.MatchChannel(cfg, "CCTV1 高清")
	if sID != "src1" || eID != "cctv1" {
		t.Fatalf("expected auto match src1/cctv1, got %s/%s", sID, eID)
	}
}
