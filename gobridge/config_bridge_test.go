package gobridge

import (
	"strings"
	"testing"
)

func TestBuildConfigAndroidTun(t *testing.T) {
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
