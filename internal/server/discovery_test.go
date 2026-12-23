package server

import (
	"context"
	"encoding/json"
	"net"
	"testing"
	"time"
)

func TestUDPLANDiscovery(t *testing.T) {
	app, err := NewApp(t.TempDir(), 18787, "", "1.0.0")
	if err != nil {
		t.Fatalf("NewApp: %v", err)
	}
	conn, err := net.ListenPacket("udp4", "127.0.0.1:0")
	if err != nil {
		t.Fatalf("ListenPacket: %v", err)
	}
	port := conn.LocalAddr().(*net.UDPAddr).Port

	ctx, cancel := context.WithCancel(context.Background())
	defer cancel()
	app.startDiscoveryOnConn(ctx, conn, port)

	client, err := net.DialUDP("udp4", nil, &net.UDPAddr{IP: net.IPv4(127, 0, 0, 1), Port: port})
	if err != nil {
		t.Fatalf("DialUDP: %v", err)
	}
	defer client.Close()
	_ = client.SetDeadline(time.Now().Add(2 * time.Second))

	if _, err := client.Write([]byte(DiscoveryProbeMagic)); err != nil {
		t.Fatalf("Write probe: %v", err)
	}
	buf := make([]byte, 1024)
	n, err := client.Read(buf)
	if err != nil {
		t.Fatalf("Read reply: %v", err)
	}

	var resp DiscoveryResponse
	if err := json.Unmarshal(buf[:n], &resp); err != nil {
		t.Fatalf("Unmarshal reply: %v (%s)", err, string(buf[:n]))
	}
	if resp.Service != "tvlab" || resp.Port != 18787 || resp.BaseURL == "" || resp.PairURL == "" {
		t.Fatalf("unexpected discovery response: %+v", resp)
	}
}
