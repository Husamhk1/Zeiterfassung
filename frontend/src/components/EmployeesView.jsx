import { useCallback, useEffect, useState } from 'react';
import { employeesApi, usersApi } from '../api.js';
import MasterDataView from './MasterDataView.jsx';
import Notice from './Notice.jsx';
import RoleChangeDialog from './RoleChangeDialog.jsx';

const EMPLOYEE_FIELDS = [
  { name: 'firstName', label: 'Vorname', required: true },
  { name: 'lastName', label: 'Nachname', required: true },
  { name: 'email', label: 'E-Mail', type: 'email', required: true },
  { name: 'position', label: 'Position' },
];

/**
 * Mitarbeiterverwaltung (nur Admins) inkl. Spalte „Rolle“:
 * Hat ein Mitarbeiter ein Konto, kann seine Rolle direkt hier geändert werden.
 */
export default function EmployeesView({ me, employees, onChanged, onMeChanged }) {
  const [users, setUsers] = useState([]);
  const [roleError, setRoleError] = useState(null);
  const [roleInfo, setRoleInfo] = useState(null);
  const [pending, setPending] = useState(null); // { employee, account, role }

  const loadUsers = useCallback(async () => {
    try {
      setUsers(await usersApi.list());
    } catch (err) {
      setRoleError('Konten konnten nicht geladen werden: ' + err.message);
    }
  }, []);

  useEffect(() => {
    loadUsers();
  }, [loadUsers, employees]);

  const accountOf = (employeeId) => users.find((u) => u.employeeId === employeeId);

  async function confirmRole(adminCode) {
    const { employee, account, role } = pending;
    await usersApi.setRole(account.id, role, adminCode); // Fehler zeigt der Dialog an
    setPending(null);
    setRoleError(null);
    setRoleInfo(`${employee.firstName} ${employee.lastName} ist jetzt ${role === 'ADMIN' ? 'Admin' : 'Mitarbeiter'}.`);
    await loadUsers();
    if (account.id === me.userId) onMeChanged?.();
  }

  function renderRole(employee) {
    const account = accountOf(employee.id);
    if (!account) {
      return (
        <span className="badge-open" title="Rolle gibt es erst, wenn sich der Mitarbeiter mit dieser E-Mail registriert">
          Kein Konto
        </span>
      );
    }
    const isMe = account.id === me.userId;
    return (
      <select
        className="compact"
        value={account.role}
        aria-label={`Rolle von ${employee.firstName} ${employee.lastName}`}
        onChange={(e) => {
          setRoleInfo(null);
          setPending({ employee, account, role: e.target.value });
        }}
      >
        <option value="EMPLOYEE">Mitarbeiter{isMe ? ' (du)' : ''}</option>
        <option value="ADMIN">Admin{isMe ? ' (du)' : ''}</option>
      </select>
    );
  }

  return (
    <>
      {roleError && <Notice type="error">{roleError}</Notice>}
      {roleInfo && !roleError && <Notice type="success">{roleInfo}</Notice>}
      <MasterDataView
        title="Mitarbeiter"
        singular="Mitarbeiter"
        api={employeesApi}
        fields={EMPLOYEE_FIELDS}
        items={employees}
        onChanged={onChanged}
        describe={(e) => `${e.firstName} ${e.lastName}`}
        intro={
          <p className="hint">
            In der Spalte <strong>Rolle</strong> legst du fest, wer Admin ist – jede Änderung muss mit dem
            Admin-Code bestätigt werden. Admins sehen und verwalten alle Daten, Mitarbeiter nur ihre eigenen Buchungen. Mitarbeiter ohne Konto bekommen eine Rolle, sobald sie sich mit
            ihrer E-Mail-Adresse registrieren.
          </p>
        }
        extraColumns={[{ label: 'Rolle', render: renderRole }]}
      />
      {pending && (
        <RoleChangeDialog
          name={`${pending.employee.firstName} ${pending.employee.lastName}`}
          role={pending.role}
          onConfirm={confirmRole}
          onCancel={() => setPending(null)}
        />
      )}
    </>
  );
}
