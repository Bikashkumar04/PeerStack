import { test, afterEach } from 'node:test';
import assert from 'node:assert/strict';
import { api } from './api.js';

const originalFetch = globalThis.fetch;
afterEach(() => { globalThis.fetch = originalFetch; });

function mockRequests() {
  const calls = [];
  globalThis.fetch = async (url, options) => {
    calls.push({ url, ...options });
    return new Response(JSON.stringify(url.endsWith('/csrf')
      ? { headerName: 'X-XSRF-TOKEN', token: 'fixture-token' } : { saved: true }));
  };
  return calls;
}

test('profile writes carry cookies, CSRF and JSON using PUT', async () => {
  const calls = mockRequests();
  await api('/profiles/me', { displayName: 'Ada' }, 'PUT');
  assert.equal(calls[0].url, '/api/auth/csrf');
  assert.equal(calls[1].method, 'PUT');
  assert.equal(calls[1].credentials, 'include');
  assert.equal(calls[1].headers['X-XSRF-TOKEN'], 'fixture-token');
  assert.equal(calls[1].headers['Content-Type'], 'application/json');
  assert.equal(JSON.parse(calls[1].body).displayName, 'Ada');
});

test('avatar upload leaves the multipart boundary to the browser and removal uses CSRF', async () => {
  const calls = mockRequests();
  const form = new FormData();
  form.append('file', new Blob(['fixture'], { type: 'image/png' }), 'photo.png');
  await api('/profiles/me/avatar', form);
  assert.equal(calls[1].body, form);
  assert.equal(calls[1].headers['Content-Type'], undefined);
  await api('/profiles/me/avatar', undefined, 'DELETE');
  assert.equal(calls[3].method, 'DELETE');
  assert.equal(calls[3].headers['X-XSRF-TOKEN'], 'fixture-token');
  assert.equal(calls[3].body, undefined);
});

test('GET avoids CSRF roundtrip and server errors remain visible', async () => {
  const calls = mockRequests();
  assert.deepEqual(await api('/profiles/me'), { saved: true });
  assert.equal(calls.length, 1);
  assert.equal(calls[0].method, 'GET');
  globalThis.fetch = async () => new Response(JSON.stringify({ message: 'Please sign in' }), { status: 401 });
  await assert.rejects(api('/profiles/me'), /Please sign in/);
});
