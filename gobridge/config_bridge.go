package gobridge

// Bridges the app-level config (the Kotlin AppConfig JSON, compatible with
// sun-ray's sunray.json) to the xray-core JSON that sun-ray's buildJSON
// produces. Keeping that logic here means Kotlin never has to duplicate the
// protocol/routing rules.

import (
	"encoding/json"
	"errors"
	"fmt"
	"os"

	"github.com/xtls/xray-core/common/platform"
)

// appVersion is used in the User-Agent when fetching subscriptions.
const appVersion = "0.1.0"

// androidMode is always true in this library: the TUN is owned by Android's
// VpnService, not by a privileged desktop helper.
var androidMode = true

// BuildConfig turns an app config JSON into a complete xray-core config.
func BuildConfig(appConfigJSON string) (configJSON string, err error) {
	// This function is bound to JNI. A panic here would unwind through the
	// JNI boundary and kill the app, so convert it into an error.
	defer func() {
		if r := recover(); r != nil {
			configJSON = ""
			err = fmt.Errorf("构建配置: %v", r)
		}
	}()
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

// StartWithAppConfig is the one-call entry point used by Kotlin: it builds
// the xray config from the app config, installs the TUN fd and starts the
// core. Building first means a bad config never leaves a stale fd behind.
func (e *Engine) StartWithAppConfig(appConfigJSON string, tunFd int64) (err error) {
	defer func() {
		if r := recover(); r != nil {
			clearTunFd()
			err = fmt.Errorf("启动内核: %v", r)
		}
	}()
	configJSON, err := BuildConfig(appConfigJSON)
	if err != nil {
		clearTunFd()
		return err
	}
	if tunFd > 0 {
		if err := e.SetTunFd(tunFd); err != nil {
			clearTunFd()
			return err
		}
	} else {
		// Port-proxy-only mode: no TUN descriptor at all.
		clearTunFd()
	}
	if err := e.Start(configJSON); err != nil {
		clearTunFd()
		return err
	}
	// Instance.Start is synchronous and xray duplicates the descriptor while
	// starting its TUN handler, so the env variable is no longer needed.
	clearTunFd()
	return nil
}

// clearTunFd removes the descriptor exported for xray-core: a failed start
// must not leave the process environment pointing at a closed fd.
func clearTunFd() {
	_ = os.Unsetenv(platform.TunFdKey)
}
