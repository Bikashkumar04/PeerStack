import { useEffect, useRef, useState } from 'react';
import { api } from '../../lib/api';

function mergeMessages(current, incoming) {
  const messages = new Map(current.map(message => [message.id, message]));
  incoming.forEach(message => messages.set(message.id, message));
  return [...messages.values()].sort((left, right) => BigInt(left.id) < BigInt(right.id) ? -1 : 1);
}

function greaterId(left, right) {
  return BigInt(left) > BigInt(right) ? left : right;
}

function mergeHistory(current, response) {
  if (!current) return response;
  return {
    ...current,
    partner: response.partner,
    items: mergeMessages(current.items, response.items),
    myReadThrough: greaterId(current.myReadThrough, response.myReadThrough),
    partnerReadThrough: greaterId(current.partnerReadThrough, response.partnerReadThrough),
  };
}

export function useConversation(connectionId) {
  const path = '/chat/' + connectionId;
  const [history, setHistory] = useState(null);
  const [live, setLive] = useState(false);
  const [error, setError] = useState('');
  const refresh = useRef(null);
  const mounted = useRef(false);

  useEffect(() => {
    let active = true;
    let busy = false;
    let requested = false;
    let cursor = null;
    let socket;
    let reconnectTimer;
    let retryDelay = 1000;
    mounted.current = true;

    async function sync() {
      requested = true;
      if (busy || !active) return;
      busy = true;
      try {
        while (requested && active) {
          requested = false;
          const initial = cursor === null;
          const query = initial ? '' : '?after=' + cursor;
          const response = await api(path + '/messages' + query);
          if (!active) return;
          setHistory(current => mergeHistory(current, response));
          setError('');
          if (response.items.length) cursor = response.items.at(-1).id;
          else if (initial) cursor = '0';
          if (!initial && response.hasMore) requested = true;
        }
      } catch (failure) {
        if (active) setError(failure.message);
      } finally {
        busy = false;
      }
    }

    function connect() {
      if (!active) return;
      const url = new URL('/api/chat/live', window.location.origin);
      url.protocol = url.protocol === 'https:' ? 'wss:' : 'ws:';
      url.searchParams.set('connection', connectionId);
      socket = new WebSocket(url);
      socket.onopen = () => {
        if (!active) return;
        setLive(true);
        retryDelay = 1000;
        sync();
      };
      socket.onmessage = () => sync();
      socket.onclose = () => {
        if (!active) return;
        setLive(false);
        sync();
        reconnectTimer = window.setTimeout(connect, retryDelay);
        retryDelay = Math.min(retryDelay * 2, 15000);
      };
    }

    refresh.current = sync;
    sync();
    connect();
    const poll = window.setInterval(() => {
      if (socket?.readyState !== WebSocket.OPEN) sync();
    }, 8000);
    window.addEventListener('online', sync);
    return () => {
      active = false;
      mounted.current = false;
      refresh.current = null;
      window.clearTimeout(reconnectTimer);
      window.clearInterval(poll);
      window.removeEventListener('online', sync);
      socket?.close();
    };
  }, [connectionId, path]);

  async function loadOlder(before, beforeRender) {
    const response = await api(path + '/messages?before=' + before);
    if (!mounted.current) return;
    beforeRender();
    setHistory(current => ({ ...mergeHistory(current, response), hasMore: response.hasMore }));
  }

  async function send(message) {
    const response = await api(path + '/messages', message);
    if (!mounted.current) return;
    setHistory(current => ({ ...current, items: mergeMessages(current.items, [response]) }));
    refresh.current?.();
  }

  async function markRead(messageId) {
    const result = await api(path + '/read', { messageId }, 'PUT');
    if (mounted.current) setHistory(current => ({
      ...current, myReadThrough: greaterId(current.myReadThrough, result.myReadThrough),
    }));
  }

  return { history, live, error, refresh, loadOlder, send, markRead };
}
