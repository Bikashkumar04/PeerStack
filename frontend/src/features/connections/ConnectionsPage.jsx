import { useEffect, useState } from 'react';
import { api } from '../../lib/api';

const views = [
  { id: 'INCOMING', label: 'Incoming', empty: 'No incoming requests.' },
  { id: 'OUTGOING', label: 'Sent', empty: 'No sent requests waiting for a response.' },
  { id: 'ACCEPTED', label: 'Accepted', empty: 'No accepted connections yet.' },
];

function MemberCard({ member }) {
  return <div className="connection-member">
    {member.avatarUrl
      ? <img className="connection-avatar" src={member.avatarUrl} alt="" />
      : <span className="connection-avatar avatar-placeholder" aria-hidden="true">{member.displayName.charAt(0)}</span>}
    <div>
      <strong>{member.displayName}</strong>
      {member.headline && <p>{member.headline}</p>}
    </div>
  </div>;
}

function ConnectLink({ memberId, onSent }) {
  const valid = /^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i.test(memberId);
  const [preview, setPreview] = useState(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [sending, setSending] = useState(false);
  const [sent, setSent] = useState(false);
  const [retry, setRetry] = useState(0);

  useEffect(() => {
    let active = true;
    if (!valid) return;
    api('/connections/preview/' + encodeURIComponent(memberId))
      .then(member => { if (active) setPreview(member); })
      .catch(failure => { if (active) setError(failure.message); })
      .finally(() => { if (active) setLoading(false); });
    return () => { active = false; };
  }, [memberId, retry, valid]);

  async function send() {
    setSending(true);
    setError('');
    try {
      await api('/connections', { recipientId: memberId });
      setSent(true);
      onSent();
    } catch (failure) {
      setError(failure.message);
    } finally {
      setSending(false);
    }
  }

  if (!valid) return <p className="error" role="alert">This connection link is invalid.</p>;

  return <section className="connection-panel" aria-label="Connection link">
    <h2>Connect with a member</h2>
    {loading && <p role="status">Loading member…</p>}
    {preview && <MemberCard member={preview} />}
    {preview && !sent && <button className="button" type="button" disabled={sending} onClick={send}>
      {sending ? 'Sending…' : 'Send connection request'}
    </button>}
    {sent && <p role="status">Request sent.</p>}
    {error && <p className="error" role="alert">{error}</p>}
    {error && !preview && <button className="secondary-button" type="button" onClick={() => {
      setLoading(true);
      setError('');
      setRetry(value => value + 1);
    }}>Try again</button>}
  </section>;
}

export default function ConnectionsPage({ user, memberId }) {
  const [view, setView] = useState('INCOMING');
  const [page, setPage] = useState(0);
  const [list, setList] = useState(null);
  const [loading, setLoading] = useState(true);
  const [reload, setReload] = useState(0);
  const [working, setWorking] = useState(false);
  const [loadError, setLoadError] = useState('');
  const [actionError, setActionError] = useState('');
  const [notice, setNotice] = useState('');
  const shareUrl = new URL(window.location.pathname, window.location.origin);
  shareUrl.hash = 'connections?member=' + user.id;

  useEffect(() => {
    if (!user.emailVerified) return;
    let active = true;
    api('/connections?view=' + view + '&page=' + page)
      .then(result => { if (active) setList(result); })
      .catch(failure => { if (active) setLoadError(failure.message); })
      .finally(() => { if (active) setLoading(false); });
    return () => { active = false; };
  }, [user.emailVerified, view, page, reload]);

  function changePage(nextView, nextPage = 0) {
    setLoading(true);
    setLoadError('');
    setActionError('');
    setView(nextView);
    setPage(nextPage);
    setReload(value => value + 1);
  }

  async function update(id, decision) {
    setWorking(true);
    setNotice('');
    setActionError('');
    try {
      const path = '/connections/' + id;
      const response = decision
        ? await api(path, { decision }, 'PATCH')
        : await api(path, undefined, 'DELETE');
      setNotice(response.message);
      changePage(view, list.items.length === 1 && page > 0 ? page - 1 : page);
    } catch (failure) {
      setActionError(failure.message);
    } finally {
      setWorking(false);
    }
  }

  async function copyLink() {
    try {
      await navigator.clipboard.writeText(shareUrl.href);
      setNotice('Connection link copied.');
    } catch {
      setNotice('Select the link and copy it manually.');
    }
  }

  return <section className="profile-page connections-page" id="connections">
    <div className="profile-heading"><h1>Connections</h1></div>
    {!user.emailVerified ? <p>Verify your email to send and manage requests. <a href="#account">Account settings</a></p> : <>
      {memberId && <ConnectLink key={memberId} memberId={memberId} onSent={() => changePage('OUTGOING')} />}
      <section className="connection-panel" aria-label="Share your connection link">
        <h2>Share your connection link</h2>
        <p className="hint">Save your display name in <a href="#profile">Profile</a> so verified members can use your link.</p>
        <div className="connection-share">
          <input aria-label="Your connection link" value={shareUrl.href} readOnly onFocus={event => event.target.select()} />
          <button className="secondary-button" type="button" onClick={copyLink}>Copy link</button>
        </div>
      </section>
      <section className="connection-panel" aria-label="Connection requests and accepted connections" aria-busy={loading || working}>
        <div className="connection-tabs" aria-label="Connection list">
          {views.map(option => <button key={option.id} className="secondary-button" type="button"
            aria-pressed={view === option.id} disabled={working} onClick={() => changePage(option.id)}>{option.label}</button>)}
        </div>
        {notice && <p role="status">{notice}</p>}
        {actionError && <p className="error" role="alert">{actionError}</p>}
        {loading ? <p role="status">Loading connections…</p> : loadError ? <>
          <p className="error" role="alert">{loadError}</p>
          <button className="secondary-button" type="button" onClick={() => changePage(view, page)}>Try again</button>
        </> : list && <>
          {list.items.length === 0 && <p>{views.find(option => option.id === view).empty}</p>}
          <ul className="connection-list">
            {list.items.map(({ id, member }) => <li key={id}>
              <MemberCard member={member} />
              <div className="connection-actions">
                {view === 'INCOMING' && <>
                  <button className="secondary-button" type="button" disabled={working}
                    aria-label={'Accept request from ' + member.displayName} onClick={() => update(id, 'ACCEPT')}>Accept</button>
                  <button className="secondary-button" type="button" disabled={working}
                    aria-label={'Decline request from ' + member.displayName} onClick={() => update(id, 'DECLINE')}>Decline</button>
                </>}
                {view === 'ACCEPTED' && <a className="nav-link" href={'#chat?connection=' + id}
                  aria-label={'Message ' + member.displayName}>Message</a>}
                {view === 'OUTGOING' && <button className="secondary-button" type="button" disabled={working}
                  aria-label={'Withdraw request to ' + member.displayName} onClick={() => update(id)}>Withdraw</button>}
              </div>
            </li>)}
          </ul>
          {(page > 0 || list.hasMore) && <div className="connection-actions">
            <button className="secondary-button" type="button" disabled={working || page === 0}
              onClick={() => changePage(view, page - 1)}>Previous</button>
            <button className="secondary-button" type="button" disabled={working || !list.hasMore}
              onClick={() => changePage(view, page + 1)}>Next</button>
          </div>}
        </>}
      </section>
    </>}
  </section>;
}
