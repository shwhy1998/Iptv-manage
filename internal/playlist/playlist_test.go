package playlist

import (
	"strings"
	"testing"

	"tvlab/internal/config"
)

func TestRenderPlayableAndRawModes(t *testing.T) {
	cfg := config.Default()
	cfg.Gateway = config.Gateway{
		BaseURL: "http://192.168.1.1:5140",
		Token:   "secret",
	}
	cfg.FCC = "10.0.0.8:9000"
	cfg.FCCType = "huawei"
	cfg.Channels = []config.Channel{
		{
			ID:    "sample",
			Name:  "Example",
			Group: "News",
			Logo:  "builtin:CCTV-1.png",
			Lines: []config.Line{
				{Protocol: "rtp", Target: "239.1.2.3:1234", Label: "高清", Mode: "inherit"},
				{Protocol: "udp", Target: "239.1.2.4:1234", Label: "超高清", Mode: "off"},
				{Protocol: "https", Target: "https://cdn.example.com/live.m3u8", Label: "直连", Mode: "off"},
			},
		},
	}

	playable := Render(cfg, "http://localhost:8787", false)
	if !strings.Contains(playable, `#EXTM3U x-tvg-url="http://localhost:8787/epg.xml"`) {
		t.Fatalf("missing EXTM3U header: %s", playable)
	}
	if !strings.Contains(playable, "http://192.168.1.1:5140/rtp/239.1.2.3:1234?fcc=10.0.0.8:9000&fcc-type=huawei&r2h-token=secret") {
		t.Fatalf("missing gateway RTP URL: %s", playable)
	}
	if !strings.Contains(playable, "http://192.168.1.1:5140/udp/239.1.2.4:1234?r2h-token=secret") {
		t.Fatalf("missing gateway UDP URL: %s", playable)
	}
	if !strings.Contains(playable, "https://cdn.example.com/live.m3u8") {
		t.Fatalf("missing direct HTTPS URL: %s", playable)
	}

	raw := Render(cfg, "http://localhost:8787", true)
	if !strings.Contains(raw, `rtp://239.1.2.3:1234/?fcc=10.0.0.8:9000&fcc-type=huawei$高清`) {
		t.Fatalf("missing raw RTP FCC line: %s", raw)
	}
	if !strings.Contains(raw, `udp://239.1.2.4:1234$超高清`) {
		t.Fatalf("missing raw UDP line: %s", raw)
	}
}

func TestParseImportM3UAndTXTAndGatewayURLs(t *testing.T) {
	m3u := `#EXTM3U
#EXTINF:-1 group-title="央视",CCTV-1
rtp://239.1.2.3:1234/?fcc=10.0.0.8:9000&fcc-type=huawei$高清
http://192.168.1.1:5140/rtp/239.1.2.4:1234?fcc=10.0.0.8:9000$转发
https://cdn.example.com/live/cctv1.m3u8$直连
`
	rep := ParseImport(m3u, "10.0.0.8:9000")
	if len(rep.Channels) != 1 {
		t.Fatalf("expected 1 merged channel, got %d", len(rep.Channels))
	}
	ch := rep.Channels[0]
	if ch.Name != "CCTV-1" || ch.Group != "央视" || len(ch.Lines) != 3 {
		t.Fatalf("unexpected channel: %+v", ch)
	}
	if ch.Lines[0].Mode != "custom" || ch.Lines[0].FCCType != "huawei" {
		t.Fatalf("expected custom huawei fcc, got %+v", ch.Lines[0])
	}
	if ch.Lines[1].Protocol != "rtp" || ch.Lines[1].Target != "239.1.2.4:1234" || ch.Lines[1].Mode != "inherit" {
		t.Fatalf("expected gateway url restored to rtp inherit, got %+v", ch.Lines[1])
	}
	if ch.Lines[2].Protocol != "https" || ch.Lines[2].Target != "https://cdn.example.com/live/cctv1.m3u8" {
		t.Fatalf("expected direct https line, got %+v", ch.Lines[2])
	}

	txt := `卫视,#genre#
东方卫视,rtp://239.45.1.1:5140$高清
东方卫视,udp://239.45.1.2:5140
`
	rep2 := ParseImport(txt, "10.0.0.1:8000")
	if len(rep2.Channels) != 1 || len(rep2.Channels[0].Lines) != 2 {
		t.Fatalf("unexpected txt parse: %+v", rep2)
	}
	if rep2.Channels[0].Lines[1].Label == "" {
		t.Fatalf("expected auto label for second line, got %+v", rep2.Channels[0].Lines[1])
	}
}
