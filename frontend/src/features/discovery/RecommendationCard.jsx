import { useRef } from 'react';

export default function RecommendationCard({ recommendation, working, onIgnore, onConnect }) {
  const start = useRef(null);
  const { member, details, sharedSkills, educationMatch, experienceMatch, distanceKm } = recommendation;

  function beginSwipe(event) {
    if (working || event.pointerType !== 'touch' || event.target.closest('button, a, summary')) return;
    start.current = { x: event.clientX, y: event.clientY };
  }

  function endSwipe(event) {
    if (!start.current) return;
    const dx = event.clientX - start.current.x;
    const dy = event.clientY - start.current.y;
    start.current = null;
    if (!working && Math.abs(dx) > 80 && Math.abs(dx) > 2 * Math.abs(dy)) {
      if (dx > 0) onConnect();
      else onIgnore();
    }
  }

  return (
    <article className="connection-panel recommendation-card" aria-label={member.displayName}
      onPointerDown={beginSwipe} onPointerUp={endSwipe} onPointerCancel={() => { start.current = null; }}>
      <div className="connection-member">
        {member.avatarUrl
          ? <img className="avatar" src={member.avatarUrl} alt="" />
          : <span className="avatar avatar-placeholder" aria-hidden="true">{member.displayName.charAt(0)}</span>}
        <div>
          <h2>{member.displayName}</h2>
          {member.headline && <p>{member.headline}</p>}
          {(details.city || distanceKm !== null) && <p>{details.city}
            {details.city && distanceKm !== null && ' · '}
            {distanceKm === 0 ? 'Under 3 km away' : distanceKm !== null ? `About ${distanceKm} km away` : ''}
          </p>}
        </div>
      </div>
      <ul className="match-tags" aria-label="Match reasons">
        {sharedSkills > 0 && <li>{sharedSkills} shared {sharedSkills === 1 ? 'skill' : 'skills'}</li>}
        {educationMatch && <li>Similar education</li>}
        {experienceMatch && <li>Similar experience</li>}
        {distanceKm !== null && <li>Within your radius</li>}
      </ul>
      {details.skills.length > 0 && <p className="profile-skill-list"><strong>Skills</strong> · {details.skills.join(', ')}</p>}
      {details.experience.length > 0 && <p>{details.experience[0].role} at {details.experience[0].company}</p>}
      <details>
        <summary>View profile details</summary>
        {details.bio && <p>{details.bio}</p>}
        {details.education.length > 0 && <><h3>Education</h3><ul>
          {details.education.map((entry, index) => <li key={index}>{entry.degree} · {entry.institution}</li>)}
        </ul></>}
        {details.experience.length > 0 && <><h3>Experience</h3><ul>
          {details.experience.map((entry, index) => <li key={index}>{entry.role} · {entry.company}</li>)}
        </ul></>}
        <div className="connection-actions">
          {[[details.website, 'Website'], [details.githubUrl, 'GitHub'], [details.linkedinUrl, 'LinkedIn']]
            .filter(([url]) => url).map(([url, label]) => (
              <a key={label} href={url} target="_blank" rel="noreferrer">{label}</a>
            ))}
        </div>
      </details>
      <div className="connection-actions discovery-card-actions">
        <button className="secondary-button" type="button" disabled={working} onClick={onIgnore}>Ignore</button>
        <button className="button" type="button" disabled={working} onClick={onConnect}>Connect</button>
      </div>
    </article>
  );
}
