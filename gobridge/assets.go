package gobridge

// This file mirrors sun-ray's assets.go. The xray-core submodule carries a
// small patch that adds filesystem.AssetProvider; we register it here so the
// geo tables ship inside the library instead of as loose files on the device.

import (
	"bytes"
	"embed"
	"io"

	"github.com/xtls/xray-core/common/platform/filesystem"
)

//go:embed assets/geoip.dat assets/geosite.dat
var assetFS embed.FS

var assetData = map[string][]byte{
	"geoip.dat":   mustAsset("assets/geoip.dat"),
	"geosite.dat": mustAsset("assets/geosite.dat"),
}

func mustAsset(name string) []byte {
	data, err := assetFS.ReadFile(name)
	if err != nil {
		panic("embedded asset missing: " + err.Error())
	}
	return data
}

func init() {
	filesystem.AssetProvider = func(file string) (io.ReadCloser, int64, bool) {
		data, ok := assetData[file]
		if !ok {
			return nil, 0, false // fall through to the on-disk lookup
		}
		return io.NopCloser(bytes.NewReader(data)), int64(len(data)), true
	}
}
