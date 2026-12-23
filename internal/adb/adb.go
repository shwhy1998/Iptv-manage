package adb

import (
	"bytes"
	"context"
	"crypto"
	"crypto/rand"
	"crypto/rsa"
	"crypto/x509"
	"encoding/base64"
	"encoding/binary"
	"encoding/pem"
	"errors"
	"fmt"
	"io"
	"math/big"
	"net"
	"os"
	"path/filepath"
	"strconv"
	"strings"
	"sync"
	"time"
)

const (
	cmdCNXN = 0x4e584e43
	cmdAUTH = 0x48545541
	cmdOPEN = 0x4e45504f
	cmdOKAY = 0x59414b4f
	cmdWRTE = 0x45545257
	cmdCLSE = 0x45534c43

	authToken        = 1
	authSignature    = 2
	authRSAPublicKey = 3

	adbVersion   = 0x01000000
	defaultMaxSz = 4096
	syncChunkSz  = 32768
)

type packet struct {
	cmd  uint32
	arg0 uint32
	arg1 uint32
	data []byte
}

func checksum(b []byte) uint32 {
	var sum uint32
	for _, c := range b {
		sum += uint32(c)
	}
	return sum
}

func writePacket(w io.Writer, p packet) error {
	var hdr [24]byte
	binary.LittleEndian.PutUint32(hdr[0:4], p.cmd)
	binary.LittleEndian.PutUint32(hdr[4:8], p.arg0)
	binary.LittleEndian.PutUint32(hdr[8:12], p.arg1)
	binary.LittleEndian.PutUint32(hdr[12:16], uint32(len(p.data)))
	binary.LittleEndian.PutUint32(hdr[16:20], checksum(p.data))
	binary.LittleEndian.PutUint32(hdr[20:24], p.cmd^0xffffffff)
	if _, err := w.Write(hdr[:]); err != nil {
		return err
	}
	if len(p.data) > 0 {
		if _, err := w.Write(p.data); err != nil {
			return err
		}
	}
	return nil
}

func readPacket(r io.Reader) (packet, error) {
	var hdr [24]byte
	if _, err := io.ReadFull(r, hdr[:]); err != nil {
		return packet{}, err
	}
	cmd := binary.LittleEndian.Uint32(hdr[0:4])
	arg0 := binary.LittleEndian.Uint32(hdr[4:8])
	arg1 := binary.LittleEndian.Uint32(hdr[8:12])
	length := binary.LittleEndian.Uint32(hdr[12:16])
	crc := binary.LittleEndian.Uint32(hdr[16:20])
	magic := binary.LittleEndian.Uint32(hdr[20:24])
	if magic != (cmd ^ 0xffffffff) {
		return packet{}, fmt.Errorf("ADB 协议头校验失败")
	}
	if length > 4<<20 {
		return packet{}, fmt.Errorf("ADB 数据包过大: %d", length)
	}
	var data []byte
	if length > 0 {
		data = make([]byte, length)
		if _, err := io.ReadFull(r, data); err != nil {
			return packet{}, err
		}
		if checksum(data) != crc {
			return packet{}, fmt.Errorf("ADB 数据校验和错误")
		}
	}
	return packet{cmd: cmd, arg0: arg0, arg1: arg1, data: data}, nil
}

// encodeAndroidPubKey 构造 AOSP libcrypto_utils 标准的 524 字节 RSAPublicKey 结构并 Base64 编码
func encodeAndroidPubKey(pub *rsa.PublicKey, comment string) ([]byte, error) {
	const modWords = 64 // 2048 bit
	if pub.N.BitLen() != 2048 {
		return nil, errors.New("ADB 公钥必须为 2048 位 RSA")
	}

	r32 := new(big.Int).Lsh(big.NewInt(1), 32)
	n0 := new(big.Int).Mod(pub.N, r32)
	n0inv := new(big.Int).ModInverse(n0, r32)
	if n0inv == nil {
		return nil, errors.New("无法计算 RSA 模逆")
	}
	n0inv.Sub(r32, n0inv)
	n0inv.Mod(n0inv, r32)

	r := new(big.Int).Lsh(big.NewInt(1), 2048)
	rr := new(big.Int).Mul(r, r)
	rr.Mod(rr, pub.N)

	buf := make([]byte, 524)
	binary.LittleEndian.PutUint32(buf[0:4], modWords)
	binary.LittleEndian.PutUint32(buf[4:8], uint32(n0inv.Uint64()))

	writeWords := func(dst []byte, val *big.Int) {
		tmp := new(big.Int).Set(val)
		mask := new(big.Int).Sub(r32, big.NewInt(1))
		for i := 0; i < modWords; i++ {
			w := new(big.Int).And(tmp, mask).Uint64()
			binary.LittleEndian.PutUint32(dst[i*4:i*4+4], uint32(w))
			tmp.Rsh(tmp, 32)
		}
	}
	writeWords(buf[8:8+256], pub.N)
	writeWords(buf[8+256:8+512], rr)
	binary.LittleEndian.PutUint32(buf[520:524], uint32(pub.E))

	encoded := base64.StdEncoding.EncodeToString(buf)
	out := make([]byte, 0, len(encoded)+len(comment)+2)
	out = append(out, encoded...)
	out = append(out, ' ')
	out = append(out, comment...)
	out = append(out, 0)
	return out, nil
}

type KeyStore struct {
	mu      sync.Mutex
	keyPath string
	priv    *rsa.PrivateKey
}

func NewKeyStore(dataDir string) *KeyStore {
	return &KeyStore{
		keyPath: filepath.Join(dataDir, "adb", "adbkey"),
	}
}

func (ks *KeyStore) LoadOrCreate() (*rsa.PrivateKey, error) {
	ks.mu.Lock()
	defer ks.mu.Unlock()
	if ks.priv != nil {
		return ks.priv, nil
	}
	if raw, err := os.ReadFile(ks.keyPath); err == nil {
		if block, _ := pem.Decode(raw); block != nil {
			if key, err := x509.ParsePKCS1PrivateKey(block.Bytes); err == nil && key.N.BitLen() == 2048 {
				ks.priv = key
				return key, nil
			}
		}
	}
	key, err := rsa.GenerateKey(rand.Reader, 2048)
	if err != nil {
		return nil, fmt.Errorf("生成 ADB RSA 密钥失败: %w", err)
	}
	if err := os.MkdirAll(filepath.Dir(ks.keyPath), 0o700); err != nil {
		return nil, err
	}
	pemBytes := pem.EncodeToMemory(&pem.Block{
		Type:  "RSA PRIVATE KEY",
		Bytes: x509.MarshalPKCS1PrivateKey(key),
	})
	if err := os.WriteFile(ks.keyPath, pemBytes, 0o600); err != nil {
		return nil, err
	}
	ks.priv = key
	return key, nil
}

type Client struct {
	conn     net.Conn
	maxData  int
	banner   string
	nextID   uint32
}

type DeviceInfo struct {
	Address string `json:"address"`
	Banner  string `json:"banner"`
	Model   string `json:"model"`
	Android string `json:"android"`
}

// NormalizeAddress 校验并补全默认 5555 端口
func NormalizeAddress(addr string) (string, error) {
	addr = strings.TrimSpace(addr)
	if addr == "" {
		return "", errors.New("请填写电视 ADB 地址（如 192.168.1.50:5555）")
	}
	if !strings.Contains(addr, ":") {
		addr += ":5555"
	}
	host, portStr, err := net.SplitHostPort(addr)
	if err != nil || strings.TrimSpace(host) == "" {
		return "", fmt.Errorf("无效的 ADB 地址: %s", addr)
	}
	port, err := strconv.Atoi(portStr)
	if err != nil || port < 1 || port > 65535 {
		return "", fmt.Errorf("无效的 ADB 端口: %s", portStr)
	}
	return net.JoinHostPort(host, strconv.Itoa(port)), nil
}

func Dial(ctx context.Context, addr string, ks *KeyStore) (*Client, error) {
	norm, err := NormalizeAddress(addr)
	if err != nil {
		return nil, err
	}
	key, err := ks.LoadOrCreate()
	if err != nil {
		return nil, err
	}
	dialer := &net.Dialer{Timeout: 8 * time.Second}
	conn, err := dialer.DialContext(ctx, "tcp", norm)
	if err != nil {
		return nil, fmt.Errorf("无法连接电视 %s（请确认电视已开启网络 ADB 调试）: %w", norm, err)
	}
	if deadline, ok := ctx.Deadline(); ok {
		_ = conn.SetDeadline(deadline)
	} else {
		_ = conn.SetDeadline(time.Now().Add(30 * time.Second))
	}

	c := &Client{conn: conn, maxData: defaultMaxSz, nextID: 1}
	if err := writePacket(conn, packet{
		cmd:  cmdCNXN,
		arg0: adbVersion,
		arg1: 256 * 1024,
		data: []byte("host::features=stat_v2,cmd\x00"),
	}); err != nil {
		_ = conn.Close()
		return nil, err
	}

	sentSig := false
	sentPub := false
	for {
		p, err := readPacket(conn)
		if err != nil {
			_ = conn.Close()
			if sentPub {
				return nil, errors.New("等待电视屏幕点击「允许 USB 调试」超时，请在电视上勾选「一律允许」后重试")
			}
			return nil, fmt.Errorf("ADB 握手失败: %w", err)
		}
		switch p.cmd {
		case cmdCNXN:
			if p.arg1 > 0 && int(p.arg1) < 256*1024 {
				c.maxData = int(p.arg1)
			}
			c.banner = strings.TrimRight(string(p.data), "\x00")
			return c, nil
		case cmdAUTH:
			if p.arg0 != authToken {
				_ = conn.Close()
				return nil, fmt.Errorf("未知的 ADB 认证类型: %d", p.arg0)
			}
			if !sentSig {
				sig, err := rsa.SignPKCS1v15(nil, key, crypto.SHA1, p.data)
				if err != nil {
					_ = conn.Close()
					return nil, err
				}
				sentSig = true
				if err := writePacket(conn, packet{cmd: cmdAUTH, arg0: authSignature, data: sig}); err != nil {
					_ = conn.Close()
					return nil, err
				}
			} else if !sentPub {
				pubPayload, err := encodeAndroidPubKey(&key.PublicKey, "iptv-manager@fnos")
				if err != nil {
					_ = conn.Close()
					return nil, err
				}
				sentPub = true
				if err := writePacket(conn, packet{cmd: cmdAUTH, arg0: authRSAPublicKey, data: pubPayload}); err != nil {
					_ = conn.Close()
					return nil, err
				}
			} else {
				_ = conn.Close()
				return nil, errors.New("电视拒绝了 ADB 认证请求")
			}
		default:
			_ = conn.Close()
			return nil, fmt.Errorf("ADB 握手收到异常包: 0x%x", p.cmd)
		}
	}
}

func (c *Client) Close() error {
	if c.conn != nil {
		return c.conn.Close()
	}
	return nil
}

func (c *Client) Banner() string {
	return c.banner
}

func (c *Client) openStream(dest string) (uint32, uint32, error) {
	localID := c.nextID
	c.nextID++
	payload := append([]byte(dest), 0)
	if err := writePacket(c.conn, packet{cmd: cmdOPEN, arg0: localID, data: payload}); err != nil {
		return 0, 0, err
	}
	for {
		p, err := readPacket(c.conn)
		if err != nil {
			return 0, 0, err
		}
		if p.cmd == cmdOKAY && p.arg1 == localID {
			return localID, p.arg0, nil
		}
		if p.cmd == cmdCLSE && p.arg1 == localID {
			return 0, 0, fmt.Errorf("电视拒绝打开 ADB 通道: %s", dest)
		}
	}
}

func (c *Client) Shell(command string) (string, error) {
	localID, remoteID, err := c.openStream("shell:" + command)
	if err != nil {
		return "", err
	}
	var out bytes.Buffer
	for {
		p, err := readPacket(c.conn)
		if err != nil {
			return out.String(), err
		}
		if p.arg1 != localID {
			continue
		}
		switch p.cmd {
		case cmdWRTE:
			out.Write(p.data)
			if err := writePacket(c.conn, packet{cmd: cmdOKAY, arg0: localID, arg1: remoteID}); err != nil {
				return out.String(), err
			}
		case cmdCLSE:
			_ = writePacket(c.conn, packet{cmd: cmdCLSE, arg0: localID, arg1: remoteID})
			return strings.TrimSpace(out.String()), nil
		}
	}
}

func (c *Client) sendStreamData(localID, remoteID uint32, data []byte) error {
	maxChunk := c.maxData
	if maxChunk <= 0 {
		maxChunk = defaultMaxSz
	}
	for len(data) > 0 {
		n := len(data)
		if n > maxChunk {
			n = maxChunk
		}
		if err := writePacket(c.conn, packet{cmd: cmdWRTE, arg0: localID, arg1: remoteID, data: data[:n]}); err != nil {
			return err
		}
		for {
			p, err := readPacket(c.conn)
			if err != nil {
				return err
			}
			if p.arg1 != localID {
				continue
			}
			if p.cmd == cmdOKAY {
				break
			}
			if p.cmd == cmdCLSE {
				return errors.New("ADB 传输通道被电视关闭")
			}
		}
		data = data[n:]
	}
	return nil
}

func (c *Client) readStreamBytes(localID, remoteID uint32, buf *bytes.Buffer, need int) error {
	for buf.Len() < need {
		p, err := readPacket(c.conn)
		if err != nil {
			return err
		}
		if p.arg1 != localID {
			continue
		}
		switch p.cmd {
		case cmdWRTE:
			buf.Write(p.data)
			if err := writePacket(c.conn, packet{cmd: cmdOKAY, arg0: localID, arg1: remoteID}); err != nil {
				return err
			}
		case cmdCLSE:
			return io.ErrUnexpectedEOF
		}
	}
	return nil
}

// PushFile 通过 ADB sync 协议上传文件到电视指定路径
func (c *Client) PushFile(remotePath string, content []byte) error {
	localID, remoteID, err := c.openStream("sync:")
	if err != nil {
		return err
	}
	defer func() {
		_ = writePacket(c.conn, packet{cmd: cmdCLSE, arg0: localID, arg1: remoteID})
	}()

	pathMode := fmt.Sprintf("%s,%d", remotePath, 0o100644)
	var hdr [8]byte
	copy(hdr[0:4], "SEND")
	binary.LittleEndian.PutUint32(hdr[4:8], uint32(len(pathMode)))
	if err := c.sendStreamData(localID, remoteID, append(hdr[:], []byte(pathMode)...)); err != nil {
		return err
	}

	for off := 0; off < len(content); off += syncChunkSz {
		end := off + syncChunkSz
		if end > len(content) {
			end = len(content)
		}
		chunk := content[off:end]
		copy(hdr[0:4], "DATA")
		binary.LittleEndian.PutUint32(hdr[4:8], uint32(len(chunk)))
		frame := make([]byte, 8+len(chunk))
		copy(frame[0:8], hdr[:])
		copy(frame[8:], chunk)
		if err := c.sendStreamData(localID, remoteID, frame); err != nil {
			return err
		}
	}

	copy(hdr[0:4], "DONE")
	binary.LittleEndian.PutUint32(hdr[4:8], uint32(time.Now().Unix()))
	if err := c.sendStreamData(localID, remoteID, hdr[:]); err != nil {
		return err
	}

	var resp bytes.Buffer
	if err := c.readStreamBytes(localID, remoteID, &resp, 8); err != nil {
		return fmt.Errorf("读取电视文件写入结果失败: %w", err)
	}
	status := string(resp.Next(4))
	val := binary.LittleEndian.Uint32(resp.Next(4))
	if status == "FAIL" {
		if val > 0 && val < 4096 {
			_ = c.readStreamBytes(localID, remoteID, &resp, int(val))
			return fmt.Errorf("电视拒收文件: %s", string(resp.Next(int(val))))
		}
		return errors.New("电视拒收文件")
	}
	if status != "OKAY" {
		return fmt.Errorf("ADB sync 返回未知状态: %s", status)
	}
	copy(hdr[0:4], "QUIT")
	binary.LittleEndian.PutUint32(hdr[4:8], 0)
	_ = c.sendStreamData(localID, remoteID, hdr[:])
	return nil
}

func shellQuote(s string) string {
	return "'" + strings.ReplaceAll(s, "'", `'\''`) + "'"
}

// TestConnection 连接电视并读取型号与系统版本
func TestConnection(ctx context.Context, addr string, ks *KeyStore) (*DeviceInfo, error) {
	norm, err := NormalizeAddress(addr)
	if err != nil {
		return nil, err
	}
	c, err := Dial(ctx, norm, ks)
	if err != nil {
		return nil, err
	}
	defer c.Close()

	model, _ := c.Shell("getprop ro.product.model")
	androidVer, _ := c.Shell("getprop ro.build.version.release")
	return &DeviceInfo{
		Address: norm,
		Banner:  c.Banner(),
		Model:   strings.TrimSpace(model),
		Android: strings.TrimSpace(androidVer),
	}, nil
}

// PushPlaylistSource 推送订阅源到电视上的 TVLab TV 并自动保存与刷新
func PushPlaylistSource(ctx context.Context, addr string, ks *KeyStore, playlistURL string) (string, error) {
	playlistURL = strings.TrimSpace(playlistURL)
	if !strings.HasPrefix(playlistURL, "http://") && !strings.HasPrefix(playlistURL, "https://") {
		return "", errors.New("推送地址必须以 http:// 或 https:// 开头")
	}
	c, err := Dial(ctx, addr, ks)
	if err != nil {
		return "", err
	}
	defer c.Close()

	cmd := fmt.Sprintf(
		"am start -f 0x20000000 -n com.tvlab.tv/.MainActivity --es playlist_url %s --ez save_source true --ez auto_refresh true",
		shellQuote(playlistURL),
	)
	out, err := c.Shell(cmd)
	if err != nil {
		return out, fmt.Errorf("推送订阅源失败: %w", err)
	}
	if strings.Contains(out, "Error") || strings.Contains(out, "Exception") {
		return out, fmt.Errorf("电视未安装 TVLab TV 或启动失败: %s", out)
	}
	return out, nil
}

// InstallAPK 推送 APK 到电视并执行覆盖安装，安装后可选启动应用
func InstallAPK(ctx context.Context, addr string, ks *KeyStore, apkBytes []byte, launch bool) (string, error) {
	if len(apkBytes) < 4 || !bytes.Equal(apkBytes[:2], []byte{'P', 'K'}) {
		return "", errors.New("上传的文件不是有效的 APK 安装包")
	}
	c, err := Dial(ctx, addr, ks)
	if err != nil {
		return "", err
	}
	defer c.Close()

	const remotePath = "/data/local/tmp/tvlab-update.apk"
	if err := c.PushFile(remotePath, apkBytes); err != nil {
		return "", fmt.Errorf("上传 APK 到电视失败: %w", err)
	}
	out, err := c.Shell("pm install -r " + remotePath + "; rc=$?; rm -f " + remotePath + "; exit $rc")
	if err != nil {
		return out, fmt.Errorf("执行安装命令失败: %w", err)
	}
	if !strings.Contains(out, "Success") {
		return out, fmt.Errorf("电视安装 APK 失败: %s", out)
	}
	if launch {
		_, _ = c.Shell("am start -n com.tvlab.tv/.MainActivity")
	}
	return out, nil
}

// LaunchTvplayer 远程唤醒电视上的 TVLab TV（可选触发立即刷新）
func LaunchTvplayer(ctx context.Context, addr string, ks *KeyStore, refreshNow bool) (string, error) {
	c, err := Dial(ctx, addr, ks)
	if err != nil {
		return "", err
	}
	defer c.Close()

	cmd := "am start -n com.tvlab.tv/.MainActivity"
	if refreshNow {
		cmd += " --ez refresh_now true"
	}
	out, err := c.Shell(cmd)
	if err != nil {
		return out, err
	}
	if strings.Contains(out, "Error") || strings.Contains(out, "Exception") {
		return out, fmt.Errorf("启动 TVLab TV 失败: %s", out)
	}
	return out, nil
}
