import { useCallback, useEffect, useState } from 'react';
import { authApi, roleRequestsApi, usersApi } from '../api.js';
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

  // Anfrage nach Admin-Rechten (nur für Mitarbeiter)
  const [myRequest, setMyRequest] = useState(null);
  const [reason, setReason] = useState('');
  const [requestError, setRequestError] = useState(null);
  const [showCode, setShowCode] = useState(false);
  const loadRequest = useCallback(async () => {
    if (me.role === 'ADMIN') return;
    try {
      const r = await roleRequestsApi.mine();
      setMyRequest(r && r.id ? r : null);
    } catch (err) {
      setRequestError(err.message);
    }
  }, [me.role]);
  useEffect(() => {
    loadRequest();
  }, [loadRequest]);

  async function sendRequest(e) {
    e.preventDefault();
    setRequestError(null);
    try {
      setMyRequest(await roleRequestsApi.create(reason));
      setReason('');
    } catch (err) {
      setRequestError(err.message);
    }
  }

  async function withdraw() {
    setRequestError(null);
    try {
      await roleRequestsApi.withdraw();
      loadRequest();
    } catch (err) {
      setRequestError(err.message);
    }
  }

  const when = (iso) => new Date(iso).toLocaleString('de-DE', { day: '2-digit', month: '2-digit', year: 'numeric', hour: '2-digit', minute: '2-digit' });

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
        {me.role === 'ADMIN' ? (
          <>
            <p className="hint">
              Du bist Admin. Wenn du nur noch deine eigenen Buchungen sehen willst, kannst du zur Rolle Mitarbeiter wechseln.
            </p>
            <div className="row-actions">
              <button type="button" className="btn" onClick={() => setRoleDialog(true)}>
                Zur Rolle Mitarbeiter wechseln
              </button>
            </div>
          </>
        ) : (
          <>
            {requestError && <Notice type="error">{requestError}</Notice>}
            {myRequest?.status === 'PENDING' ? (
              <div className="request-status pending">
                <p>
                  <strong>Deine Anfrage nach Admin-Rechten ist offen</strong> (gestellt am {when(myRequest.createdAt)}).
                  Ein Admin muss sie bestätigen.
                </p>
                <button type="button" className="btn small ghost" onClick={withdraw}>Anfrage zurückziehen</button>
              </div>
            ) : (
              <form className="form" onSubmit={sendRequest}>
                {myRequest?.status === 'REJECTED' && (
                  <Notice type="info">Deine letzte Anfrage vom {when(myRequest.createdAt)} wurde abgelehnt. Du kannst eine neue stellen.</Notice>
                )}
                <p className="hint">
                  Du bist Mitarbeiter und siehst nur deine eigenen Buchungen. Brauchst du Admin-Rechte, kannst du sie hier
                  anfordern – ein Admin bestätigt die Anfrage in der App.
                </p>
                <label>
                  Begründung (optional)
                  <input
                    type="text"
                    value={reason}
                    maxLength={500}
                    placeholder="z. B. Ich übernehme die Projektleitung für PRJ-102"
                    onChange={(e) => setReason(e.target.value)}
                  />
                </label>
                <div className="row-actions">
                  <button type="submit" className="btn primary">Admin-Rechte anfordern</button>
                  <button type="button" className="btn ghost" onClick={() => setShowCode((v) => !v)}>
                    Ich habe einen Admin-Code
                  </button>
                </div>
                {showCode && (
                  <div className="row-actions">
                    <button type="button" className="btn" onClick={() => setRoleDialog(true)}>
                      Mit Admin-Code Admin werden
                    </button>
                  </div>
                )}
              </form>
            )}
          </>
        )}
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
