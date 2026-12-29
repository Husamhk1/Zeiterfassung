# Datenschema der Zeiterfassung

![Datenschema](datenschema.png)

Die Datenbank ist **SQLite** (eine Datei, standardmäßig `databank/zeiterfassung.db`).
Die Tabellen legt die App beim Start selbst an – aus [`src/main/resources/schema.sql`](../src/main/resources/schema.sql)
(`CREATE TABLE IF NOT EXISTS`). Spalten, die später dazugekommen sind, ergänzt `Database.migrate()`
in bestehenden Datenbanken.

## Tabellen

| Tabelle | Inhalt | Wichtige Regeln in der Datenbank |
|---|---|---|
| `employees` | Mitarbeiter (Vorname, Nachname, E-Mail, Position) | `email` eindeutig |
| `projects` | Projekte mit Nummer, Name, **Kunde** (`kunde_name`) und Beschreibung | `project_number` eindeutig; `kunde_name` darf bei alten Projekten leer sein |
| `time_records` | Zeitbuchungen: wer, auf welches Projekt, von–bis, Pause, Kommentar | `end_time > start_time`, `break_minutes ≥ 0`; Index auf (`employee_id`, `start_time`) |
| `project_members` | Welche Mitarbeiter auf ein Projekt buchen dürfen | Schlüssel aus Projekt + Mitarbeiter; **kein Eintrag = Projekt für alle offen** |
| `users` | Benutzerkonten zum Anmelden, je Mitarbeiter höchstens eins | `email` und `employee_id` eindeutig; `role` ist `ADMIN` oder `EMPLOYEE` |
| `auth_tokens` | Angemeldete Sitzungen (nur der SHA-256-Hash des Tokens wird gespeichert) | wird mit dem Konto gelöscht (CASCADE) |
| `role_requests` | Anfragen von Mitarbeitern nach Admin-Rechten | höchstens **eine offene** Anfrage je Benutzer (partieller UNIQUE-Index) |
| `absences` | Abwesenheiten (Urlaub, Krankheit) | `end_date ≥ start_date` – vorbereitet, in der App noch nicht benutzt |

Zeitpunkte stehen als Text im Format `yyyy-MM-ddTHH:mm:ss`, damit SQLite sie richtig vergleicht und sortiert.
Fremdschlüssel prüft SQLite nur mit `PRAGMA foreign_keys = ON` – das setzt die App bei jeder Verbindung.

## Beziehungen

| Von (viele) | Nach (eins) | Bedeutung | Beim Löschen von „eins“ |
|---|---|---|---|
| `time_records.employee_id` | `employees` | Mitarbeiter bucht Zeiten | gesperrt, solange Buchungen existieren |
| `time_records.project_id` | `projects` | Buchung gehört zu einem Projekt | gesperrt, solange Buchungen existieren |
| `project_members.project_id` | `projects` | Zuordnung zu einem Projekt | Zuordnung wird mitgelöscht (CASCADE) |
| `project_members.employee_id` | `employees` | zugeordneter Mitarbeiter | Zuordnung wird mitgelöscht (CASCADE) |
| `users.employee_id` | `employees` | Konto eines Mitarbeiters (**1 : 1**) | gesperrt, solange ein Konto existiert |
| `auth_tokens.user_id` | `users` | Sitzung eines Kontos | Sitzungen werden mitgelöscht (CASCADE) |
| `role_requests.user_id` | `users` | wer die Anfrage stellt | Anfragen werden mitgelöscht (CASCADE) |
| `role_requests.decided_by` | `users` | welcher Admin entschieden hat (optional) | Feld wird geleert (SET NULL) |
| `absences.employee_id` | `employees` | Abwesenheit eines Mitarbeiters | gesperrt, solange Abwesenheiten existieren |

## Regeln, die die App zusätzlich prüft

Diese Regeln stehen nicht in der Datenbank, sondern im Java-Code:

- **Überschneidungen** (`TimeRecordDao.checkOverlap`): Buchungen eines Mitarbeiters dürfen sich zeitlich nur
  überschneiden, wenn die Projekte **verschiedene Kunden** haben. Für denselben Kunden – oder wenn ein Projekt
  keinen Kunden hat – ist eine Überschneidung gesperrt. Direkt anschließende Zeiten (Ende 11:30, Beginn 11:30) sind erlaubt.
- **Buchbare Projekte** (`ProjectDao.isOpenFor`): Ohne Admin-Rechte nur auf offene oder zugeordnete Projekte buchen.
- **Eigene Daten**: Mitarbeiter sehen, buchen, ändern und exportieren nur ihre eigenen Zeiten.
- **Rollen** (`UserController`): Der letzte Admin kann nicht herabgestuft oder gelöscht werden; Rollenänderungen
  brauchen den Admin-Code.
- **Passwörter** (`PasswordHasher`): PBKDF2-HMAC-SHA256 mit 210.000 Durchläufen und Salt; das Passwort selbst wird nie gespeichert.

## Bild aktualisieren

Nach einer Änderung an `schema.sql`:

1. In [`datenschema.html`](datenschema.html) die Tabelle im Objekt `T` (Spalten) und – bei neuen Fremdschlüsseln –
   die Liste `R` (Beziehungen) anpassen.
2. Die Datei im Browser öffnen und die Seite als Bild speichern (z. B. mit einem Screenshot-Werkzeug)
   unter `docs/datenschema.png`.
3. Diese Beschreibung hier mit anpassen.
