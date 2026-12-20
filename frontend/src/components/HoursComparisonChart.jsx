import { useEffect, useMemo, useRef, useState } from 'react';
import { BarChart3, Table2 } from 'lucide-react';
import { recordsApi } from '../api.js';
import { formatAmount, HOURS_PER_DAY } from '../format.js';

const MONTHS = ['Januar', 'Februar', 'März', 'April', 'Mai', 'Juni', 'Juli', 'August', 'September', 'Oktober', 'November', 'Dezember'];
const MONTHS_SHORT = ['Jan', 'Feb', 'Mär', 'Apr', 'Mai', 'Jun', 'Jul', 'Aug', 'Sep', 'Okt', 'Nov', 'Dez'];
const COLOR_NOW = '#e8850f'; // Orange (Firmenfarbe, eine Stufe dunkler für Linien)
const COLOR_PREV = '#8b9099'; // Grau: Vorjahr als Vergleich im Hintergrund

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
 * Geleistete Stunden im Vergleich zum Vorjahr – kumulierter Verlauf als zwei Linien.
 * Zeitraum: gewählter Monat oder ganzes Jahr. Einheit: Stunden oder Tage (8 h).
 * Monatsdaten kommen von der Buchungsliste; Jahresdaten lädt die Grafik selbst (gleiche Filter).
 */
export default function HoursComparisonChart({ month, current, previous, loading, filters, unit, onUnitChange }) {
  const [y, m] = month.split('-').map(Number);
  const [mode, setModeState] = useState(() => readPref('zeiterfassung.chartMode', 'month'));
  const setMode = (v) => {
    setModeState(v);
    writePref('zeiterfassung.chartMode', v);
  };
  const [showTable, setShowTable] = useState(false);
  const [hover, setHover] = useState(null);
  const [yearData, setYearData] = useState({ now: [], prev: [], key: null });
  const [yearLoading, setYearLoading] = useState(false);
  const wrapRef = useRef(null);
  const [width, setWidth] = useState(720);

  useEffect(() => {
    const el = wrapRef.current;
    if (!el) return undefined;
    const ro = new ResizeObserver(([entry]) => setWidth(Math.max(280, Math.floor(entry.contentRect.width))));
    ro.observe(el);
    return () => ro.disconnect();
  }, [showTable, mode]);

  // Jahreswerte laden (aktuelles Jahr und Vorjahr), sobald die Jahresansicht gebraucht wird
  const yearKey = `${y}|${filters.employeeId}|${filters.projectId}|${filters.reloadKey ?? ''}`;
  useEffect(() => {
    if (mode !== 'year' || yearData.key === yearKey) return undefined;
    let cancelled = false;
    setYearLoading(true);
    Promise.all([
      recordsApi.list({ employeeId: filters.employeeId, projectId: filters.projectId, from: `${y}-01-01`, to: `${y}-12-31` }),
      recordsApi.list({ employeeId: filters.employeeId, projectId: filters.projectId, from: `${y - 1}-01-01`, to: `${y - 1}-12-31` }),
    ])
      .then(([now, prev]) => !cancelled && setYearData({ now, prev, key: yearKey }))
      .catch(() => !cancelled && setYearData({ now: [], prev: [], key: yearKey }))
      .finally(() => !cancelled && setYearLoading(false));
    return () => {
      cancelled = true;
    };
  }, [mode, yearKey, yearData.key, filters.employeeId, filters.projectId, y]);

  const isYear = mode === 'year';

  const data = useMemo(() => {
    const today = new Date();
    const countNow = isYear ? (isLeap(y) ? 366 : 365) : new Date(y, m, 0).getDate();
    const countPrev = isYear ? (isLeap(y - 1) ? 366 : 365) : new Date(y - 1, m, 0).getDate();
    const recNow = isYear ? yearData.now : current;
    const recPrev = isYear ? yearData.prev : previous;
    const now = bucket(recNow, countNow, mode);
    const prev = bucket(recPrev, countPrev, mode);
    // Laufender Zeitraum: aktuelle Linie endet heute
    let last = countNow;
    const running = isYear ? today.getFullYear() === y : today.getFullYear() === y && today.getMonth() + 1 === m;
    if (running) last = isYear ? dayOfYear(`${y}-${pad2(today.getMonth() + 1)}-${pad2(today.getDate())}`) + 1 : today.getDate();
    const future = isYear ? y > today.getFullYear() : new Date(y, m - 1, 1) > today;
    if (future) last = 0;
    const cumNow = cumulative(now);
    const cumPrev = cumulative(prev);
    return {
      countNow,
      countPrev,
      now,
      prev,
      cumNow,
      cumPrev,
      last,
      running,
      totalNow: cumNow[countNow - 1] || 0,
      totalPrev: cumPrev[countPrev - 1] || 0,
      prevToSameDay: cumPrev[Math.min(last, countPrev) - 1] || 0,
    };
  }, [isYear, mode, y, m, current, previous, yearData]);

  const fmt = (min) => formatAmount(min, unit);
  const toUnit = (min) => (unit === 'days' ? min / 60 / HOURS_PER_DAY : min / 60);
  const unitShort = unit === 'days' ? 'T' : 'h';

  const compareBase = data.running ? data.prevToSameDay : data.totalPrev;
  const diff = data.totalNow - compareBase;
  const pct = compareBase > 0 ? Math.round((diff / compareBase) * 100) : null;
  const hasPrev = data.totalPrev > 0;
  const hasNow = data.totalNow > 0;

  // Bezeichnungen
  const label = (year) => (isYear ? String(year) : `${MONTHS[m - 1]} ${year}`);
  const pointLabel = (i) => {
    if (!isYear) return `${i + 1}. ${MONTHS[m - 1]}`;
    const d = new Date(Date.UTC(y, 0, 1 + i));
    return `${d.getUTCDate()}. ${MONTHS[d.getUTCMonth()]}`;
  };
  const sameDayText = data.running ? ` bis ${isYear ? 'heute' : `zum ${data.last}.`}` : '';

  // ---------- Geometrie ----------
  const height = 260;
  const pad = { top: 16, right: 96, bottom: 30, left: 48 };
  const plotW = width - pad.left - pad.right;
  const plotH = height - pad.top - pad.bottom;
  const n = data.countNow;
  const prevEndIdx = Math.min(data.countPrev, n); // Schaltjahr: höchstens so viele Punkte wie im aktuellen Jahr
  const maxVal = niceMax(Math.max(toUnit(data.cumNow[data.last - 1] || 0), toUnit(data.cumPrev[prevEndIdx - 1] || 0)));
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

  const nowEnd = data.last > 0 ? { x: x(data.last - 1), y: yPos(data.cumNow[data.last - 1]) } : null;
  const prevEnd = { x: x(prevEndIdx - 1), y: yPos(data.cumPrev[prevEndIdx - 1] || 0) };
  const nowInside = !!nowEnd && data.last < n - 1;
  let nowLabelY = nowEnd ? nowEnd.y : 0;
  let prevLabelY = prevEnd.y;
  if (nowEnd && !nowInside && hasPrev && Math.abs(nowLabelY - prevLabelY) < 30) {
    if (nowLabelY <= prevLabelY) prevLabelY = nowLabelY + 30;
    else nowLabelY = prevLabelY + 30;
  }

  function onMove(e) {
    const rect = e.currentTarget.getBoundingClientRect();
    const i = Math.round(((e.clientX - rect.left - pad.left) / plotW) * (n - 1));
    setHover(Math.min(n - 1, Math.max(0, i)));
  }

  // Tabelle: im Monat je Tag, im Jahr je Monat
  const tableRows = useMemo(() => {
    if (!isYear) {
      return Array.from({ length: data.countNow }, (_, i) => ({
        label: `${i + 1}.`,
        now: data.now[i],
        cumNow: i < data.last ? data.cumNow[i] : null,
        prev: data.prev[i] ?? 0,
        cumPrev: i < data.countPrev ? data.cumPrev[i] : null,
      }));
    }
    return MONTHS.map((name, mi) => {
      const firstNow = dayOfYear(`${y}-${pad2(mi + 1)}-01`);
      const lastNow = dayOfYear(`${y}-${pad2(mi + 1)}-${pad2(new Date(y, mi + 1, 0).getDate())}`);
      const firstPrev = dayOfYear(`${y - 1}-${pad2(mi + 1)}-01`);
      const lastPrev = dayOfYear(`${y - 1}-${pad2(mi + 1)}-${pad2(new Date(y - 1, mi + 1, 0).getDate())}`);
      const started = firstNow < data.last;
      return {
        label: name,
        now: data.now.slice(firstNow, lastNow + 1).reduce((a, b) => a + b, 0),
        cumNow: started ? data.cumNow[Math.min(lastNow, data.last - 1)] : null,
        prev: data.prev.slice(firstPrev, lastPrev + 1).reduce((a, b) => a + b, 0),
        cumPrev: data.cumPrev[lastPrev],
      };
    });
  }, [isYear, data, y]);

  const busy = loading || (isYear && yearLoading);

  return (
    <div className="chart-card">
      <div className="chart-head">
        <div>
          <h3>Geleistete {unit === 'days' ? 'Arbeitstage' : 'Stunden'} im Vergleich zum Vorjahr</h3>
          <p className="chart-sub">
            Kumuliert über {isYear ? 'das Jahr' : 'den Monat'} – {label(y)} gegenüber {label(y - 1)}
            {unit === 'days' ? ` · 1 Tag = ${HOURS_PER_DAY} Stunden` : ''}
          </p>
        </div>
        <div className="chart-controls">
          <Segmented
            label="Zeitraum"
            value={mode}
            onChange={(v) => {
              setHover(null);
              setMode(v);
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
          <button type="button" className="btn small ghost with-icon" onClick={() => setShowTable((v) => !v)}>
            {showTable ? <BarChart3 size={15} /> : <Table2 size={15} />} {showTable ? 'Als Grafik' : 'Als Tabelle'}
          </button>
        </div>
      </div>

      <div className={`chart-stats${busy ? ' is-loading' : ''}`}>
        <div className="chart-stat">
          <span className="chart-key" style={{ background: COLOR_NOW }} aria-hidden="true" />
          <span className="stat-label">{label(y)}</span>
          <span className="chart-stat-value">{fmt(data.totalNow)}</span>
        </div>
        <div className="chart-stat">
          <span className="chart-key" style={{ background: COLOR_PREV }} aria-hidden="true" />
          <span className="stat-label">{label(y - 1)}</span>
          <span className="chart-stat-value">{hasPrev ? fmt(data.totalPrev) : '–'}</span>
        </div>
        <div className="chart-stat">
          <span className="stat-label">Differenz{sameDayText}</span>
          <span className={`chart-stat-value ${!hasPrev ? '' : diff >= 0 ? 'delta-up' : 'delta-down'}`}>
            {hasPrev
              ? `${diff >= 0 ? '+' : '−'}${fmt(Math.abs(diff))}${pct != null ? ` (${diff >= 0 ? '+' : '−'}${Math.abs(pct)} %)` : ''}`
              : 'keine Vorjahresdaten'}
          </span>
        </div>
      </div>

      {showTable ? (
        <div className="table-wrap chart-table">
          <table>
            <thead>
              <tr>
                <th>{isYear ? 'Monat' : 'Tag'}</th>
                <th className="num">{label(y)}</th>
                <th className="num">kumuliert</th>
                <th className="num">{label(y - 1)}</th>
                <th className="num">kumuliert</th>
              </tr>
            </thead>
            <tbody>
              {tableRows.map((r) => (
                <tr key={r.label}>
                  <td>{r.label}</td>
                  <td className="num">{r.now ? fmt(r.now) : '–'}</td>
                  <td className="num">{r.cumNow != null ? fmt(r.cumNow) : '–'}</td>
                  <td className="num">{r.prev ? fmt(r.prev) : '–'}</td>
                  <td className="num">{r.cumPrev != null ? fmt(r.cumPrev) : '–'}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      ) : (
        <div ref={wrapRef} className={`chart-wrap${busy ? ' is-loading' : ''}`}>
          {!hasNow && !hasPrev ? (
            <p className="empty">{busy ? 'Lade …' : `Für ${label(y)} und ${label(y - 1)} gibt es keine Buchungen.`}</p>
          ) : (
            <svg
              width={width}
              height={height}
              role="img"
              aria-label={`Kumuliert: ${label(y)} ${fmt(data.totalNow)}, ${label(y - 1)} ${hasPrev ? fmt(data.totalPrev) : 'keine Daten'}`}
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

              {hasPrev && (
                <>
                  <path d={`${path(data.cumPrev, prevEndIdx)} L${prevEnd.x},${yPos(0)} L${x(0)},${yPos(0)} Z`} fill={COLOR_PREV} opacity="0.08" />
                  <path d={path(data.cumPrev, prevEndIdx)} fill="none" stroke={COLOR_PREV} strokeWidth="2" strokeLinejoin="round" strokeLinecap="round" />
                  <circle cx={prevEnd.x} cy={prevEnd.y} r="4" fill={COLOR_PREV} stroke="#fff" strokeWidth="2" />
                  <text x={prevEnd.x + 10} y={prevLabelY - 2} className="chart-end-label">{y - 1}</text>
                  <text x={prevEnd.x + 10} y={prevLabelY + 12} className="chart-end-value">{fmt(data.cumPrev[prevEndIdx - 1])}</text>
                </>
              )}

              {hasNow && nowEnd && (
                <>
                  <path d={`${path(data.cumNow, data.last)} L${nowEnd.x},${yPos(0)} L${x(0)},${yPos(0)} Z`} fill={COLOR_NOW} opacity="0.1" />
                  <path d={path(data.cumNow, data.last)} fill="none" stroke={COLOR_NOW} strokeWidth="2" strokeLinejoin="round" strokeLinecap="round" />
                  <circle cx={nowEnd.x} cy={nowEnd.y} r="4" fill={COLOR_NOW} stroke="#fff" strokeWidth="2" />
                  {nowInside ? (
                    // Linie endet vor dem Ende des Zeitraums: Beschriftung links oberhalb, damit sie die Vorjahreslinie nicht kreuzt
                    <>
                      <text x={nowEnd.x - 8} y={nowEnd.y - 22} className="chart-end-label" textAnchor="end">{y}</text>
                      <text x={nowEnd.x - 8} y={nowEnd.y - 9} className="chart-end-value" textAnchor="end">{fmt(data.cumNow[data.last - 1])}</text>
                    </>
                  ) : (
                    <>
                      <text x={nowEnd.x + 10} y={nowLabelY - 2} className="chart-end-label">{y}</text>
                      <text x={nowEnd.x + 10} y={nowLabelY + 12} className="chart-end-value">{fmt(data.cumNow[data.last - 1])}</text>
                    </>
                  )}
                </>
              )}

              {hover != null && (
                <g pointerEvents="none">
                  <line x1={x(hover)} x2={x(hover)} y1={pad.top} y2={pad.top + plotH} className="chart-crosshair" />
                  {hasPrev && hover < prevEndIdx && (
                    <circle cx={x(hover)} cy={yPos(data.cumPrev[hover])} r="4" fill={COLOR_PREV} stroke="#fff" strokeWidth="2" />
                  )}
                  {hasNow && hover < data.last && (
                    <circle cx={x(hover)} cy={yPos(data.cumNow[hover])} r="4" fill={COLOR_NOW} stroke="#fff" strokeWidth="2" />
                  )}
                </g>
              )}
              <rect x={pad.left} y={pad.top} width={plotW} height={plotH} fill="transparent" />
            </svg>
          )}

          {hover != null && (hasNow || hasPrev) && (
            <div className="chart-tooltip" style={{ left: Math.min(Math.max(x(hover) - 105, 0), width - 220), top: 4 }} role="status">
              <div className="tt-title">{pointLabel(hover)}</div>
              {[
                { key: y, color: COLOR_NOW, show: hover < data.last, day: data.now[hover], cum: data.cumNow[hover] },
                { key: y - 1, color: COLOR_PREV, show: hasPrev && hover < prevEndIdx, day: data.prev[hover], cum: data.cumPrev[hover] },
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
