package gobridge

// speedtest.go measures latency and download speed for a server through a
// temporary in-process xray instance bound to a random loopback SOCKS port,
// mirroring sun-ray/speedtest.go. The measurement never touches the port the
// user configured and never listens on anything but 127.0.0.1.

import (
	"bytes"
	"context"
	"encoding/json"
	"fmt"
	"io"
	"net"
	"net/http"
	"sort"
	"strconv"
	"sync"
	"sync/atomic"
	"time"

	"github.com/xtls/xray-core/common/log"
	"github.com/xtls/xray-core/core"
	"github.com/xtls/xray-core/infra/conf/serial"
	"golang.org/x/net/proxy"
)

const (
	speedLatencySamples = 3
	speedLatencyTimeout = 8 * time.Second
	speedLatencyTarget  = "cp.cloudflare.com:80"
	speedDuration       = 8 * time.Second
	speedParallel       = 3
	speedURL            = "https://speed.cloudflare.com/__down?bytes=52428800"
)

// speedResult is the JSON payload returned to Kotlin (gomobile exports at
// most one value plus an error, so multiple measurements are bundled).
type speedResult struct {
	LatencyMs int64   `json:"latencyMs"`
	SpeedBps  float64 `json:"speedBps"`
}

// TestServerThroughProxy measures one server through a temporary in-process
// core. serverJSON is the same JSON Kotlin uses for the config (fields mirror
// sunray.json). Returns a JSON object with latencyMs (median, milliseconds)
// and speedBps (average download, bytes per second).
func TestServerThroughProxy(serverJSON string) (string, error) {
	var s serverConfig
	if err := json.Unmarshal([]byte(serverJSON), &s); err != nil {
		return "", fmt.Errorf("decode server: %w", err)
	}
	if s.Address == "" || s.Port == "" {
		return "", fmt.Errorf("服务器地址或端口为空")
	}
	port, err := freeLoopbackPort()
	if err != nil {
		return "", err
	}
	// On Android the mixed inbound is opt-in (g.ProxyEnabled); without it
	// there is no SOCKS port to measure through. sun-ray's desktop build
	// always has it, which is why this bit must be set explicitly here.
	g := &globalConfig{ListenPort: tempPortString(port), LogLevel: "warning", ProxyEnabled: true}
	data, err := s.buildJSON(g)
	if err != nil {
		return "", err
	}

	inst, err := startTempInstance(data)
	if err != nil {
		return "", err
	}
	defer inst.Close()

	// The temporary core took over the log handler; restore a quiet one so
	// kernel logs do not pile up during the measurement.
	log.RegisterHandler(quietHandler{})

	socksAddr := fmt.Sprintf("127.0.0.1:%d", port)
	latency, err := measureProxyLatency(socksAddr)
	if err != nil {
		return "", err
	}
	bps, err := measureProxySpeed(socksAddr)
	if err != nil {
		out, _ := json.Marshal(speedResult{LatencyMs: latency.Milliseconds()})
		return string(out), err
	}
	out, err := json.Marshal(speedResult{LatencyMs: latency.Milliseconds(), SpeedBps: bps})
	return string(out), err
}

type quietHandler struct{}

func (quietHandler) Handle(log.Message) {}

// startTempInstance builds and starts an xray instance from JSON.
func startTempInstance(data []byte) (*core.Instance, error) {
	pbConf, err := serial.DecodeJSONConfig(bytes.NewReader(data))
	if err != nil {
		return nil, fmt.Errorf("decode config: %w", err)
	}
	coreConf, err := pbConf.Build()
	if err != nil {
		return nil, fmt.Errorf("build config: %w", err)
	}
	inst, err := core.New(coreConf)
	if err != nil {
		return nil, fmt.Errorf("create core: %w", err)
	}
	if err := inst.Start(); err != nil {
		_ = inst.Close()
		return nil, fmt.Errorf("start core: %w", err)
	}
	return inst, nil
}

func freeLoopbackPort() (int, error) {
	l, err := net.Listen("tcp", "127.0.0.1:0")
	if err != nil {
		return 0, err
	}
	defer l.Close()
	return l.Addr().(*net.TCPAddr).Port, nil
}

func tempPortString(port int) string { return strconv.Itoa(port) }

func proxyDialer(socksAddr string) (proxy.ContextDialer, error) {
	d, err := proxy.SOCKS5("tcp", socksAddr, nil, proxy.Direct)
	if err != nil {
		return nil, err
	}
	cd, ok := d.(proxy.ContextDialer)
	if !ok {
		return nil, fmt.Errorf("socks dialer is not context aware")
	}
	return cd, nil
}

// measureProxyLatency returns the median time until the first response byte,
// as seen through the proxy. Three samples; every protocol, including QUIC,
// can be measured this way.
func measureProxyLatency(socksAddr string) (time.Duration, error) {
	dialer, err := proxyDialer(socksAddr)
	if err != nil {
		return 0, err
	}
	var samples []time.Duration
	for i := 0; i < speedLatencySamples; i++ {
		ctx, cancel := context.WithTimeout(context.Background(), speedLatencyTimeout)
		start := time.Now()
		conn, err := dialer.DialContext(ctx, "tcp", speedLatencyTarget)
		if err != nil {
			cancel()
			return 0, err
		}
		_ = conn.SetDeadline(time.Now().Add(speedLatencyTimeout))
		_, werr := io.WriteString(conn, "GET /generate_204 HTTP/1.1\r\nHost: cp.cloudflare.com\r\nConnection: close\r\n\r\n")
		if werr != nil {
			_ = conn.Close()
			cancel()
			return 0, werr
		}
		var one [1]byte
		_, rerr := io.ReadFull(conn, one[:])
		_ = conn.Close()
		cancel()
		if rerr != nil {
			return 0, rerr
		}
		samples = append(samples, time.Since(start))
	}
	sort.Slice(samples, func(i, j int) bool { return samples[i] < samples[j] })
	return samples[len(samples)/2], nil
}

type byteCounter struct{ n atomic.Int64 }

func (c *byteCounter) Write(p []byte) (int, error) {
	c.n.Add(int64(len(p)))
	return len(p), nil
}

// measureProxySpeed downloads through the proxy for a fixed duration using
// parallel connections and returns average bytes per second.
func measureProxySpeed(socksAddr string) (float64, error) {
	dialer, err := proxyDialer(socksAddr)
	if err != nil {
		return 0, err
	}
	transport := &http.Transport{
		DialContext:         dialer.DialContext,
		DisableKeepAlives:   true,
		TLSHandshakeTimeout: 10 * time.Second,
	}
	client := &http.Client{Transport: transport}
	ctx, cancel := context.WithTimeout(context.Background(), speedDuration)
	defer cancel()

	var total byteCounter
	var wg sync.WaitGroup
	var failed atomic.Bool
	for i := 0; i < speedParallel; i++ {
		wg.Add(1)
		go func() {
			defer wg.Done()
			req, err := http.NewRequestWithContext(ctx, "GET", speedURL, nil)
			if err != nil {
				failed.Store(true)
				return
			}
			resp, err := client.Do(req)
			if err != nil {
				if ctx.Err() == nil {
					failed.Store(true)
				}
				return
			}
			defer resp.Body.Close()
			_, _ = io.Copy(&total, resp.Body)
		}()
	}
	wg.Wait()
	if total.n.Load() == 0 {
		if failed.Load() {
			return 0, fmt.Errorf("测速请求失败")
		}
		return 0, fmt.Errorf("没有收到数据")
	}
	return float64(total.n.Load()) / speedDuration.Seconds(), nil
}
