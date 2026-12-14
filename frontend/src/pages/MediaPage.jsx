import { useEffect, useRef, useState } from 'react';
import { api } from '../api.js';
import Alert from '../components/Alert.jsx';
import { MediaThumb, uploadFile } from '../components/MediaPicker.jsx';
import { fmtDate } from '../format.js';

const size = (b) => (b > 1048576 ? `${(b / 1048576).toFixed(1)} MB` : `${Math.round(b / 1024)} KB`);

function MediaCard({ media, onSaved, onDeleted, setError }) {
  const [alt, setAlt] = useState(media.altText || '');
  const [saving, setSaving] = useState(false);
  const changed = alt !== (media.altText || '');

  const save = async () => {
    setSaving(true);
    try { onSaved(await api(`/api/media/${media.id}`, { method: 'PATCH', body: { altText: alt } })); } catch (e) { setError(e); } finally { setSaving(false); }
  };
  const remove = async () => {
    if (!window.confirm(`Delete ${media.fileName}?`)) return;
    try { await api(`/api/media/${media.id}`, { method: 'DELETE' }); onDeleted(media.id); } catch (e) { setError(e); }
  };

  return (
    <div className="card media-card">
      <MediaThumb media={media} />
      <div className="stack-xs">
        <span className="strong small clamp-1" title={media.fileName}>{media.fileName}</span>
        <span className="muted small">
          {media.width ? `${media.width}×${media.height} · ` : ''}{size(media.sizeBytes)} · {fmtDate(media.createdAt)}
        </span>
        <span className="small">{media.usedIn ? `Used in ${media.usedIn} post${media.usedIn === 1 ? '' : 's'}` : <span className="muted">Not used yet</span>}</span>
      </div>
      {media.kind === 'IMAGE' && (
        <label className="small">Alt text
          <textarea rows={2} value={alt} maxLength={1000} onChange={(e) => setAlt(e.target.value)}
                    placeholder="Describe the image for people using screen readers" />
        </label>
      )}
      <div className="row-between">
        <button className="btn btn-small btn-danger-ghost" onClick={remove} disabled={media.usedIn > 0}
                title={media.usedIn > 0 ? 'Remove it from its posts first' : ''}>Delete</button>
        {changed && <button className="btn btn-small btn-primary" onClick={save} disabled={saving}>Save alt text</button>}
      </div>
    </div>
  );
}

export default function MediaPage() {
  const [items, setItems] = useState(null);
  const [error, setError] = useState(null);
  const [busy, setBusy] = useState(false);
  const [over, setOver] = useState(false);
  const input = useRef(null);

  useEffect(() => { api('/api/media').then(setItems).catch(setError); }, []);

  const upload = async (files) => {
    setBusy(true);
    setError(null);
    try {
      for (const f of files) {
        const m = await uploadFile(f);
        setItems((list) => [m, ...(list || [])]);
      }
    } catch (e) {
      setError(e);
    } finally {
      setBusy(false);
    }
  };

  const missingAlt = items?.filter((m) => m.kind === 'IMAGE' && !m.altText).length || 0;

  return (
    <div className="stack-lg">
      <div className="page-head">
        <div>
          <h1>Media library</h1>
          <p className="muted small">JPEG, PNG, GIF and WebP images up to 10 MB; MP4 and MOV videos up to 25 MB.</p>
        </div>
      </div>
      <div className={`dropzone${over ? ' over' : ''}`}
           onDragOver={(e) => { e.preventDefault(); setOver(true); }} onDragLeave={() => setOver(false)}
           onDrop={(e) => { e.preventDefault(); setOver(false); upload([...e.dataTransfer.files]); }}>
        <input ref={input} type="file" multiple hidden accept="image/jpeg,image/png,image/gif,image/webp,video/mp4,video/quicktime"
               onChange={(e) => upload([...e.target.files])} />
        <p>{busy ? 'Uploading…' : 'Drop files here or'}</p>
        <button className="btn btn-primary btn-small" onClick={() => input.current.click()} disabled={busy}>Choose files</button>
      </div>
      <Alert error={error} />
      {missingAlt > 0 && <Alert kind="warning">{missingAlt} image{missingAlt === 1 ? ' has' : 's have'} no alt text. Alt text makes your posts accessible, and Bluesky shows it to screen-reader users.</Alert>}
      {items && items.length === 0 && <p className="muted center">No media yet.</p>}
      <div className="media-library">
        {items?.map((m) => (
          <MediaCard key={m.id} media={m} setError={setError}
                     onSaved={(u) => setItems(items.map((x) => (x.id === u.id ? u : x)))}
                     onDeleted={(id) => setItems(items.filter((x) => x.id !== id))} />
        ))}
      </div>
    </div>
  );
}
