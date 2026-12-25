-- Datenbankschema der Zeiterfassung.
-- Wird beim Start automatisch ausgeführt (CREATE TABLE IF NOT EXISTS).
-- Übersicht als Bild und Beschreibung aller Tabellen: docs/datenschema.png und docs/DATENSCHEMA.md
-- Neue Tabelle oder Spalte? Dort ebenfalls anpassen (und neue Spalten zusätzlich in Database.migrate()).

CREATE TABLE IF NOT EXISTS employees (
    employee_id INTEGER PRIMARY KEY AUTOINCREMENT,
    first_name  TEXT NOT NULL,
    last_name   TEXT NOT NULL,
    email       TEXT NOT NULL UNIQUE,
    position    TEXT
);

CREATE TABLE IF NOT EXISTS projects (
    project_id     INTEGER PRIMARY KEY AUTOINCREMENT,
    project_number TEXT NOT NULL UNIQUE,
    project_name   TEXT NOT NULL,
    kunde_name     TEXT,          -- Kunde des Projekts (bestehende DBs bekommen die Spalte beim Start, siehe Database.migrate)
    description    TEXT
);

-- start_time / end_time: ISO-8601 Datum + Uhrzeit, z. B. 2026-12-15T08:00
CREATE TABLE IF NOT EXISTS time_records (
    time_record_id INTEGER PRIMARY KEY AUTOINCREMENT,
    employee_id    INTEGER NOT NULL REFERENCES employees (employee_id),
    project_id     INTEGER NOT NULL REFERENCES projects (project_id),
    start_time     TEXT    NOT NULL,
    end_time       TEXT    NOT NULL,
    break_minutes  INTEGER NOT NULL DEFAULT 0 CHECK (break_minutes >= 0),
    comment        TEXT,
    CHECK (end_time > start_time)
);

CREATE INDEX IF NOT EXISTS idx_time_records_employee ON time_records (employee_id, start_time);

-- Für spätere Erweiterung (Urlaub, Krankheit, ...)
CREATE TABLE IF NOT EXISTS absences (
    absence_id  INTEGER PRIMARY KEY AUTOINCREMENT,
    employee_id INTEGER NOT NULL REFERENCES employees (employee_id),
    type        TEXT    NOT NULL,
    start_date  TEXT    NOT NULL,
    end_date    TEXT    NOT NULL,
    CHECK (end_date >= start_date)
);

-- Benutzerkonten. Jedes Konto gehört zu genau einem Mitarbeiter.
-- role: ADMIN = Zugriff auf alle Daten, EMPLOYEE = nur eigene Buchungen
CREATE TABLE IF NOT EXISTS users (
    user_id       INTEGER PRIMARY KEY AUTOINCREMENT,
    email         TEXT    NOT NULL UNIQUE COLLATE NOCASE,
    password_hash TEXT    NOT NULL,
    role          TEXT    NOT NULL CHECK (role IN ('ADMIN', 'EMPLOYEE')),
    employee_id   INTEGER NOT NULL UNIQUE REFERENCES employees (employee_id),
    created_at    TEXT    NOT NULL
);

-- Anmelde-Tokens. Gespeichert wird nur ein SHA-256-Hash, nie das Token selbst.
CREATE TABLE IF NOT EXISTS auth_tokens (
    token_hash TEXT    PRIMARY KEY,
    user_id    INTEGER NOT NULL REFERENCES users (user_id) ON DELETE CASCADE,
    expires_at TEXT    NOT NULL
);

-- Zuordnung Projekt ↔ Mitarbeiter.
-- Hat ein Projekt KEINE Einträge hier, ist es für alle Mitarbeiter offen.
-- Hat es Einträge, dürfen nur diese Mitarbeiter (und Admins) darauf buchen.
CREATE TABLE IF NOT EXISTS project_members (
    project_id  INTEGER NOT NULL REFERENCES projects (project_id) ON DELETE CASCADE,
    employee_id INTEGER NOT NULL REFERENCES employees (employee_id) ON DELETE CASCADE,
    PRIMARY KEY (project_id, employee_id)
);

-- Anfragen von Mitarbeitern nach Admin-Rechten. Ein Admin genehmigt (mit Admin-Code) oder lehnt ab.
-- status: PENDING = offen, APPROVED = genehmigt, REJECTED = abgelehnt, WITHDRAWN = zurückgezogen
CREATE TABLE IF NOT EXISTS role_requests (
    request_id  INTEGER PRIMARY KEY AUTOINCREMENT,
    user_id     INTEGER NOT NULL REFERENCES users (user_id) ON DELETE CASCADE,
    reason      TEXT,
    status      TEXT    NOT NULL DEFAULT 'PENDING'
                CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'WITHDRAWN')),
    created_at  TEXT    NOT NULL,
    decided_at  TEXT,
    decided_by  INTEGER REFERENCES users (user_id) ON DELETE SET NULL
);

-- Pro Benutzer höchstens eine offene Anfrage
CREATE UNIQUE INDEX IF NOT EXISTS idx_role_requests_one_pending ON role_requests (user_id) WHERE status = 'PENDING';
