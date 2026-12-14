import { useEffect, useRef, useState } from 'react';
import { api, mediaSrc } from '../api.js';
import Alert from './Alert.jsx';

export async function uploadFile(file) {
  const form = new FormData();
  form.append('file', file);
  return api('/api/media', { method: 'POST', body: form });
}

export function MediaThumb({ media, onRemove, index }) {
  return (
    <figure className="media-thumb">
      {media.kind === 'IMAGE'
        ? <img src={mediaSrc(media.url)} alt={media.altText || ''} />
        : <video src={mediaSrc(media.url)} muted preload="metadata" />}
      {index != null && <span className="media-index">{index + 1}</span>}
      {media.kind === 'IMAGE' && !media.altText && <span className="media-noalt" title="No alt text">ALT?</span>}
      {media.kind === 'VIDEO' && <span className="media-kind">▶ Video</span>}
      {onRemove && <button type="button" className="media-remove" onClick={onRemove} aria-label={`Remove ${media.fileName}`}>×</button>}
    </figure>
  );
}

/** Library dialog: pick existing files or upload new ones. */
export default function MediaPicker({ selected, onChange, onClose }) {
  const [library, setLibrary] = useState(null);
  const [error, setError] = useState(null);
  const [busy, setBusy] = useState(false);
  const input = useRef(null);
  const ids = selected.map((m) => m.id);

  useEffect(() => { api('/api/media').then(setLibrary).catch(setError); }, []);

  const toggle = (m) => onChange(ids.includes(m.id) ? selected.filter((s) => s.id !== m.id) : [...selected, m]);
  const upload = async (files) => {
    setBusy(true);
    setError(null);
    try {
      const added = [];
      for (const f of files) added.push(await uploadFile(f));
      setLibrary([...added, ...(library || [])]);
      onChange([...selected, ...added]);
    } catch (err) {
      setError(err);
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="modal-backdrop" onClick={onClose}>
      <div className="modal card" role="dialog" aria-modal="true" aria-label="Choose media" onClick={(e) => e.stopPropagation()}>
        <div className="row-between">
          <h3>Media library</h3>
          <div className="row">
            <input ref={input} type="file" accept="image/jpeg,image/png,image/gif,image/webp,video/mp4,video/quicktime" multiple hidden
                   onChange={(e) => upload([...e.target.files])} />
            <button className="btn btn-small" disabled={busy} onClick={() => input.current.click()}>{busy ? 'Uploading…' : '⬆ Upload'}</button>
            <button className="btn btn-primary btn-small" onClick={onClose}>Done</button>
          </div>
        </div>
        <Alert error={error} />
        {!library ? <p className="muted">Loading…</p> : library.length === 0 ? <p className="muted">No media yet. Upload an image or video.</p> : (
          <div className="media-grid">
            {library.map((m) => (
              <button type="button" key={m.id} className={`media-choice${ids.includes(m.id) ? ' chosen' : ''}`} onClick={() => toggle(m)}
                      aria-pressed={ids.includes(m.id)}>
                <MediaThumb media={m} />
                <span className="small clamp-1">{m.fileName}</span>
                {ids.includes(m.id) && <span className="media-check">✓ {ids.indexOf(m.id) + 1}</span>}
              </button>
            ))}
          </div>
        )}
      </div>
    </div>
  );
}
