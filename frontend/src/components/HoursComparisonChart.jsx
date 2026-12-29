import { useEffect, useMemo, useRef, useState } from 'react';
import { BarChart3, Table2, Users } from 'lucide-react';
import { recordsApi } from '../api.js';
import { formatAmount, HOURS_PER_DAY, monthRange } from '../format.js';

const MONTHS = ['Januar', 'Februar', 'März', 'April', 'Mai', 'Juni', 'Juli', 'August', 'September', 'Oktober', 'November', 'Dezember'];
const MONTHS_SHORT = ['Jan', 'Feb', 'Mär', 'Apr', 'Mai', 'Jun', 'Jul', 'Aug', 'Sep', 'Okt', 'Nov', 'Dez'];
const COLOR_NOW = '#e8850f'; // Orange (Firmenfarbe, eine Stufe dunkler für Linien)
const COLOR_PREV = '#8b9099'; // Grau: Vorjahr als Vergleich im Hintergrund
// Farben für den Mitarbeitervergleich: diese drei sind auch bei Farbsehschwäche sicher unterscheidbar
// (geprüft für alle Paare). Deshalb höchstens drei Personen gleichzeitig.
const SERIES_COLORS = ['#257de0', '#f47230', '#00b894'];
const MAX_COMPARE = SERIES_COLORS.length;
// „Alle anzeigen“: feste Farbe je Person in fester Reihenfolge (geprüft für Linien); Namen stehen direkt an den Linien
const ALL_COLORS = ['#257de0', '#f47230', '#00b894', '#f2a600', '#ee7fac', '#008a17', '#6a4ce2', '#ec4647'];
const MAX_ALL = ALL_COLORS.length;

const pad2 = (n) => String(n).padStart(2, '0');
const isLeap = (y) => (y % 4 === 0 && y % 100 !== 0) || y % 400 === 0;

/** Tag im Jahr (0-basiert) für "2026-03-15". */
function dayOfYear(iso) {
  const [y, m, d] = iso.split('-').map(Number);
  return Math.round((Date.UTC(y, m - 1, d) - Date.UTC(y, 0, 1)) / 86400000);
}

/** Minuten je Zeitpunkt: im Monat je Tag des Monats, im Jahr je Tag des Jahres. */
function bucket(records, count, mode) {
  const values = new Array(count).fill(0);
  records.forEach((r) => {
    const i = mode === 'year' ? dayOfYear(r.date) : Number(r.date.slice(8, 10)) - 1;
    if (i >= 0 && i < count) values[i] += r.workMinutes;
  });
  return values;
}

function cumulative(values) {
  let sum = 0;
  return values.map((v) => (sum += v));
}

/** Runde Obergrenze für die y-Achse, in der angezeigten Einheit (Stunden oder Tage). */
function niceMax(maxValue) {
  if (maxValue <= 0) return 10;
  const target = maxValue / 4; // ca. 4 Rasterlinien
  const mag = 10 ** Math.floor(Math.log10(target));
  const step = [1, 2, 2.5, 5, 10].map((f) => f * mag).find((s) => s >= target);
  return Math.ceil(maxValue / step) * step;
}

function readPref(key, fallback) {
  try {
    return localStorage.getItem(key) || fallback;
  } catch {
    return fallback;
  }
}
function writePref(key, value) {
  try {
    localStorage.setItem(key, value);
  } catch {
    /* privater Modus – dann eben nicht merken */
  }
}

/** Beschriftungen untereinander schieben, damit sie sich nicht überlappen. */
function spreadLabels(items, gap, minY, maxY) {
  const sorted = [...items].sort((a, b) => a.y - b.y);
  for (let i = 1; i < sorted.length; i++) {
    if (sorted[i].y - sorted[i - 1].y < gap) sorted[i].y = sorted[i - 1].y + gap;
  }
  const overflow = sorted.length ? sorted[sorted.length - 1].y - maxY : 0;
  if (overflow > 0) sorted.forEach((s) => (s.y -= overflow));
  sorted.forEach((s) => (s.y = Math.max(minY, s.y)));
  return items;
}

function Segmented({ label, value, options, onChange }) {
  return (
    <div className="seg" role="group" aria-label={label}>
      {options.map((o) => (
        <button
          key={o.value}
          type="button"
          className={value === o.value ? 'seg-btn active' : 'seg-btn'}
          aria-pressed={value === o.value}
          onClick={() => onChange(o.value)}
        >
          {o.label}
        </button>
      ))}
    </div>
  );
}

/**
 * Geleistete Stunden im Vergleich zum Vorjahr – kumulierter Verlauf.
 * Zeitraum: gewählter Monat oder ganzes Jahr. Einheit: Stunden oder Tage (8 h).
 * Ansicht (nur Admins): Gesamt (eine Linie + Vorjahr) oder bis zu drei Mitarbeiter als eigene Linien.
 * Monatsdaten der Gesamtansicht kommen von der Buchungsliste; alles andere lädt die Grafik selbst.
 */
export default function HoursComparisonChart({
  month,
  current,
  previous,
  loading,
  filters,
  unit,
  onUnitChange,
  employees = [],
  isAdmin = false,
}) {
  const [y, m] = month.split('-').map(Number);
  const [mode, setModeState] = useState(() => readPref('zeiterfassung.chartMode', 'month'));
  const setMode = (v) => {
    setModeState(v);
    writePref('zeiterfassung.chartMode', v);
  };
  const canCompare = isAdmin && employees.length > 1;
  const [viewPref, setViewState] = useState(() => readPref('zeiterfassung.chartView', 'total'));
  const setView = (v) => {
    setViewState(v);
    writePref('zeiterfassung.chartView', v);
  };
  const compare = canCompare && viewPref === 'compare';
  // Ausgewählte Mitarbeiter im Vergleich: Farbe bleibt an der Person, solange sie ausgewählt ist
  const [selected, setSelected] = useState([]); // [{ id, slot }]
  const autoPicked = useRef(false);
  const [showAll, setShowAllState] = useState(() => readPref('zeiterfassung.chartAll', '') === '1');
  const setShowAll = (val) => {
    setShowAllState(val);
    setHoverFocus(null);
    setPinnedId(null);
    writePref('zeiterfassung.chartAll', val ? '1' : '');
  };
  // Hervorhebung in „Alle anzeigen“: Überfahren zeigt vorübergehend, Klick heftet fest
  const [hoverFocus, setHoverFocus] = useState(null);
  const [pinnedId, setPinnedId] = useState(null);
  const focusId = hoverFocus ?? pinnedId;
  const setFocusId = (id) => setHoverFocus(id);

  const [showTable, setShowTable] = useState(false);
  const [hover, setHover] = useState(null);
  const [fetched, setFetched] = useState({ now: [], prev: [], key: null });
  const [fetching, setFetching] = useState(false);
  const wrapRef = useRef(null);
  const [width, setWidth] = useState(720);

  useEffect(() => {
    const el = wrapRef.current;
    if (!el) return undefined;
    const ro = new ResizeObserver(([entry]) => setWidth(Math.max(280, Math.floor(entry.contentRect.width))));
    ro.observe(el);
    return () => ro.disconnect();
  }, [showTable, mode, compare]);

  const isYear = mode === 'year';

  // Eigene Daten laden: für die Jahresansicht und für den Mitarbeitervergleich (dann ohne Mitarbeiterfilter)
  const needFetch = isYear || compare;
  const fetchEmployee = compare ? '' : filters.employeeId;
  const fetchKey = `${mode}|${compare}|${month}|${fetchEmployee}|${filters.projectId}|${filters.kunde ?? ''}|${filters.reloadKey ?? ''}`;
  useEffect(() => {
    if (!needFetch || fetched.key === fetchKey) return undefined;
    let cancelled = false;
    const base = { employeeId: fetchEmployee, projectId: filters.projectId, kunde: filters.kunde };
    const rangeNow = isYear ? { from: `${y}-01-01`, to: `${y}-12-31` } : monthRange(month);
    const rangePrev = isYear ? { from: `${y - 1}-01-01`, to: `${y - 1}-12-31` } : monthRange(`${y - 1}-${pad2(m)}`);
    setFetching(true);
    Promise.all([recordsApi.list({ ...base, ...rangeNow }), recordsApi.list({ ...base, ...rangePrev })])
      .then(([now, prev]) => !cancelled && setFetched({ now, prev, key: fetchKey }))
      .catch(() => !cancelled && setFetched({ now: [], prev: [], key: fetchKey }))
      .finally(() => !cancelled && setFetching(false));
    return () => {
      cancelled = true;
    };
  }, [needFetch, fetchKey, fetched.key, fetchEmployee, filters.projectId, filters.kunde, isYear, month, y, m]);

  const src = useMemo(() => {
    if (!needFetch) return { now: current, prev: previous, ready: true };
    return fetched.key === fetchKey ? { ...fetched, ready: true } : { now: [], prev: [], ready: false };
  }, [needFetch, current, previous, fetched, fetchKey]);

  // Beim ersten Öffnen des Vergleichs: die drei Mitarbeiter mit den meisten Stunden vorauswählen
  useEffect(() => {
    if (!compare) {
      autoPicked.current = false;
      return;
    }
    if (autoPicked.current || !src.ready || selected.length) return;
    const sums = new Map();
    src.now.forEach((r) => sums.set(r.employeeId, (sums.get(r.employeeId) || 0) + r.workMinutes));
    const top = [...sums.entries()].sort((a, b) => b[1] - a[1]).slice(0, MAX_COMPARE);
    if (top.length) {
      setSelected(top.map(([id], slot) => ({ id, slot })));
      autoPicked.current = true;
    }
  }, [compare, src, selected.length]);

  function toggleEmployee(id) {
    setHover(null);
    setSelected((sel) => {
      if (sel.some((s) => s.id === id)) return sel.filter((s) => s.id !== id);
      if (sel.length >= MAX_COMPARE) return sel;
      const used = new Set(sel.map((s) => s.slot));
      const slot = [0, 1, 2].find((k) => !used.has(k));
      return [...sel, { id, slot }];
    });
  }

  const empById = useMemo(() => new Map(employees.map((e) => [e.id, e])), [employees]);
  const sortedEmployees = useMemo(
    () => [...employees].sort((a, b) => `${a.firstName} ${a.lastName}`.localeCompare(`${b.firstName} ${b.lastName}`, 'de')),
    [employees],
  );
  const allMode = compare && showAll;
  const shortName = (id) => {
    const e = empById.get(id);
    return e ? `${e.firstName} ${e.lastName ? `${e.lastName[0]}.` : ''}`.trim() : `#${id}`;
  };
  const fullName = (id) => {
    const e = empById.get(id);
    return e ? `${e.firstName} ${e.lastName}` : `#${id}`;
  };

  // Zeitachse
  const frame = useMemo(() => {
    const today = new Date();
    const countNow = isYear ? (isLeap(y) ? 366 : 365) : new Date(y, m, 0).getDate();
    const countPrev = isYear ? (isLeap(y - 1) ? 366 : 365) : new Date(y - 1, m, 0).getDate();
    let last = countNow;
    const running = isYear ? today.getFullYear() === y : today.getFullYear() === y && today.getMonth() + 1 === m;
    if (running) last = isYear ? dayOfYear(`${y}-${pad2(today.getMonth() + 1)}-${pad2(today.getDate())}`) + 1 : today.getDate();
    const future = isYear ? y > today.getFullYear() : new Date(y, m - 1, 1) > today;
    if (future) last = 0;
    return { countNow, countPrev, last, running };
  }, [isYear, y, m]);

  // Linien: Gesamt (eine Linie + Vorjahr) oder je ausgewählter Person
  const series = useMemo(() => {
    const build = (key, name, color, recNow, recPrev) => {
      const now = bucket(recNow, frame.countNow, mode);
      const prev = bucket(recPrev, frame.countPrev, mode);
      const cumNow = cumulative(now);
      const cumPrev = cumulative(prev);
      return {
        key,
        name,
        color,
        now,
        prev,
        cumNow,
        cumPrev,
        totalNow: cumNow[frame.countNow - 1] || 0,
        totalPrev: cumPrev[frame.countPrev - 1] || 0,
        prevToSameDay: cumPrev[Math.min(frame.last, frame.countPrev) - 1] || 0,
      };
    };
    if (!compare) return [build('total', null, COLOR_NOW, src.now, src.prev)];
    if (showAll) {
      return sortedEmployees.slice(0, MAX_ALL).map((e, k) =>
        build(
          e.id,
          shortName(e.id),
          ALL_COLORS[k],
          src.now.filter((r) => r.employeeId === e.id),
          src.prev.filter((r) => r.employeeId === e.id),
        ),
      );
    }
    return [...selected]
      .sort((a, b) => a.slot - b.slot)
      .map((s) =>
        build(
          s.id,
          shortName(s.id),
          SERIES_COLORS[s.slot],
          src.now.filter((r) => r.employeeId === s.id),
          src.prev.filter((r) => r.employeeId === s.id),
        ),
      );
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [compare, showAll, selected, src, frame, mode, empById, sortedEmployees]);

  const fmt = (min) => formatAmount(min, unit);
  const toUnit = (min) => (unit === 'days' ? min / 60 / HOURS_PER_DAY : min / 60);
  const unitShort = unit === 'days' ? 'T' : 'h';

  const diffOf = (s) => {
    const base = frame.running ? s.prevToSameDay : s.totalPrev;
    const diff = s.totalNow - base;
    return { diff, pct: base > 0 ? Math.round((diff / base) * 100) : null, hasPrev: s.totalPrev > 0 };
  };
  const diffText = (s) => {
    const { diff, pct, hasPrev } = diffOf(s);
    if (!hasPrev) return null;
    const sign = diff >= 0 ? '+' : '−';
    const pctText = pct == null ? '' : pct === 0 ? ' (±0 %)' : ` (${sign}${Math.abs(pct)} %)`;
    return `${sign}${fmt(Math.abs(diff))}${pctText}`;
  };

  const main = series[0];
  const hasAny = series.some((s) => s.totalNow > 0 || s.totalPrev > 0);

  // Bezeichnungen
  const label = (year) => (isYear ? String(year) : `${MONTHS[m - 1]} ${year}`);
  const pointLabel = (i) => {
    if (!isYear) return `${i + 1}. ${MONTHS[m - 1]}`;
    const d = new Date(Date.UTC(y, 0, 1 + i));
    return `${d.getUTCDate()}. ${MONTHS[d.getUTCMonth()]}`;
  };
  const sameDayText = frame.running ? ` bis ${isYear ? 'heute' : `zum ${frame.last}.`}` : '';

  // ---------- Geometrie ----------
  const height = 260;
  const pad = { top: 16, right: compare ? 84 : 96, bottom: 30, left: 48 };
  const plotW = width - pad.left - pad.right;
  const plotH = height - pad.top - pad.bottom;
  const n = frame.countNow;
  const last = frame.last;
  const prevEndIdx = Math.min(frame.countPrev, n); // Schaltjahr: höchstens so viele Punkte wie im aktuellen Jahr
  const maxVal = niceMax(
    Math.max(0, ...series.map((s) => Math.max(toUnit(s.cumNow[last - 1] || 0), toUnit(s.cumPrev[prevEndIdx - 1] || 0)))),
  );
  const x = (i) => pad.left + (i / Math.max(1, n - 1)) * plotW; // i = 0-basierter Index
  const yPos = (min) => pad.top + plotH - (toUnit(min) / maxVal) * plotH;
  const ticks = [0, 1, 2, 3, 4].map((k) => (maxVal / 4) * k);
  const tickMinutes = (v) => (unit === 'days' ? v * HOURS_PER_DAY * 60 : v * 60);
  const xTicks = isYear
    ? MONTHS_SHORT.map((name, mi) => ({ i: dayOfYear(`${y}-${pad2(mi + 1)}-01`), text: name }))
    : [1, 5, 10, 15, 20, 25, n].filter((d, k, a) => a.indexOf(d) === k).map((d) => ({ i: d - 1, text: `${d}.` }));

  const path = (cum, upTo) =>
    cum
      .slice(0, upTo)
      .map((v, i) => `${i === 0 ? 'M' : 'L'}${x(i).toFixed(1)},${yPos(v).toFixed(1)}`)
      .join(' ');

  // Gesamtansicht: Endbeschriftungen wie bisher
  const totalHasPrev = !compare && main && main.totalPrev > 0;
  const totalHasNow = !compare && main && main.totalNow > 0;
  const nowEnd = !compare && main && last > 0 ? { x: x(last - 1), y: yPos(main.cumNow[last - 1]) } : null;
  const prevEnd = !compare && main ? { x: x(prevEndIdx - 1), y: yPos(main.cumPrev[prevEndIdx - 1] || 0) } : null;
  const nowInside = !!nowEnd && last < n - 1;
  let nowLabelY = nowEnd ? nowEnd.y : 0;
  let prevLabelY = prevEnd ? prevEnd.y : 0;
  if (nowEnd && !nowInside && totalHasPrev && Math.abs(nowLabelY - prevLabelY) < 30) {
    if (nowLabelY <= prevLabelY) prevLabelY = nowLabelY + 30;
    else nowLabelY = prevLabelY + 30;
  }

  // Vergleich: Namen am Ende der aktuellen Linien, untereinander verschoben
  const compareLabels =
    compare && last > 0
      ? spreadLabels(
          series
            .filter((s) => s.totalNow > 0)
            .map((s) => ({ key: s.key, name: s.name, color: s.color, x: x(last - 1), y: yPos(s.cumNow[last - 1]) + 4 })),
          allMode ? 14 : 15,
          pad.top + 4,
          pad.top + plotH,
        )
      : [];

  function onMove(e) {
    const rect = e.currentTarget.getBoundingClientRect();
    const i = Math.round(((e.clientX - rect.left - pad.left) / plotW) * (n - 1));
    setHover(Math.min(n - 1, Math.max(0, i)));
  }

  // Tabelle: im Monat je Tag, im Jahr je Monat – je Linie aktuelle und Vorjahreswerte
  const tableRows = useMemo(() => {
    const periods = isYear
      ? MONTHS.map((name, mi) => ({
          label: name,
          nowFrom: dayOfYear(`${y}-${pad2(mi + 1)}-01`),
          nowTo: dayOfYear(`${y}-${pad2(mi + 1)}-${pad2(new Date(y, mi + 1, 0).getDate())}`),
          prevFrom: dayOfYear(`${y - 1}-${pad2(mi + 1)}-01`),
          prevTo: dayOfYear(`${y - 1}-${pad2(mi + 1)}-${pad2(new Date(y - 1, mi + 1, 0).getDate())}`),
        }))
      : Array.from({ length: frame.countNow }, (_, i) => ({ label: `${i + 1}.`, nowFrom: i, nowTo: i, prevFrom: i, prevTo: i }));
    const sum = (arr, a, b) => arr.slice(a, b + 1).reduce((s, v) => s + v, 0);
    return periods.map((p) => ({
      label: p.label,
      cells: series.map((s) => ({
        now: sum(s.now, p.nowFrom, p.nowTo),
        cumNow: p.nowFrom < frame.last ? s.cumNow[Math.min(p.nowTo, frame.last - 1)] : null,
        prev: p.prevFrom < frame.countPrev ? sum(s.prev, p.prevFrom, p.prevTo) : 0,
        cumPrev: p.prevFrom < frame.countPrev ? s.cumPrev[Math.min(p.prevTo, frame.countPrev - 1)] : null,
      })),
    }));
  }, [isYear, series, frame, y]);

  const busy = loading || (needFetch && (fetching || !src.ready));
  const v = (min) => (min ? fmt(min) : '–');

  return (
    <div className="chart-card">
      <div className="chart-head">
        <div>
          <h3>
            Geleistete {unit === 'days' ? 'Arbeitstage' : 'Stunden'} im Vergleich zum Vorjahr
            {compare ? (allMode ? ' – alle Mitarbeiter' : ' – nach Mitarbeitern') : ''}
          </h3>
          <p className="chart-sub">
            {filters.kunde ? <strong className="chart-filter">Kunde: {filters.kunde} · </strong> : null}
            Kumuliert über {isYear ? 'das Jahr' : 'den Monat'} – {label(y)} gegenüber {label(y - 1)}
            {compare && !allMode ? ' · durchgezogen = ' + y + ', gestrichelt = ' + (y - 1) : ''}
            {allMode ? ` · Linien = ${y}; Vorjahr ${y - 1} gestrichelt beim Hervorheben` : ''}
            {unit === 'days' ? ` · 1 Tag = ${HOURS_PER_DAY} Stunden` : ''}
          </p>
        </div>
        <div className="chart-controls">
          {canCompare && (
            <Segmented
              label="Ansicht"
              value={compare ? 'compare' : 'total'}
              onChange={(val) => {
                setHover(null);
                setView(val);
              }}
              options={[
                { value: 'total', label: 'Gesamt' },
                { value: 'compare', label: 'Mitarbeiter' },
              ]}
            />
          )}
          <Segmented
            label="Zeitraum"
            value={mode}
            onChange={(val) => {
              setHover(null);
              setMode(val);
            }}
            options={[
              { value: 'month', label: 'Monat' },
              { value: 'year', label: 'Jahr' },
            ]}
          />
          <Segmented
            label="Einheit"
            value={unit}
            onChange={onUnitChange}
            options={[
              { value: 'hours', label: 'Stunden' },
              { value: 'days', label: 'Tage' },
            ]}
          />
          <button type="button" className="btn small ghost with-icon" onClick={() => setShowTable((t) => !t)}>
            {showTable ? <BarChart3 size={15} /> : <Table2 size={15} />} {showTable ? 'Als Grafik' : 'Als Tabelle'}
          </button>
        </div>
      </div>

      {compare && (
        <div className="emp-picker" role="group" aria-label="Mitarbeiter für den Vergleich">
          <button
            type="button"
            className={allMode ? 'emp-all active' : 'emp-all'}
            aria-pressed={allMode}
            onClick={() => {
              setHover(null);
              setShowAll(!allMode);
            }}
          >
            <Users size={14} aria-hidden="true" /> Alle anzeigen
          </button>
          <span className="emp-picker-hint">
            {allMode
              ? `Namen antippen oder überfahren hebt eine Linie hervor${employees.length > MAX_ALL ? ` · die ersten ${MAX_ALL} nach Namen` : ''}:`
              : `oder bis zu ${MAX_COMPARE} auswählen:`}
            {filters.employeeId ? ' (der Mitarbeiterfilter der Liste gilt hier nicht)' : ''}
          </span>
          {sortedEmployees.map((e, k) => {
            if (allMode) {
              if (k >= MAX_ALL) return null;
              const focused = focusId === e.id;
              return (
                <button
                  key={e.id}
                  type="button"
                  className={`emp-chip active${focused ? ' focused' : ''}${focusId && !focused ? ' dimmed' : ''}`}
                  aria-pressed={pinnedId === e.id}
                  title={pinnedId === e.id ? 'Hervorhebung lösen' : `${fullName(e.id)} hervorheben (Klick heftet fest)`}
                  onMouseEnter={() => setFocusId(e.id)}
                  onMouseLeave={() => setFocusId(null)}
                  onFocus={() => setFocusId(e.id)}
                  onBlur={() => setFocusId(null)}
                  onClick={() => setPinnedId((cur) => (cur === e.id ? null : e.id))}
                >
                  <span className="emp-chip-dot" style={{ background: ALL_COLORS[k] }} aria-hidden="true" />
                  {e.firstName} {e.lastName}
                </button>
              );
            }
            const sel = selected.find((x) => x.id === e.id);
            const full = selected.length >= MAX_COMPARE && !sel;
            return (
              <button
                key={e.id}
                type="button"
                className={sel ? 'emp-chip active' : 'emp-chip'}
                aria-pressed={!!sel}
                disabled={full}
                title={full ? `Höchstens ${MAX_COMPARE} gleichzeitig – erst jemanden abwählen oder „Alle anzeigen“` : fullName(e.id)}
                onClick={() => toggleEmployee(e.id)}
              >
                <span className="emp-chip-dot" style={sel ? { background: SERIES_COLORS[sel.slot] } : undefined} aria-hidden="true" />
                {e.firstName} {e.lastName}
              </button>
            );
          })}
        </div>
      )}

      <div className={`chart-stats${compare ? ' compact' : ''}${allMode ? ' many' : ''}${busy ? ' is-loading' : ''}`}>
        {compare ? (
          series.length ? (
            series.map((s) => (
              <div
                className={`chart-stat${focusId === s.key ? ' focused' : ''}${allMode && focusId && focusId !== s.key ? ' dimmed' : ''}`}
                key={s.key}
                onMouseEnter={allMode ? () => setFocusId(s.key) : undefined}
                onMouseLeave={allMode ? () => setFocusId(null) : undefined}
              >
                <span className="chart-key" style={{ background: s.color }} aria-hidden="true" />
                <span className="stat-label">{fullName(s.key)}</span>
                <span className="chart-stat-value">{fmt(s.totalNow)}</span>
                <span className="chart-stat-sub">
                  {y - 1}: {s.totalPrev ? fmt(s.totalPrev) : '–'}
                  {diffText(s) ? (
                    <>
                      {' · '}
                      <span className={diffOf(s).diff >= 0 ? 'delta-up' : 'delta-down'}>{diffText(s)}</span>
                      {sameDayText}
                    </>
                  ) : (
                    ''
                  )}
                </span>
              </div>
            ))
          ) : (
            <p className="muted chart-pick-note">Wähle oben bis zu {MAX_COMPARE} Mitarbeiter aus.</p>
          )
        ) : (
          <>
            <div className="chart-stat">
              <span className="chart-key" style={{ background: COLOR_NOW }} aria-hidden="true" />
              <span className="stat-label">{label(y)}</span>
              <span className="chart-stat-value">{fmt(main.totalNow)}</span>
            </div>
            <div className="chart-stat">
              <span className="chart-key" style={{ background: COLOR_PREV }} aria-hidden="true" />
              <span className="stat-label">{label(y - 1)}</span>
              <span className="chart-stat-value">{main.totalPrev > 0 ? fmt(main.totalPrev) : '–'}</span>
            </div>
            <div className="chart-stat">
              <span className="stat-label">Differenz{sameDayText}</span>
              <span className={`chart-stat-value ${!diffText(main) ? '' : diffOf(main).diff >= 0 ? 'delta-up' : 'delta-down'}`}>
                {diffText(main) || 'keine Vorjahresdaten'}
              </span>
            </div>
          </>
        )}
      </div>

      {showTable ? (
        <div className="table-wrap chart-table">
          <table>
            <thead>
              {compare ? (
                <>
                  <tr>
                    <th rowSpan={2}>{isYear ? 'Monat' : 'Tag'}</th>
                    {series.map((s) => (
                      <th key={s.key} colSpan={2} className="num">
                        {fullName(s.key)}
                      </th>
                    ))}
                  </tr>
                  <tr>
                    {series.map((s) => (
                      <SubHeads key={s.key} y={y} />
                    ))}
                  </tr>
                </>
              ) : (
                <tr>
                  <th>{isYear ? 'Monat' : 'Tag'}</th>
                  <th className="num">{label(y)}</th>
                  <th className="num">kumuliert</th>
                  <th className="num">{label(y - 1)}</th>
                  <th className="num">kumuliert</th>
                </tr>
              )}
            </thead>
            <tbody>
              {tableRows.map((r) => (
                <tr key={r.label}>
                  <td>{r.label}</td>
                  {compare
                    ? r.cells.map((c, k) => (
                        <CompareCells key={series[k].key} c={c} fmt={fmt} />
                      ))
                    : (
                      <>
                        <td className="num">{v(r.cells[0].now)}</td>
                        <td className="num">{r.cells[0].cumNow != null ? fmt(r.cells[0].cumNow) : '–'}</td>
                        <td className="num">{v(r.cells[0].prev)}</td>
                        <td className="num">{r.cells[0].cumPrev != null ? fmt(r.cells[0].cumPrev) : '–'}</td>
                      </>
                    )}
                </tr>
              ))}
            </tbody>
          </table>
          {compare && <p className="muted chart-table-note">Werte kumuliert seit Beginn des {isYear ? 'Jahres' : 'Monats'}.</p>}
        </div>
      ) : (
        <div ref={wrapRef} className={`chart-wrap${busy ? ' is-loading' : ''}`}>
          {!hasAny ? (
            <p className="empty">
              {busy
                ? 'Lade …'
                : compare && !series.length
                  ? 'Noch niemand ausgewählt.'
                  : `Für ${label(y)} und ${label(y - 1)} gibt es keine Buchungen.`}
            </p>
          ) : (
            <svg
              width={width}
              height={height}
              role="img"
              aria-label={series
                .map((s) => `${s.name ? fullName(s.key) + ': ' : ''}${label(y)} ${fmt(s.totalNow)}, ${label(y - 1)} ${s.totalPrev ? fmt(s.totalPrev) : 'keine Daten'}`)
                .join('; ')}
              onPointerMove={onMove}
              onPointerLeave={() => setHover(null)}
            >
              {ticks.map((t) => (
                <g key={t}>
                  <line x1={pad.left} x2={pad.left + plotW} y1={yPos(tickMinutes(t))} y2={yPos(tickMinutes(t))} className="chart-grid" />
                  <text x={pad.left - 8} y={yPos(tickMinutes(t)) + 4} className="chart-axis" textAnchor="end">
                    {t.toLocaleString('de-DE')} {unitShort}
                  </text>
                </g>
              ))}
              {xTicks.map((t) => (
                <text key={t.i} x={x(t.i)} y={height - 8} className="chart-axis" textAnchor={isYear ? 'start' : 'middle'}>
                  {t.text}
                </text>
              ))}

              {compare ? (
                <>
                  {[...series]
                    .sort((a, b) => (a.key === focusId) - (b.key === focusId)) // hervorgehobene Linie zuletzt = oben
                    .map((s) => (
                    <g key={s.key} opacity={allMode && focusId && focusId !== s.key ? 0.18 : 1}>
                      {s.totalPrev > 0 && (!allMode || focusId === s.key) && (
                        <path d={path(s.cumPrev, prevEndIdx)} fill="none" stroke={s.color} strokeWidth="1.5" strokeDasharray="5 4" opacity="0.75" strokeLinejoin="round" />
                      )}
                      {last > 0 && s.totalNow > 0 && (
                        <>
                          <path d={path(s.cumNow, last)} fill="none" stroke={s.color} strokeWidth="2" strokeLinejoin="round" strokeLinecap="round" />
                          <circle cx={x(last - 1)} cy={yPos(s.cumNow[last - 1])} r="4" fill={s.color} stroke="#fff" strokeWidth="2" />
                        </>
                      )}
                    </g>
                  ))}
                  {compareLabels.map((l) => (
                    <text
                      key={l.key}
                      x={l.x + 9}
                      y={l.y}
                      className="chart-series-label"
                      opacity={allMode && focusId && focusId !== l.key ? 0.35 : 1}
                      style={allMode ? { cursor: 'pointer' } : undefined}
                      onPointerEnter={allMode ? () => setFocusId(l.key) : undefined}
                      onPointerLeave={allMode ? () => setFocusId(null) : undefined}
                      onClick={allMode ? () => setPinnedId((cur) => (cur === l.key ? null : l.key)) : undefined}
                    >
                      {l.name}
                    </text>
                  ))}
                </>
              ) : (
                <>
                  {totalHasPrev && (
                    <>
                      <path d={`${path(main.cumPrev, prevEndIdx)} L${prevEnd.x},${yPos(0)} L${x(0)},${yPos(0)} Z`} fill={COLOR_PREV} opacity="0.08" />
                      <path d={path(main.cumPrev, prevEndIdx)} fill="none" stroke={COLOR_PREV} strokeWidth="2" strokeLinejoin="round" strokeLinecap="round" />
                      <circle cx={prevEnd.x} cy={prevEnd.y} r="4" fill={COLOR_PREV} stroke="#fff" strokeWidth="2" />
                      <text x={prevEnd.x + 10} y={prevLabelY - 2} className="chart-end-label">{y - 1}</text>
                      <text x={prevEnd.x + 10} y={prevLabelY + 12} className="chart-end-value">{fmt(main.cumPrev[prevEndIdx - 1])}</text>
                    </>
                  )}
                  {totalHasNow && nowEnd && (
                    <>
                      <path d={`${path(main.cumNow, last)} L${nowEnd.x},${yPos(0)} L${x(0)},${yPos(0)} Z`} fill={COLOR_NOW} opacity="0.1" />
                      <path d={path(main.cumNow, last)} fill="none" stroke={COLOR_NOW} strokeWidth="2" strokeLinejoin="round" strokeLinecap="round" />
                      <circle cx={nowEnd.x} cy={nowEnd.y} r="4" fill={COLOR_NOW} stroke="#fff" strokeWidth="2" />
                      {nowInside ? (
                        // Linie endet vor dem Ende des Zeitraums: Beschriftung links oberhalb, damit sie die Vorjahreslinie nicht kreuzt
                        <>
                          <text x={nowEnd.x - 8} y={nowEnd.y - 22} className="chart-end-label" textAnchor="end">{y}</text>
                          <text x={nowEnd.x - 8} y={nowEnd.y - 9} className="chart-end-value" textAnchor="end">{fmt(main.cumNow[last - 1])}</text>
                        </>
                      ) : (
                        <>
                          <text x={nowEnd.x + 10} y={nowLabelY - 2} className="chart-end-label">{y}</text>
                          <text x={nowEnd.x + 10} y={nowLabelY + 12} className="chart-end-value">{fmt(main.cumNow[last - 1])}</text>
                        </>
                      )}
                    </>
                  )}
                </>
              )}

              {hover != null && (
                <g pointerEvents="none">
                  <line x1={x(hover)} x2={x(hover)} y1={pad.top} y2={pad.top + plotH} className="chart-crosshair" />
                  {series.map((s) => (
                    <g key={s.key}>
                      {s.totalPrev > 0 && hover < prevEndIdx && (!allMode || focusId === s.key) && (
                        <circle cx={x(hover)} cy={yPos(s.cumPrev[hover])} r={compare ? 3 : 4} fill={compare ? '#fff' : COLOR_PREV} stroke={compare ? s.color : '#fff'} strokeWidth="2" />
                      )}
                      {s.totalNow > 0 && hover < last && (
                        <circle cx={x(hover)} cy={yPos(s.cumNow[hover])} r="4" fill={s.color} stroke="#fff" strokeWidth="2" />
                      )}
                    </g>
                  ))}
                </g>
              )}
              <rect x={pad.left} y={pad.top} width={plotW} height={plotH} fill="transparent" />
            </svg>
          )}

          {hover != null && hasAny && (
            <div
              className="chart-tooltip"
              style={{ left: Math.min(Math.max(x(hover) - 115, 0), width - 240), top: 4 }}
              role="status"
            >
              <div className="tt-title">{pointLabel(hover)}</div>
              {compare
                ? (allMode ? [...series].sort((a, b) => (b.cumNow[Math.min(hover, last - 1)] || 0) - (a.cumNow[Math.min(hover, last - 1)] || 0)) : series).map((s) => (
                    <div className={`tt-row${focusId === s.key ? ' focused' : ''}`} key={s.key}>
                      <span className="tt-line" style={{ background: s.color }} aria-hidden="true" />
                      <span className="tt-name">{s.name}</span>
                      <strong>{hover < last ? fmt(s.cumNow[hover]) : '–'}</strong>
                      <span className="muted">
                        {y - 1}: {s.totalPrev > 0 && hover < prevEndIdx ? fmt(s.cumPrev[hover]) : '–'}
                      </span>
                    </div>
                  ))
                : [
                    { key: y, color: COLOR_NOW, show: hover < last, day: main.now[hover], cum: main.cumNow[hover] },
                    { key: y - 1, color: COLOR_PREV, show: main.totalPrev > 0 && hover < prevEndIdx, day: main.prev[hover], cum: main.cumPrev[hover] },
                  ].map((row) => (
                    <div className="tt-row" key={row.key}>
                      <span className="tt-line" style={{ background: row.color }} aria-hidden="true" />
                      <strong>{row.show ? fmt(row.cum) : '–'}</strong>
                      <span className="muted">
                        {row.key}
                        {row.show && row.day ? ` · am Tag ${fmt(row.day)}` : ''}
                      </span>
                    </div>
                  ))}
            </div>
          )}
        </div>
      )}
    </div>
  );
}

function SubHeads({ y }) {
  return (
    <>
      <th className="num">{y}</th>
      <th className="num">{y - 1}</th>
    </>
  );
}

function CompareCells({ c, fmt }) {
  return (
    <>
      <td className="num">{c.cumNow != null ? fmt(c.cumNow) : '–'}</td>
      <td className="num muted">{c.cumPrev ? fmt(c.cumPrev) : '–'}</td>
    </>
  );
}
