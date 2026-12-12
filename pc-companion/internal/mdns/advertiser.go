package mdns

import (
	"bytes"
	"context"
	"encoding/binary"
	"fmt"
	"net"
	"strings"
	"sync"
	"time"

	"github.com/c7c9d5/pc-companion/internal/protocol"
)

const (
	mdnsMulticastAddr = "224.0.0.251:5353"
	serviceDomain     = "_c7c9d5._tcp.local."
)

// Config holds the mDNS service advertisement metadata.
type Config struct {
	HubID       string
	HubName     string
	Version     string
	Fingerprint string
	Port        int
	IP          string
}

// Advertiser broadcasts DNS-SD mDNS announcements for _c7c9d5._tcp. on the local LAN.
type Advertiser struct {
	mu      sync.Mutex
	cfg     Config
	running bool
	cancel  context.CancelFunc
	conn    *net.UDPConn
}

// NewAdvertiser constructs an mDNS service advertiser.
func NewAdvertiser(cfg Config) *Advertiser {
	if cfg.Port <= 0 {
		cfg.Port = protocol.DefaultHTTPSPort
	}
	if cfg.Version == "" {
		cfg.Version = protocol.AppVersion
	}
	return &Advertiser{cfg: cfg}
}

// Start begins periodic mDNS announcements on UDP 224.0.0.251:5353.
func (a *Advertiser) Start(parent context.Context) error {
	a.mu.Lock()
	defer a.mu.Unlock()
	if a.running {
		return nil
	}

	addr, err := net.ResolveUDPAddr("udp4", mdnsMulticastAddr)
	if err != nil {
		return err
	}
	conn, err := net.DialUDP("udp4", nil, addr)
	if err != nil {
		// Non-fatal in isolated/offline environments
		return fmt.Errorf("mdns dial udp: %w", err)
	}

	ctx, cancel := context.WithCancel(parent)
	a.conn = conn
	a.cancel = cancel
	a.running = true

	go a.announceLoop(ctx, conn)
	return nil
}

// Stop ceases mDNS announcements.
func (a *Advertiser) Stop() {
	a.mu.Lock()
	cancel := a.cancel
	conn := a.conn
	a.cancel = nil
	a.conn = nil
	a.running = false
	a.mu.Unlock()

	if cancel != nil {
		cancel()
	}
	if conn != nil {
		_ = conn.Close()
	}
}

// IsRunning reports whether mDNS broadcasting is active.
func (a *Advertiser) IsRunning() bool {
	a.mu.Lock()
	defer a.mu.Unlock()
	return a.running
}

func (a *Advertiser) announceLoop(ctx context.Context, conn *net.UDPConn) {
	pkt := a.buildAnnouncementPacket()
	_, _ = conn.Write(pkt)

	ticker := time.NewTicker(30 * time.Second)
	defer ticker.Stop()

	for {
		select {
		case <-ctx.Done():
			return
		case <-ticker.C:
			_, _ = conn.Write(pkt)
		}
	}
}

// buildAnnouncementPacket constructs a minimal DNS-SD response packet advertising
// PTR, SRV, TXT (hubId, name, version, fp), and A records for _c7c9d5._tcp.local.
func (a *Advertiser) buildAnnouncementPacket() []byte {
	a.mu.Lock()
	cfg := a.cfg
	a.mu.Unlock()

	instanceName := sanitizeDNSLabel(cfg.HubName) + "." + serviceDomain
	hostTarget := sanitizeDNSLabel(cfg.HubID) + ".local."

	var buf bytes.Buffer
	// DNS Header: ID=0, Flags=0x8400 (QR=1, AA=1), QD=0, AN=4, NS=0, AR=0
	_ = binary.Write(&buf, binary.BigEndian, uint16(0))
	_ = binary.Write(&buf, binary.BigEndian, uint16(0x8400))
	_ = binary.Write(&buf, binary.BigEndian, uint16(0))
	_ = binary.Write(&buf, binary.BigEndian, uint16(4))
	_ = binary.Write(&buf, binary.BigEndian, uint16(0))
	_ = binary.Write(&buf, binary.BigEndian, uint16(0))

	// 1. PTR record: _c7c9d5._tcp.local. -> instanceName
	ptrRData := encodeDNSName(instanceName)
	writeDNSRecord(&buf, serviceDomain, 12, 1, 120, ptrRData)

	// 2. SRV record: instanceName -> priority=0, weight=0, port, hostTarget
	var srv bytes.Buffer
	_ = binary.Write(&srv, binary.BigEndian, uint16(0))
	_ = binary.Write(&srv, binary.BigEndian, uint16(0))
	_ = binary.Write(&srv, binary.BigEndian, uint16(cfg.Port))
	srv.Write(encodeDNSName(hostTarget))
	writeDNSRecord(&buf, instanceName, 33, 1, 120, srv.Bytes())

	// 3. TXT record: hubId, name, version, fp
	txtEntries := []string{
		"hubId=" + cfg.HubID,
		"name=" + cfg.HubName,
		"version=" + cfg.Version,
		"fp=" + cfg.Fingerprint,
	}
	var txt bytes.Buffer
	for _, entry := range txtEntries {
		if len(entry) > 255 {
			entry = entry[:255]
		}
		txt.WriteByte(byte(len(entry)))
		txt.WriteString(entry)
	}
	writeDNSRecord(&buf, instanceName, 16, 1, 120, txt.Bytes())

	// 4. A record: hostTarget -> IPv4
	ip := net.ParseIP(cfg.IP).To4()
	if ip == nil {
		ip = net.IPv4(127, 0, 0, 1).To4()
	}
	writeDNSRecord(&buf, hostTarget, 1, 1, 120, ip)

	return buf.Bytes()
}

func writeDNSRecord(buf *bytes.Buffer, name string, rtype, rclass uint16, ttl uint32, rdata []byte) {
	buf.Write(encodeDNSName(name))
	_ = binary.Write(buf, binary.BigEndian, rtype)
	_ = binary.Write(buf, binary.BigEndian, rclass)
	_ = binary.Write(buf, binary.BigEndian, ttl)
	_ = binary.Write(buf, binary.BigEndian, uint16(len(rdata)))
	buf.Write(rdata)
}

func encodeDNSName(name string) []byte {
	var buf bytes.Buffer
	for _, label := range strings.Split(strings.TrimSuffix(name, "."), ".") {
		if label == "" {
			continue
		}
		if len(label) > 63 {
			label = label[:63]
		}
		buf.WriteByte(byte(len(label)))
		buf.WriteString(label)
	}
	buf.WriteByte(0)
	return buf.Bytes()
}

func sanitizeDNSLabel(s string) string {
	s = strings.TrimSpace(s)
	if s == "" {
		return "c7c9d5-hub"
	}
	var b strings.Builder
	for _, r := range s {
		if (r >= 'a' && r <= 'z') || (r >= 'A' && r <= 'Z') || (r >= '0' && r <= '9') || r == '-' {
			b.WriteRune(r)
		} else {
			b.WriteRune('-')
		}
	}
	out := strings.Trim(b.String(), "-")
	if out == "" {
		return "c7c9d5-hub"
	}
	return out
}
