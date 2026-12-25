import { useState } from 'react';
import Notice from './Notice.jsx';
import { Pencil, Trash2 } from 'lucide-react';

/**
 * Wiederverwendbare Ansicht für Stammdaten (Mitarbeiter, Projekte):
 * Formular zum Anlegen/Bearbeiten und Tabelle mit Bearbeiten/Löschen.
 *
 * Optional: `extraColumns` = [{ label, render(item) }] für zusätzliche Spalten,
 * `extraActions(item)` für zusätzliche Buttons je Zeile, `panel` wird über der Tabelle angezeigt.
 * Rechte: `canCreate` (Formular „Neu“) und `canModify` (Bearbeiten/Löschen); `readOnly` schaltet beides ab.
 */
export default function MasterDataView({
  title, singular, api, fields, items, onChanged, describe, readOnly,
  extraColumns = [], extraActions, panel, intro, emptyText = 'Noch keine Einträge.',
  canCreate = !readOnly, canModify = !readOnly,
}) {
  const empty = Object.fromEntries(fields.map((f) => [f.name, '']));
  const [form, setForm] = useState(empty);
  const [editingId, setEditingId] = useState(null);
  const [error, setError] = useState(null);
  const [info, setInfo] = useState(null);
  const [confirmDelete, setConfirmDelete] = useState(null);
  const [busy, setBusy] = useState(false);

  function reset() {
    setForm(empty);
    setEditingId(null);
  }

  async function submit(e) {
    e.preventDefault();
    setError(null);
    setInfo(null);
    setBusy(true);
    try {
      if (editingId) {
        const saved = await api.update(editingId, form);
        setInfo(`${describe(saved)} geändert.`);
      } else {
        const saved = await api.create(form);
        setInfo(`${describe(saved)} angelegt.`);
      }
      reset();
      onChanged();
    } catch (err) {
      setError(err.message);
    } finally {
      setBusy(false);
    }
  }

  async function remove(item) {
    setError(null);
    setInfo(null);
    try {
      await api.remove(item.id);
      setInfo(`${describe(item)} gelöscht.`);
      if (editingId === item.id) reset();
      onChanged();
    } catch (err) {
      setError(err.message);
    } finally {
      setConfirmDelete(null);
    }
  }

  return (
    <section className="card">
      <h2>{title}</h2>
      {intro}

      {error && <Notice type="error">{error}</Notice>}
      {info && <Notice type="success">{info}</Notice>}

      {canCreate && (
      <form className={editingId ? 'form inline-form editing' : 'form inline-form'} onSubmit={submit}>
        <h3>{editingId ? `${singular} bearbeiten` : `Neu: ${singular}`}</h3>
        <div className="grid-auto">
          {fields.map((f) => (
            <label key={f.name} className={f.wide ? 'wide' : ''}>
              <span>
                {f.label}
                {f.required && <span className="req"> *</span>}
              </span>
              <input
                type={f.type || 'text'}
                value={form[f.name] ?? ''}
                required={f.required}
                onChange={(e) => setForm({ ...form, [f.name]: e.target.value })}
              />
            </label>
          ))}
        </div>
        <div className="row-actions end">
          {editingId && (
            <button type="button" className="btn ghost" onClick={reset}>
              Abbrechen
            </button>
          )}
          <button type="submit" className="btn primary" disabled={busy}>
            {editingId ? 'Speichern' : 'Anlegen'}
          </button>
        </div>
      </form>
      )}

      {panel}

      {items.length === 0 ? (
        <p className="empty">{emptyText}</p>
      ) : (
        <div className="table-wrap">
          <table>
            <thead>
              <tr>
                {fields.map((f) => (
                  <th key={f.name}>{f.label}</th>
                ))}
                {extraColumns.map((c) => (
                  <th key={c.label}>{c.label}</th>
                ))}
                {canModify && <th aria-label="Aktionen" />}
              </tr>
            </thead>
            <tbody>
              {items.map((item) => (
                <tr key={item.id} className={editingId === item.id ? 'selected' : ''}>
                  {fields.map((f) => (
                    <td key={f.name} className={f.wide ? 'muted' : ''}>
                      {item[f.name]}
                    </td>
                  ))}
                  {extraColumns.map((c) => (
                    <td key={c.label}>{c.render(item)}</td>
                  ))}
                  {canModify && (
                  <td className="actions">
                    {confirmDelete === item.id ? (
                      <>
                        <button className="btn small danger" onClick={() => remove(item)}>Löschen</button>
                        <button className="btn small ghost" onClick={() => setConfirmDelete(null)}>Nein</button>
                      </>
                    ) : (
                      <>
                        {extraActions?.(item)}
                        <button
                          className="icon-action"
                          title="Bearbeiten"
                          aria-label="Bearbeiten"
                          onClick={() => {
                            setEditingId(item.id);
                            setForm(Object.fromEntries(fields.map((f) => [f.name, item[f.name] ?? ''])));
                            setError(null);
                            setInfo(null);
                          }}
                        >
                          <Pencil size={16} />
                        </button>
                        <button className="icon-action danger" title="Löschen" aria-label="Löschen" onClick={() => setConfirmDelete(item.id)}>
                          <Trash2 size={16} />
                        </button>
                      </>
                    )}
                  </td>
                  )}
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </section>
  );
}
