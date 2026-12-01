export const sessionExpiredEvent = 'peerstack:session-expired';

export class ApiError extends Error {
  constructor(message, status, retryAfter) {
    super(message);
    this.name = 'ApiError';
    this.status = status;
    this.retryAfter = retryAfter;
  }
}

async function request(path, options, signal, timeout = 15000) {
  const deadline = AbortSignal.timeout(timeout);
  const combined = signal ? AbortSignal.any([signal, deadline]) : deadline;
  try {
    const response = await fetch('/api' + path, { ...options, credentials: 'include', signal: combined });
    const result = await response.json().catch(() => {
      if (combined.aborted) throw combined.reason;
      return null;
    });
    if (!response.ok) {
      const retryAfter = response.headers.get('Retry-After');
      throw new ApiError(result?.message || 'The request could not be completed.', response.status, retryAfter);
    }
    if (result === null) throw new ApiError('The server returned an unreadable response.', response.status);
    return result;
  } catch (error) {
    if (signal?.aborted) throw signal.reason;
    if (deadline.aborted) throw new ApiError('The request timed out. Try again.', 0);
    if (error instanceof ApiError) throw error;
    throw new ApiError('Could not reach PeerStack. Check your connection and try again.', 0);
  }
}

export async function api(path, body, method = body === undefined ? 'GET' : 'POST', { signal } = {}) {
  const headers = { Accept: 'application/json' };
  const isForm = body instanceof FormData;
  if (method !== 'GET') {
    const csrf = await request('/auth/csrf', {}, signal);
    if (!csrf.headerName || !csrf.token) {
      throw new ApiError('Unable to secure your request. Please try again.', 0);
    }
    headers[csrf.headerName] = csrf.token;
    if (body !== undefined && !isForm) headers['Content-Type'] = 'application/json';
  }
  try {
    return await request(path, {
      method,
      headers,
      body: body === undefined ? undefined : isForm ? body : JSON.stringify(body),
    }, signal, isForm ? 45000 : 15000);
  } catch (error) {
    const protectedRoute = !path.startsWith('/auth/') || path === '/auth/me';
    if (error.status === 401 && protectedRoute && typeof window !== 'undefined') {
      window.dispatchEvent(new Event(sessionExpiredEvent));
    }
    throw error;
  }
}
