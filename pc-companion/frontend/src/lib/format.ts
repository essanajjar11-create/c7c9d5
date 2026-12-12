export function formatBytes(bytes: number, decimals = 1): string {
  if (!Number.isFinite(bytes) || bytes <= 0) return '0 B';
  const k = 1024;
  const dm = decimals < 0 ? 0 : decimals;
  const sizes = ['B', 'KB', 'MB', 'GB', 'TB'];
  const i = Math.min(Math.floor(Math.log(bytes) / Math.log(k)), sizes.length - 1);
  return `${(bytes / Math.pow(k, i)).toFixed(i === 0 ? 0 : dm)} ${sizes[i]}`;
}

export function formatDuration(seconds: number): string {
  if (!Number.isFinite(seconds) || seconds <= 0) return '0s';
  const h = Math.floor(seconds / 3600);
  const m = Math.floor((seconds % 3600) / 60);
  const s = Math.floor(seconds % 60);
  if (h > 0) return `${h}h ${m}m`;
  if (m > 0) return `${m}m ${s}s`;
  return `${s}s`;
}

export function formatZstdRatio(rawBytes: number, wireBytes: number): string {
  if (rawBytes <= 0 || wireBytes <= 0 || wireBytes >= rawBytes) {
    return '1.00× (Bypass)';
  }
  const ratio = rawBytes / wireBytes;
  const savedPct = Math.round(((rawBytes - wireBytes) / rawBytes) * 100);
  return `${ratio.toFixed(2)}× (-${savedPct}%)`;
}

export function formatRelativeTime(iso: string): string {
  if (!iso) return '—';
  const ts = Date.parse(iso);
  if (Number.isNaN(ts)) return iso;
  const diffSec = Math.max(0, Math.floor((Date.now() - ts) / 1000));
  if (diffSec < 10) return 'just now';
  if (diffSec < 60) return `${diffSec}s ago`;
  const diffMin = Math.floor(diffSec / 60);
  if (diffMin < 60) return `${diffMin}m ago`;
  const diffHr = Math.floor(diffMin / 60);
  if (diffHr < 24) return `${diffHr}h ago`;
  const diffDays = Math.floor(diffHr / 24);
  return `${diffDays}d ago`;
}

export function formatShortTimestamp(iso: string): string {
  if (!iso) return '—';
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return iso;
  return d.toLocaleString(undefined, {
    month: 'short',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
    second: '2-digit',
  });
}

export function previewSortingTemplate(template: string, deviceName = 'Pixel_9_Pro'): string {
  const clean = (template || 'YYYY/MM').trim();
  const sampleDate = {
    YYYY: '2026',
    MM: '12',
    DD: '12',
    Device: deviceName,
    Type: 'Photos',
  };
  return (
    clean
      .replace(/YYYY/g, sampleDate.YYYY)
      .replace(/MM/g, sampleDate.MM)
      .replace(/DD/g, sampleDate.DD)
      .replace(/Device/g, sampleDate.Device)
      .replace(/Type/g, sampleDate.Type) + '/IMG_20261212_104215.dng'
  );
}
