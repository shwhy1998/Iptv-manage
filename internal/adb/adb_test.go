package adb

import (
	"bytes"
	"context"
	"encoding/binary"
	"net"
	"strings"
	"testing"
	"time"
)

func startMockADB(t *testing.T, requirePubKey bool) (string, *[]string, *[]byte, func()) {
	t.Helper()
	ln, err := net.Listen("tcp", "127.0.0.1:0")
	if err != nil {
		t.Fatalf("listen: %v", err)
	}
	var cmds []string
	var synced []byte

	go func() {
		for {
			conn, err := ln.Accept()
			if err != nil {
				return
			}
			go func(c net.Conn) {
				defer c.Close()
				p, err := readPacket(c)
				if err != nil || p.cmd != cmdCNXN {
					return
				}
				// Send AUTH token
				token := bytes.Repeat([]byte{0x42}, 20)
				_ = writePacket(c, packet{cmd: cmdAUTH, arg0: authToken, data: token})
				p, err = readPacket(c)
				if err != nil || p.cmd != cmdAUTH || p.arg0 != authSignature {
					return
				}
				if requirePubKey {
					_ = writePacket(c, packet{cmd: cmdAUTH, arg0: authToken, data: token})
					p, err = readPacket(c)
					if err != nil || p.cmd != cmdAUTH || p.arg0 != authRSAPublicKey {
						return
					}
				}
				_ = writePacket(c, packet{cmd: cmdCNXN, arg0: adbVersion, arg1: 4096, data: []byte("device::ro.product.model=MiTV4\x00")})

				var remoteSeq uint32 = 100
				for {
					p, err := readPacket(c)
					if err != nil {
						return
					}
					if p.cmd != cmdOPEN {
						continue
					}
					localID := p.arg0
					remoteID := remoteSeq
					remoteSeq++
					dest := strings.TrimRight(string(p.data), "\x00")
					_ = writePacket(c, packet{cmd: cmdOKAY, arg0: remoteID, arg1: localID})

					if strings.HasPrefix(dest, "shell:") {
						sh := strings.TrimPrefix(dest, "shell:")
						cmds = append(cmds, sh)
						reply := "Starting: Intent { cmp=com.iptv.tv/.MainActivity }\n"
						if strings.Contains(sh, "getprop ro.product.model") {
							reply = "MiTV4\n"
						} else if strings.Contains(sh, "getprop ro.build.version.release") {
							reply = "6.0.1\n"
						} else if strings.Contains(sh, "pm install") {
							reply = "Success\n"
						}
						_ = writePacket(c, packet{cmd: cmdWRTE, arg0: remoteID, arg1: localID, data: []byte(reply)})
						_, _ = readPacket(c) // OKAY
						_ = writePacket(c, packet{cmd: cmdCLSE, arg0: remoteID, arg1: localID})
						_, _ = readPacket(c) // CLSE
					} else if dest == "sync:" {
						var streamBuf bytes.Buffer
					syncLoop:
						for {
							sp, err := readPacket(c)
							if err != nil || sp.cmd == cmdCLSE {
								break
							}
							if sp.cmd == cmdWRTE {
								streamBuf.Write(sp.data)
								_ = writePacket(c, packet{cmd: cmdOKAY, arg0: remoteID, arg1: localID})
								for streamBuf.Len() >= 8 {
									op := string(streamBuf.Bytes()[:4])
									arg := binary.LittleEndian.Uint32(streamBuf.Bytes()[4:8])
									if op == "SEND" || op == "DATA" {
										if streamBuf.Len() < 8+int(arg) {
											break
										}
										streamBuf.Next(8)
										payload := streamBuf.Next(int(arg))
										if op == "DATA" {
											synced = append(synced, payload...)
										}
									} else if op == "DONE" {
										streamBuf.Next(8)
										var ok [8]byte
										copy(ok[0:4], "OKAY")
										_ = writePacket(c, packet{cmd: cmdWRTE, arg0: remoteID, arg1: localID, data: ok[:]})
										_, _ = readPacket(c) // OKAY
									} else if op == "QUIT" {
										streamBuf.Next(8)
										_ = writePacket(c, packet{cmd: cmdCLSE, arg0: remoteID, arg1: localID})
										break syncLoop
									} else {
										break
									}
								}
							}
						}
					}
				}
			}(conn)
		}
	}()

	return ln.Addr().String(), &cmds, &synced, func() { _ = ln.Close() }
}

func TestNormalizeAddress(t *testing.T) {
	got, err := NormalizeAddress("127.0.0.1")
	if err != nil || got != "127.0.0.1:5555" {
		t.Fatalf("unexpected: %q %v", got, err)
	}
	if _, err := NormalizeAddress("bad:99999"); err == nil {
		t.Fatal("expected error for invalid port")
	}
}

func TestADBConnectPushAndInstall(t *testing.T) {
	addr, cmds, synced, stop := startMockADB(t, true)
	defer stop()

	ks := NewKeyStore(t.TempDir())
	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()

	info, err := TestConnection(ctx, addr, ks)
	if err != nil {
		t.Fatalf("TestConnection failed: %v", err)
	}
	if info.Model != "MiTV4" || info.Android != "6.0.1" {
		t.Fatalf("unexpected device info: %+v", info)
	}

	if _, err := PushPlaylistSource(ctx, addr, ks, "http://localhost:5140/playlist.m3u"); err != nil {
		t.Fatalf("PushPlaylistSource failed: %v", err)
	}
	foundPush := false
	for _, c := range *cmds {
		if strings.Contains(c, "playlist_url") && strings.Contains(c, "http://localhost:5140/playlist.m3u") {
			foundPush = true
		}
	}
	if !foundPush {
		t.Fatalf("expected am start command, got %v", *cmds)
	}

	fakeAPK := append([]byte{'P', 'K', 3, 4}, bytes.Repeat([]byte("A"), 1024)...)
	if _, err := InstallAPK(ctx, addr, ks, fakeAPK, true); err != nil {
		t.Fatalf("InstallAPK failed: %v", err)
	}
	if !bytes.Equal(*synced, fakeAPK) {
		t.Fatalf("synced bytes mismatch: got %d want %d", len(*synced), len(fakeAPK))
	}
}
