package server

import (
	"errors"
	"fmt"
	"path/filepath"
	"strings"
)

// ErrPathEscape is returned when a client supplies a path attempting traversal or root escape.
var ErrPathEscape = errors.New("path escapes isolated device root")

// ConfinePath canonicalizes relPath and guarantees it stays strictly inside rootDir.
// Blocks empty paths, null bytes, absolute paths, Windows drive letters, UNC prefixes, and ".." escapes.
func ConfinePath(rootDir, relPath string) (string, error) {
	if rootDir == "" {
		return "", errors.New("root directory is empty")
	}
	if strings.TrimSpace(relPath) == "" {
		return "", fmt.Errorf("%w: empty relative path", ErrPathEscape)
	}
	if strings.ContainsRune(relPath, 0) {
		return "", fmt.Errorf("%w: null byte in path", ErrPathEscape)
	}

	// Normalize all slashes for cross-platform inspection
	normalized := strings.ReplaceAll(relPath, "\\", "/")
	if strings.HasPrefix(normalized, "/") {
		return "", fmt.Errorf("%w: leading slash not allowed", ErrPathEscape)
	}
	// Block Windows drive letters (e.g. C:/foo or C:foo)
	if len(normalized) >= 2 && normalized[1] == ':' {
		return "", fmt.Errorf("%w: drive prefix not allowed", ErrPathEscape)
	}

	// Inspect raw path segments before cleaning
	for _, seg := range strings.Split(normalized, "/") {
		if seg == ".." {
			return "", fmt.Errorf("%w: parent traversal segment blocked", ErrPathEscape)
		}
	}

	absRoot, err := filepath.Abs(rootDir)
	if err != nil {
		return "", fmt.Errorf("resolve root dir: %w", err)
	}
	absRoot = filepath.Clean(absRoot)

	cleanedRel := filepath.Clean(filepath.FromSlash(normalized))
	if cleanedRel == "." || cleanedRel == ".." || filepath.IsAbs(cleanedRel) {
		return "", fmt.Errorf("%w: invalid cleaned relative path", ErrPathEscape)
	}

	joined := filepath.Clean(filepath.Join(absRoot, cleanedRel))
	relCheck, err := filepath.Rel(absRoot, joined)
	if err != nil {
		return "", fmt.Errorf("%w: %v", ErrPathEscape, err)
	}
	if relCheck == "." || relCheck == ".." || strings.HasPrefix(relCheck, ".."+string(filepath.Separator)) {
		return "", fmt.Errorf("%w: resolved path outside root", ErrPathEscape)
	}

	return joined, nil
}

// SanitizeFolderSegment produces a safe single directory name for a device's isolated subfolder.
func SanitizeFolderSegment(name string) string {
	name = strings.TrimSpace(name)
	if name == "" {
		return "AndroidDevice"
	}
	var b strings.Builder
	for _, r := range name {
		switch {
		case (r >= 'a' && r <= 'z') || (r >= 'A' && r <= 'Z') || (r >= '0' && r <= '9') || r == '-' || r == '_' || r == ' ':
			b.WriteRune(r)
		default:
			b.WriteRune('_')
		}
	}
	out := strings.TrimSpace(b.String())
	if out == "" || out == "." || out == ".." {
		return "AndroidDevice"
	}
	return out
}
