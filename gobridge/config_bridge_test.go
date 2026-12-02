package gobridge

import (
	"encoding/json"
	"os"
	"strings"
	"testing"

	"github.com/xtls/xray-core/common/platform"
)

func TestBuildConfigAndroidTun(t *testing.T) {
	appJSON := `{
		"global": {
			"listenPort": "10808", "logLevel": "info", "routeCN": true,
			"tunEnabled": true, "proxyEnabled": true, "tunMtu": 1500
		},
		"servers": [{
			"id": "test", "protocol": "vless", "address": "example.com",
			"port": "443", "secret": "uuid", "network": "tcp", "security": "tls"
		}],
		"activeId": "test"
	}`

	got, err := BuildConfig(appJSON)
	if err != nil {
		t.Fatalf("BuildConfig: %v", err)
	}
	for _, want := range []string{
		`"protocol": "tun"`,
		`"metadataOnly": false`,
		`"routeOnly": false`,
		`"protocol": "vless"`,
		`"geoip:cn"`,
	} {
		if !strings.Contains(got, want) {
			t.Errorf("config missing %s:\n%s", want, got)
		}
	}
	// Android VpnService handles routing and excludes this app from the
	// tunnel, so xray must not touch netlink at all.
	for _, forbidden := range []string{"autoSystemRoutingTable", "autoOutboundsInterface"} {
		if strings.Contains(got, forbidden) {
			t.Errorf("Android config must not set %s:\n%s", forbidden, got)
		}
	}
}

func TestBuildConfigProxyOnly(t *testing.T) {
	appJSON := `{
		"global": {"listenPort": "10808", "proxyEnabled": true, "tunEnabled": false},
		"servers": [{
			"id": "test", "protocol": "vless", "address": "example.com",
			"port": "443", "secret": "uuid", "network": "tcp", "security": "tls"
		}],
		"activeId": "test"
	}`
	got, err := BuildConfig(appJSON)
	if err != nil {
		t.Fatalf("BuildConfig: %v", err)
	}
	// Port-proxy-only mode must still open the mixed inbound, but never the TUN.
	if !strings.Contains(got, `"protocol": "mixed"`) {
		t.Errorf("proxy-only config missing mixed inbound:\n%s", got)
	}
	if strings.Contains(got, `"protocol": "tun"`) {
		t.Errorf("proxy-only config must not contain a TUN inbound:\n%s", got)
	}
}

func TestBuildConfigUnknownProtocolReturnsError(t *testing.T) {
	appJSON := `{
		"global": {"listenPort": "10808"},
		"servers": [{"id": "test", "protocol": "bogus", "address": "example.com", "port": "443"}],
		"activeId": "test"
	}`
	_, err := BuildConfig(appJSON)
	if err == nil || !strings.Contains(err.Error(), "不支持的协议") {
		t.Fatalf("BuildConfig with unknown protocol: got %v, want unsupported-protocol error", err)
	}
}

func TestFetchSubscriptionRejectsUnsafeURLs(t *testing.T) {
	for _, raw := range []string{
		"http://example.com/sub",
		"https://127.0.0.1/sub",
		"https://localhost/sub",
		"https://10.0.0.1/sub",
		"https://[::1]/sub",
		"https://169.254.169.254/sub",
	} {
		if _, err := FetchSubscription(raw, "测试"); err == nil {
			t.Errorf("FetchSubscription(%q) succeeded, want rejection", raw)
		}
	}
}

func TestImportedServersHaveUniqueIDs(t *testing.T) {
	body := "vless://uuid-one@example.com:443?security=tls#One\n" +
		"vless://uuid-two@example.com:443?security=tls#Two\n"
	out, err := ParseSubscription(body)
	if err != nil {
		t.Fatalf("ParseSubscription: %v", err)
	}
	var servers []serverConfig
	if err := json.Unmarshal([]byte(out), &servers); err != nil {
		t.Fatalf("unmarshal: %v", err)
	}
	if len(servers) != 2 {
		t.Fatalf("got %d servers, want 2", len(servers))
	}
	if servers[0].ID == "" || servers[1].ID == "" || servers[0].ID == servers[1].ID {
		t.Fatalf("imported ids must be non-empty and unique: %q, %q", servers[0].ID, servers[1].ID)
	}

	one, err := ParseShareLink("vless://uuid-three@example.com:443?security=tls#Three")
	if err != nil {
		t.Fatalf("ParseShareLink: %v", err)
	}
	var single serverConfig
	if err := json.Unmarshal([]byte(one), &single); err != nil {
		t.Fatalf("unmarshal: %v", err)
	}
	if single.ID == "" {
		t.Fatal("ParseShareLink returned an empty id")
	}
}

func TestStartWithAppConfigFailureClearsTunFd(t *testing.T) {
	t.Setenv(platform.TunFdKey, "42")
	e := NewEngine()
	if err := e.StartWithAppConfig("not json", 42); err == nil {
		t.Fatal("StartWithAppConfig with invalid config: want error")
	}
	if got := os.Getenv(platform.TunFdKey); got != "" {
		t.Fatalf("stale TUN fd left in environment: %q", got)
	}
}
