# c7c9d5 Shared Transport & Sync Protocol (v1.0)

This document defines the canonical, transport-agnostic wire contract between the **c7c9d5 Android Application** and the **c7c9d5 Windows PC Companion Sync Hub**. The machine-readable contract lives in [openapi.yaml](./openapi.yaml) and [schemas/](./schemas/).

---

## 1. Discovery, Transport & Security

### 1.1 mDNS / NSD Service Advertisement
- **Service Type:** `_c7c9d5._tcp.`
- **Default HTTPS Port (Wi-Fi LAN):** `8443`
- **Default USB ADB Reverse Port:** `8443` (`adb reverse tcp:8443 tcp:8443`, accessed by Android at `https://127.0.0.1:8443`)
- **TXT Records:**
  - `hubId=<uuid>` — Stable PC Hub identifier
  - `name=<hubName>` — Human-readable PC Hub display name
  - `version=1.0.0` — Hub software version
  - `fp=<sha256>` — 64-char lowercase hex SHA-256 of the Hub's DER-encoded self-signed TLS leaf certificate

### 1.2 QR Pairing URI Format
```text
c7c9d5://pair?host=<ip>&port=8443&fp=<sha256>&nonce=<nonce>&hubId=<id>&name=<name>
```
| Parameter | Required | Description |
| :--- | :---: | :--- |
| `host` | Yes | LAN IPv4/IPv6 or hostname of the PC Hub |
| `port` | Yes | HTTPS port (default `8443`) |
| `fp` | Yes | 64-char lowercase hex SHA-256 fingerprint of the Hub's TLS leaf certificate (DER) |
| `nonce` | Yes | Single-use, short-lived cryptographically random pairing nonce |
| `hubId` | Yes | Stable PC Hub identifier |
| `name` | Yes | URL-encoded display name of the PC Hub |

### 1.3 Authentication & TLS Pinning
1. **Pinned Self-Signed TLS:** On first launch, the PC Hub generates a local self-signed X.509 certificate. Android MUST pin the exact SHA-256 fingerprint (`fp`) from the QR URI and reject any certificate whose DER SHA-256 does not match.
2. **Per-Device Bearer Token:** After claiming the nonce via `POST /api/v1/pair/claim`, Android stores `deviceToken` in Android Keystore (or EncryptedSharedPreferences fallback) and sends:
   ```http
   Authorization: Bearer <deviceToken>
   ```
   on every endpoint except `GET /api/v1/health` and `POST /api/v1/pair/claim`.
3. **Server-Side Storage:** The PC Hub stores only a cryptographic hash of `deviceToken` in SQLite and supports immediate per-device revocation.

---

## 2. Core Invariants (Non-Destructive & Path Confinement)

- **Zero User-File Deletion:** No protocol endpoint deletes or destructively moves user files on either Android or Windows. `POST /api/v1/sessions/{sessionId}/abort` deletes **only** the internal `.tmp` staging file inside the Hub's staging directory.
- **Strict Path Confinement:**
  - On the PC Hub, every `relativePath` in `/api/v1/sessions/init` MUST be a forward-slash relative path without `..`, drive letters, or leading `/`. The server canonicalizes and verifies the resolved target stays strictly inside `<archiveRoot>/<isolatedRoot>/`.
  - On Android, every Quick Drop `X-Drop-Filename` MUST be sanitized to a basename (no `/` or `\` or `..`) and written strictly inside `/sdcard/Download/c7c9d5Drop/`.
- **Atomic Staging & Uncompressed SHA-256 Verification:**
  - Chunks are written to an internal `.tmp` staging file.
  - Before promoting `.tmp` to the final destination, the receiver verifies the full **uncompressed** SHA-256 digest against `expectedSha256` (for uploads) or `X-Drop-Sha256` (for drops).
  - Conflict handling (`SKIP_IDENTICAL`, `AUTO_RENAME`, `KEEP_NEWER`) NEVER overwrites or deletes a distinct existing user file.
- **OS-Native Timestamp Restoration:**
  - Uploads carry `captureEpochMs` (5-tier extracted capture time, UTC-normalized) and `mtimeEpochMs` (filesystem mtime). Upon atomic commit, the PC Hub restores file timestamps using Win32 `SetFileTime`.
  - Downloads carry `X-Drop-Mtime-Ms`. Android restores modification time and triggers `MediaScannerConnection` so files appear accurately in gallery/file managers.

---

## 3. Canonical Endpoints

| Method | Path | Auth | Purpose |
| :--- | :--- | :---: | :--- |
| `GET` | `/api/v1/health` | Public | Hub identity, version, and V1/V2 capability flags |
| `POST` | `/api/v1/pair/claim` | Nonce | Exchange QR nonce + device info for `deviceToken` & `isolatedRoot` |
| `POST` | `/api/v1/sessions/init` | Bearer | Create or idempotently resume a staged upload session |
| `GET` | `/api/v1/sessions/{sessionId}/status` | Bearer | Query `committedOffset`, `totalBytes`, `status`, `transport` |
| `PUT` | `/api/v1/sessions/{sessionId}/chunks/{offset}` | Bearer | Upload sequential chunk (up to 4 MiB uncompressed) |
| `POST` | `/api/v1/sessions/{sessionId}/commit` | Bearer | Verify uncompressed SHA-256, atomic rename, restore timestamps |
| `POST` | `/api/v1/sessions/{sessionId}/abort` | Bearer | Abort session and clean `.tmp` staging file only |
| `POST` | `/api/v1/failover/signal` | Bearer | Signal mid-transfer `WIFI` <-> `USB_ADB` transport handoff |
| `GET` | `/api/v1/drops/pending` | Bearer | List queued PC -> Phone drops for authenticated device |
| `GET` | `/api/v1/drops/{dropId}/download` | Bearer | Download drop file (Range-capable, optional Zstd) |
| `POST` | `/api/v1/drops/{dropId}/ack` | Bearer | Confirm verified delivery (`DELIVERED`, `savedPath`, `verifiedSha256`) |
| `GET` | `/api/v1/audit/summary` | Bearer | Aggregate transfer counts, Zstd wire savings, failover count |

### 3.1 Chunked Upload & Adaptive Zstd Rules
- **Chunk Size:** Up to `4,194,304` bytes (`4 MiB`) **uncompressed** per `PUT /api/v1/sessions/{sessionId}/chunks/{offset}`.
- **Required Chunk Headers:**
  - `X-Chunk-Compression`: `RAW` or `ZSTD`
  - `X-Chunk-Raw-Size`: Uncompressed byte length of this chunk (`0..4194304`)
  - `X-Transport`: `WIFI` or `USB_ADB`
- **Adaptive Classification:**
  - `RAW` (Bypass): Already-compressed media (`JPG`, `JPEG`, `HEIC`, `HEIF`, `WEBP`, `MP4`, `MOV`, `MKV`, `ZIP`, `APK`, `MP3`, `AAC`, etc.) — sent raw with zero CPU overhead.
  - `ZSTD` (Level 3): Compressible formats (`DNG`, `RAW`, `CR2`, `NEF`, `ARW`, `TIFF`, `BMP`, `PDF`, `DOCX`, `XLSX`, `TXT`, `JSON`, logs, code) — compressed per chunk with Zstd. Server decompresses before appending to `.tmp` and tracks both `rawBytes` and `wireBytes`.
- **Offset Enforcement:** `offset` MUST equal the server's `committedOffset`. On mismatch, the server returns `409 Conflict` with `{ "error": "OFFSET_MISMATCH", "details": { "committedOffset": <n> } }`.

### 3.2 Seamless Wi-Fi <-> USB ADB Failover Flow
1. **Wi-Fi -> USB Auto-Upgrade:**
   - PC Hub's embedded ADB watcher detects a paired Android device over USB and runs `adb reverse tcp:8443 tcp:8443`.
   - Client (or Hub hint) finishes the in-flight 4 MiB chunk, posts `POST /api/v1/failover/signal` with `{ "sessionId", "targetTransport": "USB_ADB", "usbPort": 8443 }`, queries `GET /api/v1/sessions/{sessionId}/status` over `https://127.0.0.1:8443`, and uploads the next chunk from `committedOffset` with `X-Transport: USB_ADB`.
2. **USB -> Wi-Fi Graceful Fallback:**
   - On socket reset / `IOException` over `127.0.0.1:8443`, Android switches base URL back to `https://<host>:<port>`, posts `POST /api/v1/failover/signal` (`targetTransport: "WIFI"`), queries `GET /api/v1/sessions/{sessionId}/status`, and resumes at `committedOffset` with `X-Transport: WIFI`.

### 3.3 PC -> Phone Quick Drop Flow
1. PC Hub queues files (from Desktop Drag-and-Drop, System Tray, or `fsnotify` watching `Send_To_Phone/`) in SQLite (`status: "QUEUED"`).
2. Android polls `GET /api/v1/drops/pending`.
3. For each pending drop, Android downloads `GET /api/v1/drops/{dropId}/download` (supporting HTTP `Range` for resume and optional `Accept-Encoding: zstd`), reading `X-Drop-Sha256`, `X-Drop-Mtime-Ms`, `X-Drop-Filename`, and `X-Drop-Mime`.
4. Android writes to a `.tmp` file in `/sdcard/Download/c7c9d5Drop/`, verifies SHA-256 against `X-Drop-Sha256`, atomically renames to final filename (auto-renaming on collision, never overwriting), restores `X-Drop-Mtime-Ms`, triggers `MediaScannerConnection`, and calls `POST /api/v1/drops/{dropId}/ack`.
5. PC Hub verifies `verifiedSha256`, marks the drop `DELIVERED`, and optionally relocates the PC copy to `_Sent/` (never deleting it).

---

## 4. Error Response Format
All `4xx` / `5xx` responses return JSON:
```json
{
  "error": "PATH_TRAVERSAL_DENIED",
  "message": "relativePath escapes isolated device root",
  "details": {}
}
```
Standard error codes: `BAD_REQUEST`, `PATH_TRAVERSAL_DENIED`, `UNAUTHORIZED`, `NONCE_EXPIRED`, `NOT_FOUND`, `OFFSET_MISMATCH`, `CHUNK_TOO_LARGE`, `CHECKSUM_MISMATCH`, `INTERNAL_ERROR`.
