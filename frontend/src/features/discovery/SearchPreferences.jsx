import { useState } from 'react';
import { api } from '../../lib/api';
import { cities } from './cities';

export default function SearchPreferences({ preferences, onSaved, onChange, working }) {
  const [mode, setMode] = useState(preferences.mode);
  const [radius, setRadius] = useState(preferences.radiusKm);
  const [discoverable, setDiscoverable] = useState(preferences.discoverable);
  const [city, setCity] = useState('');
  const [location, setLocation] = useState(null);
  const [locating, setLocating] = useState(false);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState('');
  const [status, setStatus] = useState('');
  const disabled = saving || locating || working;

  function selectCity(event) {
    const value = event.target.value;
    setCity(value);
    setError('');
    const picked = cities.find(([name]) => name === value);
    setLocation(picked ? { latitude: picked[1], longitude: picked[2] } : null);
    setStatus(picked ? 'City selected. Save to apply.' : '');
  }

  function locate() {
    if (!navigator.geolocation) {
      setError('Device location is unavailable. Choose a city instead.');
      return;
    }
    setLocating(true);
    setError('');
    setStatus('');
    navigator.geolocation.getCurrentPosition(({ coords }) => {
      setCity('');
      setLocation({
        latitude: Math.round(coords.latitude * 20) / 20,
        longitude: Math.round(coords.longitude * 20) / 20,
      });
      setLocating(false);
      setStatus('Approximate device location selected. Save to apply.');
    }, () => {
      setLocating(false);
      setError('Could not get your location. Allow access in your browser or choose a city.');
    }, { enableHighAccuracy: false, timeout: 10000 });
  }

  async function save(event) {
    event.preventDefault();
    await persist('PUT', '/discovery/preferences', { mode, radiusKm: radius, discoverable, location });
  }

  async function persist(method, url, body) {
    setSaving(true);
    onChange(true);
    setError('');
    setStatus('');
    try {
      const updated = await api(url, body, method);
      setMode(updated.mode);
      setRadius(updated.radiusKm);
      setDiscoverable(updated.discoverable);
      setLocation(null);
      setCity('');
      onSaved(updated);
      setStatus(method === 'DELETE' ? 'Location cleared.' : 'Preferences saved.');
    } catch (failure) {
      setError(failure.message);
    } finally {
      setSaving(false);
      onChange(false);
    }
  }

  return (
    <form className="connection-panel discovery-settings" aria-label="Search preferences" onSubmit={save}>
      <h2>Search preferences</h2>
      <fieldset disabled={disabled}>
        <legend>Search area</legend>
        <label><input type="radio" name="discovery-mode" checked={mode === 'ANYWHERE'}
          onChange={() => setMode('ANYWHERE')} /> Anywhere</label>
        <label><input type="radio" name="discovery-mode" checked={mode === 'NEARBY'}
          onChange={() => setMode('NEARBY')} /> Nearby</label>
        {mode === 'NEARBY' && <label className="discovery-field">Radius · {radius} km
          <input type="range" min="5" max="100" value={radius} onChange={event => setRadius(Number(event.target.value))} />
        </label>}
      </fieldset>
      <label className="discovery-field">Choose a city
        <select value={city} onChange={selectCity} disabled={disabled}>
          <option value="">Select a city</option>
          {cities.map(([name]) => <option key={name}>{name}</option>)}
        </select>
      </label>
      <div className="connection-actions">
        <button className="secondary-button" type="button" disabled={disabled} onClick={locate}>
          {locating ? 'Getting location…' : 'Use device location'}
        </button>
        {(preferences.hasLocation || location) && <button type="button" className="text-button"
          disabled={disabled} onClick={() => {
            if (preferences.hasLocation) persist('DELETE', '/discovery/location');
            else {
              setLocation(null);
              setCity('');
              setStatus('Selection cleared.');
            }
          }}>Clear location</button>}
      </div>
      <p className="hint">{preferences.hasLocation ? 'An approximate location is saved.' : 'No location is saved.'}</p>
      <label><input type="checkbox" checked={discoverable} disabled={disabled}
        onChange={event => setDiscoverable(event.target.checked)} /> Show my profile in Discover</label>
      <p className="hint">When enabled, verified members can see your profile details. Nearby searches use an approximate location and show rounded distance.</p>
      <button className="button" type="submit" disabled={disabled}>{saving ? 'Saving…' : 'Save preferences'}</button>
      {status && <p role="status">{status}</p>}
      {error && <p className="error" role="alert">{error}</p>}
    </form>
  );
}
