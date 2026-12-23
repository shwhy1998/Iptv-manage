package logos

import (
	"context"
	"net/http"
	"net/http/httptest"
	"testing"

	"tvlab"
)

func TestEmbeddedCatalogAndRepoSync(t *testing.T) {
	mgr := NewManager(t.TempDir(), nil)
	cat := mgr.Catalog()
	if cat.Source != "embedded" || len(cat.Items) < 80 {
		t.Fatalf("expected embedded catalog with 80+ items, got source=%s count=%d", cat.Source, len(cat.Items))
	}
	if got := mgr.MatchBuiltin("CCTV1 高清"); got != "builtin:CCTV-1.png" {
		t.Fatalf("expected builtin:CCTV-1.png, got %q", got)
	}

	// 模拟 GitHub 仓库新增一个台标并移除其余台标
	samplePNG, err := tvlab.BuiltinLogosFS.ReadFile("logo/CCTV-1.png")
	if err != nil {
		t.Fatalf("read sample png failed: %v", err)
	}
	ts := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		switch r.URL.Path {
		case "/catalog.json":
			w.Header().Set("Content-Type", "application/json")
			_, _ = w.Write([]byte(`{"version":1,"items":[{"file":"custom-4k.png","name":"测试4K","aliases":["TEST4K"]}]}`))
		case "/custom-4k.png":
			w.Header().Set("Content-Type", "image/png")
			_, _ = w.Write(samplePNG)
		default:
			http.NotFound(w, r)
		}
	}))
	defer ts.Close()

	mgr = NewManager(t.TempDir(), ts.Client())
	synced, res, err := mgr.SyncFromRepo(context.Background(), ts.URL)
	if err != nil {
		t.Fatalf("SyncFromRepo failed: %v", err)
	}
	if synced.Source != "repo" || res.Downloaded != 1 || len(synced.Items) != 1 {
		t.Fatalf("unexpected sync result: cat=%+v res=%+v", synced, res)
	}
	if got := mgr.MatchBuiltin("TEST4K"); got != "builtin:custom-4k.png" {
		t.Fatalf("expected synced repo match, got %q", got)
	}
	if _, mt, err := mgr.ReadBuiltin("custom-4k.png"); err != nil || mt != "image/png" {
		t.Fatalf("expected synced image readable, err=%v mt=%s", err, mt)
	}

	reset := mgr.ResetRepoSync()
	if reset.Source != "embedded" || len(reset.Items) < 80 {
		t.Fatalf("expected embedded after reset, got %+v", reset)
	}
}
