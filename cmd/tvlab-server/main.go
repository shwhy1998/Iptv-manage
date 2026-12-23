package main

import (
	"context"
	"errors"
	"fmt"
	"net"
	"net/http"
	"net/url"
	"os"
	"os/signal"
	"strconv"
	"strings"
	"syscall"
	"time"

	"tvlab/internal/config"
	"tvlab/internal/server"
)

var AppVersion = "1.0.0"

func main() {
	if err := run(); err != nil {
		fmt.Fprintln(os.Stderr, err)
		os.Exit(1)
	}
}

func run() error {
	portStr := strings.TrimSpace(os.Getenv("PORT"))
	if portStr == "" {
		portStr = "8787"
	}
	port, err := strconv.Atoi(portStr)
	if err != nil || port < 1 || port > 65535 {
		return fmt.Errorf("无效的 PORT 环境变量: %q", portStr)
	}

	if len(os.Args) > 1 && os.Args[1] == "--healthcheck" {
		client := &http.Client{
			Timeout:   800 * time.Millisecond,
			Transport: &http.Transport{Proxy: nil},
		}
		req, err := http.NewRequest(http.MethodHead, fmt.Sprintf("http://127.0.0.1:%d/tv/version", port), nil)
		if err != nil {
			return err
		}
		resp, err := client.Do(req)
		if err != nil {
			return fmt.Errorf("服务端口尚未就绪: %w", err)
		}
		_ = resp.Body.Close()
		if resp.StatusCode < 200 || resp.StatusCode >= 300 {
			return fmt.Errorf("服务端口返回异常状态码: %d", resp.StatusCode)
		}
		return nil
	}

	dataDir := strings.TrimSpace(os.Getenv("DATA_DIR"))
	if dataDir == "" {
		dataDir = "data"
	}
	publicBase := ""
	if raw := strings.TrimSpace(os.Getenv("PUBLIC_BASE_URL")); raw != "" {
		if !config.HTTPURL(raw) {
			return errors.New("PUBLIC_BASE_URL 必须是 HTTP(S) 地址")
		}
		u, err := url.Parse(raw)
		if err != nil {
			return err
		}
		publicBase = u.Scheme + "://" + u.Host
	}

	socketPath := strings.TrimSpace(os.Getenv("FNOS_SOCKET"))
	devMode := os.Getenv("DEV_MODE") == "1"

	app, err := server.NewApp(dataDir, port, publicBase, AppVersion)
	if err != nil {
		return err
	}

	ctx, stop := signal.NotifyContext(context.Background(), os.Interrupt, syscall.SIGTERM)
	defer stop()
	app.StartBackground(ctx)

	tcpListener, err := net.Listen("tcp", fmt.Sprintf("0.0.0.0:%d", port))
	if err != nil {
		return fmt.Errorf("无法监听端口 %d（可能已被其他应用占用）: %w", port, err)
	}

	var tcpHandler http.Handler
	if devMode {
		tcpHandler = app.DevHandler()
	} else {
		tcpHandler = app.SubscriptionHandler()
	}

	httpServer := &http.Server{
		Handler:           tcpHandler,
		ReadHeaderTimeout: 15 * time.Second,
	}

	errCh := make(chan error, 2)
	go func() {
		if err := httpServer.Serve(tcpListener); err != nil && !errors.Is(err, http.ErrServerClosed) {
			errCh <- err
		}
	}()

	var gatewayServer *http.Server
	if socketPath != "" {
		unixListener, err := listenGatewaySocket(socketPath)
		if err != nil {
			_ = httpServer.Close()
			return err
		}
		gatewayServer = &http.Server{
			Handler:           app.GatewayHandler(),
			ReadHeaderTimeout: 15 * time.Second,
		}
		go func() {
			if err := gatewayServer.Serve(unixListener); err != nil && !errors.Is(err, http.ErrServerClosed) {
				errCh <- err
			}
		}()
	}

	if devMode {
		fmt.Printf("TVLab Server v%s 开发模式已启动：http://127.0.0.1:%d (DATA_DIR=%s)\n", AppVersion, port, dataDir)
	} else {
		fmt.Printf("TVLab Server v%s HTTP 端口 %d\n", AppVersion, port)
	}

	select {
	case <-ctx.Done():
		shutCtx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
		defer cancel()
		_ = httpServer.Shutdown(shutCtx)
		if gatewayServer != nil {
			_ = gatewayServer.Shutdown(shutCtx)
		}
		return nil
	case err := <-errCh:
		return err
	}
}
