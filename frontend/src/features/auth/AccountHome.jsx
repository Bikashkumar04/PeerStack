import { useState } from 'react';
import { api } from '../../lib/api';

export default function AccountHome({ user, onLogout }) {
  const [message, setMessage] = useState('');
  const [busy, setBusy] = useState(false);

  async function act(path) {
    setBusy(true);
    setMessage('');
    try {
      const response = await api(path, { email: user.email });
      setMessage(response.message);
      if (path === '/auth/logout') onLogout();
    } catch (error) {
      setMessage(error.message);
    } finally {
      setBusy(false);
    }
  }

  return (
    <section className="account-panel">
      <h1>Your account</h1>
      <p>{user.email}</p>
      <p>{user.emailVerified ? 'Email verified' : 'Check your email to verify your account.'}</p>
      {!user.emailVerified && <button className="button" disabled={busy}
        onClick={() => act('/auth/verification')}>Resend verification email</button>}
      <button className="text-button" disabled={busy} onClick={() => act('/auth/forgot-password')}>Reset password</button>
      <button className="text-button" disabled={busy} onClick={() => act('/auth/logout')}>Sign out</button>
      {message && <p role="status">{message}</p>}
    </section>
  );
}
