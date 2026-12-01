import { useEffect, useState } from 'react';
import { api } from '../../lib/api';
import RecommendationCard from './RecommendationCard';
import SearchPreferences from './SearchPreferences';

const groups = [
  { name: 'All matches', includes: () => true },
  { name: 'Shared skills', includes: match => match.sharedSkills > 0 },
  { name: 'Nearby', includes: match => match.distanceKm !== null },
  { name: 'Similar education', includes: match => match.educationMatch },
];

export default function DiscoveryPage({ user }) {
  const [preferences, setPreferences] = useState(null);
  const [matches, setMatches] = useState(null);
  const [group, setGroup] = useState(0);
  const [refresh, setRefresh] = useState(0);
  const [working, setWorking] = useState(false);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');

  useEffect(() => {
    if (!user.emailVerified) return;
    let active = true;
    api('/discovery/preferences')
      .then(result => { if (active) setPreferences(result); })
      .catch(failure => { if (active) setError(failure.message); });
    return () => { active = false; };
  }, [user.emailVerified, refresh]);

  useEffect(() => {
    if (!preferences) return;
    let active = true;
    api('/discovery/recommendations')
      .then(result => { if (active) setMatches(result); })
      .catch(failure => { if (active) setError(failure.message); });
    return () => { active = false; };
  }, [preferences]);

  function applyPreferences(update) {
    setError('');
    setNotice('');
    setMatches(null);
    setGroup(0);
    setPreferences(update);
  }

  async function act(memberId, connect) {
    setWorking(true);
    setError('');
    setNotice('');
    try {
      if (connect) await api('/connections', { recipientId: memberId });
      else await api('/discovery/ignores/' + memberId, undefined, 'PUT');
      setNotice(connect ? 'Connection request sent.' : 'Profile hidden.');
      const remaining = matches.filter(match => match.member.userId !== memberId);
      setMatches(remaining.length ? remaining : null);
      if (!remaining.length) setRefresh(value => value + 1);
    } catch (failure) {
      setError(failure.message);
    } finally {
      setWorking(false);
    }
  }

  const match = matches?.find(groups[group].includes);

  return (
    <section className="profile-page" id="discover">
      <div className="profile-heading"><h1>Discover developers</h1></div>
      {!user.emailVerified ? <p>Verify your email to find and connect with other developers. <a href="#account">Account settings</a></p> :
        <div className="discovery-layout">
          {preferences && <SearchPreferences preferences={preferences} onSaved={applyPreferences} onChange={setSaving} working={working} />}
          <section aria-label="Recommendations">
            {preferences && <div className="connection-tabs discovery-groups" aria-label="Match groups">
              {groups.map(({ name }, index) => <button key={name} type="button" className="secondary-button"
                aria-pressed={group === index} disabled={working} onClick={() => setGroup(index)}>{name}</button>)}
            </div>}
            {notice && <p role="status">{notice}</p>}
            {error && <div className="discovery-message">
              <p className="error" role="alert">{error}</p>
              {!match && <button type="button" className="secondary-button" onClick={() => {
                setError('');
                setRefresh(value => value + 1);
              }}>Try again</button>}
              {match && <p className="hint"><a href="#profile">Edit your profile</a> · <a href="#connections">Check requests</a></p>}
            </div>}
            {match && <RecommendationCard key={match.member.userId} recommendation={match} working={working || saving}
              onIgnore={() => act(match.member.userId, false)} onConnect={() => act(match.member.userId, true)} />}
            {matches === null && !error && <p role="status">Loading recommendations…</p>}
            {matches && !match && <div className="connection-panel">
              <p>{group !== 0 ? 'No loaded profiles in this group.' : 'No profiles match your preferences yet.'}</p>
              {group !== 0
                ? <button type="button" className="secondary-button" onClick={() => setGroup(0)}>Show all matches</button>
                : <button type="button" className="secondary-button" onClick={() => {
                  setMatches(null);
                  setRefresh(value => value + 1);
                }}>Refresh matches</button>}
            </div>}
          </section>
        </div>}
    </section>
  );
}
