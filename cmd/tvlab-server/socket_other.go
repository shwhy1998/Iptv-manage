//go:build !unix

package main

import (
	"errors"
	"net"
)

func listenGatewaySocket(_ string) (net.Listener, error) {
	return nil, errors.New("FNOS_SOCKET 仅在 Unix 系统上可用")
}
