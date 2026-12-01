export async function api(path, body, method = body === undefined ? 'GET' : 'POST') {
  const headers = { Accept: 'application/json' };
  const isForm = body instanceof FormData;
  if (method !== 'GET') {
    const csrfResponse = await fetch('/api/auth/csrf', { credentials: 'include' });
    if (!csrfResponse.ok) throw new Error('Unable to secure your request. Please retry.');
    const csrf = await csrfResponse.json();
    headers[csrf.headerName] = csrf.token;
    if (body !== undefined && !isForm) headers['Content-Type'] = 'application/json';
  }
  const response = await fetch('/api' + path, {
    method,
    credentials: 'include',
    headers,
    body: body === undefined ? undefined : isForm ? body : JSON.stringify(body),
  });
  const result = await response.json().catch(() => ({}));
  if (!response.ok) throw new Error(result.message || 'The request could not be completed.');
  return result;
}
