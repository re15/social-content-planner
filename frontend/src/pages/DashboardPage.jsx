import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { Bar, BarChart, CartesianGrid, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts';
import { api, qs } from '../api.js';
import Alert from '../components/Alert.jsx';
import { Change, PlatformTag, StatusPill } from '../components/Badges.jsx';
import { change, fmtDate, fmtDateTime, fmtNum, relative, ZONE } from '../format.js';

function DayTooltip({ active, payload }) {
  if (!active || !payload?.length) return null;
  const d = payload[0].payload;
  return (
    <div className="chart-tooltip">
      <strong>{fmtDate(d.date + 'T12:00:00')}</strong>
      <span><span className="swatch" style={{ background: 'var(--series-1)' }} />Engagement {fmtNum(d.engagement)}</span>
      <span className="muted">{d.posts} post{d.posts === 1 ? '' : 's'} published</span>
    </div>
  );
}

export default function DashboardPage() {
  const [overview, setOverview] = useState(null);
  const [upcoming, setUpcoming] = useState([]);
  const [attention, setAttention] = useState([]);
  const [error, setError] = useState(null);

  useEffect(() => {
    const now = new Date();
    const week = new Date(now.getTime() + 7 * 86400_000);
    Promise.all([
      api(`/api/reports/overview?${qs({ zone: ZONE })}`),
      api(`/api/posts?${qs({ status: 'SCHEDULED', from: now.toISOString(), to: week.toISOString() })}`),
      api('/api/posts?status=SCHEDULED'),
      api('/api/posts?status=FAILED'),
    ]).then(([o, next, scheduled, failed]) => {
      setOverview(o);
      setUpcoming(next);
      setAttention([...scheduled.filter((p) => p.dueForManualPosting), ...failed]);
    }).catch(setError);
  }, []);

  if (error) return <Alert error={error} />;
  if (!overview) return <div className="page-loading">Loading…</div>;
  const last = overview.last30Days;
  const prev = overview.previous30Days;

  return (
    <div className="stack-lg">
      <div className="page-head">
        <div>
          <h1>Dashboard</h1>
          <p className="muted small">Your pipeline and the last 30 days.</p>
        </div>
        <Link to="/posts/new" className="btn btn-primary">+ New post</Link>
      </div>

      <div className="tiles tiles-5">
        <Link to="/posts?status=IDEA" className="tile tile-link"><span className="tile-label">Ideas</span><span className="tile-value">{overview.ideas}</span></Link>
        <Link to="/posts?status=DRAFT" className="tile tile-link"><span className="tile-label">Drafts</span><span className="tile-value">{overview.drafts}</span></Link>
        <Link to="/calendar" className="tile tile-link"><span className="tile-label">Scheduled, next 7 days</span><span className="tile-value">{overview.scheduledNext7Days}</span></Link>
        <div className="tile"><span className="tile-label">Published, last 30 days</span><span className="tile-value">{last.posts}</span>
          <Change value={change(last.posts, prev.posts)} /></div>
        <div className="tile"><span className="tile-label">Engagement per post</span>
          <span className="tile-value">{last.engagementPerPost ?? '—'}</span>
          <Change value={change(last.engagementPerPost, prev.engagementPerPost)} /></div>
      </div>

      {attention.length > 0 && (
        <section className="card">
          <h3>Needs your attention</h3>
          <ul className="list">
            {attention.map((p) => (
              <li key={p.id} className="list-row">
                <div className="row wrap">
                  {p.status === 'FAILED'
                    ? <span className="flag flag-overdue">⚠ Failed</span>
                    : <span className="flag flag-due">⏰ Time to post</span>}
                  <Link to={`/posts/${p.id}`} className="strong">{p.title}</Link>
                  <PlatformTag platform={p.platform} />
                  <span className="muted small">
                    {p.status === 'FAILED' ? p.publishError : `scheduled ${relative(p.scheduledAt)}: post it by hand, then mark it published`}
                  </span>
                </div>
                <Link to={`/posts/${p.id}`} className="btn btn-small">Open</Link>
              </li>
            ))}
          </ul>
        </section>
      )}

      <div className="grid-dashboard">
        <section className="card">
          <div className="row-between">
            <h3>Engagement, last 30 days</h3>
            <span className="muted small">{fmtNum(last.engagement)} likes, reposts and replies</span>
          </div>
          <div style={{ height: 240 }}>
            <ResponsiveContainer>
              <BarChart data={overview.last30} margin={{ top: 10, right: 8, left: -12, bottom: 0 }}>
                <CartesianGrid vertical={false} stroke="#eef0f3" />
                <XAxis dataKey="date" tickFormatter={(d) => d.slice(8)} tick={{ fontSize: 11, fill: '#64707d' }} tickLine={false}
                       axisLine={{ stroke: '#d5d9de' }} interval={2} />
                <YAxis tick={{ fontSize: 11, fill: '#64707d' }} tickLine={false} axisLine={false} allowDecimals={false} />
                <Tooltip content={<DayTooltip />} cursor={{ fill: 'rgba(15,118,110,0.06)' }} />
                <Bar dataKey="engagement" fill="var(--series-1)" radius={[4, 4, 0, 0]} maxBarSize={18} isAnimationActive={false} />
              </BarChart>
            </ResponsiveContainer>
          </div>
          <Link to="/reports" className="small">Open reports →</Link>
        </section>

        <section className="card">
          <h3>Coming up</h3>
          {upcoming.length === 0 ? (
            <p className="muted">Nothing scheduled in the next 7 days. <Link to="/calendar">Plan something</Link>.</p>
          ) : (
            <ul className="list">
              {upcoming.map((p) => (
                <li key={p.id} className="list-row">
                  <div className="stack-xs">
                    <Link to={`/posts/${p.id}`} className="strong">{p.title}</Link>
                    <span className="muted small">{fmtDateTime(p.scheduledAt)} · {relative(p.scheduledAt)}</span>
                  </div>
                  <div className="row"><PlatformTag platform={p.platform} /><StatusPill status={p.status} /></div>
                </li>
              ))}
            </ul>
          )}
        </section>
      </div>
    </div>
  );
}
