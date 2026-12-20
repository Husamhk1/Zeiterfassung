// Kleine Hilfsschicht für die REST-API des Spring-Boot-Backends.
// Nach der Anmeldung wird das Token bei jeder Anfrage im Header "Authorization" mitgeschickt.

const TOKEN_KEY = 'zeiterfassung.token';

let token = readStoredToken();
let onUnauthorized = () => {};

function readStoredToken() {
  try {
    return localStorage.getItem(TOKEN_KEY);
  } catch {
    return null;
  }
}

export function setToken(value) {
  token = value;
  try {
    if (value) localStorage.setItem(TOKEN_KEY, value);
    else localStorage.removeItem(TOKEN_KEY);
  } catch {
    // z. B. privater Modus – dann gilt die Anmeldung nur bis zum Neuladen
  }
}

export function hasToken() {
  return !!token;
}

/** Wird aufgerufen, wenn der Server "nicht angemeldet" meldet (z. B. Anmeldung abgelaufen). */
export function setUnauthorizedHandler(fn) {
  onUnauthorized = fn;
}

async function request(method, url, body) {
  const headers = {};
  if (body) headers['Content-Type'] = 'application/json';
  if (token) headers.Authorization = `Bearer ${token}`;
  const res = await fetch(url, { method, headers, body: body ? JSON.stringify(body) : undefined });
  if (res.status === 204) return null;
  const text = await res.text();
  let data = null;
  try {
    data = text ? JSON.parse(text) : null;
  } catch {
    data = null;
  }
  if (res.status === 401 && !url.startsWith('/api/auth/login') && !url.startsWith('/api/auth/register')) {
    setToken(null);
    onUnauthorized();
  }
  if (!res.ok) {
    throw new Error(data?.message || `Fehler ${res.status}`);
  }
  return data;
}

function crud(base) {
  return {
    list: (params) => {
      const query = params
        ? '?' + new URLSearchParams(Object.entries(params).filter(([, v]) => v !== '' && v != null))
        : '';
      return request('GET', base + query);
    },
    create: (item) => request('POST', base, item),
    update: (id, item) => request('PUT', `${base}/${id}`, item),
    remove: (id) => request('DELETE', `${base}/${id}`),
  };
}

export const employeesApi = crud('/api/employees');
export const projectsApi = {
  ...crud('/api/projects'),
  /** Mitarbeiter zuordnen; leere Liste = Projekt für alle offen. */
  setMembers: (id, employeeIds) => request('PUT', `/api/projects/${id}/members`, { employeeIds }),
};
export const recordsApi = crud('/api/time-records');

export const usersApi = {
  list: () => request('GET', '/api/users'),
  /** Rolle ändern – nur mit Admin-Code (wird bei jeder Änderung abgefragt). */
  setRole: (id, role, adminCode) => request('PUT', `/api/users/${id}/role`, { role, adminCode }),
  remove: (id) => request('DELETE', `/api/users/${id}`),
};

/** Anfragen nach Admin-Rechten (nur in der App, ohne E-Mail/SMS). */
export const roleRequestsApi = {
  create: (reason) => request('POST', '/api/role-requests', { reason }),
  mine: () => request('GET', '/api/role-requests/mine'),
  withdraw: () => request('DELETE', '/api/role-requests/mine'),
  pending: () => request('GET', '/api/role-requests'),
  approve: (id, adminCode) => request('POST', `/api/role-requests/${id}/approve`, { adminCode }),
  reject: (id) => request('POST', `/api/role-requests/${id}/reject`),
};

export const authApi = {
  async login(email, password) {
    const res = await request('POST', '/api/auth/login', { email, password });
    setToken(res.token);
    return res.user;
  },
  async register(data) {
    const res = await request('POST', '/api/auth/register', data);
    setToken(res.token);
    return res.user;
  },
  me: () => request('GET', '/api/auth/me'),
  async logout() {
    try {
      await request('POST', '/api/auth/logout');
    } finally {
      setToken(null);
    }
  },
  changePassword: (oldPassword, newPassword) => request('POST', '/api/auth/password', { oldPassword, newPassword }),
};
