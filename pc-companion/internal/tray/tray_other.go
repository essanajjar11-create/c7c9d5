//go:build !windows

package tray

import "sync"

// Callbacks wires System Tray menu actions to the Wails application.
type Callbacks struct {
	OnShowWindow   func()
	OnOpenDropZone func()
	OnQuit         func()
}

// Manager is a headless-safe no-op System Tray stub on non-Windows platforms.
type Manager struct {
	mu      sync.Mutex
	tooltip string
}

// New creates a new tray manager stub.
func New(headless bool, cb Callbacks) *Manager {
	return &Manager{
		tooltip: "c7c9d5 Companion Sync Hub — Ready",
	}
}

func (m *Manager) Start() {}

func (m *Manager) SetTooltip(text string) {
	m.mu.Lock()
	defer m.mu.Unlock()
	m.tooltip = text
}

func (m *Manager) Tooltip() string {
	m.mu.Lock()
	defer m.mu.Unlock()
	return m.tooltip
}

func (m *Manager) Stop() {}
