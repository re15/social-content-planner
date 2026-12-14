import { useEffect, useMemo, useState } from 'react';
import { Link, useNavigate, useParams, useSearchParams } from 'react-router-dom';
import { api, mediaSrc } from '../api.js';
import { useAuth } from '../auth.jsx';
import Alert from '../components/Alert.jsx';
import { PlatformTag, StatusPill } from '../components/Badges.jsx';
import FieldError from '../components/FieldError.jsx';
import MediaPicker, { MediaThumb } from '../components/MediaPicker.jsx';
import {
  composeText, countGraphemes, fmtDateTime, fmtNum, fromLocalInput, PLATFORMS, relative, toLocalInput,
} from '../format.js';

const LIMITS = { BLUESKY: 300, INSTAGRAM: 2200, LINKEDIN: 3000, TIKTOK: 2200, YOUTUBE: 5000 };
const EMPTY = { title: '', caption: '', hashtags: '', platform: 'BLUESKY', category: '', notes: '', status: 'DRAFT' };

function Preview({ platform, text, media, name }) {
  const images = media.filter((m) => m.kind === 'IMAGE');
  return (
    <div className={`preview preview-${platform.toLowerCase()}`}>
      <div className="preview-head">
        <span className="avatar" aria-hidden="true">{name.slice(0, 1)}</span>
        <div><strong>{name}</strong><div className="muted small">now · <PlatformTag platform={platform} /></div></div>
      </div>
      <p className="preview-text">{text ? highlight(text) : <span className="muted">Your caption appears here.</span>}</p>
      {media.length > 0 && (
        <div className={`preview-media n${Math.min(images.length || 1, 4)}`}>
          {(images.length ? images.slice(0, 4) : media.slice(0, 1)).map((m) => (
            m.kind === 'IMAGE' ? <img key={m.id} src={mediaSrc(m.url)} alt={m.altText || ''} />
              : <video key={m.id} src={mediaSrc(m.url)} muted controls preload="metadata" />
          ))}
        </div>
      )}
    </div>
  );
}

/** Links, #tags and @mentions in the preview, like the networks show them. */
function highlight(text) {
  return text.split(/(https?:\/\/[^\s]+|#[\p{L}\p{N}_-]+|@[\w.-]+\.[a-z]{2,})/gu).map((part, i) =>
    /^(https?:|#|@)/.test(part) ? <span key={i} className="preview-link">{part}</span> : part);
}

export default function PostEditorPage() {
  const { id } = useParams();
  const isNew = !id;
  const navigate = useNavigate();
  const [search] = useSearchParams();
  const { user } = useAuth();
  const [post, setPost] = useState(null);
  const [form, setForm] = useState(EMPTY);
  const [media, setMedia] = useState([]);
  const [categories, setCategories] = useState([]);
  const [error, setError] = useState(null);
  const [message, setMessage] = useState(null);
  const [busy, setBusy] = useState(false);
  const [picker, setPicker] = useState(false);
  const [when, setWhen] = useState(() => {
    const date = search.get('date');
    return date ? `${date}T09:00` : toLocalInput(null);
  });
  const [publishedUrl, setPublishedUrl] = useState('');
  const [manual, setManual] = useState({ likes: '', reposts: '', replies: '', quotes: '', impressions: '' });
  const [history, setHistory] = useState([]);

  const load = (p) => {
    setPost(p);
    setForm({ title: p.title, caption: p.caption || '', hashtags: p.hashtags.join(' '), platform: p.platform,
      category: p.category || '', notes: p.notes || '', status: p.status === 'IDEA' ? 'IDEA' : 'DRAFT' });
    setMedia(p.media);
    if (p.scheduledAt) setWhen(toLocalInput(p.scheduledAt));
    if (p.status === 'PUBLISHED') api(`/api/posts/${p.id}/metrics`).then(setHistory).catch(() => {});
  };

  useEffect(() => {
    api('/api/posts/categories').then(setCategories).catch(() => {});
    if (!isNew) api(`/api/posts/${id}`).then(load).catch(setError);
    else { setPost(null); setForm(EMPTY); setMedia([]); }
  }, [id, isNew]);

  const text = useMemo(() => composeText(form.caption, form.hashtags), [form.caption, form.hashtags]);
  const count = countGraphemes(text);
  const limit = LIMITS[form.platform];
  const locked = post && ['PUBLISHED', 'PUBLISHING'].includes(post.status);
  const dirty = post && (form.title !== post.title || form.caption !== (post.caption || '') || form.hashtags !== post.hashtags.join(' ')
    || form.platform !== post.platform || form.category !== (post.category || '') || form.notes !== (post.notes || '')
    || media.map((m) => m.id).join() !== post.media.map((m) => m.id).join());
  const set = (key) => (e) => setForm({ ...form, [key]: e.target.value });

  const run = async (fn, done) => {
    setBusy(true);
    setError(null);
    setMessage(null);
    try {
      const result = await fn();
      if (done) setMessage(done);
      return result;
    } catch (err) {
      setError(err);
      return null;
    } finally {
      setBusy(false);
    }
  };

  const save = async () => {
    const body = { ...form, mediaIds: media.map((m) => m.id) };
    const saved = await run(() => api(isNew ? '/api/posts' : `/api/posts/${id}`, { method: isNew ? 'POST' : 'PUT', body }), 'Saved');
    if (saved) {
      if (isNew) navigate(`/posts/${saved.id}`, { replace: true });
      else load(saved);
    }
    return saved;
  };
  const action = async (path, body, done) => {
    if (dirty) { const saved = await save(); if (!saved) return; }
    const result = await run(() => api(`/api/posts/${post.id}/${path}`, { method: 'POST', body }), done);
    if (result) load(result);
  };
  const remove = async () => {
    if (!window.confirm(`Delete "${post.title}"? This can't be undone.`)) return;
    const ok = await run(async () => { await api(`/api/posts/${post.id}`, { method: 'DELETE' }); return true; });
    if (ok) navigate('/posts');
  };
  const duplicate = async () => {
    const copy = await run(() => api(`/api/posts/${post.id}/duplicate`, { method: 'POST' }));
    if (copy) navigate(`/posts/${copy.id}`);
  };
  const addMetrics = async (e) => {
    e.preventDefault();
    const n = (v) => (v === '' ? 0 : Number(v));
    const body = { likes: n(manual.likes), reposts: n(manual.reposts), replies: n(manual.replies), quotes: n(manual.quotes),
      impressions: manual.impressions === '' ? null : Number(manual.impressions) };
    if (await run(() => api(`/api/posts/${post.id}/metrics`, { method: 'POST', body }), 'Numbers saved')) {
      setManual({ likes: '', reposts: '', replies: '', quotes: '', impressions: '' });
      api(`/api/posts/${post.id}`).then(load);
    }
  };

  if (!isNew && !post && !error) return <div className="page-loading">Loading…</div>;
  if (!isNew && !post) return <Alert error={error} />;
  const issues = post && !dirty ? post.issues : [];
  const errors = issues.filter((i) => i.level === 'ERROR');

  return (
    <div className="stack-lg">
      <div className="page-head">
        <div>
          <Link to="/posts" className="small">← All posts</Link>
          <h1>{isNew ? 'New post' : post.title}</h1>
          {post && (
            <div className="row wrap">
              <StatusPill status={post.status} />
              {post.scheduledAt && post.status !== 'PUBLISHED' && <span className="muted small">for {fmtDateTime(post.scheduledAt)} ({relative(post.scheduledAt)})</span>}
              {post.publishedAt && <span className="muted small">published {fmtDateTime(post.publishedAt)}</span>}
              {post.externalUrl && <a href={post.externalUrl} target="_blank" rel="noreferrer" className="small">View post ↗</a>}
            </div>
          )}
        </div>
        {post && (
          <div className="row">
            <button className="btn btn-small" onClick={duplicate} disabled={busy}>Duplicate</button>
            <button className="btn btn-small btn-danger-ghost" onClick={remove} disabled={busy || post.status === 'PUBLISHING'}>Delete</button>
          </div>
        )}
      </div>

      {post?.status === 'FAILED' && <Alert>Publishing failed: {post.publishError}</Alert>}
      {post?.dueForManualPosting && (
        <Alert kind="warning">⏰ It's time to post this on {PLATFORMS.find((p) => p.value === post.platform).label}. Copy the caption, post it, then click <strong>Mark as published</strong>.</Alert>
      )}
      <Alert error={error && !Object.keys(error.fieldErrors || {}).length ? error : null} />
      {message && <Alert kind="success">{message}</Alert>}

      <div className="grid-detail">
        <section className="card stack">
          <fieldset disabled={locked} className="stack plain">
            <div className="grid-form">
              <label className="span-2">Title (only you see this)
                <input value={form.title} onChange={set('title')} required maxLength={200} placeholder="e.g. Watering tips carousel" />
                <FieldError error={error} field="title" />
              </label>
              <label>Platform
                <select value={form.platform} onChange={set('platform')}>
                  {PLATFORMS.map((p) => <option key={p.value} value={p.value}>{p.label}{p.auto ? ' (auto-publish)' : ''}</option>)}
                </select>
              </label>
            </div>
            <label>Caption
              <textarea rows={7} value={form.caption} onChange={set('caption')} maxLength={10000} />
            </label>
            <div className="row-between small">
              <span className="muted">Hashtags not already in the caption are added at the end.</span>
              {limit && (
                <span className={count > limit ? 'text-over' : count > limit * 0.9 ? 'warning-text' : 'muted'} aria-live="polite">
                  {fmtNum(count)} / {fmtNum(limit)} characters
                </span>
              )}
            </div>
            {limit && <div className="meter" aria-hidden="true"><div className={`meter-bar${count > limit ? ' over' : ''}`} style={{ width: `${Math.min(100, (count / limit) * 100)}%` }} /></div>}
            <div className="grid-2">
              <label>Hashtags
                <input value={form.hashtags} onChange={set('hashtags')} placeholder="plantcare houseplants" maxLength={1000} />
              </label>
              <label>Category
                <input value={form.category} onChange={set('category')} list="categories" maxLength={60} placeholder="e.g. Tips" />
                <datalist id="categories">{categories.map((c) => <option key={c} value={c} />)}</datalist>
              </label>
            </div>
            <div className="stack-sm">
              <div className="row-between">
                <span className="label">Media <span className="muted small">({media.length})</span></span>
                <button type="button" className="btn btn-small" onClick={() => setPicker(true)}>+ Add from library</button>
              </div>
              {media.length > 0 && (
                <div className="row wrap">
                  {media.map((m, i) => <MediaThumb key={m.id} media={m} index={i} onRemove={locked ? null : () => setMedia(media.filter((x) => x.id !== m.id))} />)}
                </div>
              )}
            </div>
            <label>Notes (private)
              <textarea rows={2} value={form.notes} onChange={set('notes')} maxLength={5000} />
            </label>
            {(isNew || ['IDEA', 'DRAFT', 'FAILED'].includes(post?.status)) && (
              <label className="checkbox"><input type="checkbox" checked={form.status === 'IDEA'}
                onChange={(e) => setForm({ ...form, status: e.target.checked ? 'IDEA' : 'DRAFT' })} />Keep as an idea (not ready yet)</label>
            )}
          </fieldset>
          {!locked && (
            <div className="row-end">
              <button className="btn btn-primary" onClick={save} disabled={busy || !form.title.trim()}>{isNew ? 'Create' : dirty ? 'Save changes' : 'Saved'}</button>
            </div>
          )}
        </section>

        <aside className="stack">
          <section className="card stack">
            <h3>Preview</h3>
            <Preview platform={form.platform} text={text} media={media} name={user?.displayName || 'You'} />
            {issues.length > 0 && (
              <ul className="issues">
                {issues.map((i) => (
                  <li key={i.message} className={i.level === 'ERROR' ? 'issue-error' : 'issue-warning'}>
                    <span aria-hidden="true">{i.level === 'ERROR' ? '⛔' : '⚠'}</span> {i.message}
                  </li>
                ))}
              </ul>
            )}
            {post && !dirty && !issues.length && !locked && <p className="text-good small">✓ Ready for {PLATFORMS.find((p) => p.value === post.platform).label}</p>}
          </section>

          {post && !locked && (
            <section className="card stack">
              <h3>{post.status === 'SCHEDULED' ? 'Scheduled' : 'Schedule'}</h3>
              <label>Date and time
                <input type="datetime-local" value={when} onChange={(e) => setWhen(e.target.value)} />
              </label>
              <div className="row wrap">
                <button className="btn btn-primary btn-small" disabled={busy || errors.length > 0 || !when}
                        onClick={() => action('schedule', { scheduledAt: fromLocalInput(when) }, 'Scheduled')}>
                  {post.status === 'SCHEDULED' ? 'Reschedule' : 'Schedule'}
                </button>
                {post.status === 'SCHEDULED' && <button className="btn btn-small" disabled={busy} onClick={() => action('unschedule', undefined, 'Moved back to drafts')}>Unschedule</button>}
                {post.platform === 'BLUESKY' && (
                  <button className="btn btn-small" disabled={busy || errors.length > 0}
                          onClick={() => window.confirm('Publish to Bluesky now?') && action('publish-now', undefined, 'Published to Bluesky')}>
                    🦋 Publish now
                  </button>
                )}
              </div>
              {post.platform === 'BLUESKY'
                ? <p className="muted small">Published automatically at this time from your connected Bluesky account.</p>
                : <p className="muted small">{PLATFORMS.find((p) => p.value === post.platform).label} is posted by hand: you'll get a reminder when it's time.</p>}
              {post.platform !== 'BLUESKY' && (
                <details>
                  <summary className="small">Already posted it?</summary>
                  <div className="stack-sm" style={{ marginTop: 8 }}>
                    <input type="url" placeholder="Link to the post (optional)" value={publishedUrl} onChange={(e) => setPublishedUrl(e.target.value)} />
                    <FieldError error={error} field="url" />
                    <button className="btn btn-small align-start" disabled={busy}
                            onClick={() => action('mark-published', { url: publishedUrl }, 'Marked as published')}>✓ Mark as published</button>
                  </div>
                </details>
              )}
            </section>
          )}

          {post?.status === 'PUBLISHED' && (
            <section className="card stack">
              <h3>Performance</h3>
              {post.metrics ? (
                <div className="metric-row">
                  <div><span className="tile-value">{fmtNum(post.metrics.likes)}</span><span className="tile-label">Likes</span></div>
                  <div><span className="tile-value">{fmtNum(post.metrics.reposts)}</span><span className="tile-label">Reposts</span></div>
                  <div><span className="tile-value">{fmtNum(post.metrics.replies)}</span><span className="tile-label">Replies</span></div>
                  {post.metrics.impressions != null && <div><span className="tile-value">{fmtNum(post.metrics.impressions)}</span><span className="tile-label">Views</span></div>}
                </div>
              ) : <p className="muted small">No numbers yet.</p>}
              {post.metrics && <p className="muted small">Updated {relative(post.metrics.capturedAt)} · {post.metrics.source === 'BLUESKY' ? 'from Bluesky' : 'entered by hand'} · {history.length} snapshot{history.length === 1 ? '' : 's'}</p>}
              {post.platform === 'BLUESKY' && post.externalUrl?.includes('bsky.app')
                ? <p className="muted small">Bluesky numbers refresh automatically for 30 days.</p>
                : (
                  <form className="stack-sm" onSubmit={addMetrics}>
                    <span className="small strong">Enter the latest numbers</span>
                    <div className="grid-metrics">
                      {['likes', 'reposts', 'replies', 'impressions'].map((k) => (
                        <label key={k} className="small">{k === 'reposts' ? 'Shares' : k === 'impressions' ? 'Views' : k[0].toUpperCase() + k.slice(1)}
                          <input type="number" min="0" value={manual[k]} onChange={(e) => setManual({ ...manual, [k]: e.target.value })} />
                        </label>
                      ))}
                    </div>
                    <button className="btn btn-small align-start" disabled={busy}>Save numbers</button>
                  </form>
                )}
            </section>
          )}
        </aside>
      </div>
      {picker && <MediaPicker selected={media} onChange={setMedia} onClose={() => setPicker(false)} />}
    </div>
  );
}
