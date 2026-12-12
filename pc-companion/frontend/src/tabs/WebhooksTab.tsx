import React, { useEffect, useState } from 'react';
import {
  CheckCircle2,
  Plus,
  Save,
  Send,
  Sparkles,
  Trash2,
  Webhook,
} from 'lucide-react';
import type {
  HubCapabilities,
  WebhookEventTrigger,
  WebhookProvider,
  WebhookTarget,
} from '../types/hub';
import { formatRelativeTime } from '../lib/format';

interface WebhooksTabProps {
  capabilities: HubCapabilities;
  webhooks: WebhookTarget[];
  onSaveWebhooks: (next: WebhookTarget[]) => Promise<void>;
  onTestWebhook: (id: string) => Promise<void>;
}

const PROVIDERS: Array<{ value: WebhookProvider; label: string; defaultUrl: string }> = [
  { value: 'IMMICH', label: 'Immich', defaultUrl: 'http://192.168.1.50:2283/api/jobs/library-scan' },
  { value: 'PHOTOPRISM', label: 'PhotoPrism', defaultUrl: 'http://192.168.1.50:2342/api/v1/index' },
  { value: 'JELLYFIN', label: 'Jellyfin', defaultUrl: 'http://192.168.1.50:8096/Library/Refresh' },
  { value: 'PLEX', label: 'Plex', defaultUrl: 'http://192.168.1.50:32400/library/sections/all/refresh' },
  { value: 'CUSTOM', label: 'Custom HTTP', defaultUrl: 'https://hooks.local/c7c9d5' },
];

const ALL_EVENTS: Array<{ id: WebhookEventTrigger; label: string }> = [
  { id: 'SYNC_COMPLETED', label: 'Sync Completed' },
  { id: 'DROP_DELIVERED', label: 'Drop Delivered' },
  { id: 'FAILOVER_OCCURRED', label: 'Transport Failover' },
  { id: 'BITROT_ALERT', label: 'Bit-Rot Alert' },
];

export const WebhooksTab: React.FC<WebhooksTabProps> = ({
  capabilities,
  webhooks,
  onSaveWebhooks,
  onTestWebhook,
}) => {
  const [draft, setDraft] = useState<WebhookTarget[]>(webhooks);
  const [newProvider, setNewProvider] = useState<WebhookProvider>('PLEX');
  const [newName, setNewName] = useState('');
  const [newUrl, setNewUrl] = useState(PROVIDERS[3].defaultUrl);
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    setDraft(webhooks);
  }, [webhooks]);

  const isDirty = JSON.stringify(draft) !== JSON.stringify(webhooks);

  const toggleEnabled = (id: string) => {
    setDraft((prev) => prev.map((w) => (w.id === id ? { ...w, enabled: !w.enabled } : w)));
  };

  const toggleEvent = (id: string, ev: WebhookEventTrigger) => {
    setDraft((prev) =>
      prev.map((w) => {
        if (w.id !== id) return w;
        const has = w.events.includes(ev);
        return {
          ...w,
          events: has ? w.events.filter((e) => e !== ev) : [...w.events, ev],
        };
      })
    );
  };

  const removeWebhook = (id: string) => {
    setDraft((prev) => prev.filter((w) => w.id !== id));
  };

  const handleAdd = (e: React.FormEvent) => {
    e.preventDefault();
    if (!newUrl.trim()) return;
    const label = newName.trim() || `${newProvider} Trigger`;
    const created: WebhookTarget = {
      id: `wh-${Date.now()}`,
      name: label,
      provider: newProvider,
      url: newUrl.trim(),
      enabled: true,
      events: ['SYNC_COMPLETED'],
    };
    setDraft((prev) => [...prev, created]);
    setNewName('');
  };

  const handleSave = async () => {
    setSaving(true);
    try {
      await onSaveWebhooks(draft);
    } finally {
      setSaving(false);
    }
  };

  return (
    <div className="space-y-6 max-w-5xl">
      {/* V2 Capability Header */}
      <div className="rounded-2xl bg-secondary-soft border border-secondary/25 px-5 py-4 flex items-start gap-3">
        <div className="w-9 h-9 rounded-xl bg-secondary text-white dark:text-[#0D1117] flex items-center justify-center shrink-0 mt-0.5">
          <Sparkles className="w-4 h-4" />
        </div>
        <div>
          <div className="flex items-center gap-2 flex-wrap">
            <h2 className="font-display font-bold text-sm text-text-main">
              Media Server Webhooks & Automation
            </h2>
            <span className="text-[10px] font-mono uppercase px-2 py-0.5 rounded-full bg-surface border border-surface-border text-secondary font-semibold">
              {capabilities.webhooks ? 'Live Dispatch Enabled' : 'Configured • V2-Ready Stubs'}
            </span>
          </div>
          <p className="text-xs text-text-muted mt-1">
            Notify Immich, PhotoPrism, Jellyfin, or Plex automatically after verified batches finish archiving. Targets persist in hub settings and bind directly to the V2 async dispatcher.
          </p>
        </div>
      </div>

      {/* Configured Targets */}
      <section className="space-y-3">
        <div className="flex items-center justify-between">
          <h3 className="font-display font-bold text-base text-text-main">
            Configured Webhook Targets
          </h3>
          <button
            type="button"
            onClick={handleSave}
            disabled={saving || !isDirty}
            className="inline-flex items-center gap-1.5 px-4 py-2 rounded-xl bg-primary text-white dark:text-[#0D1117] text-xs font-semibold hover:opacity-95 disabled:opacity-45"
          >
            <Save className="w-3.5 h-3.5" />
            {saving ? 'Saving…' : 'Save Targets'}
          </button>
        </div>

        <div className="space-y-3">
          {draft.map((wh) => (
            <div
              key={wh.id}
              className="rounded-2xl bg-surface border border-surface-border shadow-card p-5 space-y-3.5"
            >
              <div className="flex items-start justify-between gap-4 flex-wrap">
                <div className="flex items-center gap-3 min-w-0">
                  <div className="w-9 h-9 rounded-xl bg-surface-low border border-surface-border flex items-center justify-center text-primary shrink-0">
                    <Webhook className="w-4 h-4" />
                  </div>
                  <div className="min-w-0">
                    <div className="flex items-center gap-2">
                      <span className="font-semibold text-sm text-text-main">{wh.name}</span>
                      <span className="text-[10px] font-mono px-2 py-0.5 rounded-md bg-surface-low border border-surface-border text-text-muted">
                        {wh.provider}
                      </span>
                    </div>
                    <p className="font-mono text-xs text-text-subtle truncate mt-0.5">{wh.url}</p>
                  </div>
                </div>

                <div className="flex items-center gap-2 shrink-0">
                  <button
                    type="button"
                    onClick={() => onTestWebhook(wh.id)}
                    className="inline-flex items-center gap-1 px-3 py-1.5 rounded-xl bg-surface-low hover:bg-surface-high border border-surface-border text-xs font-medium text-text-main"
                  >
                    <Send className="w-3 h-3" />
                    Test
                  </button>
                  <button
                    type="button"
                    onClick={() => toggleEnabled(wh.id)}
                    className={`px-3 py-1.5 rounded-xl text-xs font-semibold border transition-colors ${
                      wh.enabled
                        ? 'bg-accent-soft text-accent border-accent/30'
                        : 'bg-surface-low text-text-subtle border-surface-border'
                    }`}
                  >
                    {wh.enabled ? 'Enabled' : 'Paused'}
                  </button>
                  <button
                    type="button"
                    onClick={() => removeWebhook(wh.id)}
                    className="p-1.5 rounded-xl text-text-subtle hover:text-rose-500 hover:bg-rose-500/10"
                    aria-label={`Remove ${wh.name}`}
                  >
                    <Trash2 className="w-4 h-4" />
                  </button>
                </div>
              </div>

              <div className="flex items-center justify-between gap-3 flex-wrap pt-2 border-t border-surface-border">
                <div className="flex items-center gap-2 flex-wrap">
                  <span className="text-[11px] font-medium text-text-subtle">Triggers:</span>
                  {ALL_EVENTS.map((ev) => {
                    const active = wh.events.includes(ev.id);
                    return (
                      <button
                        key={ev.id}
                        type="button"
                        onClick={() => toggleEvent(wh.id, ev.id)}
                        className={`px-2.5 py-1 rounded-lg text-[11px] font-mono border transition-colors ${
                          active
                            ? 'bg-primary-soft text-primary border-primary/30 font-semibold'
                            : 'bg-surface-low text-text-subtle border-surface-border hover:text-text-main'
                        }`}
                      >
                        {ev.label}
                      </button>
                    );
                  })}
                </div>

                {wh.lastTriggeredAt && (
                  <span className="inline-flex items-center gap-1 text-[11px] font-mono text-text-subtle">
                    <CheckCircle2 className="w-3.5 h-3.5 text-accent" />
                    HTTP {wh.lastStatus ?? 200} • {formatRelativeTime(wh.lastTriggeredAt)}
                  </span>
                )}
              </div>
            </div>
          ))}
        </div>
      </section>

      {/* Add Webhook Form */}
      <form
        onSubmit={handleAdd}
        className="rounded-3xl bg-surface border border-surface-border shadow-card p-6 space-y-4"
      >
        <h3 className="font-display font-bold text-sm text-text-main">
          Add Webhook Integration
        </h3>
        <div className="grid grid-cols-1 md:grid-cols-12 gap-3">
          <div className="md:col-span-3">
            <label className="text-[11px] font-medium text-text-subtle block mb-1">Provider</label>
            <select
              value={newProvider}
              onChange={(e) => {
                const p = e.target.value as WebhookProvider;
                setNewProvider(p);
                const preset = PROVIDERS.find((x) => x.value === p);
                if (preset) setNewUrl(preset.defaultUrl);
              }}
              className="w-full rounded-xl bg-surface-low border border-surface-border px-3 py-2 text-xs text-text-main"
            >
              {PROVIDERS.map((p) => (
                <option key={p.value} value={p.value}>
                  {p.label}
                </option>
              ))}
            </select>
          </div>

          <div className="md:col-span-3">
            <label className="text-[11px] font-medium text-text-subtle block mb-1">Label</label>
            <input
              type="text"
              value={newName}
              onChange={(e) => setNewName(e.target.value)}
              placeholder="e.g. Home Plex Server"
              className="w-full rounded-xl bg-surface-low border border-surface-border px-3 py-2 text-xs text-text-main"
            />
          </div>

          <div className="md:col-span-4">
            <label className="text-[11px] font-medium text-text-subtle block mb-1">
              Endpoint URL
            </label>
            <input
              type="url"
              value={newUrl}
              onChange={(e) => setNewUrl(e.target.value)}
              required
              className="w-full rounded-xl bg-surface-low border border-surface-border px-3 py-2 text-xs font-mono text-text-main"
            />
          </div>

          <div className="md:col-span-2 flex items-end">
            <button
              type="submit"
              className="w-full inline-flex items-center justify-center gap-1.5 px-3 py-2 rounded-xl bg-surface-high hover:bg-primary hover:text-white dark:hover:text-[#0D1117] text-xs font-semibold text-text-main transition-colors"
            >
              <Plus className="w-4 h-4" />
              Add
            </button>
          </div>
        </div>
      </form>
    </div>
  );
};
