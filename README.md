# Zeiterfassung

Web-Anwendung zur Arbeitszeiterfassung: **Spring Boot** (REST-API, Java 17) mit **SQLite**
und einer **React**-Oberfläche.

Funktionen:
- **Konten mit Rollen:** Jeder kann sich registrieren. **Admins** (mit Admin-Code) sehen und verwalten alle Daten,
  **Mitarbeiter** sehen, buchen, ändern, löschen und exportieren nur ihre eigenen Zeiten und dürfen neue
  Projekte anlegen – Projekte ändern oder löschen dürfen nur Admins
- **Projekte Mitarbeitern zuordnen:** Projekte ohne Zuordnung sind für alle offen. Sind Mitarbeiter zugeordnet,
  können nur diese (und Admins) darauf buchen. Alte Buchungen bleiben beim Entfernen erhalten
- Arbeitszeit buchen (Mitarbeiter, Projekt, Datum, Beginn, Ende, Pause, Kommentar);
  die Netto-Arbeitszeit wird automatisch berechnet, Nachtschichten über Mitternacht sind möglich
- **Tag auf mehrere Projekte/Kunden aufteilen:** beliebig viele Buchungen pro Tag; unter dem Formular zeigt die
  **Tagesübersicht** alle Buchungen des Tages mit Summe und Lücken; jede Buchung lässt sich dort direkt
  **bearbeiten oder löschen**. „Anschließend buchen“ setzt den Beginn auf das Ende der letzten Buchung. **Überschneidungen** werden erkannt und vom Server abgelehnt (409); direkt
  aneinander anschließende Zeiten (Ende 11:30, Beginn 11:30) sind erlaubt
- **Gemeinsamer Kunden-Filter:** Die Auswahl **Kunde** gilt zusammen für „Buchungen“ (Liste, Summen, Grafik,
  Export) und „Zeit buchen“ (Projektauswahl). Die Projekte-Ansicht zeigt immer alle Projekte mit Spalte „Kunde“. Ein Hinweis oben zeigt den aktiven
  Kunden und hebt den Filter mit einem Klick auf; der Browser merkt sich die Auswahl. Ohne Filter steht der Kunde
  in Klammern hinter jedem Projekt
- **Parallel für verschiedene Kunden:** Für einen **anderen Kunden** darf sich eine Buchung zeitlich überschneiden
  (z. B. 8–12 Uhr Kunde A, 10–14 Uhr Kunde B); beide Zeiten zählen für ihren Kunden voll, die Tagesübersicht
  markiert sie als „parallel“. Für **denselben Kunden** – oder wenn ein Projekt noch keinen Kunden hat – bleibt
  eine Überschneidung gesperrt
- Buchungen ansehen, nach Mitarbeiter, **Kunde**, Projekt und Monat filtern, mit Summen; Spalte „Kunde“ in der
  Liste. Bei gewähltem Kunden zeigt die Projektauswahl nur dessen Projekte; Grafik und Export folgen dem Filter
- **Grafik „Geleistete Stunden im Vergleich zum Vorjahr“:** kumulierter Verlauf gegenüber dem Vorjahr
  (mit denselben Filtern), Summen und Differenz (im laufenden Zeitraum bis zum heutigen Tag),
  Werte pro Tag beim Überfahren, umschaltbar auf eine Tabelle
  - **Monat | Jahr:** gewählter Monat gegen denselben Monat im Vorjahr, oder das ganze Jahr (Jan–Dez) kumuliert
    gegen das Vorjahr; die Jahrestabelle zeigt die Werte je Monat
  - **Stunden | Tage:** Anzeige in Stunden oder Arbeitstagen (1 Tag = 8 Stunden), gilt auch für die Summen
    über der Buchungsliste
  - **Gesamt | Mitarbeiter** (nur Admins): bis zu 3 Mitarbeiter gleichzeitig als eigene Linien vergleichen,
    per Klick auf die Namen an- und abwählen (durchgezogen = dieses Jahr, gestrichelt = Vorjahr).
    Mehr als 3 Farben wären bei Farbsehschwäche nicht sicher unterscheidbar. Mitarbeiter sehen weiterhin
    nur ihre eigenen Stunden.
  - **Alle anzeigen:** alle Mitarbeiter (bis 8) gleichzeitig als Linien, jede mit fester Farbe und Namen am
    Linienende. Name überfahren hebt die Linie hervor und blendet ihr Vorjahr gestrichelt ein; Klick heftet
    die Hervorhebung fest, zweiter Klick löst sie.
  - alle Einstellungen merkt sich der Browser
- Buchungen bearbeiten und löschen
- **Export als Excel und PDF** – für einen Mitarbeiter, ein Projekt oder alle, jeweils für den gewählten Monat
  (Excel mit Summenformeln und Blatt „Summen“, PDF als Zeitnachweis mit Unterschriftenfeldern)
- Mitarbeiter und Projekte anlegen, bearbeiten und löschen
- **Kunde je Projekt** (Spalte `kunde_name`): Pflichtfeld beim Anlegen und Ändern. Projekte von vorher haben
  noch keinen Kunden; beim Bearbeiten wird er nachgetragen

## Voraussetzungen

- Java 17 oder neuer
- Maven 3.8+
- Node.js 18+ (nur für die Oberfläche)

## Starten

### Variante A: alles über Spring Boot (ein Server)

```bash
cd frontend
npm install
npm run build          # baut die Oberfläche nach src/main/resources/static
cd ..
mvn spring-boot:run
```

Dann im Browser öffnen: **http://localhost:8080**

### Variante B: Entwicklung mit automatischem Neuladen

Zwei Terminals:

```bash
# Terminal 1 – Backend
mvn spring-boot:run

# Terminal 2 – Oberfläche
cd frontend
npm install
npm run dev
```

Dann im Browser öffnen: **http://localhost:5173** (Anfragen an `/api` werden automatisch an Port 8080 weitergeleitet).

### Admin-Code festlegen (wichtig!)

Wer sich mit dem Admin-Code registriert, bekommt Zugriff auf **alle** Daten. Ohne Code ist die Admin-Registrierung
abgeschaltet. Den Code am besten nicht in eine Datei schreiben, sondern beim Start setzen:

```bash
# Linux/macOS
ZEITERFASSUNG_ADMIN_CODE='ein-langer-geheimer-code' mvn spring-boot:run

# Windows PowerShell
$env:ZEITERFASSUNG_ADMIN_CODE = 'ein-langer-geheimer-code'; mvn spring-boot:run
```

Danach registriert sich der/die Vorgesetzte unter „Konto erstellen“, setzt den Haken
„Ich bin Vorgesetzte/r“ und gibt den Code ein. Alle anderen registrieren sich ohne Code als Mitarbeiter.
**Rollen ändern geht nur mit dem Admin-Code** – er wird bei jeder Änderung abgefragt:
- Admins ändern Rollen im Menüpunkt **Mitarbeiter** (Spalte „Rolle“) oder unter **Benutzer & Rechte**.
- Mitarbeiter können unter **Mein Konto** mit dem Code selbst Admin werden.
- Nach 5 falschen Codes ist Rollen ändern für dieses Konto 15 Minuten gesperrt.
- Ohne Code: Mitarbeiter können unter **Mein Konto** Admin-Rechte **anfordern** (optional mit Begründung).
  Admins sehen offene Anfragen als Zähler im Menü und unter **Benutzer & Rechte** und können sie genehmigen
  (mit Admin-Code) oder ablehnen. Der Code wird dabei nie an den Mitarbeiter weitergegeben – es gibt keinen
  E-Mail- oder SMS-Versand.
- Der letzte Admin kann nicht herabgestuft werden.

### Beispieldaten

```bash
mvn spring-boot:run -Dspring-boot.run.arguments=--zeiterfassung.demo=true
```

legt beim ersten Start zwei Mitarbeiter, zwei Projekte und drei Buchungen an (nur wenn die Datenbank leer ist),
dazu zwei Demo-Konten: `max.mustermann@example.com` (Admin) und `erika.musterfrau@example.com` (Mitarbeiterin),
beide mit dem Passwort `demo-passwort`. **Nur zum Ausprobieren – nicht im echten Betrieb verwenden.**

### Tests

```bash
mvn test
```

## Logo, Firmenname und Farben anpassen

Das Design ist auf **TRADUI Technologies** eingestellt (Anthrazit `#1f2023` und Orange `#f29327` aus dem Logo).

| Was                | Wo                                                                 |
|--------------------|--------------------------------------------------------------------|
| Logo (helle Flächen, PDF) | `frontend/public/logo.png`                                  |
| Logo für dunkle Seitenleiste | `frontend/public/logo-hell.png` (weiße Schrift)          |
| Bildzeichen / Browser-Symbol | `frontend/public/logo-icon.png`, `frontend/public/favicon.png` |
| Firmen-/App-Name   | `frontend/src/brand.js` (`company`, `product`, `tagline`)          |
| Farben Oberfläche  | `frontend/src/styles.css`, Variablen ganz oben (`--brand`, `--accent` …) |
| Farben PDF/Excel   | `frontend/src/brand.js` (`colors`)                                 |
| Seitentitel        | `frontend/index.html` (`<title>`)                                  |

Zum Austauschen die Dateien mit gleichem Namen ersetzen und danach `npm run build` im Ordner `frontend` ausführen.

## Konfiguration

In `src/main/resources/application.properties`:

| Eigenschaft          | Standard                      | Bedeutung                          |
|----------------------|-------------------------------|------------------------------------|
| `zeiterfassung.db`   | `databank/zeiterfassung.db`   | Pfad zur SQLite-Datei              |
| `zeiterfassung.admin-code` | *(leer)*                | Code für Admin-Registrierung       |
| `zeiterfassung.login-hours` | `12`                   | Gültigkeit einer Anmeldung (Std.)  |
| `zeiterfassung.demo` | `false`                       | Beispieldaten beim Start anlegen   |
| `server.port`        | `8080`                        | Port des Webservers                |

**Neue Spalten in bestehenden Datenbanken:** `schema.sql` legt Tabellen nur an, wenn sie fehlen
(`CREATE TABLE IF NOT EXISTS`) – eine neue Spalte kommt so nicht in eine vorhandene Datenbank. Dafür gibt es
`Database.migrate()` in `src/main/java/timesheet/db/Database.java`: Dort wird sie mit `addColumnIfMissing(...)` beim Start ergänzt (Beispiel: `projects.kunde_name`).
Neue Spalte also immer an **beiden** Stellen eintragen: in `schema.sql` und in `migrate()`.

Alles lässt sich auch beim Start überschreiben, z. B. `--zeiterfassung.db=C:\daten\zeit.db`
oder über die Umgebungsvariable `ZEITERFASSUNG_DB`.

## REST-API

Alle Antworten sind JSON. Fehler kommen als `{"message": "..."}` mit passendem Statuscode
(400 ungültige Eingabe, 401 nicht angemeldet, 403 keine Berechtigung, 404 nicht gefunden,
409 Konflikt – z. B. doppelte E-Mail oder sich überschneidende Buchungen).

Außer Registrieren und Anmelden braucht jede Anfrage den Header `Authorization: Bearer <token>`.

| Methode | Pfad                         | Beschreibung                                               |
|---------|------------------------------|------------------------------------------------------------|
| POST    | `/api/auth/register`         | Konto erstellen (`firstName`, `lastName`, `email`, `password`, optional `adminCode`) → Token |
| POST    | `/api/auth/login`            | Anmelden (`email`, `password`) → Token                     |
| POST    | `/api/auth/logout`           | Abmelden (Token wird ungültig)                             |
| GET     | `/api/auth/me`               | Angemeldeter Benutzer mit Rolle                            |
| POST    | `/api/auth/password`         | Passwort ändern – meldet alle anderen Geräte/Sitzungen ab  |
| GET     | `/api/users`                 | Alle Konten (nur Admin)                                    |
| PUT     | `/api/users/{id}/role`       | Rolle ändern, `{"role":"ADMIN","adminCode":"…"}` – Code Pflicht; Mitarbeiter nur eigene Rolle; 429 nach 5 Fehlversuchen |
| DELETE  | `/api/users/{id}`            | Konto löschen (nur Admin)                                  |
| POST    | `/api/role-requests`         | Admin-Rechte anfordern, `{"reason":"…"}` (Mitarbeiter)     |
| GET / DELETE | `/api/role-requests/mine` | eigene Anfrage ansehen / zurückziehen                     |
| GET     | `/api/role-requests`         | offene Anfragen (nur Admin)                                |
| POST    | `/api/role-requests/{id}/approve` | genehmigen, `{"adminCode":"…"}` (nur Admin)           |
| POST    | `/api/role-requests/{id}/reject`  | ablehnen (nur Admin)                                  |
| PUT     | `/api/projects/{id}/members` | Mitarbeiter zuordnen, `{"employeeIds":[1,4]}`; `[]` = für alle offen (nur Admin) |

Rechte: Mitarbeiter sehen in `/api/employees` nur sich selbst und in `/api/time-records` nur eigene Buchungen.
Mitarbeiter sehen offene und ihnen zugeordnete Projekte (Feld `bookable`) sowie Projekte, auf die sie früher
gebucht haben (`bookable: false`). **Anlegen** dürfen alle (neue Projekte sind für alle offen);
**ändern, löschen und zuordnen** dürfen nur Admins. Eigene Buchungen ändern und löschen dürfen alle.

| Aktion                         | Mitarbeiter        | Admin |
|--------------------------------|--------------------|-------|
| Zeit buchen                    | nur für sich       | für alle |
| Buchung ändern                 | nur eigene         | alle  |
| Buchung löschen                | nur eigene         | alle  |
| Projekt anlegen                | ✓                  | ✓     |
| Projekt ändern / löschen       | –                  | ✓     |
| Mitarbeiter einem Projekt zuordnen | –              | ✓     |
| Rolle ändern (mit Admin-Code)  | nur eigene         | alle  |
| Admin-Rechte anfordern         | ✓                  | –     |
| Anfragen genehmigen / ablehnen | –                  | ✓ (genehmigen mit Code) |
| Benutzer verwalten / löschen   | –                  | ✓     |

| Methode | Pfad                         | Beschreibung                                               |
|---------|------------------------------|------------------------------------------------------------|
| GET     | `/api/employees`             | alle Mitarbeiter                                           |
| POST    | `/api/employees`             | Mitarbeiter anlegen                                        |
| GET/PUT/DELETE | `/api/employees/{id}` | lesen / ändern / löschen                                   |
| GET     | `/api/projects`              | alle Projekte                                              |
| POST    | `/api/projects`              | Projekt anlegen                                            |
| GET/PUT/DELETE | `/api/projects/{id}`  | lesen / ändern / löschen                                   |
| GET     | `/api/time-records`          | Buchungen, Filter: `employeeId`, `projectId`, `kunde`, `from`, `to` |
| POST    | `/api/time-records`          | Buchung anlegen                                            |
| GET/PUT/DELETE | `/api/time-records/{id}` | lesen / ändern / löschen                                |

Beispiel für eine Buchung:

```json
{
  "employeeId": 1,
  "projectId": 2,
  "date": "2026-12-15",
  "startTime": "08:00",
  "endTime": "17:00",
  "breakMinutes": 60,
  "comment": "Konzept"
}
```

Antwort zusätzlich mit `id`, `workMinutes` (hier 480) und `endsNextDay`.

Mitarbeiter und Projekte, die noch Buchungen haben, können nicht gelöscht werden.

## Datenschema

![Datenschema der Zeiterfassung](docs/datenschema.png)

Quelle der Grafik: `docs/datenschema.html`. Nach Änderungen an `schema.sql` dort anpassen, im Browser öffnen
und neu als Bild speichern.

## Aufbau

```
src/main/java/timesheet/
├── ZeiterfassungApplication.java   Start (Spring findet alle Bausteine über ihre Annotationen)
├── DemoData.java                   Beispieldaten, nur mit zeiterfassung.demo=true
├── web/                            @RestController, Anmelde-Prüfung, JSON-Objekte (Dtos), Fehlerbehandlung
├── service/                        @Service: Regeln für Buchungen (Überschneidung, Transaktion)
├── auth/                           AuthService, Rechteprüfung (Access), Passwort-Hashing (PBKDF2), Rollen
├── dao/                            @Repository: SQL mit JdbcTemplate
├── model/                          Employee, Project, TimeRecord, Validation
└── db/                             DataSource, Schema + Migration (src/main/resources/schema.sql)

Ablauf einer Anfrage:  Browser → AuthInterceptor (Token prüfen) → Controller (Rechte: Access)
                       → Service (Regeln, Transaktion) → DAO (SQL) → SQLite

frontend/src/
├── App.jsx                         Reiter und Laden der Stammdaten
├── api.js                          Aufrufe der REST-API
├── format.js                       Datum/Stunden formatieren
├── export.js                       Excel- (exceljs) und PDF-Export (jsPDF)
└── components/
    ├── TimeRecordForm.jsx          Formular Zeit buchen / bearbeiten
    ├── RecordsView.jsx             Buchungsliste mit Filter und Summen
    ├── HoursComparisonChart.jsx    Grafik: Stunden im Vergleich zum Vorjahr
    ├── MasterDataView.jsx          Mitarbeiter- und Projektverwaltung
    ├── ProjectsView.jsx            Projekte inkl. Mitarbeiter-Zuordnung
    ├── AuthPage.jsx                Anmelden / Konto erstellen
    ├── UsersView.jsx               Benutzerkonten und Rollen (Admin)
    └── AccountView.jsx             Mein Konto, Passwort ändern
```

## Nächste Schritte

- E-Mail-Bestätigung bei der Registrierung und „Passwort vergessen“
- Schutz gegen viele falsche Anmeldeversuche (Rate-Limit)
- HTTPS beim Betrieb im Netzwerk (z. B. hinter einem Reverse-Proxy)
- Abwesenheiten (Urlaub, Krankheit) erfassen
- Export als CSV/PDF, Überstundenkonto, Wochenansicht
