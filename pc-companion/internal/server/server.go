package server

import (
	"bytes"
	"context"
	"crypto/sha256"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net"
	"net/http"
	"os"
	"path/filepath"
	"strconv"
	"strings"
	"sync"
	"time"

	"github.com/c7c9d5/pc-companion/internal/db"
	"github.com/c7c9d5/pc-companion/internal/protocol"
	"github.com/c7c9d5/pc-companion/internal/security"
	"github.com/c7c9d5/pc-companion/internal/winio"
	"github.com/klauspost/compress/zstd"
)

// EventEmitter delivers real-time events to Wails runtime (or no-op in headless tests).
type EventEmitter interface {
	Emit(eventName string, payload any)
}

// Config configures the core HTTPS sync & drop server.
type Config struct {
	HubID             string
	HubName           string
	ListenAddr        string
	ArchiveRoot       string
	StagingDir        string
	DropFolder        string
	RelocateSentDrops bool
	ZstdLevel         int
}

// SyncProgressEvent is emitted as Wails event "sync:progress".
type SyncProgressEvent struct {
	SessionID       string  `json:"sessionId"`
	DeviceID        string  `json:"deviceId"`
	DeviceName      string  `json:"deviceName"`
	RelativePath    string  `json:"relativePath"`
	CommittedOffset int64   `json:"committedOffset"`
	TotalBytes      int64   `json:"totalBytes"`
	SpeedMBps       float64 `json:"speedMBps"`
	Compression     string  `json:"compression"`
	WireBytes       int64   `json:"wireBytes"`
	Transport       string  `json:"transport"`
	Status          string  `json:"status"`
}

// FailoverEvent is emitted as Wails event "transport:failover".
type FailoverEvent struct {
	SessionID       string `json:"sessionId"`
	DeviceID        string `json:"deviceId"`
	FromTransport   string `json:"fromTransport"`
	ToTransport     string `json:"toTransport"`
	CommittedOffset int64  `json:"committedOffset"`
	USBPort         int    `json:"usbPort"`
	TimestampMs     int64  `json:"timestampMs"`
}

// DropUpdatedEvent is emitted as Wails event "drop:updated".
type DropUpdatedEvent struct {
	DropID        string `json:"dropId"`
	DeviceID      string `json:"deviceId"`
	Filename      string `json:"filename"`
	SizeBytes     int64  `json:"sizeBytes"`
	Status        string `json:"status"`
	RelocatedPath string `json:"relocatedPath,omitempty"`
	UpdatedAtMs   int64  `json:"updatedAtMs"`
}

// DeviceStatusEvent is emitted as Wails event "device:status".
type DeviceStatusEvent struct {
	DeviceID   string `json:"deviceId"`
	DeviceName string `json:"deviceName"`
	Connected  bool   `json:"connected"`
	Transport  string `json:"transport"`
	ADBSerial  string `json:"adbSerial,omitempty"`
	LastSeenMs int64  `json:"lastSeenMs"`
}

type contextKey string

const deviceContextKey contextKey = "authenticated_device"

// Server implements the canonical /api/v1/* HTTPS/TLS sync & drop server.
type Server struct {
	mu       sync.RWMutex
	cfg      Config
	store    *db.Store
	sec      *security.Manager
	emitter  EventEmitter
	httpSrv  *http.Server
	listener net.Listener
	running  bool
	mux      *http.ServeMux
	sessMu   sync.Mutex
}

// New creates a new Sync & Drop HTTPS server instance.
func New(cfg Config, store *db.Store, sec *security.Manager, emitter EventEmitter) (*Server, error) {
	if cfg.ArchiveRoot == "" {
		return nil, errors.New("archive root is required")
	}
	if cfg.StagingDir == "" {
		cfg.StagingDir = filepath.Join(cfg.ArchiveRoot, ".c7c9d5_staging")
	}
	if err := os.MkdirAll(cfg.ArchiveRoot, 0o755); err != nil {
		return nil, fmt.Errorf("create archive root: %w", err)
	}
	if err := os.MkdirAll(cfg.StagingDir, 0o755); err != nil {
		return nil, fmt.Errorf("create staging dir: %w", err)
	}

	s := &Server{
		cfg:     cfg,
		store:   store,
		sec:     sec,
		emitter: emitter,
		mux:     http.NewServeMux(),
	}
	s.registerRoutes()
	return s, nil
}

// Handler returns the HTTP handler (useful for httptest in unit/integration tests).
func (s *Server) Handler() http.Handler {
	return s.mux
}

// UpdateConfig dynamically updates mutable runtime config (archive root, drop folder, relocation toggle).
func (s *Server) UpdateConfig(cfg Config) error {
	s.mu.Lock()
	defer s.mu.Unlock()
	if cfg.ArchiveRoot != "" {
		if err := os.MkdirAll(cfg.ArchiveRoot, 0o755); err != nil {
			return err
		}
		s.cfg.ArchiveRoot = cfg.ArchiveRoot
	}
	if cfg.StagingDir != "" {
		if err := os.MkdirAll(cfg.StagingDir, 0o755); err != nil {
			return err
		}
		s.cfg.StagingDir = cfg.StagingDir
	}
	if cfg.DropFolder != "" {
		s.cfg.DropFolder = cfg.DropFolder
	}
	if cfg.HubName != "" {
		s.cfg.HubName = cfg.HubName
	}
	s.cfg.RelocateSentDrops = cfg.RelocateSentDrops
	if cfg.ZstdLevel > 0 {
		s.cfg.ZstdLevel = cfg.ZstdLevel
	}
	return nil
}

// Start begins listening on HTTPS with the pinned self-signed TLS certificate.
func (s *Server) Start() error {
	s.mu.Lock()
	defer s.mu.Unlock()
	if s.running {
		return nil
	}

	addr := s.cfg.ListenAddr
	if addr == "" {
		addr = fmt.Sprintf(":%d", protocol.DefaultHTTPSPort)
	}
	ln, err := net.Listen("tcp", addr)
	if err != nil {
		return fmt.Errorf("listen %s: %w", addr, err)
	}

	httpSrv := &http.Server{
		Handler:           s.mux,
		TLSConfig:         s.sec.TLSConfig(),
		ReadHeaderTimeout: 30 * time.Second,
	}

	s.listener = ln
	s.httpSrv = httpSrv
	s.running = true

	go func() {
		_ = httpSrv.ServeTLS(ln, "", "")
		s.mu.Lock()
		s.running = false
		s.mu.Unlock()
	}()
	return nil
}

// Stop gracefully shuts down the HTTPS server.
func (s *Server) Stop(ctx context.Context) error {
	s.mu.Lock()
	httpSrv := s.httpSrv
	s.running = false
	s.mu.Unlock()
	if httpSrv == nil {
		return nil
	}
	return httpSrv.Shutdown(ctx)
}

// IsRunning reports whether the HTTPS server is currently active.
func (s *Server) IsRunning() bool {
	s.mu.RLock()
	defer s.mu.RUnlock()
	return s.running
}

func (s *Server) emit(event string, payload any) {
	if s.emitter != nil {
		s.emitter.Emit(event, payload)
	}
}

func (s *Server) registerRoutes() {
	s.mux.HandleFunc("GET /api/v1/health", s.handleHealth)
	s.mux.HandleFunc("POST /api/v1/pair/claim", s.handlePairClaim)

	s.mux.Handle("POST /api/v1/sessions/init", s.requireAuth(http.HandlerFunc(s.handleSessionInit)))
	s.mux.Handle("GET /api/v1/sessions/{sessionId}/status", s.requireAuth(http.HandlerFunc(s.handleSessionStatus)))
	s.mux.Handle("PUT /api/v1/sessions/{sessionId}/chunks/{offset}", s.requireAuth(http.HandlerFunc(s.handleChunkUpload)))
	s.mux.Handle("POST /api/v1/sessions/{sessionId}/commit", s.requireAuth(http.HandlerFunc(s.handleSessionCommit)))
	s.mux.Handle("POST /api/v1/sessions/{sessionId}/abort", s.requireAuth(http.HandlerFunc(s.handleSessionAbort)))

	s.mux.Handle("POST /api/v1/failover/signal", s.requireAuth(http.HandlerFunc(s.handleFailoverSignal)))

	s.mux.Handle("GET /api/v1/drops/pending", s.requireAuth(http.HandlerFunc(s.handleDropsPending)))
	s.mux.Handle("GET /api/v1/drops/{dropId}/download", s.requireAuth(http.HandlerFunc(s.handleDropDownload)))
	s.mux.Handle("POST /api/v1/drops/{dropId}/ack", s.requireAuth(http.HandlerFunc(s.handleDropAck)))

	s.mux.Handle("GET /api/v1/audit/summary", s.requireAuth(http.HandlerFunc(s.handleAuditSummary)))
}

func (s *Server) requireAuth(next http.Handler) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		authHeader := strings.TrimSpace(r.Header.Get("Authorization"))
		if !strings.HasPrefix(authHeader, "Bearer ") {
			writeError(w, http.StatusUnauthorized, "UNAUTHORIZED", "missing or invalid Authorization Bearer token", nil)
			return
		}
		rawToken := strings.TrimSpace(strings.TrimPrefix(authHeader, "Bearer "))
		if rawToken == "" {
			writeError(w, http.StatusUnauthorized, "UNAUTHORIZED", "empty Bearer token", nil)
			return
		}

		tokenHash := security.HashToken(rawToken)
		dev, err := s.store.GetPairedDeviceByTokenHash(tokenHash)
		if err != nil {
			writeError(w, http.StatusInternalServerError, "DB_ERROR", "failed to validate token", nil)
			return
		}
		if dev == nil || !security.ConstantTimeTokenMatch(rawToken, dev.TokenHash) {
			writeError(w, http.StatusUnauthorized, "UNAUTHORIZED", "unknown device token", nil)
			return
		}
		if dev.Revoked {
			writeError(w, http.StatusForbidden, "DEVICE_REVOKED", "device access has been revoked", nil)
			return
		}

		_ = s.store.TouchPairedDevice(dev.DeviceID)
		ctx := context.WithValue(r.Context(), deviceContextKey, dev)
		next.ServeHTTP(w, r.WithContext(ctx))
	})
}

func deviceFromCtx(ctx context.Context) *db.PairedDevice {
	dev, _ := ctx.Value(deviceContextKey).(*db.PairedDevice)
	return dev
}

func (s *Server) handleHealth(w http.ResponseWriter, r *http.Request) {
	s.mu.RLock()
	hubID := s.cfg.HubID
	hubName := s.cfg.HubName
	s.mu.RUnlock()

	writeJSON(w, http.StatusOK, protocol.HealthResponse{
		HubID:           hubID,
		HubName:         hubName,
		Version:         protocol.AppVersion,
		ProtocolVersion: protocol.ProtocolVersion,
		Status:          "ok",
		Capabilities:    protocol.DefaultCapabilities(),
	})
}

func (s *Server) handlePairClaim(w http.ResponseWriter, r *http.Request) {
	var req protocol.PairClaimRequest
	if err := json.NewDecoder(io.LimitReader(r.Body, 64*1024)).Decode(&req); err != nil {
		writeError(w, http.StatusBadRequest, "INVALID_JSON", "malformed pair claim payload", nil)
		return
	}
	if strings.TrimSpace(req.DeviceID) == "" || strings.TrimSpace(req.DeviceName) == "" {
		writeError(w, http.StatusBadRequest, "MISSING_FIELDS", "deviceId and deviceName are required", nil)
		return
	}
	if err := s.sec.ConsumePairingNonce(req.Nonce); err != nil {
		writeError(w, http.StatusUnauthorized, "INVALID_NONCE", err.Error(), nil)
		return
	}

	rawToken, tokenHash, err := security.GenerateDeviceToken()
	if err != nil {
		writeError(w, http.StatusInternalServerError, "TOKEN_ERROR", "failed to generate device token", nil)
		return
	}

	s.mu.RLock()
	archiveRoot := s.cfg.ArchiveRoot
	hubID := s.cfg.HubID
	hubName := s.cfg.HubName
	s.mu.RUnlock()

	folderName := fmt.Sprintf("%s_%s", SanitizeFolderSegment(req.DeviceName), SanitizeFolderSegment(req.DeviceID))
	isolatedRoot, err := ConfinePath(archiveRoot, folderName)
	if err != nil {
		writeError(w, http.StatusBadRequest, "INVALID_DEVICE_PATH", err.Error(), nil)
		return
	}
	if err := os.MkdirAll(isolatedRoot, 0o755); err != nil {
		writeError(w, http.StatusInternalServerError, "FS_ERROR", "failed to create isolated device directory", nil)
		return
	}

	now := time.Now().UnixMilli()
	dev := db.PairedDevice{
		DeviceID:          req.DeviceID,
		DeviceName:        req.DeviceName,
		IsolatedRoot:      isolatedRoot,
		TokenHash:         tokenHash,
		PublicFingerprint: s.sec.Fingerprint(),
		Revoked:           false,
		CreatedAtMs:       now,
		LastSeenAtMs:      now,
	}
	if err := s.store.UpsertPairedDevice(dev); err != nil {
		writeError(w, http.StatusInternalServerError, "DB_ERROR", "failed to save paired device", nil)
		return
	}

	s.emit("device:status", DeviceStatusEvent{
		DeviceID:   dev.DeviceID,
		DeviceName: dev.DeviceName,
		Connected:  true,
		Transport:  protocol.TransportWiFi,
		LastSeenMs: now,
	})

	writeJSON(w, http.StatusOK, protocol.PairClaimResponse{
		DeviceToken:  rawToken,
		HubID:        hubID,
		HubName:      hubName,
		IsolatedRoot: isolatedRoot,
	})
}

func (s *Server) handleSessionInit(w http.ResponseWriter, r *http.Request) {
	dev := deviceFromCtx(r.Context())
	var req protocol.SessionInitRequest
	if err := json.NewDecoder(io.LimitReader(r.Body, 128*1024)).Decode(&req); err != nil {
		writeError(w, http.StatusBadRequest, "INVALID_JSON", "malformed session init payload", nil)
		return
	}
	if strings.TrimSpace(req.SessionID) == "" || req.TotalBytes < 0 {
		writeError(w, http.StatusBadRequest, "INVALID_SESSION", "sessionId and non-negative totalBytes are required", nil)
		return
	}

	// Strict path confinement against the device's isolated root
	if _, err := ConfinePath(dev.IsolatedRoot, req.RelativePath); err != nil {
		writeError(w, http.StatusBadRequest, "PATH_TRAVERSAL_BLOCKED", err.Error(), nil)
		return
	}

	if req.Compression == "" {
		req.Compression = protocol.CompressionRaw
	}
	if req.Compression != protocol.CompressionRaw && req.Compression != protocol.CompressionZstd {
		writeError(w, http.StatusBadRequest, "INVALID_COMPRESSION", "compression must be RAW or ZSTD", nil)
		return
	}
	if req.ConflictPolicy == "" {
		req.ConflictPolicy = protocol.ConflictSkipIdentical
	}
	if req.Transport == "" {
		req.Transport = protocol.TransportWiFi
	}

	s.sessMu.Lock()
	defer s.sessMu.Unlock()

	existing, err := s.store.GetTransferSession(req.SessionID)
	if err != nil {
		writeError(w, http.StatusInternalServerError, "DB_ERROR", "failed to lookup session", nil)
		return
	}
	if existing != nil {
		if existing.DeviceID != dev.DeviceID {
			writeError(w, http.StatusForbidden, "FORBIDDEN", "session belongs to another device", nil)
			return
		}
		writeJSON(w, http.StatusOK, protocol.SessionInitResponse{
			SessionID:       existing.SessionID,
			CommittedOffset: existing.CommittedOffset,
			Status:          existing.Status,
		})
		return
	}

	s.mu.RLock()
	stagingDir := s.cfg.StagingDir
	s.mu.RUnlock()

	safeSessName := SanitizeFolderSegment(req.SessionID) + ".tmp"
	stagingPath, err := ConfinePath(stagingDir, safeSessName)
	if err != nil {
		writeError(w, http.StatusBadRequest, "INVALID_SESSION_ID", err.Error(), nil)
		return
	}

	historyBytes, _ := json.Marshal([]string{req.Transport})
	ts := db.TransferSession{
		SessionID:        req.SessionID,
		DeviceID:         dev.DeviceID,
		RelativePath:     req.RelativePath,
		TotalBytes:       req.TotalBytes,
		CommittedOffset:  0,
		WireBytes:        0,
		Compression:      req.Compression,
		ExpectedSHA256:   strings.ToLower(strings.TrimSpace(req.ExpectedSHA256)),
		StagingPath:      stagingPath,
		ConflictPolicy:   req.ConflictPolicy,
		CaptureEpochMs:   req.CaptureEpochMs,
		MtimeEpochMs:     req.MtimeEpochMs,
		Transport:        req.Transport,
		TransportHistory: string(historyBytes),
		FailoverCount:    0,
		Status:           protocol.SessionStatusActive,
	}
	if err := s.store.UpsertTransferSession(ts); err != nil {
		writeError(w, http.StatusInternalServerError, "DB_ERROR", "failed to create transfer session", nil)
		return
	}

	writeJSON(w, http.StatusOK, protocol.SessionInitResponse{
		SessionID:       ts.SessionID,
		CommittedOffset: 0,
		Status:          ts.Status,
	})
}

func (s *Server) handleSessionStatus(w http.ResponseWriter, r *http.Request) {
	dev := deviceFromCtx(r.Context())
	sessionID := r.PathValue("sessionId")

	ts, err := s.store.GetTransferSession(sessionID)
	if err != nil {
		writeError(w, http.StatusInternalServerError, "DB_ERROR", "failed to query session", nil)
		return
	}
	if ts == nil {
		writeError(w, http.StatusNotFound, "SESSION_NOT_FOUND", "transfer session not found", nil)
		return
	}
	if ts.DeviceID != dev.DeviceID {
		writeError(w, http.StatusForbidden, "FORBIDDEN", "session belongs to another device", nil)
		return
	}

	writeJSON(w, http.StatusOK, protocol.SessionStatusResponse{
		SessionID:       ts.SessionID,
		CommittedOffset: ts.CommittedOffset,
		TotalBytes:      ts.TotalBytes,
		Status:          ts.Status,
		Transport:       ts.Transport,
	})
}

func (s *Server) handleChunkUpload(w http.ResponseWriter, r *http.Request) {
	dev := deviceFromCtx(r.Context())
	sessionID := r.PathValue("sessionId")
	offsetStr := r.PathValue("offset")
	offset, err := strconv.ParseInt(offsetStr, 10, 64)
	if err != nil || offset < 0 {
		writeError(w, http.StatusBadRequest, "INVALID_OFFSET", "chunk offset must be a non-negative integer", nil)
		return
	}

	s.sessMu.Lock()
	defer s.sessMu.Unlock()

	ts, err := s.store.GetTransferSession(sessionID)
	if err != nil {
		writeError(w, http.StatusInternalServerError, "DB_ERROR", "failed to lookup session", nil)
		return
	}
	if ts == nil {
		writeError(w, http.StatusNotFound, "SESSION_NOT_FOUND", "transfer session not found", nil)
		return
	}
	if ts.DeviceID != dev.DeviceID {
		writeError(w, http.StatusForbidden, "FORBIDDEN", "session belongs to another device", nil)
		return
	}
	if ts.Status != protocol.SessionStatusActive {
		writeError(w, http.StatusConflict, "SESSION_NOT_ACTIVE", fmt.Sprintf("session is %s", ts.Status), nil)
		return
	}

	if offset != ts.CommittedOffset {
		writeError(w, http.StatusConflict, "OFFSET_MISMATCH", "chunk offset does not match committedOffset", map[string]any{
			"committedOffset": ts.CommittedOffset,
			"receivedOffset":  offset,
		})
		return
	}

	// Read wire payload (allow slightly over 4MiB for Zstd framing overhead on incompressible inputs)
	wirePayload, err := io.ReadAll(io.LimitReader(r.Body, protocol.MaxChunkSize+256*1024))
	if err != nil {
		writeError(w, http.StatusBadRequest, "READ_ERROR", "failed to read chunk body", nil)
		return
	}

	compression := strings.ToUpper(strings.TrimSpace(r.Header.Get(protocol.HeaderChunkCompression)))
	if compression == "" {
		compression = protocol.CompressionRaw
	}

	var rawPayload []byte
	switch compression {
	case protocol.CompressionRaw:
		rawPayload = wirePayload
	case protocol.CompressionZstd:
		dec, err := zstd.NewReader(nil)
		if err != nil {
			writeError(w, http.StatusInternalServerError, "ZSTD_INIT_ERROR", "failed to initialize zstd decoder", nil)
			return
		}
		decoded, decErr := dec.DecodeAll(wirePayload, nil)
		dec.Close()
		if decErr != nil {
			writeError(w, http.StatusBadRequest, "ZSTD_DECODE_ERROR", fmt.Sprintf("failed to decode zstd chunk: %v", decErr), nil)
			return
		}
		rawPayload = decoded
	default:
		writeError(w, http.StatusBadRequest, "UNSUPPORTED_COMPRESSION", "X-Chunk-Compression must be RAW or ZSTD", nil)
		return
	}

	if len(rawPayload) > protocol.MaxChunkSize {
		writeError(w, http.StatusRequestEntityTooLarge, "CHUNK_TOO_LARGE", "decoded chunk exceeds 4 MiB limit", nil)
		return
	}

	if rawSizeHeader := strings.TrimSpace(r.Header.Get(protocol.HeaderChunkRawSize)); rawSizeHeader != "" {
		expectedRawSize, parseErr := strconv.ParseInt(rawSizeHeader, 10, 64)
		if parseErr != nil || expectedRawSize != int64(len(rawPayload)) {
			writeError(w, http.StatusBadRequest, "RAW_SIZE_MISMATCH", "decoded chunk size does not match X-Chunk-Raw-Size", nil)
			return
		}
	}

	// Write decoded bytes into internal .tmp staging file at offset
	f, err := os.OpenFile(ts.StagingPath, os.O_CREATE|os.O_RDWR, 0o644)
	if err != nil {
		writeError(w, http.StatusInternalServerError, "STAGING_OPEN_ERROR", "failed to open staging file", nil)
		return
	}
	if _, err := f.WriteAt(rawPayload, offset); err != nil {
		_ = f.Close()
		writeError(w, http.StatusInternalServerError, "STAGING_WRITE_ERROR", "failed to write chunk to staging file", nil)
		return
	}
	if err := f.Close(); err != nil {
		writeError(w, http.StatusInternalServerError, "STAGING_CLOSE_ERROR", "failed to close staging file", nil)
		return
	}

	newOffset := offset + int64(len(rawPayload))
	newWireBytes := ts.WireBytes + int64(len(wirePayload))

	transport := strings.ToUpper(strings.TrimSpace(r.Header.Get(protocol.HeaderTransport)))
	if transport == "" {
		transport = ts.Transport
	}

	var failoverDelta int64
	historyStr := ts.TransportHistory
	if transport != ts.Transport {
		failoverDelta = 1
		var hist []string
		_ = json.Unmarshal([]byte(ts.TransportHistory), &hist)
		hist = append(hist, transport)
		if b, mErr := json.Marshal(hist); mErr == nil {
			historyStr = string(b)
		}
		s.emit("transport:failover", FailoverEvent{
			SessionID:       ts.SessionID,
			DeviceID:        dev.DeviceID,
			FromTransport:   ts.Transport,
			ToTransport:     transport,
			CommittedOffset: newOffset,
			USBPort:         protocol.DefaultUSBPort,
			TimestampMs:     time.Now().UnixMilli(),
		})
	}

	if err := s.store.UpdateSessionProgress(ts.SessionID, newOffset, newWireBytes, transport, failoverDelta, historyStr); err != nil {
		writeError(w, http.StatusInternalServerError, "DB_ERROR", "failed to update session progress", nil)
		return
	}

	s.emit("sync:progress", SyncProgressEvent{
		SessionID:       ts.SessionID,
		DeviceID:        dev.DeviceID,
		DeviceName:      dev.DeviceName,
		RelativePath:    ts.RelativePath,
		CommittedOffset: newOffset,
		TotalBytes:      ts.TotalBytes,
		Compression:     compression,
		WireBytes:       newWireBytes,
		Transport:       transport,
		Status:          protocol.SessionStatusActive,
	})

	writeJSON(w, http.StatusOK, protocol.ChunkUploadResponse{
		SessionID:       ts.SessionID,
		CommittedOffset: newOffset,
		RawBytes:        int64(len(rawPayload)),
		WireBytes:       int64(len(wirePayload)),
	})
}

func (s *Server) handleSessionCommit(w http.ResponseWriter, r *http.Request) {
	dev := deviceFromCtx(r.Context())
	sessionID := r.PathValue("sessionId")

	var req protocol.SessionCommitRequest
	if r.Body != nil {
		_ = json.NewDecoder(io.LimitReader(r.Body, 64*1024)).Decode(&req)
	}

	s.sessMu.Lock()
	defer s.sessMu.Unlock()

	ts, err := s.store.GetTransferSession(sessionID)
	if err != nil {
		writeError(w, http.StatusInternalServerError, "DB_ERROR", "failed to lookup session", nil)
		return
	}
	if ts == nil {
		writeError(w, http.StatusNotFound, "SESSION_NOT_FOUND", "transfer session not found", nil)
		return
	}
	if ts.DeviceID != dev.DeviceID {
		writeError(w, http.StatusForbidden, "FORBIDDEN", "session belongs to another device", nil)
		return
	}
	if ts.Status == protocol.SessionStatusCommitted {
		writeJSON(w, http.StatusOK, protocol.SessionCommitResponse{
			Verified:     true,
			ResolvedPath: ts.ResolvedPath,
			RawBytes:     ts.CommittedOffset,
			WireBytes:    ts.WireBytes,
		})
		return
	}
	if ts.Status != protocol.SessionStatusActive {
		writeError(w, http.StatusConflict, "SESSION_NOT_ACTIVE", fmt.Sprintf("session is %s", ts.Status), nil)
		return
	}

	// Handle zero-byte files cleanly
	if ts.TotalBytes == 0 && !fileExists(ts.StagingPath) {
		if err := os.WriteFile(ts.StagingPath, nil, 0o644); err != nil {
			writeError(w, http.StatusInternalServerError, "STAGING_ERROR", "failed to stage empty file", nil)
			return
		}
	}

	actualSHA, actualSize, err := hashFileSHA256(ts.StagingPath)
	if err != nil {
		writeError(w, http.StatusInternalServerError, "HASH_ERROR", "failed to hash staging file", nil)
		return
	}

	expectedSHA := strings.ToLower(strings.TrimSpace(req.ExpectedSHA256))
	if expectedSHA == "" {
		expectedSHA = ts.ExpectedSHA256
	}
	if expectedSHA != "" && actualSHA != expectedSHA {
		writeError(w, http.StatusUnprocessableEntity, "SHA256_MISMATCH", "staged file SHA-256 does not match expectedSha256", map[string]any{
			"expectedSha256": expectedSHA,
			"actualSha256":   actualSHA,
		})
		return
	}

	targetPath, err := ConfinePath(dev.IsolatedRoot, ts.RelativePath)
	if err != nil {
		writeError(w, http.StatusBadRequest, "PATH_TRAVERSAL_BLOCKED", err.Error(), nil)
		return
	}

	if err := os.MkdirAll(filepath.Dir(targetPath), 0o755); err != nil {
		writeError(w, http.StatusInternalServerError, "FS_ERROR", "failed to create target parent directory", nil)
		return
	}

	// Strictly non-destructive conflict resolution: NEVER overwrite or delete an existing user file.
	resolvedPath, skippedIdentical, err := resolveNonDestructiveTarget(targetPath, actualSHA, ts.ConflictPolicy)
	if err != nil {
		writeError(w, http.StatusInternalServerError, "CONFLICT_ERROR", err.Error(), nil)
		return
	}

	if skippedIdentical {
		// Remove internal .tmp staging file only
		s.safeRemoveStagingTmp(ts.StagingPath)
	} else {
		if err := atomicMoveStaging(ts.StagingPath, resolvedPath); err != nil {
			writeError(w, http.StatusInternalServerError, "COMMIT_MOVE_ERROR", fmt.Sprintf("failed to commit file: %v", err), nil)
			return
		}
		captureMs := req.CaptureEpochMs
		if captureMs <= 0 {
			captureMs = ts.CaptureEpochMs
		}
		mtimeMs := req.MtimeEpochMs
		if mtimeMs <= 0 {
			mtimeMs = ts.MtimeEpochMs
		}
		_ = winio.SetFileTimes(resolvedPath, captureMs, mtimeMs)
	}

	if err := s.store.UpdateSessionStatus(ts.SessionID, protocol.SessionStatusCommitted, resolvedPath); err != nil {
		writeError(w, http.StatusInternalServerError, "DB_ERROR", "failed to mark session committed", nil)
		return
	}

	// Record verified transfer in audit log & V2 checksum manifest
	_ = s.store.InsertAuditLog(db.AuditLog{
		SessionID:     ts.SessionID,
		DeviceID:      dev.DeviceID,
		Direction:     "PHONE_TO_PC",
		RelativePath:  ts.RelativePath,
		Transport:     ts.Transport,
		FailoverCount: ts.FailoverCount,
		RawBytes:      actualSize,
		WireBytes:     ts.WireBytes,
		Compression:   ts.Compression,
		SHA256:        actualSHA,
		Status:        "VERIFIED",
		Message:       "Committed and verified via SHA-256",
	})
	_ = s.store.UpsertChecksumManifest(db.ChecksumManifestEntry{
		DeviceID:     dev.DeviceID,
		ResolvedPath: resolvedPath,
		SHA256:       actualSHA,
		SizeBytes:    actualSize,
		Status:       "VERIFIED",
	})

	s.emit("sync:progress", SyncProgressEvent{
		SessionID:       ts.SessionID,
		DeviceID:        dev.DeviceID,
		DeviceName:      dev.DeviceName,
		RelativePath:    ts.RelativePath,
		CommittedOffset: actualSize,
		TotalBytes:      ts.TotalBytes,
		Compression:     ts.Compression,
		WireBytes:       ts.WireBytes,
		Transport:       ts.Transport,
		Status:          protocol.SessionStatusCommitted,
	})

	writeJSON(w, http.StatusOK, protocol.SessionCommitResponse{
		Verified:     true,
		ResolvedPath: resolvedPath,
		RawBytes:     actualSize,
		WireBytes:    ts.WireBytes,
	})
}

func (s *Server) handleSessionAbort(w http.ResponseWriter, r *http.Request) {
	dev := deviceFromCtx(r.Context())
	sessionID := r.PathValue("sessionId")

	var req protocol.SessionAbortRequest
	if r.Body != nil {
		_ = json.NewDecoder(io.LimitReader(r.Body, 16*1024)).Decode(&req)
	}

	s.sessMu.Lock()
	defer s.sessMu.Unlock()

	ts, err := s.store.GetTransferSession(sessionID)
	if err != nil {
		writeError(w, http.StatusInternalServerError, "DB_ERROR", "failed to lookup session", nil)
		return
	}
	if ts == nil {
		writeError(w, http.StatusNotFound, "SESSION_NOT_FOUND", "transfer session not found", nil)
		return
	}
	if ts.DeviceID != dev.DeviceID {
		writeError(w, http.StatusForbidden, "FORBIDDEN", "session belongs to another device", nil)
		return
	}

	cleaned := s.safeRemoveStagingTmp(ts.StagingPath)
	if err := s.store.UpdateSessionStatus(ts.SessionID, protocol.SessionStatusAborted, ""); err != nil {
		writeError(w, http.StatusInternalServerError, "DB_ERROR", "failed to abort session", nil)
		return
	}

	writeJSON(w, http.StatusOK, protocol.SessionAbortResponse{
		SessionID:      ts.SessionID,
		Status:         protocol.SessionStatusAborted,
		StagingCleaned: cleaned,
	})
}

func (s *Server) handleFailoverSignal(w http.ResponseWriter, r *http.Request) {
	dev := deviceFromCtx(r.Context())
	var req protocol.FailoverSignalRequest
	if err := json.NewDecoder(io.LimitReader(r.Body, 32*1024)).Decode(&req); err != nil {
		writeError(w, http.StatusBadRequest, "INVALID_JSON", "malformed failover signal payload", nil)
		return
	}
	if req.TargetTransport != protocol.TransportWiFi && req.TargetTransport != protocol.TransportUSBADB {
		writeError(w, http.StatusBadRequest, "INVALID_TRANSPORT", "targetTransport must be WIFI or USB_ADB", nil)
		return
	}
	if req.USBPort <= 0 {
		req.USBPort = protocol.DefaultUSBPort
	}

	var committedOffset int64
	fromTransport := protocol.TransportWiFi

	if req.SessionID != "" {
		ts, err := s.store.GetTransferSession(req.SessionID)
		if err != nil {
			writeError(w, http.StatusInternalServerError, "DB_ERROR", "failed to query session", nil)
			return
		}
		if ts == nil {
			writeError(w, http.StatusNotFound, "SESSION_NOT_FOUND", "transfer session not found", nil)
			return
		}
		if ts.DeviceID != dev.DeviceID {
			writeError(w, http.StatusForbidden, "FORBIDDEN", "session belongs to another device", nil)
			return
		}
		committedOffset = ts.CommittedOffset
		fromTransport = ts.Transport
	}

	s.emit("transport:failover", FailoverEvent{
		SessionID:       req.SessionID,
		DeviceID:        dev.DeviceID,
		FromTransport:   fromTransport,
		ToTransport:     req.TargetTransport,
		CommittedOffset: committedOffset,
		USBPort:         req.USBPort,
		TimestampMs:     time.Now().UnixMilli(),
	})

	writeJSON(w, http.StatusOK, protocol.FailoverSignalResponse{
		Accepted:        true,
		SessionID:       req.SessionID,
		TargetTransport: req.TargetTransport,
		USBPort:         req.USBPort,
		CommittedOffset: committedOffset,
	})
}

func (s *Server) handleDropsPending(w http.ResponseWriter, r *http.Request) {
	dev := deviceFromCtx(r.Context())
	items, err := s.store.ListPendingDropsForDevice(dev.DeviceID)
	if err != nil {
		writeError(w, http.StatusInternalServerError, "DB_ERROR", "failed to list pending drops", nil)
		return
	}

	resp := protocol.PendingDropsResponse{
		Drops: make([]protocol.PendingDropItem, 0, len(items)),
	}
	for _, item := range items {
		resp.Drops = append(resp.Drops, protocol.PendingDropItem{
			DropID:           item.DropID,
			Filename:         item.Filename,
			MimeType:         item.MimeType,
			SizeBytes:        item.SizeBytes,
			SHA256:           item.SHA256,
			MtimeEpochMs:     item.MtimeEpochMs,
			Status:           item.Status,
			CreatedAtEpochMs: item.CreatedAtMs,
		})
	}
	writeJSON(w, http.StatusOK, resp)
}

func (s *Server) handleDropDownload(w http.ResponseWriter, r *http.Request) {
	dev := deviceFromCtx(r.Context())
	dropID := r.PathValue("dropId")

	item, err := s.store.GetDrop(dropID)
	if err != nil {
		writeError(w, http.StatusInternalServerError, "DB_ERROR", "failed to lookup drop", nil)
		return
	}
	if item == nil {
		writeError(w, http.StatusNotFound, "DROP_NOT_FOUND", "drop item not found", nil)
		return
	}
	if item.TargetDevID != "*" && item.TargetDevID != dev.DeviceID {
		writeError(w, http.StatusForbidden, "FORBIDDEN", "drop item is targeted at another device", nil)
		return
	}

	f, err := os.Open(item.SourcePath)
	if err != nil {
		writeError(w, http.StatusNotFound, "SOURCE_MISSING", "drop source file is unavailable", nil)
		return
	}
	defer f.Close()

	info, err := f.Stat()
	if err != nil {
		writeError(w, http.StatusInternalServerError, "STAT_ERROR", "failed to stat drop file", nil)
		return
	}

	_ = s.store.UpdateDropStatus(item.DropID, protocol.DropStatusSending, item.RelocatedPath, item.SavedPath)
	s.emit("drop:updated", DropUpdatedEvent{
		DropID:      item.DropID,
		DeviceID:    dev.DeviceID,
		Filename:    item.Filename,
		SizeBytes:   item.SizeBytes,
		Status:      protocol.DropStatusSending,
		UpdatedAtMs: time.Now().UnixMilli(),
	})

	w.Header().Set(protocol.HeaderDropSHA256, item.SHA256)
	w.Header().Set(protocol.HeaderDropMtimeMs, strconv.FormatInt(item.MtimeEpochMs, 10))
	w.Header().Set(protocol.HeaderDropFilename, item.Filename)
	w.Header().Set(protocol.HeaderDropMime, item.MimeType)

	// Optional Zstd streaming when requested without byte Range
	acceptEnc := strings.ToLower(r.Header.Get("Accept-Encoding"))
	if r.Header.Get("Range") == "" && (strings.Contains(acceptEnc, "zstd") || strings.EqualFold(r.URL.Query().Get("compression"), "zstd")) {
		w.Header().Set("Content-Encoding", "zstd")
		w.Header().Set("Content-Type", item.MimeType)
		enc, err := zstd.NewWriter(w, zstd.WithEncoderLevel(zstd.SpeedDefault))
		if err != nil {
			writeError(w, http.StatusInternalServerError, "ZSTD_ERROR", "failed to create zstd encoder", nil)
			return
		}
		_, _ = io.Copy(enc, f)
		_ = enc.Close()
		return
	}

	w.Header().Set("Content-Type", item.MimeType)
	http.ServeContent(w, r, item.Filename, info.ModTime(), f)
}

func (s *Server) handleDropAck(w http.ResponseWriter, r *http.Request) {
	dev := deviceFromCtx(r.Context())
	dropID := r.PathValue("dropId")

	var req protocol.DropAckRequest
	if err := json.NewDecoder(io.LimitReader(r.Body, 32*1024)).Decode(&req); err != nil {
		writeError(w, http.StatusBadRequest, "INVALID_JSON", "malformed drop ack payload", nil)
		return
	}

	item, err := s.store.GetDrop(dropID)
	if err != nil {
		writeError(w, http.StatusInternalServerError, "DB_ERROR", "failed to lookup drop", nil)
		return
	}
	if item == nil {
		writeError(w, http.StatusNotFound, "DROP_NOT_FOUND", "drop item not found", nil)
		return
	}
	if item.TargetDevID != "*" && item.TargetDevID != dev.DeviceID {
		writeError(w, http.StatusForbidden, "FORBIDDEN", "drop item is targeted at another device", nil)
		return
	}

	if req.VerifiedSHA256 != "" && !strings.EqualFold(req.VerifiedSHA256, item.SHA256) {
		writeError(w, http.StatusUnprocessableEntity, "SHA256_MISMATCH", "verifiedSha256 does not match drop sha256", nil)
		return
	}

	status := req.Status
	if status == "" {
		status = protocol.DropStatusDelivered
	}

	relocatedPath := item.RelocatedPath
	s.mu.RLock()
	relocate := s.cfg.RelocateSentDrops
	dropFolder := s.cfg.DropFolder
	s.mu.RUnlock()

	// Non-destructive relocation into _Sent/ ONLY if the source lives inside DropFolder
	if relocate && dropFolder != "" && status == protocol.DropStatusDelivered {
		if absDrop, err1 := filepath.Abs(dropFolder); err1 == nil {
			if absSrc, err2 := filepath.Abs(item.SourcePath); err2 == nil {
				if rel, err3 := filepath.Rel(absDrop, absSrc); err3 == nil && !strings.HasPrefix(rel, "..") && !strings.HasPrefix(rel, "_Sent") {
					sentDir := filepath.Join(absDrop, "_Sent")
					if os.MkdirAll(sentDir, 0o755) == nil {
						dest, _, _ := resolveNonDestructiveTarget(filepath.Join(sentDir, item.Filename), item.SHA256, protocol.ConflictAutoRename)
						if dest != "" && os.Rename(absSrc, dest) == nil {
							relocatedPath = dest
						}
					}
				}
			}
		}
	}

	if err := s.store.UpdateDropStatus(item.DropID, status, relocatedPath, req.SavedPath); err != nil {
		writeError(w, http.StatusInternalServerError, "DB_ERROR", "failed to update drop status", nil)
		return
	}

	_ = s.store.InsertAuditLog(db.AuditLog{
		SessionID:    item.DropID,
		DeviceID:     dev.DeviceID,
		Direction:    "PC_TO_PHONE_DROP",
		RelativePath: item.Filename,
		Transport:    protocol.TransportWiFi,
		RawBytes:     item.SizeBytes,
		WireBytes:    item.SizeBytes,
		Compression:  protocol.CompressionRaw,
		SHA256:       item.SHA256,
		Status:       status,
		Message:      "PC -> Phone Quick Drop delivered and acknowledged",
	})

	s.emit("drop:updated", DropUpdatedEvent{
		DropID:        item.DropID,
		DeviceID:      dev.DeviceID,
		Filename:      item.Filename,
		SizeBytes:     item.SizeBytes,
		Status:        status,
		RelocatedPath: relocatedPath,
		UpdatedAtMs:   time.Now().UnixMilli(),
	})

	writeJSON(w, http.StatusOK, protocol.DropAckResponse{
		DropID:        item.DropID,
		Status:        status,
		Acknowledged:  true,
		RelocatedPath: relocatedPath,
	})
}

func (s *Server) handleAuditSummary(w http.ResponseWriter, r *http.Request) {
	summary, err := s.store.GetAuditSummary()
	if err != nil {
		writeError(w, http.StatusInternalServerError, "DB_ERROR", "failed to compute audit summary", nil)
		return
	}
	writeJSON(w, http.StatusOK, protocol.AuditSummaryResponse{
		TotalTransfers:     summary.TotalTransfers,
		TotalFilesVerified: summary.TotalTransfers,
		TotalRawBytes:      summary.TotalRawBytes,
		TotalWireBytes:     summary.TotalWireBytes,
		ZstdBytesSaved:     summary.ZstdSavedBytes,
		FailoverCount:      summary.FailoverCount,
		DropsDelivered:     summary.DeliveredDrops,
	})
}

// safeRemoveStagingTmp ONLY removes internal .tmp files strictly confined inside s.cfg.StagingDir.
// Never deletes user files.
func (s *Server) safeRemoveStagingTmp(stagingPath string) bool {
	if stagingPath == "" || !strings.HasSuffix(stagingPath, ".tmp") {
		return false
	}
	s.mu.RLock()
	stagingDir := s.cfg.StagingDir
	s.mu.RUnlock()

	absStaging, err1 := filepath.Abs(stagingDir)
	absTarget, err2 := filepath.Abs(stagingPath)
	if err1 != nil || err2 != nil {
		return false
	}
	rel, err := filepath.Rel(absStaging, absTarget)
	if err != nil || rel == "." || strings.HasPrefix(rel, "..") {
		return false
	}
	if err := os.Remove(absTarget); err != nil {
		return false
	}
	return true
}

// resolveNonDestructiveTarget ensures no existing user file is ever overwritten or deleted.
func resolveNonDestructiveTarget(targetPath, incomingSHA, conflictPolicy string) (string, bool, error) {
	if !fileExists(targetPath) {
		return targetPath, false, nil
	}

	if conflictPolicy == protocol.ConflictSkipIdentical || conflictPolicy == "" {
		existingSHA, _, err := hashFileSHA256(targetPath)
		if err == nil && existingSHA == incomingSHA {
			return targetPath, true, nil
		}
	}

	// Auto-rename with non-destructive counter suffix so existing user data is never lost
	ext := filepath.Ext(targetPath)
	base := strings.TrimSuffix(targetPath, ext)
	for i := 1; i <= 10000; i++ {
		candidate := fmt.Sprintf("%s (%d)%s", base, i, ext)
		if !fileExists(candidate) {
			return candidate, false, nil
		}
	}
	return "", false, errors.New("exhausted non-destructive rename candidates")
}

// atomicMoveStaging moves an internal .tmp staging file into its final destination path.
// Falls back to copy-to-destination-tmp + rename across volumes without deleting any user files.
func atomicMoveStaging(stagingTmp, destPath string) error {
	if err := os.Rename(stagingTmp, destPath); err == nil {
		return nil
	}
	// Cross-volume fallback
	destTmp := destPath + ".c7c9d5.tmp"
	src, err := os.Open(stagingTmp)
	if err != nil {
		return err
	}
	dst, err := os.OpenFile(destTmp, os.O_CREATE|os.O_EXCL|os.O_WRONLY, 0o644)
	if err != nil {
		_ = src.Close()
		return err
	}
	if _, err := io.Copy(dst, src); err != nil {
		_ = dst.Close()
		_ = src.Close()
		_ = os.Remove(destTmp)
		return err
	}
	if err := dst.Close(); err != nil {
		_ = src.Close()
		_ = os.Remove(destTmp)
		return err
	}
	_ = src.Close()
	if err := os.Rename(destTmp, destPath); err != nil {
		_ = os.Remove(destTmp)
		return err
	}
	_ = os.Remove(stagingTmp)
	return nil
}

func hashFileSHA256(path string) (string, int64, error) {
	f, err := os.Open(path)
	if err != nil {
		return "", 0, err
	}
	defer f.Close()

	h := sha256.New()
	n, err := io.Copy(h, f)
	if err != nil {
		return "", 0, err
	}
	return hex.EncodeToString(h.Sum(nil)), n, nil
}

func fileExists(path string) bool {
	info, err := os.Stat(path)
	return err == nil && !info.IsDir()
}

func writeJSON(w http.ResponseWriter, status int, v any) {
	var buf bytes.Buffer
	_ = json.NewEncoder(&buf).Encode(v)
	w.Header().Set("Content-Type", "application/json; charset=utf-8")
	w.WriteHeader(status)
	_, _ = w.Write(buf.Bytes())
}

func writeError(w http.ResponseWriter, status int, code, msg string, details map[string]any) {
	writeJSON(w, status, protocol.ErrorResponse{
		Error:   code,
		Message: msg,
		Details: details,
	})
}
