import React, { useMemo, useState } from 'react';
import {
  ArrowLeftRight,
  CheckCircle2,
  Download,
  FileJson,
  FileSpreadsheet,
  Search,
  Zap,
} from 'lucide-react';
import type { ReportsData } from '../types/hub';
import {
  formatBytes,
  formatShortTimestamp,
  formatZstdRatio,
} from '../lib/format';
import { CompressionBadge, FailoverBadge, TransportBadge } from '../components/TransportBadge';

interface ReportsTabProps {
  reports: ReportsData;
  onExport: (format: 'csv' | 'json') => Promise<void>;
}

export const ReportsTab: React.FC<ReportsTabProps> = ({ reports, onExport }) => {
  const [search, setSearch] = useState('');
  const [exporting, setExporting] = useState<'csv' | 'json' | null>(null);

  const bytesSaved = Math.max(0, reports.totalRawBytes - reports.totalWireBytes);
  const savedPct =
    reports.totalRawBytes > 0
      ? ((bytesSaved / reports.totalRawBytes) * 100).toFixed(1)
      : '0.0';

  const maxMonthBytes = useMemo(() => {
    return Math.max(
      1,
      ...reports.monthlyBreakdown.map((m) => m.photoBytes + m.videoBytes + m.otherBytes)
    );
  }, [reports.monthlyBreakdown]);

  const filteredLogs = useMemo(() => {
    const q = search.trim().toLowerCase();
    if (!q) return reports.logs;
    return reports.logs.filter(
      (l) =>
        l.fileName.toLowerCase().includes(q) ||
        l.deviceName.toLowerCase().includes(q) ||
        l.sha256.toLowerCase().includes(q) ||
        l.transport.toLowerCase().includes(q)
    );
  }, [reports.logs, search]);

  const triggerExport = async (format: 'csv' | 'json') => {
    setExporting(format);
    try {
      await onExport(format);
    } finally {
      setExporting(null);
    }
  };

  return (
    <div className="space-y-6">
      {/* Header & Export Buttons */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
        <div>
          <h2 className="font-display text-xl font-bold text-text-main">
            Verified Reports & Audit Logs
          </h2>
          <p className="text-xs text-text-muted mt-0.5">
            Every entry reflects an atomic SHA-256 verified transfer with Win32 timestamp restoration.
          </p>
        </div>

        <div className="flex items-center gap-2">
          <button
            type="button"
            onClick={() => triggerExport('csv')}
            disabled={exporting !== null}
            className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-xl bg-surface border border-surface-border hover:bg-surface-low text-xs font-semibold text-text-main transition-colors"
          >
            <FileSpreadsheet className="w-4 h-4 text-accent" />
            {exporting === 'csv' ? 'Exporting…' : 'Export CSV'}
          </button>
          <button
            type="button"
            onClick={() => triggerExport('json')}
            disabled={exporting !== null}
            className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-xl bg-primary text-white dark:text-[#0D1117] text-xs font-semibold hover:opacity-95 transition-opacity"
          >
            <FileJson className="w-4 h-4" />
            {exporting === 'json' ? 'Exporting…' : 'Export JSON'}
          </button>
        </div>
      </div>

      {/* Summary KPIs */}
      <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
        <div className="rounded-2xl bg-surface border border-surface-border shadow-card p-4">
          <p className="text-[11px] font-medium text-text-subtle">Verified Files</p>
          <p className="telemetry-num text-2xl font-bold text-text-main mt-1">
            {reports.totalVerifiedFiles.toLocaleString()}
          </p>
          <p className="text-[11px] text-accent mt-1 flex items-center gap-1">
            <CheckCircle2 className="w-3.5 h-3.5" /> 100% SHA-256 matched
          </p>
        </div>

        <div className="rounded-2xl bg-surface border border-surface-border shadow-card p-4">
          <p className="text-[11px] font-medium text-text-subtle">Total Archived Volume</p>
          <p className="telemetry-num text-2xl font-bold text-text-main mt-1">
            {formatBytes(reports.totalRawBytes)}
          </p>
          <p className="text-[11px] text-text-muted mt-1 telemetry-num">
            Wire: {formatBytes(reports.totalWireBytes)}
          </p>
        </div>

        <div className="rounded-2xl bg-surface border border-surface-border shadow-card p-4">
          <p className="text-[11px] font-medium text-text-subtle flex items-center gap-1">
            <Zap className="w-3.5 h-3.5 text-indigo-500" /> Zstd Bandwidth Saved
          </p>
          <p className="telemetry-num text-2xl font-bold text-indigo-600 dark:text-indigo-300 mt-1">
            {formatBytes(bytesSaved)}
          </p>
          <p className="text-[11px] text-text-muted mt-1 telemetry-num">
            -{savedPct}% over wire ({formatZstdRatio(reports.totalRawBytes, reports.totalWireBytes)})
          </p>
        </div>

        <div className="rounded-2xl bg-surface border border-surface-border shadow-card p-4">
          <p className="text-[11px] font-medium text-text-subtle flex items-center gap-1">
            <ArrowLeftRight className="w-3.5 h-3.5 text-amber-500" /> Seamless Failovers
          </p>
          <p className="telemetry-num text-2xl font-bold text-amber-600 dark:text-amber-300 mt-1">
            {reports.totalFailovers}
          </p>
          <p className="text-[11px] text-text-muted mt-1">Zero restarted files</p>
        </div>
      </div>

      {/* Middle Split: Monthly Storage Breakdown + Failover Timeline */}
      <div className="grid grid-cols-1 lg:grid-cols-12 gap-6">
        {/* Monthly Breakdown */}
        <section className="lg:col-span-7 rounded-3xl bg-surface border border-surface-border shadow-card p-6 space-y-4">
          <div className="flex items-center justify-between flex-wrap gap-2">
            <div>
              <h3 className="font-display font-bold text-base text-text-main">
                Monthly Photo & Video Breakdown
              </h3>
              <p className="text-xs text-text-muted">Capture-date indexed archive growth</p>
            </div>
            <div className="flex items-center gap-3 text-[11px] text-text-muted">
              <span className="flex items-center gap-1.5">
                <span className="w-2.5 h-2.5 rounded-full bg-primary" /> Photos
              </span>
              <span className="flex items-center gap-1.5">
                <span className="w-2.5 h-2.5 rounded-full bg-secondary" /> Videos
              </span>
              <span className="flex items-center gap-1.5">
                <span className="w-2.5 h-2.5 rounded-full bg-accent" /> Docs/Other
              </span>
            </div>
          </div>

          <div className="space-y-3.5 pt-1">
            {reports.monthlyBreakdown.map((m) => {
              const total = m.photoBytes + m.videoBytes + m.otherBytes;
              const photoW = (m.photoBytes / maxMonthBytes) * 100;
              const videoW = (m.videoBytes / maxMonthBytes) * 100;
              const otherW = (m.otherBytes / maxMonthBytes) * 100;
              return (
                <div key={m.month} className="space-y-1.5">
                  <div className="flex items-center justify-between text-xs">
                    <span className="font-mono font-semibold text-text-main">{m.month}</span>
                    <span className="telemetry-num text-text-muted">
                      {formatBytes(total)} • {m.fileCount.toLocaleString()} files
                    </span>
                  </div>
                  <div className="h-3 w-full rounded-full bg-surface-low overflow-hidden flex">
                    <div
                      className="h-full bg-primary"
                      style={{ width: `${photoW}%` }}
                      title={`Photos: ${formatBytes(m.photoBytes)}`}
                    />
                    <div
                      className="h-full bg-secondary"
                      style={{ width: `${videoW}%` }}
                      title={`Videos: ${formatBytes(m.videoBytes)}`}
                    />
                    <div
                      className="h-full bg-accent"
                      style={{ width: `${otherW}%` }}
                      title={`Other: ${formatBytes(m.otherBytes)}`}
                    />
                  </div>
                </div>
              );
            })}
          </div>
        </section>

        {/* Failover Timeline */}
        <section className="lg:col-span-5 rounded-3xl bg-surface border border-surface-border shadow-card p-6 space-y-4">
          <div>
            <h3 className="font-display font-bold text-base text-text-main">
              Failover Event Timeline
            </h3>
            <p className="text-xs text-text-muted">
              Mid-file Wi-Fi ↔ USB handoffs with exact chunk offsets
            </p>
          </div>

          <div className="space-y-3 max-h-64 overflow-y-auto pr-1">
            {reports.failoverTimeline.length === 0 ? (
              <p className="text-xs text-text-muted py-6 text-center">
                No transport failovers recorded yet.
              </p>
            ) : (
              reports.failoverTimeline.map((ev) => (
                <div
                  key={ev.id}
                  className="rounded-2xl bg-surface-low border border-surface-border p-3.5 space-y-2"
                >
                  <div className="flex items-center justify-between gap-2 flex-wrap">
                    <div className="flex items-center gap-1.5">
                      <TransportBadge transport={ev.fromTransport} />
                      <span className="text-xs text-text-subtle">→</span>
                      <TransportBadge transport={ev.toTransport} />
                    </div>
                    <span className="telemetry-num text-[10px] text-text-subtle">
                      {formatShortTimestamp(ev.timestamp)}
                    </span>
                  </div>
                  <p className="font-mono text-xs font-medium text-text-main truncate">
                    {ev.fileName}
                  </p>
                  <p className="text-[11px] text-text-muted leading-snug">{ev.reason}</p>
                  <p className="telemetry-num text-[10px] text-amber-700 dark:text-amber-300">
                    {ev.deviceName} • Resumed @ {formatBytes(ev.resumedAtOffset)}
                  </p>
                </div>
              ))
            )}
          </div>
        </section>
      </div>

      {/* Verified Transfer History Table */}
      <section className="rounded-3xl bg-surface border border-surface-border shadow-card overflow-hidden">
        <div className="px-6 py-4 border-b border-surface-border flex flex-col sm:flex-row sm:items-center justify-between gap-3">
          <div>
            <h3 className="font-display font-bold text-base text-text-main">
              Verified Transfer History
            </h3>
            <p className="text-xs text-text-muted">
              Complete audit ledger from SQLite (<span className="font-mono">audit_logs</span>)
            </p>
          </div>

          <div className="relative w-full sm:w-64">
            <Search className="w-3.5 h-3.5 text-text-subtle absolute left-3 top-1/2 -translate-y-1/2" />
            <input
              type="text"
              value={search}
              onChange={(e) => setSearch(e.target.value)}
              placeholder="Filter filename, device, hash…"
              className="w-full rounded-xl bg-surface-low border border-surface-border pl-8 pr-3 py-1.5 text-xs text-text-main focus:outline-none focus:ring-2 focus:ring-primary/40"
            />
          </div>
        </div>

        <div className="overflow-x-auto">
          <table className="w-full text-left border-collapse">
            <thead>
              <tr className="border-b border-surface-border bg-surface-low/60 text-[11px] font-semibold uppercase tracking-wider text-text-subtle">
                <th className="py-3 px-6">File & SHA-256</th>
                <th className="py-3 px-4">Device</th>
                <th className="py-3 px-4">Transport</th>
                <th className="py-3 px-4">Compression</th>
                <th className="py-3 px-4">Raw / Wire</th>
                <th className="py-3 px-4">Time</th>
                <th className="py-3 px-6 text-right">Status</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-surface-border text-xs">
              {filteredLogs.length === 0 ? (
                <tr>
                  <td colSpan={7} className="py-10 text-center text-text-muted">
                    No verified transfer entries match your filter.
                  </td>
                </tr>
              ) : (
                filteredLogs.map((log) => (
                  <tr key={log.id} className="hover:bg-surface-low/40 transition-colors">
                    <td className="py-3 px-6">
                      <p className="font-mono font-medium text-text-main">{log.fileName}</p>
                      <p className="font-mono text-[10px] text-text-subtle">
                        SHA-256: {log.sha256.slice(0, 16)}…
                      </p>
                    </td>
                    <td className="py-3 px-4">
                      <p className="font-medium text-text-main">{log.deviceName}</p>
                      <p className="text-[10px] text-text-subtle">
                        {log.direction === 'PC_TO_PHONE_DROP' ? 'PC → Phone Drop' : 'Phone → PC Sync'}
                      </p>
                    </td>
                    <td className="py-3 px-4">
                      <div className="flex items-center gap-1.5 flex-wrap">
                        <TransportBadge transport={log.transport} />
                        {log.failoverCount > 0 && <FailoverBadge count={log.failoverCount} />}
                      </div>
                    </td>
                    <td className="py-3 px-4">
                      <CompressionBadge mode={log.compression} />
                    </td>
                    <td className="py-3 px-4 telemetry-num">
                      <p className="text-text-main">{formatBytes(log.rawBytes)}</p>
                      <p className="text-[10px] text-text-subtle">
                        Wire: {formatBytes(log.wireBytes)}
                      </p>
                    </td>
                    <td className="py-3 px-4 telemetry-num text-[11px] text-text-muted">
                      {formatShortTimestamp(log.timestamp)}
                    </td>
                    <td className="py-3 px-6 text-right">
                      <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-full text-[10px] font-mono font-semibold bg-accent-soft text-accent border border-accent/25">
                        <Download className="w-3 h-3" />
                        {log.status}
                      </span>
                    </td>
                  </tr>
                ))
              )}
            </tbody>
          </table>
        </div>
      </section>
    </div>
  );
};
