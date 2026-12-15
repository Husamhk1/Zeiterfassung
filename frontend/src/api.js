// Kleine Hilfsschicht für die REST-API des Spring-Boot-Backends.

async function request(method, url, body) {
  const res = await fetch(url, {
    method,
    headers: body ? { 'Content-Type': 'application/json' } : undefined,
    body: body ? JSON.stringify(body) : undefined,
  });
  if (res.status === 204) return null;
  const text = await res.text();
  const data = text ? JSON.parse(text) : null;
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
export const projectsApi = crud('/api/projects');
export const recordsApi = crud('/api/time-records');
