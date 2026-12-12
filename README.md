# c7c9d5 — Non-Destructive Photo & File Sync Ecosystem

[![Android](https://img.shields.io/badge/Android-Kotlin%20%2B%20Compose-3DDC84?logo=android&logoColor=white)](#1-android-application)
[![PC Hub](https://img.shields.io/badge/Windows%20Hub-Go%201.22%2B%20%2B%20Wails%20v2-00ADD8?logo=go&logoColor=white)](#2-pc-companion-hub-backend-go-122)
[![Frontend](https://img.shields.io/badge/UI-React%2018%20%2B%20TypeScript%20%2B%20Tailwind-61DAFB?logo=react&logoColor=black)](#3-pc-companion-hub-frontend-nodejs-20)
[![Protocol](https://img.shields.io/badge/Protocol-OpenAPI%203.1%20%2B%20Zstd-6BA539)](#shared-protocol-overview)

**c7c9d5** is a strictly non-destructive, local-first photo and file synchronization ecosystem pairing a native **Android application** (Kotlin + Jetpack Compose + Material You) with a standalone native **Windows PC Companion Sync Hub** (Go 1.22+ + Wails v2 + React/TypeScript/Tailwind).

It replaces fragile Windows MTP transfers with an automated, append/update-only backup pipeline featuring 5-tier capture-timestamp preservation, Adaptive Zstd streaming, seamless mid-transfer Wi-Fi ↔ USB ADB failover, USB OTG & MTP camera import, and bidirectional **PC → Phone Quick Drop**.

---

## Key Features

### Android Application (`app/`)
- **Automated Background Sync:** Foreground service (`SyncForegroundService`), `MediaStore` content observer, and `WorkManager` scheduling for reliable hands-off backups.
- **5-Tier Capture Timestamp Preservation:** Extracts canonical capture time (EXIF, video metadata, filename patterns, MediaStore, filesystem mtime) normalized to UTC so archives stay chronologically accurate.
- **Fast Fingerprinting & Smart Filtering:** Fast deduplication fingerprinting, customizable sorting templates, and ignore rules.
- **Adaptive Zstd Compression:** Automatically streams compressible formats (`DNG/RAW`, `TIFF`, `BMP`, `PDF`, `DOCX`, `TXT`, `JSON`, etc.) with Zstd Level 3 while bypassing already-compressed media (`JPG`, `HEIC`, `MP4`, `MOV`, `ZIP`, `APK`, etc.).
- **Seamless Wi-Fi ↔ USB ADB Failover:** Switches mid-file between LAN HTTPS and `adb reverse` (`127.0.0.1:8443`) without resetting chunk offsets.
- **USB OTG & MTP Camera Import:** Import directly from external USB storage or cameras connected via USB Host.
- **Optional Read-Only Turbo Mode:** Supports Shizuku / Root (Magisk, KernelSU, APatch) with a strict read-only command allowlist for high-speed scanning.
- **PC → Phone Quick Drop Receiver:** Receives files pushed from the PC Hub into `/sdcard/Download/c7c9d5Drop/` with SHA-256 verification, mtime restoration, and `MediaScannerConnection` indexing.

### Windows PC Companion Sync Hub (`pc-companion/`)
- **Standalone Desktop App:** Built with Go 1.22+, Wails v2, pure-Go SQLite (`modernc.org/sqlite`), and a 6-tab React 18 + TypeScript + Tailwind UI with System Tray support.
- **Zero-Config Discovery & QR Pairing:** Advertises `_c7c9d5._tcp.` over mDNS and displays a single-use QR pairing code embedding the Hub's TLS certificate SHA-256 fingerprint.
- **Win32-Native Timestamp Restoration:** Restores exact file creation/modification timestamps via Win32 `SetFileTime` upon atomic commit.
- **Per-Device Isolated Archives:** Each paired device syncs into its own isolated root under `<archiveRoot>/<isolatedRoot>/`.
- **Drop Zone:** Drag-and-drop or folder-watched queue (`fsnotify`) to push files from Windows straight to paired Android devices.
- **Bundled Packaging:** PowerShell automation (`build-windows.ps1`) to build both a portable `.exe` and an NSIS Windows installer.

---

## Architecture Overview

```mermaid
flowchart LR
    subgraph Android["Android App (Kotlin + Compose)"]
        MS["MediaStore / SAF / OTG"] --> ENG["Engine\n(5-Tier Timestamp, Fingerprint,\nAdaptive Zstd)"]
        ENG --> TR["Transport\n(Pinned TLS, 4 MiB Chunks,\nWi-Fi ↔ USB Failover)"]
        DR["Quick Drop Receiver\n(/sdcard/Download/c7c9d5Drop)"]
    end

    subgraph Link["Local Transport (HTTPS :8443)"]
        WIFI["Wi-Fi LAN\nhttps://&lt;lan-ip&gt;:8443\n(mDNS _c7c9d5._tcp.)"]
        USB["USB ADB Reverse\nhttps://127.0.0.1:8443\n(adb reverse tcp:8443)"]
    end

    subgraph PC["Windows PC Companion Hub (Go + Wails v2)"]
        SRV["HTTPS API Server\n(/api/v1/* + Bearer Auth)"]
        STG["Atomic .tmp Staging\n+ Uncompressed SHA-256"]
        FS["Archive Root\n(&lt;archiveRoot&gt;/&lt;isolatedRoot&gt;\n+ Win32 SetFileTime)"]
        DZ["PC Drop Zone\n(fsnotify Queue)"]
        UI["React + Tailwind Desktop UI\n& System Tray"]
    end

    TR <--> WIFI <--> SRV
    TR <--> USB <--> SRV
    SRV --> STG --> FS
    DZ --> SRV --> DR
    UI <--> SRV
```

---

## Security & Strictly Non-Destructive Guarantees

1. **Zero User-File Deletion:** Neither the Android app nor the PC Companion Hub contains any user-file deletion or destructive move APIs. Only internal `.tmp` staging files in the receiver's staging directory are removed on abort or atomically renamed after full uncompressed SHA-256 verification.
2. **Conflict Safety:** Conflict policies (`SKIP_IDENTICAL`, `AUTO_RENAME`, `KEEP_NEWER`) never overwrite or delete a distinct existing user file.
3. **Read-Only Turbo Mode Allowlist:** Optional Shizuku / Root Turbo Mode strictly enforces a read-only shell command allowlist (`find`, `stat`, and `touch -d` on destination files only) and rejects any destructive verb at the command-builder boundary.
4. **Pinned Local TLS + Per-Device Bearer Auth:** The PC Hub generates a local self-signed X.509 certificate on first launch. Pairing embeds the certificate's SHA-256 DER fingerprint (`fp`) and a short-lived single-use `nonce` in a QR URI (`c7c9d5://pair?...`). Android pins the exact certificate fingerprint and stores the resulting per-device `Authorization: Bearer <deviceToken>` in Android Keystore (`EncryptedSharedPreferences`). The Hub stores only a cryptographic hash of each token and supports immediate revocation.
5. **Strict Path Confinement & Parameterized Queries:** Incoming relative paths on both the PC Hub (`<archiveRoot>/<isolatedRoot>/`) and Android Drop Receiver (`/sdcard/Download/c7c9d5Drop/`) are canonicalized to reject `..` traversal, drive letters, and absolute path escapes. All Room and SQLite queries use parameterized bindings exclusively.

---

## Shared Protocol Overview

- **mDNS Service:** `_c7c9d5._tcp.` (default HTTPS port `8443`, USB ADB reverse port `8443`)
- **QR Pairing URI:** `c7c9d5://pair?host=<ip>&port=8443&fp=<sha256>&nonce=<nonce>&hubId=<id>&name=<name>`
- **Resumable 4 MiB Chunks + Adaptive Zstd:** Every `PUT /api/v1/sessions/{sessionId}/chunks/{offset}` carries `X-Chunk-Compression` (`RAW` or `ZSTD`) and `X-Chunk-Raw-Size` (`0..4194304`). Final commit verifies the full uncompressed SHA-256 digest.

| Method | Endpoint | Auth | Purpose |
| :--- | :--- | :---: | :--- |
| `GET` | `/api/v1/health` | Public | Hub identity, version, and capability flags |
| `POST` | `/api/v1/pair/claim` | Nonce | Exchange QR nonce + device info for `deviceToken` & `isolatedRoot` |
| `POST` | `/api/v1/sessions/init` | Bearer | Create or idempotently resume a staged upload session |
| `GET` | `/api/v1/sessions/{sessionId}/status` | Bearer | Query `committedOffset`, `totalBytes`, `status`, `transport` |
| `PUT` | `/api/v1/sessions/{sessionId}/chunks/{offset}` | Bearer | Upload sequential chunk (up to 4 MiB uncompressed) |
| `POST` | `/api/v1/sessions/{sessionId}/commit` | Bearer | Verify uncompressed SHA-256, atomic rename, restore timestamps |
| `POST` | `/api/v1/sessions/{sessionId}/abort` | Bearer | Abort session and remove `.tmp` staging file only |
| `POST` | `/api/v1/failover/signal` | Bearer | Signal mid-transfer `WIFI` ↔ `USB_ADB` transport handoff |
| `GET` | `/api/v1/drops/pending` | Bearer | List queued PC → Phone drops for the authenticated device |
| `GET` | `/api/v1/drops/{dropId}/download` | Bearer | Download drop file (Range-capable, optional Zstd) |
| `POST` | `/api/v1/drops/{dropId}/ack` | Bearer | Confirm verified delivery (`DELIVERED`, `savedPath`, `verifiedSha256`) |
| `GET` | `/api/v1/audit/summary` | Bearer | Aggregate transfer counts, Zstd wire savings, failover count |

Full specification: [shared-protocol/PROTOCOL.md](./shared-protocol/PROTOCOL.md), [shared-protocol/openapi.yaml](./shared-protocol/openapi.yaml), and [shared-protocol/schemas/](./shared-protocol/schemas/).

---

## Monorepo Layout

```text
.
├── app/                         # Android application (Kotlin 2.0, Jetpack Compose, Room, WorkManager)
│   ├── build.gradle.kts         # Android module Gradle config (minSdk 26, compileSdk/targetSdk 35)
│   └── src/
│       ├── main/java/com/c7c9d5/
│       │   ├── data/            # Room DB, DAOs, encrypted token store, C7C9D5Repository
│       │   ├── di/              # Manual AppContainer dependency injection
│       │   ├── engine/          # Timestamp, FastFingerprint, Sorting/Ignore, Zstd, Turbo Mode, OTG/MTP
│       │   ├── service/         # SyncForegroundService, MediaStoreObserver, WorkManager scheduler
│       │   ├── transport/       # Pinned TLS client, NSD/QR discovery, ChunkedSync, Failover, DropReceiver
│       │   └── ui/              # Material You Adaptive Telemetry theme, Navigation, ViewModels, Screens
│       └── test/                # JVM unit tests (JUnit 4, Coroutines Test, OkHttp MockWebServer)
├── shared-protocol/             # Canonical wire contract shared by Android & PC Companion Hub
│   ├── openapi.yaml             # OpenAPI 3.1.0 specification (/api/v1/*)
│   ├── PROTOCOL.md              # Transport, failover, Zstd & security specification
│   └── schemas/                 # JSON Schema (Draft 2020-12) definitions
├── pc-companion/                # Standalone Windows PC Companion Sync Hub (Go 1.22+ + Wails v2)
│   ├── main.go, app.go          # Wails v2 entrypoint, bindings, events & System Tray
│   ├── internal/                # SQLite DB, TLS/QR security, HTTPS server, Win32 I/O, ADB, DropZone, mDNS
│   ├── embed/                   # go:embed scaffold for bundled ADB Platform-Tools
│   ├── frontend/                # Vite + React 18 + TypeScript + Tailwind 6-tab desktop UI
│   └── build/                   # Windows Portable .exe & NSIS Setup .exe PowerShell scripts
├── gradle/
│   ├── libs.versions.toml       # Gradle version catalog (AGP 8.7.3, Kotlin 2.0.21, Compose BOM 2024.12.01)
│   └── wrapper/                 # Gradle wrapper properties (Gradle 8.11.1)
├── build.gradle.kts             # Root Gradle build configuration
└── settings.gradle.kts          # Root Gradle workspace
```

---

## Prerequisites

| Component | Requirements |
| :--- | :--- |
| **Android App** | JDK 17 or 21, Android SDK Platform 35, Gradle 8.11.1 (or Android Studio) |
| **PC Companion Backend** | Go 1.22+, Wails CLI v2 (`go install github.com/wailsapp/wails/v2/cmd/wails@latest`) |
| **PC Companion Frontend** | Node.js 20+ & npm |
| **Windows Installer (Optional)** | NSIS (`makensis`) for building `c7c9d5-Hub-Setup.exe` |

---

## Build & Test Instructions

### 1. Android Application
Create `local.properties` in the repository root pointing to your Android SDK (or open the project in Android Studio):
```properties
sdk.dir=C\:\\Users\\<you>\\AppData\\Local\\Android\\Sdk
```

Then run unit tests and build the debug APK with Gradle 8.11.1:
```powershell
# Run JVM unit tests
gradle testDebugUnitTest

# Build debug APK (output: app/build/outputs/apk/debug/app-debug.apk)
gradle assembleDebug
```

### 2. PC Companion Hub Backend (Go 1.22+)
```powershell
cd pc-companion
go vet ./...
go test ./...
```

### 3. PC Companion Hub Frontend (Node.js 20+)
```powershell
cd pc-companion\frontend
npm install
npm run typecheck
npm run build
```

### 4. Windows Portable `.exe` & NSIS Installer (Wails v2 + NSIS)
```powershell
cd pc-companion\build
.\build-windows.ps1
```
Produces `c7c9d5-Hub-Portable.exe` and `c7c9d5-Hub-Setup.exe`.

---

## Quick Start

1. Launch the **c7c9d5 PC Companion Hub** on Windows and choose your destination **Archive Root** folder.
2. Open the **Pair Device** tab to display the single-use QR pairing code.
3. Install and open **c7c9d5** on Android, grant storage/notification permissions, and scan the QR code (or select the auto-discovered `_c7c9d5._tcp.` hub on your LAN).
4. Start syncing over Wi-Fi — plug in USB with USB Debugging enabled at any time for automatic `adb reverse` failover without interrupting in-flight files.
