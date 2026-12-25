import { useEffect, useMemo, useState } from 'react';
import { AlertTriangle, CornerDownRight, Info, Pencil, Trash2 } from 'lucide-react';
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
export default function TimeRecordForm({
  employees, projects, initial, onSaved, onCancel, fixedEmployeeId, defaultEmployeeId, kunde, onKundeChange,
}) {
  const [form, setForm] = useState(() => {
    const base = initial ? { ...initial, comment: initial.comment ?? '' } : emptyRecord(employees, projects, defaultEmployeeId);
    return fixedEmployeeId ? { ...base, employeeId: fixedEmployeeId } : base;
  });
  const [error, setError] = useState(null);
  const [busy, setBusy] = useState(false);
  const [dayRecords, setDayRecords] = useState([]);
  const [reloadKey, setReloadKey] = useState(0);
  // Buchung, die über die Tagesübersicht zum Bearbeiten geladen wurde (nur im Modus „Neu buchen“)
  const [editing, setEditing] = useState(null);
  const [confirmDelete, setConfirmDelete] = useState(null);
  // Kunden-Auswahl filtert die Projektliste ('' = alle Kunden). Unter „Zeit buchen“ ist es der gemeinsame
  // Filter der App (kunde/onKundeChange); beim Bearbeiten aus der Buchungsliste ein eigener, leerer Filter.
  const [localKunde, setLocalKunde] = useState('');
  const shared = onKundeChange != null;
  const kundeFilter = shared ? kunde || '' : localKunde;
  const setKundeFilter = shared ? onKundeChange : setLocalKunde;
  const [dayInfo, setDayInfo] = useState(null);
  const editId = initial?.id ?? editing?.id ?? null;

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
  const bookableProjects = projects.filter((p) => p.bookable !== false || p.id === initial?.projectId);
  const kunden = [...new Set(bookableProjects.map((p) => p.kundeName).filter(Boolean))].sort((a, b) => a.localeCompare(b, 'de'));
  const matchesKunde = (p, k) => !k || p.kundeName === k;
  const projectOptions = bookableProjects.filter((p) => matchesKunde(p, kundeFilter));

  // Gemeinsamer Filter gesetzt, aber das vorgewählte Projekt gehört zu einem anderen Kunden? Passend vorwählen.
  useEffect(() => {
    if (initial || editing || !kundeFilter) return;
    const current = projects.find((p) => String(p.id) === String(form.projectId));
    if (!current || !matchesKunde(current, kundeFilter)) {
      const first = bookableProjects.find((p) => matchesKunde(p, kundeFilter));
      if (first) setForm((f) => ({ ...f, projectId: first.id }));
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [kundeFilter, projects]);

  function changeKunde(value) {
    setKundeFilter(value);
    const current = projects.find((p) => String(p.id) === String(form.projectId));
    if (!current || !matchesKunde(current, value)) {
      const first = bookableProjects.find((p) => matchesKunde(p, value));
      setForm((f) => ({ ...f, projectId: first?.id ?? '' }));
    }
  }

  const minutes = previewMinutes(form.startTime, form.endTime, form.breakMinutes);
  const nextDay = form.startTime && form.endTime && form.endTime <= form.startTime;

  const others = dayRecords.filter((r) => r.id !== editId);
  const projectLabel = (id) => {
    const p = projects.find((x) => x.id === id);
    return p ? `${p.projectNumber} – ${p.projectName}` : `Projekt #${id}`;
  };
  const kundeOf = (id) => projects.find((x) => String(x.id) === String(id))?.kundeName || '';
  // Wie im Backend: parallel arbeiten ist nur für verschiedene Kunden erlaubt.
  // Hat eines der Projekte keinen Kunden (oder ist noch keins gewählt), gilt es als gleicher Kunde.
  const sameKunde = (a, b) => !kundeOf(a) || !kundeOf(b) || kundeOf(a) === kundeOf(b);
  // Angezeigte Liste: im Modus „Neu buchen“ alle Buchungen des Tages (auch die gerade bearbeitete),
  // beim Bearbeiten aus der Buchungsliste nur die übrigen
  const shown = initial ? others : dayRecords;
  const day = useMemo(() => {
    const gaps = [];
    for (let i = 1; i < shown.length; i++) {
      const prevEnd = Math.max(...shown.slice(0, i).map((r) => r.end));
      if (shown[i].start > prevEnd) gaps.push({ from: prevEnd, to: shown[i].start });
    }
    const total = others.filter((r) => r.date === form.date).reduce((sum, r) => sum + r.workMinutes, 0);
    const lastEnd = others.length ? Math.max(...others.map((r) => r.end)) : null;
    return { gaps, total, lastEnd };
  }, [others, shown, form.date]);

  let overlap = null; // sperrt: gleicher Kunde
  let parallel = []; // erlaubt: andere Kunden zur selben Zeit
  if (/^\d{1,2}:\d{2}$/.test(form.startTime || '') && /^\d{1,2}:\d{2}$/.test(form.endTime || '')) {
    const s0 = toMin(form.startTime);
    let e0 = toMin(form.endTime);
    if (e0 <= s0) e0 += 1440;
    const hits = others.filter((r) => r.start < e0 && r.end > s0);
    overlap = hits.find((r) => sameKunde(form.projectId, r.projectId)) || null;
    parallel = overlap ? [] : hits;
  }

  // In der Tagesübersicht: Buchungen, die sich mit einer Buchung eines anderen Kunden überschneiden
  const parallelIds = useMemo(() => {
    const ids = new Set();
    shown.forEach((a, i) =>
      shown.slice(i + 1).forEach((b) => {
        if (a.start < b.end && b.start < a.end && !sameKunde(a.projectId, b.projectId)) {
          ids.add(a.id);
          ids.add(b.id);
        }
      }),
    );
    return ids;
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [shown, projects]);

  function editFromDay(r) {
    setError(null);
    setDayInfo(null);
    setConfirmDelete(null);
    setEditing(r);
    // Gefiltert auf einen anderen Kunden? Dann Filter lösen, damit das Projekt der Buchung sichtbar ist
    const p = projects.find((x) => x.id === r.projectId);
    if (p && !matchesKunde(p, kundeFilter)) setKundeFilter('');
    setForm({
      employeeId: r.employeeId,
      projectId: r.projectId,
      date: r.date,
      startTime: r.startTime,
      endTime: r.endTime,
      breakMinutes: r.breakMinutes,
      comment: r.comment ?? '',
    });
    window.scrollTo({ top: 0, behavior: 'smooth' });
  }

  function cancelEdit() {
    setEditing(null);
    setError(null);
    const fresh = emptyRecord(employees, projects, Number(fixedEmployeeId ?? form.employeeId));
    setForm({ ...fresh, employeeId: fixedEmployeeId ?? form.employeeId, date: form.date });
  }

  async function deleteFromDay(r) {
    setError(null);
    try {
      await recordsApi.remove(r.id);
      setDayInfo(`Buchung ${r.startTime}–${r.endTime} gelöscht.`);
      if (editing?.id === r.id) setEditing(null);
      setReloadKey((k) => k + 1);
    } catch (err) {
      setError(err.message);
    } finally {
      setConfirmDelete(null);
    }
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
      const saved = editId ? await recordsApi.update(editId, payload) : await recordsApi.create(payload);
      const emp = employees.find((x) => x.id === saved.employeeId);
      const summary = `${formatMinutes(saved.workMinutes)} für ${emp ? emp.firstName + ' ' + emp.lastName : 'Mitarbeiter'} am ${formatDate(saved.date)}`;
      if (editing) {
        // Bearbeitung aus der Tagesübersicht fertig: zurück zu „Neu buchen“
        setEditing(null);
        setDayInfo(`Buchung ${saved.startTime}–${saved.endTime} geändert.`);
        setForm({ ...form, comment: '', startTime: saved.endTime, breakMinutes: 0 });
        setReloadKey((k) => k + 1);
        return;
      }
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
    <form className={editing ? 'form is-editing' : 'form'} onSubmit={submit}>
      {error && <Notice type="error">{error}</Notice>}
      {editing && (
        <div className="editing-banner">
          <Pencil size={15} aria-hidden="true" />
          <span>
            Du bearbeitest die Buchung <strong>{editing.startTime}–{editing.endTime}</strong> ({projectLabel(editing.projectId)}).
          </span>
          <button type="button" className="link" onClick={cancelEdit}>Abbrechen</button>
        </div>
      )}

      <div className={fixedEmployeeId ? 'grid-2' : 'grid-3'}>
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
          Kunde
          <select value={kundeFilter} onChange={(e) => changeKunde(e.target.value)}>
            <option value="">Alle Kunden</option>
            {kunden.map((k) => (
              <option key={k} value={k}>
                {k}
              </option>
            ))}
          </select>
        </label>
        <label>
          Projekt
          <select value={form.projectId} onChange={set('projectId')} required>
            {projectOptions.length === 0 && <option value="">Kein Projekt für diesen Kunden</option>}
            {projectOptions.map((p) => (
              <option key={p.id} value={p.id}>
                {p.projectNumber} – {p.projectName}
                {!kundeFilter && p.kundeName ? ` (${p.kundeName})` : ''}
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
            Überschneidet sich mit {overlap.startTime}–{overlap.endTime} ({projectLabel(overlap.projectId)}
            {kundeOf(overlap.projectId) ? `, ${kundeOf(overlap.projectId)}` : ', ohne Kunde'}).{' '}
            {!form.projectId
              ? 'Bitte zuerst ein Projekt wählen – für einen anderen Kunden darf parallel gebucht werden.'
              : kundeOf(form.projectId) && kundeOf(overlap.projectId)
                ? 'Für denselben Kunden ist das nicht möglich. Bitte Beginn oder Ende anpassen.'
                : 'Bei Projekten ohne Kunden ist das nicht möglich. Bitte Zeit anpassen oder beim Projekt einen Kunden eintragen.'}
          </span>
        </div>
      )}
      {parallel.length > 0 && (
        <div className="parallel-info" role="status">
          <Info size={16} aria-hidden="true" />
          <span>
            Läuft parallel zu{' '}
            {parallel.map((r, i) => (
              <span key={r.id}>
                {i > 0 ? ', ' : ''}
                {r.startTime}–{r.endTime} ({kundeOf(r.projectId)})
              </span>
            ))}
            . Erlaubt, weil anderer Kunde – beide Zeiten zählen für ihren Kunden voll.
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
            {busy ? 'Speichern …' : editId ? 'Änderungen speichern' : 'Buchen'}
          </button>
        </div>
      </div>

      <section className="day-overview" aria-label="Buchungen an diesem Tag">
        <div className="day-head">
          <h4>
            {initial ? 'Weitere Buchungen am ' : ''}
            {initial ? formatDate(form.date) : `${form.date === todayIso() ? 'Heute' : formatDate(form.date)} bereits gebucht`}
          </h4>
          {dayRecords.length > 0 && (
            <span className="day-total">
              Summe: <strong>{formatMinutes(dayRecords.filter((r) => r.date === form.date).reduce((a, r) => a + r.workMinutes, 0))}</strong>
              {parallelIds.size > 0 && <span className="muted"> · inkl. paralleler Zeiten</span>}
            </span>
          )}
        </div>
        {dayInfo && <p className="day-info small">{dayInfo}</p>}
        {shown.length === 0 ? (
          <p className="muted small">Noch keine Buchung an diesem Tag.</p>
        ) : (
          <>
            <ul className="day-list">
              {shown.map((r) => (
                <li
                  key={r.id}
                  className={[overlap?.id === r.id ? 'conflict' : '', editing?.id === r.id ? 'is-edited' : '', !initial ? 'has-actions' : '']
                    .filter(Boolean)
                    .join(' ')}
                >
                  <span className="day-time">
                    {r.startTime}–{r.endTime}
                    {r.date !== form.date && <span className="badge" title="Beginnt am Vortag">Vortag</span>}
                    {r.endsNextDay && r.date === form.date && <span className="badge" title="Endet am Folgetag">+1</span>}
                    {parallelIds.has(r.id) && (
                      <span className="badge badge-parallel" title="Gleichzeitig mit einer Buchung für einen anderen Kunden">parallel</span>
                    )}
                  </span>
                  <span className="day-project">
                    {projectLabel(r.projectId)}
                    {kundeOf(r.projectId) && <span className="day-kunde"> · {kundeOf(r.projectId)}</span>}
                  </span>
                  <span className="day-hours">{formatMinutes(r.workMinutes)}</span>
                  {!initial && (
                    <span className="day-actions">
                      {confirmDelete === r.id ? (
                        <>
                          <button type="button" className="btn small danger" onClick={() => deleteFromDay(r)}>Löschen</button>
                          <button type="button" className="btn small ghost" onClick={() => setConfirmDelete(null)}>Nein</button>
                        </>
                      ) : editing?.id === r.id ? (
                        <span className="muted small">wird bearbeitet</span>
                      ) : (
                        <>
                          <button type="button" className="icon-action" title="Bearbeiten" aria-label={`Buchung ${r.startTime}–${r.endTime} bearbeiten`} onClick={() => editFromDay(r)}>
                            <Pencil size={15} />
                          </button>
                          <button type="button" className="icon-action danger" title="Löschen" aria-label={`Buchung ${r.startTime}–${r.endTime} löschen`} onClick={() => setConfirmDelete(r.id)}>
                            <Trash2 size={15} />
                          </button>
                        </>
                      )}
                    </span>
                  )}
                </li>
              ))}
            </ul>
            {day.gaps.length > 0 && (
              <p className="day-gaps muted small">
                Lücke: {day.gaps.map((g) => `${toTime(g.from)}–${toTime(g.to)}`).join(', ')}
              </p>
            )}
            {!editId && day.lastEnd != null && day.lastEnd < 1440 && toMin(form.startTime) !== day.lastEnd && (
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
