package security

import (
	"crypto/ecdsa"
	"crypto/elliptic"
	"crypto/rand"
	"crypto/sha256"
	"crypto/subtle"
	"crypto/tls"
	"crypto/x509"
	"crypto/x509/pkix"
	"encoding/base64"
	"encoding/hex"
	"encoding/pem"
	"errors"
	"fmt"
	"math/big"
	"net"
	"net/url"
	"os"
	"path/filepath"
	"strings"
	"sync"
	"time"

	qrcode "github.com/skip2/go-qrcode"
)

const (
	DefaultNonceTTL = 5 * time.Minute
)

// PairingPayload contains everything needed by the UI and Android scanner to pair.
type PairingPayload struct {
	URI         string `json:"uri"`
	QRBase64PNG string `json:"qrBase64Png"`
	Fingerprint string `json:"fingerprint"`
	Nonce       string `json:"nonce"`
	Host        string `json:"host"`
	Port        int    `json:"port"`
	HubID       string `json:"hubId"`
	HubName     string `json:"hubName"`
	ExpiresAtMs int64  `json:"expiresAtMs"`
}

type nonceEntry struct {
	expiresAt time.Time
	used      bool
}

// Manager handles local TLS certificates, SHA-256 pinning, pairing nonces, QR generation, and Bearer tokens.
type Manager struct {
	certPath    string
	keyPath     string
	tlsCert     tls.Certificate
	fingerprint string

	mu     sync.Mutex
	nonces map[string]*nonceEntry
}

// NewManager loads or generates a local self-signed TLS certificate in certDir.
func NewManager(certDir string) (*Manager, error) {
	if err := os.MkdirAll(certDir, 0o700); err != nil {
		return nil, fmt.Errorf("create cert dir: %w", err)
	}
	m := &Manager{
		certPath: filepath.Join(certDir, "hub-cert.pem"),
		keyPath:  filepath.Join(certDir, "hub-key.pem"),
		nonces:   make(map[string]*nonceEntry),
	}
	if err := m.loadOrGenerateCert(); err != nil {
		return nil, err
	}
	return m, nil
}

func (m *Manager) loadOrGenerateCert() error {
	if fileExists(m.certPath) && fileExists(m.keyPath) {
		cert, err := tls.LoadX509KeyPair(m.certPath, m.keyPath)
		if err == nil && len(cert.Certificate) > 0 {
			m.tlsCert = cert
			sum := sha256.Sum256(cert.Certificate[0])
			m.fingerprint = hex.EncodeToString(sum[:])
			return nil
		}
	}

	priv, err := ecdsa.GenerateKey(elliptic.P256(), rand.Reader)
	if err != nil {
		return fmt.Errorf("generate ecdsa key: %w", err)
	}

	serialLimit := new(big.Int).Lsh(big.NewInt(1), 128)
	serial, err := rand.Int(rand.Reader, serialLimit)
	if err != nil {
		return fmt.Errorf("generate serial: %w", err)
	}

	ips := []net.IP{net.ParseIP("127.0.0.1"), net.ParseIP("::1")}
	for _, lanIP := range DiscoverLANIPs() {
		if parsed := net.ParseIP(lanIP); parsed != nil {
			ips = append(ips, parsed)
		}
	}

	hostname, _ := os.Hostname()
	dnsNames := []string{"localhost", "c7c9d5.local"}
	if hostname != "" {
		dnsNames = append(dnsNames, hostname, hostname+".local")
	}

	tmpl := &x509.Certificate{
		SerialNumber: serial,
		Subject: pkix.Name{
			CommonName:   "c7c9d5 Companion Hub",
			Organization: []string{"c7c9d5"},
		},
		NotBefore:             time.Now().Add(-1 * time.Hour),
		NotAfter:              time.Now().Add(10 * 365 * 24 * time.Hour),
		KeyUsage:              x509.KeyUsageKeyEncipherment | x509.KeyUsageDigitalSignature,
		ExtKeyUsage:           []x509.ExtKeyUsage{x509.ExtKeyUsageServerAuth},
		BasicConstraintsValid: true,
		DNSNames:              dnsNames,
		IPAddresses:           ips,
	}

	derBytes, err := x509.CreateCertificate(rand.Reader, tmpl, tmpl, &priv.PublicKey, priv)
	if err != nil {
		return fmt.Errorf("create certificate: %w", err)
	}

	keyBytes, err := x509.MarshalECPrivateKey(priv)
	if err != nil {
		return fmt.Errorf("marshal key: %w", err)
	}

	certPEM := pem.EncodeToMemory(&pem.Block{Type: "CERTIFICATE", Bytes: derBytes})
	keyPEM := pem.EncodeToMemory(&pem.Block{Type: "EC PRIVATE KEY", Bytes: keyBytes})

	if err := os.WriteFile(m.certPath, certPEM, 0o600); err != nil {
		return fmt.Errorf("write cert pem: %w", err)
	}
	if err := os.WriteFile(m.keyPath, keyPEM, 0o600); err != nil {
		return fmt.Errorf("write key pem: %w", err)
	}

	tlsCert, err := tls.X509KeyPair(certPEM, keyPEM)
	if err != nil {
		return fmt.Errorf("load generated keypair: %w", err)
	}
	m.tlsCert = tlsCert
	sum := sha256.Sum256(derBytes)
	m.fingerprint = hex.EncodeToString(sum[:])
	return nil
}

// TLSConfig returns the server TLS configuration using the local self-signed certificate.
func (m *Manager) TLSConfig() *tls.Config {
	return &tls.Config{
		MinVersion:   tls.VersionTLS12,
		Certificates: []tls.Certificate{m.tlsCert},
	}
}

// Fingerprint returns the lowercase hex SHA-256 fingerprint of the leaf TLS certificate.
func (m *Manager) Fingerprint() string {
	return m.fingerprint
}

// IssuePairingNonce generates a short-lived single-use pairing nonce.
func (m *Manager) IssuePairingNonce(ttl time.Duration) (string, time.Time, error) {
	if ttl <= 0 {
		ttl = DefaultNonceTTL
	}
	raw, err := RandomHex(16)
	if err != nil {
		return "", time.Time{}, err
	}
	exp := time.Now().Add(ttl)

	m.mu.Lock()
	defer m.mu.Unlock()
	m.pruneExpiredLocked()
	m.nonces[raw] = &nonceEntry{expiresAt: exp}
	return raw, exp, nil
}

// ConsumePairingNonce validates and consumes a single-use pairing nonce.
func (m *Manager) ConsumePairingNonce(nonce string) error {
	nonce = strings.TrimSpace(nonce)
	if nonce == "" {
		return errors.New("pairing nonce is required")
	}

	m.mu.Lock()
	defer m.mu.Unlock()
	m.pruneExpiredLocked()

	entry, ok := m.nonces[nonce]
	if !ok {
		return errors.New("invalid or expired pairing nonce")
	}
	if entry.used || time.Now().After(entry.expiresAt) {
		delete(m.nonces, nonce)
		return errors.New("pairing nonce already used or expired")
	}
	entry.used = true
	delete(m.nonces, nonce)
	return nil
}

func (m *Manager) pruneExpiredLocked() {
	now := time.Now()
	for k, v := range m.nonces {
		if v.used || now.After(v.expiresAt) {
			delete(m.nonces, k)
		}
	}
}

// BuildPairingPayload creates a short-lived nonce, c7c9d5://pair URI, and base64 PNG QR code.
func (m *Manager) BuildPairingPayload(host string, port int, hubID, hubName string) (PairingPayload, error) {
	if host == "" {
		host = PrimaryLANIP()
	}
	nonce, exp, err := m.IssuePairingNonce(DefaultNonceTTL)
	if err != nil {
		return PairingPayload{}, err
	}

	q := url.Values{}
	q.Set("host", host)
	q.Set("port", fmt.Sprintf("%d", port))
	q.Set("fp", m.fingerprint)
	q.Set("nonce", nonce)
	q.Set("hubId", hubID)
	q.Set("name", hubName)
	uri := "c7c9d5://pair?" + q.Encode()

	pngBytes, err := qrcode.Encode(uri, qrcode.Medium, 256)
	if err != nil {
		return PairingPayload{}, fmt.Errorf("encode qr png: %w", err)
	}

	return PairingPayload{
		URI:         uri,
		QRBase64PNG: "data:image/png;base64," + base64.StdEncoding.EncodeToString(pngBytes),
		Fingerprint: m.fingerprint,
		Nonce:       nonce,
		Host:        host,
		Port:        port,
		HubID:       hubID,
		HubName:     hubName,
		ExpiresAtMs: exp.UnixMilli(),
	}, nil
}

// GenerateDeviceToken creates a cryptographically random per-device Bearer token and its SHA-256 hash.
func GenerateDeviceToken() (rawToken string, tokenHash string, err error) {
	rawToken, err = RandomHex(32)
	if err != nil {
		return "", "", err
	}
	return rawToken, HashToken(rawToken), nil
}

// HashToken returns the hex-encoded SHA-256 hash of a raw Bearer token.
func HashToken(rawToken string) string {
	sum := sha256.Sum256([]byte(rawToken))
	return hex.EncodeToString(sum[:])
}

// ConstantTimeTokenMatch compares a candidate raw token against a stored SHA-256 hex hash.
func ConstantTimeTokenMatch(rawToken, storedHash string) bool {
	got := HashToken(rawToken)
	return subtle.ConstantTimeCompare([]byte(got), []byte(storedHash)) == 1
}

// RandomHex returns n random bytes encoded as lowercase hex.
func RandomHex(n int) (string, error) {
	buf := make([]byte, n)
	if _, err := rand.Read(buf); err != nil {
		return "", err
	}
	return hex.EncodeToString(buf), nil
}

// DiscoverLANIPs returns non-loopback IPv4 addresses on active interfaces.
func DiscoverLANIPs() []string {
	var ips []string
	ifaces, err := net.Interfaces()
	if err != nil {
		return ips
	}
	for _, iface := range ifaces {
		if iface.Flags&net.FlagUp == 0 || iface.Flags&net.FlagLoopback != 0 {
			continue
		}
		addrs, err := iface.Addrs()
		if err != nil {
			continue
		}
		for _, addr := range addrs {
			ipNet, ok := addr.(*net.IPNet)
			if !ok || ipNet.IP == nil || ipNet.IP.IsLoopback() {
				continue
			}
			if ip4 := ipNet.IP.To4(); ip4 != nil {
				ips = append(ips, ip4.String())
			}
		}
	}
	return ips
}

// PrimaryLANIP returns the best local IPv4 address for LAN pairing, falling back to 127.0.0.1.
func PrimaryLANIP() string {
	ips := DiscoverLANIPs()
	if len(ips) > 0 {
		return ips[0]
	}
	return "127.0.0.1"
}

func fileExists(path string) bool {
	info, err := os.Stat(path)
	return err == nil && !info.IsDir()
}
