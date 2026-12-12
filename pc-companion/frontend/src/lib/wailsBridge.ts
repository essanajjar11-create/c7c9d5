import type {
  ActiveTransfer,
  BitRotStatus,
  CompressionMode,
  DropItem,
  DropStatus,
  FailoverEvent,
  HubCapabilities,
  HubSettings,
  HubStatus,
  MonthlyBreakdown,
  PairedDevice,
  PairingPayload,
  ReportsData,
  TransferLogEntry,
  TransportType,
  VaultStatus,
  WebhookEventTrigger,
  WebhookProvider,
  WebhookTarget,
} from '../types/hub';

// --- Exact Go / Wails v2 Backend Contracts (matches pc-companion/app.go) ---

export interface BackendADBStatus {
  available: boolean;
  binaryPath: string;
  usingEmbedded: boolean;
  connectedSerials: string[];
  reversePort: number;
}

export interface BackendHubStatus {
  hubId: string;
  hubName: string;
  version: string;
  running: boolean;
  lanIp: string;
  httpsPort: number;
  usbPort: number;
  tlsFingerprint: string;
  mdnsActive: boolean;
  adb: BackendADBStatus;
  pairedCount: number;
  activeTransfers: number;
}

export interface BackendPairingPayload {
  uri: string;
  qrBase64Png: string;
  fingerprint: string;
  nonce: string;
  host: string;
  port: number;
  hubId: string;
  hubName: string;
  expiresAtMs: number;
}

export interface BackendPairedDevice {
  deviceId: string;
  deviceName: string;
  isolatedRoot: string;
  publicFingerprint: string;
  revoked: boolean;
  createdAtMs: number;
  lastSeenAtMs: number;
}

export interface BackendDropItem {
  dropId: string;
  sourcePath: string;
  filename: string;
  targetDeviceId: string;
  sizeBytes: number;
  mimeType: string;
  sha256: string;
  mtimeEpochMs: number;
  status: string;
  relocatedPath?: string;
  savedPath?: string;
  createdAtMs: number;
  updatedAtMs: number;
}

export interface BackendHubSettings {
  hubName: string;
  archiveRoot: string;
  sortingTemplate: string;
  dropFolder: string;
  relocateSentDrops: boolean;
  httpsPort: number;
  usbPort: number;
  zstdLevel: number;
  autoStartTray: boolean;
}

export interface BackendFirewallResult {
  provisioned: boolean;
  ruleName: string;
  port: number;
  command: string;
  output: string;
}

export interface BackendAuditLog {
  id: number;
  sessionId: string;
  deviceId: string;
  direction: string;
  relativePath: string;
  transport: string;
  failoverCount: number;
  rawBytes: number;
  wireBytes: number;
  compression: string;
  sha256: string;
  status: string;
  message: string;
  createdAtMs: number;
}

export interface BackendMonthlyBreakdown {
  month: string;
  photoCount: number;
  videoCount: number;
  otherCount: number;
  totalBytes: number;
  wireBytes: number;
}

export interface BackendAnalyticsSummary {
  totalTransfers: number;
  totalRawBytes: number;
  totalWireBytes: number;
  zstdSavedBytes: number;
  zstdSavingsRatio: number;
  failoverCount: number;
  deliveredDrops: number;
  monthly: BackendMonthlyBreakdown[];
}

export interface BackendExportResult {
  format: string;
  filePath: string;
  rowCount: number;
}

export interface BackendCapabilities {
  v1: {
    chunkedSync: boolean;
    adaptiveZstd: boolean;
    wifiUsbFailover: boolean;
    quickDrop: boolean;
    timestampRestore: boolean;
  };
  v2: {
    hardlinkDualViews: boolean;
    burstGrouping: boolean;
    heicPreviews: boolean;
    secondaryMirror: boolean;
    bitRotVerifier: boolean;
    webhooks: boolean;
    versionArchiving: boolean;
    aes256GcmVault: boolean;
    offlineGeoTagging: boolean;
  };
}

export interface BackendBitRotReport {
  checkedFiles: number;
  verifiedFiles: number;
  mismatched: number;
  missingFiles: number;
  completedAtMs: number;
  statusMessage: string;
}

export interface BackendWebhookConfig {
  id: string;
  name: string;
  targetType: string;
  endpointUrl: string;
  secret: string;
  events: string[];
  enabled: boolean;
  updatedAtMs: number;
}

export interface BackendWebhookTestResult {
  webhookId: string;
  success: boolean;
  message: string;
}

// --- Exact Wails Runtime Event Payloads ---

export interface SyncProgressEventPayload {
  sessionId: string;
  deviceId: string;
  deviceName: string;
  relativePath: string;
  committedOffset: number;
  totalBytes: number;
  speedMBps: number;
  compression: string;
  wireBytes: number;
  transport: string;
  status: string;
}

export interface TransportFailoverEventPayload {
  sessionId: string;
  deviceId: string;
  fromTransport: string;
  toTransport: string;
  committedOffset: number;
  usbPort: number;
  timestampMs: number;
}

export interface DropUpdatedEventPayload {
  dropId: string;
  deviceId: string;
  filename: string;
  sizeBytes: number;
  status: string;
  relocatedPath?: string;
  updatedAtMs: number;
}

export interface DeviceStatusEventPayload {
  deviceId: string;
  deviceName: string;
  connected: boolean;
  transport: string;
  adbSerial?: string;
  lastSeenMs: number;
}

export interface WailsMainApp {
  GetHubStatus: () => Promise<BackendHubStatus>;
  StartServer: () => Promise<BackendHubStatus>;
  StopServer: () => Promise<BackendHubStatus>;
  GetPairingQRData: () => Promise<BackendPairingPayload>;
  ListPairedDevices: () => Promise<BackendPairedDevice[]>;
  RevokePairedDevice: (deviceId: string) => Promise<void>;
  QueueDropFiles: (deviceId: string, filePaths: string[]) => Promise<BackendDropItem[]>;
  ListDrops: (deviceId: string) => Promise<BackendDropItem[]>;
  GetSettings: () => Promise<BackendHubSettings>;
  UpdateSettings: (settings: BackendHubSettings) => Promise<BackendHubSettings>;
  ProvisionFirewallRule: () => Promise<BackendFirewallResult>;
  GetAuditLogs: (limit: number) => Promise<BackendAuditLog[]>;
  GetAnalyticsSummary: () => Promise<BackendAnalyticsSummary>;
  ExportLogs: (format: 'csv' | 'json') => Promise<BackendExportResult>;
  GetCapabilities: () => Promise<BackendCapabilities>;
  RunBitRotCheck: (deviceId: string) => Promise<BackendBitRotReport>;
  ListWebhooks: () => Promise<BackendWebhookConfig[]>;
  SaveWebhook: (cfg: BackendWebhookConfig) => Promise<BackendWebhookConfig>;
  TestWebhook: (webhookId: string) => Promise<BackendWebhookTestResult>;
}

declare global {
  interface Window {
    go?: {
      main?: {
        App?: Partial<WailsMainApp>;
      };
    };
    runtime?: {
      EventsOn: (eventName: string, callback: (...data: unknown[]) => void) => () => void;
      EventsOff: (...eventNames: string[]) => void;
      WindowMinimise?: () => void;
      WindowToggleMaximise?: () => void;
      Quit?: () => void;
    };
  }
}

export const WAILS_EVENTS = {
  SYNC_PROGRESS: 'sync:progress',
  TRANSPORT_FAILOVER: 'transport:failover',
  DROP_UPDATED: 'drop:updated',
  DEVICE_STATUS: 'device:status',
} as const;

export function isWailsRuntime(): boolean {
  return typeof window !== 'undefined' && Boolean(window.go?.main?.App);
}

function getApp(): Partial<WailsMainApp> | undefined {
  return typeof window !== 'undefined' ? window.go?.main?.App : undefined;
}

function normalizeTransport(raw?: string): TransportType {
  const upper = (raw ?? '').toUpperCase();
  if (upper === 'USB_ADB' || upper === 'USB') return 'USB_ADB';
  if (upper === 'OTG') return 'OTG';
  if (upper === 'MTP') return 'MTP';
  return 'WIFI';
}

function normalizeCompression(raw?: string): CompressionMode {
  return (raw ?? '').toUpperCase() === 'ZSTD' ? 'ZSTD' : 'BYPASS';
}

function normalizeDropStatus(raw?: string): DropStatus {
  const upper = (raw ?? '').toUpperCase();
  if (upper === 'DELIVERED' || upper === 'SENDING' || upper === 'FAILED') {
    return upper;
  }
  return 'QUEUED';
}

function msToIso(ms?: number): string {
  if (!ms || ms <= 0) return new Date().toISOString();
  return new Date(ms).toISOString();
}

function baseName(p: string): string {
  return p.split(/[\\/]/).pop() || p;
}

function mapCapabilities(raw?: BackendCapabilities, version = '1.0.0'): HubCapabilities {
  if (!raw) {
    return {
      zstd: true,
      failover: true,
      quickDrop: true,
      bitRotVerifier: false,
      aesVault: false,
      webhooks: false,
      hardlinkViews: false,
      version,
    };
  }
  return {
    zstd: raw.v1.adaptiveZstd,
    failover: raw.v1.wifiUsbFailover,
    quickDrop: raw.v1.quickDrop,
    bitRotVerifier: raw.v2.bitRotVerifier,
    aesVault: raw.v2.aes256GcmVault,
    webhooks: raw.v2.webhooks,
    hardlinkViews: raw.v2.hardlinkDualViews,
    version,
  };
}

function mapBackendDrop(d: BackendDropItem): DropItem {
  const status = normalizeDropStatus(d.status);
  return {
    dropId: d.dropId,
    fileName: d.filename || baseName(d.sourcePath),
    sourcePath: d.sourcePath,
    targetDeviceId: d.targetDeviceId,
    targetDeviceName: d.targetDeviceId === '*' ? 'Any Paired Phone' : d.targetDeviceId,
    sizeBytes: d.sizeBytes,
    compression: /\.(dng|tiff|pdf|txt|json|log)$/i.test(d.filename || '') ? 'ZSTD' : 'BYPASS',
    status,
    progressPercent: status === 'DELIVERED' ? 100 : status === 'SENDING' ? 50 : 0,
    relocatedPath: d.relocatedPath || undefined,
    sha256: d.sha256 || undefined,
    createdAt: msToIso(d.createdAtMs),
    deliveredAt: status === 'DELIVERED' ? msToIso(d.updatedAtMs) : undefined,
  };
}

// --- Clean Browser-Preview Fallback State (used only outside Wails) ---

const nowIso = () => new Date().toISOString();
const minutesAgoIso = (m: number) => new Date(Date.now() - m * 60_000).toISOString();

const previewState = {
  status: {
    hubId: 'hub_c7c9d5win01',
    hubName: 'c7c9d5 Hub (WORKSTATION)',
    lanIp: '192.168.1.42',
    port: 8443,
    usbPort: 8443,
    serverRunning: true,
    mdnsActive: true,
    adbWatcherStatus: 'ACTIVE',
    adbVersion: '1.0.41 (Embedded)',
    connectedUsbSerials: ['R5CT90AB12X'],
    connectedDevicesCount: 2,
    pairedDevicesCount: 2,
    uptimeSeconds: 14820,
    tlsFingerprint: '9f3a7c11e4820b6dc52a49f08e173c54a16bd8229f3a7c11e4820b6dc52a49f0',
    capabilities: {
      zstd: true,
      failover: true,
      quickDrop: true,
      bitRotVerifier: false,
      aesVault: false,
      webhooks: false,
      hardlinkViews: false,
      version: '1.0.0',
    },
  } as HubStatus,
  devices: [
    {
      deviceId: 'dev-pixel9pro',
      deviceName: 'Pixel 9 Pro',
      model: 'Android Device',
      rootSubfolder: 'Pixel_9_Pro',
      publicFingerprint: '4a91c20877ef315b',
      pairedAt: minutesAgoIso(4320),
      lastSeenAt: nowIso(),
      online: true,
      activeTransport: 'USB_ADB',
      usbSerial: 'R5CT90AB12X',
      revoked: false,
    },
    {
      deviceId: 'dev-s24ultra',
      deviceName: 'Galaxy S24 Ultra',
      model: 'Android Device',
      rootSubfolder: 'Galaxy_S24_Ultra',
      publicFingerprint: '881f6da4290ebc13',
      pairedAt: minutesAgoIso(10080),
      lastSeenAt: minutesAgoIso(2),
      online: true,
      activeTransport: 'WIFI',
      revoked: false,
    },
  ] as PairedDevice[],
  transfers: [
    {
      sessionId: 'sess-8841a9c2',
      deviceId: 'dev-pixel9pro',
      deviceName: 'Pixel 9 Pro',
      fileName: 'RAW_20261212_114802.dng',
      relativePath: 'Pixel_9_Pro/2026/12/RAW_20261212_114802.dng',
      direction: 'PHONE_TO_PC',
      transport: 'USB_ADB',
      compression: 'ZSTD',
      zstdLevel: 3,
      totalBytes: 58_720_256,
      committedOffset: 41_943_040,
      wireBytes: 25_840_120,
      chunkSizeBytes: 4_194_304,
      speedMbps: 142.8,
      etaSeconds: 2,
      sha256Prefix: 'e3b0c44298fc1c14',
      failoverCount: 1,
      status: 'ACTIVE',
      updatedAt: nowIso(),
    },
    {
      sessionId: 'sess-9102b4f1',
      deviceId: 'dev-s24ultra',
      deviceName: 'Galaxy S24 Ultra',
      fileName: 'VID_20261212_091522_4K60.mp4',
      relativePath: 'Galaxy_S24_Ultra/2026/12/VID_20261212_091522_4K60.mp4',
      direction: 'PHONE_TO_PC',
      transport: 'WIFI',
      compression: 'BYPASS',
      zstdLevel: 3,
      totalBytes: 412_090_368,
      committedOffset: 247_463_936,
      wireBytes: 247_463_936,
      chunkSizeBytes: 4_194_304,
      speedMbps: 48.4,
      etaSeconds: 4,
      sha256Prefix: '7d91ab0f4e21c088',
      failoverCount: 0,
      status: 'ACTIVE',
      updatedAt: nowIso(),
    },
  ] as ActiveTransfer[],
  failoverBanner: {
    id: 'fo-101',
    sessionId: 'sess-8841a9c2',
    deviceName: 'Pixel 9 Pro',
    fileName: 'RAW_20261212_114802.dng',
    fromTransport: 'WIFI',
    toTransport: 'USB_ADB',
    resumedAtOffset: 20_971_520,
    reason: 'ADB USB cable detected (adb reverse tcp:8443) — upgraded seamlessly at chunk #5',
    timestamp: minutesAgoIso(1),
  } as FailoverEvent | null,
  drops: [
    {
      dropId: 'drop-501',
      fileName: 'c7c9d5-v1.0.0-release.apk',
      sourcePath: 'C:\\Users\\Archive\\Send_To_Phone\\c7c9d5-v1.0.0-release.apk',
      targetDeviceId: 'dev-pixel9pro',
      targetDeviceName: 'Pixel 9 Pro',
      sizeBytes: 18_450_112,
      compression: 'BYPASS',
      status: 'DELIVERED',
      progressPercent: 100,
      relocatedPath: 'C:\\Users\\Archive\\Send_To_Phone\\_Sent\\c7c9d5-v1.0.0-release.apk',
      sha256: '4f9b2c1a88e0f12d4a5b6c7d8e9f0123456789abcdef0123456789abcdef1234',
      createdAt: minutesAgoIso(14),
      deliveredAt: minutesAgoIso(13),
    },
    {
      dropId: 'drop-502',
      fileName: 'Lightroom_LUT_Pack_2026.zip',
      sourcePath: 'C:\\Users\\Archive\\Send_To_Phone\\Lightroom_LUT_Pack_2026.zip',
      targetDeviceId: 'dev-s24ultra',
      targetDeviceName: 'Galaxy S24 Ultra',
      sizeBytes: 6_291_456,
      compression: 'BYPASS',
      status: 'QUEUED',
      progressPercent: 0,
      createdAt: minutesAgoIso(1),
    },
  ] as DropItem[],
  settings: {
    hubName: 'c7c9d5 Hub (WORKSTATION)',
    archiveRoot: 'D:\\MediaArchive\\c7c9d5',
    sortingTemplate: 'Device/YYYY/MM',
    dropFolderPath: 'D:\\MediaArchive\\c7c9d5\\Send_To_Phone',
    relocateToSent: true,
    port: 8443,
    usbPort: 8443,
    zstdLevel: 3,
    adaptiveZstdEnabled: true,
    autoStartTray: true,
    firewallRuleInstalled: false,
  } as HubSettings,
  bitRot: {
    enabled: false,
    v2Ready: true,
    manifestPath: 'D:\\MediaArchive\\c7c9d5\\checksums.sha256',
    lastScanAt: minutesAgoIso(1440),
    verifiedFiles: 12_480,
    mismatchedFiles: 0,
    missingFiles: 0,
    status: 'PREVIEW_V2',
  } as BitRotStatus,
  vault: {
    enabled: false,
    v2Ready: true,
    cipherSuite: 'AES-256-GCM + Argon2id KDF',
    folders: [
      {
        id: 'vf-1',
        folderPath: 'D:\\MediaArchive\\c7c9d5\\Private_IDs',
        cipher: 'AES-256-GCM',
        keyDerivation: 'Argon2id',
        locked: true,
        fileCount: 34,
      },
      {
        id: 'vf-2',
        folderPath: 'D:\\MediaArchive\\c7c9d5\\Tax_Documents_2026',
        cipher: 'AES-256-GCM',
        keyDerivation: 'Argon2id',
        locked: true,
        fileCount: 112,
      },
    ],
  } as VaultStatus,
  webhooks: [
    {
      id: 'wh-1',
      name: 'Local Immich Server',
      provider: 'IMMICH',
      url: 'http://192.168.1.50:2283/api/jobs/library-scan',
      enabled: true,
      events: ['SYNC_COMPLETED'],
      lastStatus: 200,
      lastTriggeredAt: minutesAgoIso(45),
    },
    {
      id: 'wh-2',
      name: 'PhotoPrism Indexer',
      provider: 'PHOTOPRISM',
      url: 'http://192.168.1.50:2342/api/v1/index',
      enabled: false,
      events: ['SYNC_COMPLETED', 'DROP_DELIVERED'],
    },
    {
      id: 'wh-3',
      name: 'Jellyfin Media Refresh',
      provider: 'JELLYFIN',
      url: 'http://192.168.1.50:8096/Library/Refresh',
      enabled: false,
      events: ['SYNC_COMPLETED'],
    },
  ] as WebhookTarget[],
  reports: {
    logs: [
      {
        id: 'log-1',
        sessionId: 'sess-8840a100',
        timestamp: minutesAgoIso(8),
        deviceName: 'Pixel 9 Pro',
        fileName: 'IMG_20261212_112011.dng',
        relativePath: 'Pixel_9_Pro/2026/12/IMG_20261212_112011.dng',
        direction: 'PHONE_TO_PC',
        transport: 'USB_ADB',
        compression: 'ZSTD',
        rawBytes: 49_283_072,
        wireBytes: 29_102_440,
        failoverCount: 1,
        sha256: 'a1b2c3d4e5f60718293a4b5c6d7e8f90a1b2c3d4e5f60718293a4b5c6d7e8f90',
        verified: true,
        status: 'VERIFIED',
      },
      {
        id: 'log-2',
        sessionId: 'sess-8839f412',
        timestamp: minutesAgoIso(22),
        deviceName: 'Pixel 9 Pro',
        fileName: 'IMG_20261212_105504.jpg',
        relativePath: 'Pixel_9_Pro/2026/12/IMG_20261212_105504.jpg',
        direction: 'PHONE_TO_PC',
        transport: 'WIFI',
        compression: 'BYPASS',
        rawBytes: 6_842_110,
        wireBytes: 6_842_110,
        failoverCount: 0,
        sha256: '9f8e7d6c5b4a39281706f5e4d3c2b1a09f8e7d6c5b4a39281706f5e4d3c2b1a0',
        verified: true,
        status: 'VERIFIED',
      },
      {
        id: 'log-3',
        sessionId: 'sess-8832c901',
        timestamp: minutesAgoIso(55),
        deviceName: 'Galaxy S24 Ultra',
        fileName: 'VID_20261212_081140_8K.mp4',
        relativePath: 'Galaxy_S24_Ultra/2026/12/VID_20261212_081140_8K.mp4',
        direction: 'PHONE_TO_PC',
        transport: 'WIFI',
        compression: 'BYPASS',
        rawBytes: 842_006_528,
        wireBytes: 842_006_528,
        failoverCount: 1,
        sha256: '3c4d5e6f7a8b9c0d1e2f3a4b5c6d7e8f3c4d5e6f7a8b9c0d1e2f3a4b5c6d7e8f',
        verified: true,
        status: 'VERIFIED',
      },
      {
        id: 'log-4',
        sessionId: 'drop-501',
        timestamp: minutesAgoIso(13),
        deviceName: 'Pixel 9 Pro',
        fileName: 'c7c9d5-v1.0.0-release.apk',
        relativePath: '/sdcard/Download/c7c9d5Drop/c7c9d5-v1.0.0-release.apk',
        direction: 'PC_TO_PHONE_DROP',
        transport: 'USB_ADB',
        compression: 'BYPASS',
        rawBytes: 18_450_112,
        wireBytes: 18_450_112,
        failoverCount: 0,
        sha256: '4f9b2c1a88e0f12d4a5b6c7d8e9f0123456789abcdef0123456789abcdef1234',
        verified: true,
        status: 'VERIFIED',
      },
    ],
    monthlyBreakdown: [
      { month: '2026-09', photoBytes: 8_400_000_000, videoBytes: 21_600_000_000, otherBytes: 1_200_000_000, fileCount: 1840 },
      { month: '2026-10', photoBytes: 11_200_000_000, videoBytes: 18_900_000_000, otherBytes: 2_100_000_000, fileCount: 2310 },
      { month: '2026-11', photoBytes: 9_700_000_000, videoBytes: 28_400_000_000, otherBytes: 1_500_000_000, fileCount: 2195 },
      { month: '2026-12', photoBytes: 6_300_000_000, videoBytes: 14_200_000_000, otherBytes: 980_000_000, fileCount: 1420 },
    ],
    failoverTimeline: [
      {
        id: 'fo-101',
        sessionId: 'sess-8841a9c2',
        deviceName: 'Pixel 9 Pro',
        fileName: 'RAW_20261212_114802.dng',
        fromTransport: 'WIFI',
        toTransport: 'USB_ADB',
        resumedAtOffset: 20_971_520,
        reason: 'USB cable plugged in — auto-upgraded to adb reverse tunnel',
        timestamp: minutesAgoIso(1),
      },
      {
        id: 'fo-100',
        sessionId: 'sess-8832c901',
        deviceName: 'Galaxy S24 Ultra',
        fileName: 'VID_20261212_081140_8K.mp4',
        fromTransport: 'USB_ADB',
        toTransport: 'WIFI',
        resumedAtOffset: 515_899_392,
        reason: 'USB cable unplugged mid-video — resumed seamlessly over Wi-Fi LAN',
        timestamp: minutesAgoIso(57),
      },
    ],
    totalRawBytes: 124_650_000_000,
    totalWireBytes: 109_420_000_000,
    totalVerifiedFiles: 7_765,
    totalFailovers: 14,
  } as ReportsData,
};

function generatePreviewPairing(): PairingPayload {
  const nonce = Math.random().toString(16).slice(2, 10).toUpperCase();
  const fp = previewState.status.tlsFingerprint;
  const uri = `c7c9d5://pair?host=${encodeURIComponent(previewState.status.lanIp)}&port=${previewState.settings.port}&fp=${fp}&nonce=${nonce}&hubId=${encodeURIComponent(previewState.status.hubId)}&name=${encodeURIComponent(previewState.status.hubName)}`;
  return {
    hubId: previewState.status.hubId,
    hubName: previewState.status.hubName,
    lanIp: previewState.status.lanIp,
    port: previewState.settings.port,
    tlsFingerprint: fp,
    pairingNonce: nonce,
    pairingUri: uri,
    expiresAt: new Date(Date.now() + 10 * 60_000).toISOString(),
  };
}

export const wailsBridge = {
  isWails: isWailsRuntime,

  async getHubStatus(): Promise<HubStatus> {
    const app = getApp();
    if (app?.GetHubStatus) {
      const [raw, caps] = await Promise.all([
        app.GetHubStatus(),
        app.GetCapabilities ? app.GetCapabilities() : Promise.resolve(undefined),
      ]);
      const serials = raw.adb?.connectedSerials ?? [];
      return {
        hubId: raw.hubId,
        hubName: raw.hubName,
        lanIp: raw.lanIp,
        port: raw.httpsPort,
        usbPort: raw.usbPort,
        serverRunning: raw.running,
        mdnsActive: raw.mdnsActive,
        adbWatcherStatus: !raw.adb?.available
          ? 'UNAVAILABLE'
          : serials.length > 0
          ? 'ACTIVE'
          : 'SEARCHING',
        adbVersion: raw.adb?.usingEmbedded ? 'Embedded ADB' : raw.adb?.binaryPath || 'System ADB',
        connectedUsbSerials: serials,
        connectedDevicesCount: serials.length,
        pairedDevicesCount: raw.pairedCount,
        uptimeSeconds: 0,
        tlsFingerprint: raw.tlsFingerprint,
        capabilities: mapCapabilities(caps, raw.version),
      };
    }
    return { ...previewState.status };
  },

  async startServer(): Promise<HubStatus> {
    const app = getApp();
    if (app?.StartServer) {
      await app.StartServer();
      return this.getHubStatus();
    }
    previewState.status.serverRunning = true;
    return { ...previewState.status };
  },

  async stopServer(): Promise<HubStatus> {
    const app = getApp();
    if (app?.StopServer) {
      await app.StopServer();
      return this.getHubStatus();
    }
    previewState.status.serverRunning = false;
    return { ...previewState.status };
  },

  async getPairedDevices(): Promise<PairedDevice[]> {
    const app = getApp();
    if (app?.ListPairedDevices) {
      const list = await app.ListPairedDevices();
      return (list ?? []).map((d) => ({
        deviceId: d.deviceId,
        deviceName: d.deviceName,
        model: 'Android Device',
        rootSubfolder: d.isolatedRoot,
        publicFingerprint: d.publicFingerprint,
        pairedAt: msToIso(d.createdAtMs),
        lastSeenAt: msToIso(d.lastSeenAtMs),
        online: !d.revoked && Date.now() - d.lastSeenAtMs < 5 * 60_000,
        activeTransport: !d.revoked ? 'WIFI' : undefined,
        revoked: d.revoked,
      }));
    }
    return [...previewState.devices];
  },

  async revokeDevice(deviceId: string): Promise<void> {
    const app = getApp();
    if (app?.RevokePairedDevice) {
      await app.RevokePairedDevice(deviceId);
      return;
    }
    previewState.devices = previewState.devices.map((d) =>
      d.deviceId === deviceId ? { ...d, revoked: true, online: false } : d
    );
  },

  async getActiveTransfers(): Promise<ActiveTransfer[]> {
    // Active transfer progress streams live via `sync:progress` Wails events.
    if (isWailsRuntime()) {
      return [];
    }
    return [...previewState.transfers];
  },

  async getDropQueue(deviceId = ''): Promise<DropItem[]> {
    const app = getApp();
    if (app?.ListDrops) {
      const items = await app.ListDrops(deviceId);
      return (items ?? []).map(mapBackendDrop);
    }
    return [...previewState.drops];
  },

  async queueQuickDrop(deviceId: string, filePaths: string[]): Promise<DropItem[]> {
    const app = getApp();
    if (app?.QueueDropFiles) {
      const created = await app.QueueDropFiles(deviceId, filePaths);
      return (created ?? []).map(mapBackendDrop);
    }
    const device = previewState.devices.find((d) => d.deviceId === deviceId);
    const created: DropItem[] = filePaths.map((fp, idx) => {
      const name = baseName(fp);
      return {
        dropId: `drop-${Date.now()}-${idx}`,
        fileName: name,
        sourcePath: fp,
        targetDeviceId: deviceId,
        targetDeviceName: device?.deviceName ?? 'Paired Phone',
        sizeBytes: 2_450_000 + idx * 820_000,
        compression: /\.(dng|tiff|pdf|txt|json|log)$/i.test(name) ? 'ZSTD' : 'BYPASS',
        status: 'QUEUED',
        progressPercent: 0,
        createdAt: nowIso(),
      };
    });
    previewState.drops = [...created, ...previewState.drops];
    return created;
  },

  async pickFilesForDrop(): Promise<string[]> {
    return [];
  },

  async getPairingInfo(): Promise<PairingPayload> {
    const app = getApp();
    if (app?.GetPairingQRData) {
      const res = await app.GetPairingQRData();
      const qrDataUrl = res.qrBase64Png
        ? res.qrBase64Png.startsWith('data:')
          ? res.qrBase64Png
          : `data:image/png;base64,${res.qrBase64Png}`
        : undefined;
      return {
        hubId: res.hubId,
        hubName: res.hubName,
        lanIp: res.host,
        port: res.port,
        tlsFingerprint: res.fingerprint,
        pairingNonce: res.nonce,
        pairingUri: res.uri,
        qrDataUrl,
        expiresAt: msToIso(res.expiresAtMs),
      };
    }
    return generatePreviewPairing();
  },

  async installFirewallRule(): Promise<{ ok: boolean; message: string }> {
    const app = getApp();
    if (app?.ProvisionFirewallRule) {
      const res = await app.ProvisionFirewallRule();
      return {
        ok: res.provisioned,
        message:
          res.output ||
          (res.provisioned
            ? `Rule "${res.ruleName}" configured for inbound TCP port ${res.port}.`
            : `Firewall command returned non-zero for port ${res.port}.`),
      };
    }
    previewState.settings.firewallRuleInstalled = true;
    return {
      ok: true,
      message: `Inbound TCP port ${previewState.settings.port} rule prepared for c7c9d5 Hub (preview mode).`,
    };
  },

  async getSettings(): Promise<HubSettings> {
    const app = getApp();
    if (app?.GetSettings) {
      const raw = await app.GetSettings();
      return {
        hubName: raw.hubName,
        archiveRoot: raw.archiveRoot,
        sortingTemplate: raw.sortingTemplate,
        dropFolderPath: raw.dropFolder,
        relocateToSent: raw.relocateSentDrops,
        port: raw.httpsPort,
        usbPort: raw.usbPort,
        zstdLevel: raw.zstdLevel,
        adaptiveZstdEnabled: true,
        autoStartTray: raw.autoStartTray,
        firewallRuleInstalled: previewState.settings.firewallRuleInstalled,
      };
    }
    return { ...previewState.settings };
  },

  async saveSettings(settings: HubSettings): Promise<HubSettings> {
    const app = getApp();
    if (app?.UpdateSettings) {
      const payload: BackendHubSettings = {
        hubName: settings.hubName || previewState.status.hubName,
        archiveRoot: settings.archiveRoot,
        sortingTemplate: settings.sortingTemplate,
        dropFolder: settings.dropFolderPath,
        relocateSentDrops: settings.relocateToSent,
        httpsPort: settings.port,
        usbPort: settings.usbPort,
        zstdLevel: settings.zstdLevel,
        autoStartTray: settings.autoStartTray,
      };
      const updated = await app.UpdateSettings(payload);
      return {
        hubName: updated.hubName,
        archiveRoot: updated.archiveRoot,
        sortingTemplate: updated.sortingTemplate,
        dropFolderPath: updated.dropFolder,
        relocateToSent: updated.relocateSentDrops,
        port: updated.httpsPort,
        usbPort: updated.usbPort,
        zstdLevel: updated.zstdLevel,
        adaptiveZstdEnabled: settings.adaptiveZstdEnabled,
        autoStartTray: updated.autoStartTray,
        firewallRuleInstalled: settings.firewallRuleInstalled,
      };
    }
    previewState.settings = { ...settings };
    previewState.status.port = settings.port;
    previewState.status.usbPort = settings.usbPort;
    return { ...previewState.settings };
  },

  async pickDirectory(_currentPath: string): Promise<string | null> {
    return null;
  },

  async getBitRotStatus(): Promise<BitRotStatus> {
    const app = getApp();
    if (app?.GetSettings) {
      const settings = await app.GetSettings();
      return {
        enabled: false,
        v2Ready: true,
        manifestPath: `${settings.archiveRoot.replace(/[\\/]$/, '')}\\checksums.sha256`,
        verifiedFiles: 0,
        mismatchedFiles: 0,
        missingFiles: 0,
        status: 'PREVIEW_V2',
      };
    }
    return { ...previewState.bitRot };
  },

  async runBitRotScan(deviceId = ''): Promise<BitRotStatus> {
    const app = getApp();
    if (app?.RunBitRotCheck) {
      const report = await app.RunBitRotCheck(deviceId);
      return {
        enabled: true,
        v2Ready: true,
        manifestPath: previewState.bitRot.manifestPath,
        lastScanAt: msToIso(report.completedAtMs),
        verifiedFiles: report.verifiedFiles,
        mismatchedFiles: report.mismatched,
        missingFiles: report.missingFiles,
        status: report.mismatched > 0 || report.missingFiles > 0 ? 'ISSUES_FOUND' : 'HEALTHY',
      };
    }
    previewState.bitRot = {
      ...previewState.bitRot,
      lastScanAt: nowIso(),
      status: previewState.status.capabilities.bitRotVerifier ? 'HEALTHY' : 'PREVIEW_V2',
    };
    return { ...previewState.bitRot };
  },

  async getVaultStatus(): Promise<VaultStatus> {
    return { ...previewState.vault };
  },

  async getWebhooks(): Promise<WebhookTarget[]> {
    const app = getApp();
    if (app?.ListWebhooks) {
      const list = await app.ListWebhooks();
      return (list ?? []).map((w) => ({
        id: w.id,
        name: w.name,
        provider: (w.targetType.toUpperCase() as WebhookProvider) || 'CUSTOM',
        url: w.endpointUrl,
        enabled: w.enabled,
        events: (w.events ?? []) as WebhookEventTrigger[],
        lastTriggeredAt: w.updatedAtMs ? msToIso(w.updatedAtMs) : undefined,
      }));
    }
    return [...previewState.webhooks];
  },

  async saveWebhooks(webhooks: WebhookTarget[]): Promise<WebhookTarget[]> {
    const app = getApp();
    if (app?.SaveWebhook) {
      const saved: WebhookTarget[] = [];
      for (const w of webhooks) {
        const res = await app.SaveWebhook({
          id: w.id,
          name: w.name,
          targetType: w.provider,
          endpointUrl: w.url,
          secret: '',
          events: w.events,
          enabled: w.enabled,
          updatedAtMs: Date.now(),
        });
        saved.push({
          id: res.id,
          name: res.name,
          provider: (res.targetType.toUpperCase() as WebhookProvider) || w.provider,
          url: res.endpointUrl,
          enabled: res.enabled,
          events: (res.events ?? w.events) as WebhookEventTrigger[],
          lastTriggeredAt: res.updatedAtMs ? msToIso(res.updatedAtMs) : w.lastTriggeredAt,
        });
      }
      return saved;
    }
    previewState.webhooks = [...webhooks];
    return [...previewState.webhooks];
  },

  async testWebhook(webhookId: string): Promise<{ ok: boolean; status: number; message: string }> {
    const app = getApp();
    if (app?.TestWebhook) {
      const res = await app.TestWebhook(webhookId);
      return {
        ok: res.success,
        status: res.success ? 200 : 400,
        message: res.message,
      };
    }
    return {
      ok: true,
      status: 200,
      message: 'Dry-run webhook payload validated (V2 delivery worker stub).',
    };
  },

  async getReports(): Promise<ReportsData> {
    const app = getApp();
    if (app?.GetAuditLogs && app?.GetAnalyticsSummary) {
      const [auditLogs, summary] = await Promise.all([
        app.GetAuditLogs(250),
        app.GetAnalyticsSummary(),
      ]);

      const logs: TransferLogEntry[] = (auditLogs ?? []).map((l) => ({
        id: String(l.id),
        sessionId: l.sessionId,
        timestamp: msToIso(l.createdAtMs),
        deviceName: l.deviceId,
        fileName: baseName(l.relativePath),
        relativePath: l.relativePath,
        direction: l.direction === 'PC_TO_PHONE_DROP' ? 'PC_TO_PHONE_DROP' : 'PHONE_TO_PC',
        transport: normalizeTransport(l.transport),
        compression: normalizeCompression(l.compression),
        rawBytes: l.rawBytes,
        wireBytes: l.wireBytes,
        failoverCount: l.failoverCount,
        sha256: l.sha256,
        verified: l.status === 'VERIFIED' || l.status === 'DELIVERED',
        status: l.status === 'FAILED' ? 'FAILED' : 'VERIFIED',
      }));

      const monthlyBreakdown: MonthlyBreakdown[] = (summary.monthly ?? []).map((m) => {
        const totalFiles = Math.max(1, m.photoCount + m.videoCount + m.otherCount);
        return {
          month: m.month,
          photoBytes: Math.round((m.totalBytes * m.photoCount) / totalFiles),
          videoBytes: Math.round((m.totalBytes * m.videoCount) / totalFiles),
          otherBytes: Math.round((m.totalBytes * m.otherCount) / totalFiles),
          fileCount: m.photoCount + m.videoCount + m.otherCount,
        };
      });

      return {
        logs,
        monthlyBreakdown,
        failoverTimeline: [],
        totalRawBytes: summary.totalRawBytes,
        totalWireBytes: summary.totalWireBytes,
        totalVerifiedFiles: summary.totalTransfers,
        totalFailovers: summary.failoverCount,
      };
    }
    return { ...previewState.reports };
  },

  async exportReport(format: 'csv' | 'json'): Promise<{ content: string; fileName: string; savedPath?: string }> {
    const app = getApp();
    if (app?.ExportLogs) {
      const res = await app.ExportLogs(format);
      return {
        content: '',
        fileName: baseName(res.filePath),
        savedPath: res.filePath,
      };
    }
    const reports = previewState.reports;
    const stamp = new Date().toISOString().slice(0, 10);
    if (format === 'json') {
      return {
        fileName: `c7c9d5-verified-report-${stamp}.json`,
        content: JSON.stringify(reports, null, 2),
      };
    }
    const headers = [
      'Timestamp',
      'SessionID',
      'Device',
      'FileName',
      'Direction',
      'Transport',
      'Compression',
      'RawBytes',
      'WireBytes',
      'Failovers',
      'SHA256',
      'Status',
    ];
    const rows = reports.logs.map((l) =>
      [
        l.timestamp,
        l.sessionId,
        l.deviceName,
        l.fileName,
        l.direction,
        l.transport,
        l.compression,
        l.rawBytes,
        l.wireBytes,
        l.failoverCount,
        l.sha256,
        l.status,
      ]
        .map((v) => `"${String(v).replace(/"/g, '""')}"`)
        .join(',')
    );
    return {
      fileName: `c7c9d5-verified-report-${stamp}.csv`,
      content: [headers.join(','), ...rows].join('\n'),
    };
  },

  getPreviewFailover(): FailoverEvent | null {
    return previewState.failoverBanner;
  },

  subscribeEvents(handlers: {
    onSyncProgress?: (transfer: ActiveTransfer) => void;
    onTransportFailover?: (event: FailoverEvent) => void;
    onDropUpdated?: (drop: DropItem) => void;
    onDeviceStatus?: (device: PairedDevice) => void;
  }): () => void {
    const rt = window.runtime;
    if (!rt?.EventsOn) {
      return () => undefined;
    }
    const unsubs: Array<() => void> = [];

    if (handlers.onSyncProgress) {
      unsubs.push(
        rt.EventsOn(WAILS_EVENTS.SYNC_PROGRESS, (raw) => {
          if (!raw || typeof raw !== 'object') return;
          const p = raw as SyncProgressEventPayload;
          const remaining = Math.max(0, p.totalBytes - p.committedOffset);
          const bytesPerSec = p.speedMBps > 0 ? p.speedMBps * 1024 * 1024 : 0;
          handlers.onSyncProgress?.({
            sessionId: p.sessionId,
            deviceId: p.deviceId,
            deviceName: p.deviceName || p.deviceId,
            fileName: baseName(p.relativePath),
            relativePath: p.relativePath,
            direction: 'PHONE_TO_PC',
            transport: normalizeTransport(p.transport),
            compression: normalizeCompression(p.compression),
            zstdLevel: 3,
            totalBytes: p.totalBytes,
            committedOffset: p.committedOffset,
            wireBytes: p.wireBytes,
            chunkSizeBytes: 4_194_304,
            speedMbps: p.speedMBps || 0,
            etaSeconds: bytesPerSec > 0 ? Math.ceil(remaining / bytesPerSec) : 0,
            failoverCount: 0,
            status:
              p.status === 'COMMITTED' || p.status === 'COMPLETED'
                ? 'COMPLETED'
                : p.status === 'ABORTED' || p.status === 'FAILED'
                ? 'FAILED'
                : 'ACTIVE',
            updatedAt: new Date().toISOString(),
          });
        })
      );
    }

    if (handlers.onTransportFailover) {
      unsubs.push(
        rt.EventsOn(WAILS_EVENTS.TRANSPORT_FAILOVER, (raw) => {
          if (!raw || typeof raw !== 'object') return;
          const p = raw as TransportFailoverEventPayload;
          const fromT = normalizeTransport(p.fromTransport);
          const toT = normalizeTransport(p.toTransport);
          handlers.onTransportFailover?.({
            id: `fo-${p.sessionId || p.deviceId}-${p.timestampMs || Date.now()}`,
            sessionId: p.sessionId,
            deviceName: p.deviceId,
            fileName: p.sessionId ? `Session ${p.sessionId.slice(0, 8)}` : 'Active transfer',
            fromTransport: fromT,
            toTransport: toT,
            resumedAtOffset: p.committedOffset || 0,
            reason:
              toT === 'USB_ADB'
                ? `ADB USB reverse bound on port ${p.usbPort || 8443} — upgraded seamlessly`
                : 'Fell back to Wi-Fi LAN from last committed 4MB chunk',
            timestamp: msToIso(p.timestampMs),
          });
        })
      );
    }

    if (handlers.onDropUpdated) {
      unsubs.push(
        rt.EventsOn(WAILS_EVENTS.DROP_UPDATED, (raw) => {
          if (!raw || typeof raw !== 'object') return;
          const p = raw as DropUpdatedEventPayload;
          const status = normalizeDropStatus(p.status);
          handlers.onDropUpdated?.({
            dropId: p.dropId,
            fileName: p.filename,
            sourcePath: p.filename,
            targetDeviceId: p.deviceId,
            targetDeviceName: p.deviceId === '*' ? 'Any Paired Phone' : p.deviceId,
            sizeBytes: p.sizeBytes,
            compression: 'BYPASS',
            status,
            progressPercent: status === 'DELIVERED' ? 100 : status === 'SENDING' ? 50 : 0,
            relocatedPath: p.relocatedPath,
            createdAt: msToIso(p.updatedAtMs),
            deliveredAt: status === 'DELIVERED' ? msToIso(p.updatedAtMs) : undefined,
          });
        })
      );
    }

    if (handlers.onDeviceStatus) {
      unsubs.push(
        rt.EventsOn(WAILS_EVENTS.DEVICE_STATUS, (raw) => {
          if (!raw || typeof raw !== 'object') return;
          const p = raw as DeviceStatusEventPayload;
          handlers.onDeviceStatus?.({
            deviceId: p.deviceId,
            deviceName: p.deviceName || p.deviceId,
            model: 'Android Device',
            rootSubfolder: p.deviceName || p.deviceId,
            publicFingerprint: '',
            pairedAt: msToIso(p.lastSeenMs),
            lastSeenAt: msToIso(p.lastSeenMs),
            online: p.connected,
            activeTransport: p.transport ? normalizeTransport(p.transport) : undefined,
            usbSerial: p.adbSerial,
            revoked: false,
          });
        })
      );
    }

    return () => {
      for (const unsub of unsubs) {
        try {
          unsub();
        } catch {
          // ignore cleanup errors
        }
      }
    };
  },

  windowControls: {
    minimise: () => window.runtime?.WindowMinimise?.(),
    toggleMaximise: () => window.runtime?.WindowToggleMaximise?.(),
    quit: () => window.runtime?.Quit?.(),
  },
};
