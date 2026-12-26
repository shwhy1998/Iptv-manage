package server

import (
	"bytes"
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"
)

func gatewayReq(method, path string, body []byte) *http.Request {
	req := httptest.NewRequest(method, GatewayPrefix+path, bytes.NewReader(body))
	req.Header.Set("X-Trim-Userid", "1000")
	req.Header.Set("X-Trim-Isadmin", "true")
	if len(body) > 0 {
		req.Header.Set("Content-Type", "application/json")
	}
	return req
}

func TestGatewayAndClientAPIIsolation(t *testing.T) {
	app, err := NewApp(t.TempDir(), 9898, "", "1.0.0")
	if err != nil {
		t.Fatalf("NewApp failed: %v", err)
	}
	gw := app.GatewayHandler()
	sub := app.SubscriptionHandler()

	// 未携带飞牛管理员头必须返回 403
	unauth := httptest.NewRecorder()
	gw.ServeHTTP(unauth, httptest.NewRequest(http.MethodGet, GatewayPrefix+"/api/state", nil))
	if unauth.Code != http.StatusForbidden {
		t.Fatalf("expected 403 without admin headers, got %d", unauth.Code)
	}

	// 订阅端口禁止访问 /api/state
	subAPI := httptest.NewRecorder()
	sub.ServeHTTP(subAPI, httptest.NewRequest(http.MethodGet, "/api/state", nil))
	if subAPI.Code != http.StatusNotFound {
		t.Fatalf("expected 404 on subscription port for /api/state, got %d", subAPI.Code)
	}

	// 网关禁止直接访问 /playlist.m3u 和 /tv/bootstrap
	for _, p := range []string{"/playlist.m3u", "/tv/bootstrap"} {
		gwSub := httptest.NewRecorder()
		gw.ServeHTTP(gwSub, gatewayReq(http.MethodGet, p, nil))
		if gwSub.Code != http.StatusNotFound {
			t.Fatalf("expected 404 on gateway for %s, got %d", p, gwSub.Code)
		}
	}

	// 读取初始状态并检查运行时信息
	rec := httptest.NewRecorder()
	gw.ServeHTTP(rec, gatewayReq(http.MethodGet, "/api/state", nil))
	if rec.Code != http.StatusOK {
		t.Fatalf("expected 200, got %d", rec.Code)
	}
	var snap struct {
		Version string      `json:"version"`
		Runtime RuntimeInfo `json:"runtime"`
	}
	if err := json.Unmarshal(rec.Body.Bytes(), &snap); err != nil {
		t.Fatalf("decode state failed: %v", err)
	}
	if snap.Runtime.App != "TVLab" || snap.Runtime.Port != 9898 {
		t.Fatalf("unexpected runtime: %+v", snap.Runtime)
	}

	// 保存带 rtp2httpd 网关的新配置并验证乐观锁
	payload := []byte(`{
		"gateway": { "baseUrl": "http://192.168.1.1:5140", "token": "" },
		"channels": [{
			"id": "ch-cctv1",
			"name": "CCTV-1",
			"group": "央视频道",
			"logo": "builtin:CCTV-1.png",
			"epgId": "",
			"epgSourceId": "",
			"lines": [{"protocol":"rtp","target":"239.1.2.3:1234","label":"高清","mode":"inherit","fcc":"","fccType":"telecom"}]
		}],
		"groups": ["央视频道"],
		"epgSources": [],
		"epgRefreshTimes": ["06:40"],
		"fcc": "10.0.0.8:9000",
		"fccType": "huawei"
	}`)
	putReq := gatewayReq(http.MethodPut, "/api/state", payload)
	putReq.Header.Set("If-Match", snap.Version)
	putRec := httptest.NewRecorder()
	gw.ServeHTTP(putRec, putReq)
	if putRec.Code != http.StatusOK {
		t.Fatalf("expected 200 on save, got %d: %s", putRec.Code, putRec.Body.String())
	}

	// 旧版本 If-Match 必须返回 412
	staleReq := gatewayReq(http.MethodPut, "/api/state", payload)
	staleReq.Header.Set("If-Match", snap.Version)
	staleRec := httptest.NewRecorder()
	gw.ServeHTTP(staleRec, staleReq)
	if staleRec.Code != http.StatusPreconditionFailed {
		t.Fatalf("expected 412 on stale If-Match, got %d", staleRec.Code)
	}

	// /playlist.m3u 应输出经网关拼装的可播地址
	m3uReq := httptest.NewRequest(http.MethodGet, "/playlist.m3u", nil)
	m3uReq.Host = "nas.local:9898"
	m3uRec := httptest.NewRecorder()
	sub.ServeHTTP(m3uRec, m3uReq)
	if m3uRec.Code != http.StatusOK {
		t.Fatalf("expected 200 for m3u, got %d", m3uRec.Code)
	}
	if !strings.Contains(m3uRec.Body.String(), "http://192.168.1.1:5140/rtp/239.1.2.3:1234?fcc=10.0.0.8:9000&fcc-type=huawei") {
		t.Fatalf("unexpected playable m3u body: %s", m3uRec.Body.String())
	}

	// /playlist.raw.m3u 应保留原始 rtp:// 格式
	rawReq := httptest.NewRequest(http.MethodGet, "/playlist.raw.m3u", nil)
	rawReq.Host = "nas.local:9898"
	rawRec := httptest.NewRecorder()
	sub.ServeHTTP(rawRec, rawReq)
	if rawRec.Code != http.StatusOK || !strings.Contains(rawRec.Body.String(), "rtp://239.1.2.3:1234/?fcc=10.0.0.8:9000&fcc-type=huawei$高清") {
		t.Fatalf("unexpected raw m3u: %d %s", rawRec.Code, rawRec.Body.String())
	}

	// /tv/version 与 /tv/bootstrap 验证
	verRec := httptest.NewRecorder()
	sub.ServeHTTP(verRec, httptest.NewRequest(http.MethodGet, "/tv/version", nil))
	if verRec.Code != http.StatusOK || !strings.Contains(verRec.Body.String(), `"gatewayConfigured":true`) {
		t.Fatalf("unexpected /tv/version: %d %s", verRec.Code, verRec.Body.String())
	}

	bootReq := httptest.NewRequest(http.MethodGet, "/tv/bootstrap", nil)
	bootReq.Host = "nas.local:9898"
	bootRec := httptest.NewRecorder()
	sub.ServeHTTP(bootRec, bootReq)
	if bootRec.Code != http.StatusOK {
		t.Fatalf("expected 200 for /tv/bootstrap, got %d", bootRec.Code)
	}
	if !strings.Contains(bootRec.Body.String(), "http://192.168.1.1:5140/rtp/239.1.2.3:1234?fcc=10.0.0.8:9000&fcc-type=huawei") {
		t.Fatalf("unexpected /tv/bootstrap body: %s", bootRec.Body.String())
	}
	etag := bootRec.Header().Get("ETag")
	boot304Req := httptest.NewRequest(http.MethodGet, "/tv/bootstrap", nil)
	boot304Req.Host = "nas.local:9898"
	boot304Req.Header.Set("If-None-Match", etag)
	boot304Rec := httptest.NewRecorder()
	sub.ServeHTTP(boot304Rec, boot304Req)
	if boot304Rec.Code != http.StatusNotModified {
		t.Fatalf("expected 304 for /tv/bootstrap matching ETag, got %d", boot304Rec.Code)
	}

	// 订阅端口读取内置台标
	logoRec := httptest.NewRecorder()
	sub.ServeHTTP(logoRec, httptest.NewRequest(http.MethodGet, "/logos/ch-cctv1", nil))
	if logoRec.Code != http.StatusOK || logoRec.Header().Get("Content-Type") != "image/png" {
		t.Fatalf("expected 200 image/png for builtin logo, got %d (%s)", logoRec.Code, logoRec.Header().Get("Content-Type"))
	}

	// 批量导入优先自动匹配内置台标
	impReq := gatewayReq(http.MethodPost, "/api/import/parse", []byte(`{"text":"卫视,#genre#\n东方卫视,rtp://239.45.1.1:5140\n"}`))
	impRec := httptest.NewRecorder()
	gw.ServeHTTP(impRec, impReq)
	if impRec.Code != http.StatusOK || !strings.Contains(impRec.Body.String(), `"builtin:dongfang-tv.png"`) {
		t.Fatalf("expected auto-matched builtin logo, got %d: %s", impRec.Code, impRec.Body.String())
	}

	// 心跳上报（公开端允许 POST /tv/heartbeat）+ 管理台查询在线客户端
	hbReq := httptest.NewRequest(http.MethodPost, "/tv/heartbeat", strings.NewReader(`{"clientId":"tv-living","name":"客厅小米电视","model":"MiTV4","appVersion":"1.0.0","channelId":"ch-cctv1","channelName":"CCTV-1"}`))
	hbRec := httptest.NewRecorder()
	sub.ServeHTTP(hbRec, hbReq)
	if hbRec.Code != http.StatusOK || !strings.Contains(hbRec.Body.String(), `"audioDecoder":"ffmpeg"`) {
		t.Fatalf("unexpected heartbeat response: %d %s", hbRec.Code, hbRec.Body.String())
	}
	clRec := httptest.NewRecorder()
	gw.ServeHTTP(clRec, gatewayReq(http.MethodGet, "/api/clients", nil))
	if clRec.Code != http.StatusOK || !strings.Contains(clRec.Body.String(), `"clientId":"tv-living"`) {
		t.Fatalf("expected online client in /api/clients: %d %s", clRec.Code, clRec.Body.String())
	}

	// 6 位配对码生成 + 客户端配对自动绑定
	pairCodeRec := httptest.NewRecorder()
	gw.ServeHTTP(pairCodeRec, gatewayReq(http.MethodGet, "/api/pairing", nil))
	var pc struct {
		Code string `json:"code"`
	}
	if err := json.Unmarshal(pairCodeRec.Body.Bytes(), &pc); err != nil || len(pc.Code) != 6 {
		t.Fatalf("expected 6-char pairing code, got %d %s", pairCodeRec.Code, pairCodeRec.Body.String())
	}
	pairReq := httptest.NewRequest(http.MethodPost, "/tv/pair", strings.NewReader(`{"code":"`+pc.Code+`","clientId":"tv-bedroom","name":"卧室电视","model":"MiBox","appVersion":"1.0.0"}`))
	pairRec := httptest.NewRecorder()
	sub.ServeHTTP(pairRec, pairReq)
	if pairRec.Code != http.StatusOK || !strings.Contains(pairRec.Body.String(), `"paired":true`) {
		t.Fatalf("expected successful pairing, got %d %s", pairRec.Code, pairRec.Body.String())
	}
}

func TestSelectStableReleaseAPKSkipsDraftAndPrerelease(t *testing.T) {
	releases := []githubRelease{
		{
			TagName:    "tv-dev-latest",
			Prerelease: true,
			Assets: []githubReleaseAsset{
				{Name: "TVLab-TV.apk", BrowserDownloadURL: "https://example.invalid/dev.apk"},
			},
		},
		{
			TagName: "tv-v1.0.2",
			Draft:   true,
			Assets: []githubReleaseAsset{
				{Name: "TVLab-TV.apk", BrowserDownloadURL: "https://example.invalid/draft.apk"},
			},
		},
		{
			TagName: "v1.0.1",
			Assets: []githubReleaseAsset{
				{Name: "TVLab-1.0.1-fnOS.fpk", BrowserDownloadURL: "https://example.invalid/app.fpk"},
			},
		},
		{
			TagName: "tv-v1.0.1",
			Assets: []githubReleaseAsset{
				{Name: "TVLab-TV.apk", BrowserDownloadURL: "https://example.invalid/stable.apk"},
			},
		},
	}

	tag, name, url := selectStableReleaseAPK(releases)
	if tag != "tv-v1.0.1" || name != "TVLab-TV.apk" || url != "https://example.invalid/stable.apk" {
		t.Fatalf("unexpected selected release: tag=%q name=%q url=%q", tag, name, url)
	}
	if ver := normalizeReleaseVersion(tag, name); ver != "1.0.1" {
		t.Fatalf("expected normalized version 1.0.1, got %q", ver)
	}
}

func TestHeartbeatEvictsStaleClientFromSameTV(t *testing.T) {
	app, err := NewApp(t.TempDir(), 0, "", "1.0.3")
	if err != nil {
		t.Fatalf("NewApp failed: %v", err)
	}
	sub := app.SubscriptionHandler()
	send := func(remoteAddr, clientID, model string) {
		t.Helper()
		payload, _ := json.Marshal(map[string]string{
			"clientId":   clientID,
			"name":       model,
			"model":      model,
			"appVersion": "1.0.3",
		})
		req := httptest.NewRequest(http.MethodPost, "/tv/heartbeat", bytes.NewReader(payload))
		req.Header.Set("Content-Type", "application/json")
		req.RemoteAddr = remoteAddr
		rec := httptest.NewRecorder()
		sub.ServeHTTP(rec, req)
		if rec.Code != http.StatusOK {
			t.Fatalf("heartbeat failed for %s: %d %s", clientID, rec.Code, rec.Body.String())
		}
	}

	send("192.168.18.143:54321", "tv-old", "MiTV4-ANSM0")
	send("192.168.18.143:54322", "tv-new", "MiTV4-ANSM0")
	clients := app.ListClients()
	if len(clients) != 1 || clients[0].ClientID != "tv-new" {
		t.Fatalf("expected only tv-new after same-TV re-pair, got %+v", clients)
	}

	send("127.0.0.1:50001", "tv-loop1", "MiTV4-ANSM0")
	send("127.0.0.1:50002", "tv-loop2", "MiTV4-ANSM0")
	clients = app.ListClients()
	if len(clients) != 3 {
		t.Fatalf("expected both online loopback clients preserved (total 3), got %d: %+v", len(clients), clients)
	}
}
