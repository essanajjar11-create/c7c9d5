import React, { useCallback, useEffect, useState } from 'react';
import { Minus, Square, X as CloseIcon } from 'lucide-react';
import type {
  ActiveTransfer,
  BitRotStatus,
  DropItem,
  FailoverEvent,
  HubSettings,
  HubStatus,
  PairedDevice,
  PairingPayload,
  ReportsData,
  TabId,
  ToastMessage,
  VaultStatus,
  WebhookTarget,
} from './types/hub';
import { wailsBridge } from './lib/wailsBridge';
import { Sidebar } from './components/Sidebar';
import { ToastContainer } from './components/ToastContainer';
import { DashboardTab } from './tabs/DashboardTab';
import { PairingTab } from './tabs/PairingTab';
import { SettingsTab } from './tabs/SettingsTab';
import { VaultTab } from './tabs/VaultTab';
import { WebhooksTab } from './tabs/WebhooksTab';
import { ReportsTab } from './tabs/ReportsTab';

function getInitialTheme(): 'light' | 'dark' {
  if (typeof window === 'undefined') return 'dark';
  const stored = window.localStorage.getItem('c7c9d5-theme');
  if (stored === 'light' || stored === 'dark') return stored;
  return window.matchMedia('(prefers-color-scheme: dark)').matches ? 'dark' : 'light';
}

const TAB_TITLES: Record<TabId, { title: string; subtitle: string }> = {
  dashboard: {
    title: 'Live Dashboard & Quick Drop',
    subtitle: 'Real-time Wi-Fi ↔ USB sync telemetry and instant PC → Phone file drops',
  },
  pairing: {
    title: 'Pairing & Security Center',
    subtitle: 'Pinned local TLS, QR pairing, device revocation, and Windows Firewall',
  },
  settings: {
    title: 'Archive & Organization Settings',
    subtitle: 'Strictly non-destructive archive root, sorting rules, drop folder, and Zstd engine',
  },
  vault: {
    title: 'Bit-Rot & Vault Tools',
    subtitle: 'SHA-256 integrity manifests and AES-256-GCM per-folder Vault (V2-Ready)',
  },
  webhooks: {
    title: 'Webhooks & Automation',
    subtitle: 'Immich, PhotoPrism, Jellyfin, and Plex post-sync triggers (V2-Ready)',
  },
  reports: {
    title: 'Verified Reports & Logs',
    subtitle: 'Transfer audit ledger, storage analytics, failover timeline, and CSV/JSON exports',
  },
};

export const App: React.FC = () => {
  const [theme, setTheme] = useState<'light' | 'dark'>(getInitialTheme);
  const [activeTab, setActiveTab] = useState<TabId>('dashboard');
  const [loading, setLoading] = useState(true);

  const [status, setStatus] = useState<HubStatus | null>(null);
  const [devices, setDevices] = useState<PairedDevice[]>([]);
  const [transfers, setTransfers] = useState<ActiveTransfer[]>([]);
  const [drops, setDrops] = useState<DropItem[]>([]);
  const [failoverBanner, setFailoverBanner] = useState<FailoverEvent | null>(null);
  const [pairing, setPairing] = useState<PairingPayload | null>(null);
  const [settings, setSettings] = useState<HubSettings | null>(null);
  const [bitRot, setBitRot] = useState<BitRotStatus | null>(null);
  const [vault, setVault] = useState<VaultStatus | null>(null);
  const [webhooks, setWebhooks] = useState<WebhookTarget[]>([]);
  const [reports, setReports] = useState<ReportsData | null>(null);
  const [toasts, setToasts] = useState<ToastMessage[]>([]);

  const isPreviewMode = !wailsBridge.isWails();

  const pushToast = useCallback(
    (title: string, description?: string, variant: ToastMessage['variant'] = 'info') => {
      const id = `toast-${Date.now()}-${Math.random().toString(16).slice(2, 6)}`;
      setToasts((prev) => [...prev, { id, title, description, variant }]);
      window.setTimeout(() => {
        setToasts((prev) => prev.filter((t) => t.id !== id));
      }, 4200);
    },
    []
  );

  const dismissToast = useCallback((id: string) => {
    setToasts((prev) => prev.filter((t) => t.id !== id));
  }, []);

  // Sync theme class with <html>
  useEffect(() => {
    const root = document.documentElement;
    if (theme === 'dark') {
      root.classList.add('dark');
    } else {
      root.classList.remove('dark');
    }
    window.localStorage.setItem('c7c9d5-theme', theme);
  }, [theme]);

  // Follow system preference changes if user hasn't explicitly overridden
  useEffect(() => {
    const mq = window.matchMedia('(prefers-color-scheme: dark)');
    const onChange = (e: MediaQueryListEvent) => {
      if (!window.localStorage.getItem('c7c9d5-theme')) {
        setTheme(e.matches ? 'dark' : 'light');
      }
    };
    mq.addEventListener('change', onChange);
    return () => mq.removeEventListener('change', onChange);
  }, []);

  // Initial load from Wails backend (or preview fallback)
  useEffect(() => {
    let cancelled = false;
    async function loadAll() {
      try {
        const [
          hubStatus,
          pairedDevs,
          activeTx,
          dropQueue,
          pairInfo,
          hubSettings,
          bitRotState,
          vaultState,
          whList,
          repData,
        ] = await Promise.all([
          wailsBridge.getHubStatus(),
          wailsBridge.getPairedDevices(),
          wailsBridge.getActiveTransfers(),
          wailsBridge.getDropQueue(),
          wailsBridge.getPairingInfo(),
          wailsBridge.getSettings(),
          wailsBridge.getBitRotStatus(),
          wailsBridge.getVaultStatus(),
          wailsBridge.getWebhooks(),
          wailsBridge.getReports(),
        ]);
        if (cancelled) return;
        setStatus(hubStatus);
        setDevices(pairedDevs);
        setTransfers(activeTx);
        setDrops(dropQueue);
        setPairing(pairInfo);
        setSettings(hubSettings);
        setBitRot(bitRotState);
        setVault(vaultState);
        setWebhooks(whList);
        setReports(repData);
        if (!wailsBridge.isWails()) {
          setFailoverBanner(wailsBridge.getPreviewFailover());
        }
      } catch (err) {
        pushToast('Failed to load hub telemetry', String(err), 'error');
      } finally {
        if (!cancelled) setLoading(false);
      }
    }
    loadAll();
    return () => {
      cancelled = true;
    };
  }, [pushToast]);

  // Subscribe to Wails live events
  useEffect(() => {
    const unsubscribe = wailsBridge.subscribeEvents({
      onSyncProgress: (tx) => {
        setTransfers((prev) => {
          const exists = prev.some((item) => item.sessionId === tx.sessionId);
          if (tx.status === 'COMPLETED' || tx.status === 'FAILED') {
            return prev.filter((item) => item.sessionId !== tx.sessionId);
          }
          if (!exists) return [tx, ...prev];
          return prev.map((item) => (item.sessionId === tx.sessionId ? tx : item));
        });
      },
      onTransportFailover: (ev) => {
        setFailoverBanner(ev);
        setReports((prev) =>
          prev
            ? {
                ...prev,
                totalFailovers: prev.totalFailovers + 1,
                failoverTimeline: [ev, ...prev.failoverTimeline],
              }
            : prev
        );
        pushToast(
          `Transport Failover: ${ev.fromTransport} → ${ev.toTransport}`,
          `${ev.fileName} resumed seamlessly without restarting.`,
          'warning'
        );
      },
      onDropUpdated: (drop) => {
        setDrops((prev) => {
          const exists = prev.some((d) => d.dropId === drop.dropId);
          if (!exists) return [drop, ...prev];
          return prev.map((d) => (d.dropId === drop.dropId ? drop : d));
        });
        if (drop.status === 'DELIVERED') {
          pushToast('Quick Drop Delivered', `${drop.fileName} verified on ${drop.targetDeviceName}`, 'success');
        }
      },
      onDeviceStatus: (device) => {
        setDevices((prev) => {
          const exists = prev.some((d) => d.deviceId === device.deviceId);
          if (!exists) return [device, ...prev];
          return prev.map((d) => (d.deviceId === device.deviceId ? device : d));
        });
      },
    });
    return unsubscribe;
  }, [pushToast]);

  const handleQueueDrop = async (deviceId: string, filePaths: string[]) => {
    try {
      const created = await wailsBridge.queueQuickDrop(deviceId, filePaths);
      setDrops((prev) => [...created, ...prev]);
      pushToast(
        `Queued ${created.length} file${created.length === 1 ? '' : 's'} for Quick Drop`,
        created[0]?.fileName,
        'success'
      );
    } catch (err) {
      pushToast('Quick Drop queue failed', String(err), 'error');
    }
  };

  const handlePickDropFiles = async (deviceId: string) => {
    const picked = await wailsBridge.pickFilesForDrop();
    if (picked.length > 0) {
      await handleQueueDrop(deviceId, picked);
    } else if (isPreviewMode) {
      await handleQueueDrop(deviceId, [`QuickDrop_Sample_${Math.floor(Math.random() * 900 + 100)}.pdf`]);
    }
  };

  const handleRefreshPairing = async () => {
    const next = await wailsBridge.getPairingInfo();
    setPairing(next);
    pushToast('Pairing nonce rotated', `New nonce ${next.pairingNonce} active for 10 minutes.`, 'info');
  };

  const handleRevokeDevice = async (deviceId: string) => {
    await wailsBridge.revokeDevice(deviceId);
    setDevices((prev) =>
      prev.map((d) => (d.deviceId === deviceId ? { ...d, revoked: true, online: false } : d))
    );
    pushToast('Device token revoked', 'Archived files remain untouched on disk.', 'warning');
  };

  const handleInstallFirewall = async () => {
    const res = await wailsBridge.installFirewallRule();
    setSettings((prev) => (prev ? { ...prev, firewallRuleInstalled: res.ok } : prev));
    pushToast(
      res.ok ? 'Windows Firewall Configured' : 'Firewall Configuration Notice',
      res.message,
      res.ok ? 'success' : 'warning'
    );
  };

  const handleSaveSettings = async (next: HubSettings) => {
    const saved = await wailsBridge.saveSettings(next);
    setSettings(saved);
    setStatus((prev) => (prev ? { ...prev, port: saved.port, usbPort: saved.usbPort } : prev));
    pushToast('Archive settings saved', `Port ${saved.port} • Zstd Level ${saved.zstdLevel}`, 'success');
  };

  const handleRunBitRotScan = async () => {
    const next = await wailsBridge.runBitRotScan();
    setBitRot(next);
    pushToast(
      'Integrity Check Completed',
      `${next.verifiedFiles.toLocaleString()} files verified • ${next.mismatchedFiles} mismatches`,
      'success'
    );
  };

  const handleSaveWebhooks = async (next: WebhookTarget[]) => {
    const saved = await wailsBridge.saveWebhooks(next);
    setWebhooks(saved);
    pushToast('Webhooks updated', `${saved.length} target(s) persisted.`, 'success');
  };

  const handleTestWebhook = async (id: string) => {
    const res = await wailsBridge.testWebhook(id);
    pushToast(
      res.ok ? `Webhook Test Passed (HTTP ${res.status})` : 'Webhook Test Failed',
      res.message,
      res.ok ? 'success' : 'error'
    );
  };

  const handleExportReport = async (format: 'csv' | 'json') => {
    const res = await wailsBridge.exportReport(format);
    if (res.savedPath) {
      pushToast(`Exported ${format.toUpperCase()} Report`, res.savedPath, 'success');
      return;
    }
    const blob = new Blob([res.content], {
      type: format === 'json' ? 'application/json' : 'text/csv;charset=utf-8;',
    });
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    link.download = res.fileName;
    document.body.appendChild(link);
    link.click();
    document.body.removeChild(link);
    URL.revokeObjectURL(url);
    pushToast(`Exported ${format.toUpperCase()} Report`, res.fileName, 'success');
  };

  const handleCopyText = (label: string, value: string) => {
    if (navigator.clipboard?.writeText) {
      navigator.clipboard.writeText(value).catch(() => undefined);
    }
    pushToast(`${label} copied`, 'Copied to clipboard.', 'info');
  };

  const activeMeta = TAB_TITLES[activeTab];

  return (
    <div className="h-screen w-screen overflow-hidden bg-bg text-text-main flex">
      <Sidebar
        activeTab={activeTab}
        onSelectTab={setActiveTab}
        theme={theme}
        onToggleTheme={() => setTheme((prev) => (prev === 'dark' ? 'light' : 'dark'))}
        serverRunning={status?.serverRunning ?? false}
        activeTransfersCount={transfers.length}
        queuedDropsCount={drops.filter((d) => d.status === 'QUEUED' || d.status === 'SENDING').length}
        pairedDevicesCount={devices.filter((d) => !d.revoked).length}
        isPreviewMode={isPreviewMode}
      />

      {/* Main Content Shell */}
      <div className="flex-1 min-w-0 h-full flex flex-col overflow-hidden">
        {/* Frameless-clean Top Header Bar */}
        <header className="h-16 shrink-0 px-7 border-b border-surface-border bg-surface/80 backdrop-blur-md flex items-center justify-between gap-4 wails-drag">
          <div className="min-w-0">
            <h1 className="font-display font-bold text-lg text-text-main leading-tight truncate">
              {activeMeta.title}
            </h1>
            <p className="text-xs text-text-muted truncate">{activeMeta.subtitle}</p>
          </div>

          <div className="flex items-center gap-2 wails-nodrag shrink-0">
            {status && (
              <span className="hidden md:inline-flex items-center gap-1.5 px-3 py-1 rounded-full bg-surface-low border border-surface-border text-[11px] font-mono text-text-muted">
                TLS :{status.port} • ADB :{status.usbPort}
              </span>
            )}
            {!isPreviewMode && (
              <div className="flex items-center gap-1 ml-2">
                <button
                  type="button"
                  onClick={() => wailsBridge.windowControls.minimise()}
                  className="w-7 h-7 rounded-lg hover:bg-surface-low flex items-center justify-center text-text-muted"
                  aria-label="Minimise window"
                >
                  <Minus className="w-3.5 h-3.5" />
                </button>
                <button
                  type="button"
                  onClick={() => wailsBridge.windowControls.toggleMaximise()}
                  className="w-7 h-7 rounded-lg hover:bg-surface-low flex items-center justify-center text-text-muted"
                  aria-label="Toggle maximise window"
                >
                  <Square className="w-3 h-3" />
                </button>
                <button
                  type="button"
                  onClick={() => wailsBridge.windowControls.quit()}
                  className="w-7 h-7 rounded-lg hover:bg-rose-500/15 hover:text-rose-500 flex items-center justify-center text-text-muted"
                  aria-label="Close window"
                >
                  <CloseIcon className="w-3.5 h-3.5" />
                </button>
              </div>
            )}
          </div>
        </header>

        {/* Scrollable Tab Workspace */}
        <main className="flex-1 overflow-y-auto p-7">
          {loading || !status || !settings || !pairing || !bitRot || !vault || !reports ? (
            <div className="h-full flex items-center justify-center text-sm text-text-muted font-mono">
              Initializing c7c9d5 Sync Hub telemetry…
            </div>
          ) : (
            <>
              {activeTab === 'dashboard' && (
                <DashboardTab
                  status={status}
                  devices={devices}
                  transfers={transfers}
                  drops={drops}
                  failoverBanner={failoverBanner}
                  onDismissFailover={() => setFailoverBanner(null)}
                  onQueueDrop={handleQueueDrop}
                  onPickDropFiles={handlePickDropFiles}
                />
              )}
              {activeTab === 'pairing' && (
                <PairingTab
                  pairing={pairing}
                  devices={devices}
                  settings={settings}
                  onRefreshPairing={handleRefreshPairing}
                  onRevokeDevice={handleRevokeDevice}
                  onInstallFirewall={handleInstallFirewall}
                  onCopyText={handleCopyText}
                />
              )}
              {activeTab === 'settings' && (
                <SettingsTab
                  settings={settings}
                  onSaveSettings={handleSaveSettings}
                  onPickDirectory={(cur) => wailsBridge.pickDirectory(cur)}
                />
              )}
              {activeTab === 'vault' && (
                <VaultTab
                  capabilities={status.capabilities}
                  bitRot={bitRot}
                  vault={vault}
                  onRunBitRotScan={handleRunBitRotScan}
                />
              )}
              {activeTab === 'webhooks' && (
                <WebhooksTab
                  capabilities={status.capabilities}
                  webhooks={webhooks}
                  onSaveWebhooks={handleSaveWebhooks}
                  onTestWebhook={handleTestWebhook}
                />
              )}
              {activeTab === 'reports' && (
                <ReportsTab reports={reports} onExport={handleExportReport} />
              )}
            </>
          )}
        </main>
      </div>

      <ToastContainer toasts={toasts} onDismiss={dismissToast} />
    </div>
  );
};

export default App;
