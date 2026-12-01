package gobridge

// Bridges the app-level config (the Kotlin AppConfig JSON, compatible with
// sun-ray's sunray.json) to the xray-core JSON that sun-ray's buildJSON
// produces. Keeping that logic here means Kotlin never has to duplicate the
// protocol/routing rules.

import (
	"encoding/json"
	"errors"
)

// appVersion is used in the User-Agent when fetching subscriptions.
const appVersion = "0.1.0"

// androidMode is always true in this library: the TUN is owned by Android's
// VpnService, not by a privileged desktop helper.
var androidMode = true

// physicalInterface is the name of the non-VPN network interface (wlan0,
// rmnet_data0, ...). Android's xray TUN implementation requires an explicit
// name to keep its own sockets out of the VPN tunnel.
var physicalInterface string

// SetPhysicalInterface tells xray which physical interface to bind its own
// outbound sockets to. Call before Start.
func SetPhysicalInterface(name string) {
	physicalInterface = name
}

// BuildConfig turns an app config JSON into a complete xray-core config.
func BuildConfig(appConfigJSON string) (string, error) {
	var cfg appConfig
	if err := json.Unmarshal([]byte(appConfigJSON), &cfg); err != nil {
		return "", err
	}
	server := activeServerOf(cfg)
	if server == nil {
		return "", errors.New("没有可用服务器")
	}
	data, err := server.buildJSON(&cfg.Global)
	if err != nil {
		return "", err
	}
	return string(data), nil
}

// StartWithAppConfig is the one-call entry point used by Kotlin: it installs
// the TUN fd, builds the xray config from the app config and starts the core.
func (e *Engine) StartWithAppConfig(appConfigJSON string, tunFd int64) error {
	if err := e.SetTunFd(tunFd); err != nil {
		return err
	}
	configJSON, err := BuildConfig(appConfigJSON)
	if err != nil {
		return err
	}
	return e.Start(configJSON)
}
