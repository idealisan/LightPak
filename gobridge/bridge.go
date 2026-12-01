// Package gobridge embeds xray-core as a native library for the Android app.
// It is consumed by gomobile bind, which generates the AAR used by Kotlin.
//
// The design mirrors sun-ray's in-process core: the app and the proxy core
// live in one process and talk through function calls. On Android the TUN
// interface is owned by VpnService and handed over as a file descriptor;
// xray-core's proxy/tun Android implementation picks it up from the
// "xray.tun.fd" environment variable.
package gobridge

import (
	"bytes"
	"errors"
	"fmt"
	"os"
	"strconv"
	"strings"
	"sync"

	"github.com/xtls/xray-core/common/log"
	"github.com/xtls/xray-core/common/platform"
	"github.com/xtls/xray-core/core"
	"github.com/xtls/xray-core/features/stats"
	"github.com/xtls/xray-core/infra/conf/serial"
	_ "github.com/xtls/xray-core/main/distro/all" // register every protocol
)

// LogSink receives xray log lines on the Go side. Kotlin implements it and
// hops to the UI thread before updating state.
type LogSink interface {
	OnLog(line string)
}

type logHandler struct {
	sink LogSink
}

func (h logHandler) Handle(msg log.Message) {
	if h.sink != nil {
		h.sink.OnLog(msg.String())
	}
}

// Engine owns the in-process xray instance.
type Engine struct {
	mu   sync.Mutex
	inst *core.Instance
	sink LogSink
}

// NewEngine creates an idle engine.
func NewEngine() *Engine {
	return &Engine{}
}

// SetTunFd hands the Android VpnService TUN file descriptor to xray-core.
// It must be called before Start. xray-core duplicates the descriptor, so
// Kotlin may close its ParcelFileDescriptor right after a successful start.
func (e *Engine) SetTunFd(fd int64) error {
	if fd < 3 {
		return errors.New("invalid TUN file descriptor")
	}
	if err := os.Setenv(platform.TunFdKey, strconv.FormatInt(fd, 10)); err != nil {
		return fmt.Errorf("set TUN fd: %w", err)
	}
	return nil
}

// SetLogSink installs the callback that receives xray log lines.
func (e *Engine) SetLogSink(sink LogSink) {
	e.mu.Lock()
	e.sink = sink
	e.mu.Unlock()
	log.RegisterHandler(logHandler{sink: sink})
}

// Start builds and starts an xray instance from a complete xray JSON config.
func (e *Engine) Start(configJSON string) (err error) {
	e.mu.Lock()
	if e.inst != nil {
		e.mu.Unlock()
		return errors.New("engine already running")
	}
	e.mu.Unlock()

	// Some xray dependencies panic when they cannot create their TUN.
	// Turn that into an error instead of crashing the app.
	var inst *core.Instance
	defer func() {
		if r := recover(); r != nil {
			if inst != nil {
				_ = inst.Close()
			}
			err = fmt.Errorf("start core: %v", r)
		}
	}()

	pbConf, err := serial.DecodeJSONConfig(bytes.NewReader([]byte(configJSON)))
	if err != nil {
		return fmt.Errorf("decode config: %w", err)
	}
	coreConf, err := pbConf.Build()
	if err != nil {
		return fmt.Errorf("build config: %w", err)
	}
	inst, err = core.New(coreConf)
	if err != nil {
		return fmt.Errorf("create core: %w", err)
	}
	if err := inst.Start(); err != nil {
		_ = inst.Close()
		return fmt.Errorf("start core: %w", err)
	}

	// xray's app/log module registers its own handler while starting, which
	// replaces the sink installed by SetLogSink. Re-register ours afterwards
	// so kernel logs actually reach the app's log screen.
	if e.sink != nil {
		log.RegisterHandler(logHandler{sink: e.sink})
	}

	e.mu.Lock()
	e.inst = inst
	e.mu.Unlock()
	return nil
}

// Stop closes the instance. Like sun-ray, this is a function call, not a kill.
func (e *Engine) Stop() error {
	e.mu.Lock()
	inst := e.inst
	e.inst = nil
	e.mu.Unlock()
	if inst == nil {
		return nil
	}
	return inst.Close()
}

// Running reports whether an instance is active.
func (e *Engine) Running() bool {
	e.mu.Lock()
	defer e.mu.Unlock()
	return e.inst != nil
}

// Uplink returns bytes sent through proxy/direct outbounds.
func (e *Engine) Uplink() int64 {
	return e.counter("uplink")
}

// Downlink returns bytes received through proxy/direct outbounds.
func (e *Engine) Downlink() int64 {
	return e.counter("downlink")
}

func (e *Engine) counter(direction string) int64 {
	e.mu.Lock()
	inst := e.inst
	e.mu.Unlock()
	if inst == nil {
		return 0
	}
	m, ok := inst.GetFeature(stats.ManagerType()).(stats.Manager)
	if !ok {
		return 0
	}
	var total int64
	m.VisitCounters(func(name string, c stats.Counter) bool {
		// Same rule as sun-ray's internetTrafficCounter: count only the
		// outbounds that actually reach the internet, not loopback duplicates.
		if !strings.HasPrefix(name, "outbound>>>proxy>>>traffic>>>") &&
			!strings.HasPrefix(name, "outbound>>>direct>>>traffic>>>") {
			return true
		}
		if strings.HasSuffix(name, ">>>"+direction) {
			total += c.Value()
		}
		return true
	})
	return total
}
