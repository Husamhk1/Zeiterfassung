// Formatierungs-Hilfen (deutsche Schreibweise).

/** 450 -> "7:30 h" */
export function formatMinutes(min) {
  const sign = min < 0 ? '-' : '';
  const abs = Math.abs(min);
  return `${sign}${Math.floor(abs / 60)}:${String(abs % 60).padStart(2, '0')} h`;
}

/** "2026-12-15" -> "Di, 15.12.2026" */
export function formatDate(iso) {
  const [y, m, d] = iso.split('-').map(Number);
  const date = new Date(y, m - 1, d);
  return date.toLocaleDateString('de-DE', { weekday: 'short', day: '2-digit', month: '2-digit', year: 'numeric' });
}

export function todayIso() {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

export function currentMonth() {
  return todayIso().slice(0, 7);
}

/** "2026-12" -> { from: "2026-12-01", to: "2026-12-31" } */
export function monthRange(month) {
  const [y, m] = month.split('-').map(Number);
  const last = new Date(y, m, 0).getDate();
  return { from: `${month}-01`, to: `${month}-${String(last).padStart(2, '0')}` };
}

/** Netto-Minuten aus Start, Ende, Pause (für die Vorschau im Formular). */
export function previewMinutes(start, end, breakMinutes) {
  if (!/^\d{1,2}:\d{2}$/.test(start || '') || !/^\d{1,2}:\d{2}$/.test(end || '')) return null;
  const toMin = (t) => {
    const [h, m] = t.split(':').map(Number);
    return h * 60 + m;
  };
  let diff = toMin(end) - toMin(start);
  if (diff <= 0) diff += 24 * 60; // Nachtschicht
  return diff - (Number(breakMinutes) || 0);
}

/** Arbeitstag für die Anzeige in „Tagen“ (geleistete Stunden ÷ 8). */
export const HOURS_PER_DAY = 8;

/** 4920 Min. -> "10,3 Tage", 480 -> "1,0 Tag" */
export function formatDays(min) {
  const days = min / 60 / HOURS_PER_DAY;
  const text = days.toLocaleString('de-DE', { minimumFractionDigits: 1, maximumFractionDigits: 1 });
  return `${text} ${Math.abs(days - 1) < 0.05 ? 'Tag' : 'Tage'}`;
}

/** Formatiert Minuten je nach gewählter Einheit ('hours' | 'days'). */
export function formatAmount(min, unit) {
  return unit === 'days' ? formatDays(min) : formatMinutes(min);
}
