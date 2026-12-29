"""Erzeugt die Test-Datenbank testdaten/zeiterfassung-testdaten.db.

Aufruf im Projektordner:  python testdaten/testdaten_erzeugen.py
Braucht nur Python 3 (keine weiteren Pakete). Eine vorhandene Testdatei wird überschrieben.
NUR ZUM TESTEN – alle Konten haben das bekannte Passwort Test1234!
"""
import sqlite3, hashlib, os, base64, random, datetime as dt
from pathlib import Path
ROOT = Path(__file__).resolve().parent.parent
SCHEMA = ROOT / 'src' / 'main' / 'resources' / 'schema.sql'
DB = ROOT / 'testdaten' / 'zeiterfassung-testdaten.db'
if DB.exists():
    DB.unlink()
PASSWORD='Test1234!'
random.seed(2026)

def pbkdf2(pw):  # gleiches Format wie timesheet.auth.PasswordHasher
    salt=os.urandom(16); it=210000
    h=hashlib.pbkdf2_hmac('sha256', pw.encode('utf-8'), salt, it, 32)
    return f"pbkdf2${it}${base64.b64encode(salt).decode()}${base64.b64encode(h).decode()}"

c=sqlite3.connect(str(DB)); c.execute('PRAGMA foreign_keys=ON')
for s in SCHEMA.read_text(encoding='utf-8').split(';'):
    s='\n'.join(l for l in s.splitlines() if not l.strip().startswith('--')).strip()
    if s: c.execute(s)

F='%Y-%m-%dT%H:%M:%S'; now=dt.datetime(2026,12,18,9,0).strftime(F)
employees=[ # Vorname, Nachname, E-Mail, Position, Rolle (None = kein Konto)
 ('Clara','Schneider','clara.schneider@muster-firma.de','Geschäftsführerin','ADMIN'),
 ('Markus','Vogel','markus.vogel@muster-firma.de','Teamleiter','ADMIN'),
 ('Tom','Becker','tom.becker@muster-firma.de','Softwareentwickler','EMPLOYEE'),
 ('Lea','Klein','lea.klein@muster-firma.de','Projektmanagerin','EMPLOYEE'),
 ('Jonas','Weber','jonas.weber@muster-firma.de','Servicetechniker','EMPLOYEE'),
 ('Sara','Öztürk','sara.oeztuerk@muster-firma.de','UX-Designerin','EMPLOYEE'),
 ('Nina','Wolf','nina.wolf@muster-firma.de','Werkstudentin',None),
]
eid={}
for fn,ln,em,pos,role in employees:
    cur=c.execute("INSERT INTO employees (first_name,last_name,email,position) VALUES (?,?,?,?)",(fn,ln,em,pos)); eid[fn]=cur.lastrowid
    if role: c.execute("INSERT INTO users (email,password_hash,role,employee_id,created_at) VALUES (?,?,?,?,?)",(em,pbkdf2(PASSWORD),role,eid[fn],now))

projects=[ # Nummer, Name, Kunde, Beschreibung, zugeordnete Mitarbeiter ([] = für alle offen)
 ('PRJ-101','Website-Relaunch','Schulz GmbH','Neuer Webauftritt inkl. CMS',[]),
 ('PRJ-102','ERP-Einführung','Werk Süd GmbH','SAP-Migration Werk Süd',['Tom','Lea']),
 ('PRJ-103','Interne Aufgaben','TRADUI intern','Meetings, Weiterbildung, Verwaltung',[]),
 ('PRJ-104','Kunde Hoffmann AG','Hoffmann AG','Wartungsvertrag 2026',['Jonas']),
 ('PRJ-105','App für Außendienst','Schulz GmbH','Mobile App für Servicetechniker',['Tom','Sara','Jonas']),
]
pid={}
for num,name,kunde,desc,members in projects:
    pid[num]=c.execute("INSERT INTO projects (project_number,project_name,kunde_name,description) VALUES (?,?,?,?)",(num,name,kunde,desc)).lastrowid
    for m in members: c.execute("INSERT INTO project_members VALUES (?,?)",(pid[num],eid[m]))

def allowed(fn):
    return [num for num,_,_,_,mem in projects if not mem or fn in mem]
comments={'PRJ-101':['Startseite umgesetzt','Abstimmung mit Agentur','CMS-Schulung','Bugfixing',''],
 'PRJ-102':['Datenmigration Stammdaten','Workshop Einkauf','Testlauf Buchhaltung','Schnittstellen prüfen',''],
 'PRJ-103':['Teammeeting','Weiterbildung','Monatsabschluss','Planung Q1',''],
 'PRJ-104':['Wartung Anlage 3','Störung behoben','Kundentermin vor Ort','Ersatzteil eingebaut',''],
 'PRJ-105':['Prototyp Formulare','Usability-Test','Offline-Modus','Code-Review','']}
# Bundesweite Feiertage (plus Heiligabend/Silvester frei)
holidays={dt.date(*d) for d in [
    (2024,1,1),(2024,3,29),(2024,4,1),(2024,5,1),(2024,5,9),(2024,5,20),(2024,10,3),(2024,12,24),(2024,12,25),(2024,12,26),(2024,12,31),
    (2025,1,1),(2025,4,18),(2025,4,21),(2025,5,1),(2025,5,29),(2025,6,9),(2025,10,3),(2025,12,24),(2025,12,25),(2025,12,26),(2025,12,31),
    (2026,1,1),(2026,4,3),(2026,4,6),(2026,5,1),(2026,5,14),(2026,5,25),(2026,10,3),(2026,12,24),(2026,12,25),(2026,12,26),(2026,12,31)]}
n=0
# Ganze Jahre 2024 und 2025 (Vorjahre für die Vergleichsgrafik) und 2026 bis zum 18.12.
for d, end in [(dt.date(2024,1,2), dt.date(2024,12,31)), (dt.date(2025,1,2), dt.date(2025,12,31)), (dt.date(2026,1,2), dt.date(2026,12,18))]:
  while d<=end:
      if d.weekday()<5 and d not in holidays:
          for fn in ['Clara','Markus','Tom','Lea','Jonas','Sara','Nina']:
              if fn=='Sara' and d<dt.date(2026,3,1): continue   # Sara seit März 2026 im Team
              if fn=='Nina' and d<dt.date(2026,10,1): continue  # Nina seit Oktober 2026 (Werkstudentin)
              if random.random()<0.06: continue  # Urlaub/krank
              if fn=='Nina' and d.weekday() not in (1,3): continue  # Werkstudentin: Di + Do
              start=dt.datetime.combine(d,dt.time(random.choice([7,7,8,8,8,9]),random.choice([0,15,30,45])))
              hours=4 if fn=='Nina' else random.choice([7.5,8,8,8.5,9])
              brk=0 if fn=='Nina' else random.choice([30,30,45,60])
              # manche Tage auf zwei Projekte aufteilen
              parts=[hours] if random.random()<0.65 or fn=='Nina' else [round(hours*0.5*2)/2, hours-round(hours*0.5*2)/2]
              t=start; used=set()
              for i,h in enumerate(parts):
                  opts=[p for p in allowed(fn) if p not in used]; proj=random.choice(opts); used.add(proj)
                  b=brk if i==len(parts)-1 or len(parts)==1 else 0
                  if len(parts)==2 and i==0: b=0
                  e=t+dt.timedelta(hours=h, minutes=(brk if (len(parts)==1 or i==1) else 0))
                  c.execute("INSERT INTO time_records (employee_id,project_id,start_time,end_time,break_minutes,comment) VALUES (?,?,?,?,?,?)",
                            (eid[fn],pid[proj],t.strftime(F),e.strftime(F),brk if (len(parts)==1 or i==1) else 0,random.choice(comments[proj]) or None)); n+=1
                  t=e
      d+=dt.timedelta(days=1)
# zwei Nachtschichten (Störungsdienst)
for day in (dt.date(2026,12,9),dt.date(2026,12,15)):
    s=dt.datetime.combine(day,dt.time(22,0)); e=s+dt.timedelta(hours=8)
    c.execute("INSERT INTO time_records (employee_id,project_id,start_time,end_time,break_minutes,comment) VALUES (?,?,?,?,?,?)",
              (eid['Jonas'],pid['PRJ-104'],s.strftime(F),e.strftime(F),30,'Nachtschicht Störungsdienst')); n+=1
c.commit()
print('Buchungen:',n)
for t in ['employees','users','projects','project_members','time_records']:
    print(f'{t}:', c.execute(f'SELECT COUNT(*) FROM {t}').fetchone()[0])
print('FK-Prüfung:', c.execute('PRAGMA foreign_key_check').fetchall() or 'ok', '| Integrität:', c.execute('PRAGMA integrity_check').fetchone()[0])
c.close()
