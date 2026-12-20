import { useEffect, useMemo, useRef, useState } from 'react';
import { BarChart3, Table2 } from 'lucide-react';
import { formatMinutes } from '../format.js';

const MONTHS = ['Januar', 'Februar', 'März', 'April', 'Mai', 'Juni', 'Juli', 'August', 'September', 'Oktober', 'November', 'Dezember'];
const COLOR_NOW = '#e8850f'; // Orange (Firmenfarbe, eine Stufe dunkler für Linien)
const COLOR_PREV = '#8b9099'; // Grau: Vorjahr als Vergleich im Hintergrund

/** Minuten je Tag des Monats (Index 0 = 1. Tag), nach Starttag der Buchung. */
function minutesPerDay(records, daysInMonth) {
  const days = new Array(daysInMonth).fill(0);
  records.forEach((r) => {
    const d = Number(r.date.slice(8, 10));
    if (d >= 1 && d <= daysInMonth) days[d - 1] += r.workMinutes;
  });
  return days;
}

function cumulative(values) {
  let sum = 0;
  return values.map((v) => (sum += v));
}

function niceMaxHours(maxHours) {
  if (maxHours <= 0) return 10;
  const steps = [10, 20, 25, 40, 50, 100, 150, 200, 250, 400, 500, 1000, 2000, 2500, 5000];
  const target = maxHours / 4; // ca. 4 Rasterlinien
  const step = steps.find((s) => s >= target) || Math.ceil(target / 1000) * 1000;
  return Math.ceil(maxHours / step) * step;
}

/**
 * Geleistete Stunden im gewählten Monat im Vergleich zum selben Monat des Vorjahres.
 * Zeigt den kumulierten Verlauf (Summe bis zum jeweiligen Tag) als zwei Linien.
 */
export default function HoursComparisonChart({ month, current, previous, loading }) {
  const [y, m] = month.split('-').map(Number);
  const daysInMonth = new Date(y, m, 0).getDate();
  const prevDaysInMonth = new Date(y - 1, m, 0).getDate();
  const [showTable, setShowTable] = useState(false);
  const [hover, setHover] = useState(null);
  const wrapRef = useRef(null);
  const [width, setWidth] = useState(720);

  useEffect(() => {
    const el = wrapRef.current;
    if (!el) return undefined;
    const ro = new ResizeObserver(([entry]) => setWidth(Math.max(280, Math.floor(entry.contentRect.width))));
    ro.observe(el);
    return () => ro.disconnect();
  }, [showTable]);

  const data = useMemo(() => {
    const now = minutesPerDay(current, daysInMonth);
    const prev = minutesPerDay(previous, prevDaysInMonth);
    // Laufender Monat: aktuelle Linie endet heute
    const today = new Date();
    const isCurrentMonth = today.getFullYear() === y && today.getMonth() + 1 === m;
    const lastDay = isCurrentMonth ? today.getDate() : daysInMonth;
    const isFuture = new Date(y, m - 1, 1) > today;
    return {
      now,
      prev,
      cumNow: cumulative(now),
      cumPrev: cumulative(prev),
      lastDay: isFuture ? 0 : lastDay,
      totalNow: now.reduce((a, b) => a + b, 0),
      totalPrev: prev.reduce((a, b) => a + b, 0),
      // Vorjahr bis zum selben Tag – fairer Vergleich im laufenden Monat
      prevToSameDay: cumulative(prev)[Math.min(lastDay, prevDaysInMonth) - 1] || 0,
      isCurrentMonth,
    };
  }, [current, previous, daysInMonth, prevDaysInMonth, y, m]);

  const compareBase = data.isCurrentMonth ? data.prevToSameDay : data.totalPrev;
  const diff = data.totalNow - compareBase;
  const pct = compareBase > 0 ? Math.round((diff / compareBase) * 100) : null;
  const hasPrev = data.totalPrev > 0;
  const hasNow = data.totalNow > 0;

  // ---------- Geometrie ----------
  const height = 260;
  const pad = { top: 16, right: 92, bottom: 30, left: 44 };
  const plotW = width - pad.left - pad.right;
  const plotH = height - pad.top - pad.bottom;
  const maxMin = Math.max(data.cumNow[data.lastDay - 1] || 0, data.cumPrev[prevDaysInMonth - 1] || 0);
  const maxH = niceMaxHours(maxMin / 60);
  const x = (day) => pad.left + ((day - 1) / Math.max(1, daysInMonth - 1)) * plotW;
  const yPos = (minutes) => pad.top + plotH - (minutes / 60 / maxH) * plotH;
  const ticks = [0, 1, 2, 3, 4].map((i) => (maxH / 4) * i);
  const xTicks = [1, 5, 10, 15, 20, 25, daysInMonth].filter((d, i, a) => a.indexOf(d) === i && d <= daysInMonth);

  const path = (cum, upTo) =>
    cum
      .slice(0, upTo)
      .map((v, i) => `${i === 0 ? 'M' : 'L'}${x(i + 1).toFixed(1)},${yPos(v).toFixed(1)}`)
      .join(' ');

  const nowEnd = data.lastDay > 0 ? { x: x(data.lastDay), y: yPos(data.cumNow[data.lastDay - 1]) } : null;
  const prevEndDay = Math.min(prevDaysInMonth, daysInMonth);
  const prevEnd = { x: x(prevEndDay), y: yPos(data.cumPrev[prevEndDay - 1] || 0) };
  // Endet die aktuelle Linie vor dem Monatsende (laufender Monat), steht ihre Beschriftung im Diagramm
  const nowInside = !!nowEnd && data.lastDay < daysInMonth - 1;
  // Endbeschriftungen am rechten Rand nicht übereinander
  let nowLabelY = nowEnd ? nowEnd.y : 0;
  let prevLabelY = prevEnd.y;
  if (nowEnd && !nowInside && hasPrev && Math.abs(nowLabelY - prevLabelY) < 30) {
    if (nowLabelY <= prevLabelY) prevLabelY = nowLabelY + 30;
    else nowLabelY = prevLabelY + 30;
  }

  function onMove(e) {
    const rect = e.currentTarget.getBoundingClientRect();
    const px = e.clientX - rect.left;
    const day = Math.round(((px - pad.left) / plotW) * (daysInMonth - 1)) + 1;
    setHover(Math.min(daysInMonth, Math.max(1, day)));
  }

  const monthName = MONTHS[m - 1];
  const label = (year) => `${monthName} ${year}`;

  return (
    <div className="chart-card">
      <div className="chart-head">
        <div>
          <h3>Geleistete Stunden im Vergleich zum Vorjahr</h3>
          <p className="chart-sub">Kumuliert über den Monat – {label(y)} gegenüber {label(y - 1)}</p>
        </div>
        <button type="button" className="btn small ghost with-icon" onClick={() => setShowTable((v) => !v)}>
          {showTable ? <BarChart3 size={15} /> : <Table2 size={15} />} {showTable ? 'Als Grafik' : 'Als Tabelle'}
        </button>
      </div>

      <div className="chart-stats">
        <div className="chart-stat">
          <span className="chart-key" style={{ background: COLOR_NOW }} aria-hidden="true" />
          <span className="stat-label">{label(y)}</span>
          <span className="chart-stat-value">{formatMinutes(data.totalNow)}</span>
        </div>
        <div className="chart-stat">
          <span className="chart-key" style={{ background: COLOR_PREV }} aria-hidden="true" />
          <span className="stat-label">{label(y - 1)}</span>
          <span className="chart-stat-value">{hasPrev ? formatMinutes(data.totalPrev) : '–'}</span>
        </div>
        <div className="chart-stat">
          <span className="stat-label">
            Differenz{data.isCurrentMonth ? ` bis zum ${data.lastDay}.` : ''}
          </span>
          <span className={`chart-stat-value ${!hasPrev ? '' : diff >= 0 ? 'delta-up' : 'delta-down'}`}>
            {hasPrev ? `${diff >= 0 ? '+' : '−'}${formatMinutes(Math.abs(diff))}${pct != null ? ` (${diff >= 0 ? '+' : '−'}${Math.abs(pct)} %)` : ''}` : 'keine Vorjahresdaten'}
          </span>
        </div>
      </div>

      {showTable ? (
        <div className="table-wrap chart-table">
          <table>
            <thead>
              <tr>
                <th>Tag</th>
                <th className="num">{label(y)}</th>
                <th className="num">kumuliert</th>
                <th className="num">{label(y - 1)}</th>
                <th className="num">kumuliert</th>
              </tr>
            </thead>
            <tbody>
              {Array.from({ length: daysInMonth }, (_, i) => (
                <tr key={i}>
                  <td>{i + 1}.</td>
                  <td className="num">{data.now[i] ? formatMinutes(data.now[i]) : '–'}</td>
                  <td className="num">{i < data.lastDay ? formatMinutes(data.cumNow[i]) : '–'}</td>
                  <td className="num">{data.prev[i] ? formatMinutes(data.prev[i]) : '–'}</td>
                  <td className="num">{i < prevDaysInMonth ? formatMinutes(data.cumPrev[i]) : '–'}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      ) : (
        <div ref={wrapRef} className={`chart-wrap${loading ? ' is-loading' : ''}`}>
          {!hasNow && !hasPrev ? (
            <p className="empty">Für {label(y)} und {label(y - 1)} gibt es keine Buchungen.</p>
          ) : (
            <svg
              width={width}
              height={height}
              role="img"
              aria-label={`Kumulierte Stunden: ${label(y)} ${formatMinutes(data.totalNow)}, ${label(y - 1)} ${hasPrev ? formatMinutes(data.totalPrev) : 'keine Daten'}`}
              onPointerMove={onMove}
              onPointerLeave={() => setHover(null)}
            >
              {/* Raster und Achsen */}
              {ticks.map((t) => (
                <g key={t}>
                  <line x1={pad.left} x2={pad.left + plotW} y1={yPos(t * 60)} y2={yPos(t * 60)} className="chart-grid" />
                  <text x={pad.left - 8} y={yPos(t * 60) + 4} className="chart-axis" textAnchor="end">
                    {t} h
                  </text>
                </g>
              ))}
              {xTicks.map((d) => (
                <text key={d} x={x(d)} y={height - 8} className="chart-axis" textAnchor="middle">
                  {d}.
                </text>
              ))}

              {/* Vorjahr (grau, im Hintergrund) */}
              {hasPrev && (
                <>
                  <path d={`${path(data.cumPrev, prevEndDay)} L${prevEnd.x},${yPos(0)} L${x(1)},${yPos(0)} Z`} fill={COLOR_PREV} opacity="0.08" />
                  <path d={path(data.cumPrev, prevEndDay)} fill="none" stroke={COLOR_PREV} strokeWidth="2" strokeLinejoin="round" strokeLinecap="round" />
                  <circle cx={prevEnd.x} cy={prevEnd.y} r="4" fill={COLOR_PREV} stroke="#fff" strokeWidth="2" />
                  <text x={prevEnd.x + 10} y={prevLabelY - 2} className="chart-end-label">{y - 1}</text>
                  <text x={prevEnd.x + 10} y={prevLabelY + 12} className="chart-end-value">{formatMinutes(data.cumPrev[prevEndDay - 1])}</text>
                </>
              )}

              {/* Aktuelles Jahr (orange) */}
              {hasNow && nowEnd && (
                <>
                  <path d={`${path(data.cumNow, data.lastDay)} L${nowEnd.x},${yPos(0)} L${x(1)},${yPos(0)} Z`} fill={COLOR_NOW} opacity="0.1" />
                  <path d={path(data.cumNow, data.lastDay)} fill="none" stroke={COLOR_NOW} strokeWidth="2" strokeLinejoin="round" strokeLinecap="round" />
                  <circle cx={nowEnd.x} cy={nowEnd.y} r="4" fill={COLOR_NOW} stroke="#fff" strokeWidth="2" />
                  {nowInside ? (
                    // Linie endet mitten im Monat: Beschriftung links oberhalb des Endpunkts, damit sie die Vorjahreslinie nicht kreuzt
                    <>
                      <text x={nowEnd.x - 8} y={nowEnd.y - 22} className="chart-end-label" textAnchor="end">{y}</text>
                      <text x={nowEnd.x - 8} y={nowEnd.y - 9} className="chart-end-value" textAnchor="end">{formatMinutes(data.cumNow[data.lastDay - 1])}</text>
                    </>
                  ) : (
                    <>
                      <text x={nowEnd.x + 10} y={nowLabelY - 2} className="chart-end-label">{y}</text>
                      <text x={nowEnd.x + 10} y={nowLabelY + 12} className="chart-end-value">{formatMinutes(data.cumNow[data.lastDay - 1])}</text>
                    </>
                  )}
                </>
              )}

              {/* Fadenkreuz */}
              {hover && (
                <g pointerEvents="none">
                  <line x1={x(hover)} x2={x(hover)} y1={pad.top} y2={pad.top + plotH} className="chart-crosshair" />
                  {hasPrev && hover <= prevDaysInMonth && (
                    <circle cx={x(hover)} cy={yPos(data.cumPrev[hover - 1])} r="4" fill={COLOR_PREV} stroke="#fff" strokeWidth="2" />
                  )}
                  {hasNow && hover <= data.lastDay && (
                    <circle cx={x(hover)} cy={yPos(data.cumNow[hover - 1])} r="4" fill={COLOR_NOW} stroke="#fff" strokeWidth="2" />
                  )}
                </g>
              )}
              <rect x={pad.left} y={pad.top} width={plotW} height={plotH} fill="transparent" />
            </svg>
          )}

          {hover && (hasNow || hasPrev) && (
            <div
              className="chart-tooltip"
              style={{ left: Math.min(Math.max(x(hover) - 95, 0), width - 200), top: 4 }}
              role="status"
            >
              <div className="tt-title">{hover}. {monthName}</div>
              {[
                { key: y, color: COLOR_NOW, show: hover <= data.lastDay, day: data.now[hover - 1], cum: data.cumNow[hover - 1] },
                { key: y - 1, color: COLOR_PREV, show: hasPrev && hover <= prevDaysInMonth, day: data.prev[hover - 1], cum: data.cumPrev[hover - 1] },
              ].map((row) => (
                <div className="tt-row" key={row.key}>
                  <span className="tt-line" style={{ background: row.color }} aria-hidden="true" />
                  <strong>{row.show ? formatMinutes(row.cum) : '–'}</strong>
                  <span className="muted">
                    {row.key}
                    {row.show && row.day ? ` · am Tag ${formatMinutes(row.day)}` : ''}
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
