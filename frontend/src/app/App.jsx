import { useEffect, useRef, useState } from 'react';
import AccountPanel from '../features/auth/AccountPanel';
import AccountHome from '../features/auth/AccountHome';
import ProfilePage from '../features/profile/ProfilePage';
import ConnectionsPage from '../features/connections/ConnectionsPage';
import DiscoveryPage from '../features/discovery/DiscoveryPage';
import ChatPage from '../features/chat/ChatPage';
import { api, sessionExpiredEvent } from '../lib/api';

const oauthReturnKey = 'peerstack.oauthConnectionLink';
const navigation = [
  ['discover', 'Discover'],
  ['profile', 'Profile'],
  ['connections', 'Connections'],
  ['chat', 'Messages'],
  ['account', 'Account'],
];

export default function App() {
  const query = new URLSearchParams(window.location.search);
  const [mode, setMode] = useState(() => ['verify', 'reset'].includes(query.get('action')) ? query.get('action') : null);
  const [user, setUser] = useState(null);
  const [hash, setHash] = useState(() => window.location.hash);
  const [section, linkQuery] = hash.slice(1).split('?');
  const page = navigation.some(([route]) => route === section) ? section : 'discover';
  const [loading, setLoading] = useState(true);
  const [sessionError, setSessionError] = useState('');
  const [sessionAttempt, setSessionAttempt] = useState(0);
  const [expired, setExpired] = useState(false);
  const content = useRef(null);
  const sessionRequest = useRef(null);
  const panelMode = mode || (expired ? 'login' : null);

  useEffect(() => {
    const controller = new AbortController();
    sessionRequest.current = controller;
    api('/auth/me', undefined, 'GET', { signal: controller.signal })
      .then(result => { if (!controller.signal.aborted) setUser(result); })
      .catch(error => {
        if (!controller.signal.aborted && error.status !== 401) setSessionError(error.message);
      })
      .finally(() => { if (!controller.signal.aborted) setLoading(false); });
    return () => controller.abort();
  }, [sessionAttempt]);

  useEffect(() => {
    const syncHash = () => setHash(window.location.hash);
    const handleExpired = () => { if (user) setExpired(true); };
    window.addEventListener('hashchange', syncHash);
    window.addEventListener(sessionExpiredEvent, handleExpired);
    return () => {
      window.removeEventListener('hashchange', syncHash);
      window.removeEventListener(sessionExpiredEvent, handleExpired);
    };
  }, [user]);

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

  const signedIn = !!user;
  useEffect(() => {
    const title = navigation.find(([route]) => route === page)[1];
    document.title = panelMode ? 'Account | PeerStack' : signedIn ? title + ' | PeerStack' : 'PeerStack';
    if (signedIn || panelMode) {
      content.current?.focus();
      window.scrollTo(0, 0);
    }
  }, [page, linkQuery, panelMode, signedIn]);

  function rememberConnectionLink() {
    if (!hash.startsWith('#connections?member=')) return;
    try {
      sessionStorage.setItem(oauthReturnKey, hash);
    } catch {
      // Sign-in can proceed when session storage is unavailable.
    }
  }

  function clearAuthLink() {
    window.history.replaceState({}, '', window.location.pathname + window.location.hash);
  }

  function closePanel() {
    clearAuthLink();
    if (expired) setUser(null);
    setExpired(false);
    setMode(null);
  }

  function completeChallenge(action) {
    clearAuthLink();
    if (action === 'reset') {
      sessionRequest.current?.abort();
      setLoading(false);
      setUser(null);
      setExpired(false);
    }
  }

  function signIn(account) {
    sessionRequest.current?.abort();
    setLoading(false);
    clearAuthLink();
    setUser(account);
    setExpired(false);
    setMode(null);
    setSessionError('');
  }

  function retrySession() {
    setLoading(true);
    setSessionError('');
    setSessionAttempt(value => value + 1);
  }

  return <div className="app">
    <a className="skip-link" href="#main-content" onClick={event => {
      event.preventDefault();
      content.current?.focus();
    }}>Skip to content</a>
    {panelMode && <main className="main-content" id="main-content" tabIndex={-1} ref={content}>
      <AccountPanel key={panelMode} initialMode={panelMode} token={query.get('token')}
        expired={expired} onClose={closePanel} onProviderSignIn={rememberConnectionLink}
        onLogin={signIn} onChallengeComplete={completeChallenge} />
    </main>}
    {user && <div key={user.id} hidden={!!panelMode}>
      <header className="header">
        <a className="brand" href="#discover">PeerStack<span aria-hidden="true">.</span></a>
        <nav className="member-nav" aria-label="Member navigation">
          {navigation.map(([route, label]) => <a key={route} className="nav-link"
            href={'#' + route} aria-current={page === route ? 'page' : undefined}>{label}</a>)}
        </nav>
      </header>
      <main className="main-content" id={panelMode ? undefined : 'main-content'} tabIndex={-1}
        ref={panelMode ? null : content}>
        {page === 'discover' && <DiscoveryPage user={user} />}
        <div id="profile" hidden={page !== 'profile'}><ProfilePage /></div>
        {page === 'connections' && <ConnectionsPage user={user} memberId={new URLSearchParams(linkQuery).get('member')} />}
        {page === 'chat' && <ChatPage user={user} connectionId={new URLSearchParams(linkQuery).get('connection')} />}
        <div id="account" hidden={page !== 'account'}><AccountHome user={user} onVerified={setUser} onLogout={() => setUser(null)} /></div>
      </main>
    </div>}
    {!user && !panelMode && <>
      <header className="header">
        <a className="brand" href="/">PeerStack<span aria-hidden="true">.</span></a>
        <button className="text-button" onClick={() => setMode('login')} disabled={loading}>Sign in</button>
      </header>
      <main className="main-content" id="main-content" tabIndex={-1} ref={content}>
        {loading && <p role="status">Checking your session…</p>}
        {sessionError && <div className="session-status">
          <p className="error" role="alert">{sessionError}</p>
          <button className="secondary-button" type="button" onClick={retrySession}>Retry session check</button>
        </div>}
        {query.has('authError') && <p role="alert">Provider sign-in could not be completed. Try your existing sign-in method.</p>}
        {section === 'connections' && linkQuery && <p>Sign in to open your PeerStack connection link.</p>}
        <section className="hero">
          <p className="eyebrow">Your next collaboration starts here</p>
          <h1>Find people who<br />love to build.</h1>
          <p className="intro">
            Meet developers who share your skills and interests. Find someone nearby, start a conversation, and build something together.
          </p>
          <button className="button" onClick={() => setMode('register')} disabled={loading}>Create an account</button>
        </section>
        <section className="features" id="how-it-works" aria-label="How PeerStack works">
          <article><h2>Find your people</h2><p>Discover developers through shared skills, experience and education.</p></article>
          <article><h2>Connect nearby</h2><p>Choose a distance that works for you and meet people in your area.</p></article>
          <article><h2>Build a connection</h2><p>Send a request and start chatting when you both connect.</p></article>
        </section>
      </main>
      <footer>PeerStack · A community for developers</footer>
    </>}
  </div>;
}
