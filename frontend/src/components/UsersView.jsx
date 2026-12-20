import { useCallback, useEffect, useState } from 'react';
import { usersApi } from '../api.js';
import Notice from './Notice.jsx';
import RoleChangeDialog from './RoleChangeDialog.jsx';
import RoleRequestsPanel from './RoleRequestsPanel.jsx';

/** Benutzerkonten verwalten (nur Admins): Rolle ändern, Konto löschen. */
export default function UsersView({ me, employees, onMeChanged, requests = [], onRequestsChanged }) {
  const [users, setUsers] = useState([]);
  const [error, setError] = useState(null);
  const [info, setInfo] = useState(null);
  const [confirmDelete, setConfirmDelete] = useState(null);
  const [pending, setPending] = useState(null); // { user, role }

  const load = useCallback(async () => {
    try {
      setUsers(await usersApi.list());
    } catch (err) {
      setError(err.message);
    }
  }, []);

  useEffect(() => {
    load();
  }, [load]);

  const name = (u) => {
    const e = employees.find((x) => x.id === u.employeeId);
    return e ? `${e.firstName} ${e.lastName}` : '–';
  };

  async function confirmRole(adminCode) {
    const { user, role } = pending;
    await usersApi.setRole(user.id, role, adminCode); // Fehler zeigt der Dialog an
    setPending(null);
    setError(null);
    setInfo(`${name(user)} ist jetzt ${role === 'ADMIN' ? 'Admin' : 'Mitarbeiter'}.`);
    load();
    if (user.id === me.userId) onMeChanged?.();
  }

  async function remove(u) {
    setError(null);
    setInfo(null);
    try {
      await usersApi.remove(u.id);
      setInfo(`Konto von ${name(u)} gelöscht. Der Mitarbeiter-Eintrag und seine Buchungen bleiben erhalten.`);
      load();
    } catch (err) {
      setError(err.message);
    } finally {
      setConfirmDelete(null);
    }
  }

  return (
    <section className="card">
      <h2>Benutzerkonten</h2>
      <p className="hint">
        Admins sehen und bearbeiten alle Daten. Mitarbeiter sehen nur ihre eigenen Buchungen.
        Jede Rollenänderung muss mit dem Admin-Code bestätigt werden.
      </p>
      <RoleRequestsPanel
        requests={requests}
        onChanged={() => {
          load();
          onRequestsChanged?.();
        }}
      />
      {error && <Notice type="error">{error}</Notice>}
      {info && <Notice type="success">{info}</Notice>}
      <div className="table-wrap">
        <table>
          <thead>
            <tr>
              <th>Name</th>
              <th>E-Mail</th>
              <th>Rolle</th>
              <th aria-label="Aktionen" />
            </tr>
          </thead>
          <tbody>
            {users.map((u) => (
              <tr key={u.id}>
                <td>
                  {name(u)}
                  {u.id === me.userId && <span className="badge neutral">du</span>}
                </td>
                <td className="muted">{u.email}</td>
                <td>
                  <select
                    className="compact"
                    value={u.role}
                    aria-label={`Rolle von ${name(u)}`}
                    onChange={(e) => {
                      setInfo(null);
                      setPending({ user: u, role: e.target.value });
                    }}
                  >
                    <option value="EMPLOYEE">Mitarbeiter</option>
                    <option value="ADMIN">Admin</option>
                  </select>
                </td>
                <td className="actions">
                  {u.id === me.userId ? null : confirmDelete === u.id ? (
                    <>
                      <button className="btn small danger" onClick={() => remove(u)}>Konto löschen</button>
                      <button className="btn small ghost" onClick={() => setConfirmDelete(null)}>Nein</button>
                    </>
                  ) : (
                    <button className="btn small ghost danger-text" onClick={() => setConfirmDelete(u.id)}>
                      Konto löschen
                    </button>
                  )}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      {pending && (
        <RoleChangeDialog
          name={name(pending.user)}
          role={pending.role}
          onConfirm={confirmRole}
          onCancel={() => setPending(null)}
        />
      )}
    </section>
  );
}
