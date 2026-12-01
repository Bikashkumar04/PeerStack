import { useEffect, useState } from 'react';
import { api } from '../../lib/api';
import Conversation from './Conversation';

export default function ChatPage({ user, connectionId }) {
  const [page, setPage] = useState(0);
  const [result, setResult] = useState(null);
  const [error, setError] = useState('');
  const [attempt, setAttempt] = useState(0);
  const selected = connectionId && /^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i.test(connectionId);

  useEffect(() => {
    if (!user.emailVerified) return;
    let active = true;
    api('/connections?view=ACCEPTED&page=' + page)
      .then(data => { if (active) setResult(data); })
      .catch(failure => { if (active) setError(failure.message); });
    return () => { active = false; };
  }, [user.emailVerified, page, attempt]);

  function changePage(next) {
    setError('');
    setResult(null);
    setPage(next);
    setAttempt(value => value + 1);
  }

  return <section className="profile-page" id="chat">
    <div className="profile-heading"><h1>Messages</h1></div>
    {!user.emailVerified ? <p>Verify your email to send messages. <a href="#account">Account settings</a></p> :
      <div className={'chat-layout' + (selected ? ' chat-selected' : '')}>
        <aside className="connection-panel chat-directory" aria-label="Conversations">
          <h2>Connections</h2>
          {error ? <>
            <p className="error" role="alert">{error}</p>
            <button className="secondary-button" type="button" onClick={() => changePage(page)}>Try again</button>
          </> : !result ? <p role="status">Loading connections…</p> : <>
            {!result.items.length && <p>No accepted connections. <a href="#connections">View connections</a></p>}
            <ul className="chat-directory-list">
              {result.items.map(({ id, member }) => <li key={id}>
                <a href={'#chat?connection=' + id} aria-current={connectionId === id ? 'page' : undefined}>{member.displayName}</a>
              </li>)}
            </ul>
            {(page > 0 || result.hasMore) && <div className="connection-actions">
              <button className="secondary-button" type="button" disabled={page === 0} onClick={() => changePage(page - 1)}>Previous</button>
              <button className="secondary-button" type="button" disabled={!result.hasMore} onClick={() => changePage(page + 1)}>Next</button>
            </div>}
          </>}
        </aside>
        {selected ? <div>
          <a className="chat-back nav-link" href="#chat">All conversations</a>
          <Conversation key={connectionId} connectionId={connectionId} userId={user.id} />
        </div> : <section className="connection-panel">
          {connectionId ? <p role="alert" className="error">This conversation link is invalid.</p> : <p>Choose a connection to start a conversation.</p>}
        </section>}
      </div>}
  </section>;
}
