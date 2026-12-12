# Embedded Windows ADB Platform-Tools Placeholder

Place official Android Platform-Tools Windows binaries in this directory before building the standalone Windows executable:
- `adb.exe`
- `AdbWinApi.dll`
- `AdbWinUsbApi.dll`

At runtime, `internal/adb` extracts non-empty embedded binaries to `%LocalAppData%\c7c9d5\bin\`.
If these binaries are not bundled in the build, `internal/adb` automatically falls back to `adb` on the system `PATH`.
