import { useState } from 'react';
import { api } from '../../lib/api';

export default function AccountHome({ user, onLogout, onVerified }) {
  const [message, setMessage] = useState('');
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);

  async function act(path) {
    setBusy(true);
    setMessage('');
    setError('');
    try {
      if (path === '/auth/me') {
        const account = await api(path);
        onVerified(account);
        setMessage(account.emailVerified ? 'Your email is verified.' : 'Your email has not been verified yet.');
      } else {
        const response = await api(path, { email: user.email });
        setMessage(response.message);
        if (path === '/auth/logout') onLogout();
      }
    } catch (failure) {
      setError(failure.message);
    } finally {
      setBusy(false);
    }
  }

  return (
    <section className="account-panel" aria-busy={busy}>
      <h1>Your account</h1>
      <p>{user.email}</p>
      <p>{user.emailVerified ? 'Email verified' : 'Open the verification link we sent to your email.'}</p>
      <div className="connection-actions">
        {!user.emailVerified && <>
          <button className="secondary-button" disabled={busy} onClick={() => act('/auth/verification')}>Resend verification email</button>
          <button className="secondary-button" disabled={busy} onClick={() => act('/auth/me')}>Check verification status</button>
        </>}
        <button className="secondary-button" disabled={busy} onClick={() => act('/auth/forgot-password')}>Reset password</button>
        <button className="secondary-button" disabled={busy} onClick={() => act('/auth/logout')}>Sign out</button>
      </div>
      {message && <p role="status">{message}</p>}
      {error && <p role="alert" className="error">{error}</p>}
    </section>
  );
}
