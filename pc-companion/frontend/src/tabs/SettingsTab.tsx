import React, { useEffect, useState } from 'react';
import { FolderOpen, Save, ShieldCheck, Sliders, Sparkles } from 'lucide-react';
import type { HubSettings } from '../types/hub';
import { previewSortingTemplate } from '../lib/format';

interface SettingsTabProps {
  settings: HubSettings;
  onSaveSettings: (next: HubSettings) => Promise<void>;
  onPickDirectory: (current: string) => Promise<string | null>;
}

const TEMPLATE_PRESETS = [
  'Device/YYYY/MM',
  'YYYY/MM',
  'YYYY/MM/DD',
  'Device/Type/YYYY/MM',
];

export const SettingsTab: React.FC<SettingsTabProps> = ({
  settings,
  onSaveSettings,
  onPickDirectory,
}) => {
  const [draft, setDraft] = useState<HubSettings>(settings);
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    setDraft(settings);
  }, [settings]);

  const isDirty = JSON.stringify(draft) !== JSON.stringify(settings);

  const handleSave = async (e: React.FormEvent) => {
    e.preventDefault();
    setSaving(true);
    try {
      await onSaveSettings(draft);
    } finally {
      setSaving(false);
    }
  };

  const browseFolder = async (field: 'archiveRoot' | 'dropFolderPath') => {
    const picked = await onPickDirectory(draft[field]);
    if (picked) {
      setDraft((prev) => ({ ...prev, [field]: picked }));
    }
  };

  return (
    <form onSubmit={handleSave} className="space-y-6 max-w-4xl">
      {/* Archive Root & Sorting Template */}
      <section className="rounded-3xl bg-surface border border-surface-border shadow-card p-6 space-y-5">
        <div>
          <h2 className="font-display text-lg font-bold text-text-main">
            Archive Directory & Organization
          </h2>
          <p className="text-xs text-text-muted mt-0.5">
            All incoming files are written atomically via <span className="font-mono">.tmp</span> staging and restored with original Win32 capture timestamps.
          </p>
        </div>

        <div className="space-y-2">
          <label className="text-xs font-semibold text-text-main block">
            Archive Root Directory
          </label>
          <div className="flex items-center gap-2">
            <input
              type="text"
              value={draft.archiveRoot}
              onChange={(e) => setDraft({ ...draft, archiveRoot: e.target.value })}
              className="flex-1 rounded-xl bg-surface-low border border-surface-border px-3.5 py-2.5 text-xs font-mono text-text-main focus:outline-none focus:ring-2 focus:ring-primary/40"
            />
            <button
              type="button"
              onClick={() => browseFolder('archiveRoot')}
              className="inline-flex items-center gap-1.5 px-3.5 py-2.5 rounded-xl bg-surface-low hover:bg-surface-high border border-surface-border text-xs font-medium text-text-main shrink-0"
            >
              <FolderOpen className="w-4 h-4 text-primary" />
              Browse
            </button>
          </div>
        </div>

        <div className="space-y-2.5">
          <label className="text-xs font-semibold text-text-main block">
            Sorting Template
          </label>
          <input
            type="text"
            value={draft.sortingTemplate}
            onChange={(e) => setDraft({ ...draft, sortingTemplate: e.target.value })}
            className="w-full rounded-xl bg-surface-low border border-surface-border px-3.5 py-2.5 text-xs font-mono text-text-main focus:outline-none focus:ring-2 focus:ring-primary/40"
          />
          <div className="flex items-center gap-2 flex-wrap">
            {TEMPLATE_PRESETS.map((preset) => (
              <button
                key={preset}
                type="button"
                onClick={() => setDraft({ ...draft, sortingTemplate: preset })}
                className={`px-2.5 py-1 rounded-lg text-[11px] font-mono border transition-colors ${
                  draft.sortingTemplate === preset
                    ? 'bg-primary-soft text-primary border-primary/30 font-semibold'
                    : 'bg-surface-low text-text-muted border-surface-border hover:text-text-main'
                }`}
              >
                {preset}
              </button>
            ))}
          </div>

          <div className="rounded-2xl bg-surface-low border border-surface-border p-3.5 flex items-center justify-between gap-3 flex-wrap">
            <span className="text-[11px] font-medium text-text-subtle flex items-center gap-1.5">
              <Sparkles className="w-3.5 h-3.5 text-secondary" />
              Resolved Preview:
            </span>
            <span className="font-mono text-xs text-text-main break-all">
              {draft.archiveRoot.replace(/[\\/]$/, '')}\
              {previewSortingTemplate(draft.sortingTemplate).replace(/\//g, '\\')}
            </span>
          </div>
        </div>
      </section>

      {/* Quick Drop Folder & Non-Destructive Relocation */}
      <section className="rounded-3xl bg-surface border border-surface-border shadow-card p-6 space-y-5">
        <div>
          <h3 className="font-display text-base font-bold text-text-main">
            Quick Drop Folder (<span className="font-mono">Send_To_Phone/</span>)
          </h3>
          <p className="text-xs text-text-muted mt-0.5">
            Files placed here are detected by <span className="font-mono">fsnotify</span> and queued automatically for your paired phones.
          </p>
        </div>

        <div className="space-y-2">
          <label className="text-xs font-semibold text-text-main block">
            Watched Drop Folder Path
          </label>
          <div className="flex items-center gap-2">
            <input
              type="text"
              value={draft.dropFolderPath}
              onChange={(e) => setDraft({ ...draft, dropFolderPath: e.target.value })}
              className="flex-1 rounded-xl bg-surface-low border border-surface-border px-3.5 py-2.5 text-xs font-mono text-text-main focus:outline-none focus:ring-2 focus:ring-primary/40"
            />
            <button
              type="button"
              onClick={() => browseFolder('dropFolderPath')}
              className="inline-flex items-center gap-1.5 px-3.5 py-2.5 rounded-xl bg-surface-low hover:bg-surface-high border border-surface-border text-xs font-medium text-text-main shrink-0"
            >
              <FolderOpen className="w-4 h-4 text-primary" />
              Browse
            </button>
          </div>
        </div>

        <label className="flex items-start justify-between gap-4 p-4 rounded-2xl bg-surface-low border border-surface-border cursor-pointer">
          <div className="space-y-1">
            <div className="flex items-center gap-2">
              <span className="text-xs font-semibold text-text-main">
                Relocate delivered drops into <span className="font-mono">_Sent/</span> subfolder
              </span>
              <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-full text-[10px] font-mono bg-accent-soft text-accent">
                <ShieldCheck className="w-3 h-3" />
                Non-Destructive
              </span>
            </div>
            <p className="text-[11px] text-text-muted">
              After SHA-256 delivery confirmation from Android, keep your PC copy organized inside <span className="font-mono">Send_To_Phone\_Sent\</span>. c7c9d5 never deletes source files.
            </p>
          </div>
          <input
            type="checkbox"
            checked={draft.relocateToSent}
            onChange={(e) => setDraft({ ...draft, relocateToSent: e.target.checked })}
            className="mt-1 w-4 h-4 accent-primary rounded"
          />
        </label>
      </section>

      {/* Network Ports & Adaptive Zstd */}
      <section className="rounded-3xl bg-surface border border-surface-border shadow-card p-6 space-y-5">
        <div className="flex items-center gap-2.5">
          <Sliders className="w-4 h-4 text-primary" />
          <h3 className="font-display text-base font-bold text-text-main">
            Transport Ports & Adaptive Zstd Engine
          </h3>
        </div>

        <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
          <div className="space-y-1.5">
            <label className="text-xs font-semibold text-text-main block">
              HTTPS LAN Sync Port
            </label>
            <input
              type="number"
              min={1024}
              max={65535}
              value={draft.port}
              onChange={(e) => setDraft({ ...draft, port: Number(e.target.value) || 8443 })}
              className="w-full rounded-xl bg-surface-low border border-surface-border px-3.5 py-2.5 text-xs font-mono text-text-main focus:outline-none focus:ring-2 focus:ring-primary/40"
            />
          </div>

          <div className="space-y-1.5">
            <label className="text-xs font-semibold text-text-main block">
              ADB Reverse USB Tunnel Port
            </label>
            <input
              type="number"
              min={1024}
              max={65535}
              value={draft.usbPort}
              onChange={(e) => setDraft({ ...draft, usbPort: Number(e.target.value) || 8443 })}
              className="w-full rounded-xl bg-surface-low border border-surface-border px-3.5 py-2.5 text-xs font-mono text-text-main focus:outline-none focus:ring-2 focus:ring-primary/40"
            />
          </div>
        </div>

        <div className="rounded-2xl bg-surface-low border border-surface-border p-4 space-y-3">
          <div className="flex items-center justify-between gap-4">
            <div>
              <p className="text-xs font-semibold text-text-main">
                Adaptive Zstd Compression Level
              </p>
              <p className="text-[11px] text-text-muted">
                Bypassed automatically for JPG, HEIC, MP4, APK, ZIP; applied to DNG/RAW, TIFF, PDF, DOCX & logs.
              </p>
            </div>
            <span className="telemetry-num text-sm font-bold px-2.5 py-1 rounded-lg bg-indigo-500/15 text-indigo-700 dark:text-indigo-300 border border-indigo-500/30">
              Level {draft.zstdLevel}
            </span>
          </div>
          <input
            type="range"
            min={1}
            max={9}
            step={1}
            value={draft.zstdLevel}
            onChange={(e) => setDraft({ ...draft, zstdLevel: Number(e.target.value) })}
            className="w-full accent-indigo-600"
          />
          <div className="flex justify-between text-[10px] font-mono text-text-subtle">
            <span>1 (Fastest)</span>
            <span>3 (Balanced Default)</span>
            <span>9 (Max Ratio)</span>
          </div>
        </div>
      </section>

      {/* Save Action Bar */}
      <div className="flex items-center justify-between pt-1">
        <p className="text-xs text-text-muted">
          {isDirty ? 'You have unsaved configuration changes.' : 'All archive settings are persisted.'}
        </p>
        <button
          type="submit"
          disabled={saving || !isDirty}
          className="inline-flex items-center gap-2 px-5 py-2.5 rounded-xl bg-primary text-white dark:text-[#0D1117] text-xs font-semibold hover:opacity-95 disabled:opacity-45 transition-opacity"
        >
          <Save className="w-4 h-4" />
          {saving ? 'Saving…' : 'Save Settings'}
        </button>
      </div>
    </form>
  );
};
