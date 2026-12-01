import { useEffect, useState } from 'react';
import AccountPanel from '../features/auth/AccountPanel';
import AccountHome from '../features/auth/AccountHome';
import ProfilePage from '../features/profile/ProfilePage';
import ConnectionsPage from '../features/connections/ConnectionsPage';
import DiscoveryPage from '../features/discovery/DiscoveryPage';
import ChatPage from '../features/chat/ChatPage';

const oauthReturnKey = 'peerstack.oauthConnectionLink';

export default function App() {
  const query = new URLSearchParams(window.location.search);
  const [mode, setMode] = useState(['verify', 'reset'].includes(query.get('action')) ? query.get('action') : null);
  const [user, setUser] = useState(null);
  const [hash, setHash] = useState(() => window.location.hash);
  const [section, linkQuery] = hash.slice(1).split('?');
  const currentPage = ['profile', 'connections', 'chat', 'account'].includes(section) ? section : 'discover';
  const [loading, setLoading] = useState(true);
  const [sessionError, setSessionError] = useState('');

  useEffect(() => {
    const controller = new AbortController();
    fetch('/api/auth/me', { credentials: 'include', signal: controller.signal })
      .then(async response => {
        if (response.status === 401) return null;
        if (!response.ok) throw new Error('Unable to restore your session. Please refresh to retry.');
        return response.json();
      })
      .then(setUser)
      .catch(error => { if (error.name !== 'AbortError') setSessionError(error.message); })
      .finally(() => { if (!controller.signal.aborted) setLoading(false); });
    return () => controller.abort();
  }, []);

  useEffect(() => {
    const syncHash = () => setHash(window.location.hash);
    window.addEventListener('hashchange', syncHash);
    return () => window.removeEventListener('hashchange', syncHash);
  }, []);

  useEffect(() => {
    if (!user) return;
    try {
      const savedLink = sessionStorage.getItem(oauthReturnKey);
      sessionStorage.removeItem(oauthReturnKey);
      if (!window.location.hash && savedLink?.startsWith('#connections?member=')) {
        window.history.replaceState({}, '', window.location.pathname + savedLink);
        setHash(savedLink);
      }
    } catch {
      // The user can reopen the link if the browser disables session storage.
    }
  }, [user]);

  function rememberConnectionLink() {
    if (!hash.startsWith('#connections?member=')) return;
    try {
      sessionStorage.setItem(oauthReturnKey, hash);
    } catch {
      // Sign-in can proceed when session storage is unavailable.
    }
  }

  function closePanel() {
    window.history.replaceState({}, '', window.location.pathname + window.location.hash);
    setMode(null);
  }

  if (mode) return <div className="app"><AccountPanel key={mode} initialMode={mode}
    token={query.get('token')} onClose={closePanel} onProviderSignIn={rememberConnectionLink}
    onLogin={account => { setUser(account); closePanel(); }} /></div>;
  if (user) return <div className="app">
    <header className="header">
      <a className="brand" href="#discover">PeerStack<span>.</span></a>
      <nav className="member-nav" aria-label="Member navigation">
        <a className="nav-link" href="#discover" aria-current={currentPage === 'discover' ? 'page' : undefined}>Discover</a>
        <a className="nav-link" href="#profile" aria-current={currentPage === 'profile' ? 'page' : undefined}>Profile</a>
        <a className="nav-link" href="#connections" aria-current={section === 'connections' ? 'page' : undefined}>Connections</a>
        <a className="nav-link" href="#chat" aria-current={currentPage === 'chat' ? 'page' : undefined}>Messages</a>
        <a className="nav-link" href="#account" aria-current={currentPage === 'account' ? 'page' : undefined}>Account</a>
      </nav>
    </header>
    {currentPage === 'discover' && <DiscoveryPage user={user} />}
    <div id="profile" hidden={currentPage !== 'profile'}><ProfilePage /></div>
    {section === 'connections' && <ConnectionsPage user={user} memberId={new URLSearchParams(linkQuery).get('member')} />}
    {currentPage === 'chat' && <ChatPage user={user} connectionId={new URLSearchParams(linkQuery).get('connection')} />}
    <div id="account" hidden={currentPage !== 'account'}><AccountHome user={user} onLogout={() => setUser(null)} /></div>
  </div>;
  return (
    <div className="app">
      <header className="header">
        <a className="brand" href="/">PeerStack<span aria-hidden="true">.</span></a>
        <button className="text-button" onClick={() => setMode("login")} disabled={loading}>Sign in</button>
      </header>
      <main>
        {sessionError && <p role="alert">{sessionError}</p>}
        {query.has("authError") && <p role="alert">Provider sign-in could not be completed. Try your existing sign-in method.</p>}
        {section === 'connections' && linkQuery && <p>Sign in to open your PeerStack connection link.</p>}
        <section className="hero">
          <p className="eyebrow">Your next collaboration starts here</p>
          <h1>Find people who<br />love to build.</h1>
          <p className="intro">
            Meet developers who share your skills and interests.
            Find someone nearby, start a conversation, and build something together.
          </p>
          <button className="button" onClick={() => setMode("register")}>Create an account</button>
        </section>
        <section className="features" id="how-it-works" aria-label="How PeerStack works">
          <article><h2>Find your people</h2><p>Discover developers through shared skills, experience and education.</p></article>
          <article><h2>Connect nearby</h2><p>Choose a distance that works for you and meet people in your area.</p></article>
          <article><h2>Build a connection</h2><p>Send a request and start chatting when you both connect.</p></article>
        </section>
      </main>
      <footer>PeerStack · A community for developers</footer>
    </div>
  );
}
