import { useCallback, useEffect, useState } from 'react';
import { authApi, employeesApi, hasToken, projectsApi, roleRequestsApi, setUnauthorizedHandler } from './api.js';
import TimeRecordForm from './components/TimeRecordForm.jsx';
import RecordsView from './components/RecordsView.jsx';
import UsersView from './components/UsersView.jsx';
import ProjectsView from './components/ProjectsView.jsx';
import EmployeesView from './components/EmployeesView.jsx';
import AccountView from './components/AccountView.jsx';
import AuthPage from './components/AuthPage.jsx';
import Notice from './components/Notice.jsx';
import BrandMark from './components/BrandMark.jsx';
import { Clock, ListChecks, Users, FolderKanban, ShieldCheck, UserCircle, LogOut, Filter, X } from 'lucide-react';
import { BRAND } from './brand.js';

function tabsFor(isAdmin) {
  return [
    { id: 'book', label: 'Zeit buchen', short: 'Buchen', icon: Clock },
    { id: 'records', label: isAdmin ? 'Buchungen' : 'Meine Buchungen', short: 'Buchungen', icon: ListChecks },
    ...(isAdmin ? [{ id: 'employees', label: 'Mitarbeiter', short: 'Team', icon: Users }] : []),
    { id: 'projects', label: 'Projekte', short: 'Projekte', icon: FolderKanban },
    ...(isAdmin ? [{ id: 'users', label: 'Benutzer & Rechte', short: 'Rechte', icon: ShieldCheck }] : []),
    { id: 'account', label: 'Mein Konto', short: 'Konto', icon: UserCircle },
  ];
}

function greeting() {
  const h = new Date().getHours();
  if (h < 11) return 'Guten Morgen';
  if (h < 18) return 'Guten Tag';
  return 'Guten Abend';
}

function initials(name) {
  return name
    .split(/\s+/)
    .filter(Boolean)
    .slice(0, 2)
    .map((w) => w[0].toUpperCase())
    .join('');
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
  const [roleRequests, setRoleRequests] = useState([]); // offene Anfragen (nur für Admins)
  // Gemeinsamer Kunden-Filter für Zeit buchen, Buchungen und Projekte ('' = alle); wird im Browser gemerkt
  const [kunde, setKundeState] = useState(() => {
    try {
      return localStorage.getItem('zeiterfassung.kunde') || '';
    } catch {
      return '';
    }
  });
  const setKunde = useCallback((value) => {
    setKundeState(value || '');
    try {
      if (value) localStorage.setItem('zeiterfassung.kunde', value);
      else localStorage.removeItem('zeiterfassung.kunde');
    } catch {
      /* privater Modus – dann eben nicht merken */
    }
  }, []);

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

  const reloadRoleRequests = useCallback(async () => {
    try {
      setRoleRequests(await roleRequestsApi.pending());
    } catch {
      setRoleRequests([]);
    }
  }, []);

  // Gemerkter Kunde existiert nicht mehr (umbenannt, Projekt gelöscht)? Dann Filter aufheben
  useEffect(() => {
    if (kunde && projects.length > 0 && !projects.some((p) => p.kundeName === kunde)) setKunde('');
  }, [projects, kunde, setKunde]);

  // Bei jedem Reiterwechsel neu laden, damit z. B. frisch registrierte Mitarbeiter sofort sichtbar sind
  useEffect(() => {
    if (me) reloadMasterData();
  }, [me, tab, reloadMasterData]);

  // Offene Anfragen für Admins; für alle: Rolle aktualisieren (z. B. nachdem eine Anfrage genehmigt wurde)
  useEffect(() => {
    if (!me) return;
    if (me.role === 'ADMIN') reloadRoleRequests();
    authApi
      .me()
      .then((fresh) => {
        if (fresh.role !== me.role) setMe(fresh);
      })
      .catch(() => {});
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [me?.userId, me?.role, tab]);

  /** Nach einer Änderung der eigenen Rolle: Benutzer neu laden, Admin-Reiter ggf. verlassen. */
  const refreshMe = useCallback(async () => {
    try {
      const fresh = await authApi.me();
      setMe(fresh);
      if (fresh.role !== 'ADMIN') {
        setTab((t) => (t === 'employees' || t === 'users' ? 'account' : t));
      }
    } catch {
      // 401 wird vom API-Modul behandelt
    }
  }, []);

  async function logout() {
    await authApi.logout().catch(() => {});
    setMe(null);
    setAuthMessage('Du wurdest abgemeldet.');
    setTab('book');
    setEmployees([]);
    setProjects([]);
  }

  if (checking) {
    return (
      <div className="loading-screen">
        <BrandMark height={56} />
      </div>
    );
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
  // Projekte, auf die der Benutzer buchen darf (für Admins alle)
  const missingProjects = !projects.some((p) => p.bookable !== false);
  const myName = me.employee ? `${me.employee.firstName} ${me.employee.lastName}` : me.email;

  const today = new Date().toLocaleDateString('de-DE', { weekday: 'long', day: 'numeric', month: 'long', year: 'numeric' });
  const selectTab = (id) => {
    setTab(id);
    setSaved(null);
  };

  return (
    <div className="shell">
      <aside className="sidebar">
        <div className="sidebar-brand">
          <BrandMark height={66} inverted />
        </div>
        <nav className="side-nav" aria-label="Hauptnavigation">
          {tabs.map((t) => {
            const Icon = t.icon;
            return (
              <button
                key={t.id}
                className={tab === t.id ? 'side-link active' : 'side-link'}
                aria-current={tab === t.id ? 'page' : undefined}
                onClick={() => selectTab(t.id)}
              >
                <Icon size={18} strokeWidth={2} aria-hidden="true" />
                <span>{t.label}</span>
                {t.id === 'users' && roleRequests.length > 0 && (
                  <span className="nav-count" aria-label={`${roleRequests.length} offene Anfragen`}>{roleRequests.length}</span>
                )}
              </button>
            );
          })}
        </nav>
        <div className="side-user">
          <span className="avatar" aria-hidden="true">{initials(myName)}</span>
          <div className="side-user-text">
            <span className="side-user-name">{myName}</span>
            <span className="side-user-role">{isAdmin ? 'Admin' : 'Mitarbeiter'}</span>
          </div>
          <button className="icon-btn" onClick={logout} title="Abmelden" aria-label="Abmelden">
            <LogOut size={18} />
          </button>
        </div>
      </aside>

      {/* Kopfzeile nur auf dem Handy */}
      <header className="mobile-header">
        <BrandMark height={34} showProduct={false} />
        <button className="icon-btn dark" onClick={logout} aria-label="Abmelden">
          <LogOut size={20} />
        </button>
      </header>

      <div className="main">
        <div className="topbar">
          <div>
            <p className="topbar-greeting">
              {greeting()}, {me.employee?.firstName || myName}
            </p>
            <p className="topbar-date">{today}</p>
          </div>
          <span className={isAdmin ? 'role-badge admin' : 'role-badge'}>{isAdmin ? 'Admin' : 'Mitarbeiter'}</span>
        </div>

      <main className="content">
        {loadError && <Notice type="error">{loadError}</Notice>}
        {kunde && ['book', 'records', 'projects'].includes(tab) && (
          <div className="kunde-filter-bar" role="status">
            <Filter size={15} aria-hidden="true" />
            <span>
              Gefiltert nach Kunde: <strong>{kunde}</strong>
              <span className="muted"> · gilt für Zeit buchen, Buchungen und Projekte</span>
            </span>
            <button type="button" className="link with-icon" onClick={() => setKunde('')}>
              <X size={14} aria-hidden="true" /> Filter aufheben
            </button>
          </div>
        )}
        {isAdmin && roleRequests.length > 0 && tab !== 'users' && (
          <Notice type="info">
            {roleRequests.length === 1
              ? `${roleRequests[0].name} hat Admin-Rechte angefordert.`
              : `${roleRequests.length} offene Anfragen nach Admin-Rechten.`}{' '}
            <button className="link" onClick={() => setTab('users')}>Jetzt ansehen</button>
          </Notice>
        )}

        {tab === 'book' && (
          <section className="card narrow">
            <h2>Arbeitszeit buchen</h2>
            {missingProjects ? (
              <div className="empty">
                <p>
                  {projects.length === 0
                    ? 'Es gibt noch keine Projekte, auf die du Zeit buchen kannst. Lege zuerst ein Projekt an.'
                    : 'Dir ist noch kein offenes Projekt zugeordnet. Lege ein neues Projekt an oder bitte einen Admin, dich zuzuordnen.'}
                </p>
                <button className="btn primary" onClick={() => setTab('projects')}>Projekt anlegen</button>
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
                  kunde={kunde}
                  onKundeChange={setKunde}
                />
              </>
            )}
          </section>
        )}

        {tab === 'records' && (
          <RecordsView employees={employees} projects={projects} isAdmin={isAdmin} kunde={kunde} onKundeChange={setKunde} />
        )}

        {tab === 'employees' && isAdmin && (
          <EmployeesView me={me} employees={employees} onChanged={reloadMasterData} onMeChanged={refreshMe} />
        )}

        {tab === 'projects' && (
          <ProjectsView
            isAdmin={isAdmin}
            projects={projects}
            employees={employees}
            onChanged={reloadMasterData}
            kunde={kunde}
            onKundeChange={setKunde}
          />
        )}

        {tab === 'users' && isAdmin && (
          <UsersView me={me} employees={employees} onMeChanged={refreshMe} requests={roleRequests} onRequestsChanged={reloadRoleRequests} />
        )}

        {tab === 'account' && <AccountView me={me} onMeChanged={refreshMe} />}
      </main>
        <footer className="app-footer">
          {BRAND.company} · {BRAND.product}
        </footer>
      </div>

      {/* Navigation unten auf dem Handy */}
      <nav className="bottom-nav" aria-label="Navigation">
        {tabs.map((t) => {
          const Icon = t.icon;
          return (
            <button
              key={t.id}
              className={tab === t.id ? 'bottom-link active' : 'bottom-link'}
              aria-current={tab === t.id ? 'page' : undefined}
              onClick={() => selectTab(t.id)}
            >
              <span className="bottom-icon">
                <Icon size={20} aria-hidden="true" />
                {t.id === 'users' && roleRequests.length > 0 && <span className="nav-dot" aria-hidden="true" />}
              </span>
              <span>{t.short}</span>
            </button>
          );
        })}
      </nav>
    </div>
  );
}
