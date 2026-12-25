import { useCallback, useEffect, useMemo, useState } from 'react';
import { recordsApi } from '../api.js';
import { currentMonth, formatAmount, formatDate, formatMinutes, monthRange } from '../format.js';
import TimeRecordForm from './TimeRecordForm.jsx';
import Notice from './Notice.jsx';
import { exportExcel, exportPdf } from '../export.js';
import HoursComparisonChart from './HoursComparisonChart.jsx';
import { Pencil, Trash2, FileSpreadsheet, FileText } from 'lucide-react';

/** Liste der Buchungen mit Filter, Summen, Bearbeiten und Löschen. */
export default function RecordsView({ employees, projects, isAdmin, kunde = '', onKundeChange = () => {} }) {
  const [employeeId, setEmployeeId] = useState('');
  const [projectId, setProjectId] = useState('');
  const [month, setMonth] = useState(currentMonth());
  const [records, setRecords] = useState([]);
  const [error, setError] = useState(null);
  const [info, setInfo] = useState(null);
  const [editing, setEditing] = useState(null);
  const [confirmDelete, setConfirmDelete] = useState(null);
  const [exporting, setExporting] = useState(null);

  const [prevRecords, setPrevRecords] = useState([]);
  const [loading, setLoading] = useState(false);
  const [reloadKey, setReloadKey] = useState(0);
  // Anzeige-Einheit für geleistete Zeit: Stunden oder Tage (8 h); wird im Browser gemerkt
  const [unit, setUnitState] = useState(() => {
    try {
      return localStorage.getItem('zeiterfassung.unit') === 'days' ? 'days' : 'hours';
    } catch {
      return 'hours';
    }
  });
  const setUnit = (u) => {
    setUnitState(u);
    try {
      localStorage.setItem('zeiterfassung.unit', u);
    } catch {
      /* egal */
    }
  };

  const load = useCallback(async () => {
    setLoading(true);
    try {
      const range = month ? monthRange(month) : {};
      // Gleicher Monat im Vorjahr, mit denselben Filtern – für die Vergleichsgrafik
      const prevMonth = month ? `${Number(month.slice(0, 4)) - 1}${month.slice(4)}` : null;
      const [now, prev] = await Promise.all([
        recordsApi.list({ employeeId, projectId, kunde, ...range }),
        prevMonth ? recordsApi.list({ employeeId, projectId, kunde, ...monthRange(prevMonth) }) : Promise.resolve([]),
      ]);
      setRecords(now);
      setPrevRecords(prev);
      setReloadKey((k) => k + 1);
      setError(null);
    } catch (err) {
      setError(err.message);
    } finally {
      setLoading(false);
    }
  }, [employeeId, projectId, kunde, month]);

  useEffect(() => {
    load();
  }, [load]);

  const employeeName = (id) => {
    const e = employees.find((x) => x.id === id);
    return e ? `${e.firstName} ${e.lastName}` : `#${id}`;
  };
  const projectName = (id) => {
    const p = projects.find((x) => x.id === id);
    return p ? `${p.projectNumber} – ${p.projectName}` : `#${id}`;
  };
  const kundeOf = (id) => projects.find((x) => x.id === id)?.kundeName || '';
  // Alle Kunden aus den Projekten, alphabetisch, ohne doppelte
  const kunden = useMemo(
    () => [...new Set(projects.map((p) => p.kundeName).filter(Boolean))].sort((a, b) => a.localeCompare(b, 'de')),
    [projects],
  );
  // Projektauswahl: bei gewähltem Kunden nur dessen Projekte
  const projectOptions = kunde ? projects.filter((p) => p.kundeName === kunde) : projects;
  function changeKunde(value) {
    onKundeChange(value);
    const p = projects.find((x) => String(x.id) === String(projectId));
    if (value && p && p.kundeName !== value) setProjectId('');
  }

  const total = records.reduce((sum, r) => sum + r.workMinutes, 0);

  const perEmployee = useMemo(() => {
    const map = new Map();
    records.forEach((r) => map.set(r.employeeId, (map.get(r.employeeId) || 0) + r.workMinutes));
    return [...map.entries()].sort((a, b) => b[1] - a[1]);
  }, [records]);

  async function runExport(kind) {
    setError(null);
    setExporting(kind);
    // Im Export steht der Kunde in Klammern hinter dem Projekt
    const projectWithKunde = (id) => (kundeOf(id) ? `${projectName(id)} (${kundeOf(id)})` : projectName(id));
    const names = { employee: employeeName, project: projectWithKunde };
    const filter = {
      employee: employeeId ? employeeName(Number(employeeId)) : !isAdmin && employees[0] ? employeeName(employees[0].id) : '',
      project: projectId ? projectName(Number(projectId)) : '',
      kunde,
      month,
    };
    try {
      await (kind === 'excel' ? exportExcel : exportPdf)(records, names, filter);
    } catch (err) {
      setError('Export fehlgeschlagen: ' + err.message);
    } finally {
      setExporting(null);
    }
  }

  async function remove(id) {
    try {
      await recordsApi.remove(id);
      setConfirmDelete(null);
      setInfo('Buchung gelöscht.');
      load();
    } catch (err) {
      setError(err.message);
    }
  }

  return (
    <section className="card">
      <div className="card-head">
        <h2>{isAdmin ? 'Buchungen' : 'Meine Buchungen'}</h2>
        <div className="filters">
          {isAdmin && (
            <label>
              Mitarbeiter
              <select value={employeeId} onChange={(e) => setEmployeeId(e.target.value)}>
                <option value="">Alle</option>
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
            <select value={kunde} onChange={(e) => changeKunde(e.target.value)}>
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
            <select value={projectId} onChange={(e) => setProjectId(e.target.value)}>
              <option value="">Alle</option>
              {projectOptions.map((p) => (
                <option key={p.id} value={p.id}>
                  {p.projectNumber}
                </option>
              ))}
            </select>
          </label>
          <label>
            Monat
            <input type="month" value={month} onChange={(e) => setMonth(e.target.value)} />
          </label>
        </div>
      </div>

      {error && <Notice type="error">{error}</Notice>}
      {info && !error && <Notice type="success">{info}</Notice>}

      {editing && (
        <div className="edit-panel">
          <h3>Buchung bearbeiten</h3>
          <TimeRecordForm
            key={editing.id}
            employees={employees}
            projects={projects}
            initial={editing}
            fixedEmployeeId={isAdmin ? null : editing.employeeId}
            onCancel={() => setEditing(null)}
            onSaved={() => {
              setEditing(null);
              setInfo('Buchung geändert.');
              load();
            }}
          />
        </div>
      )}

      <div className="summary">
        <div className="stat">
          <span className="stat-label">Summe</span>
          <span className="stat-value">{formatAmount(total, unit)}</span>
        </div>
        <div className="stat">
          <span className="stat-label">Buchungen</span>
          <span className="stat-value">{records.length}</span>
        </div>
        <div className="export">
          <span className="stat-label">Exportieren</span>
          <div className="row-actions">
            <button className="btn small with-icon" disabled={records.length === 0 || exporting} onClick={() => runExport('excel')}>
              <FileSpreadsheet size={15} /> {exporting === 'excel' ? 'Erstelle …' : 'Excel'}
            </button>
            <button className="btn small with-icon" disabled={records.length === 0 || exporting} onClick={() => runExport('pdf')}>
              <FileText size={15} /> {exporting === 'pdf' ? 'Erstelle …' : 'PDF'}
            </button>
          </div>
        </div>
        {!employeeId && perEmployee.length > 1 && (
          <ul className="per-employee">
            {perEmployee.map(([id, min]) => (
              <li key={id}>
                <span>{employeeName(id)}</span>
                <strong>{formatAmount(min, unit)}</strong>
              </li>
            ))}
          </ul>
        )}
      </div>

      {month && (
        <HoursComparisonChart
          month={month}
          current={records}
          previous={prevRecords}
          loading={loading}
          filters={{ employeeId, projectId, kunde, reloadKey }}
          unit={unit}
          onUnitChange={setUnit}
          employees={employees}
          isAdmin={isAdmin}
        />
      )}

      {records.length === 0 ? (
        <p className="empty">Keine Buchungen für diese Auswahl.</p>
      ) : (
        <div className="table-wrap">
          <table className="records-table">
            <thead>
              <tr>
                <th>Datum</th>
                {isAdmin && <th>Mitarbeiter</th>}
                <th>Projekt</th>
                <th>Kunde</th>
                <th>Zeit</th>
                <th className="num">Pause</th>
                <th className="num">Arbeitszeit</th>
                <th>Kommentar</th>
                <th aria-label="Aktionen" />
              </tr>
            </thead>
            <tbody>
              {records.map((r) => (
                <tr key={r.id} className={editing?.id === r.id ? 'selected' : ''}>
                  <td className="nowrap cell-date" data-label="Datum">{formatDate(r.date)}</td>
                  {isAdmin && <td className="nowrap" data-label="Mitarbeiter">{employeeName(r.employeeId)}</td>}
                  <td className="project-cell" data-label="Projekt">{projectName(r.projectId)}</td>
                  <td className="cell-kunde" data-label="Kunde">{kundeOf(r.projectId) || <span className="muted">–</span>}</td>
                  <td className="nowrap" data-label="Zeit">
                    {r.startTime} – {r.endTime}
                    {r.endsNextDay && <span className="badge" title="Endet am Folgetag">+1</span>}
                  </td>
                  <td className="num" data-label="Pause">{r.breakMinutes} min</td>
                  <td className="num strong cell-hours" data-label="Arbeitszeit">{formatMinutes(r.workMinutes)}</td>
                  <td className="muted cell-comment" data-label="Kommentar">{r.comment}</td>
                  <td className="actions">
                    {confirmDelete === r.id ? (
                      <>
                        <button className="btn small danger" onClick={() => remove(r.id)}>Löschen</button>
                        <button className="btn small ghost" onClick={() => setConfirmDelete(null)}>Nein</button>
                      </>
                    ) : (
                      <>
                        <button
                          className="icon-action"
                          title="Bearbeiten"
                          aria-label="Bearbeiten"
                          onClick={() => {
                            setInfo(null);
                            setEditing(r);
                            window.scrollTo({ top: 0, behavior: 'smooth' });
                          }}
                        >
                          <Pencil size={16} />
                        </button>
                        <button className="icon-action danger" title="Löschen" aria-label="Löschen" onClick={() => setConfirmDelete(r.id)}>
                          <Trash2 size={16} />
                        </button>
                      </>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </section>
  );
}
