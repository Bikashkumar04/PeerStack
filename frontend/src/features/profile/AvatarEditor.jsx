import { useState } from 'react';
import { api } from '../../lib/api';

export default function AvatarEditor({ profile, onChange }) {
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState('');
  const [error, setError] = useState('');

  async function upload(event) {
    const file = event.target.files[0];
    event.target.value = '';
    if (!file) return;
    if (!['image/jpeg', 'image/png'].includes(file.type) || file.size > 5 * 1024 * 1024) {
      setError('Choose a PNG or JPEG smaller than 5 MB.');
      return;
    }
    const body = new FormData();
    body.append('file', file);
    await change(body, 'POST');
  }

  async function change(body, method) {
    setBusy(true);
    setError('');
    setMessage('');
    try {
      const updated = await api('/profiles/me/avatar', body, method);
      onChange(updated);
      setMessage(method === 'DELETE' ? 'Photo removed.' : 'Photo updated.');
    } catch (failure) {
      setError(failure.message);
    } finally {
      setBusy(false);
    }
  }

  return (
    <section className="profile-section avatar-editor" aria-label="Profile photo" aria-busy={busy}>
      {profile.avatarUrl ? <img className="avatar" src={profile.avatarUrl} alt="Your profile" /> :
        <span className="avatar avatar-placeholder" aria-hidden="true">{profile.details.displayName.trim().charAt(0).toUpperCase() || 'P'}</span>}
      <div>
        <h2>Profile photo</h2>
        <p className="hint">PNG or JPEG, up to 5 MB and 4096 pixels per side.</p>
        <label className="upload-label">Choose a photo
          <input type="file" accept="image/png,image/jpeg" disabled={busy} onChange={upload} />
        </label>
        {profile.avatarUrl && <button type="button" className="text-button" disabled={busy}
          onClick={() => change(undefined, 'DELETE')}>Remove photo</button>}
        {busy && <p role="status">Updating photo…</p>}
        {message && <p role="status">{message}</p>}
        {error && <p className="error" role="alert">{error}</p>}
      </div>
    </section>
  );
}
