import { useState } from 'react';
import { Check, Inbox, X } from 'lucide-react';
import { roleRequestsApi } from '../api.js';
import Notice from './Notice.jsx';
import RoleChangeDialog from './RoleChangeDialog.jsx';

function formatDateTime(iso) {
  return new Date(iso).toLocaleString('de-DE', { day: '2-digit', month: '2-digit', year: 'numeric', hour: '2-digit', minute: '2-digit' });
}

/** Offene Anfragen nach Admin-Rechten (für Admins): genehmigen mit Admin-Code oder ablehnen. */
export default function RoleRequestsPanel({ requests, onChanged }) {
  const [approving, setApproving] = useState(null);
  const [confirmReject, setConfirmReject] = useState(null);
  const [error, setError] = useState(null);
  const [info, setInfo] = useState(null);

  if (requests.length === 0 && !info) return null;

  async function reject(r) {
    setError(null);
    try {
      await roleRequestsApi.reject(r.id);
      setInfo(`Anfrage von ${r.name} abgelehnt.`);
      onChanged();
    } catch (err) {
      setError(err.message);
    } finally {
      setConfirmReject(null);
    }
  }

  return (
    <div className="requests-panel">
      <h3>
        <Inbox size={18} aria-hidden="true" /> Offene Anfragen nach Admin-Rechten
        {requests.length > 0 && <span className="count-badge">{requests.length}</span>}
      </h3>
      {error && <Notice type="error">{error}</Notice>}
      {info && <Notice type="success">{info}</Notice>}
      {requests.length === 0 ? (
        <p className="muted">Keine offenen Anfragen.</p>
      ) : (
        <ul className="request-list">
          {requests.map((r) => (
            <li key={r.id} className="request-item">
              <div className="request-text">
                <strong>{r.name}</strong> <span className="muted">· {r.email}</span>
                <div className="muted small">angefragt am {formatDateTime(r.createdAt)}</div>
                {r.reason && <p className="request-reason">„{r.reason}“</p>}
              </div>
              <div className="row-actions">
                {confirmReject === r.id ? (
                  <>
                    <button className="btn small danger" onClick={() => reject(r)}>Ablehnen</button>
                    <button className="btn small ghost" onClick={() => setConfirmReject(null)}>Nein</button>
                  </>
                ) : (
                  <>
                    <button className="btn small ghost with-icon" onClick={() => setConfirmReject(r.id)}>
                      <X size={15} /> Ablehnen
                    </button>
                    <button className="btn small primary with-icon" onClick={() => { setInfo(null); setApproving(r); }}>
                      <Check size={15} /> Genehmigen
                    </button>
                  </>
                )}
              </div>
            </li>
          ))}
        </ul>
      )}

      {approving && (
        <RoleChangeDialog
          name={approving.name}
          role="ADMIN"
          onConfirm={async (code) => {
            await roleRequestsApi.approve(approving.id, code); // Fehler zeigt der Dialog an
            setInfo(`${approving.name} ist jetzt Admin.`);
            setApproving(null);
            onChanged();
          }}
          onCancel={() => setApproving(null)}
        />
      )}
    </div>
  );
}
