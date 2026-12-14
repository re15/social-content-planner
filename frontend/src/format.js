export const ZONE = Intl.DateTimeFormat().resolvedOptions().timeZone || 'UTC';

export const PLATFORMS = [
  { value: 'BLUESKY', label: 'Bluesky', auto: true },
  { value: 'INSTAGRAM', label: 'Instagram' },
  { value: 'LINKEDIN', label: 'LinkedIn' },
  { value: 'TIKTOK', label: 'TikTok' },
  { value: 'YOUTUBE', label: 'YouTube' },
  { value: 'OTHER', label: 'Other' },
];
export const platformLabel = (p) => PLATFORMS.find((x) => x.value === p)?.label || p;

export const STATUSES = [
  { value: 'IDEA', label: 'Idea', icon: '💡' },
  { value: 'DRAFT', label: 'Draft', icon: '✏️' },
  { value: 'SCHEDULED', label: 'Scheduled', icon: '🕒' },
  { value: 'PUBLISHING', label: 'Publishing', icon: '⏳' },
  { value: 'PUBLISHED', label: 'Published', icon: '✓' },
  { value: 'FAILED', label: 'Failed', icon: '⚠' },
];
export const statusInfo = (s) => STATUSES.find((x) => x.value === s) || { label: s, icon: '' };

const dateTime = new Intl.DateTimeFormat(undefined, { weekday: 'short', day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' });
const dateOnly = new Intl.DateTimeFormat(undefined, { day: 'numeric', month: 'short', year: 'numeric' });
const timeOnly = new Intl.DateTimeFormat(undefined, { hour: '2-digit', minute: '2-digit' });

export const fmtDateTime = (iso) => (iso ? dateTime.format(new Date(iso)) : '—');
export const fmtDate = (iso) => (iso ? dateOnly.format(new Date(iso)) : '—');
export const fmtTime = (iso) => (iso ? timeOnly.format(new Date(iso)) : '');
export const fmtNum = (n) => (n == null ? '—' : new Intl.NumberFormat().format(n));

/** "in 3 h", "2 days ago" */
export function relative(iso) {
  if (!iso) return '';
  const diff = (new Date(iso) - Date.now()) / 1000;
  const rtf = new Intl.RelativeTimeFormat(undefined, { numeric: 'auto' });
  const abs = Math.abs(diff);
  if (abs < 3600) return rtf.format(Math.round(diff / 60), 'minute');
  if (abs < 86400) return rtf.format(Math.round(diff / 3600), 'hour');
  return rtf.format(Math.round(diff / 86400), 'day');
}

/** Value for <input type="datetime-local"> in the browser's time zone. */
export function toLocalInput(iso) {
  const d = iso ? new Date(iso) : new Date(Date.now() + 3600_000);
  const pad = (n) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}`;
}
export const fromLocalInput = (value) => new Date(value).toISOString();

/** Local calendar day key, YYYY-MM-DD. */
export function dayKey(date) {
  const d = new Date(date);
  const pad = (n) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
}

/** Characters as people see them (emoji = 1), the way Bluesky counts. */
const segmenter = typeof Intl.Segmenter === 'function' ? new Intl.Segmenter(undefined, { granularity: 'grapheme' }) : null;
export const countGraphemes = (text) => (segmenter ? [...segmenter.segment(text)].length : [...text].length);

/** Mirrors the server: caption + hashtags not already in it. */
export function composeText(caption, hashtagsInput) {
  const tags = (hashtagsInput || '').split(/[\s,;]+/).map((t) => t.replace(/^#+/, '').replace(/[^\p{L}\p{N}_-]/gu, ''))
    .filter(Boolean);
  const base = (caption || '').trim();
  const lower = base.toLowerCase();
  const seen = new Set();
  const extra = tags.filter((t) => {
    const k = t.toLowerCase();
    if (seen.has(k) || new RegExp(`#${k.replace(/[-]/g, '\\-')}(?![\\p{L}\\p{N}_])`, 'u').test(lower)) return false;
    seen.add(k);
    return true;
  }).map((t) => `#${t}`).join(' ');
  if (!extra) return base;
  return base ? `${base}\n\n${extra}` : extra;
}

export function change(current, previous) {
  if (previous == null || previous === 0 || current == null) return null;
  return Math.round(((current - previous) / previous) * 100);
}
