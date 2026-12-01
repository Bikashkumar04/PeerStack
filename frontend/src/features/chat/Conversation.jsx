import { useEffect, useLayoutEffect, useRef, useState } from 'react';
import { useConversation } from './useConversation';

function messageTime(sentAt) {
  const date = new Date(sentAt);
  return date.toLocaleString(undefined, { month: 'short', day: 'numeric', hour: 'numeric', minute: '2-digit' });
}

export default function Conversation({ connectionId, userId }) {
  const chat = useConversation(connectionId);
  const { history } = chat;
  const [draft, setDraft] = useState('');
  const [pending, setPending] = useState(null);
  const [olderLoading, setOlderLoading] = useState(false);
  const [olderError, setOlderError] = useState('');
  const log = useRef(null);
  const stickToBottom = useRef(true);
  const beforePrepend = useRef(null);
  const reading = useRef(false);
  const items = history?.items;
  const pendingConfirmed = pending && items?.some(item => item.clientId === pending.clientId && item.senderId === userId);

  useEffect(() => {
    if (pendingConfirmed && pending?.error) setPending(null);
  }, [pendingConfirmed, pending?.error]);

  useLayoutEffect(() => {
    const panel = log.current;
    if (!panel) return;
    if (beforePrepend.current) {
      const previous = beforePrepend.current;
      beforePrepend.current = null;
      panel.scrollTop = previous.top + panel.scrollHeight - previous.height;
    } else if (stickToBottom.current) {
      panel.scrollTop = panel.scrollHeight;
    }
  }, [items, pending]);

  function markVisible() {
    const panel = log.current;
    if (!history || !panel || reading.current || document.visibilityState !== 'visible' || !document.hasFocus()) return;
    const bounds = panel.getBoundingClientRect();
    const lastVisible = [...panel.querySelectorAll('[data-incoming]')].reverse().find(element => {
      const position = element.getBoundingClientRect();
      return position.bottom > bounds.top && position.top < bounds.bottom;
    });
    const messageId = lastVisible?.dataset.incoming;
    if (!messageId || BigInt(messageId) <= BigInt(history.myReadThrough)) return;
    reading.current = true;
    chat.markRead(messageId).catch(() => {}).finally(() => { reading.current = false; });
  }

  useEffect(() => {
    markVisible();
    window.addEventListener('focus', markVisible);
    document.addEventListener('visibilitychange', markVisible);
    return () => {
      window.removeEventListener('focus', markVisible);
      document.removeEventListener('visibilitychange', markVisible);
    };
  }, [history]);

  async function older() {
    setOlderLoading(true);
    setOlderError('');
    try {
      await chat.loadOlder(items[0].id, () => {
        const panel = log.current;
        if (panel) beforePrepend.current = { top: panel.scrollTop, height: panel.scrollHeight };
      });
    } catch (failure) {
      setOlderError(failure.message);
    } finally {
      setOlderLoading(false);
    }
  }

  async function send(message) {
    stickToBottom.current = true;
    setPending({ ...message, error: '' });
    try {
      await chat.send(message);
      setPending(null);
    } catch (failure) {
      setPending({ ...message, error: failure.message });
    }
  }

  function submit(event) {
    event.preventDefault();
    const body = draft.trim();
    if (!body || pending) return;
    const message = { clientId: crypto.randomUUID(), body };
    setDraft('');
    send(message);
  }

  if (!history) return <section className="connection-panel">
    {chat.error ? <>
      <p role="alert" className="error">{chat.error}</p>
      <button type="button" className="secondary-button" onClick={() => chat.refresh.current?.()}>Try again</button>
    </> : <p role="status">Loading conversation…</p>}
  </section>;

  return <section className="connection-panel chat-panel" aria-label={'Conversation with ' + history.partner.displayName}>
    <header className="connection-member chat-header">
      {history.partner.avatarUrl
        ? <img className="connection-avatar" src={history.partner.avatarUrl} alt="" />
        : <span className="connection-avatar avatar-placeholder" aria-hidden="true">{history.partner.displayName.charAt(0)}</span>}
      <div><h2>{history.partner.displayName}</h2><small role="status">{chat.live ? 'Live' : 'Reconnecting…'}</small></div>
    </header>
    {chat.error && <p role="alert" className="error">{chat.error}</p>}
    {olderError && <p role="alert" className="error">{olderError}</p>}
    {history.hasMore && <button type="button" className="secondary-button" disabled={olderLoading} onClick={older}>
      {olderLoading ? 'Loading…' : 'Load older messages'}
    </button>}
    <div className="chat-log" ref={log} role="log" aria-label="Messages" tabIndex={0} onScroll={() => {
      const panel = log.current;
      stickToBottom.current = panel.scrollHeight - panel.scrollTop - panel.clientHeight < 40;
      markVisible();
    }}>
      {!items.length && !pending && <p className="hint">No messages yet. Say hello.</p>}
      {items.map(message => {
        const own = message.senderId === userId;
        const read = own && BigInt(message.id) <= BigInt(history.partnerReadThrough);
        return <article key={message.id} className={'chat-bubble' + (own ? ' chat-own' : '')}
          data-incoming={own ? undefined : message.id} aria-label={own ? 'You' : history.partner.displayName}>
          <p>{message.body}</p>
          <small><time dateTime={message.sentAt}>{messageTime(message.sentAt)}</time>{own && (read ? ' · Read' : ' · Sent')}</small>
        </article>;
      })}
      {pending && !pendingConfirmed && <article className="chat-bubble chat-own" aria-label="You">
        <p>{pending.body}</p>
        {pending.error ? <>
          <small className="error" role="alert">{pending.error}</small>
          <div className="connection-actions">
            <button type="button" className="text-button" onClick={() => send({ clientId: pending.clientId, body: pending.body })}>Retry</button>
            <button type="button" className="text-button" onClick={() => {
              if (!draft) setDraft(pending.body);
              setPending(null);
            }}>Dismiss</button>
          </div>
        </> : <small role="status">Sending…</small>}
      </article>}
    </div>
    <form className="chat-composer" onSubmit={submit}>
      <label htmlFor="chat-draft">Message</label>
      <textarea id="chat-draft" rows={2} value={draft} maxLength={2000} onChange={event => setDraft(event.target.value)} />
      <button type="submit" className="button" disabled={!draft.trim() || !!pending}>Send</button>
    </form>
  </section>;
}
