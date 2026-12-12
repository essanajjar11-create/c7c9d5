import React, { useState } from 'react';
import {
  Check,
  Copy,
  Flame,
  KeyRound,
  RefreshCw,
  ShieldAlert,
  ShieldCheck,
  Smartphone,
  Trash2,
} from 'lucide-react';
import type { HubSettings, PairedDevice, PairingPayload } from '../types/hub';
import { formatRelativeTime } from '../lib/format';
import { QrCodeDisplay } from '../components/QrCodeDisplay';
import { TransportBadge } from '../components/TransportBadge';

interface PairingTabProps {
  pairing: PairingPayload;
  devices: PairedDevice[];
  settings: HubSettings;
  onRefreshPairing: () => Promise<void>;
  onRevokeDevice: (deviceId: string) => Promise<void>;
  onInstallFirewall: () => Promise<void>;
  onCopyText: (label: string, value: string) => void;
}

export const PairingTab: React.FC<PairingTabProps> = ({
  pairing,
  devices,
  settings,
  onRefreshPairing,
  onRevokeDevice,
  onInstallFirewall,
  onCopyText,
}) => {
  const [refreshing, setRefreshing] = useState(false);
  const [installingFw, setInstallingFw] = useState(false);
  const [confirmRevokeId, setConfirmRevokeId] = useState<string | null>(null);
  const [copiedKey, setCopiedKey] = useState<string | null>(null);

  const handleCopy = (key: string, label: string, value: string) => {
    onCopyText(label, value);
    setCopiedKey(key);
    window.setTimeout(() => setCopiedKey((prev) => (prev === key ? null : prev)), 1800);
  };

  const handleRefresh = async () => {
    setRefreshing(true);
    try {
      await onRefreshPairing();
    } finally {
      setRefreshing(false);
    }
  };

  const handleFirewall = async () => {
    setInstallingFw(true);
    try {
      await onInstallFirewall();
    } finally {
      setInstallingFw(false);
    }
  };

  return (
    <div className="space-y-6">
      {/* Top Grid: Live QR & TLS Fingerprint + Windows Firewall Card */}
      <div className="grid grid-cols-1 lg:grid-cols-12 gap-6">
        {/* QR Code & Pairing URI */}
        <section className="lg:col-span-7 rounded-3xl bg-surface border border-surface-border shadow-card p-6">
          <div className="flex items-start justify-between gap-4 mb-5">
            <div>
              <h2 className="font-display text-lg font-bold text-text-main">
                Pair Android Device
              </h2>
              <p className="text-xs text-text-muted mt-0.5">
                Scan from the c7c9d5 Android app to pin this hub’s TLS certificate and issue a per-device Bearer token.
              </p>
            </div>
            <button
              type="button"
              onClick={handleRefresh}
              disabled={refreshing}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl bg-surface-low hover:bg-surface-high border border-surface-border text-xs font-medium text-text-main shrink-0 transition-colors"
            >
              <RefreshCw className={`w-3.5 h-3.5 ${refreshing ? 'animate-spin' : ''}`} />
              Rotate Nonce
            </button>
          </div>

          <div className="flex flex-col sm:flex-row items-center sm:items-start gap-6">
            <div className="shrink-0 flex flex-col items-center gap-2">
              <QrCodeDisplay uri={pairing.pairingUri} dataUrl={pairing.qrDataUrl} size={196} />
              <span className="telemetry-num text-[11px] text-text-subtle">
                Nonce: <strong className="text-text-main">{pairing.pairingNonce}</strong>
              </span>
            </div>

            <div className="flex-1 min-w-0 w-full space-y-4">
              {/* Pairing URI */}
              <div className="space-y-1.5">
                <div className="flex items-center justify-between">
                  <label className="text-xs font-semibold text-text-main">
                    Pairing URI (Manual Fallback)
                  </label>
                  <button
                    type="button"
                    onClick={() => handleCopy('uri', 'Pairing URI', pairing.pairingUri)}
                    className="inline-flex items-center gap-1 text-xs font-medium text-primary hover:underline"
                  >
                    {copiedKey === 'uri' ? (
                      <>
                        <Check className="w-3.5 h-3.5" /> Copied
                      </>
                    ) : (
                      <>
                        <Copy className="w-3.5 h-3.5" /> Copy URI
                      </>
                    )}
                  </button>
                </div>
                <div className="rounded-xl bg-surface-low border border-surface-border p-3 font-mono text-[11px] text-text-main break-all select-all">
                  {pairing.pairingUri}
                </div>
              </div>

              {/* SHA-256 TLS Fingerprint */}
              <div className="space-y-1.5">
                <div className="flex items-center justify-between">
                  <label className="text-xs font-semibold text-text-main flex items-center gap-1.5">
                    <KeyRound className="w-3.5 h-3.5 text-secondary" />
                    Pinned TLS SHA-256 Fingerprint
                  </label>
                  <button
                    type="button"
                    onClick={() =>
                      handleCopy('fp', 'TLS SHA-256 Fingerprint', pairing.tlsFingerprint)
                    }
                    className="inline-flex items-center gap-1 text-xs font-medium text-primary hover:underline"
                  >
                    {copiedKey === 'fp' ? (
                      <>
                        <Check className="w-3.5 h-3.5" /> Copied
                      </>
                    ) : (
                      <>
                        <Copy className="w-3.5 h-3.5" /> Copy Hash
                      </>
                    )}
                  </button>
                </div>
                <div className="rounded-xl bg-surface-low border border-surface-border p-3 font-mono text-[11px] text-secondary break-all select-all">
                  {pairing.tlsFingerprint}
                </div>
              </div>
            </div>
          </div>
        </section>

        {/* Windows Firewall & Security Posture */}
        <section className="lg:col-span-5 rounded-3xl bg-surface border border-surface-border shadow-card p-6 flex flex-col justify-between gap-5">
          <div className="space-y-4">
            <div className="flex items-center gap-3">
              <div className="w-10 h-10 rounded-2xl bg-primary-soft text-primary flex items-center justify-center shrink-0">
                <Flame className="w-5 h-5" />
              </div>
              <div>
                <h3 className="font-display font-bold text-base text-text-main">
                  Windows Firewall Rule
                </h3>
                <p className="text-xs text-text-muted">
                  Allow local LAN phones to reach TCP port{' '}
                  <span className="font-mono text-text-main">{settings.port}</span>
                </p>
              </div>
            </div>

            <div className="rounded-2xl bg-surface-low border border-surface-border p-4 space-y-2.5 text-xs">
              <div className="flex items-center justify-between">
                <span className="text-text-muted">Rule Scope</span>
                <span className="font-mono text-text-main">Private LAN (Inbound TCP)</span>
              </div>
              <div className="flex items-center justify-between">
                <span className="text-text-muted">HTTPS Sync Port</span>
                <span className="telemetry-num text-text-main">{settings.port}</span>
              </div>
              <div className="flex items-center justify-between">
                <span className="text-text-muted">Status</span>
                <span
                  className={`font-mono font-semibold ${
                    settings.firewallRuleInstalled ? 'text-accent' : 'text-amber-600 dark:text-amber-300'
                  }`}
                >
                  {settings.firewallRuleInstalled ? 'Configured' : 'Not yet verified'}
                </span>
              </div>
            </div>

            <p className="text-xs text-text-muted leading-relaxed">
              Every API request requires a valid per-device <span className="font-mono">Authorization: Bearer</span> token and strict path confinement within each phone’s isolated subfolder.
            </p>
          </div>

          <button
            type="button"
            onClick={handleFirewall}
            disabled={installingFw}
            className="w-full inline-flex items-center justify-center gap-2 px-4 py-2.5 rounded-xl bg-primary text-white dark:text-[#0D1117] text-xs font-semibold hover:opacity-95 disabled:opacity-60 transition-opacity"
          >
            <ShieldCheck className="w-4 h-4" />
            {installingFw
              ? 'Applying Windows Firewall Rule…'
              : settings.firewallRuleInstalled
              ? 'Re-Verify Windows Firewall Rule'
              : 'Add Windows Firewall Rule (One-Click)'}
          </button>
        </section>
      </div>

      {/* Paired Devices Table */}
      <section className="rounded-3xl bg-surface border border-surface-border shadow-card overflow-hidden">
        <div className="px-6 py-4 border-b border-surface-border flex items-center justify-between">
          <div>
            <h3 className="font-display font-bold text-base text-text-main">
              Paired Android Devices
            </h3>
            <p className="text-xs text-text-muted">
              Revoking a device immediately invalidates its Bearer token without deleting any archived files.
            </p>
          </div>
          <span className="telemetry-num text-xs px-2.5 py-1 rounded-full bg-surface-low border border-surface-border text-text-muted">
            {devices.filter((d) => !d.revoked).length} active
          </span>
        </div>

        <div className="overflow-x-auto">
          <table className="w-full text-left border-collapse">
            <thead>
              <tr className="border-b border-surface-border bg-surface-low/60 text-[11px] font-semibold uppercase tracking-wider text-text-subtle">
                <th className="py-3 px-6">Device</th>
                <th className="py-3 px-4">Transport</th>
                <th className="py-3 px-4">Isolated Root</th>
                <th className="py-3 px-4">Public Fingerprint</th>
                <th className="py-3 px-4">Last Seen</th>
                <th className="py-3 px-6 text-right">Action</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-surface-border text-xs">
              {devices.length === 0 ? (
                <tr>
                  <td colSpan={6} className="py-10 text-center text-text-muted">
                    No devices paired yet. Scan the QR code above from the c7c9d5 Android app.
                  </td>
                </tr>
              ) : (
                devices.map((dev) => (
                  <tr
                    key={dev.deviceId}
                    className={`transition-colors ${
                      dev.revoked ? 'opacity-55 bg-surface-low/30' : 'hover:bg-surface-low/40'
                    }`}
                  >
                    <td className="py-3.5 px-6">
                      <div className="flex items-center gap-3">
                        <div className="w-8 h-8 rounded-xl bg-surface-low border border-surface-border flex items-center justify-center text-primary shrink-0">
                          <Smartphone className="w-4 h-4" />
                        </div>
                        <div>
                          <p className="font-semibold text-text-main">{dev.deviceName}</p>
                          <p className="text-[11px] text-text-subtle">{dev.model}</p>
                        </div>
                      </div>
                    </td>
                    <td className="py-3.5 px-4">
                      {dev.revoked ? (
                        <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-full text-[11px] font-mono bg-rose-500/15 text-rose-600 dark:text-rose-400 border border-rose-500/30">
                          <ShieldAlert className="w-3 h-3" />
                          Revoked
                        </span>
                      ) : dev.online && dev.activeTransport ? (
                        <TransportBadge transport={dev.activeTransport} />
                      ) : (
                        <span className="text-[11px] font-mono text-text-subtle">Offline</span>
                      )}
                    </td>
                    <td className="py-3.5 px-4 font-mono text-text-main">/{dev.rootSubfolder}/</td>
                    <td className="py-3.5 px-4 font-mono text-[11px] text-text-muted">
                      {dev.publicFingerprint}
                    </td>
                    <td className="py-3.5 px-4 text-text-muted">
                      {formatRelativeTime(dev.lastSeenAt)}
                    </td>
                    <td className="py-3.5 px-6 text-right">
                      {dev.revoked ? (
                        <span className="text-[11px] font-mono text-text-subtle">Token invalidated</span>
                      ) : confirmRevokeId === dev.deviceId ? (
                        <div className="inline-flex items-center gap-1.5">
                          <button
                            type="button"
                            onClick={async () => {
                              await onRevokeDevice(dev.deviceId);
                              setConfirmRevokeId(null);
                            }}
                            className="px-2.5 py-1 rounded-lg bg-rose-600 text-white text-[11px] font-semibold hover:bg-rose-700"
                          >
                            Confirm Revoke
                          </button>
                          <button
                            type="button"
                            onClick={() => setConfirmRevokeId(null)}
                            className="px-2 py-1 rounded-lg bg-surface-low text-text-muted text-[11px] hover:text-text-main"
                          >
                            Cancel
                          </button>
                        </div>
                      ) : (
                        <button
                          type="button"
                          onClick={() => setConfirmRevokeId(dev.deviceId)}
                          className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded-xl border border-rose-500/30 text-rose-600 dark:text-rose-400 hover:bg-rose-500/10 text-xs font-medium transition-colors"
                        >
                          <Trash2 className="w-3.5 h-3.5" />
                          Revoke
                        </button>
                      )}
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
