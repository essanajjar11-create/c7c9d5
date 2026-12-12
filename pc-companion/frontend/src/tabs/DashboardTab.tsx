import React, { useMemo, useState } from 'react';
import {
  ArrowDownToLine,
  ArrowLeftRight,
  ArrowUpFromLine,
  Cable,
  CheckCircle2,
  Clock,
  FolderInput,
  Radio,
  Send,
  Smartphone,
  UploadCloud,
  Wifi,
  X,
} from 'lucide-react';
import type { ActiveTransfer, DropItem, FailoverEvent, HubStatus, PairedDevice } from '../types/hub';
import {
  formatBytes,
  formatDuration,
  formatRelativeTime,
  formatZstdRatio,
} from '../lib/format';
import { CompressionBadge, FailoverBadge, TransportBadge } from '../components/TransportBadge';

interface DashboardTabProps {
  status: HubStatus;
  devices: PairedDevice[];
  transfers: ActiveTransfer[];
  drops: DropItem[];
  failoverBanner: FailoverEvent | null;
  onDismissFailover: () => void;
  onQueueDrop: (deviceId: string, filePaths: string[]) => Promise<void>;
  onPickDropFiles: (deviceId: string) => Promise<void>;
}

export const DashboardTab: React.FC<DashboardTabProps> = ({
  status,
  devices,
  transfers,
  drops,
  failoverBanner,
  onDismissFailover,
  onQueueDrop,
  onPickDropFiles,
}) => {
  const activeDevices = useMemo(() => devices.filter((d) => !d.revoked), [devices]);
  const [selectedDeviceId, setSelectedDeviceId] = useState<string>(
    activeDevices[0]?.deviceId ?? ''
  );
  const [isDragOver, setIsDragOver] = useState(false);
  const [manualPath, setManualPath] = useState('');

  const effectiveTargetId =
    activeDevices.find((d) => d.deviceId === selectedDeviceId)?.deviceId ??
    activeDevices[0]?.deviceId ??
    '';

  const handleDrop = async (e: React.DragEvent<HTMLDivElement>) => {
    e.preventDefault();
    setIsDragOver(false);
    if (!effectiveTargetId) return;

    const files = Array.from(e.dataTransfer.files);
    if (files.length === 0) return;

    // In Wails / desktop WebView, dropped File objects may carry a path property; fallback to file.name in browser preview.
    const paths = files.map((f) => {
      const maybePath = (f as File & { path?: string }).path;
      return maybePath && maybePath.length > 0 ? maybePath : f.name;
    });
    await onQueueDrop(effectiveTargetId, paths);
  };

  const handleManualQueue = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!effectiveTargetId || !manualPath.trim()) return;
    await onQueueDrop(effectiveTargetId, [manualPath.trim()]);
    setManualPath('');
  };

  const totalSpeedMbps = transfers
    .filter((t) => t.status === 'ACTIVE')
    .reduce((acc, t) => acc + t.speedMbps, 0);

  return (
    <div className="space-y-6">
      {/* Hub Status Hero */}
      <section className="rounded-3xl bg-surface border border-surface-border shadow-hero p-6 relative overflow-hidden">
        <div className="absolute -right-12 -top-12 w-56 h-56 rounded-full bg-primary/5 pointer-events-none" />
        <div className="flex flex-col lg:flex-row lg:items-center justify-between gap-5 relative">
          <div className="space-y-2">
            <div className="flex items-center gap-2.5 flex-wrap">
              <span className="inline-flex items-center gap-1.5 px-2.5 py-1 rounded-full text-xs font-mono font-medium bg-accent-soft text-accent border border-accent/25">
                <Radio className="w-3.5 h-3.5" />
                {status.mdnsActive ? '_c7c9d5._tcp Active' : 'mDNS Standby'}
              </span>
              <span className="inline-flex items-center gap-1.5 px-2.5 py-1 rounded-full text-xs font-mono font-medium bg-surface-low text-text-muted border border-surface-border">
                <Clock className="w-3.5 h-3.5" />
                Uptime {formatDuration(status.uptimeSeconds)}
              </span>
            </div>
            <h2 className="font-display text-2xl font-bold tracking-tight text-text-main">
              {status.hubName}
            </h2>
            <p className="text-sm text-text-muted">
              Dual-transport HTTPS/TLS + Adaptive Zstd hub ready for seamless Wi-Fi ↔ USB failover.
            </p>
          </div>

          <div className="grid grid-cols-2 sm:grid-cols-4 gap-3 shrink-0">
            <div className="rounded-2xl bg-surface-low border border-surface-border px-4 py-3">
              <p className="text-[11px] font-medium text-text-subtle flex items-center gap-1.5">
                <Wifi className="w-3.5 h-3.5 text-secondary" />
                LAN Endpoint
              </p>
              <p className="telemetry-num text-sm font-semibold text-text-main mt-1">
                {status.lanIp}:{status.port}
              </p>
            </div>

            <div className="rounded-2xl bg-surface-low border border-surface-border px-4 py-3">
              <p className="text-[11px] font-medium text-text-subtle flex items-center gap-1.5">
                <Cable className="w-3.5 h-3.5 text-accent" />
                ADB Watcher
              </p>
              <p className="telemetry-num text-sm font-semibold text-accent mt-1">
                {status.adbWatcherStatus}
              </p>
              <p className="text-[10px] font-mono text-text-subtle truncate">
                {status.connectedUsbSerials.length > 0
                  ? `${status.connectedUsbSerials.length} USB serial`
                  : 'Waiting for cable'}
              </p>
            </div>

            <div className="rounded-2xl bg-surface-low border border-surface-border px-4 py-3">
              <p className="text-[11px] font-medium text-text-subtle flex items-center gap-1.5">
                <Smartphone className="w-3.5 h-3.5 text-primary" />
                Devices
              </p>
              <p className="telemetry-num text-sm font-semibold text-text-main mt-1">
                {status.connectedDevicesCount} / {status.pairedDevicesCount}
              </p>
              <p className="text-[10px] text-text-subtle">Online / Paired</p>
            </div>

            <div className="rounded-2xl bg-surface-low border border-surface-border px-4 py-3">
              <p className="text-[11px] font-medium text-text-subtle">Live Throughput</p>
              <p className="telemetry-num text-sm font-semibold text-primary mt-1">
                {totalSpeedMbps.toFixed(1)} MB/s
              </p>
              <p className="text-[10px] text-text-subtle">
                {transfers.length} active stream{transfers.length === 1 ? '' : 's'}
              </p>
            </div>
          </div>
        </div>
      </section>

      {/* Live Failover Banner */}
      {failoverBanner && (
        <div className="rounded-2xl bg-amber-500/10 border border-amber-500/35 px-4 py-3.5 flex items-start justify-between gap-4">
          <div className="flex items-start gap-3 min-w-0">
            <div className="w-8 h-8 rounded-xl bg-amber-500/20 text-amber-700 dark:text-amber-300 flex items-center justify-center shrink-0 mt-0.5">
              <ArrowLeftRight className="w-4 h-4" />
            </div>
            <div className="min-w-0">
              <div className="flex items-center gap-2 flex-wrap">
                <span className="text-xs font-semibold text-amber-800 dark:text-amber-200">
                  Seamless Transport Failover Completed
                </span>
                <TransportBadge transport={failoverBanner.fromTransport} />
                <span className="text-xs text-text-subtle">→</span>
                <TransportBadge transport={failoverBanner.toTransport} />
                <span className="telemetry-num text-[11px] text-text-muted">
                  resumed @ {formatBytes(failoverBanner.resumedAtOffset)}
                </span>
              </div>
              <p className="text-xs text-text-muted mt-1">
                <span className="font-mono text-text-main">{failoverBanner.fileName}</span> ({failoverBanner.deviceName}) — {failoverBanner.reason}
              </p>
            </div>
          </div>
          <button
            type="button"
            onClick={onDismissFailover}
            className="text-text-subtle hover:text-text-main p-1 rounded-lg shrink-0"
            aria-label="Dismiss failover banner"
          >
            <X className="w-4 h-4" />
          </button>
        </div>
      )}

      {/* Main Split: Active Transfers & Quick Drop Zone */}
      <div className="grid grid-cols-1 xl:grid-cols-12 gap-6">
        {/* Left: Real-Time Transfer Cards */}
        <div className="xl:col-span-7 space-y-4">
          <div className="flex items-center justify-between">
            <div>
              <h3 className="font-display font-semibold text-base text-text-main">
                Active Chunked Transfers
              </h3>
              <p className="text-xs text-text-muted">
                4 MB atomic chunk streams verified against uncompressed SHA-256
              </p>
            </div>
            <span className="telemetry-num text-xs px-2.5 py-1 rounded-full bg-surface border border-surface-border text-text-muted">
              {transfers.length} active
            </span>
          </div>

          {transfers.length === 0 ? (
            <div className="rounded-2xl bg-surface border border-surface-border p-8 text-center">
              <div className="w-12 h-12 rounded-2xl bg-surface-low mx-auto flex items-center justify-center text-text-subtle mb-3">
                <ArrowDownToLine className="w-6 h-6" />
              </div>
              <p className="text-sm font-medium text-text-main">No active transfers right now</p>
              <p className="text-xs text-text-muted mt-1 max-w-sm mx-auto">
                Start a sync from your paired Android device over Wi-Fi or plug in a USB cable to auto-bind ADB reverse.
              </p>
            </div>
          ) : (
            <div className="space-y-3">
              {transfers.map((t) => {
                const pct =
                  t.totalBytes > 0
                    ? Math.min(100, Math.round((t.committedOffset / t.totalBytes) * 100))
                    : 0;
                const chunkIndex = Math.floor(t.committedOffset / (t.chunkSizeBytes || 4_194_304));
                const totalChunks = Math.max(
                  1,
                  Math.ceil(t.totalBytes / (t.chunkSizeBytes || 4_194_304))
                );

                return (
                  <article
                    key={t.sessionId}
                    className="rounded-2xl bg-surface border border-surface-border shadow-card p-4 space-y-3"
                  >
                    <div className="flex items-start justify-between gap-3">
                      <div className="min-w-0">
                        <div className="flex items-center gap-2 flex-wrap">
                          <span className="inline-flex items-center gap-1 text-[11px] font-medium text-text-muted">
                            {t.direction === 'PHONE_TO_PC' ? (
                              <ArrowDownToLine className="w-3.5 h-3.5 text-primary" />
                            ) : (
                              <ArrowUpFromLine className="w-3.5 h-3.5 text-secondary" />
                            )}
                            {t.deviceName}
                          </span>
                          <TransportBadge transport={t.transport} />
                          <CompressionBadge mode={t.compression} level={t.zstdLevel} />
                          {t.failoverCount > 0 && <FailoverBadge count={t.failoverCount} />}
                        </div>
                        <p className="font-mono text-sm font-semibold text-text-main truncate mt-1.5">
                          {t.fileName}
                        </p>
                        <p className="font-mono text-[11px] text-text-subtle truncate">
                          {t.relativePath}
                        </p>
                      </div>

                      <div className="text-right shrink-0">
                        <p className="telemetry-num text-base font-bold text-primary">
                          {t.speedMbps.toFixed(1)} MB/s
                        </p>
                        <p className="telemetry-num text-[11px] text-text-muted">
                          ETA {formatDuration(t.etaSeconds)}
                        </p>
                      </div>
                    </div>

                    {/* Deterministic Chunk Progress Bar */}
                    <div className="space-y-1.5">
                      <div className="h-2.5 w-full rounded-full bg-surface-low overflow-hidden">
                        <div
                          className="h-full rounded-full bg-gradient-to-r from-primary to-secondary transition-all duration-300"
                          style={{ width: `${pct}%` }}
                        />
                      </div>
                      <div className="flex items-center justify-between text-[11px] text-text-muted flex-wrap gap-2">
                        <span className="telemetry-num">
                          {formatBytes(t.committedOffset)} / {formatBytes(t.totalBytes)} ({pct}%) • Chunk {chunkIndex}/{totalChunks}
                        </span>
                        <span className="telemetry-num text-indigo-600 dark:text-indigo-300">
                          Ratio: {formatZstdRatio(t.committedOffset, t.wireBytes)}
                        </span>
                      </div>
                    </div>
                  </article>
                );
              })}
            </div>
          )}
        </div>

        {/* Right: PC -> Phone Quick Drop Zone */}
        <div className="xl:col-span-5 space-y-4">
          <div className="flex items-center justify-between gap-2">
            <div>
              <h3 className="font-display font-semibold text-base text-text-main">
                PC → Phone Quick Drop
              </h3>
              <p className="text-xs text-text-muted">
                Push files or APKs into <span className="font-mono">/sdcard/Download/c7c9d5Drop/</span>
              </p>
            </div>
          </div>

          <div className="rounded-2xl bg-surface border border-surface-border shadow-card p-4 space-y-4">
            {/* Target Phone Selector */}
            <div className="flex items-center gap-2">
              <label
                htmlFor="drop-target-device"
                className="text-xs font-medium text-text-muted shrink-0"
              >
                Target Phone:
              </label>
              <select
                id="drop-target-device"
                value={effectiveTargetId}
                onChange={(e) => setSelectedDeviceId(e.target.value)}
                disabled={activeDevices.length === 0}
                className="flex-1 rounded-xl bg-surface-low border border-surface-border px-3 py-1.5 text-xs font-medium text-text-main focus:outline-none focus:ring-2 focus:ring-primary/40"
              >
                {activeDevices.length === 0 ? (
                  <option value="">No paired devices</option>
                ) : (
                  activeDevices.map((d) => (
                    <option key={d.deviceId} value={d.deviceId}>
                      {d.deviceName} ({d.online ? d.activeTransport ?? 'Online' : 'Offline'})
                    </option>
                  ))
                )}
              </select>
            </div>

            {/* Interactive Drag & Drop Area */}
            <div
              onDragOver={(e) => {
                e.preventDefault();
                setIsDragOver(true);
              }}
              onDragLeave={() => setIsDragOver(false)}
              onDrop={handleDrop}
              className={`rounded-2xl border-2 border-dashed p-6 text-center transition-all duration-150 ${
                isDragOver
                  ? 'border-primary bg-primary-soft scale-[1.01]'
                  : 'border-surface-border bg-surface-low/60 hover:border-primary/50'
              }`}
            >
              <div className="w-11 h-11 rounded-2xl bg-primary-soft text-primary mx-auto flex items-center justify-center mb-3">
                <UploadCloud className="w-5 h-5" />
              </div>
              <p className="text-sm font-semibold text-text-main">
                Drop files or APKs here to push instantly
              </p>
              <p className="text-xs text-text-muted mt-1">
                Adaptive Zstd + resumable Wi-Fi/USB delivery • Original files are never deleted
              </p>
              <div className="mt-4 flex items-center justify-center gap-2">
                <button
                  type="button"
                  disabled={!effectiveTargetId}
                  onClick={() => onPickDropFiles(effectiveTargetId)}
                  className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-xl bg-primary text-white dark:text-[#0D1117] text-xs font-semibold hover:opacity-95 disabled:opacity-50 transition-opacity"
                >
                  <FolderInput className="w-3.5 h-3.5" />
                  Browse Files
                </button>
              </div>
            </div>

            {/* Quick path input fallback */}
            <form onSubmit={handleManualQueue} className="flex items-center gap-2">
              <input
                type="text"
                value={manualPath}
                onChange={(e) => setManualPath(e.target.value)}
                placeholder="Or paste local file path to queue…"
                className="flex-1 rounded-xl bg-surface-low border border-surface-border px-3 py-1.5 text-xs font-mono text-text-main placeholder:text-text-subtle focus:outline-none focus:ring-2 focus:ring-primary/40"
              />
              <button
                type="submit"
                disabled={!effectiveTargetId || !manualPath.trim()}
                className="inline-flex items-center gap-1 px-3 py-1.5 rounded-xl bg-surface-high hover:bg-primary hover:text-white dark:hover:text-[#0D1117] text-xs font-medium text-text-main disabled:opacity-40 transition-colors"
              >
                <Send className="w-3.5 h-3.5" />
                Queue
              </button>
            </form>

            {/* Drop Queue List */}
            <div className="space-y-2 pt-1">
              <div className="flex items-center justify-between">
                <span className="text-xs font-semibold text-text-main">Recent Drop Queue</span>
                <span className="telemetry-num text-[11px] text-text-subtle">
                  {drops.length} item{drops.length === 1 ? '' : 's'}
                </span>
              </div>

              <div className="space-y-2 max-h-60 overflow-y-auto pr-1">
                {drops.map((drop) => (
                  <div
                    key={drop.dropId}
                    className="rounded-xl bg-surface-low border border-surface-border px-3 py-2.5 flex items-center justify-between gap-3"
                  >
                    <div className="min-w-0">
                      <p className="font-mono text-xs font-medium text-text-main truncate">
                        {drop.fileName}
                      </p>
                      <div className="flex items-center gap-2 text-[11px] text-text-subtle mt-0.5 flex-wrap">
                        <span>{drop.targetDeviceName}</span>
                        <span>•</span>
                        <span className="telemetry-num">{formatBytes(drop.sizeBytes)}</span>
                        <span>•</span>
                        <span>{formatRelativeTime(drop.createdAt)}</span>
                      </div>
                      {drop.relocatedPath && (
                        <p className="font-mono text-[10px] text-accent truncate mt-0.5">
                          Archived copy → _Sent/
                        </p>
                      )}
                    </div>

                    <span
                      className={`inline-flex items-center gap-1 px-2 py-0.5 rounded-full text-[10px] font-mono font-semibold shrink-0 border ${
                        drop.status === 'DELIVERED'
                          ? 'bg-accent-soft text-accent border-accent/25'
                          : drop.status === 'SENDING'
                          ? 'bg-primary-soft text-primary border-primary/25'
                          : drop.status === 'FAILED'
                          ? 'bg-rose-500/15 text-rose-600 dark:text-rose-400 border-rose-500/30'
                          : 'bg-amber-500/15 text-amber-700 dark:text-amber-300 border-amber-500/30'
                      }`}
                    >
                      {drop.status === 'DELIVERED' && <CheckCircle2 className="w-3 h-3" />}
                      {drop.status}
                    </span>
                  </div>
                ))}
              </div>
            </div>
          </div>
        </div>
      </div>
    </div>
  );
};
