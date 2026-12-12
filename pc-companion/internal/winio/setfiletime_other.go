//go:build !windows

package winio

import (
	"os"
	"time"
)

// SetFileTimes restores file access and modification timestamps on non-Windows platforms.
func SetFileTimes(path string, captureEpochMs, mtimeEpochMs int64) error {
	if captureEpochMs <= 0 && mtimeEpochMs <= 0 {
		return nil
	}
	if mtimeEpochMs <= 0 {
		mtimeEpochMs = captureEpochMs
	}
	t := time.UnixMilli(mtimeEpochMs)
	return os.Chtimes(path, t, t)
}
