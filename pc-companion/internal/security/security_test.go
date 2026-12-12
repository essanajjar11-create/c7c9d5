package security

import (
	"net/url"
	"strings"
	"testing"
	"time"
)

func TestCertGenerationAndPairingPayload(t *testing.T) {
	dir := t.TempDir()
	mgr, err := NewManager(dir)
	if err != nil {
		t.Fatalf("NewManager: %v", err)
	}

	fp := mgr.Fingerprint()
	if len(fp) != 64 {
		t.Fatalf("expected 64-hex SHA-256 fingerprint, got len=%d (%q)", len(fp), fp)
	}

	payload, err := mgr.BuildPairingPayload("192.168.1.50", 8443, "hub_test", "Studio PC")
	if err != nil {
		t.Fatalf("BuildPairingPayload: %v", err)
	}
	if !strings.HasPrefix(payload.URI, "c7c9d5://pair?") {
		t.Fatalf("unexpected pairing URI: %s", payload.URI)
	}
	if !strings.HasPrefix(payload.QRBase64PNG, "data:image/png;base64,") {
		t.Fatalf("expected base64 PNG QR data URL")
	}

	parsed, err := url.Parse(payload.URI)
	if err != nil {
		t.Fatalf("parse URI: %v", err)
	}
	q := parsed.Query()
	if q.Get("host") != "192.168.1.50" || q.Get("port") != "8443" || q.Get("fp") != fp || q.Get("hubId") != "hub_test" {
		t.Fatalf("unexpected URI query params: %v", q)
	}

	// Single-use nonce check
	if err := mgr.ConsumePairingNonce(payload.Nonce); err != nil {
		t.Fatalf("first ConsumePairingNonce failed: %v", err)
	}
	if err := mgr.ConsumePairingNonce(payload.Nonce); err == nil {
		t.Fatalf("expected second ConsumePairingNonce to fail")
	}

	// Expired nonce check
	expiredNonce, _, err := mgr.IssuePairingNonce(1 * time.Millisecond)
	if err != nil {
		t.Fatalf("IssuePairingNonce: %v", err)
	}
	time.Sleep(10 * time.Millisecond)
	if err := mgr.ConsumePairingNonce(expiredNonce); err == nil {
		t.Fatalf("expected expired nonce to fail")
	}
}

func TestTokenHashingAndMatching(t *testing.T) {
	raw, hash, err := GenerateDeviceToken()
	if err != nil {
		t.Fatalf("GenerateDeviceToken: %v", err)
	}
	if !ConstantTimeTokenMatch(raw, hash) {
		t.Fatalf("expected generated token to match its hash")
	}
	if ConstantTimeTokenMatch(raw+"x", hash) {
		t.Fatalf("expected tampered token not to match")
	}
}
