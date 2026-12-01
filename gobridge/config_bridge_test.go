package gobridge

import (
	"strings"
	"testing"
)

func TestBuildConfigAndroidTun(t *testing.T) {
	SetPhysicalInterface("wlan0")
	defer SetPhysicalInterface("")

	appJSON := `{
		"global": {
			"listenPort": "10808", "logLevel": "info", "routeCN": true,
			"tunEnabled": true, "tunMtu": 1500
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
		`"autoOutboundsInterface": "wlan0"`,
		`"metadataOnly": false`,
		`"routeOnly": false`,
		`"protocol": "vless"`,
		`"geoip:cn"`,
	} {
		if !strings.Contains(got, want) {
			t.Errorf("config missing %s:\n%s", want, got)
		}
	}
	if strings.Contains(got, "autoSystemRoutingTable") {
		t.Error("Android config must not set autoSystemRoutingTable")
	}
}
