package dropzone

import (
	"context"
	"crypto/sha256"
	"encoding/hex"
	"fmt"
	"io"
	"mime"
	"os"
	"path/filepath"
	"strings"
	"sync"
	"time"

	"github.com/c7c9d5/pc-companion/internal/db"
	"github.com/c7c9d5/pc-companion/internal/protocol"
	"github.com/c7c9d5/pc-companion/internal/security"
	"github.com/fsnotify/fsnotify"
)

// OnDropQueued is called when a file is successfully queued into SQLite.
type OnDropQueued func(item db.DropItem)

// Watcher monitors Send_To_Phone/ with fsnotify and queues new files for PC -> Phone Quick Drop.
// Strictly non-destructive: never deletes user files.
type Watcher struct {
	mu            sync.Mutex
	watchDir      string
	defaultDevice string
	store         *db.Store
	onQueued      OnDropQueued
	watcher       *fsnotify.Watcher
	cancel        context.CancelFunc
	seenPaths     map[string]int64
}

// NewWatcher creates a Drop Zone watcher for watchDir.
func NewWatcher(watchDir string, store *db.Store, onQueued OnDropQueued) (*Watcher, error) {
	if watchDir == "" {
		return nil, fmt.Errorf("drop zone directory is required")
	}
	if err := os.MkdirAll(watchDir, 0o755); err != nil {
		return nil, fmt.Errorf("create drop zone dir: %w", err)
	}
	return &Watcher{
		watchDir:      watchDir,
		defaultDevice: "*",
		store:         store,
		onQueued:      onQueued,
		seenPaths:     make(map[string]int64),
	}, nil
}

// Start begins watching the Drop Zone directory using fsnotify.
func (w *Watcher) Start(parent context.Context) error {
	w.mu.Lock()
	defer w.mu.Unlock()
	if w.cancel != nil {
		return nil
	}

	fw, err := fsnotify.NewWatcher()
	if err != nil {
		return fmt.Errorf("init fsnotify watcher: %w", err)
	}
	if err := fw.Add(w.watchDir); err != nil {
		_ = fw.Close()
		return fmt.Errorf("watch drop zone %s: %w", w.watchDir, err)
	}

	ctx, cancel := context.WithCancel(parent)
	w.watcher = fw
	w.cancel = cancel

	go w.loop(ctx, fw)
	return nil
}

// Stop stops the fsnotify watcher cleanly.
func (w *Watcher) Stop() error {
	w.mu.Lock()
	cancel := w.cancel
	fw := w.watcher
	w.cancel = nil
	w.watcher = nil
	w.mu.Unlock()

	if cancel != nil {
		cancel()
	}
	if fw != nil {
		return fw.Close()
	}
	return nil
}

// QueueFile computes SHA-256 and inserts a single PC file into the SQLite drop_queue.
func (w *Watcher) QueueFile(deviceID, filePath string) (db.DropItem, error) {
	if strings.TrimSpace(deviceID) == "" {
		deviceID = "*"
	}
	info, err := os.Stat(filePath)
	if err != nil {
		return db.DropItem{}, fmt.Errorf("stat drop file: %w", err)
	}
	if info.IsDir() {
		return db.DropItem{}, fmt.Errorf("cannot queue directory: %s", filePath)
	}

	hash, size, err := hashFile(filePath)
	if err != nil {
		return db.DropItem{}, fmt.Errorf("hash drop file: %w", err)
	}

	dropID, err := security.RandomHex(12)
	if err != nil {
		return db.DropItem{}, err
	}

	mimeType := mime.TypeByExtension(strings.ToLower(filepath.Ext(filePath)))
	if mimeType == "" {
		mimeType = "application/octet-stream"
	}

	now := time.Now().UnixMilli()
	item := db.DropItem{
		DropID:       "drop_" + dropID,
		SourcePath:   filePath,
		Filename:     filepath.Base(filePath),
		TargetDevID:  deviceID,
		SizeBytes:    size,
		MimeType:     mimeType,
		SHA256:       hash,
		MtimeEpochMs: info.ModTime().UnixMilli(),
		Status:       protocol.DropStatusQueued,
		CreatedAtMs:  now,
		UpdatedAtMs:  now,
	}

	if err := w.store.InsertDrop(item); err != nil {
		return db.DropItem{}, err
	}
	if w.onQueued != nil {
		w.onQueued(item)
	}
	return item, nil
}

func (w *Watcher) loop(ctx context.Context, fw *fsnotify.Watcher) {
	for {
		select {
		case <-ctx.Done():
			return
		case ev, ok := <-fw.Events:
			if !ok {
				return
			}
			if ev.Op&(fsnotify.Create|fsnotify.Write) == 0 {
				continue
			}
			w.handleFileEvent(ev.Name)
		case _, ok := <-fw.Errors:
			if !ok {
				return
			}
		}
	}
}

func (w *Watcher) handleFileEvent(path string) {
	base := filepath.Base(path)
	if strings.HasPrefix(base, ".") || strings.HasSuffix(base, ".tmp") || strings.HasSuffix(base, ".part") || base == "_Sent" {
		return
	}
	// Ignore files inside _Sent/
	if strings.Contains(filepath.ToSlash(path), "/_Sent/") {
		return
	}

	info, err := os.Stat(path)
	if err != nil || info.IsDir() || info.Size() == 0 {
		return
	}

	// Simple debounce so rapid write events for the same file only queue once
	modMs := info.ModTime().UnixMilli()
	w.mu.Lock()
	if prev, ok := w.seenPaths[path]; ok && prev == modMs {
		w.mu.Unlock()
		return
	}
	w.seenPaths[path] = modMs
	dev := w.defaultDevice
	w.mu.Unlock()

	_, _ = w.QueueFile(dev, path)
}

func hashFile(path string) (string, int64, error) {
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
