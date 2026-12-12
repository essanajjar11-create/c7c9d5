package db

import (
	"database/sql"
	"encoding/json"
	"errors"
	"fmt"
	"os"
	"path/filepath"
	"time"

	_ "modernc.org/sqlite"
)

// Store wraps a pure-Go SQLite database (modernc.org/sqlite) with strictly parameterized queries.
type Store struct {
	db *sql.DB
}

// PairedDevice represents an authenticated Android device paired with this Hub.
type PairedDevice struct {
	DeviceID          string `json:"deviceId"`
	DeviceName        string `json:"deviceName"`
	IsolatedRoot      string `json:"isolatedRoot"`
	TokenHash         string `json:"-"`
	PublicFingerprint string `json:"publicFingerprint"`
	Revoked           bool   `json:"revoked"`
	CreatedAtMs       int64  `json:"createdAtMs"`
	LastSeenAtMs      int64  `json:"lastSeenAtMs"`
}

// TransferSession tracks an active or completed resumable chunked upload.
type TransferSession struct {
	SessionID        string `json:"sessionId"`
	DeviceID         string `json:"deviceId"`
	RelativePath     string `json:"relativePath"`
	TotalBytes       int64  `json:"totalBytes"`
	CommittedOffset  int64  `json:"committedOffset"`
	WireBytes        int64  `json:"wireBytes"`
	Compression      string `json:"compression"`
	ExpectedSHA256   string `json:"expectedSha256"`
	StagingPath      string `json:"stagingPath"`
	ConflictPolicy   string `json:"conflictPolicy"`
	CaptureEpochMs   int64  `json:"captureEpochMs"`
	MtimeEpochMs     int64  `json:"mtimeEpochMs"`
	Transport        string `json:"transport"`
	TransportHistory string `json:"transportHistory"`
	FailoverCount    int64  `json:"failoverCount"`
	Status           string `json:"status"`
	ResolvedPath     string `json:"resolvedPath"`
	CreatedAtMs      int64  `json:"createdAtMs"`
	UpdatedAtMs      int64  `json:"updatedAtMs"`
}

// DropItem represents a PC -> Phone queued drop file.
type DropItem struct {
	DropID        string `json:"dropId"`
	SourcePath    string `json:"sourcePath"`
	Filename      string `json:"filename"`
	TargetDevID   string `json:"targetDeviceId"`
	SizeBytes     int64  `json:"sizeBytes"`
	MimeType      string `json:"mimeType"`
	SHA256        string `json:"sha256"`
	MtimeEpochMs  int64  `json:"mtimeEpochMs"`
	Status        string `json:"status"`
	RelocatedPath string `json:"relocatedPath"`
	SavedPath     string `json:"savedPath"`
	CreatedAtMs   int64  `json:"createdAtMs"`
	UpdatedAtMs   int64  `json:"updatedAtMs"`
}

// AuditLog records a verified transfer, drop delivery, or failover event.
type AuditLog struct {
	ID             int64  `json:"id"`
	SessionID      string `json:"sessionId"`
	DeviceID       string `json:"deviceId"`
	Direction      string `json:"direction"`
	RelativePath   string `json:"relativePath"`
	Transport      string `json:"transport"`
	FailoverCount  int64  `json:"failoverCount"`
	RawBytes       int64  `json:"rawBytes"`
	WireBytes      int64  `json:"wireBytes"`
	Compression    string `json:"compression"`
	SHA256         string `json:"sha256"`
	Status         string `json:"status"`
	Message        string `json:"message"`
	CreatedAtMs    int64  `json:"createdAtMs"`
}

// AuditSummary aggregates verified transfer analytics.
type AuditSummary struct {
	TotalTransfers   int64   `json:"totalTransfers"`
	TotalRawBytes    int64   `json:"totalRawBytes"`
	TotalWireBytes   int64   `json:"totalWireBytes"`
	ZstdSavedBytes   int64   `json:"zstdSavedBytes"`
	ZstdSavingsRatio float64 `json:"zstdSavingsRatio"`
	FailoverCount    int64   `json:"failoverCount"`
	DeliveredDrops   int64   `json:"deliveredDrops"`
}

// MonthlyBreakdown aggregates archived bytes and counts by YYYY-MM.
type MonthlyBreakdown struct {
	Month       string `json:"month"`
	PhotoCount  int64  `json:"photoCount"`
	VideoCount  int64  `json:"videoCount"`
	OtherCount  int64  `json:"otherCount"`
	TotalBytes  int64  `json:"totalBytes"`
	WireBytes   int64  `json:"wireBytes"`
}

// ChecksumManifestEntry is a V2-ready record for Bit-Rot verification.
type ChecksumManifestEntry struct {
	ID             int64  `json:"id"`
	DeviceID       string `json:"deviceId"`
	ResolvedPath   string `json:"resolvedPath"`
	SHA256         string `json:"sha256"`
	SizeBytes      int64  `json:"sizeBytes"`
	LastVerifiedMs int64  `json:"lastVerifiedMs"`
	Status         string `json:"status"`
}

// WebhookConfig is a V2-ready automation webhook target.
type WebhookConfig struct {
	ID          string   `json:"id"`
	Name        string   `json:"name"`
	TargetType  string   `json:"targetType"` // IMMICH | PHOTOPRISM | JELLYFIN | PLEX | CUSTOM
	EndpointURL string   `json:"endpointUrl"`
	Secret      string   `json:"secret"`
	Events      []string `json:"events"`
	Enabled     bool     `json:"enabled"`
	UpdatedAtMs int64    `json:"updatedAtMs"`
}

// Open initializes a pure-Go SQLite store at dbPath and runs schema migrations.
func Open(dbPath string) (*Store, error) {
	if dbPath != ":memory:" {
		if err := os.MkdirAll(filepath.Dir(dbPath), 0o755); err != nil {
			return nil, fmt.Errorf("create db directory: %w", err)
		}
	}

	dsn := dbPath
	if dbPath != ":memory:" {
		dsn = fmt.Sprintf("file:%s?_pragma=journal_mode(WAL)&_pragma=busy_timeout(5000)&_pragma=foreign_keys(ON)", filepath.ToSlash(dbPath))
	}

	sqlDB, err := sql.Open("sqlite", dsn)
	if err != nil {
		return nil, fmt.Errorf("open sqlite: %w", err)
	}
	sqlDB.SetMaxOpenConns(1)

	s := &Store{db: sqlDB}
	if err := s.migrate(); err != nil {
		_ = sqlDB.Close()
		return nil, fmt.Errorf("migrate sqlite: %w", err)
	}
	return s, nil
}

// Close closes the underlying SQLite connection.
func (s *Store) Close() error {
	if s == nil || s.db == nil {
		return nil
	}
	return s.db.Close()
}

func (s *Store) migrate() error {
	const schema = `
CREATE TABLE IF NOT EXISTS paired_devices (
	device_id TEXT PRIMARY KEY,
	device_name TEXT NOT NULL,
	isolated_root TEXT NOT NULL,
	token_hash TEXT NOT NULL,
	public_fingerprint TEXT NOT NULL DEFAULT '',
	revoked INTEGER NOT NULL DEFAULT 0,
	created_at_ms INTEGER NOT NULL,
	last_seen_at_ms INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS transfer_sessions (
	session_id TEXT PRIMARY KEY,
	device_id TEXT NOT NULL,
	relative_path TEXT NOT NULL,
	total_bytes INTEGER NOT NULL,
	committed_offset INTEGER NOT NULL DEFAULT 0,
	wire_bytes INTEGER NOT NULL DEFAULT 0,
	compression TEXT NOT NULL DEFAULT 'RAW',
	expected_sha256 TEXT NOT NULL DEFAULT '',
	staging_path TEXT NOT NULL,
	conflict_policy TEXT NOT NULL DEFAULT 'SKIP_IDENTICAL',
	capture_epoch_ms INTEGER NOT NULL DEFAULT 0,
	mtime_epoch_ms INTEGER NOT NULL DEFAULT 0,
	transport TEXT NOT NULL DEFAULT 'WIFI',
	transport_history TEXT NOT NULL DEFAULT '[]',
	failover_count INTEGER NOT NULL DEFAULT 0,
	status TEXT NOT NULL DEFAULT 'ACTIVE',
	resolved_path TEXT NOT NULL DEFAULT '',
	created_at_ms INTEGER NOT NULL,
	updated_at_ms INTEGER NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_sessions_device ON transfer_sessions(device_id, status);

CREATE TABLE IF NOT EXISTS drop_queue (
	drop_id TEXT PRIMARY KEY,
	source_path TEXT NOT NULL,
	filename TEXT NOT NULL,
	target_device_id TEXT NOT NULL,
	size_bytes INTEGER NOT NULL,
	mime_type TEXT NOT NULL DEFAULT 'application/octet-stream',
	sha256 TEXT NOT NULL,
	mtime_epoch_ms INTEGER NOT NULL DEFAULT 0,
	status TEXT NOT NULL DEFAULT 'QUEUED',
	relocated_path TEXT NOT NULL DEFAULT '',
	saved_path TEXT NOT NULL DEFAULT '',
	created_at_ms INTEGER NOT NULL,
	updated_at_ms INTEGER NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_drop_target_status ON drop_queue(target_device_id, status);

CREATE TABLE IF NOT EXISTS audit_logs (
	id INTEGER PRIMARY KEY AUTOINCREMENT,
	session_id TEXT NOT NULL DEFAULT '',
	device_id TEXT NOT NULL DEFAULT '',
	direction TEXT NOT NULL,
	relative_path TEXT NOT NULL DEFAULT '',
	transport TEXT NOT NULL DEFAULT 'WIFI',
	failover_count INTEGER NOT NULL DEFAULT 0,
	raw_bytes INTEGER NOT NULL DEFAULT 0,
	wire_bytes INTEGER NOT NULL DEFAULT 0,
	compression TEXT NOT NULL DEFAULT 'RAW',
	sha256 TEXT NOT NULL DEFAULT '',
	status TEXT NOT NULL,
	message TEXT NOT NULL DEFAULT '',
	created_at_ms INTEGER NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_audit_created ON audit_logs(created_at_ms DESC);

CREATE TABLE IF NOT EXISTS settings (
	key TEXT PRIMARY KEY,
	value TEXT NOT NULL,
	updated_at_ms INTEGER NOT NULL
);

-- V2-ready tables
CREATE TABLE IF NOT EXISTS checksum_manifest (
	id INTEGER PRIMARY KEY AUTOINCREMENT,
	device_id TEXT NOT NULL,
	resolved_path TEXT NOT NULL UNIQUE,
	sha256 TEXT NOT NULL,
	size_bytes INTEGER NOT NULL,
	last_verified_ms INTEGER NOT NULL,
	status TEXT NOT NULL DEFAULT 'VERIFIED'
);

CREATE TABLE IF NOT EXISTS webhooks (
	id TEXT PRIMARY KEY,
	name TEXT NOT NULL,
	target_type TEXT NOT NULL,
	endpoint_url TEXT NOT NULL,
	secret TEXT NOT NULL DEFAULT '',
	events_json TEXT NOT NULL DEFAULT '[]',
	enabled INTEGER NOT NULL DEFAULT 0,
	updated_at_ms INTEGER NOT NULL
);
`
	_, err := s.db.Exec(schema)
	return err
}

// --- Paired Devices ---

func (s *Store) UpsertPairedDevice(d PairedDevice) error {
	now := time.Now().UnixMilli()
	if d.CreatedAtMs == 0 {
		d.CreatedAtMs = now
	}
	if d.LastSeenAtMs == 0 {
		d.LastSeenAtMs = now
	}
	revokedInt := 0
	if d.Revoked {
		revokedInt = 1
	}
	_, err := s.db.Exec(`
		INSERT INTO paired_devices (device_id, device_name, isolated_root, token_hash, public_fingerprint, revoked, created_at_ms, last_seen_at_ms)
		VALUES (?, ?, ?, ?, ?, ?, ?, ?)
		ON CONFLICT(device_id) DO UPDATE SET
			device_name = excluded.device_name,
			isolated_root = excluded.isolated_root,
			token_hash = excluded.token_hash,
			public_fingerprint = excluded.public_fingerprint,
			revoked = excluded.revoked,
			last_seen_at_ms = excluded.last_seen_at_ms
	`, d.DeviceID, d.DeviceName, d.IsolatedRoot, d.TokenHash, d.PublicFingerprint, revokedInt, d.CreatedAtMs, d.LastSeenAtMs)
	return err
}

func (s *Store) GetPairedDeviceByTokenHash(tokenHash string) (*PairedDevice, error) {
	row := s.db.QueryRow(`
		SELECT device_id, device_name, isolated_root, token_hash, public_fingerprint, revoked, created_at_ms, last_seen_at_ms
		FROM paired_devices
		WHERE token_hash = ?
	`, tokenHash)
	var d PairedDevice
	var revoked int
	if err := row.Scan(&d.DeviceID, &d.DeviceName, &d.IsolatedRoot, &d.TokenHash, &d.PublicFingerprint, &revoked, &d.CreatedAtMs, &d.LastSeenAtMs); err != nil {
		if errors.Is(err, sql.ErrNoRows) {
			return nil, nil
		}
		return nil, err
	}
	d.Revoked = revoked != 0
	return &d, nil
}

func (s *Store) GetPairedDevice(deviceID string) (*PairedDevice, error) {
	row := s.db.QueryRow(`
		SELECT device_id, device_name, isolated_root, token_hash, public_fingerprint, revoked, created_at_ms, last_seen_at_ms
		FROM paired_devices
		WHERE device_id = ?
	`, deviceID)
	var d PairedDevice
	var revoked int
	if err := row.Scan(&d.DeviceID, &d.DeviceName, &d.IsolatedRoot, &d.TokenHash, &d.PublicFingerprint, &revoked, &d.CreatedAtMs, &d.LastSeenAtMs); err != nil {
		if errors.Is(err, sql.ErrNoRows) {
			return nil, nil
		}
		return nil, err
	}
	d.Revoked = revoked != 0
	return &d, nil
}

func (s *Store) ListPairedDevices() ([]PairedDevice, error) {
	rows, err := s.db.Query(`
		SELECT device_id, device_name, isolated_root, token_hash, public_fingerprint, revoked, created_at_ms, last_seen_at_ms
		FROM paired_devices
		ORDER BY created_at_ms DESC
	`)
	if err != nil {
		return nil, err
	}
	defer rows.Close()

	devices := make([]PairedDevice, 0)
	for rows.Next() {
		var d PairedDevice
		var revoked int
		if err := rows.Scan(&d.DeviceID, &d.DeviceName, &d.IsolatedRoot, &d.TokenHash, &d.PublicFingerprint, &revoked, &d.CreatedAtMs, &d.LastSeenAtMs); err != nil {
			return nil, err
		}
		d.Revoked = revoked != 0
		devices = append(devices, d)
	}
	return devices, rows.Err()
}

func (s *Store) RevokePairedDevice(deviceID string) error {
	_, err := s.db.Exec(`UPDATE paired_devices SET revoked = 1 WHERE device_id = ?`, deviceID)
	return err
}

func (s *Store) TouchPairedDevice(deviceID string) error {
	_, err := s.db.Exec(`UPDATE paired_devices SET last_seen_at_ms = ? WHERE device_id = ?`, time.Now().UnixMilli(), deviceID)
	return err
}

// --- Transfer Sessions ---

func (s *Store) UpsertTransferSession(ts TransferSession) error {
	now := time.Now().UnixMilli()
	if ts.CreatedAtMs == 0 {
		ts.CreatedAtMs = now
	}
	ts.UpdatedAtMs = now
	if ts.TransportHistory == "" {
		ts.TransportHistory = "[]"
	}
	_, err := s.db.Exec(`
		INSERT INTO transfer_sessions (
			session_id, device_id, relative_path, total_bytes, committed_offset, wire_bytes,
			compression, expected_sha256, staging_path, conflict_policy, capture_epoch_ms,
			mtime_epoch_ms, transport, transport_history, failover_count, status, resolved_path,
			created_at_ms, updated_at_ms
		) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
		ON CONFLICT(session_id) DO UPDATE SET
			committed_offset = excluded.committed_offset,
			wire_bytes = excluded.wire_bytes,
			compression = excluded.compression,
			expected_sha256 = excluded.expected_sha256,
			capture_epoch_ms = excluded.capture_epoch_ms,
			mtime_epoch_ms = excluded.mtime_epoch_ms,
			transport = excluded.transport,
			transport_history = excluded.transport_history,
			failover_count = excluded.failover_count,
			status = excluded.status,
			resolved_path = excluded.resolved_path,
			updated_at_ms = excluded.updated_at_ms
	`, ts.SessionID, ts.DeviceID, ts.RelativePath, ts.TotalBytes, ts.CommittedOffset, ts.WireBytes,
		ts.Compression, ts.ExpectedSHA256, ts.StagingPath, ts.ConflictPolicy, ts.CaptureEpochMs,
		ts.MtimeEpochMs, ts.Transport, ts.TransportHistory, ts.FailoverCount, ts.Status, ts.ResolvedPath,
		ts.CreatedAtMs, ts.UpdatedAtMs)
	return err
}

func (s *Store) GetTransferSession(sessionID string) (*TransferSession, error) {
	row := s.db.QueryRow(`
		SELECT session_id, device_id, relative_path, total_bytes, committed_offset, wire_bytes,
			compression, expected_sha256, staging_path, conflict_policy, capture_epoch_ms,
			mtime_epoch_ms, transport, transport_history, failover_count, status, resolved_path,
			created_at_ms, updated_at_ms
		FROM transfer_sessions
		WHERE session_id = ?
	`, sessionID)
	var ts TransferSession
	if err := row.Scan(
		&ts.SessionID, &ts.DeviceID, &ts.RelativePath, &ts.TotalBytes, &ts.CommittedOffset, &ts.WireBytes,
		&ts.Compression, &ts.ExpectedSHA256, &ts.StagingPath, &ts.ConflictPolicy, &ts.CaptureEpochMs,
		&ts.MtimeEpochMs, &ts.Transport, &ts.TransportHistory, &ts.FailoverCount, &ts.Status, &ts.ResolvedPath,
		&ts.CreatedAtMs, &ts.UpdatedAtMs,
	); err != nil {
		if errors.Is(err, sql.ErrNoRows) {
			return nil, nil
		}
		return nil, err
	}
	return &ts, nil
}

func (s *Store) UpdateSessionProgress(sessionID string, committedOffset, wireBytes int64, transport string, failoverDelta int64, transportHistory string) error {
	_, err := s.db.Exec(`
		UPDATE transfer_sessions
		SET committed_offset = ?, wire_bytes = ?, transport = ?, failover_count = failover_count + ?, transport_history = ?, updated_at_ms = ?
		WHERE session_id = ?
	`, committedOffset, wireBytes, transport, failoverDelta, transportHistory, time.Now().UnixMilli(), sessionID)
	return err
}

func (s *Store) UpdateSessionStatus(sessionID, status, resolvedPath string) error {
	_, err := s.db.Exec(`
		UPDATE transfer_sessions
		SET status = ?, resolved_path = ?, updated_at_ms = ?
		WHERE session_id = ?
	`, status, resolvedPath, time.Now().UnixMilli(), sessionID)
	return err
}

func (s *Store) ListActiveSessions() ([]TransferSession, error) {
	rows, err := s.db.Query(`
		SELECT session_id, device_id, relative_path, total_bytes, committed_offset, wire_bytes,
			compression, expected_sha256, staging_path, conflict_policy, capture_epoch_ms,
			mtime_epoch_ms, transport, transport_history, failover_count, status, resolved_path,
			created_at_ms, updated_at_ms
		FROM transfer_sessions
		WHERE status = 'ACTIVE'
		ORDER BY updated_at_ms DESC
	`)
	if err != nil {
		return nil, err
	}
	defer rows.Close()

	sessions := make([]TransferSession, 0)
	for rows.Next() {
		var ts TransferSession
		if err := rows.Scan(
			&ts.SessionID, &ts.DeviceID, &ts.RelativePath, &ts.TotalBytes, &ts.CommittedOffset, &ts.WireBytes,
			&ts.Compression, &ts.ExpectedSHA256, &ts.StagingPath, &ts.ConflictPolicy, &ts.CaptureEpochMs,
			&ts.MtimeEpochMs, &ts.Transport, &ts.TransportHistory, &ts.FailoverCount, &ts.Status, &ts.ResolvedPath,
			&ts.CreatedAtMs, &ts.UpdatedAtMs,
		); err != nil {
			return nil, err
		}
		sessions = append(sessions, ts)
	}
	return sessions, rows.Err()
}

// --- Drop Queue ---

func (s *Store) InsertDrop(item DropItem) error {
	now := time.Now().UnixMilli()
	if item.CreatedAtMs == 0 {
		item.CreatedAtMs = now
	}
	item.UpdatedAtMs = now
	_, err := s.db.Exec(`
		INSERT INTO drop_queue (
			drop_id, source_path, filename, target_device_id, size_bytes, mime_type,
			sha256, mtime_epoch_ms, status, relocated_path, saved_path, created_at_ms, updated_at_ms
		) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
	`, item.DropID, item.SourcePath, item.Filename, item.TargetDevID, item.SizeBytes, item.MimeType,
		item.SHA256, item.MtimeEpochMs, item.Status, item.RelocatedPath, item.SavedPath, item.CreatedAtMs, item.UpdatedAtMs)
	return err
}

func (s *Store) GetDrop(dropID string) (*DropItem, error) {
	row := s.db.QueryRow(`
		SELECT drop_id, source_path, filename, target_device_id, size_bytes, mime_type,
			sha256, mtime_epoch_ms, status, relocated_path, saved_path, created_at_ms, updated_at_ms
		FROM drop_queue
		WHERE drop_id = ?
	`, dropID)
	var item DropItem
	if err := row.Scan(
		&item.DropID, &item.SourcePath, &item.Filename, &item.TargetDevID, &item.SizeBytes, &item.MimeType,
		&item.SHA256, &item.MtimeEpochMs, &item.Status, &item.RelocatedPath, &item.SavedPath, &item.CreatedAtMs, &item.UpdatedAtMs,
	); err != nil {
		if errors.Is(err, sql.ErrNoRows) {
			return nil, nil
		}
		return nil, err
	}
	return &item, nil
}

func (s *Store) ListPendingDropsForDevice(deviceID string) ([]DropItem, error) {
	rows, err := s.db.Query(`
		SELECT drop_id, source_path, filename, target_device_id, size_bytes, mime_type,
			sha256, mtime_epoch_ms, status, relocated_path, saved_path, created_at_ms, updated_at_ms
		FROM drop_queue
		WHERE (target_device_id = ? OR target_device_id = '*') AND status IN ('QUEUED', 'SENDING')
		ORDER BY created_at_ms ASC
	`, deviceID)
	if err != nil {
		return nil, err
	}
	defer rows.Close()

	items := make([]DropItem, 0)
	for rows.Next() {
		var item DropItem
		if err := rows.Scan(
			&item.DropID, &item.SourcePath, &item.Filename, &item.TargetDevID, &item.SizeBytes, &item.MimeType,
			&item.SHA256, &item.MtimeEpochMs, &item.Status, &item.RelocatedPath, &item.SavedPath, &item.CreatedAtMs, &item.UpdatedAtMs,
		); err != nil {
			return nil, err
		}
		items = append(items, item)
	}
	return items, rows.Err()
}

func (s *Store) ListDrops(deviceID string) ([]DropItem, error) {
	var (
		rows *sql.Rows
		err  error
	)
	if deviceID == "" {
		rows, err = s.db.Query(`
			SELECT drop_id, source_path, filename, target_device_id, size_bytes, mime_type,
				sha256, mtime_epoch_ms, status, relocated_path, saved_path, created_at_ms, updated_at_ms
			FROM drop_queue
			ORDER BY created_at_ms DESC
		`)
	} else {
		rows, err = s.db.Query(`
			SELECT drop_id, source_path, filename, target_device_id, size_bytes, mime_type,
				sha256, mtime_epoch_ms, status, relocated_path, saved_path, created_at_ms, updated_at_ms
			FROM drop_queue
			WHERE target_device_id = ? OR target_device_id = '*'
			ORDER BY created_at_ms DESC
		`, deviceID)
	}
	if err != nil {
		return nil, err
	}
	defer rows.Close()

	items := make([]DropItem, 0)
	for rows.Next() {
		var item DropItem
		if err := rows.Scan(
			&item.DropID, &item.SourcePath, &item.Filename, &item.TargetDevID, &item.SizeBytes, &item.MimeType,
			&item.SHA256, &item.MtimeEpochMs, &item.Status, &item.RelocatedPath, &item.SavedPath, &item.CreatedAtMs, &item.UpdatedAtMs,
		); err != nil {
			return nil, err
		}
		items = append(items, item)
	}
	return items, rows.Err()
}

func (s *Store) UpdateDropStatus(dropID, status, relocatedPath, savedPath string) error {
	_, err := s.db.Exec(`
		UPDATE drop_queue
		SET status = ?, relocated_path = ?, saved_path = ?, updated_at_ms = ?
		WHERE drop_id = ?
	`, status, relocatedPath, savedPath, time.Now().UnixMilli(), dropID)
	return err
}

// --- Audit Logs & Analytics ---

func (s *Store) InsertAuditLog(entry AuditLog) error {
	if entry.CreatedAtMs == 0 {
		entry.CreatedAtMs = time.Now().UnixMilli()
	}
	_, err := s.db.Exec(`
		INSERT INTO audit_logs (
			session_id, device_id, direction, relative_path, transport, failover_count,
			raw_bytes, wire_bytes, compression, sha256, status, message, created_at_ms
		) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
	`, entry.SessionID, entry.DeviceID, entry.Direction, entry.RelativePath, entry.Transport, entry.FailoverCount,
		entry.RawBytes, entry.WireBytes, entry.Compression, entry.SHA256, entry.Status, entry.Message, entry.CreatedAtMs)
	return err
}

func (s *Store) ListAuditLogs(limit int) ([]AuditLog, error) {
	if limit <= 0 || limit > 1000 {
		limit = 200
	}
	rows, err := s.db.Query(`
		SELECT id, session_id, device_id, direction, relative_path, transport, failover_count,
			raw_bytes, wire_bytes, compression, sha256, status, message, created_at_ms
		FROM audit_logs
		ORDER BY created_at_ms DESC
		LIMIT ?
	`, limit)
	if err != nil {
		return nil, err
	}
	defer rows.Close()

	logs := make([]AuditLog, 0)
	for rows.Next() {
		var l AuditLog
		if err := rows.Scan(
			&l.ID, &l.SessionID, &l.DeviceID, &l.Direction, &l.RelativePath, &l.Transport, &l.FailoverCount,
			&l.RawBytes, &l.WireBytes, &l.Compression, &l.SHA256, &l.Status, &l.Message, &l.CreatedAtMs,
		); err != nil {
			return nil, err
		}
		logs = append(logs, l)
	}
	return logs, rows.Err()
}

func (s *Store) GetAuditSummary() (AuditSummary, error) {
	var summary AuditSummary
	row := s.db.QueryRow(`
		SELECT
			COUNT(*),
			COALESCE(SUM(raw_bytes), 0),
			COALESCE(SUM(wire_bytes), 0),
			COALESCE(SUM(failover_count), 0)
		FROM audit_logs
		WHERE status = 'VERIFIED' OR status = 'DELIVERED'
	`)
	if err := row.Scan(&summary.TotalTransfers, &summary.TotalRawBytes, &summary.TotalWireBytes, &summary.FailoverCount); err != nil {
		return summary, err
	}
	if summary.TotalRawBytes > summary.TotalWireBytes {
		summary.ZstdSavedBytes = summary.TotalRawBytes - summary.TotalWireBytes
	}
	if summary.TotalRawBytes > 0 {
		summary.ZstdSavingsRatio = float64(summary.ZstdSavedBytes) / float64(summary.TotalRawBytes)
	}
	_ = s.db.QueryRow(`SELECT COUNT(*) FROM drop_queue WHERE status = 'DELIVERED'`).Scan(&summary.DeliveredDrops)
	return summary, nil
}

// --- Settings ---

func (s *Store) GetSetting(key string) (string, bool, error) {
	var val string
	err := s.db.QueryRow(`SELECT value FROM settings WHERE key = ?`, key).Scan(&val)
	if errors.Is(err, sql.ErrNoRows) {
		return "", false, nil
	}
	if err != nil {
		return "", false, err
	}
	return val, true, nil
}

func (s *Store) SetSetting(key, value string) error {
	_, err := s.db.Exec(`
		INSERT INTO settings (key, value, updated_at_ms)
		VALUES (?, ?, ?)
		ON CONFLICT(key) DO UPDATE SET value = excluded.value, updated_at_ms = excluded.updated_at_ms
	`, key, value, time.Now().UnixMilli())
	return err
}

// --- V2-Ready: Checksum Manifest & Webhooks ---

func (s *Store) UpsertChecksumManifest(entry ChecksumManifestEntry) error {
	if entry.LastVerifiedMs == 0 {
		entry.LastVerifiedMs = time.Now().UnixMilli()
	}
	if entry.Status == "" {
		entry.Status = "VERIFIED"
	}
	_, err := s.db.Exec(`
		INSERT INTO checksum_manifest (device_id, resolved_path, sha256, size_bytes, last_verified_ms, status)
		VALUES (?, ?, ?, ?, ?, ?)
		ON CONFLICT(resolved_path) DO UPDATE SET
			sha256 = excluded.sha256,
			size_bytes = excluded.size_bytes,
			last_verified_ms = excluded.last_verified_ms,
			status = excluded.status
	`, entry.DeviceID, entry.ResolvedPath, entry.SHA256, entry.SizeBytes, entry.LastVerifiedMs, entry.Status)
	return err
}

func (s *Store) ListChecksumManifest(deviceID string) ([]ChecksumManifestEntry, error) {
	var (
		rows *sql.Rows
		err  error
	)
	if deviceID == "" {
		rows, err = s.db.Query(`SELECT id, device_id, resolved_path, sha256, size_bytes, last_verified_ms, status FROM checksum_manifest ORDER BY last_verified_ms DESC`)
	} else {
		rows, err = s.db.Query(`SELECT id, device_id, resolved_path, sha256, size_bytes, last_verified_ms, status FROM checksum_manifest WHERE device_id = ? ORDER BY last_verified_ms DESC`, deviceID)
	}
	if err != nil {
		return nil, err
	}
	defer rows.Close()

	entries := make([]ChecksumManifestEntry, 0)
	for rows.Next() {
		var e ChecksumManifestEntry
		if err := rows.Scan(&e.ID, &e.DeviceID, &e.ResolvedPath, &e.SHA256, &e.SizeBytes, &e.LastVerifiedMs, &e.Status); err != nil {
			return nil, err
		}
		entries = append(entries, e)
	}
	return entries, rows.Err()
}

func (s *Store) UpsertWebhook(cfg WebhookConfig) error {
	eventsJSON, err := json.Marshal(cfg.Events)
	if err != nil {
		return err
	}
	enabledInt := 0
	if cfg.Enabled {
		enabledInt = 1
	}
	cfg.UpdatedAtMs = time.Now().UnixMilli()
	_, err = s.db.Exec(`
		INSERT INTO webhooks (id, name, target_type, endpoint_url, secret, events_json, enabled, updated_at_ms)
		VALUES (?, ?, ?, ?, ?, ?, ?, ?)
		ON CONFLICT(id) DO UPDATE SET
			name = excluded.name,
			target_type = excluded.target_type,
			endpoint_url = excluded.endpoint_url,
			secret = excluded.secret,
			events_json = excluded.events_json,
			enabled = excluded.enabled,
			updated_at_ms = excluded.updated_at_ms
	`, cfg.ID, cfg.Name, cfg.TargetType, cfg.EndpointURL, cfg.Secret, string(eventsJSON), enabledInt, cfg.UpdatedAtMs)
	return err
}

func (s *Store) ListWebhooks() ([]WebhookConfig, error) {
	rows, err := s.db.Query(`SELECT id, name, target_type, endpoint_url, secret, events_json, enabled, updated_at_ms FROM webhooks ORDER BY updated_at_ms DESC`)
	if err != nil {
		return nil, err
	}
	defer rows.Close()

	list := make([]WebhookConfig, 0)
	for rows.Next() {
		var cfg WebhookConfig
		var eventsJSON string
		var enabled int
		if err := rows.Scan(&cfg.ID, &cfg.Name, &cfg.TargetType, &cfg.EndpointURL, &cfg.Secret, &eventsJSON, &enabled, &cfg.UpdatedAtMs); err != nil {
			return nil, err
		}
		cfg.Enabled = enabled != 0
		_ = json.Unmarshal([]byte(eventsJSON), &cfg.Events)
		if cfg.Events == nil {
			cfg.Events = []string{}
		}
		list = append(list, cfg)
	}
	return list, rows.Err()
}
