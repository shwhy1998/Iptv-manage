package server

import (
	"context"
	"encoding/json"
	"fmt"
	"net"
	"os"
	"strconv"
	"strings"
)

const (
	DefaultDiscoveryPort   = 18788
	DiscoveryProbeMagic    = "TVLAB_DISCOVER_V1"
	DiscoveryMaxPacketSize = 1024
)

type DiscoveryResponse struct {
	Service string `json:"service"`
	Name    string `json:"name"`
	Version string `json:"version"`
	Port    int    `json:"port"`
	BaseURL string `json:"baseUrl"`
	PairURL string `json:"pairUrl"`
}

func resolveDiscoveryPort() int {
	raw := strings.TrimSpace(os.Getenv("DISCOVERY_PORT"))
	if raw == "" {
		return DefaultDiscoveryPort
	}
	p, err := strconv.Atoi(raw)
	if err != nil || p < 0 || p > 65535 {
		return DefaultDiscoveryPort
	}
	return p
}

func isDiscoveryProbe(payload []byte) bool {
	s := strings.TrimSpace(string(payload))
	if s == "" {
		return false
	}
	if strings.HasPrefix(s, DiscoveryProbeMagic) {
		return true
	}
	if strings.HasPrefix(s, "{") {
		var obj struct {
			Type string `json:"type"`
		}
		if err := json.Unmarshal([]byte(s), &obj); err == nil {
			return strings.EqualFold(strings.TrimSpace(obj.Type), "tvlab.discover")
		}
	}
	return false
}

// detectLocalIPForPeer finds the local IPv4 address used to reach peerIP without sending packets.
func detectLocalIPForPeer(peerIP net.IP) string {
	target := "223.5.5.5:80"
	if peerIP != nil && !peerIP.IsLoopback() && !peerIP.IsUnspecified() {
		if v4 := peerIP.To4(); v4 != nil {
			target = net.JoinHostPort(v4.String(), "9")
		}
	}
	if conn, err := net.Dial("udp4", target); err == nil {
		localAddr, ok := conn.LocalAddr().(*net.UDPAddr)
		_ = conn.Close()
		if ok && localAddr.IP != nil {
			if v4 := localAddr.IP.To4(); v4 != nil && !v4.IsLoopback() && !v4.IsLinkLocalUnicast() {
				return v4.String()
			}
		}
	}
	return detectPrimaryLANIP()
}

func detectPrimaryLANIP() string {
	ifaces, err := net.Interfaces()
	if err != nil {
		return ""
	}
	var fallback string
	for _, iface := range ifaces {
		if iface.Flags&net.FlagUp == 0 || iface.Flags&net.FlagLoopback != 0 {
			continue
		}
		nameLower := strings.ToLower(iface.Name)
		virtual := strings.Contains(nameLower, "vmware") ||
			strings.Contains(nameLower, "virtualbox") ||
			strings.Contains(nameLower, "vethernet") ||
			strings.Contains(nameLower, "docker") ||
			strings.Contains(nameLower, "wsl") ||
			strings.Contains(nameLower, "tailscale") ||
			strings.Contains(nameLower, "zerotier") ||
			strings.Contains(nameLower, "clash") ||
			strings.Contains(nameLower, "sing-box") ||
			strings.Contains(nameLower, "tun")
		addrs, err := iface.Addrs()
		if err != nil {
			continue
		}
		for _, addr := range addrs {
			ipNet, ok := addr.(*net.IPNet)
			if !ok {
				continue
			}
			v4 := ipNet.IP.To4()
			if v4 == nil || v4.IsLoopback() || v4.IsLinkLocalUnicast() {
				continue
			}
			if !virtual && v4.IsPrivate() {
				return v4.String()
			}
			if fallback == "" && v4.IsPrivate() {
				fallback = v4.String()
			}
		}
	}
	return fallback
}

func (a *App) lanOriginForPeer(peerIP net.IP) string {
	if a.publicBase != "" {
		return a.publicBase
	}
	ip := detectLocalIPForPeer(peerIP)
	if ip == "" {
		ip = "127.0.0.1"
	}
	return fmt.Sprintf("http://%s:%d", ip, a.port)
}

func (a *App) DetectLANOrigin() string {
	return a.lanOriginForPeer(nil)
}

func (a *App) buildDiscoveryResponse(peerIP net.IP) []byte {
	origin := a.lanOriginForPeer(peerIP)
	resp := DiscoveryResponse{
		Service: "tvlab",
		Name:    "TVLab",
		Version: a.version,
		Port:    a.port,
		BaseURL: origin,
		PairURL: origin + "/tv/pair",
	}
	b, _ := json.Marshal(resp)
	return b
}

// StartDiscovery runs a lightweight UDP responder on LAN so TVLab TV clients can discover the server with zero manual IP entry.
func (a *App) StartDiscovery(ctx context.Context) {
	port := resolveDiscoveryPort()
	if port == 0 {
		return
	}
	conn, err := net.ListenPacket("udp4", fmt.Sprintf(":%d", port))
	if err != nil {
		return
	}
	a.startDiscoveryOnConn(ctx, conn, port)
}

func (a *App) startDiscoveryOnConn(ctx context.Context, conn net.PacketConn, port int) {
	a.fusionMu.Lock()
	a.discoveryPort = port
	a.discoveryActive = true
	a.fusionMu.Unlock()

	go func() {
		<-ctx.Done()
		_ = conn.Close()
		a.fusionMu.Lock()
		a.discoveryActive = false
		a.fusionMu.Unlock()
	}()

	go func() {
		buf := make([]byte, DiscoveryMaxPacketSize)
		for {
			n, addr, err := conn.ReadFrom(buf)
			if err != nil {
				return
			}
			if !isDiscoveryProbe(buf[:n]) {
				continue
			}
			var peerIP net.IP
			if udpAddr, ok := addr.(*net.UDPAddr); ok {
				peerIP = udpAddr.IP
			}
			reply := a.buildDiscoveryResponse(peerIP)
			_, _ = conn.WriteTo(reply, addr)
		}
	}()
}
