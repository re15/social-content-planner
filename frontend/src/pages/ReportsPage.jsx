import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { Bar, BarChart, CartesianGrid, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts';
import { api, qs } from '../api.js';
import Alert from '../components/Alert.jsx';
import { Change, PlatformTag } from '../components/Badges.jsx';
import { change, fmtDate, fmtNum, platformLabel, ZONE } from '../format.js';

const DAY_NAMES = { MONDAY: 'Mon', TUESDAY: 'Tue', WEDNESDAY: 'Wed', THURSDAY: 'Thu', FRIDAY: 'Fri', SATURDAY: 'Sat', SUNDAY: 'Sun' };
const iso = (d) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;

/** Horizontal bars, one hue (magnitude), value printed at the end of every bar. */
function Ranking({ rows, label }) {
  if (!rows.length) return <p className="muted small">Nothing published in this period.</p>;
  const sorted = [...rows].sort((a, b) => (b.engagementPerPost || 0) - (a.engagementPerPost || 0));
  const max = Math.max(...sorted.map((r) => r.engagementPerPost || 0), 1);
  return (
    <div className="ranking">
      {sorted.map((r) => (
        <div key={r.key} className="ranking-row">
          <span className="ranking-label">{label(r.key)}</span>
          <div className="rate-track"><div className="rate-bar" style={{ width: `${((r.engagementPerPost || 0) / max) * 100}%` }} /></div>
          <span className="ranking-value num">{r.engagementPerPost ?? '—'}</span>
          <span className="muted small num">{r.posts} post{r.posts === 1 ? '' : 's'}</span>
        </div>
      ))}
    </div>
  );
}

function DayTooltip({ active, payload }) {
  if (!active || !payload?.length) return null;
  const d = payload[0].payload;
  return (
    <div className="chart-tooltip">
      <strong>{fmtDate(d.date + 'T12:00:00')}</strong>
      <span><span className="swatch" style={{ background: 'var(--series-1)' }} />Engagement {fmtNum(d.engagement)}</span>
      <span className="muted">{d.posts} post{d.posts === 1 ? '' : 's'}</span>
    </div>
  );
}

export default function ReportsPage() {
  const [period, setPeriod] = useState('WEEK');
  const [anchor, setAnchor] = useState(() => new Date());
  const [report, setReport] = useState(null);
  const [error, setError] = useState(null);

  useEffect(() => {
    setError(null);
    api(`/api/reports?${qs({ period, date: iso(anchor), zone: ZONE })}`).then(setReport).catch(setError);
  }, [period, anchor]);

  const shift = (n) => {
    const d = new Date(anchor);
    if (period === 'WEEK') d.setDate(d.getDate() + 7 * n); else d.setMonth(d.getMonth() + n, 1);
    setAnchor(d);
  };
  const t = report?.totals;
  const p = report?.previous;
  const word = period === 'WEEK' ? 'week' : 'month';
  const vs = report?.inProgress ? `vs same point last ${word}` : `vs last ${word}`;

  return (
    <div className="stack-lg">
      <div className="page-head">
        <div>
          <h1>Reports</h1>
          <p className="muted small">Posts count in the {word} they were published. Engagement = likes + reposts + replies + quotes, latest numbers.</p>
        </div>
        <div className="row">
          <div className="segmented" role="group" aria-label="Period">
            {['WEEK', 'MONTH'].map((v) => (
              <button key={v} className={period === v ? 'active' : ''} aria-pressed={period === v} onClick={() => setPeriod(v)}>
                {v === 'WEEK' ? 'Weekly' : 'Monthly'}
              </button>
            ))}
          </div>
          <button className="btn btn-small" onClick={() => shift(-1)} aria-label={`Previous ${word}`}>←</button>
          <strong className="nowrap">{report ? `${fmtDate(report.start + 'T12:00:00')} – ${fmtDate(report.end + 'T12:00:00')}` : '…'}</strong>
          {report?.inProgress && <span className="badge">In progress</span>}
          <button className="btn btn-small" onClick={() => shift(1)} aria-label={`Next ${word}`}>→</button>
        </div>
      </div>
      <Alert error={error} />
      {report && (
        <>
          <div className="tiles">
            <div className="tile"><span className="tile-label">Posts published</span><span className="tile-value">{t.posts}</span>
              <Change value={change(t.posts, p.posts)} suffix={vs} /></div>
            <div className="tile"><span className="tile-label">Total engagement</span><span className="tile-value">{fmtNum(t.engagement)}</span>
              <Change value={change(t.engagement, p.engagement)} suffix={vs} /></div>
            <div className="tile"><span className="tile-label">Engagement per post</span><span className="tile-value">{t.engagementPerPost ?? '—'}</span>
              <Change value={change(t.engagementPerPost, p.engagementPerPost)} suffix={vs} /></div>
            <div className="tile"><span className="tile-label">Published on time</span>
              <span className="tile-value">{report.scheduledInPeriod ? `${Math.round((report.publishedOnTime / report.scheduledInPeriod) * 100)}%` : '—'}</span>
              <span className="tile-sub">{report.publishedOnTime} of {report.scheduledInPeriod} scheduled posts, within an hour</span></div>
          </div>

          <section className="card">
            <div className="row-between"><h3>Engagement by day of publishing</h3>
              <span className="muted small">{fmtNum(t.likes)} likes · {fmtNum(t.reposts)} reposts · {fmtNum(t.replies)} replies</span></div>
            <div style={{ height: 230 }}>
              <ResponsiveContainer>
                <BarChart data={report.days} margin={{ top: 10, right: 8, left: -12, bottom: 0 }}>
                  <CartesianGrid vertical={false} stroke="#eef0f3" />
                  <XAxis dataKey="date" tickFormatter={(d) => (period === 'WEEK' ? fmtDate(d + 'T12:00:00').replace(/,? \d{4}$/, '') : d.slice(8))}
                         tick={{ fontSize: 11, fill: '#64707d' }} tickLine={false} axisLine={{ stroke: '#d5d9de' }} />
                  <YAxis tick={{ fontSize: 11, fill: '#64707d' }} tickLine={false} axisLine={false} allowDecimals={false} />
                  <Tooltip content={<DayTooltip />} cursor={{ fill: 'rgba(15,118,110,0.06)' }} />
                  <Bar dataKey="engagement" fill="var(--series-1)" radius={[4, 4, 0, 0]} maxBarSize={period === 'WEEK' ? 48 : 18} isAnimationActive={false} />
                </BarChart>
              </ResponsiveContainer>
            </div>
          </section>

          <div className="grid-3">
            <section className="card"><h3>By platform</h3><p className="muted small">Engagement per post</p>
              <Ranking rows={report.byPlatform} label={platformLabel} /></section>
            <section className="card"><h3>By category</h3><p className="muted small">Engagement per post</p>
              <Ranking rows={report.byCategory} label={(k) => k} /></section>
            <section className="card"><h3>By weekday</h3><p className="muted small">Engagement per post</p>
              <Ranking rows={report.byWeekday} label={(k) => DAY_NAMES[k]} /></section>
          </div>

          <section className="card table-card">
            <h3 className="table-title">Top posts</h3>
            {report.top.length === 0 ? <p className="muted small table-title">Nothing published in this period.</p> : (
              <div className="table-scroll-x">
                <table className="table">
                  <thead><tr><th>Post</th><th>Platform</th><th>Published</th><th className="num">Likes</th><th className="num">Reposts</th><th className="num">Replies</th><th className="num">Engagement</th></tr></thead>
                  <tbody>
                    {report.top.map((r) => (
                      <tr key={r.id}>
                        <td><Link to={`/posts/${r.id}`} className="strong">{r.title}</Link>{r.category && <div className="muted small">{r.category}</div>}</td>
                        <td><PlatformTag platform={r.platform} /></td>
                        <td className="small nowrap">{fmtDate(r.publishedAt)}</td>
                        <td className="num">{fmtNum(r.likes)}</td><td className="num">{fmtNum(r.reposts)}</td><td className="num">{fmtNum(r.replies)}</td>
                        <td className="num strong">{fmtNum(r.engagement)}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </section>
        </>
      )}
    </div>
  );
}
