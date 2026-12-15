# Zeiterfassung

Eine einfache Arbeitszeiterfassung in Java mit SQLite.
Mitarbeiter buchen ihre Arbeitszeit (Datum, Start, Ende, Pause, Kommentar) auf Projekte;
die Netto-Arbeitszeit wird automatisch berechnet.

## Voraussetzungen

- Java 17 oder neuer
- Maven 3.8+

## Starten

```bash
# Tests ausführen
mvn test

# App starten (legt die Datenbank automatisch an)
mvn compile exec:java

# Mit Beispieldaten (nur wenn die Datenbank noch leer ist)
mvn compile exec:java -Dexec.args="--demo"
```

## Datenbank

Standardmäßig liegt die Datenbank unter `databank/zeiterfassung.db` (relativ zum Projektordner).
Ein anderer Pfad lässt sich setzen über

- die System-Property `-Dzeiterfassung.db=/pfad/zur/datei.db` oder
- die Umgebungsvariable `ZEITERFASSUNG_DB`.

Die Tabellen werden beim Start aus `src/main/resources/schema.sql` angelegt.
Fremdschlüssel sind aktiviert, d. h. Buchungen für nicht existierende Mitarbeiter
oder Projekte werden abgelehnt.

| Tabelle        | Inhalt                                                   |
|----------------|----------------------------------------------------------|
| `employees`    | Mitarbeiter (Vorname, Nachname, E-Mail, Position)        |
| `projects`     | Projekte (Projektnummer, Name, Beschreibung)             |
| `time_records` | Zeitbuchungen (Start/Ende mit Datum, Pause in Minuten)   |
| `absences`     | Abwesenheiten (für spätere Erweiterung vorbereitet)      |

## Aufbau

```
src/main/java/timesheet/
├── Main.java              Einstiegspunkt
├── db/Database.java       Verbindung + Schema, konfigurierbarer Pfad
├── model/                 Employee, Project, TimeRecord (mit Validierung)
└── dao/                   EmployeeDao, ProjectDao, TimeRecordDao (SQL-Zugriff)
```

## Beispiel

```java
Database db = Database.fromConfiguration();
db.initSchema();

Employee max = new EmployeeDao(db).create(
        new Employee("Max", "Mustermann", "max@example.com", "Consultant"));
Project p = new ProjectDao(db).create(new Project("PRJ-001", "Website", null));

TimeRecordDao records = new TimeRecordDao(db);
records.create(TimeRecord.of(max.getId(), p.getId(), LocalDate.of(2026, 12, 15),
        "8:00", "17:00", 60, "Konzept"));           // 8,0 h

Duration dezember = records.totalWorkTime(max.getId(),
        LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31));
```

## Nächste Schritte

- Konsolenmenü oder Web-Oberfläche (z. B. Spring Boot + React)
- Monats-/Wochenauswertung, Überstunden, Export als CSV/PDF
- Abwesenheiten (Urlaub, Krankheit) erfassen
- Bearbeiten und Löschen von Buchungen
