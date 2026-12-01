import { useState } from 'react';
import { api } from '../../lib/api';

const titles = {
  login: 'Welcome back',
  register: 'Join PeerStack',
  forgot: 'Reset your password',
  verify: 'Verify your email',
  reset: 'Choose a new password',
};

export default function AccountPanel({ initialMode, token, onLogin, onClose, onProviderSignIn }) {
  const [mode, setMode] = useState(initialMode);
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [message, setMessage] = useState('');
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  const needsEmail = ['login', 'register', 'forgot'].includes(mode);
  const needsPassword = ['login', 'register', 'reset'].includes(mode);

  async function submit(event) {
    event.preventDefault();
    setBusy(true);
    setError('');
    setMessage('');
    try {
      const paths = {
        login: '/auth/login', register: '/auth/register', forgot: '/auth/forgot-password',
        verify: '/auth/verify', reset: '/auth/reset-password',
      };
      const result = await api(paths[mode], { email, password, token });
      setPassword('');
      if (mode === 'login') onLogin(result);
      else setMessage(result.message);
      if (['verify', 'reset'].includes(mode)) {
        window.history.replaceState({}, '', '/');
        setMode('login');
      }
    } catch (problem) {
      setError(problem.message);
    } finally {
      setBusy(false);
    }
  }

  function switchMode(next) {
    setMode(next);
    setError('');
    setMessage('');
    setPassword('');
  }

  return (
    <section className="account-panel" aria-labelledby="account-title">
      <button className="text-button" onClick={onClose}>Back to home</button>
      <h1 id="account-title">{titles[mode]}</h1>
      <form onSubmit={submit}>
        {needsEmail && <label>Email
          <input type="email" autoComplete="email" required maxLength={254}
            value={email} onChange={event => setEmail(event.target.value)} />
        </label>}
        {needsPassword && <label>Password
          <input type="password" required maxLength={72}
            minLength={mode === 'login' ? 1 : 12}
            autoComplete={mode === 'login' ? 'current-password' : 'new-password'}
            value={password} onChange={event => setPassword(event.target.value)} />
        </label>}
        {['register', 'reset'].includes(mode) && <p className="hint">Use at least 12 characters. Maximum 72 UTF-8 bytes.</p>}
        {mode === 'verify' && <p>Confirm to verify the email associated with this link.</p>}
        {error && <p role="alert" className="error">{error}</p>}
        {message && <p role="status">{message}</p>}
        <button className="button" disabled={busy}>{busy ? 'Please wait…' : 'Continue'}</button>
      </form>
      {['login', 'register'].includes(mode) && <>
        <div className="provider-links">
          {import.meta.env.VITE_OAUTH_ENABLED === 'true' && <>
            <a href="/api/oauth2/authorization/google" onClick={onProviderSignIn}>Continue with Google</a>
            <a href="/api/oauth2/authorization/github" onClick={onProviderSignIn}>Continue with GitHub</a>
          </>}
        </div>
        <button className="text-button" onClick={() => switchMode(mode === 'login' ? 'register' : 'login')}>
          {mode === 'login' ? 'Create an account' : 'Already registered? Sign in'}
        </button>
        <button className="text-button" onClick={() => switchMode('forgot')}>Forgot password?</button>
      </>}
      {mode === 'forgot' && <button className="text-button" onClick={() => switchMode('login')}>Return to sign in</button>}
    </section>
  );
}
