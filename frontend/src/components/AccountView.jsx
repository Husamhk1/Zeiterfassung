import { useState } from 'react';
import { authApi, usersApi } from '../api.js';
import Notice from './Notice.jsx';
import RoleChangeDialog from './RoleChangeDialog.jsx';

/** Eigenes Konto: Übersicht und Passwort ändern. */
export default function AccountView({ me, onMeChanged }) {
  const [form, setForm] = useState({ oldPassword: '', newPassword: '', newPassword2: '' });
  const [error, setError] = useState(null);
  const [info, setInfo] = useState(null);
  const set = (name) => (e) => setForm({ ...form, [name]: e.target.value });
  const [roleDialog, setRoleDialog] = useState(false);
  const [roleInfo, setRoleInfo] = useState(null);
  const targetRole = me.role === 'ADMIN' ? 'EMPLOYEE' : 'ADMIN';

  async function submit(e) {
    e.preventDefault();
    setError(null);
    setInfo(null);
    if (form.newPassword !== form.newPassword2) {
      setError('Die neuen Passwörter stimmen nicht überein.');
      return;
    }
    try {
      await authApi.changePassword(form.oldPassword, form.newPassword);
      setInfo('Passwort geändert.');
      setForm({ oldPassword: '', newPassword: '', newPassword2: '' });
    } catch (err) {
      setError(err.message);
    }
  }

  const emp = me.employee;
  return (
    <section className="card narrow">
      <h2>Mein Konto</h2>
      <dl className="facts">
        <dt>Name</dt>
        <dd>{emp ? `${emp.firstName} ${emp.lastName}` : '–'}</dd>
        <dt>E-Mail</dt>
        <dd>{me.email}</dd>
        <dt>Rolle</dt>
        <dd>{me.role === 'ADMIN' ? 'Admin – Zugriff auf alle Daten' : 'Mitarbeiter – Zugriff auf eigene Buchungen'}</dd>
      </dl>

      <div className="inline-form">
        <h3>Rolle</h3>
        {roleInfo && <Notice type="success">{roleInfo}</Notice>}
        <p className="hint">
          {me.role === 'ADMIN'
            ? 'Du bist Admin. Wenn du nur noch deine eigenen Buchungen sehen willst, kannst du zur Rolle Mitarbeiter wechseln.'
            : 'Du bist Mitarbeiter. Wenn du den Admin-Code kennst, kannst du hier selbst Admin werden.'}
        </p>
        <div className="row-actions">
          <button type="button" className="btn" onClick={() => setRoleDialog(true)}>
            {me.role === 'ADMIN' ? 'Zur Rolle Mitarbeiter wechseln' : 'Mit Admin-Code Admin werden'}
          </button>
        </div>
      </div>

      {roleDialog && (
        <RoleChangeDialog
          name={emp ? `${emp.firstName} ${emp.lastName}` : me.email}
          role={targetRole}
          onConfirm={async (code) => {
            await usersApi.setRole(me.userId, targetRole, code);
            setRoleDialog(false);
            setRoleInfo(targetRole === 'ADMIN' ? 'Du bist jetzt Admin.' : 'Du bist jetzt Mitarbeiter.');
            onMeChanged?.();
          }}
          onCancel={() => setRoleDialog(false)}
        />
      )}

      <form className="form inline-form" onSubmit={submit}>
        <h3>Passwort ändern</h3>
        {error && <Notice type="error">{error}</Notice>}
        {info && <Notice type="success">{info}</Notice>}
        <label>
          Bisheriges Passwort
          <input type="password" value={form.oldPassword} onChange={set('oldPassword')} required autoComplete="current-password" />
        </label>
        <div className="grid-2">
          <label>
            Neues Passwort
            <input type="password" value={form.newPassword} onChange={set('newPassword')} required minLength={8} autoComplete="new-password" />
          </label>
          <label>
            Neues Passwort wiederholen
            <input type="password" value={form.newPassword2} onChange={set('newPassword2')} required minLength={8} autoComplete="new-password" />
          </label>
        </div>
        <div className="row-actions end">
          <button type="submit" className="btn primary">Passwort ändern</button>
        </div>
      </form>
    </section>
  );
}
