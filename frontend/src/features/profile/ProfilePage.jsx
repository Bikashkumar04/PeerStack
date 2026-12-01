import { useEffect, useState } from 'react';
import { api } from '../../lib/api';
import AvatarEditor from './AvatarEditor';
import HistoryEditor from './HistoryEditor';

export default function ProfilePage() {
  const [profile, setProfile] = useState(null);
  const [details, setDetails] = useState(null);
  const [skills, setSkills] = useState('');
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [message, setMessage] = useState('');
  const [attempt, setAttempt] = useState(0);
  const [dirty, setDirty] = useState(false);

  useEffect(() => {
    let active = true;
    setLoading(true);
    setError('');
    api('/profiles/me').then(result => {
      if (!active) return;
      setProfile(result);
      setDetails(result.details);
      setSkills(result.details.skills.join(', '));
    }).catch(failure => { if (active) setError(failure.message); })
      .finally(() => { if (active) setLoading(false); });
    return () => { active = false; };
  }, [attempt]);

  useEffect(() => {
    function warn(event) { event.preventDefault(); event.returnValue = ''; }
    if (dirty) window.addEventListener('beforeunload', warn);
    return () => window.removeEventListener('beforeunload', warn);
  }, [dirty]);

  function update(key, value) {
    setDetails(current => ({ ...current, [key]: value }));
    setDirty(true);
    setMessage('');
  }

  async function save(event) {
    event.preventDefault();
    setBusy(true);
    setError('');
    setMessage('');
    const dates = entries => entries.map(entry => ({ ...entry, endDate: entry.endDate || null }));
    try {
      const result = await api('/profiles/me', { ...details,
        skills: skills.split(',').map(skill => skill.trim()).filter(Boolean),
        education: dates(details.education), experience: dates(details.experience) }, 'PUT');
      setProfile(result);
      setDetails(result.details);
      setSkills(result.details.skills.join(', '));
      setDirty(false);
      setMessage('Your profile has been saved.');
    } catch (failure) {
      setError(failure.message);
    } finally {
      setBusy(false);
    }
  }

  if (loading) return <section className="profile-page"><p role="status">Loading your profile…</p></section>;
  if (!profile) return <section className="profile-page"><p role="alert" className="error">{error}</p>
    <button className="button" onClick={() => setAttempt(value => value + 1)}>Try again</button></section>;

  return (
    <section className="profile-page">
      <div className="profile-heading">
        <p className="eyebrow">Make your introduction</p>
        <h1>Your developer profile</h1>
        <p className="intro">Share what you know, what you are learning, and where you want to go.</p>
      </div>
      <div className="profile-layout">
        <aside className="profile-aside">
          <p className="eyebrow">A good place to start</p>
          <h2>People connect with people.</h2>
          <p>A short introduction and a few skills help others get to know you.</p>
          <p className="hint">Only share details you are comfortable showing to other members when discovery becomes available.</p>
        </aside>
        <div className="profile-card">
          <AvatarEditor profile={profile} onChange={result => setProfile(current => ({
            ...current, avatarUrl: result.avatarUrl,
          }))} />
          <form onSubmit={save}>
            <fieldset className="profile-fields" disabled={busy}>
              <section className="profile-section">
                <h2>About you</h2>
                <label>Display name
                  <input required maxLength={80} autoComplete="name" value={details.displayName}
                    onChange={event => update('displayName', event.target.value)} />
                </label>
                <label>Headline
                  <input maxLength={160} placeholder="Frontend developer · Learning Rust" value={details.headline}
                    onChange={event => update('headline', event.target.value)} />
                </label>
                <label>Bio
                  <textarea rows={5} maxLength={2000} value={details.bio}
                    onChange={event => update('bio', event.target.value)} />
                </label>
                <label>City
                  <input maxLength={100} autoComplete="address-level2" value={details.city}
                    onChange={event => update('city', event.target.value)} />
                </label>
                <p className="hint">Your city is a label. Distance preferences will arrive with discovery.</p>
              </section>
              <section className="profile-section">
                <h2>Skills</h2>
                <label>What do you work with?
                  <input value={skills} placeholder="Java, React, PostgreSQL" aria-describedby="skills-help"
                    onChange={event => { setSkills(event.target.value); setDirty(true); setMessage(''); }} />
                </label>
                <p id="skills-help" className="hint">Separate skills with commas. Up to 30 skills, 50 characters each.</p>
              </section>
              <HistoryEditor kind="education" entries={details.education} onChange={value => update('education', value)} />
              <HistoryEditor kind="experience" entries={details.experience} onChange={value => update('experience', value)} />
              <section className="profile-section">
                <h2>Find you online</h2>
                {[['website', 'Website'], ['githubUrl', 'GitHub'], ['linkedinUrl', 'LinkedIn']].map(([key, label]) => (
                  <label key={key}>{label}
                    <input type="url" maxLength={300} placeholder="https://" value={details[key]}
                      onChange={event => update(key, event.target.value)} />
                  </label>
                ))}
              </section>
              <div className="profile-actions">
                <button className="button" type="submit">{busy ? 'Saving…' : 'Save profile'}</button>
                {dirty && <span className="hint">You have unsaved changes</span>}
              </div>
            </fieldset>
            {message && <p role="status">{message}</p>}
            {error && <p role="alert" className="error">{error}</p>}
          </form>
        </div>
      </div>
    </section>
  );
}
