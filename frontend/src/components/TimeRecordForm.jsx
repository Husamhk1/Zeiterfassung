import { useEffect, useMemo, useState } from 'react';
import { AlertTriangle, CornerDownRight } from 'lucide-react';
import { recordsApi } from '../api.js';
import { formatMinutes, previewMinutes, todayIso, formatDate } from '../format.js';
import Notice from './Notice.jsx';

const toMin = (t) => {
  const [h, m] = String(t).split(':').map(Number);
  return h * 60 + m;
};
const toTime = (min) => {
  const m = ((min % 1440) + 1440) % 1440;
  return `${String(Math.floor(m / 60)).padStart(2, '0')}:${String(m % 60).padStart(2, '0')}`;
};
function shiftDate(iso, days) {
  const [y, m, d] = iso.split('-').map(Number);
  const dt = new Date(y, m - 1, d + days);
  return `${dt.getFullYear()}-${String(dt.getMonth() + 1).padStart(2, '0')}-${String(dt.getDate()).padStart(2, '0')}`;
}

/** Zeitraum einer Buchung in Minuten relativ zum Beginn von `day` (Vortag = negativ). */
function interval(r, day) {
  const offset = r.date === day ? 0 : r.date < day ? -1440 : 1440;
  const start = offset + toMin(r.startTime);
  let end = offset + toMin(r.endTime);
  if (r.endsNextDay || end <= start) end += 1440;
  return { start, end };
}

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
  const [dayRecords, setDayRecords] = useState([]);
  const [reloadKey, setReloadKey] = useState(0);

  const employeeId = Number(fixedEmployeeId ?? form.employeeId);

  // Buchungen des gewählten Tages laden (plus Vortag, wegen Nachtschichten bis in den Morgen)
  useEffect(() => {
    if (!employeeId || !form.date) return;
    let cancelled = false;
    recordsApi
      .list({ employeeId, from: shiftDate(form.date, -1), to: form.date })
      .then((list) => {
        if (cancelled) return;
        const items = list
          .map((r) => ({ ...r, ...interval(r, form.date) }))
          .filter((r) => r.end > 0 && r.start < 1440)
          .sort((a, b) => a.start - b.start);
        setDayRecords(items);
      })
      .catch(() => !cancelled && setDayRecords([]));
    return () => {
      cancelled = true;
    };
  }, [employeeId, form.date, reloadKey]);

  const set = (name) => (e) => setForm({ ...form, [name]: e.target.value });

  // Nur buchbare Projekte anbieten – beim Bearbeiten bleibt das bisherige Projekt immer wählbar
  const projectOptions = projects.filter((p) => p.bookable !== false || p.id === initial?.projectId);

  const minutes = previewMinutes(form.startTime, form.endTime, form.breakMinutes);
  const nextDay = form.startTime && form.endTime && form.endTime <= form.startTime;

  const others = dayRecords.filter((r) => r.id !== initial?.id);
  const projectLabel = (id) => {
    const p = projects.find((x) => x.id === id);
    return p ? `${p.projectNumber} – ${p.projectName}` : `Projekt #${id}`;
  };
  const day = useMemo(() => {
    const gaps = [];
    for (let i = 1; i < others.length; i++) {
      const prevEnd = Math.max(...others.slice(0, i).map((r) => r.end));
      if (others[i].start > prevEnd) gaps.push({ from: prevEnd, to: others[i].start });
    }
    const total = others.filter((r) => r.date === form.date).reduce((sum, r) => sum + r.workMinutes, 0);
    const lastEnd = others.length ? Math.max(...others.map((r) => r.end)) : null;
    return { gaps, total, lastEnd };
  }, [others, form.date]);

  let overlap = null;
  if (/^\d{1,2}:\d{2}$/.test(form.startTime || '') && /^\d{1,2}:\d{2}$/.test(form.endTime || '')) {
    const s0 = toMin(form.startTime);
    let e0 = toMin(form.endTime);
    if (e0 <= s0) e0 += 1440;
    overlap = others.find((r) => r.start < e0 && r.end > s0) || null;
  }

  function continueAfterLast() {
    if (day.lastEnd == null || day.lastEnd >= 1440) return;
    const start = day.lastEnd;
    const duration = Math.max(60, toMin(form.endTime) - toMin(form.startTime));
    setForm({ ...form, startTime: toTime(start), endTime: toTime(Math.min(start + duration, 1439)), breakMinutes: 0 });
  }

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
        // Nächste Buchung direkt im Anschluss vorschlagen – praktisch, wenn der Tag auf mehrere Projekte aufgeteilt wird
        const start = toMin(saved.endTime);
        const duration = Math.max(60, toMin(form.endTime) - toMin(form.startTime));
        setForm({
          ...form,
          comment: '',
          startTime: saved.endsNextDay ? form.startTime : saved.endTime,
          endTime: saved.endsNextDay ? form.endTime : toTime(Math.min(start + duration, 1439)),
          breakMinutes: 0,
        });
      }
      setReloadKey((k) => k + 1);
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

      {overlap && (
        <div className="overlap-warning" role="alert">
          <AlertTriangle size={16} aria-hidden="true" />
          <span>
            Überschneidet sich mit {overlap.startTime}–{overlap.endTime} ({projectLabel(overlap.projectId)}).
            Bitte Beginn oder Ende anpassen.
          </span>
        </div>
      )}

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
          <button type="submit" className="btn primary" disabled={busy || !!overlap}>
            {busy ? 'Speichern …' : initial ? 'Änderungen speichern' : 'Buchen'}
          </button>
        </div>
      </div>

      <section className="day-overview" aria-label="Buchungen an diesem Tag">
        <div className="day-head">
          <h4>
            {initial ? 'Weitere Buchungen am ' : ''}
            {initial ? formatDate(form.date) : `${form.date === todayIso() ? 'Heute' : formatDate(form.date)} bereits gebucht`}
          </h4>
          {others.length > 0 && <span className="day-total">Summe: <strong>{formatMinutes(day.total)}</strong></span>}
        </div>
        {others.length === 0 ? (
          <p className="muted small">Noch keine Buchung an diesem Tag.</p>
        ) : (
          <>
            <ul className="day-list">
              {others.map((r) => (
                <li key={r.id} className={overlap?.id === r.id ? 'conflict' : ''}>
                  <span className="day-time">
                    {r.startTime}–{r.endTime}
                    {r.date !== form.date && <span className="badge" title="Beginnt am Vortag">Vortag</span>}
                    {r.endsNextDay && r.date === form.date && <span className="badge" title="Endet am Folgetag">+1</span>}
                  </span>
                  <span className="day-project">{projectLabel(r.projectId)}</span>
                  <span className="day-hours">{formatMinutes(r.workMinutes)}</span>
                </li>
              ))}
            </ul>
            {day.gaps.length > 0 && (
              <p className="day-gaps muted small">
                Lücke: {day.gaps.map((g) => `${toTime(g.from)}–${toTime(g.to)}`).join(', ')}
              </p>
            )}
            {!initial && day.lastEnd != null && day.lastEnd < 1440 && toMin(form.startTime) !== day.lastEnd && (
              <button type="button" className="btn small ghost with-icon" onClick={continueAfterLast}>
                <CornerDownRight size={15} /> Anschließend buchen (ab {toTime(day.lastEnd)})
              </button>
            )}
          </>
        )}
      </section>
    </form>
  );
}
