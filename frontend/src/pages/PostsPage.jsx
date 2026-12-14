import { useEffect, useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { api, mediaSrc, qs } from '../api.js';
import Alert from '../components/Alert.jsx';
import { PlatformTag, StatusPill } from '../components/Badges.jsx';
import { fmtDateTime, fmtNum, PLATFORMS, STATUSES } from '../format.js';

export default function PostsPage() {
  const [params, setParams] = useSearchParams();
  const [posts, setPosts] = useState(null);
  const [categories, setCategories] = useState([]);
  const [error, setError] = useState(null);
  const [q, setQ] = useState(params.get('q') || '');
  const filter = { status: params.get('status') || '', platform: params.get('platform') || '', category: params.get('category') || '', q: params.get('q') || '' };

  useEffect(() => { api('/api/posts/categories').then(setCategories).catch(() => {}); }, []);
  useEffect(() => {
    const t = setTimeout(() => api(`/api/posts?${qs(filter)}`).then(setPosts).catch(setError), 0);
    return () => clearTimeout(t);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [params]);
  useEffect(() => {
    const t = setTimeout(() => { if (q !== filter.q) update('q', q); }, 300);
    return () => clearTimeout(t);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [q]);

  const update = (key, value) => {
    const next = new URLSearchParams(params);
    if (value) next.set(key, value); else next.delete(key);
    setParams(next, { replace: true });
  };

  return (
    <div className="stack-lg">
      <div className="page-head">
        <div><h1>Posts</h1><p className="muted small">{posts ? `${posts.length} post${posts.length === 1 ? '' : 's'}` : ' '}</p></div>
        <Link to="/posts/new" className="btn btn-primary">+ New post</Link>
      </div>
      <div className="card filters">
        <input type="search" placeholder="Search title, caption or hashtag…" value={q} onChange={(e) => setQ(e.target.value)} aria-label="Search" />
        <select value={filter.status} onChange={(e) => update('status', e.target.value)} aria-label="Status">
          <option value="">All statuses</option>
          {STATUSES.map((s) => <option key={s.value} value={s.value}>{s.label}</option>)}
        </select>
        <select value={filter.platform} onChange={(e) => update('platform', e.target.value)} aria-label="Platform">
          <option value="">All platforms</option>
          {PLATFORMS.map((p) => <option key={p.value} value={p.value}>{p.label}</option>)}
        </select>
        <select value={filter.category} onChange={(e) => update('category', e.target.value)} aria-label="Category">
          <option value="">All categories</option>
          {categories.map((c) => <option key={c}>{c}</option>)}
        </select>
      </div>
      <Alert error={error} />
      {posts && posts.length === 0 && (
        <div className="card empty"><p className="muted">No posts match.</p><Link to="/posts/new" className="btn btn-primary">Write one</Link></div>
      )}
      {posts && posts.length > 0 && (
        <div className="card table-card table-scroll-x">
          <table className="table">
            <thead><tr><th>Post</th><th>Platform</th><th>Status</th><th>When</th><th>Category</th><th className="num">Engagement</th></tr></thead>
            <tbody>
              {posts.map((p) => (
                <tr key={p.id}>
                  <td>
                    <div className="row">
                      {p.media[0] && p.media[0].kind === 'IMAGE' && <img className="thumb-sm" src={mediaSrc(p.media[0].url)} alt="" />}
                      <div className="stack-xs">
                        <Link to={`/posts/${p.id}`} className="strong">{p.title}</Link>
                        <span className="muted small clamp-1">{p.caption}</span>
                      </div>
                    </div>
                  </td>
                  <td><PlatformTag platform={p.platform} /></td>
                  <td>
                    <StatusPill status={p.status} />
                    {p.issues.some((i) => i.level === 'ERROR') && p.status !== 'PUBLISHED' && <span className="flag flag-overdue inline-flag" title={p.issues.map((i) => i.message).join('\n')}>⚠ Fix needed</span>}
                  </td>
                  <td className="nowrap small">{fmtDateTime(p.publishedAt || p.scheduledAt)}</td>
                  <td className="small">{p.category || <span className="muted">—</span>}</td>
                  <td className="num">{fmtNum(p.metrics?.engagement)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </div>
  );
}
