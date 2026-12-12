import React, { useState } from 'react';
import {
  CheckCircle2,
  FileCheck2,
  KeyRound,
  Lock,
  RefreshCw,
  ShieldAlert,
  ShieldCheck,
  Sparkles,
  Unlock,
} from 'lucide-react';
import type { BitRotStatus, HubCapabilities, VaultStatus } from '../types/hub';
import { formatRelativeTime } from '../lib/format';

interface VaultTabProps {
  capabilities: HubCapabilities;
  bitRot: BitRotStatus;
  vault: VaultStatus;
  onRunBitRotScan: () => Promise<void>;
}

export const VaultTab: React.FC<VaultTabProps> = ({
  capabilities,
  bitRot,
  vault,
  onRunBitRotScan,
}) => {
  const [scanning, setScanning] = useState(false);

  const handleScan = async () => {
    setScanning(true);
    try {
      await onRunBitRotScan();
    } finally {
      setScanning(false);
    }
  };

  return (
    <div className="space-y-6 max-w-5xl">
      {/* V2 Capability Banner */}
      <div className="rounded-2xl bg-primary-soft border border-primary/25 px-5 py-4 flex items-start justify-between gap-4 flex-wrap">
        <div className="flex items-start gap-3">
          <div className="w-9 h-9 rounded-xl bg-primary text-white dark:text-[#0D1117] flex items-center justify-center shrink-0 mt-0.5">
            <Sparkles className="w-4 h-4" />
          </div>
          <div>
            <div className="flex items-center gap-2 flex-wrap">
              <h2 className="font-display font-bold text-sm text-text-main">
                Milestone V2 Pro Integrity & Encryption Architecture
              </h2>
              <span className="text-[10px] font-mono uppercase px-2 py-0.5 rounded-full bg-surface border border-surface-border text-primary font-semibold">
                {capabilities.bitRotVerifier && capabilities.aesVault
                  ? 'Active on Hub'
                  : 'Pre-Wired Schema • V2-Ready'}
              </span>
            </div>
            <p className="text-xs text-text-muted mt-1 leading-relaxed">
              Hub capability flags (<span className="font-mono">bitRotVerifier={String(capabilities.bitRotVerifier)}</span>,{' '}
              <span className="font-mono">aesVault={String(capabilities.aesVault)}</span>) are queried live from the Go backend so V2 background verification and per-folder encryption activate without UI or database migrations.
            </p>
          </div>
        </div>
      </div>

      {/* Bit-Rot Integrity Verifier */}
      <section className="rounded-3xl bg-surface border border-surface-border shadow-card p-6 space-y-5">
        <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
          <div className="flex items-center gap-3">
            <div className="w-10 h-10 rounded-2xl bg-accent-soft text-accent flex items-center justify-center shrink-0">
              <FileCheck2 className="w-5 h-5" />
            </div>
            <div>
              <h3 className="font-display font-bold text-base text-text-main">
                Bit-Rot Verifier (<span className="font-mono">checksums.sha256</span>)
              </h3>
              <p className="text-xs text-text-muted">
                Periodic read-only SHA-256 scrubbing against archived media manifests to detect silent disk corruption.
              </p>
            </div>
          </div>

          <button
            type="button"
            onClick={handleScan}
            disabled={scanning}
            className="inline-flex items-center gap-2 px-4 py-2 rounded-xl bg-primary text-white dark:text-[#0D1117] text-xs font-semibold hover:opacity-95 disabled:opacity-60 shrink-0"
          >
            <RefreshCw className={`w-3.5 h-3.5 ${scanning ? 'animate-spin' : ''}`} />
            {capabilities.bitRotVerifier ? 'Run Integrity Scrub' : 'Preview Manifest Check'}
          </button>
        </div>

        <div className="grid grid-cols-1 sm:grid-cols-4 gap-3">
          <div className="rounded-2xl bg-surface-low border border-surface-border p-4">
            <p className="text-[11px] text-text-subtle">Manifest Status</p>
            <p className="font-mono text-sm font-semibold text-accent mt-1 flex items-center gap-1.5">
              <CheckCircle2 className="w-4 h-4" />
              {bitRot.status === 'PREVIEW_V2' ? 'READY (V2)' : bitRot.status}
            </p>
          </div>
          <div className="rounded-2xl bg-surface-low border border-surface-border p-4">
            <p className="text-[11px] text-text-subtle">Indexed Checksums</p>
            <p className="telemetry-num text-lg font-bold text-text-main mt-0.5">
              {bitRot.verifiedFiles.toLocaleString()}
            </p>
          </div>
          <div className="rounded-2xl bg-surface-low border border-surface-border p-4">
            <p className="text-[11px] text-text-subtle">Hash Mismatches</p>
            <p
              className={`telemetry-num text-lg font-bold mt-0.5 ${
                bitRot.mismatchedFiles > 0 ? 'text-rose-600 dark:text-rose-400' : 'text-accent'
              }`}
            >
              {bitRot.mismatchedFiles}
            </p>
          </div>
          <div className="rounded-2xl bg-surface-low border border-surface-border p-4">
            <p className="text-[11px] text-text-subtle">Last Verification</p>
            <p className="telemetry-num text-sm font-semibold text-text-main mt-1">
              {bitRot.lastScanAt ? formatRelativeTime(bitRot.lastScanAt) : 'Not run yet'}
            </p>
          </div>
        </div>

        <div className="rounded-xl bg-surface-low border border-surface-border px-4 py-2.5 flex items-center justify-between gap-2 flex-wrap text-xs">
          <span className="text-text-subtle">Manifest File:</span>
          <span className="font-mono text-text-main break-all">{bitRot.manifestPath}</span>
        </div>
      </section>

      {/* AES-256-GCM Per-Folder Vault */}
      <section className="rounded-3xl bg-surface border border-surface-border shadow-card p-6 space-y-5">
        <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
          <div className="flex items-center gap-3">
            <div className="w-10 h-10 rounded-2xl bg-indigo-500/15 text-indigo-600 dark:text-indigo-300 flex items-center justify-center shrink-0">
              <KeyRound className="w-5 h-5" />
            </div>
            <div>
              <h3 className="font-display font-bold text-base text-text-main">
                AES-256-GCM Per-Folder Vault
              </h3>
              <p className="text-xs text-text-muted">
                Zero-knowledge authenticated encryption for sensitive folders with local passphrase key derivation.
              </p>
            </div>
          </div>

          <span className="inline-flex items-center gap-1.5 px-3 py-1 rounded-full text-xs font-mono bg-surface-low border border-surface-border text-text-muted shrink-0">
            <ShieldCheck className="w-3.5 h-3.5 text-indigo-500" />
            {vault.cipherSuite}
          </span>
        </div>

        <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
          {vault.folders.map((folder) => (
            <div
              key={folder.id}
              className="rounded-2xl bg-surface-low border border-surface-border p-4 flex items-center justify-between gap-3"
            >
              <div className="min-w-0">
                <div className="flex items-center gap-2">
                  {folder.locked ? (
                    <Lock className="w-3.5 h-3.5 text-amber-600 dark:text-amber-300 shrink-0" />
                  ) : (
                    <Unlock className="w-3.5 h-3.5 text-accent shrink-0" />
                  )}
                  <p className="font-mono text-xs font-semibold text-text-main truncate">
                    {folder.folderPath}
                  </p>
                </div>
                <p className="text-[11px] text-text-subtle mt-1 font-mono">
                  {folder.cipher} • {folder.keyDerivation} • {folder.fileCount} files
                </p>
              </div>
              <span className="px-2.5 py-1 rounded-lg text-[10px] font-mono uppercase bg-surface border border-surface-border text-text-subtle shrink-0">
                {capabilities.aesVault ? (folder.locked ? 'Locked' : 'Unlocked') : 'V2 Preview'}
              </span>
            </div>
          ))}
        </div>

        {!capabilities.aesVault && (
          <div className="rounded-xl bg-amber-500/10 border border-amber-500/25 px-4 py-3 flex items-center gap-2.5 text-xs text-amber-800 dark:text-amber-200">
            <ShieldAlert className="w-4 h-4 shrink-0" />
            <span>
              Vault sealing & unlocking controls activate automatically when the hub advertises{' '}
              <span className="font-mono">capabilities.aesVault = true</span> in Milestone V2.
            </span>
          </div>
        )}
      </section>
    </div>
  );
};
