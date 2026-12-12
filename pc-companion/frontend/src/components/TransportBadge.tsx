import React from 'react';
import { ArrowLeftRight, Cable, HardDrive, Layers, Wifi, Zap } from 'lucide-react';
import type { CompressionMode, TransportType } from '../types/hub';

interface TransportBadgeProps {
  transport: TransportType;
  size?: 'sm' | 'md';
}

export const TransportBadge: React.FC<TransportBadgeProps> = ({ transport, size = 'sm' }) => {
  const isUsb = transport === 'USB' || transport === 'USB_ADB';
  const isWifi = transport === 'WIFI';
  const isOtg = transport === 'OTG';

  const colorClass = isUsb
    ? 'bg-emerald-500/15 text-emerald-700 dark:text-emerald-300 border-emerald-500/30'
    : isWifi
    ? 'bg-sky-500/15 text-sky-700 dark:text-sky-300 border-sky-500/30'
    : isOtg
    ? 'bg-cyan-500/15 text-cyan-700 dark:text-cyan-300 border-cyan-500/30'
    : 'bg-slate-500/15 text-slate-700 dark:text-slate-300 border-slate-500/30';

  const sizeClass = size === 'md' ? 'px-2.5 py-1 text-xs gap-1.5' : 'px-2 py-0.5 text-[11px] gap-1';

  const label =
    transport === 'USB_ADB'
      ? 'USB (ADB)'
      : transport === 'WIFI'
      ? 'Wi-Fi LAN'
      : transport === 'OTG'
      ? 'USB OTG'
      : transport;

  return (
    <span
      className={`inline-flex items-center font-mono font-medium rounded-full border transition-all duration-200 ${colorClass} ${sizeClass}`}
    >
      {isUsb ? (
        <Cable className="w-3 h-3" />
      ) : isWifi ? (
        <Wifi className="w-3 h-3" />
      ) : (
        <HardDrive className="w-3 h-3" />
      )}
      {label}
    </span>
  );
};

interface CompressionBadgeProps {
  mode: CompressionMode;
  level?: number;
}

export const CompressionBadge: React.FC<CompressionBadgeProps> = ({ mode, level = 3 }) => {
  const isZstd = mode === 'ZSTD';
  return (
    <span
      className={`inline-flex items-center gap-1 px-2 py-0.5 text-[11px] font-mono font-medium rounded-full border ${
        isZstd
          ? 'bg-indigo-500/15 text-indigo-700 dark:text-indigo-300 border-indigo-500/30'
          : 'bg-slate-500/10 text-text-muted border-surface-border'
      }`}
    >
      {isZstd ? <Zap className="w-3 h-3" /> : <Layers className="w-3 h-3" />}
      {isZstd ? `Zstd L${level}` : 'Bypass'}
    </span>
  );
};

interface FailoverBadgeProps {
  count?: number;
  label?: string;
}

export const FailoverBadge: React.FC<FailoverBadgeProps> = ({ count, label }) => (
  <span className="inline-flex items-center gap-1 px-2 py-0.5 text-[11px] font-mono font-medium rounded-full border bg-amber-500/15 text-amber-700 dark:text-amber-300 border-amber-500/35">
    <ArrowLeftRight className="w-3 h-3" />
    {label ?? `Failover ×${count ?? 1}`}
  </span>
);
