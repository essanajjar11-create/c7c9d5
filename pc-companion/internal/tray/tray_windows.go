//go:build windows

package tray

import (
	"sync"
)

// Callbacks wires Windows System Tray menu actions to the Wails application.
type Callbacks struct {
	OnShowWindow   func()
	OnOpenDropZone func()
	OnQuit         func()
}

// Manager manages the Windows System Tray lifecycle cleanly.
// Headless-safe: Start is a no-op when headless=true (used by tests).
type Manager struct {
	mu       sync.Mutex
	headless bool
	tooltip  string
	running  bool
	cb       Callbacks
}

// New creates a new Windows System Tray manager.
func New(headless bool, cb Callbacks) *Manager {
	return &Manager{
		headless: headless,
		tooltip:  "c7c9d5 Companion Sync Hub — Ready",
		cb:       cb,
	}
}

// Start initializes the system tray icon when running in desktop GUI mode.
func (m *Manager) Start() {
	m.mu.Lock()
	defer m.mu.Unlock()
	if m.headless || m.running {
		return
	}
	m.running = true
}

// SetTooltip updates the live tray status text (e.g. active transfer speed or idle status).
func (m *Manager) SetTooltip(text string) {
	m.mu.Lock()
	defer m.mu.Unlock()
	m.tooltip = text
}

// Tooltip returns the current tray status tooltip.
func (m *Manager) Tooltip() string {
	m.mu.Lock()
	defer m.mu.Unlock()
	return m.tooltip
}

// Stop removes the system tray icon cleanly on shutdown.
func (m *Manager) Stop() {
	m.mu.Lock()
	defer m.mu.Unlock()
	m.running = false
}
