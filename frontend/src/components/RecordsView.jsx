import { useCallback, useEffect, useMemo, useState } from 'react';
import { recordsApi } from '../api.js';
import { currentMonth, formatDate, formatMinutes, monthRange } from '../format.js';
import TimeRecordForm from './TimeRecordForm.jsx';
import Notice from './Notice.jsx';
import { exportExcel, exportPdf } from '../export.js';

/** Liste der Buchungen mit Filter, Summen, Bearbeiten und Löschen. */
export default function RecordsView({ employees, projects, isAdmin }) {
  const [employeeId, setEmployeeId] = useState('');
  const [projectId, setProjectId] = useState('');
  const [month, setMonth] = useState(currentMonth());
  const [records, setRecords] = useState([]);
  const [error, setError] = useState(null);
  const [info, setInfo] = useState(null);
  const [editing, setEditing] = useState(null);
  const [confirmDelete, setConfirmDelete] = useState(null);
  const [exporting, setExporting] = useState(null);

  const load = useCallback(async () => {
    try {
      const range = month ? monthRange(month) : {};
      setRecords(await recordsApi.list({ employeeId, projectId, ...range }));
      setError(null);
    } catch (err) {
      setError(err.message);
    }
  }, [employeeId, projectId, month]);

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

  const total = records.reduce((sum, r) => sum + r.workMinutes, 0);

  const perEmployee = useMemo(() => {
    const map = new Map();
    records.forEach((r) => map.set(r.employeeId, (map.get(r.employeeId) || 0) + r.workMinutes));
    return [...map.entries()].sort((a, b) => b[1] - a[1]);
  }, [records]);

  async function runExport(kind) {
    setError(null);
    setExporting(kind);
    const names = { employee: employeeName, project: projectName };
    const filter = {
      employee: employeeId ? employeeName(Number(employeeId)) : !isAdmin && employees[0] ? employeeName(employees[0].id) : '',
      project: projectId ? projectName(Number(projectId)) : '',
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
            Projekt
            <select value={projectId} onChange={(e) => setProjectId(e.target.value)}>
              <option value="">Alle</option>
              {projects.map((p) => (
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
          <span className="stat-value">{formatMinutes(total)}</span>
        </div>
        <div className="stat">
          <span className="stat-label">Buchungen</span>
          <span className="stat-value">{records.length}</span>
        </div>
        <div className="export">
          <span className="stat-label">Exportieren</span>
          <div className="row-actions">
            <button className="btn small" disabled={records.length === 0 || exporting} onClick={() => runExport('excel')}>
              {exporting === 'excel' ? 'Erstelle …' : 'Excel'}
            </button>
            <button className="btn small" disabled={records.length === 0 || exporting} onClick={() => runExport('pdf')}>
              {exporting === 'pdf' ? 'Erstelle …' : 'PDF'}
            </button>
          </div>
        </div>
        {!employeeId && perEmployee.length > 1 && (
          <ul className="per-employee">
            {perEmployee.map(([id, min]) => (
              <li key={id}>
                <span>{employeeName(id)}</span>
                <strong>{formatMinutes(min)}</strong>
              </li>
            ))}
          </ul>
        )}
      </div>

      {records.length === 0 ? (
        <p className="empty">Keine Buchungen für diese Auswahl.</p>
      ) : (
        <div className="table-wrap">
          <table>
            <thead>
              <tr>
                <th>Datum</th>
                {isAdmin && <th>Mitarbeiter</th>}
                <th>Projekt</th>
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
                  <td className="nowrap">{formatDate(r.date)}</td>
                  {isAdmin && <td>{employeeName(r.employeeId)}</td>}
                  <td>{projectName(r.projectId)}</td>
                  <td className="nowrap">
                    {r.startTime} – {r.endTime}
                    {r.endsNextDay && <span className="badge" title="Endet am Folgetag">+1</span>}
                  </td>
                  <td className="num">{r.breakMinutes} min</td>
                  <td className="num strong">{formatMinutes(r.workMinutes)}</td>
                  <td className="muted">{r.comment}</td>
                  <td className="actions">
                    {confirmDelete === r.id ? (
                      <>
                        <button className="btn small danger" onClick={() => remove(r.id)}>Löschen</button>
                        <button className="btn small ghost" onClick={() => setConfirmDelete(null)}>Nein</button>
                      </>
                    ) : (
                      <>
                        <button
                          className="btn small ghost"
                          onClick={() => {
                            setInfo(null);
                            setEditing(r);
                          }}
                        >
                          Bearbeiten
                        </button>
                        <button className="btn small ghost danger-text" onClick={() => setConfirmDelete(r.id)}>
                          Löschen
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
