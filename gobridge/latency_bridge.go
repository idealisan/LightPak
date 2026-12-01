package gobridge

// Simple TCP reachability test for a server endpoint. It is not a proxy
// speed test; it reports how long the TCP handshake takes.

import (
	"fmt"
	"net"
	"strconv"
	"time"
)

func TestServerLatency(address, port string) (int64, error) {
	if address == "" || port == "" {
		return 0, fmt.Errorf("服务器地址或端口为空")
	}
	if _, err := strconv.Atoi(port); err != nil {
		return 0, fmt.Errorf("端口无效: %q", port)
	}
	start := time.Now()
	conn, err := net.DialTimeout("tcp", net.JoinHostPort(address, port), 5*time.Second)
	if err != nil {
		return 0, err
	}
	defer conn.Close()
	return time.Since(start).Milliseconds(), nil
}
