export const API_BASE = import.meta.env.VITE_API_BASE_URL || '';
export const TOKEN_KEY = 'scp.token';

/** Error carrying the backend's RFC 7807 problem details (detail, field errors). */
export class ApiError extends Error {
  constructor(status, problem) {
    super(problem?.detail || `Request failed (${status})`);
    this.status = status;
    this.problem = problem;
    this.fieldErrors = problem?.errors || {};
  }
}

/** JSON API call. A FormData body is sent as multipart (for media uploads). */
export async function api(path, { method = 'GET', body, raw = false } = {}) {
  const headers = {};
  const isForm = body instanceof FormData;
  if (body !== undefined && !isForm) headers['Content-Type'] = 'application/json';
  const token = localStorage.getItem(TOKEN_KEY);
  if (token) headers.Authorization = `Bearer ${token}`;

  let res;
  try {
    res = await fetch(`${API_BASE}${path}`, {
      method,
      headers,
      body: body === undefined ? undefined : isForm ? body : JSON.stringify(body),
    });
  } catch {
    throw new ApiError(0, { detail: 'Cannot reach the server. Check your connection and try again.' });
  }

  if (res.status === 401 && token) {
    localStorage.removeItem(TOKEN_KEY);
    window.dispatchEvent(new Event('scp:logout'));
  }
  if (res.status === 204) return null;
  if (raw && res.ok) return res.blob();
  const data = await res.json().catch(() => null);
  if (!res.ok) throw new ApiError(res.status, data);
  return data;
}

export const qs = (params) =>
  new URLSearchParams(Object.entries(params).filter(([, v]) => v !== undefined && v !== null && v !== '')).toString();

/** Media URLs from the API are relative and signed; prefix the API host when it is separate. */
export const mediaSrc = (url) => (url ? `${API_BASE}${url}` : '');
