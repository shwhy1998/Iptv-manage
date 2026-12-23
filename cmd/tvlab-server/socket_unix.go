//go:build unix

package main

import (
	"net"
	"os"
	"path/filepath"
)

// listenGatewaySocket 先在 0700 私有临时目录绑定 0600 Unix Socket，再原子移动至目标路径
func listenGatewaySocket(socketPath string) (net.Listener, error) {
	parent := filepath.Dir(socketPath)
	if parent == "" {
		parent = "."
	}
	privateDir, err := os.MkdirTemp(parent, ".sock-*")
	if err != nil {
		return nil, err
	}
	defer os.RemoveAll(privateDir)

	if err := os.Chmod(privateDir, 0o700); err != nil {
		return nil, err
	}
	tmpSock := filepath.Join(privateDir, "s")
	listener, err := net.Listen("unix", tmpSock)
	if err != nil {
		return nil, err
	}
	if err := os.Chmod(tmpSock, 0o600); err != nil {
		_ = listener.Close()
		return nil, err
	}
	if err := os.Rename(tmpSock, socketPath); err != nil {
		_ = listener.Close()
		return nil, err
	}
	return listener, nil
}
