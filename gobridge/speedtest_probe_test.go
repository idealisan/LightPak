package gobridge

import (
    "encoding/json"
    "fmt"
    "testing"
)

func TestProbeJSONDecode(t *testing.T) {
    // Simulate the JSON Kotlin sends (ServerConfig with all fields).
    raw := `{"id":"abc","protocol":"vmess","address":"p.xiaolong.world","port":"443","secret":"x","network":"ws","path":"/vhofd6bs5x4ryi28","security":"tls","fingerprint":"chrome","allowInsecure":false}`
    var s serverConfig
    err := json.Unmarshal([]byte(raw), &s)
    fmt.Printf("DECODE err=%v address=%q port=%q proto=%q\n", err, s.Address, s.Port, s.Protocol)
}
