package main

import (
	"context"
	"crypto/sha256"
	"encoding/csv"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"os"
	"path/filepath"
	"strconv"
	"strings"
	"sync"
	"time"

	"github.com/c7c9d5/pc-companion/internal/adb"
	"github.com/c7c9d5/pc-companion/internal/db"
	"github.com/c7c9d5/pc-companion/internal/dropzone"
	"github.com/c7c9d5/pc-companion/internal/mdns"
	"github.com/c7c9d5/pc-companion/internal/protocol"
	"github.com/c7c9d5/pc-companion/internal/security"
	"github.com/c7c9d5/pc-companion/internal/server"
	"github.com/c7c9d5/pc-companion/internal/tray"
	"github.com/c7c9d5/pc-companion/internal/winio"
	wailsRuntime "github.com/wailsapp/wails/v2/pkg/runtime"
)

// HubSettings holds user-configurable archive, sorting, drop zone, and transport settings.
type HubSettings struct {
	HubName           string `json:"hubName"`
	ArchiveRoot       string `json:"archiveRoot"`
	SortingTemplate   string `json:"sortingTemplate"`
	DropFolder        string `json:"dropFolder"`
	RelocateSentDrops bool   `json:"relocateSentDrops"`
	HTTPSPort         int    `json:"httpsPort"`
	USBPort           int    `json:"usbPort"`
	ZstdLevel         int    `json:"zstdLevel"`
	AutoStartTray     bool   `json:"autoStartTray"`
}

// HubStatus summarizes live server, network, mDNS, and ADB USB watcher state.
type HubStatus struct {
	HubID           string     `json:"hubId"`
	HubName         string     `json:"hubName"`
	Version         string     `json:"version"`
	Running         bool       `json:"running"`
	LanIP           string     `json:"lanIp"`
	HTTPSPort       int        `json:"httpsPort"`
	USBPort         int        `json:"usbPort"`
	TLSFingerprint  string     `json:"tlsFingerprint"`
	MDNSActive      bool       `json:"mdnsActive"`
	ADB             adb.Status `json:"adb"`
	PairedCount     int        `json:"pairedCount"`
	ActiveTransfers int        `json:"activeTransfers"`
}

// AnalyticsSummary combines verified transfer totals with monthly media breakdowns.
type AnalyticsSummary struct {
	TotalTransfers   int64                 `json:"totalTransfers"`
	TotalRawBytes    int64                 `json:"totalRawBytes"`
	TotalWireBytes   int64                 `json:"totalWireBytes"`
	ZstdSavedBytes   int64                 `json:"zstdSavedBytes"`
	ZstdSavingsRatio float64               `json:"zstdSavingsRatio"`
	FailoverCount    int64                 `json:"failoverCount"`
	DeliveredDrops   int64                 `json:"deliveredDrops"`
	Monthly          []db.MonthlyBreakdown `json:"monthly"`
}

// ExportResult describes an exported CSV or JSON report written to disk.
type ExportResult struct {
	Format   string `json:"format"`
	FilePath string `json:"filePath"`
	RowCount int    `json:"rowCount"`
}

// BitRotReport is a V2-ready integrity verification report over checksum_manifest.
type BitRotReport struct {
	CheckedFiles   int    `json:"checkedFiles"`
	VerifiedFiles  int    `json:"verifiedFiles"`
	Mismatched     int    `json:"mismatched"`
	MissingFiles   int    `json:"missingFiles"`
	CompletedAtMs  int64  `json:"completedAtMs"`
	StatusMessage  string `json:"statusMessage"`
}

// WebhookTestResult is a V2-ready test response for automation webhooks.
type WebhookTestResult struct {
	WebhookID string `json:"webhookId"`
	Success   bool   `json:"success"`
	Message   string `json:"message"`
}

type wailsEmitter struct {
	mu       sync.RWMutex
	ctx      context.Context
	headless bool
}

func (e *wailsEmitter) setContext(ctx context.Context) {
	e.mu.Lock()
	e.ctx = ctx
	e.mu.Unlock()
}

func (e *wailsEmitter) Emit(eventName string, payload any) {
	e.mu.RLock()
	ctx := e.ctx
	headless := e.headless
	e.mu.RUnlock()
	if headless || ctx == nil {
		return
	}
	wailsRuntime.EventsEmit(ctx, eventName, payload)
}

// App is the Wails v2 bound backend controller for c7c9d5 Companion Sync Hub.
type App struct {
	mu       sync.RWMutex
	ctx      context.Context
	headless bool
	dataDir  string
	hubID    string
	settings HubSettings

	store    *db.Store
	sec      *security.Manager
	srv      *server.Server
	adbMgr   *adb.Manager
	dropMgr  *dropzone.Watcher
	mdnsAdv  *mdns.Advertiser
	trayMgr  *tray.Manager
	emitter  *wailsEmitter
}

// NewApp constructs the PC Companion Hub backend. Pass headless=true in tests.
func NewApp(dataDir string, headless bool) (*App, error) {
	if dataDir == "" {
		base, err := os.UserConfigDir()
		if err != nil {
			base = os.TempDir()
		}
		dataDir = filepath.Join(base, "c7c9d5")
	}
	if err := os.MkdirAll(dataDir, 0o755); err != nil {
		return nil, fmt.Errorf("create data dir: %w", err)
	}

	store, err := db.Open(filepath.Join(dataDir, "hub.sqlite"))
	if err != nil {
		return nil, err
	}

	sec, err := security.NewManager(filepath.Join(dataDir, "certs"))
	if err != nil {
		_ = store.Close()
		return nil, err
	}

	a := &App{
		headless: headless,
		dataDir:  dataDir,
		store:    store,
		sec:      sec,
		emitter:  &wailsEmitter{headless: headless},
	}

	a.hubID = a.loadOrCreateHubID()
	a.settings = a.loadSettings()

	srv, err := server.New(server.Config{
		HubID:             a.hubID,
		HubName:           a.settings.HubName,
		ListenAddr:        fmt.Sprintf(":%d", a.settings.HTTPSPort),
		ArchiveRoot:       a.settings.ArchiveRoot,
		StagingDir:        filepath.Join(a.dataDir, "staging"),
		DropFolder:        a.settings.DropFolder,
		RelocateSentDrops: a.settings.RelocateSentDrops,
		ZstdLevel:         a.settings.ZstdLevel,
	}, store, sec, a.emitter)
	if err != nil {
		_ = store.Close()
		return nil, err
	}
	a.srv = srv

	dropMgr, err := dropzone.NewWatcher(a.settings.DropFolder, store, func(item db.DropItem) {
		a.emitter.Emit("drop:updated", server.DropUpdatedEvent{
			DropID:      item.DropID,
			DeviceID:    item.TargetDevID,
			Filename:    item.Filename,
			SizeBytes:   item.SizeBytes,
			Status:      item.Status,
			UpdatedAtMs: item.UpdatedAtMs,
		})
	})
	if err != nil {
		_ = store.Close()
		return nil, err
	}
	a.dropMgr = dropMgr

	a.adbMgr = adb.NewManager(a.settings.USBPort, func(serial string, usbPort int, signal string) {
		a.emitter.Emit("device:status", server.DeviceStatusEvent{
			DeviceID:   serial,
			DeviceName: "USB Device (" + serial + ")",
			Connected:  true,
			Transport:  protocol.TransportUSBADB,
			ADBSerial:  serial,
			LastSeenMs: time.Now().UnixMilli(),
		})
		a.emitter.Emit("transport:failover", server.FailoverEvent{
			DeviceID:      serial,
			FromTransport: protocol.TransportWiFi,
			ToTransport:   protocol.TransportUSBADB,
			USBPort:       usbPort,
			TimestampMs:   time.Now().UnixMilli(),
		})
	})

	a.mdnsAdv = mdns.NewAdvertiser(mdns.Config{
		HubID:       a.hubID,
		HubName:     a.settings.HubName,
		Version:     protocol.AppVersion,
		Fingerprint: sec.Fingerprint(),
		Port:        a.settings.HTTPSPort,
		IP:          security.PrimaryLANIP(),
	})

	a.trayMgr = tray.New(headless, tray.Callbacks{
		OnShowWindow: func() {
			if a.ctx != nil && !a.headless {
				wailsRuntime.WindowShow(a.ctx)
			}
		},
		OnQuit: func() {
			if a.ctx != nil && !a.headless {
				wailsRuntime.Quit(a.ctx)
			}
		},
	})

	return a, nil
}

func (a *App) startup(ctx context.Context) {
	a.ctx = ctx
	a.emitter.setContext(ctx)
	a.trayMgr.Start()
	_, _ = a.StartServer()
}

func (a *App) shutdown(ctx context.Context) {
	_, _ = a.StopServer()
	a.trayMgr.Stop()
	_ = a.store.Close()
}

func (a *App) loadOrCreateHubID() string {
	if existing, ok, err := a.store.GetSetting("hub_id"); err == nil && ok && existing != "" {
		return existing
	}
	id, err := security.RandomHex(8)
	if err != nil {
		id = "c7c9d5hub01"
	} else {
		id = "hub_" + id
	}
	_ = a.store.SetSetting("hub_id", id)
	return id
}

func (a *App) loadSettings() HubSettings {
	homeDir, _ := os.UserHomeDir()
	if homeDir == "" {
		homeDir = a.dataDir
	}
	hostname, _ := os.Hostname()
	if hostname == "" {
		hostname = "Windows PC"
	}

	defaults := HubSettings{
		HubName:           "c7c9d5 Hub (" + hostname + ")",
		ArchiveRoot:       filepath.Join(homeDir, "Pictures", "c7c9d5_Archive"),
		SortingTemplate:   "Device/YYYY/MM",
		DropFolder:        filepath.Join(homeDir, "Desktop", "Send_To_Phone"),
		RelocateSentDrops: true,
		HTTPSPort:         protocol.DefaultHTTPSPort,
		USBPort:           protocol.DefaultUSBPort,
		ZstdLevel:         3,
		AutoStartTray:     true,
	}

	if raw, ok, err := a.store.GetSetting("hub_settings"); err == nil && ok && raw != "" {
		var saved HubSettings
		if json.Unmarshal([]byte(raw), &saved) == nil {
			if saved.HubName != "" {
				defaults.HubName = saved.HubName
			}
			if saved.ArchiveRoot != "" {
				defaults.ArchiveRoot = saved.ArchiveRoot
			}
			if saved.SortingTemplate != "" {
				defaults.SortingTemplate = saved.SortingTemplate
			}
			if saved.DropFolder != "" {
				defaults.DropFolder = saved.DropFolder
			}
			if saved.HTTPSPort > 0 {
				defaults.HTTPSPort = saved.HTTPSPort
			}
			if saved.USBPort > 0 {
				defaults.USBPort = saved.USBPort
			}
			if saved.ZstdLevel > 0 {
				defaults.ZstdLevel = saved.ZstdLevel
			}
			defaults.RelocateSentDrops = saved.RelocateSentDrops
			defaults.AutoStartTray = saved.AutoStartTray
		}
	}
	return defaults
}

// --- Exported Wails v2 Methods (bound to window.go.main.App.*) ---

// GetHubStatus returns live server, network, mDNS, ADB, and transfer status.
func (a *App) GetHubStatus() (HubStatus, error) {
	a.mu.RLock()
	settings := a.settings
	hubID := a.hubID
	a.mu.RUnlock()

	devices, _ := a.store.ListPairedDevices()
	activeCount := 0
	if sessions, err := a.store.ListActiveSessions(); err == nil {
		activeCount = len(sessions)
	}
	pairedCount := 0
	for _, d := range devices {
		if !d.Revoked {
			pairedCount++
		}
	}

	return HubStatus{
		HubID:           hubID,
		HubName:         settings.HubName,
		Version:         protocol.AppVersion,
		Running:         a.srv.IsRunning(),
		LanIP:           security.PrimaryLANIP(),
		HTTPSPort:       settings.HTTPSPort,
		USBPort:         settings.USBPort,
		TLSFingerprint:  a.sec.Fingerprint(),
		MDNSActive:      a.mdnsAdv.IsRunning(),
		ADB:             a.adbMgr.Status(),
		PairedCount:     pairedCount,
		ActiveTransfers: activeCount,
	}, nil
}

// StartServer starts the HTTPS sync server, mDNS advertiser, ADB watcher, and Drop Zone watcher.
func (a *App) StartServer() (HubStatus, error) {
	if err := a.srv.Start(); err != nil {
		return HubStatus{}, err
	}
	bgCtx := a.ctx
	if bgCtx == nil {
		bgCtx = context.Background()
	}
	_ = a.mdnsAdv.Start(bgCtx)
	a.adbMgr.Start(bgCtx)
	_ = a.dropMgr.Start(bgCtx)
	a.trayMgr.SetTooltip("c7c9d5 Companion Sync Hub — Listening on :" + strconv.Itoa(a.settings.HTTPSPort))
	return a.GetHubStatus()
}

// StopServer gracefully stops the HTTPS server, mDNS advertiser, ADB watcher, and Drop Zone watcher.
func (a *App) StopServer() (HubStatus, error) {
	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()

	_ = a.dropMgr.Stop()
	a.adbMgr.Stop()
	a.mdnsAdv.Stop()
	if err := a.srv.Stop(ctx); err != nil {
		return HubStatus{}, err
	}
	a.trayMgr.SetTooltip("c7c9d5 Companion Sync Hub — Paused")
	return a.GetHubStatus()
}

// GetPairingQRData issues a fresh short-lived nonce and returns the c7c9d5://pair URI + base64 PNG QR.
func (a *App) GetPairingQRData() (security.PairingPayload, error) {
	a.mu.RLock()
	settings := a.settings
	hubID := a.hubID
	a.mu.RUnlock()

	return a.sec.BuildPairingPayload(security.PrimaryLANIP(), settings.HTTPSPort, hubID, settings.HubName)
}

// ListPairedDevices returns all paired Android devices.
func (a *App) ListPairedDevices() ([]db.PairedDevice, error) {
	return a.store.ListPairedDevices()
}

// RevokePairedDevice revokes a paired device's Bearer token immediately.
func (a *App) RevokePairedDevice(deviceID string) error {
	if strings.TrimSpace(deviceID) == "" {
		return errors.New("deviceId is required")
	}
	if err := a.store.RevokePairedDevice(deviceID); err != nil {
		return err
	}
	a.emitter.Emit("device:status", server.DeviceStatusEvent{
		DeviceID:   deviceID,
		Connected:  false,
		LastSeenMs: time.Now().UnixMilli(),
	})
	return nil
}

// QueueDropFiles queues one or more PC files for Quick Drop delivery to a paired phone (or "*" for any).
func (a *App) QueueDropFiles(deviceID string, filePaths []string) ([]db.DropItem, error) {
	if len(filePaths) == 0 {
		return nil, errors.New("at least one file path is required")
	}
	queued := make([]db.DropItem, 0, len(filePaths))
	for _, p := range filePaths {
		item, err := a.dropMgr.QueueFile(deviceID, p)
		if err != nil {
			return queued, err
		}
		queued = append(queued, item)
	}
	return queued, nil
}

// ListDrops returns queued, sending, and delivered PC -> Phone drop items.
func (a *App) ListDrops(deviceID string) ([]db.DropItem, error) {
	return a.store.ListDrops(deviceID)
}

// GetSettings returns the current Hub archive, drop zone, and transport settings.
func (a *App) GetSettings() (HubSettings, error) {
	a.mu.RLock()
	defer a.mu.RUnlock()
	return a.settings, nil
}

// UpdateSettings persists and applies updated Hub settings.
func (a *App) UpdateSettings(settings HubSettings) (HubSettings, error) {
	if settings.HTTPSPort <= 0 || settings.HTTPSPort > 65535 {
		settings.HTTPSPort = protocol.DefaultHTTPSPort
	}
	if settings.USBPort <= 0 || settings.USBPort > 65535 {
		settings.USBPort = protocol.DefaultUSBPort
	}
	if settings.ZstdLevel < 1 || settings.ZstdLevel > 19 {
		settings.ZstdLevel = 3
	}
	if strings.TrimSpace(settings.ArchiveRoot) == "" {
		return HubSettings{}, errors.New("archiveRoot is required")
	}

	raw, err := json.Marshal(settings)
	if err != nil {
		return HubSettings{}, err
	}
	if err := a.store.SetSetting("hub_settings", string(raw)); err != nil {
		return HubSettings{}, err
	}

	a.mu.Lock()
	a.settings = settings
	a.mu.Unlock()

	if err := a.srv.UpdateConfig(server.Config{
		HubName:           settings.HubName,
		ArchiveRoot:       settings.ArchiveRoot,
		DropFolder:        settings.DropFolder,
		RelocateSentDrops: settings.RelocateSentDrops,
		ZstdLevel:         settings.ZstdLevel,
	}); err != nil {
		return HubSettings{}, err
	}

	return settings, nil
}

// ProvisionFirewallRule adds or updates the Windows Firewall inbound TCP rule for the Hub HTTPS port.
func (a *App) ProvisionFirewallRule() (winio.FirewallResult, error) {
	a.mu.RLock()
	port := a.settings.HTTPSPort
	a.mu.RUnlock()
	return winio.ProvisionFirewallRule(port)
}

// GetAuditLogs returns the most recent verified transfer and drop audit logs.
func (a *App) GetAuditLogs(limit int) ([]db.AuditLog, error) {
	return a.store.ListAuditLogs(limit)
}

// GetAnalyticsSummary returns verified transfer totals, Zstd wire savings, failovers, and monthly breakdown.
func (a *App) GetAnalyticsSummary() (AnalyticsSummary, error) {
	summary, err := a.store.GetAuditSummary()
	if err != nil {
		return AnalyticsSummary{}, err
	}
	logs, err := a.store.ListAuditLogs(1000)
	if err != nil {
		return AnalyticsSummary{}, err
	}

	monthlyMap := make(map[string]*db.MonthlyBreakdown)
	for _, l := range logs {
		if l.Status != "VERIFIED" && l.Status != "DELIVERED" {
			continue
		}
		month := time.UnixMilli(l.CreatedAtMs).Format("2006-01")
		mb, ok := monthlyMap[month]
		if !ok {
			mb = &db.MonthlyBreakdown{Month: month}
			monthlyMap[month] = mb
		}
		ext := strings.ToLower(filepath.Ext(l.RelativePath))
		switch ext {
		case ".jpg", ".jpeg", ".png", ".heic", ".webp", ".dng", ".raw", ".cr2", ".nef", ".arw", ".tiff":
			mb.PhotoCount++
		case ".mp4", ".mov", ".mkv", ".avi", ".webm":
			mb.VideoCount++
		default:
			mb.OtherCount++
		}
		mb.TotalBytes += l.RawBytes
		mb.WireBytes += l.WireBytes
	}

	monthly := make([]db.MonthlyBreakdown, 0, len(monthlyMap))
	for _, mb := range monthlyMap {
		monthly = append(monthly, *mb)
	}

	return AnalyticsSummary{
		TotalTransfers:   summary.TotalTransfers,
		TotalRawBytes:    summary.TotalRawBytes,
		TotalWireBytes:   summary.TotalWireBytes,
		ZstdSavedBytes:   summary.ZstdSavedBytes,
		ZstdSavingsRatio: summary.ZstdSavingsRatio,
		FailoverCount:    summary.FailoverCount,
		DeliveredDrops:   summary.DeliveredDrops,
		Monthly:          monthly,
	}, nil
}

// ExportLogs writes verified audit logs to a timestamped CSV or JSON report inside the data directory.
func (a *App) ExportLogs(format string) (ExportResult, error) {
	format = strings.ToLower(strings.TrimSpace(format))
	if format != "csv" && format != "json" {
		return ExportResult{}, errors.New("format must be 'csv' or 'json'")
	}

	logs, err := a.store.ListAuditLogs(1000)
	if err != nil {
		return ExportResult{}, err
	}

	exportDir := filepath.Join(a.dataDir, "exports")
	if err := os.MkdirAll(exportDir, 0o755); err != nil {
		return ExportResult{}, err
	}

	filename := fmt.Sprintf("c7c9d5-audit-%s.%s", time.Now().Format("20060102-150405"), format)
	outPath := filepath.Join(exportDir, filename)

	if format == "json" {
		data, err := json.MarshalIndent(logs, "", "  ")
		if err != nil {
			return ExportResult{}, err
		}
		if err := os.WriteFile(outPath, data, 0o644); err != nil {
			return ExportResult{}, err
		}
		return ExportResult{Format: "json", FilePath: outPath, RowCount: len(logs)}, nil
	}

	f, err := os.Create(outPath)
	if err != nil {
		return ExportResult{}, err
	}
	defer f.Close()

	w := csv.NewWriter(f)
	_ = w.Write([]string{"id", "sessionId", "deviceId", "direction", "relativePath", "transport", "failoverCount", "rawBytes", "wireBytes", "compression", "sha256", "status", "createdAtMs"})
	for _, l := range logs {
		_ = w.Write([]string{
			strconv.FormatInt(l.ID, 10),
			l.SessionID,
			l.DeviceID,
			l.Direction,
			l.RelativePath,
			l.Transport,
			strconv.FormatInt(l.FailoverCount, 10),
			strconv.FormatInt(l.RawBytes, 10),
			strconv.FormatInt(l.WireBytes, 10),
			l.Compression,
			l.SHA256,
			l.Status,
			strconv.FormatInt(l.CreatedAtMs, 10),
		})
	}
	w.Flush()
	if err := w.Error(); err != nil {
		return ExportResult{}, err
	}
	return ExportResult{Format: "csv", FilePath: outPath, RowCount: len(logs)}, nil
}

// GetCapabilities returns the Hub's Milestone V1 and V2-ready capability flags.
func (a *App) GetCapabilities() protocol.Capabilities {
	return protocol.DefaultCapabilities()
}

// RunBitRotCheck verifies stored SHA-256 checksums in checksum_manifest (V2-ready verifier).
func (a *App) RunBitRotCheck(deviceID string) (BitRotReport, error) {
	entries, err := a.store.ListChecksumManifest(deviceID)
	if err != nil {
		return BitRotReport{}, err
	}

	report := BitRotReport{
		CheckedFiles:  len(entries),
		CompletedAtMs: time.Now().UnixMilli(),
	}
	for _, e := range entries {
		f, err := os.Open(e.ResolvedPath)
		if err != nil {
			report.MissingFiles++
			continue
		}
		h := sha256.New()
		_, copyErr := io.Copy(h, f)
		_ = f.Close()
		if copyErr != nil {
			report.Mismatched++
			continue
		}
		if hex.EncodeToString(h.Sum(nil)) == e.SHA256 {
			report.VerifiedFiles++
		} else {
			report.Mismatched++
		}
	}
	report.StatusMessage = fmt.Sprintf("Verified %d/%d archived files", report.VerifiedFiles, report.CheckedFiles)
	return report, nil
}

// ListWebhooks returns V2-ready automation webhook targets (Immich, PhotoPrism, Jellyfin, Plex).
func (a *App) ListWebhooks() ([]db.WebhookConfig, error) {
	return a.store.ListWebhooks()
}

// SaveWebhook persists a V2-ready automation webhook configuration.
func (a *App) SaveWebhook(cfg db.WebhookConfig) (db.WebhookConfig, error) {
	if strings.TrimSpace(cfg.ID) == "" {
		id, err := security.RandomHex(8)
		if err != nil {
			return db.WebhookConfig{}, err
		}
		cfg.ID = "wh_" + id
	}
	if err := a.store.UpsertWebhook(cfg); err != nil {
		return db.WebhookConfig{}, err
	}
	return cfg, nil
}

// TestWebhook validates a V2-ready webhook target configuration.
func (a *App) TestWebhook(webhookID string) (WebhookTestResult, error) {
	hooks, err := a.store.ListWebhooks()
	if err != nil {
		return WebhookTestResult{}, err
	}
	for _, h := range hooks {
		if h.ID == webhookID {
			return WebhookTestResult{
				WebhookID: h.ID,
				Success:   strings.HasPrefix(h.EndpointURL, "http://") || strings.HasPrefix(h.EndpointURL, "https://"),
				Message:   "V2 webhook dispatch dry-run validated for " + h.TargetType,
			}, nil
		}
	}
	return WebhookTestResult{WebhookID: webhookID, Success: false, Message: "webhook not found"}, nil
}
