import { useEffect, useState } from 'react';
import { api } from '../api.js';
import { useAuth } from '../auth.jsx';
import Alert from '../components/Alert.jsx';
import FieldError from '../components/FieldError.jsx';
import { fmtDate } from '../format.js';

export default function SettingsPage() {
  const { user, setUser } = useAuth();
  const [profile, setProfile] = useState({ displayName: user.displayName, emailReminders: user.emailReminders });
  const [bluesky, setBluesky] = useState(null);
  const [connect, setConnect] = useState({ handle: '', appPassword: '' });
  const [error, setError] = useState(null);
  const [message, setMessage] = useState(null);
  const [busy, setBusy] = useState(false);

  useEffect(() => { api('/api/integrations/bluesky').then(setBluesky).catch(setError); }, []);

  const run = async (fn, done) => {
    setBusy(true); setError(null); setMessage(null);
    try { await fn(); setMessage(done); } catch (e) { setError(e); } finally { setBusy(false); }
  };

  return (
    <div className="stack-lg narrow">
      <h1>Settings</h1>
      <Alert error={error && !Object.keys(error.fieldErrors || {}).length ? error : null} />
      {message && <Alert kind="success">{message}</Alert>}

      <section className="card stack">
        <h3>Profile</h3>
        <label>Name shown in previews
          <input value={profile.displayName} maxLength={100} onChange={(e) => setProfile({ ...profile, displayName: e.target.value })} />
          <FieldError error={error} field="displayName" />
        </label>
        <label className="checkbox">
          <input type="checkbox" checked={profile.emailReminders} onChange={(e) => setProfile({ ...profile, emailReminders: e.target.checked })} />
          <span>Email me when a post for Instagram, LinkedIn, TikTok or YouTube is due, so I can post it by hand
            <span className="block muted small">Sent to {user.email}. Needs SMTP to be configured on the server.</span></span>
        </label>
        <button className="btn btn-primary align-start" disabled={busy}
                onClick={() => run(async () => setUser(await api('/api/auth/me', { method: 'PATCH', body: profile })), 'Profile saved')}>Save</button>
      </section>

      <section className="card stack">
        <div className="row-between">
          <h3>🦋 Bluesky</h3>
          {bluesky?.connected && <span className="badge badge-ok">✓ Connected</span>}
        </div>
        {!bluesky ? <p className="muted">Loading…</p> : bluesky.connected ? (
          <>
            <p>Connected as <strong>@{bluesky.handle}</strong> since {fmtDate(bluesky.connectedAt)}. Scheduled Bluesky posts are published automatically,
              and their likes, reposts and replies are collected for 30 days.</p>
            <div className="row">
              <button className="btn btn-small" disabled={busy}
                      onClick={() => run(async () => { const r = await api('/api/metrics/refresh', { method: 'POST' }); setMessage(`Updated numbers for ${r.updated} post(s)`); }, null)}>
                Refresh numbers now
              </button>
              <button className="btn btn-small btn-danger-ghost" disabled={busy}
                      onClick={() => window.confirm('Disconnect Bluesky? Scheduled Bluesky posts will wait until you reconnect.')
                        && run(async () => { await api('/api/integrations/bluesky', { method: 'DELETE' }); setBluesky({ connected: false }); }, 'Disconnected')}>
                Disconnect
              </button>
            </div>
          </>
        ) : (
          <form className="stack" onSubmit={(e) => { e.preventDefault(); run(async () => { setBluesky(await api('/api/integrations/bluesky', { method: 'POST', body: connect })); setConnect({ handle: '', appPassword: '' }); }, 'Bluesky connected'); }}>
            <p className="muted small">Use an <strong>app password</strong>, not your main password: in Bluesky go to
              Settings → Privacy and security → App passwords. It's used once to sign in and never stored; only the
              session tokens are kept, encrypted.</p>
            <div className="grid-2">
              <label>Handle<input value={connect.handle} onChange={(e) => setConnect({ ...connect, handle: e.target.value })} placeholder="you.bsky.social" required /></label>
              <label>App password<input type="password" value={connect.appPassword} onChange={(e) => setConnect({ ...connect, appPassword: e.target.value })}
                                        placeholder="xxxx-xxxx-xxxx-xxxx" required autoComplete="off" /></label>
            </div>
            <button className="btn btn-primary align-start" disabled={busy}>Connect Bluesky</button>
          </form>
        )}
      </section>

      <section className="card stack">
        <h3>Other platforms</h3>
        <p className="muted small">Instagram, LinkedIn, TikTok and YouTube only allow automatic posting for approved business apps, so
          posts for them are planned and checked here, you get a reminder at the scheduled time, and you post them by hand.
          After marking a post published you can enter its numbers to include it in reports.</p>
      </section>
    </div>
  );
}
