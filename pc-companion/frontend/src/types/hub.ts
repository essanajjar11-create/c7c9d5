export type TabId =
  | 'dashboard'
  | 'pairing'
  | 'settings'
  | 'vault'
  | 'webhooks'
  | 'reports';

export type TransportType = 'USB' | 'USB_ADB' | 'WIFI' | 'OTG' | 'MTP';

export type CompressionMode = 'ZSTD' | 'RAW' | 'BYPASS';

export type DropStatus = 'QUEUED' | 'SENDING' | 'DELIVERED' | 'FAILED';

export interface HubStatus {
  hubId: string;
  hubName: string;
  lanIp: string;
  port: number;
  usbPort: number;
  serverRunning: boolean;
  mdnsActive: boolean;
  adbWatcherStatus: 'ACTIVE' | 'SEARCHING' | 'UNAVAILABLE' | 'IDLE';
  adbVersion: string;
  connectedUsbSerials: string[];
  connectedDevicesCount: number;
  pairedDevicesCount: number;
  uptimeSeconds: number;
  tlsFingerprint: string;
  capabilities: HubCapabilities;
}

export interface HubCapabilities {
  zstd: boolean;
  failover: boolean;
  quickDrop: boolean;
  bitRotVerifier: boolean;
  aesVault: boolean;
  webhooks: boolean;
  hardlinkViews: boolean;
  version: string;
}

export interface PairedDevice {
  deviceId: string;
  deviceName: string;
  model: string;
  rootSubfolder: string;
  publicFingerprint: string;
  pairedAt: string;
  lastSeenAt: string;
  online: boolean;
  activeTransport?: TransportType;
  usbSerial?: string;
  revoked: boolean;
}

export interface ActiveTransfer {
  sessionId: string;
  deviceId: string;
  deviceName: string;
  fileName: string;
  relativePath: string;
  direction: 'PHONE_TO_PC' | 'PC_TO_PHONE_DROP';
  transport: TransportType;
  compression: CompressionMode;
  zstdLevel: number;
  totalBytes: number;
  committedOffset: number;
  wireBytes: number;
  chunkSizeBytes: number;
  speedMbps: number;
  etaSeconds: number;
  sha256Prefix?: string;
  failoverCount: number;
  status: 'ACTIVE' | 'PAUSED' | 'VERIFYING' | 'COMPLETED' | 'FAILED';
  updatedAt: string;
}

export interface FailoverEvent {
  id: string;
  sessionId: string;
  deviceName: string;
  fileName: string;
  fromTransport: TransportType;
  toTransport: TransportType;
  resumedAtOffset: number;
  reason: string;
  timestamp: string;
}

export interface DropItem {
  dropId: string;
  fileName: string;
  sourcePath: string;
  targetDeviceId: string;
  targetDeviceName: string;
  sizeBytes: number;
  compression: CompressionMode;
  status: DropStatus;
  progressPercent: number;
  relocatedPath?: string;
  sha256?: string;
  createdAt: string;
  deliveredAt?: string;
}

export interface PairingPayload {
  hubId: string;
  hubName: string;
  lanIp: string;
  port: number;
  tlsFingerprint: string;
  pairingNonce: string;
  pairingUri: string;
  qrDataUrl?: string;
  expiresAt: string;
}

export interface HubSettings {
  hubName?: string;
  archiveRoot: string;
  sortingTemplate: string;
  dropFolderPath: string;
  relocateToSent: boolean;
  port: number;
  usbPort: number;
  zstdLevel: number;
  adaptiveZstdEnabled: boolean;
  autoStartTray: boolean;
  firewallRuleInstalled: boolean;
}

export interface BitRotStatus {
  enabled: boolean;
  v2Ready: boolean;
  manifestPath: string;
  lastScanAt?: string;
  verifiedFiles: number;
  mismatchedFiles: number;
  missingFiles: number;
  status: 'IDLE' | 'SCANNING' | 'HEALTHY' | 'ISSUES_FOUND' | 'PREVIEW_V2';
}

export interface VaultFolderEntry {
  id: string;
  folderPath: string;
  cipher: 'AES-256-GCM';
  keyDerivation: 'Argon2id';
  locked: boolean;
  fileCount: number;
}

export interface VaultStatus {
  enabled: boolean;
  v2Ready: boolean;
  cipherSuite: string;
  folders: VaultFolderEntry[];
}

export type WebhookProvider = 'IMMICH' | 'PHOTOPRISM' | 'JELLYFIN' | 'PLEX' | 'CUSTOM';

export type WebhookEventTrigger =
  | 'SYNC_COMPLETED'
  | 'DROP_DELIVERED'
  | 'FAILOVER_OCCURRED'
  | 'BITROT_ALERT';

export interface WebhookTarget {
  id: string;
  name: string;
  provider: WebhookProvider;
  url: string;
  enabled: boolean;
  events: WebhookEventTrigger[];
  lastStatus?: number;
  lastTriggeredAt?: string;
}

export interface TransferLogEntry {
  id: string;
  sessionId: string;
  timestamp: string;
  deviceName: string;
  fileName: string;
  relativePath: string;
  direction: 'PHONE_TO_PC' | 'PC_TO_PHONE_DROP';
  transport: TransportType;
  compression: CompressionMode;
  rawBytes: number;
  wireBytes: number;
  failoverCount: number;
  sha256: string;
  verified: boolean;
  status: 'VERIFIED' | 'FAILED';
}

export interface MonthlyBreakdown {
  month: string;
  photoBytes: number;
  videoBytes: number;
  otherBytes: number;
  fileCount: number;
}

export interface ReportsData {
  logs: TransferLogEntry[];
  monthlyBreakdown: MonthlyBreakdown[];
  failoverTimeline: FailoverEvent[];
  totalRawBytes: number;
  totalWireBytes: number;
  totalVerifiedFiles: number;
  totalFailovers: number;
}

export interface ToastMessage {
  id: string;
  title: string;
  description?: string;
  variant: 'success' | 'info' | 'warning' | 'error';
}
