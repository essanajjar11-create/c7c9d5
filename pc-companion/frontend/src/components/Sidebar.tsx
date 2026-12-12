import React from 'react';
import {
  Activity,
  FileBarChart2,
  FolderCog,
  Moon,
  QrCode,
  ShieldCheck,
  Sun,
  Webhook,
} from 'lucide-react';
import type { TabId } from '../types/hub';

interface SidebarProps {
  activeTab: TabId;
  onSelectTab: (tab: TabId) => void;
  theme: 'light' | 'dark';
  onToggleTheme: () => void;
  serverRunning: boolean;
  activeTransfersCount: number;
  queuedDropsCount: number;
  pairedDevicesCount: number;
  isPreviewMode: boolean;
}

interface NavItem {
  id: TabId;
  label: string;
  shortDesc: string;
  icon: React.FC<{ className?: string }>;
  v2Ready?: boolean;
}

const NAV_ITEMS: NavItem[] = [
  {
    id: 'dashboard',
    label: 'Live Dashboard',
    shortDesc: 'Sync & Quick Drop',
    icon: Activity,
  },
  {
    id: 'pairing',
    label: 'Pairing & Security',
    shortDesc: 'QR, TLS & Firewall',
    icon: QrCode,
  },
  {
    id: 'settings',
    label: 'Archive Settings',
    shortDesc: 'Folders, Zstd & Drop',
    icon: FolderCog,
  },
  {
    id: 'vault',
    label: 'Bit-Rot & Vault',
    shortDesc: 'SHA-256 & AES-GCM',
    icon: ShieldCheck,
    v2Ready: true,
  },
  {
    id: 'webhooks',
    label: 'Webhooks',
    shortDesc: 'Immich, Plex & Triggers',
    icon: Webhook,
    v2Ready: true,
  },
  {
    id: 'reports',
    label: 'Verified Reports',
    shortDesc: 'Logs, Stats & Export',
    icon: FileBarChart2,
  },
];

export const Sidebar: React.FC<SidebarProps> = ({
  activeTab,
  onSelectTab,
  theme,
  onToggleTheme,
  serverRunning,
  activeTransfersCount,
  queuedDropsCount,
  pairedDevicesCount,
  isPreviewMode,
}) => {
  return (
    <aside className="w-[248px] shrink-0 h-full bg-surface border-r border-surface-border flex flex-col select-none">
      {/* Brand header */}
      <div className="px-5 pt-5 pb-4 border-b border-surface-border wails-drag">
        <div className="flex items-center gap-3">
          <div className="w-10 h-10 rounded-2xl bg-black border border-surface-border overflow-hidden flex items-center justify-center shadow-sm shrink-0">
            <img
              src="./logo.png"
              alt="c7c9d5 logo"
              className="w-full h-full object-cover"
              style={{ imageRendering: 'pixelated' }}
            />
          </div>
          <div className="min-w-0">
            <div className="flex items-center gap-2">
              <h1 className="font-display font-bold text-lg tracking-tight leading-none text-text-main">
                c7c9d5
              </h1>
              <span className="text-[10px] font-mono uppercase px-1.5 py-0.5 rounded-md bg-primary-soft text-primary font-semibold">
                Hub
              </span>
            </div>
            <p className="text-[11px] text-text-muted mt-1 truncate">
              Non-Destructive Sync Hub
            </p>
          </div>
        </div>

        {/* Live engine status pill */}
        <div className="mt-3.5 flex items-center justify-between px-3 py-2 rounded-xl bg-surface-low border border-surface-border wails-nodrag">
          <div className="flex items-center gap-2 min-w-0">
            <span className="relative flex h-2.5 w-2.5 shrink-0">
              {serverRunning && (
                <span className="animate-pulse-ring absolute inline-flex h-full w-full rounded-full bg-accent opacity-75" />
              )}
              <span
                className={`relative inline-flex rounded-full h-2.5 w-2.5 ${
                  serverRunning ? 'bg-accent' : 'bg-amber-500'
                }`}
              />
            </span>
            <span className="text-xs font-medium text-text-main truncate">
              {serverRunning ? 'TLS Hub Online' : 'Hub Standby'}
            </span>
          </div>
          {isPreviewMode && (
            <span className="text-[10px] font-mono text-amber-600 dark:text-amber-300 bg-amber-500/15 px-1.5 py-0.5 rounded">
              Preview
            </span>
          )}
        </div>
      </div>

      {/* Navigation */}
      <nav className="flex-1 overflow-y-auto px-3 py-4 space-y-1">
        {NAV_ITEMS.map((item) => {
          const Icon = item.icon;
          const isActive = activeTab === item.id;
          const badgeValue =
            item.id === 'dashboard'
              ? activeTransfersCount + queuedDropsCount
              : item.id === 'pairing'
              ? pairedDevicesCount
              : 0;

          return (
            <button
              key={item.id}
              type="button"
              onClick={() => onSelectTab(item.id)}
              className={`w-full flex items-center gap-3 px-3 py-2.5 rounded-xl text-left transition-all duration-150 group ${
                isActive
                  ? 'bg-primary-soft text-primary font-semibold shadow-sm'
                  : 'text-text-muted hover:bg-surface-low hover:text-text-main'
              }`}
            >
              <div
                className={`w-8 h-8 rounded-lg flex items-center justify-center shrink-0 transition-colors ${
                  isActive
                    ? 'bg-primary text-white dark:text-[#0D1117]'
                    : 'bg-surface-low text-text-muted group-hover:text-text-main'
                }`}
              >
                <Icon className="w-4 h-4" />
              </div>
              <div className="min-w-0 flex-1">
                <div className="flex items-center justify-between gap-1.5">
                  <span className="text-[13px] leading-tight truncate">{item.label}</span>
                  {item.v2Ready && (
                    <span className="text-[9px] font-mono uppercase tracking-wide px-1.5 py-0.5 rounded bg-surface-high text-text-subtle shrink-0">
                      V2
                    </span>
                  )}
                  {!item.v2Ready && badgeValue > 0 && (
                    <span
                      className={`text-[10px] font-mono font-semibold px-1.5 py-0.5 rounded-full shrink-0 ${
                        isActive
                          ? 'bg-primary text-white dark:text-[#0D1117]'
                          : 'bg-surface-high text-text-main'
                      }`}
                    >
                      {badgeValue}
                    </span>
                  )}
                </div>
                <p className="text-[11px] text-text-subtle truncate mt-0.5 font-normal">
                  {item.shortDesc}
                </p>
              </div>
            </button>
          );
        })}
      </nav>

      {/* Footer: Zero-Deletion badge & Theme Toggle */}
      <div className="p-3.5 border-t border-surface-border space-y-2.5">
        <div className="px-3 py-2 rounded-xl bg-accent-soft border border-accent/20 flex items-center gap-2">
          <ShieldCheck className="w-4 h-4 text-accent shrink-0" />
          <div className="min-w-0">
            <p className="text-[11px] font-semibold text-accent leading-tight">
              Append-Only Guard
            </p>
            <p className="text-[10px] text-text-muted truncate">Zero user-file deletions</p>
          </div>
        </div>

        <button
          type="button"
          onClick={onToggleTheme}
          className="w-full flex items-center justify-between px-3 py-2 rounded-xl bg-surface-low hover:bg-surface-high border border-surface-border text-xs font-medium text-text-main transition-colors"
        >
          <span className="flex items-center gap-2">
            {theme === 'dark' ? (
              <Moon className="w-3.5 h-3.5 text-primary" />
            ) : (
              <Sun className="w-3.5 h-3.5 text-amber-500" />
            )}
            {theme === 'dark' ? 'Dark Telemetry' : 'Light Alabaster'}
          </span>
          <span className="text-[10px] font-mono text-text-subtle uppercase">
            Switch
          </span>
        </button>
      </div>
    </aside>
  );
};
