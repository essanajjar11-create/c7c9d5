package server

import (
	"bytes"
	"crypto/sha256"
	"encoding/hex"
	"encoding/json"
	"fmt"
	"io"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"strconv"
	"strings"
	"testing"
	"time"

	"github.com/c7c9d5/pc-companion/internal/db"
	"github.com/c7c9d5/pc-companion/internal/dropzone"
	"github.com/c7c9d5/pc-companion/internal/protocol"
	"github.com/c7c9d5/pc-companion/internal/security"
	"github.com/klauspost/compress/zstd"
)

type recordingEmitter struct {
	events []string
}

func (r *recordingEmitter) Emit(eventName string, _ any) {
	r.events = append(r.events, eventName)
}

func setupTestServer(t *testing.T) (*Server, *db.Store, *security.Manager, *recordingEmitter, string) {
	t.Helper()
	tmp := t.TempDir()
	store, err := db.Open(filepath.Join(tmp, "test.sqlite"))
	if err != nil {
		t.Fatalf("db.Open: %v", err)
	}
	t.Cleanup(func() { _ = store.Close() })

	sec, err := security.NewManager(filepath.Join(tmp, "certs"))
	if err != nil {
		t.Fatalf("security.NewManager: %v", err)
	}

	emitter := &recordingEmitter{}
	srv, err := New(Config{
		HubID:             "hub_test01",
		HubName:           "Test Hub",
		ArchiveRoot:       filepath.Join(tmp, "archive"),
		StagingDir:        filepath.Join(tmp, "staging"),
		DropFolder:        filepath.Join(tmp, "Send_To_Phone"),
		RelocateSentDrops: true,
		ZstdLevel:         3,
	}, store, sec, emitter)
	if err != nil {
		t.Fatalf("server.New: %v", err)
	}
	return srv, store, sec, emitter, tmp
}

func pairTestDevice(t *testing.T, srv *Server, sec *security.Manager, devID, devName string) protocol.PairClaimResponse {
	t.Helper()
	nonce, _, err := sec.IssuePairingNonce(time.Minute)
	if err != nil {
		t.Fatalf("IssuePairingNonce: %v", err)
	}
	body, _ := json.Marshal(protocol.PairClaimRequest{
		Nonce:      nonce,
		DeviceID:   devID,
		DeviceName: devName,
	})
	req := httptest.NewRequest(http.MethodPost, "/api/v1/pair/claim", bytes.NewReader(body))
	rec := httptest.NewRecorder()
	srv.Handler().ServeHTTP(rec, req)
	if rec.Code != http.StatusOK {
		t.Fatalf("pair/claim status=%d body=%s", rec.Code, rec.Body.String())
	}
	var resp protocol.PairClaimResponse
	if err := json.Unmarshal(rec.Body.Bytes(), &resp); err != nil {
		t.Fatalf("decode pair response: %v", err)
	}
	return resp
}

func TestHealthAndPairingAndRevocation(t *testing.T) {
	srv, store, sec, _, _ := setupTestServer(t)

	// 1. Health endpoint
	req := httptest.NewRequest(http.MethodGet, "/api/v1/health", nil)
	rec := httptest.NewRecorder()
	srv.Handler().ServeHTTP(rec, req)
	if rec.Code != http.StatusOK {
		t.Fatalf("health status=%d", rec.Code)
	}
	var health protocol.HealthResponse
	if err := json.Unmarshal(rec.Body.Bytes(), &health); err != nil {
		t.Fatalf("decode health: %v", err)
	}
	if health.HubID != "hub_test01" || !health.Capabilities.V1.AdaptiveZstd || health.Status != "ok" {
		t.Fatalf("unexpected health response: %+v", health)
	}

	// 2. Pair device
	paired := pairTestDevice(t, srv, sec, "pixel9", "Pixel 9 Pro")
	if paired.DeviceToken == "" {
		t.Fatalf("expected non-empty deviceToken")
	}

	// 3. Authenticated audit summary succeeds
	req2 := httptest.NewRequest(http.MethodGet, "/api/v1/audit/summary", nil)
	req2.Header.Set("Authorization", "Bearer "+paired.DeviceToken)
	rec2 := httptest.NewRecorder()
	srv.Handler().ServeHTTP(rec2, req2)
	if rec2.Code != http.StatusOK {
		t.Fatalf("expected 200 for authenticated summary, got %d", rec2.Code)
	}

	// 4. Revoke device -> 403 Forbidden
	if err := store.RevokePairedDevice("pixel9"); err != nil {
		t.Fatalf("RevokePairedDevice: %v", err)
	}
	req3 := httptest.NewRequest(http.MethodGet, "/api/v1/audit/summary", nil)
	req3.Header.Set("Authorization", "Bearer "+paired.DeviceToken)
	rec3 := httptest.NewRecorder()
	srv.Handler().ServeHTTP(rec3, req3)
	if rec3.Code != http.StatusForbidden {
		t.Fatalf("expected 403 after revocation, got %d", rec3.Code)
	}
}

func TestChunkedZstdUploadFailoverAndTimestampRestore(t *testing.T) {
	srv, _, sec, emitter, _ := setupTestServer(t)
	paired := pairTestDevice(t, srv, sec, "pixel9", "Pixel 9 Pro")

	chunk1 := bytes.Repeat([]byte("RAW_DNG_SENSOR_BLOCK_0123456789_"), 1024)
	chunk2 := bytes.Repeat([]byte("SECOND_HALF_USB_ADB_FAILOVER_DATA_"), 1024)
	fullData := append(append([]byte{}, chunk1...), chunk2...)
	sum := sha256.Sum256(fullData)
	expectedSHA := hex.EncodeToString(sum[:])

	captureTime := time.Date(2025, 8, 15, 14, 30, 0, 0, time.UTC).UnixMilli()

	// 1. Init session over WIFI
	initBody, _ := json.Marshal(protocol.SessionInitRequest{
		SessionID:      "sess_zstd_failover_1",
		RelativePath:   "2025/08/IMG_0001.DNG",
		TotalBytes:     int64(len(fullData)),
		Compression:    protocol.CompressionZstd,
		ExpectedSHA256: expectedSHA,
		CaptureEpochMs: captureTime,
		MtimeEpochMs:   captureTime,
		ConflictPolicy: protocol.ConflictSkipIdentical,
		Transport:      protocol.TransportWiFi,
	})
	req := httptest.NewRequest(http.MethodPost, "/api/v1/sessions/init", bytes.NewReader(initBody))
	req.Header.Set("Authorization", "Bearer "+paired.DeviceToken)
	rec := httptest.NewRecorder()
	srv.Handler().ServeHTTP(rec, req)
	if rec.Code != http.StatusOK {
		t.Fatalf("sessions/init status=%d body=%s", rec.Code, rec.Body.String())
	}

	// 2. Upload Chunk 1 compressed with ZSTD over WIFI
	enc, err := zstd.NewWriter(nil)
	if err != nil {
		t.Fatalf("zstd.NewWriter: %v", err)
	}
	zstdChunk1 := enc.EncodeAll(chunk1, nil)
	zstdChunk2 := enc.EncodeAll(chunk2, nil)
	_ = enc.Close()

	reqC1 := httptest.NewRequest(http.MethodPut, "/api/v1/sessions/sess_zstd_failover_1/chunks/0", bytes.NewReader(zstdChunk1))
	reqC1.Header.Set("Authorization", "Bearer "+paired.DeviceToken)
	reqC1.Header.Set(protocol.HeaderChunkCompression, protocol.CompressionZstd)
	reqC1.Header.Set(protocol.HeaderChunkRawSize, strconv.Itoa(len(chunk1)))
	reqC1.Header.Set(protocol.HeaderTransport, protocol.TransportWiFi)
	recC1 := httptest.NewRecorder()
	srv.Handler().ServeHTTP(recC1, reqC1)
	if recC1.Code != http.StatusOK {
		t.Fatalf("chunk 1 status=%d body=%s", recC1.Code, recC1.Body.String())
	}

	// 3. Signal failover to USB_ADB and query status to confirm committedOffset
	sigBody, _ := json.Marshal(protocol.FailoverSignalRequest{
		SessionID:       "sess_zstd_failover_1",
		TargetTransport: protocol.TransportUSBADB,
		USBPort:         8443,
		Reason:          "USB cable connected",
	})
	reqSig := httptest.NewRequest(http.MethodPost, "/api/v1/failover/signal", bytes.NewReader(sigBody))
	reqSig.Header.Set("Authorization", "Bearer "+paired.DeviceToken)
	recSig := httptest.NewRecorder()
	srv.Handler().ServeHTTP(recSig, reqSig)
	if recSig.Code != http.StatusOK {
		t.Fatalf("failover/signal status=%d body=%s", recSig.Code, recSig.Body.String())
	}

	reqStat := httptest.NewRequest(http.MethodGet, "/api/v1/sessions/sess_zstd_failover_1/status", nil)
	reqStat.Header.Set("Authorization", "Bearer "+paired.DeviceToken)
	recStat := httptest.NewRecorder()
	srv.Handler().ServeHTTP(recStat, reqStat)
	var statResp protocol.SessionStatusResponse
	_ = json.Unmarshal(recStat.Body.Bytes(), &statResp)
	if statResp.CommittedOffset != int64(len(chunk1)) {
		t.Fatalf("committedOffset=%d want %d", statResp.CommittedOffset, len(chunk1))
	}

	// 4. Resume Chunk 2 over USB_ADB at exact committedOffset
	reqC2 := httptest.NewRequest(http.MethodPut, fmt.Sprintf("/api/v1/sessions/sess_zstd_failover_1/chunks/%d", statResp.CommittedOffset), bytes.NewReader(zstdChunk2))
	reqC2.Header.Set("Authorization", "Bearer "+paired.DeviceToken)
	reqC2.Header.Set(protocol.HeaderChunkCompression, protocol.CompressionZstd)
	reqC2.Header.Set(protocol.HeaderChunkRawSize, strconv.Itoa(len(chunk2)))
	reqC2.Header.Set(protocol.HeaderTransport, protocol.TransportUSBADB)
	recC2 := httptest.NewRecorder()
	srv.Handler().ServeHTTP(recC2, reqC2)
	if recC2.Code != http.StatusOK {
		t.Fatalf("chunk 2 status=%d body=%s", recC2.Code, recC2.Body.String())
	}

	// 5. Commit & verify SHA-256 + timestamp restoration + Zstd wire savings
	commitBody, _ := json.Marshal(protocol.SessionCommitRequest{
		ExpectedSHA256: expectedSHA,
		CaptureEpochMs: captureTime,
		MtimeEpochMs:   captureTime,
	})
	reqCom := httptest.NewRequest(http.MethodPost, "/api/v1/sessions/sess_zstd_failover_1/commit", bytes.NewReader(commitBody))
	reqCom.Header.Set("Authorization", "Bearer "+paired.DeviceToken)
	recCom := httptest.NewRecorder()
	srv.Handler().ServeHTTP(recCom, reqCom)
	if recCom.Code != http.StatusOK {
		t.Fatalf("commit status=%d body=%s", recCom.Code, recCom.Body.String())
	}
	var comResp protocol.SessionCommitResponse
	_ = json.Unmarshal(recCom.Body.Bytes(), &comResp)
	if !comResp.Verified || comResp.RawBytes != int64(len(fullData)) || comResp.WireBytes >= comResp.RawBytes {
		t.Fatalf("unexpected commit response: %+v", comResp)
	}

	// Verify restored file contents & timestamp
	written, err := os.ReadFile(comResp.ResolvedPath)
	if err != nil || !bytes.Equal(written, fullData) {
		t.Fatalf("committed file content mismatch: err=%v", err)
	}
	info, err := os.Stat(comResp.ResolvedPath)
	if err != nil {
		t.Fatalf("stat committed file: %v", err)
	}
	if info.ModTime().Unix() != time.UnixMilli(captureTime).Unix() {
		t.Fatalf("expected restored mtime=%d, got %d", time.UnixMilli(captureTime).Unix(), info.ModTime().Unix())
	}

	// Verify failover event was emitted
	foundFailover := false
	for _, ev := range emitter.events {
		if ev == "transport:failover" {
			foundFailover = true
		}
	}
	if !foundFailover {
		t.Fatalf("expected transport:failover event to be emitted")
	}
}

func TestPathTraversalRejection(t *testing.T) {
	srv, _, sec, _, _ := setupTestServer(t)
	paired := pairTestDevice(t, srv, sec, "pixel9", "Pixel 9 Pro")

	maliciousPaths := []string{
		"../outside.jpg",
		"2025/../../escape.jpg",
		"/etc/passwd",
		`C:\Windows\System32\evil.dll`,
		`\\server\share\file.txt`,
		"foo\x00bar.jpg",
	}

	for i, bad := range maliciousPaths {
		body, _ := json.Marshal(protocol.SessionInitRequest{
			SessionID:    fmt.Sprintf("bad_sess_%d", i),
			RelativePath: bad,
			TotalBytes:   128,
		})
		req := httptest.NewRequest(http.MethodPost, "/api/v1/sessions/init", bytes.NewReader(body))
		req.Header.Set("Authorization", "Bearer "+paired.DeviceToken)
		rec := httptest.NewRecorder()
		srv.Handler().ServeHTTP(rec, req)
		if rec.Code != http.StatusBadRequest {
			t.Fatalf("expected 400 for malicious path %q, got %d (%s)", bad, rec.Code, rec.Body.String())
		}
	}
}

func TestDropQueueDownloadAndAckRelocation(t *testing.T) {
	srv, store, sec, _, tmp := setupTestServer(t)
	paired := pairTestDevice(t, srv, sec, "pixel9", "Pixel 9 Pro")

	dropDir := filepath.Join(tmp, "Send_To_Phone")
	watcher, err := dropzone.NewWatcher(dropDir, store, nil)
	if err != nil {
		t.Fatalf("dropzone.NewWatcher: %v", err)
	}

	srcFile := filepath.Join(dropDir, "sample-app.apk")
	payload := []byte("APK_BINARY_PAYLOAD_SAMPLE_DATA_1234567890")
	if err := os.WriteFile(srcFile, payload, 0o644); err != nil {
		t.Fatalf("write drop file: %v", err)
	}

	queued, err := watcher.QueueFile("pixel9", srcFile)
	if err != nil {
		t.Fatalf("QueueFile: %v", err)
	}

	// 1. List pending drops
	req := httptest.NewRequest(http.MethodGet, "/api/v1/drops/pending", nil)
	req.Header.Set("Authorization", "Bearer "+paired.DeviceToken)
	rec := httptest.NewRecorder()
	srv.Handler().ServeHTTP(rec, req)
	if rec.Code != http.StatusOK {
		t.Fatalf("drops/pending status=%d", rec.Code)
	}
	var pending protocol.PendingDropsResponse
	_ = json.Unmarshal(rec.Body.Bytes(), &pending)
	if len(pending.Drops) != 1 || pending.Drops[0].DropID != queued.DropID {
		t.Fatalf("unexpected pending drops: %+v", pending)
	}

	// 2. Download drop and check headers
	reqDl := httptest.NewRequest(http.MethodGet, "/api/v1/drops/"+queued.DropID+"/download", nil)
	reqDl.Header.Set("Authorization", "Bearer "+paired.DeviceToken)
	recDl := httptest.NewRecorder()
	srv.Handler().ServeHTTP(recDl, reqDl)
	if recDl.Code != http.StatusOK {
		t.Fatalf("drop download status=%d", recDl.Code)
	}
	gotBytes, _ := io.ReadAll(recDl.Body)
	if !bytes.Equal(gotBytes, payload) {
		t.Fatalf("downloaded drop bytes mismatch")
	}
	if recDl.Header().Get(protocol.HeaderDropSHA256) != queued.SHA256 || recDl.Header().Get(protocol.HeaderDropFilename) != "sample-app.apk" {
		t.Fatalf("missing expected X-Drop-* headers: %v", recDl.Header())
	}

	// 3. Acknowledge delivery -> non-destructive relocation into _Sent/
	ackBody, _ := json.Marshal(protocol.DropAckRequest{
		Status:         protocol.DropStatusDelivered,
		SavedPath:      "/sdcard/Download/c7c9d5Drop/sample-app.apk",
		VerifiedSHA256: queued.SHA256,
	})
	reqAck := httptest.NewRequest(http.MethodPost, "/api/v1/drops/"+queued.DropID+"/ack", bytes.NewReader(ackBody))
	reqAck.Header.Set("Authorization", "Bearer "+paired.DeviceToken)
	recAck := httptest.NewRecorder()
	srv.Handler().ServeHTTP(recAck, reqAck)
	if recAck.Code != http.StatusOK {
		t.Fatalf("drop ack status=%d body=%s", recAck.Code, recAck.Body.String())
	}
	var ackResp protocol.DropAckResponse
	_ = json.Unmarshal(recAck.Body.Bytes(), &ackResp)
	if !ackResp.Acknowledged || !strings.Contains(filepath.ToSlash(ackResp.RelocatedPath), "/_Sent/") {
		t.Fatalf("expected acknowledged drop relocated into _Sent/, got %+v", ackResp)
	}
	if _, err := os.Stat(ackResp.RelocatedPath); err != nil {
		t.Fatalf("expected relocated copy to exist at %s: %v", ackResp.RelocatedPath, err)
	}
}
