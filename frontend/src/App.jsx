import { useCallback, useEffect, useState } from 'react';
import { employeesApi, projectsApi } from './api.js';
import TimeRecordForm from './components/TimeRecordForm.jsx';
import RecordsView from './components/RecordsView.jsx';
import MasterDataView from './components/MasterDataView.jsx';
import Notice from './components/Notice.jsx';

const TABS = [
  { id: 'book', label: 'Zeit buchen' },
  { id: 'records', label: 'Buchungen' },
  { id: 'employees', label: 'Mitarbeiter' },
  { id: 'projects', label: 'Projekte' },
];

const EMPLOYEE_FIELDS = [
  { name: 'firstName', label: 'Vorname', required: true },
  { name: 'lastName', label: 'Nachname', required: true },
  { name: 'email', label: 'E-Mail', type: 'email', required: true },
  { name: 'position', label: 'Position' },
];

const PROJECT_FIELDS = [
  { name: 'projectNumber', label: 'Projektnummer', required: true },
  { name: 'projectName', label: 'Projektname', required: true },
  { name: 'description', label: 'Beschreibung', wide: true },
];

export default function App() {
  const [tab, setTab] = useState('book');
  const [employees, setEmployees] = useState([]);
  const [projects, setProjects] = useState([]);
  const [loadError, setLoadError] = useState(null);
  const [saved, setSaved] = useState(null);

  const reloadMasterData = useCallback(async () => {
    try {
      const [e, p] = await Promise.all([employeesApi.list(), projectsApi.list()]);
      setEmployees(e);
      setProjects(p);
      setLoadError(null);
    } catch (err) {
      setLoadError('Server nicht erreichbar. Läuft das Spring-Boot-Backend? (' + err.message + ')');
    }
  }, []);

  useEffect(() => {
    reloadMasterData();
  }, [reloadMasterData]);

  const missingMasterData = employees.length === 0 || projects.length === 0;

  return (
    <div className="app">
      <header className="app-header">
        <div className="brand">
          <span className="brand-mark" aria-hidden="true">◷</span>
          <h1>Zeiterfassung</h1>
        </div>
        <nav className="tabs" role="tablist">
          {TABS.map((t) => (
            <button
              key={t.id}
              role="tab"
              aria-selected={tab === t.id}
              className={tab === t.id ? 'tab active' : 'tab'}
              onClick={() => {
                setTab(t.id);
                setSaved(null);
              }}
            >
              {t.label}
            </button>
          ))}
        </nav>
      </header>

      <main className="content">
        {loadError && <Notice type="error">{loadError}</Notice>}

        {tab === 'book' && (
          <section className="card narrow">
            <h2>Arbeitszeit buchen</h2>
            {missingMasterData && !loadError ? (
              <div className="empty">
                <p>Bevor du Zeit buchen kannst, brauchst du mindestens einen Mitarbeiter und ein Projekt.</p>
                <div className="row-actions">
                  {employees.length === 0 && (
                    <button className="btn" onClick={() => setTab('employees')}>Mitarbeiter anlegen</button>
                  )}
                  {projects.length === 0 && (
                    <button className="btn" onClick={() => setTab('projects')}>Projekt anlegen</button>
                  )}
                </div>
              </div>
            ) : (
              <>
                {saved && (
                  <Notice type="success">
                    Gespeichert: {saved}.{' '}
                    <button className="link" onClick={() => setTab('records')}>Zu den Buchungen</button>
                  </Notice>
                )}
                <TimeRecordForm
                  employees={employees}
                  projects={projects}
                  onSaved={(r, summary) => setSaved(summary)}
                />
              </>
            )}
          </section>
        )}

        {tab === 'records' && <RecordsView employees={employees} projects={projects} />}

        {tab === 'employees' && (
          <MasterDataView
            title="Mitarbeiter"
            singular="Mitarbeiter"
            api={employeesApi}
            fields={EMPLOYEE_FIELDS}
            items={employees}
            onChanged={reloadMasterData}
            describe={(e) => `${e.firstName} ${e.lastName}`}
          />
        )}

        {tab === 'projects' && (
          <MasterDataView
            title="Projekte"
            singular="Projekt"
            api={projectsApi}
            fields={PROJECT_FIELDS}
            items={projects}
            onChanged={reloadMasterData}
            describe={(p) => `${p.projectNumber} – ${p.projectName}`}
          />
        )}
      </main>
    </div>
  );
}
