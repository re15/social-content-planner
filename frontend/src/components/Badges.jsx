import { platformLabel, statusInfo } from '../format.js';

export function StatusPill({ status }) {
  const s = statusInfo(status);
  return <span className={`pill pill-${status.toLowerCase()}`}><span aria-hidden="true">{s.icon}</span>{s.label}</span>;
}

/** Platform identity: text label always shown; the dot only reinforces it. */
export function PlatformTag({ platform, short = false }) {
  return (
    <span className={`platform platform-${platform.toLowerCase()}`} title={platformLabel(platform)}>
      <span className="platform-dot" aria-hidden="true" />{short ? platformLabel(platform).slice(0, 2) : platformLabel(platform)}
    </span>
  );
}

export function Change({ value, suffix = 'vs previous' }) {
  if (value == null) return <span className="tile-sub">No earlier data to compare</span>;
  const up = value >= 0;
  return (
    <span className={`tile-sub ${up ? 'text-good' : 'text-over'}`}>
      <span aria-hidden="true">{up ? '▲' : '▼'}</span> {Math.abs(value)}% {suffix}
    </span>
  );
}
