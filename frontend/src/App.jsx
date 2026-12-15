import { useCallback, useEffect, useState } from 'react';
import { authApi, employeesApi, hasToken, projectsApi, setUnauthorizedHandler } from './api.js';
import TimeRecordForm from './components/TimeRecordForm.jsx';
import RecordsView from './components/RecordsView.jsx';
import MasterDataView from './components/MasterDataView.jsx';
import UsersView from './components/UsersView.jsx';
import AccountView from './components/AccountView.jsx';
import AuthPage from './components/AuthPage.jsx';
import Notice from './components/Notice.jsx';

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

function tabsFor(isAdmin) {
  return [
    { id: 'book', label: 'Zeit buchen' },
    { id: 'records', label: isAdmin ? 'Buchungen' : 'Meine Buchungen' },
    ...(isAdmin ? [{ id: 'employees', label: 'Mitarbeiter' }] : []),
    { id: 'projects', label: 'Projekte' },
    ...(isAdmin ? [{ id: 'users', label: 'Benutzer' }] : []),
    { id: 'account', label: 'Mein Konto' },
  ];
}

export default function App() {
  const [me, setMe] = useState(null);
  const [checking, setChecking] = useState(hasToken());
  const [authMessage, setAuthMessage] = useState(null);
  const [tab, setTab] = useState('book');
  const [employees, setEmployees] = useState([]);
  const [projects, setProjects] = useState([]);
  const [loadError, setLoadError] = useState(null);
  const [saved, setSaved] = useState(null);

  const isAdmin = me?.role === 'ADMIN';

  // Läuft die Anmeldung ab, zurück zur Anmeldeseite
  useEffect(() => {
    setUnauthorizedHandler(() => {
      setMe(null);
      setAuthMessage('Deine Anmeldung ist abgelaufen. Bitte melde dich erneut an.');
    });
  }, []);

  // Beim Start: ist noch ein gültiges Token gespeichert?
  useEffect(() => {
    if (!hasToken()) return;
    authApi
      .me()
      .then(setMe)
      .catch(() => setMe(null))
      .finally(() => setChecking(false));
  }, []);

  const reloadMasterData = useCallback(async () => {
    try {
      const [e, p] = await Promise.all([employeesApi.list(), projectsApi.list()]);
      setEmployees(e);
      setProjects(p);
      setLoadError(null);
    } catch (err) {
      setLoadError('Daten konnten nicht geladen werden: ' + err.message);
    }
  }, []);

  // Bei jedem Reiterwechsel neu laden, damit z. B. frisch registrierte Mitarbeiter sofort sichtbar sind
  useEffect(() => {
    if (me) reloadMasterData();
  }, [me, tab, reloadMasterData]);

  async function logout() {
    await authApi.logout().catch(() => {});
    setMe(null);
    setAuthMessage('Du wurdest abgemeldet.');
    setTab('book');
    setEmployees([]);
    setProjects([]);
  }

  if (checking) {
    return <div className="auth-page"><p className="muted">Lade …</p></div>;
  }

  if (!me) {
    return (
      <AuthPage
        message={authMessage}
        onLoggedIn={(user) => {
          setAuthMessage(null);
          setMe(user);
          setTab('book');
        }}
      />
    );
  }

  const tabs = tabsFor(isAdmin);
  const missingProjects = projects.length === 0;
  const myName = me.employee ? `${me.employee.firstName} ${me.employee.lastName}` : me.email;

  return (
    <div className="app">
      <header className="app-header">
        <div className="brand">
          <span className="brand-mark" aria-hidden="true">◷</span>
          <h1>Zeiterfassung</h1>
        </div>
        <nav className="tabs" role="tablist">
          {tabs.map((t) => (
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
        <div className="user-box">
          <span className="user-name">{myName}</span>
          <span className={isAdmin ? 'role-badge admin' : 'role-badge'}>{isAdmin ? 'Admin' : 'Mitarbeiter'}</span>
          <button className="btn small ghost" onClick={logout}>Abmelden</button>
        </div>
      </header>

      <main className="content">
        {loadError && <Notice type="error">{loadError}</Notice>}

        {tab === 'book' && (
          <section className="card narrow">
            <h2>Arbeitszeit buchen</h2>
            {missingProjects ? (
              <div className="empty">
                <p>Es gibt noch keine Projekte, auf die du Zeit buchen kannst.</p>
                {isAdmin ? (
                  <button className="btn" onClick={() => setTab('projects')}>Projekt anlegen</button>
                ) : (
                  <p>Bitte deine/n Vorgesetzte/n, ein Projekt anzulegen.</p>
                )}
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
                  fixedEmployeeId={isAdmin ? null : me.employee?.id}
                  defaultEmployeeId={me.employee?.id}
                  onSaved={(r, summary) => setSaved(summary)}
                />
              </>
            )}
          </section>
        )}

        {tab === 'records' && <RecordsView employees={employees} projects={projects} isAdmin={isAdmin} />}

        {tab === 'employees' && isAdmin && (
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
            readOnly={!isAdmin}
          />
        )}

        {tab === 'users' && isAdmin && <UsersView me={me} employees={employees} />}

        {tab === 'account' && <AccountView me={me} />}
      </main>
    </div>
  );
}
