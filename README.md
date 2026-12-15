# Zeiterfassung

Web-Anwendung zur Arbeitszeiterfassung: **Spring Boot** (REST-API, Java 17) mit **SQLite**
und einer **React**-Oberfläche.

Funktionen:
- Arbeitszeit buchen (Mitarbeiter, Projekt, Datum, Beginn, Ende, Pause, Kommentar);
  die Netto-Arbeitszeit wird automatisch berechnet, Nachtschichten über Mitternacht sind möglich
- Buchungen ansehen, nach Mitarbeiter, Projekt und Monat filtern, mit Summen
- Buchungen bearbeiten und löschen
- **Export als Excel und PDF** – für einen Mitarbeiter, ein Projekt oder alle, jeweils für den gewählten Monat
  (Excel mit Summenformeln und Blatt „Summen“, PDF als Zeitnachweis mit Unterschriftenfeldern)
- Mitarbeiter und Projekte anlegen, bearbeiten und löschen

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

### Beispieldaten

```bash
mvn spring-boot:run -Dspring-boot.run.arguments=--zeiterfassung.demo=true
```

legt beim ersten Start zwei Mitarbeiter, zwei Projekte und drei Buchungen an (nur wenn die Datenbank leer ist).

### Tests

```bash
mvn test
```

## Konfiguration

In `src/main/resources/application.properties`:

| Eigenschaft          | Standard                      | Bedeutung                          |
|----------------------|-------------------------------|------------------------------------|
| `zeiterfassung.db`   | `databank/zeiterfassung.db`   | Pfad zur SQLite-Datei              |
| `zeiterfassung.demo` | `false`                       | Beispieldaten beim Start anlegen   |
| `server.port`        | `8080`                        | Port des Webservers                |

Alles lässt sich auch beim Start überschreiben, z. B. `--zeiterfassung.db=C:\daten\zeit.db`
oder über die Umgebungsvariable `ZEITERFASSUNG_DB`.

## REST-API

Alle Antworten sind JSON. Fehler kommen als `{"message": "..."}` mit passendem Statuscode
(400 ungültige Eingabe, 404 nicht gefunden, 409 Konflikt, z. B. doppelte E-Mail).

| Methode | Pfad                         | Beschreibung                                               |
|---------|------------------------------|------------------------------------------------------------|
| GET     | `/api/employees`             | alle Mitarbeiter                                           |
| POST    | `/api/employees`             | Mitarbeiter anlegen                                        |
| GET/PUT/DELETE | `/api/employees/{id}` | lesen / ändern / löschen                                   |
| GET     | `/api/projects`              | alle Projekte                                              |
| POST    | `/api/projects`              | Projekt anlegen                                            |
| GET/PUT/DELETE | `/api/projects/{id}`  | lesen / ändern / löschen                                   |
| GET     | `/api/time-records`          | Buchungen, Filter: `employeeId`, `projectId`, `from`, `to` |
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

## Aufbau

```
src/main/java/timesheet/
├── ZeiterfassungApplication.java   Start, Konfiguration, Demo-Daten
├── web/                            REST-Controller, JSON-Objekte, Fehlerbehandlung
├── dao/                            Datenbankzugriff (JDBC)
├── model/                          Employee, Project, TimeRecord (mit Validierung)
└── db/                             Verbindung + Schema (src/main/resources/schema.sql)

frontend/src/
├── App.jsx                         Reiter und Laden der Stammdaten
├── api.js                          Aufrufe der REST-API
├── format.js                       Datum/Stunden formatieren
├── export.js                       Excel- (exceljs) und PDF-Export (jsPDF)
└── components/
    ├── TimeRecordForm.jsx          Formular Zeit buchen / bearbeiten
    ├── RecordsView.jsx             Buchungsliste mit Filter und Summen
    └── MasterDataView.jsx          Mitarbeiter- und Projektverwaltung
```

## Nächste Schritte

- Anmeldung (Spring Security), damit jeder nur seine eigenen Zeiten bucht
- Abwesenheiten (Urlaub, Krankheit) erfassen – Tabelle `absences` ist vorbereitet
- Export als CSV/PDF, Überstundenkonto, Wochenansicht
