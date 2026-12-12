package adb

import (
	"context"
	"fmt"
	"io/fs"
	"os"
	"os/exec"
	"path/filepath"
	"runtime"
	"strings"
	"sync"
	"time"

	embedadb "github.com/c7c9d5/pc-companion/embed"
)

// USBUpgradeCallback is invoked when a newly connected ADB device has `adb reverse` bound.
type USBUpgradeCallback func(serial string, usbPort int, signal string)

// Status describes the current ADB watcher state.
type Status struct {
	Available        bool     `json:"available"`
	BinaryPath       string   `json:"binaryPath"`
	UsingEmbedded    bool     `json:"usingEmbedded"`
	ConnectedSerials []string `json:"connectedSerials"`
	ReversePort      int      `json:"reversePort"`
}

// Manager extracts optional embedded ADB binaries, watches USB-connected Android devices,
// binds `adb reverse tcp:<port> tcp:<port>`, and emits UPGRADE_USB signals.
type Manager struct {
	mu               sync.RWMutex
	adbPath          string
	usingEmbedded    bool
	port             int
	pollInterval     time.Duration
	onUpgrade        USBUpgradeCallback
	connectedSerials map[string]bool
	cancel           context.CancelFunc
}

// NewManager resolves the embedded or system ADB binary and prepares the watcher.
func NewManager(port int, onUpgrade USBUpgradeCallback) *Manager {
	if port <= 0 {
		port = 8443
	}
	m := &Manager{
		port:             port,
		pollInterval:     3 * time.Second,
		onUpgrade:        onUpgrade,
		connectedSerials: make(map[string]bool),
	}
	m.resolveBinary()
	return m
}

func (m *Manager) resolveBinary() {
	if extracted, ok := extractEmbeddedADB(); ok {
		m.adbPath = extracted
		m.usingEmbedded = true
		return
	}
	if sysPath, err := exec.LookPath("adb"); err == nil {
		m.adbPath = sysPath
		m.usingEmbedded = false
	}
}

// extractEmbeddedADB extracts adb.exe and companion DLLs into %LocalAppData%\c7c9d5\bin\
// when real binaries (non-empty) are present in embed/adb/.
func extractEmbeddedADB() (string, bool) {
	if runtime.GOOS != "windows" {
		return "", false
	}
	data, err := fs.ReadFile(embedadb.Binaries, "adb/adb.exe")
	if err != nil || len(data) < 1024 {
		return "", false
	}

	baseDir := os.Getenv("LocalAppData")
	if baseDir == "" {
		baseDir, err = os.UserCacheDir()
		if err != nil {
			return "", false
		}
	}
	binDir := filepath.Join(baseDir, "c7c9d5", "bin")
	if err := os.MkdirAll(binDir, 0o755); err != nil {
		return "", false
	}

	files := []string{"adb.exe", "AdbWinApi.dll", "AdbWinUsbApi.dll"}
	for _, name := range files {
		payload, rErr := fs.ReadFile(embedadb.Binaries, "adb/"+name)
		if rErr != nil || len(payload) == 0 {
			continue
		}
		target := filepath.Join(binDir, name)
		if info, statErr := os.Stat(target); statErr == nil && info.Size() == int64(len(payload)) {
			continue
		}
		if wErr := os.WriteFile(target, payload, 0o755); wErr != nil {
			return "", false
		}
	}

	adbExe := filepath.Join(binDir, "adb.exe")
	if _, err := os.Stat(adbExe); err != nil {
		return "", false
	}
	return adbExe, true
}

// Start begins polling for connected ADB devices and automatically sets up `adb reverse`.
func (m *Manager) Start(parent context.Context) {
	m.mu.Lock()
	if m.cancel != nil || m.adbPath == "" {
		m.mu.Unlock()
		return
	}
	ctx, cancel := context.WithCancel(parent)
	m.cancel = cancel
	m.mu.Unlock()

	go m.watchLoop(ctx)
}

// Stop terminates the ADB watcher goroutine.
func (m *Manager) Stop() {
	m.mu.Lock()
	cancel := m.cancel
	m.cancel = nil
	m.mu.Unlock()
	if cancel != nil {
		cancel()
	}
}

// Status returns the current ADB manager telemetry.
func (m *Manager) Status() Status {
	m.mu.RLock()
	defer m.mu.RUnlock()

	serials := make([]string, 0, len(m.connectedSerials))
	for s := range m.connectedSerials {
		serials = append(serials, s)
	}
	return Status{
		Available:        m.adbPath != "",
		BinaryPath:       m.adbPath,
		UsingEmbedded:    m.usingEmbedded,
		ConnectedSerials: serials,
		ReversePort:      m.port,
	}
}

func (m *Manager) watchLoop(ctx context.Context) {
	m.pollOnce(ctx)
	ticker := time.NewTicker(m.pollInterval)
	defer ticker.Stop()

	for {
		select {
		case <-ctx.Done():
			return
		case <-ticker.C:
			m.pollOnce(ctx)
		}
	}
}

func (m *Manager) pollOnce(ctx context.Context) {
	serials, err := m.listAuthorizedDevices(ctx)
	if err != nil {
		return
	}

	current := make(map[string]bool, len(serials))
	var newlyConnected []string

	m.mu.Lock()
	for _, s := range serials {
		current[s] = true
		if !m.connectedSerials[s] {
			newlyConnected = append(newlyConnected, s)
		}
	}
	m.connectedSerials = current
	port := m.port
	cb := m.onUpgrade
	m.mu.Unlock()

	for _, serial := range newlyConnected {
		if err := m.bindReverse(ctx, serial, port); err == nil && cb != nil {
			cb(serial, port, "UPGRADE_USB")
		}
	}
}

func (m *Manager) listAuthorizedDevices(ctx context.Context) ([]string, error) {
	cmdCtx, cancel := context.WithTimeout(ctx, 4*time.Second)
	defer cancel()

	out, err := exec.CommandContext(cmdCtx, m.adbPath, "devices").Output()
	if err != nil {
		return nil, err
	}
	return ParseADBDevicesOutput(string(out)), nil
}

func (m *Manager) bindReverse(ctx context.Context, serial string, port int) error {
	cmdCtx, cancel := context.WithTimeout(ctx, 5*time.Second)
	defer cancel()

	portSpec := fmt.Sprintf("tcp:%d", port)
	cmd := exec.CommandContext(cmdCtx, m.adbPath, "-s", serial, "reverse", portSpec, portSpec)
	return cmd.Run()
}

// ParseADBDevicesOutput parses `adb devices` stdout and returns serials in the `device` state.
func ParseADBDevicesOutput(output string) []string {
	var serials []string
	lines := strings.Split(output, "\n")
	for _, line := range lines {
		line = strings.TrimSpace(line)
		if line == "" || strings.HasPrefix(line, "List of devices") || strings.HasPrefix(line, "*") {
			continue
		}
		fields := strings.Fields(line)
		if len(fields) >= 2 && fields[1] == "device" {
			serials = append(serials, fields[0])
		}
	}
	return serials
}
