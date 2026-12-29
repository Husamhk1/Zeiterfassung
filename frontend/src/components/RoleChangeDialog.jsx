import { useEffect, useRef, useState } from 'react';
import { KeyRound } from 'lucide-react';
import Notice from './Notice.jsx';

const ROLE_LABEL = { ADMIN: 'Admin', EMPLOYEE: 'Mitarbeiter' };

/**
 * Fenster zur Bestätigung einer Rollenänderung mit dem Admin-Code.
 * Der Code wird bei jeder Änderung neu abgefragt und nirgends gespeichert.
 *
 * @param name      Name der Person, deren Rolle geändert wird
 * @param role      neue Rolle ('ADMIN' | 'EMPLOYEE')
 * @param onConfirm async (adminCode) => void – wirft bei Fehler
 */
export default function RoleChangeDialog({ name, role, onConfirm, onCancel }) {
  const [code, setCode] = useState('');
  const [error, setError] = useState(null);
  const [busy, setBusy] = useState(false);
  const inputRef = useRef(null);

  useEffect(() => {
    inputRef.current?.focus();
    const onKey = (e) => e.key === 'Escape' && !busy && onCancel();
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [busy, onCancel]);

  async function submit(e) {
    e.preventDefault();
    setError(null);
    setBusy(true);
    try {
      await onConfirm(code);
    } catch (err) {
      setError(err.message);
      setCode('');
      inputRef.current?.focus();
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="modal-backdrop" onMouseDown={(e) => e.target === e.currentTarget && !busy && onCancel()}>
      <form className="modal" role="dialog" aria-modal="true" aria-labelledby="role-dialog-title" onSubmit={submit}>
        <div className="modal-icon" aria-hidden="true">
          <KeyRound size={22} />
        </div>
        <h3 id="role-dialog-title">Rolle ändern</h3>
        <p className="modal-text">
          <strong>{name}</strong> wird <strong>{ROLE_LABEL[role]}</strong>.
          {role === 'ADMIN'
            ? ' Admins sehen und verwalten alle Daten.'
            : ' Mitarbeiter sehen nur noch ihre eigenen Buchungen.'}
          <br />
          Bitte bestätige die Änderung mit dem Admin-Code.
        </p>
        {error && <Notice type="error">{error}</Notice>}
        <label>
          Admin-Code
          <input
            ref={inputRef}
            type="password"
            value={code}
            onChange={(e) => setCode(e.target.value)}
            autoComplete="off"
            required
          />
        </label>
        <div className="row-actions end">
          <button type="button" className="btn ghost" onClick={onCancel} disabled={busy}>
            Abbrechen
          </button>
          <button type="submit" className="btn primary" disabled={busy || !code}>
            {busy ? 'Prüfe …' : 'Rolle ändern'}
          </button>
        </div>
      </form>
    </div>
  );
}
