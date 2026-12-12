//go:build windows

package winio

import (
	"fmt"
	"syscall"
	"time"

	"golang.org/x/sys/windows"
)

// SetFileTimes restores exact Win32 creation, access, and modification timestamps on Windows.
// captureEpochMs sets CreationTime (falls back to mtimeEpochMs if <= 0).
// mtimeEpochMs sets LastWriteTime and LastAccessTime (falls back to captureEpochMs if <= 0).
func SetFileTimes(path string, captureEpochMs, mtimeEpochMs int64) error {
	if captureEpochMs <= 0 && mtimeEpochMs <= 0 {
		return nil
	}
	if captureEpochMs <= 0 {
		captureEpochMs = mtimeEpochMs
	}
	if mtimeEpochMs <= 0 {
		mtimeEpochMs = captureEpochMs
	}

	pathPtr, err := windows.UTF16PtrFromString(path)
	if err != nil {
		return fmt.Errorf("utf16 path: %w", err)
	}

	handle, err := windows.CreateFile(
		pathPtr,
		windows.FILE_WRITE_ATTRIBUTES,
		windows.FILE_SHARE_READ|windows.FILE_SHARE_WRITE|windows.FILE_SHARE_DELETE,
		nil,
		windows.OPEN_EXISTING,
		windows.FILE_FLAG_BACKUP_SEMANTICS,
		0,
	)
	if err != nil {
		return fmt.Errorf("win32 CreateFile for SetFileTime: %w", err)
	}
	defer windows.CloseHandle(handle)

	creationTime := windows.NsecToFiletime(time.UnixMilli(captureEpochMs).UnixNano())
	writeTime := windows.NsecToFiletime(time.UnixMilli(mtimeEpochMs).UnixNano())

	if err := windows.SetFileTime(handle, &creationTime, &writeTime, &writeTime); err != nil {
		return fmt.Errorf("win32 SetFileTime: %w", err)
	}
	_ = syscall.Errno(0)
	return nil
}
