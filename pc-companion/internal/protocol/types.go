package protocol

// Canonical protocol constants matching shared-protocol/openapi.yaml (#8).
const (
	MDNSServiceType  = "_c7c9d5._tcp."
	DefaultHTTPSPort = 8443
	DefaultUSBPort   = 8443
	AppVersion       = "1.0.0"
	ProtocolVersion  = "1.0.0"
	MaxChunkSize     = 4 * 1024 * 1024 // 4 MiB

	HeaderChunkCompression = "X-Chunk-Compression"
	HeaderChunkRawSize     = "X-Chunk-Raw-Size"
	HeaderTransport        = "X-Transport"

	HeaderDropSHA256   = "X-Drop-Sha256"
	HeaderDropMtimeMs  = "X-Drop-Mtime-Ms"
	HeaderDropFilename = "X-Drop-Filename"
	HeaderDropMime     = "X-Drop-Mime"

	CompressionRaw  = "RAW"
	CompressionZstd = "ZSTD"

	TransportWiFi   = "WIFI"
	TransportUSBADB = "USB_ADB"

	ConflictSkipIdentical = "SKIP_IDENTICAL"
	ConflictAutoRename    = "AUTO_RENAME"
	ConflictKeepNewer     = "KEEP_NEWER"

	SessionStatusActive    = "ACTIVE"
	SessionStatusCommitted = "COMMITTED"
	SessionStatusAborted   = "ABORTED"

	DropStatusQueued    = "QUEUED"
	DropStatusSending   = "SENDING"
	DropStatusDelivered = "DELIVERED"
)

// CapabilitiesV1 lists active Milestone V1 capabilities.
type CapabilitiesV1 struct {
	ChunkedSync      bool `json:"chunkedSync"`
	AdaptiveZstd     bool `json:"adaptiveZstd"`
	WifiUsbFailover  bool `json:"wifiUsbFailover"`
	QuickDrop        bool `json:"quickDrop"`
	TimestampRestore bool `json:"timestampRestore"`
}

// CapabilitiesV2 lists V2-ready extensibility flags.
type CapabilitiesV2 struct {
	HardlinkDualViews bool `json:"hardlinkDualViews"`
	BurstGrouping     bool `json:"burstGrouping"`
	HeicPreviews      bool `json:"heicPreviews"`
	SecondaryMirror   bool `json:"secondaryMirror"`
	BitRotVerifier    bool `json:"bitRotVerifier"`
	Webhooks          bool `json:"webhooks"`
	VersionArchiving  bool `json:"versionArchiving"`
	Aes256GcmVault    bool `json:"aes256GcmVault"`
	OfflineGeoTagging bool `json:"offlineGeoTagging"`
}

// Capabilities advertises V1 active features and V2-ready extensibility flags.
type Capabilities struct {
	V1 CapabilitiesV1 `json:"v1"`
	V2 CapabilitiesV2 `json:"v2"`
}

// DefaultCapabilities returns the standard Milestone V1 capability profile.
func DefaultCapabilities() Capabilities {
	return Capabilities{
		V1: CapabilitiesV1{
			ChunkedSync:      true,
			AdaptiveZstd:     true,
			WifiUsbFailover:  true,
			QuickDrop:        true,
			TimestampRestore: true,
		},
		V2: CapabilitiesV2{
			HardlinkDualViews: false,
			BurstGrouping:     false,
			HeicPreviews:      false,
			SecondaryMirror:   false,
			BitRotVerifier:    false,
			Webhooks:          false,
			VersionArchiving:  false,
			Aes256GcmVault:    false,
			OfflineGeoTagging: false,
		},
	}
}

// HealthResponse is returned by GET /api/v1/health.
type HealthResponse struct {
	HubID           string       `json:"hubId"`
	HubName         string       `json:"hubName"`
	Version         string       `json:"version"`
	ProtocolVersion string       `json:"protocolVersion"`
	Status          string       `json:"status"`
	Capabilities    Capabilities `json:"capabilities"`
}

// PairClaimRequest is sent to POST /api/v1/pair/claim.
type PairClaimRequest struct {
	Nonce      string `json:"nonce"`
	DeviceID   string `json:"deviceId"`
	DeviceName string `json:"deviceName"`
}

// PairClaimResponse is returned by POST /api/v1/pair/claim.
type PairClaimResponse struct {
	DeviceToken  string `json:"deviceToken"`
	HubID        string `json:"hubId"`
	HubName      string `json:"hubName"`
	IsolatedRoot string `json:"isolatedRoot"`
}

// SessionInitRequest is sent to POST /api/v1/sessions/init.
type SessionInitRequest struct {
	SessionID      string `json:"sessionId"`
	RelativePath   string `json:"relativePath"`
	TotalBytes     int64  `json:"totalBytes"`
	Compression    string `json:"compression"`
	ExpectedSHA256 string `json:"expectedSha256"`
	CaptureEpochMs int64  `json:"captureEpochMs"`
	MtimeEpochMs   int64  `json:"mtimeEpochMs"`
	ConflictPolicy string `json:"conflictPolicy"`
	Transport      string `json:"transport"`
}

// SessionInitResponse is returned by POST /api/v1/sessions/init.
type SessionInitResponse struct {
	SessionID       string `json:"sessionId"`
	CommittedOffset int64  `json:"committedOffset"`
	Status          string `json:"status"`
}

// SessionStatusResponse is returned by GET /api/v1/sessions/{sessionId}/status.
type SessionStatusResponse struct {
	SessionID       string `json:"sessionId"`
	CommittedOffset int64  `json:"committedOffset"`
	TotalBytes      int64  `json:"totalBytes"`
	Status          string `json:"status"`
	Transport       string `json:"transport"`
}

// ChunkUploadResponse is returned by PUT /api/v1/sessions/{sessionId}/chunks/{offset}.
type ChunkUploadResponse struct {
	SessionID       string `json:"sessionId"`
	CommittedOffset int64  `json:"committedOffset"`
	RawBytes        int64  `json:"rawBytes"`
	WireBytes       int64  `json:"wireBytes"`
}

// SessionCommitRequest is sent to POST /api/v1/sessions/{sessionId}/commit.
type SessionCommitRequest struct {
	ExpectedSHA256 string `json:"expectedSha256"`
	CaptureEpochMs int64  `json:"captureEpochMs"`
	MtimeEpochMs   int64  `json:"mtimeEpochMs"`
}

// SessionCommitResponse is returned by POST /api/v1/sessions/{sessionId}/commit.
type SessionCommitResponse struct {
	Verified     bool   `json:"verified"`
	ResolvedPath string `json:"resolvedPath"`
	RawBytes     int64  `json:"rawBytes"`
	WireBytes    int64  `json:"wireBytes"`
}

// SessionAbortRequest is optionally sent to POST /api/v1/sessions/{sessionId}/abort.
type SessionAbortRequest struct {
	Reason string `json:"reason,omitempty"`
}

// SessionAbortResponse is returned by POST /api/v1/sessions/{sessionId}/abort.
type SessionAbortResponse struct {
	SessionID      string `json:"sessionId"`
	Status         string `json:"status"`
	StagingCleaned bool   `json:"stagingCleaned"`
}

// FailoverSignalRequest is sent to POST /api/v1/failover/signal.
type FailoverSignalRequest struct {
	SessionID       string `json:"sessionId"`
	TargetTransport string `json:"targetTransport"`
	USBPort         int    `json:"usbPort"`
	Reason          string `json:"reason,omitempty"`
}

// FailoverSignalResponse is returned by POST /api/v1/failover/signal.
type FailoverSignalResponse struct {
	Accepted        bool   `json:"accepted"`
	SessionID       string `json:"sessionId"`
	TargetTransport string `json:"targetTransport"`
	USBPort         int    `json:"usbPort"`
	CommittedOffset int64  `json:"committedOffset"`
}

// PendingDropItem describes a single PC -> Phone queued drop.
type PendingDropItem struct {
	DropID           string `json:"dropId"`
	Filename         string `json:"filename"`
	MimeType         string `json:"mimeType"`
	SizeBytes        int64  `json:"sizeBytes"`
	SHA256           string `json:"sha256"`
	MtimeEpochMs     int64  `json:"mtimeEpochMs"`
	Status           string `json:"status"`
	CreatedAtEpochMs int64  `json:"createdAtEpochMs"`
}

// PendingDropsResponse is returned by GET /api/v1/drops/pending.
type PendingDropsResponse struct {
	Drops []PendingDropItem `json:"drops"`
}

// DropAckRequest is sent to POST /api/v1/drops/{dropId}/ack.
type DropAckRequest struct {
	Status         string `json:"status"`
	SavedPath      string `json:"savedPath"`
	VerifiedSHA256 string `json:"verifiedSha256"`
}

// DropAckResponse is returned by POST /api/v1/drops/{dropId}/ack.
type DropAckResponse struct {
	DropID        string `json:"dropId"`
	Status        string `json:"status"`
	Acknowledged  bool   `json:"acknowledged"`
	RelocatedPath string `json:"relocatedPath,omitempty"`
}

// AuditSummaryResponse is returned by GET /api/v1/audit/summary.
type AuditSummaryResponse struct {
	TotalTransfers     int64 `json:"totalTransfers"`
	TotalFilesVerified int64 `json:"totalFilesVerified"`
	TotalRawBytes      int64 `json:"totalRawBytes"`
	TotalWireBytes     int64 `json:"totalWireBytes"`
	ZstdBytesSaved     int64 `json:"zstdBytesSaved"`
	FailoverCount      int64 `json:"failoverCount"`
	DropsDelivered     int64 `json:"dropsDelivered"`
}

// ErrorResponse is the standard JSON error payload matching shared-protocol.
type ErrorResponse struct {
	Error   string         `json:"error"`
	Message string         `json:"message"`
	Details map[string]any `json:"details,omitempty"`
}
