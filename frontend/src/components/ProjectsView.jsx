import { useState } from 'react';
import { projectsApi } from '../api.js';
import MasterDataView from './MasterDataView.jsx';
import Notice from './Notice.jsx';
import { UserPlus } from 'lucide-react';

const PROJECT_FIELDS = [
  { name: 'projectNumber', label: 'Projektnummer', required: true },
  { name: 'projectName', label: 'Projektname', required: true },
  { name: 'kundeName', label: 'Kunde', required: true },
  { name: 'description', label: 'Beschreibung', wide: true },
];

const describe = (p) => `${p.projectNumber} – ${p.projectName}${p.kundeName ? ` (${p.kundeName})` : ''}`;

/** Auswahl „Kunde“ über der Projekttabelle – derselbe Filter wie unter Zeit buchen und Buchungen. */
function KundeFilter({ projects, shown, kunde, onKundeChange }) {
  const kunden = [...new Set(projects.map((p) => p.kundeName).filter(Boolean))].sort((a, b) => a.localeCompare(b, 'de'));
  return (
    <div className="filters project-filters">
      <label>
        Kunde
        <select value={kunde} onChange={(e) => onKundeChange(e.target.value)}>
          <option value="">Alle Kunden</option>
          {kunden.map((k) => (
            <option key={k} value={k}>
              {k}
            </option>
          ))}
        </select>
      </label>
      <span className="muted small">
        {kunde ? `${shown} von ${projects.length} Projekten` : `${projects.length} Projekte`}
      </span>
    </div>
  );
}

/**
 * Projekte. Admins verwalten Projekte und ordnen Mitarbeiter zu.
 * Ein Projekt ohne Zuordnung ist für alle offen.
 */
export default function ProjectsView({ isAdmin, projects, employees, onChanged, kunde = '', onKundeChange = () => {} }) {
  const [assigning, setAssigning] = useState(null);
  const visible = isAdmin ? projects : projects.filter((p) => p.bookable !== false);
  const filtered = kunde ? visible.filter((p) => p.kundeName === kunde) : visible;
  const filter = <KundeFilter projects={visible} shown={filtered.length} kunde={kunde} onKundeChange={onKundeChange} />;

  if (!isAdmin) {
    return (
      <MasterDataView
        title="Projekte"
        singular="Projekt"
        api={projectsApi}
        fields={PROJECT_FIELDS}
        items={filtered}
        emptyText={kunde ? `Keine Projekte für ${kunde}.` : undefined}
        onChanged={onChanged}
        describe={describe}
        canCreate
        canModify={false}
        intro={
          <>
            <p className="hint">
              Auf diese Projekte kannst du Zeit buchen. Neue Projekte, die du anlegst, sind für alle offen.
              Ändern oder löschen können Projekte nur Admins.
            </p>
            {filter}
          </>
        }
      />
    );
  }

  const employeeName = (id) => {
    const e = employees.find((x) => x.id === id);
    return e ? `${e.firstName} ${e.lastName}` : `#${id}`;
  };

  return (
    <MasterDataView
      title="Projekte"
      singular="Projekt"
      api={projectsApi}
      fields={PROJECT_FIELDS}
      items={filtered}
      emptyText={kunde ? `Keine Projekte für ${kunde}.` : undefined}
      onChanged={onChanged}
      describe={describe}
      intro={
        <>
          <p className="hint">
            Projekte ohne zugeordnete Mitarbeiter sind für alle offen. Sobald du Mitarbeiter zuordnest,
            können nur noch diese auf das Projekt buchen.
          </p>
          {filter}
        </>
      }
      extraColumns={[
        {
          label: 'Mitarbeiter',
          render: (p) => <MembersSummary ids={p.memberIds || []} name={employeeName} />,
        },
      ]}
      extraActions={(p) => (
        <button className="btn small ghost with-icon" onClick={() => setAssigning(p)}>
          <UserPlus size={15} /> Zuordnen
        </button>
      )}
      panel={
        assigning && (
          <MembersPanel
            key={assigning.id}
            project={assigning}
            employees={employees}
            onClose={() => setAssigning(null)}
            onSaved={() => {
              setAssigning(null);
              onChanged();
            }}
          />
        )
      }
    />
  );
}

function MembersSummary({ ids, name }) {
  if (ids.length === 0) {
    return <span className="badge-open">Alle (offen)</span>;
  }
  const names = ids.map(name);
  const shown = names.slice(0, 3).join(', ');
  return (
    <span title={names.join(', ')}>
      {shown}
      {names.length > 3 && <span className="muted"> +{names.length - 3} weitere</span>}
    </span>
  );
}

/** Auswahl der Mitarbeiter für ein Projekt. */
function MembersPanel({ project, employees, onClose, onSaved }) {
  const [selected, setSelected] = useState(() => new Set(project.memberIds || []));
  const [filter, setFilter] = useState('');
  const [error, setError] = useState(null);
  const [busy, setBusy] = useState(false);

  const toggle = (id) => {
    const next = new Set(selected);
    if (next.has(id)) next.delete(id);
    else next.add(id);
    setSelected(next);
  };

  const visible = employees.filter((e) =>
    `${e.firstName} ${e.lastName} ${e.email}`.toLowerCase().includes(filter.trim().toLowerCase())
  );

  async function save() {
    setError(null);
    setBusy(true);
    try {
      await projectsApi.setMembers(project.id, [...selected]);
      onSaved();
    } catch (err) {
      setError(err.message);
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="edit-panel members-panel">
      <h3>
        Mitarbeiter für {project.projectNumber} – {project.projectName}
        {project.kundeName ? ` (${project.kundeName})` : ''}
      </h3>
      {error && <Notice type="error">{error}</Notice>}
      <p className="hint">
        {selected.size === 0
          ? 'Niemand ausgewählt: Das Projekt ist für alle Mitarbeiter offen.'
          : `${selected.size} ausgewählt: Nur diese Mitarbeiter (und Admins) können auf das Projekt buchen. Bereits vorhandene Buchungen bleiben erhalten.`}
      </p>
      {employees.length > 8 && (
        <input
          type="search"
          className="members-search"
          placeholder="Mitarbeiter suchen …"
          value={filter}
          onChange={(e) => setFilter(e.target.value)}
        />
      )}
      <div className="members-list">
        {visible.map((e) => (
          <label key={e.id} className="checkbox member">
            <input type="checkbox" checked={selected.has(e.id)} onChange={() => toggle(e.id)} />
            <span>
              {e.firstName} {e.lastName}
              <span className="muted small"> · {e.email}</span>
            </span>
          </label>
        ))}
        {visible.length === 0 && <p className="muted">Keine Treffer.</p>}
      </div>
      <div className="row-actions end">
        {selected.size > 0 && (
          <button type="button" className="btn ghost" onClick={() => setSelected(new Set())}>
            Alle abwählen (für alle offen)
          </button>
        )}
        <button type="button" className="btn ghost" onClick={onClose}>
          Abbrechen
        </button>
        <button type="button" className="btn primary" onClick={save} disabled={busy}>
          {busy ? 'Speichern …' : 'Zuordnung speichern'}
        </button>
      </div>
    </div>
  );
}
