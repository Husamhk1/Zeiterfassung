# Testdaten

`zeiterfassung-testdaten.db` ist eine fertige Datenbank zum **Ausprobieren** der App
(erfundene Personen, Firma „Muster Firma“).

> ⚠️ **Nur zum Testen!** Alle Konten haben das öffentlich bekannte Passwort `Test1234!`.
> Diese Datei niemals im echten Betrieb verwenden.

## Inhalt

| Konto (E-Mail)                    | Rolle       | Position            |
|-----------------------------------|-------------|---------------------|
| clara.schneider@muster-firma.de   | Admin       | Geschäftsführerin   |
| markus.vogel@muster-firma.de      | Admin       | Teamleiter          |
| tom.becker@muster-firma.de        | Mitarbeiter | Softwareentwickler  |
| lea.klein@muster-firma.de         | Mitarbeiter | Projektmanagerin    |
| jonas.weber@muster-firma.de       | Mitarbeiter | Servicetechniker    |
| sara.oeztuerk@muster-firma.de     | Mitarbeiter | UX-Designerin       |
| *Nina Wolf* (nina.wolf@…)         | kein Konto  | Werkstudentin       |

**Passwort für alle Konten:** `Test1234!`

| Projekt                      | Zugeordnet          |
|------------------------------|---------------------|
| PRJ-101 Website-Relaunch     | alle (offen)        |
| PRJ-102 ERP-Einführung       | Tom, Lea            |
| PRJ-103 Interne Aufgaben     | alle (offen)        |
| PRJ-104 Kunde Hoffmann AG    | Jonas               |
| PRJ-105 App für Außendienst  | Tom, Sara, Jonas    |

4.947 Buchungen: die ganzen Jahre **2024** und **2025** (als Vorjahre für die Vergleichsgrafik) und
02.01.–18.12.**2026** (werktags ohne bundesweite Feiertage, mit Pausen, Kommentaren, Nachtschichten;
Sara ist seit März 2026, Nina seit Oktober 2026 im Team). Mehrere Mitarbeiter arbeiten gleichzeitig an
denselben Projekten. In der App unter **Buchungen** einen Monat wählen; in der Grafik auf **Jahr** oder
**Mitarbeiter** schalten.

## Verwenden

Server beenden (`Strg + C`), dann im Projektordner:

```cmd
copy databank\zeiterfassung.db databank\zeiterfassung_sicherung.db
copy /Y testdaten\zeiterfassung-testdaten.db databank\zeiterfassung.db
```

(Bash: `cp databank/zeiterfassung.db databank/zeiterfassung_sicherung.db` und
`cp testdaten/zeiterfassung-testdaten.db databank/zeiterfassung.db`)

Danach Server starten und z. B. mit `clara.schneider@muster-firma.de` / `Test1234!` anmelden.
Zurück zu den eigenen Daten: Sicherung wieder nach `databank\zeiterfassung.db` kopieren.

## Neu erzeugen

```bash
python testdaten/testdaten_erzeugen.py
```
