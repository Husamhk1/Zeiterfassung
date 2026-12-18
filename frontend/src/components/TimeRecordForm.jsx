import { useState } from 'react';
import { recordsApi } from '../api.js';
import { formatMinutes, previewMinutes, todayIso, formatDate } from '../format.js';
import Notice from './Notice.jsx';

function emptyRecord(employees, projects, defaultEmployeeId) {
  const preferred = employees.find((e) => e.id === defaultEmployeeId);
  const firstBookable = projects.find((p) => p.bookable !== false);
  return {
    employeeId: preferred?.id ?? employees[0]?.id ?? '',
    projectId: firstBookable?.id ?? '',
    date: todayIso(),
    startTime: '08:00',
    endTime: '16:30',
    breakMinutes: 30,
    comment: '',
  };
}

/**
 * Formular zum Anlegen oder Bearbeiten einer Zeitbuchung.
 * Mit `initial` wird eine vorhandene Buchung bearbeitet.
 * Mit `fixedEmployeeId` (Mitarbeiter-Ansicht) wird immer für diese Person gebucht, ohne Auswahl.
 */
export default function TimeRecordForm({ employees, projects, initial, onSaved, onCancel, fixedEmployeeId, defaultEmployeeId }) {
  const [form, setForm] = useState(() => {
    const base = initial ? { ...initial, comment: initial.comment ?? '' } : emptyRecord(employees, projects, defaultEmployeeId);
    return fixedEmployeeId ? { ...base, employeeId: fixedEmployeeId } : base;
  });
  const [error, setError] = useState(null);
  const [busy, setBusy] = useState(false);

  const set = (name) => (e) => setForm({ ...form, [name]: e.target.value });

  // Nur buchbare Projekte anbieten – beim Bearbeiten bleibt das bisherige Projekt immer wählbar
  const projectOptions = projects.filter((p) => p.bookable !== false || p.id === initial?.projectId);

  const minutes = previewMinutes(form.startTime, form.endTime, form.breakMinutes);
  const nextDay = form.startTime && form.endTime && form.endTime <= form.startTime;

  async function submit(e) {
    e.preventDefault();
    setError(null);
    setBusy(true);
    const payload = {
      employeeId: Number(fixedEmployeeId ?? form.employeeId),
      projectId: Number(form.projectId),
      date: form.date,
      startTime: form.startTime,
      endTime: form.endTime,
      breakMinutes: Number(form.breakMinutes) || 0,
      comment: form.comment,
    };
    try {
      const saved = initial ? await recordsApi.update(initial.id, payload) : await recordsApi.create(payload);
      const emp = employees.find((x) => x.id === saved.employeeId);
      const summary = `${formatMinutes(saved.workMinutes)} für ${emp ? emp.firstName + ' ' + emp.lastName : 'Mitarbeiter'} am ${formatDate(saved.date)}`;
      if (!initial) {
        // Mitarbeiter, Projekt und Zeiten stehen lassen – praktisch für mehrere Buchungen hintereinander
        setForm({ ...form, comment: '' });
      }
      onSaved?.(saved, summary);
    } catch (err) {
      setError(err.message);
    } finally {
      setBusy(false);
    }
  }

  return (
    <form className="form" onSubmit={submit}>
      {error && <Notice type="error">{error}</Notice>}

      <div className={fixedEmployeeId ? 'grid-1' : 'grid-2'}>
        {!fixedEmployeeId && (
          <label>
            Mitarbeiter
            <select value={form.employeeId} onChange={set('employeeId')} required>
              {employees.map((e) => (
                <option key={e.id} value={e.id}>
                  {e.firstName} {e.lastName}
                </option>
              ))}
            </select>
          </label>
        )}
        <label>
          Projekt
          <select value={form.projectId} onChange={set('projectId')} required>
            {projectOptions.map((p) => (
              <option key={p.id} value={p.id}>
                {p.projectNumber} – {p.projectName}
                {p.bookable === false ? ' (nicht mehr zugeordnet)' : ''}
              </option>
            ))}
          </select>
        </label>
      </div>

      <div className="grid-4">
        <label>
          Datum
          <input type="date" value={form.date} onChange={set('date')} required />
        </label>
        <label>
          Beginn
          <input type="time" value={form.startTime} onChange={set('startTime')} required />
        </label>
        <label>
          Ende
          <input type="time" value={form.endTime} onChange={set('endTime')} required />
        </label>
        <label>
          Pause (Min.)
          <input type="number" min="0" step="5" value={form.breakMinutes} onChange={set('breakMinutes')} />
        </label>
      </div>

      <label>
        Kommentar
        <input type="text" value={form.comment} onChange={set('comment')} placeholder="Was wurde gemacht?" maxLength={500} />
      </label>

      <div className="form-footer">
        <div className="preview" aria-live="polite">
          {minutes != null && (
            <>
              Arbeitszeit: <strong className={minutes <= 0 ? 'negative' : ''}>{formatMinutes(minutes)}</strong>
              {nextDay && <span className="hint"> · endet am Folgetag</span>}
            </>
          )}
        </div>
        <div className="row-actions">
          {onCancel && (
            <button type="button" className="btn ghost" onClick={onCancel}>
              Abbrechen
            </button>
          )}
          <button type="submit" className="btn primary" disabled={busy}>
            {busy ? 'Speichern …' : initial ? 'Änderungen speichern' : 'Buchen'}
          </button>
        </div>
      </div>
    </form>
  );
}
