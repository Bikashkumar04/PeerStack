import { useEffect, useState } from 'react';
import AccountPanel from '../features/auth/AccountPanel';
import AccountHome from '../features/auth/AccountHome';
import ProfilePage from '../features/profile/ProfilePage';
export default function App() {
  const query = new URLSearchParams(window.location.search);
  const [mode, setMode] = useState(['verify', 'reset'].includes(query.get('action')) ? query.get('action') : null);
  const [user, setUser] = useState(null);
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

  function closePanel() {
    window.history.replaceState({}, '', '/');
    setMode(null);
  }

  if (mode) return <div className="app"><AccountPanel key={mode} initialMode={mode}
    token={query.get('token')} onClose={closePanel}
    onLogin={account => { setUser(account); closePanel(); }} /></div>;
  if (user) return <div className="app">
    <header className="header"><a className="brand" href="/">PeerStack<span>.</span></a><a className="nav-link" href="#account">Account settings</a></header>
    <ProfilePage />
    <div id="account"><AccountHome user={user} onLogout={() => setUser(null)} /></div>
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
