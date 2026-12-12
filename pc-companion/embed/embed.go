// Package embedadb holds optional embedded Windows ADB platform-tools binaries
// (adb.exe, AdbWinApi.dll, AdbWinUsbApi.dll) via go:embed.
// Drop official Android Platform-Tools binaries into embed/adb/ before running
// build/build-windows.ps1 to produce a zero-dependency standalone .exe.
// When placeholder/empty files are present in source, internal/adb gracefully
// falls back to system `adb` on PATH.
package embedadb

import "embed"

//go:embed adb/*
var Binaries embed.FS
