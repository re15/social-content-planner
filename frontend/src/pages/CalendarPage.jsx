import { useCallback, useEffect, useMemo, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api, qs } from '../api.js';
import Alert from '../components/Alert.jsx';
import { PlatformTag } from '../components/Badges.jsx';
import { dayKey, fmtTime, statusInfo } from '../format.js';

const WEEKDAYS = ['Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat', 'Sun'];
const monthName = new Intl.DateTimeFormat(undefined, { month: 'long', year: 'numeric' });

/** The 6×7 grid of days (Monday first) covering the month. */
function gridFor(month) {
  const first = new Date(month.getFullYear(), month.getMonth(), 1);
  const start = new Date(first);
  start.setDate(1 - ((first.getDay() + 6) % 7));
  return Array.from({ length: 42 }, (_, i) => new Date(start.getFullYear(), start.getMonth(), start.getDate() + i));
}

export default function CalendarPage() {
  const navigate = useNavigate();
  const [month, setMonth] = useState(() => { const d = new Date(); return new Date(d.getFullYear(), d.getMonth(), 1); });
  const [posts, setPosts] = useState([]);
  const [drafts, setDrafts] = useState([]);
  const [error, setError] = useState(null);
  const [dragId, setDragId] = useState(null);
  const [overDay, setOverDay] = useState(null);
  const days = useMemo(() => gridFor(month), [month]);
  const todayKey = dayKey(new Date());

  const load = useCallback(() => {
    const from = days[0];
    const to = new Date(days[41].getFullYear(), days[41].getMonth(), days[41].getDate() + 1);
    Promise.all([
      api(`/api/posts?${qs({ from: from.toISOString(), to: to.toISOString() })}`),
      api('/api/posts?status=DRAFT'),
      api('/api/posts?status=IDEA'),
    ]).then(([inRange, d, i]) => { setPosts(inRange); setDrafts([...d, ...i]); }).catch(setError);
  }, [days]);
  useEffect(load, [load]);

  const byDay = useMemo(() => {
    const map = {};
    posts.forEach((p) => {
      const at = p.publishedAt || p.scheduledAt;
      if (!at) return;
      (map[dayKey(at)] ||= []).push(p);
    });
    Object.values(map).forEach((list) => list.sort((a, b) => new Date(a.publishedAt || a.scheduledAt) - new Date(b.publishedAt || b.scheduledAt)));
    return map;
  }, [posts]);

  const all = [...posts, ...drafts];
  const movable = (p) => ['IDEA', 'DRAFT', 'SCHEDULED', 'FAILED'].includes(p.status);

  /** Dropping keeps the post's time of day (or 09:00 for unscheduled posts) on the new date. */
  const drop = async (day) => {
    const post = all.find((p) => p.id === dragId);
    setDragId(null);
    setOverDay(null);
    if (!post || !movable(post)) return;
    const base = post.scheduledAt ? new Date(post.scheduledAt) : null;
    const at = new Date(day.getFullYear(), day.getMonth(), day.getDate(), base ? base.getHours() : 9, base ? base.getMinutes() : 0);
    if (base && dayKey(base) === dayKey(at)) return;
    setError(null);
    try {
      await api(`/api/posts/${post.id}/schedule`, { method: 'POST', body: { scheduledAt: at.toISOString() } });
      load();
    } catch (err) {
      setError(new Error(`"${post.title}" can't be scheduled: ${err.message}`));
    }
  };

  const shift = (n) => setMonth(new Date(month.getFullYear(), month.getMonth() + n, 1));

  return (
    <div className="stack-lg">
      <div className="page-head">
        <div>
          <h1>Calendar</h1>
          <p className="muted small">Drag a post to another day to reschedule it, or drag a draft onto the calendar to schedule it.</p>
        </div>
        <div className="row">
          <button className="btn btn-small" onClick={() => shift(-1)} aria-label="Previous month">←</button>
          <strong className="month-title">{monthName.format(month)}</strong>
          <button className="btn btn-small" onClick={() => shift(1)} aria-label="Next month">→</button>
          <button className="btn btn-small btn-ghost" onClick={() => { const d = new Date(); setMonth(new Date(d.getFullYear(), d.getMonth(), 1)); }}>Today</button>
        </div>
      </div>
      <Alert error={error} />

      <div className="calendar-layout">
        <div className="calendar" role="grid" aria-label={monthName.format(month)}>
          {WEEKDAYS.map((w) => <div key={w} className="cal-weekday">{w}</div>)}
          {days.map((day) => {
            const key = dayKey(day);
            const items = byDay[key] || [];
            const outside = day.getMonth() !== month.getMonth();
            const past = key < todayKey;
            return (
              <div key={key} role="gridcell"
                   className={`cal-day${outside ? ' outside' : ''}${key === todayKey ? ' today' : ''}${past ? ' past' : ''}${overDay === key ? ' drop-target' : ''}`}
                   onDragOver={(e) => { if (dragId && !past) { e.preventDefault(); setOverDay(key); } }}
                   onDragLeave={() => setOverDay((k) => (k === key ? null : k))}
                   onDrop={(e) => { e.preventDefault(); drop(day); }}
                   onDoubleClick={() => !past && navigate(`/posts/new?date=${key}`)}>
                <span className="cal-date">{day.getDate()}</span>
                {items.map((p) => (
                  <Link key={p.id} to={`/posts/${p.id}`} draggable={movable(p)}
                        onDragStart={(e) => { setDragId(p.id); e.dataTransfer.effectAllowed = 'move'; }}
                        onDragEnd={() => { setDragId(null); setOverDay(null); }}
                        className={`cal-post status-${p.status.toLowerCase()}${dragId === p.id ? ' dragging' : ''}`}
                        title={`${p.title} · ${statusInfo(p.status).label}`}>
                    <span className="cal-meta">
                      <span className="cal-time">{fmtTime(p.publishedAt || p.scheduledAt)}</span>
                      <PlatformTag platform={p.platform} />
                      <span className="cal-status" aria-label={statusInfo(p.status).label}>{statusInfo(p.status).icon}</span>
                    </span>
                    <span className="cal-title">{p.title}</span>
                  </Link>
                ))}
              </div>
            );
          })}
        </div>

        <aside className="card unscheduled">
          <h3>Not scheduled</h3>
          <p className="muted small">Drag onto a day.</p>
          {drafts.length === 0 && <p className="muted small">No drafts or ideas.</p>}
          <div className="stack-sm">
            {drafts.map((p) => (
              <Link key={p.id} to={`/posts/${p.id}`} draggable
                    onDragStart={(e) => { setDragId(p.id); e.dataTransfer.effectAllowed = 'move'; }}
                    onDragEnd={() => { setDragId(null); setOverDay(null); }}
                    className={`draft-card${dragId === p.id ? ' dragging' : ''}`}>
                <span className="strong small">{p.title}</span>
                <span className="row"><PlatformTag platform={p.platform} />
                  <span className="muted small">{statusInfo(p.status).icon} {statusInfo(p.status).label}</span></span>
              </Link>
            ))}
          </div>
        </aside>
      </div>
      <p className="legend small muted">
        <span>🕒 Scheduled</span><span>✓ Published</span><span>⚠ Failed</span>
        <span>Times are in your time zone. Double-click a day to start a post for it.</span>
      </p>
    </div>
  );
}
