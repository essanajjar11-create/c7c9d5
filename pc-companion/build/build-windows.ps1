<#
.SYNOPSIS
    Builds the c7c9d5 Companion Sync Hub for Windows:
    1. Portable standalone executable: dist/c7c9d5-Hub-Portable.exe
    2. NSIS Windows installer:        dist/c7c9d5-Hub-Setup.exe

.PARAMETER EmbedPlatformToolsDir
    Optional path to Android Platform-Tools folder containing adb.exe,
    AdbWinApi.dll, and AdbWinUsbApi.dll to bundle via go:embed.

.PARAMETER SkipInstaller
    Skip NSIS installer generation if makensis is not installed.
#>
[CmdletBinding()]
param(
    [string]$EmbedPlatformToolsDir = "",
    [switch]$SkipInstaller
)

$ErrorActionPreference = "Stop"

$RootDir = Split-Path -Parent $PSScriptRoot
$FrontendDir = Join-Path $RootDir "frontend"
$EmbedAdbDir = Join-Path $RootDir "embed\adb"
$DistDir = Join-Path $RootDir "dist"
$PortableExe = Join-Path $DistDir "c7c9d5-Hub-Portable.exe"
$NsiScript = Join-Path $PSScriptRoot "installer.nsi"

Write-Host "=== c7c9d5 Companion Sync Hub — Windows Build ===" -ForegroundColor Cyan

# 1. Optional: Stage Android Platform-Tools binaries for go:embed
if ($EmbedPlatformToolsDir -ne "") {
    Write-Host "[1/5] Staging embedded ADB binaries from $EmbedPlatformToolsDir..." -ForegroundColor Yellow
    foreach ($bin in @("adb.exe", "AdbWinApi.dll", "AdbWinUsbApi.dll")) {
        $src = Join-Path $EmbedPlatformToolsDir $bin
        if (-not (Test-Path $src)) {
            throw "Missing required ADB binary: $src"
        }
        Copy-Item -Path $src -Destination (Join-Path $EmbedAdbDir $bin) -Force
    }
} else {
    Write-Host "[1/5] Using existing embed/adb/ contents (falls back to system adb if placeholder)." -ForegroundColor DarkGray
}

# 2. Build React/TypeScript/Tailwind frontend
Write-Host "[2/5] Building Wails frontend..." -ForegroundColor Yellow
Push-Location $FrontendDir
try {
    if (-not (Test-Path "node_modules")) {
        npm install
    }
    npm run build
} finally {
    Pop-Location
}

# 3. Verify Go toolchain & run unit tests
Write-Host "[3/5] Running Go tests (CGO_ENABLED=0)..." -ForegroundColor Yellow
$env:CGO_ENABLED = "0"
$env:GOOS = "windows"
$env:GOARCH = "amd64"

Push-Location $RootDir
try {
    go test ./...
    New-Item -ItemType Directory -Force -Path $DistDir | Out-Null

    # 4. Build Portable Windows .exe (prefer Wails CLI if available, else direct go build)
    Write-Host "[4/5] Building Portable executable -> $PortableExe" -ForegroundColor Yellow
    $wailsCmd = Get-Command wails -ErrorAction SilentlyContinue
    if ($null -ne $wailsCmd) {
        wails build -platform windows/amd64 -clean -o "c7c9d5-Hub-Portable.exe"
        $wailsOut = Join-Path $RootDir "build\bin\c7c9d5-Hub-Portable.exe"
        if (Test-Path $wailsOut) {
            Copy-Item -Path $wailsOut -Destination $PortableExe -Force
        }
    } else {
        Write-Host "Wails CLI not found; building directly with go build -tags desktop,production..." -ForegroundColor DarkYellow
        go build -tags "desktop,production" -ldflags "-s -w -H=windowsgui" -o $PortableExe .
    }

    if (-not (Test-Path $PortableExe)) {
        throw "Portable executable was not created at $PortableExe"
    }
    Write-Host "Portable build succeeded: $PortableExe" -ForegroundColor Green

    # 5. Build NSIS Installer (.exe)
    if (-not $SkipInstaller) {
        Write-Host "[5/5] Building NSIS installer..." -ForegroundColor Yellow
        $makensis = Get-Command makensis -ErrorAction SilentlyContinue
        if ($null -eq $makensis) {
            Write-Warning "makensis (NSIS) not found on PATH. Install NSIS or re-run with -SkipInstaller."
        } else {
            $AppIcon = Join-Path $PSScriptRoot "windows\icon.ico"
            & $makensis.Source "/DPORTABLE_EXE=$PortableExe" "/DOUT_DIR=$DistDir" "/DAPP_ICON=$AppIcon" $NsiScript
            Write-Host "NSIS installer build succeeded: $(Join-Path $DistDir 'c7c9d5-Hub-Setup.exe')" -ForegroundColor Green
        }
    } else {
        Write-Host "[5/5] Skipping NSIS installer (-SkipInstaller)." -ForegroundColor DarkGray
    }
} finally {
    Pop-Location
}

Write-Host "=== Build Complete ===" -ForegroundColor Cyan
