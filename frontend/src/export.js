// Export der Buchungen als Excel (.xlsx) und PDF.
// Die Bibliotheken werden erst beim Klick geladen, damit die App schnell startet.

import { formatDate, formatMinutes } from './format.js';
import { BRAND, logoAsPng } from './brand.js';

const MONTHS = ['Januar', 'Februar', 'März', 'April', 'Mai', 'Juni', 'Juli', 'August', 'September', 'Oktober', 'November', 'Dezember'];

export function monthLabel(month) {
  if (!month) return 'Alle Monate';
  const [y, m] = month.split('-').map(Number);
  return `${MONTHS[m - 1]} ${y}`;
}

/** Titel und Dateiname aus den Filtern, z. B. "Zeitnachweis Erika Musterfrau – Dezember 2026". */
function describe({ employee, project, kunde, month }) {
  const subject = employee || project || (kunde ? `Kunde ${kunde}` : 'Alle Mitarbeiter');
  const title = `Zeitnachweis ${subject} – ${monthLabel(month)}`;
  const file = ['Zeiten', employee || project || kunde || 'alle', month || 'gesamt']
    .join('_')
    .replace(/[^\p{L}\p{N}_-]+/gu, '-');
  return { title, file };
}

function sumsBy(records, key, label) {
  const map = new Map();
  records.forEach((r) => map.set(r[key], (map.get(r[key]) || 0) + r.workMinutes));
  return [...map.entries()].map(([id, min]) => [label(id), min]).sort((a, b) => b[1] - a[1]);
}

function download(blob, filename) {
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = filename;
  document.body.appendChild(a);
  a.click();
  a.remove();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}

/**
 * @param records   Buchungen wie von der API
 * @param names     { employee(id), project(id) } → Anzeigename
 * @param filter    { employee, project, kunde, month } Anzeigenamen der aktiven Filter (oder leer)
 */
export async function exportExcel(records, names, filter) {
  const { default: ExcelJS } = await import('exceljs');
  const { title, file } = describe(filter);

  const wb = new ExcelJS.Workbook();
  wb.creator = `${BRAND.company} – ${BRAND.product}`;
  wb.company = BRAND.company;
  wb.created = new Date();
  const ws = wb.addWorksheet('Buchungen', {
    pageSetup: { orientation: 'landscape', paperSize: 9, fitToPage: true, fitToWidth: 1, fitToHeight: 0 },
    views: [{ state: 'frozen', ySplit: 4 }],
  });

  ws.columns = [
    { key: 'date', width: 12 },
    { key: 'employee', width: 22 },
    { key: 'project', width: 30 },
    { key: 'start', width: 9 },
    { key: 'end', width: 9 },
    { key: 'break', width: 11 },
    { key: 'hours', width: 13 },
    { key: 'decimal', width: 12 },
    { key: 'comment', width: 40 },
  ];

  ws.mergeCells('A1:I1');
  ws.getCell('A1').value = `${BRAND.company} · ${title}`;
  ws.getCell('A1').font = { size: 14, bold: true, color: { argb: 'FF1F2023' } };
  ws.mergeCells('A2:I2');
  ws.getCell('A2').value = `${filter.kunde ? `Kunde: ${filter.kunde} · ` : ''}Erstellt am ${new Date().toLocaleDateString('de-DE')} · ${records.length} Buchungen`;
  ws.getCell('A2').font = { color: { argb: 'FF666666' } };

  const header = ws.getRow(4);
  header.values = ['Datum', 'Mitarbeiter', 'Projekt', 'Beginn', 'Ende', 'Pause (Min.)', 'Arbeitszeit', 'Stunden', 'Kommentar'];
  header.font = { bold: true, color: { argb: 'FFFFFFFF' } };
  header.eachCell((c) => {
    c.fill = { type: 'pattern', pattern: 'solid', fgColor: { argb: 'FF1F2023' } };
    c.alignment = { vertical: 'middle' };
  });

  const first = 5;
  records.forEach((r, i) => {
    const [y, m, d] = r.date.split('-').map(Number);
    const row = ws.getRow(first + i);
    row.values = [
      new Date(Date.UTC(y, m - 1, d)),
      names.employee(r.employeeId),
      names.project(r.projectId),
      r.startTime,
      r.endTime + (r.endsNextDay ? ' (+1)' : ''),
      r.breakMinutes,
      r.workMinutes / 1440, // Excel-Zeitwert, damit [h]:mm und Summen funktionieren
      Math.round((r.workMinutes / 60) * 100) / 100,
      r.comment || '',
    ];
  });
  const last = first + records.length - 1;

  ws.getColumn('date').numFmt = 'dd.mm.yyyy';
  ws.getColumn('hours').numFmt = '[h]:mm';
  ws.getColumn('decimal').numFmt = '0.00';
  ['break', 'hours', 'decimal'].forEach((k) => (ws.getColumn(k).alignment = { horizontal: 'right' }));

  // Summenzeile mit echten Excel-Formeln
  const totalRow = ws.getRow(last + 2);
  totalRow.getCell(1).value = 'Summe';
  if (records.length > 0) {
    const totalMin = records.reduce((s, r) => s + r.workMinutes, 0);
    totalRow.getCell(7).value = { formula: `SUM(G${first}:G${last})`, result: totalMin / 1440 };
    totalRow.getCell(8).value = { formula: `SUM(H${first}:H${last})`, result: Math.round((totalMin / 60) * 100) / 100 };
  }
  totalRow.font = { bold: true };
  totalRow.eachCell((c) => (c.border = { top: { style: 'thin' } }));

  ws.autoFilter = { from: { row: 4, column: 1 }, to: { row: Math.max(last, 4), column: 9 } };

  // Zweites Blatt: Summen pro Mitarbeiter und pro Projekt
  const sum = wb.addWorksheet('Summen');
  sum.columns = [{ width: 34 }, { width: 14 }, { width: 12 }];
  const addBlock = (startRow, heading, rows) => {
    const h = sum.getRow(startRow);
    h.values = [heading, 'Arbeitszeit', 'Stunden'];
    h.font = { bold: true };
    rows.forEach(([name, min], i) => {
      const row = sum.getRow(startRow + 1 + i);
      row.values = [name, min / 1440, Math.round((min / 60) * 100) / 100];
      row.getCell(2).numFmt = '[h]:mm';
      row.getCell(3).numFmt = '0.00';
    });
    return startRow + rows.length + 2;
  };
  const next = addBlock(1, 'Mitarbeiter', sumsBy(records, 'employeeId', names.employee));
  addBlock(next, 'Projekt', sumsBy(records, 'projectId', names.project));

  const buffer = await wb.xlsx.writeBuffer();
  download(
    new Blob([buffer], { type: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet' }),
    `${file}.xlsx`
  );
}

export async function exportPdf(records, names, filter) {
  const [{ jsPDF }, { autoTable }] = await Promise.all([import('jspdf'), import('jspdf-autotable')]);
  const { title, file } = describe(filter);
  const doc = new jsPDF({ orientation: 'landscape', unit: 'mm', format: 'a4' });
  const accent = BRAND.colors.primary;
  const pageWidth = doc.internal.pageSize.getWidth();
  const pageHeight = doc.internal.pageSize.getHeight();

  // Briefkopf: Firmenlogo links, Produktname rechts, orange Linie
  const logo = await logoAsPng();
  if (logo) {
    const h = 15;
    doc.addImage(logo.data, 'PNG', 14, 7, h * logo.ratio, h);
  } else {
    doc.setFont('helvetica', 'bold');
    doc.setFontSize(13);
    doc.setTextColor(...accent);
    doc.text(BRAND.company, 14, 16);
  }
  doc.setFont('helvetica', 'normal');
  doc.setFontSize(9);
  doc.setTextColor(100);
  doc.text(BRAND.product, pageWidth - 14, 17, { align: 'right' });
  doc.setDrawColor(...BRAND.colors.accent);
  doc.setLineWidth(0.8);
  doc.line(14, 25, pageWidth - 14, 25);

  doc.setFont('helvetica', 'bold');
  doc.setFontSize(15);
  doc.setTextColor(20);
  doc.text(title, 14, 34);
  doc.setFont('helvetica', 'normal');
  doc.setFontSize(9);
  doc.setTextColor(100);
  const filterInfo = [
    `Mitarbeiter: ${filter.employee || 'alle'}`,
    `Projekt: ${filter.project || 'alle'}`,
    `Kunde: ${filter.kunde || 'alle'}`,
    `Zeitraum: ${monthLabel(filter.month)}`,
    `Erstellt am ${new Date().toLocaleDateString('de-DE')}`,
  ].join('   ·   ');
  doc.text(filterInfo, 14, 40);
  doc.setTextColor(0);

  const total = records.reduce((s, r) => s + r.workMinutes, 0);

  autoTable(doc, {
    startY: 45,
    head: [['Datum', 'Mitarbeiter', 'Projekt', 'Beginn', 'Ende', { content: 'Pause', styles: { halign: 'right' } }, { content: 'Arbeitszeit', styles: { halign: 'right' } }, 'Kommentar']],
    body: records.map((r) => [
      formatDate(r.date),
      names.employee(r.employeeId),
      names.project(r.projectId),
      r.startTime,
      r.endTime + (r.endsNextDay ? ' (+1)' : ''),
      `${r.breakMinutes} min`,
      formatMinutes(r.workMinutes),
      r.comment || '',
    ]),
    foot: [['Summe', '', '', '', '', '', { content: formatMinutes(total), styles: { halign: 'right' } }, `${records.length} Buchungen`]],
    showFoot: 'lastPage',
    theme: 'striped',
    styles: { font: 'helvetica', fontSize: 9, cellPadding: { top: 1.6, bottom: 1.6, left: 2, right: 2 } },
    headStyles: { fillColor: accent, textColor: 255 },
    footStyles: { fillColor: BRAND.colors.soft, textColor: 20, fontStyle: 'bold' },
    columnStyles: {
      0: { cellWidth: 28 },
      3: { cellWidth: 16 },
      4: { cellWidth: 20 },
      5: { cellWidth: 18, halign: 'right' },
      6: { cellWidth: 24, halign: 'right' },
    },
    margin: { left: 14, right: 14, bottom: 18 },
  });

  let y = doc.lastAutoTable.finalY + 10;

  // Summen pro Mitarbeiter, wenn nicht nach einem einzelnen Mitarbeiter gefiltert wurde
  const perEmployee = sumsBy(records, 'employeeId', names.employee);
  if (!filter.employee && perEmployee.length > 1) {
    autoTable(doc, {
      startY: y,
      head: [['Mitarbeiter', { content: 'Arbeitszeit', styles: { halign: 'right' } }]],
      body: perEmployee.map(([name, min]) => [name, formatMinutes(min)]),
      theme: 'plain',
      tableWidth: 90,
      styles: { fontSize: 9, cellPadding: 1.5 },
      headStyles: { fontStyle: 'bold', textColor: accent },
      columnStyles: { 1: { halign: 'right' } },
      margin: { left: 14 },
    });
    y = doc.lastAutoTable.finalY + 10;
  }

  // Unterschriftenfelder für den Zeitnachweis (passen sie nicht mehr, kommt eine neue Seite mit Titel)
  y += 4;
  if (y > pageHeight - 18) {
    doc.addPage();
    doc.setFont('helvetica', 'bold');
    doc.setFontSize(11);
    doc.setTextColor(0);
    doc.text(`${title} (Fortsetzung)`, 14, 18);
    doc.setFont('helvetica', 'normal');
    y = 40;
  }
  doc.setDrawColor(120);
  doc.setFontSize(8);
  doc.setTextColor(100);
  doc.line(14, y, 100, y);
  doc.text('Datum, Unterschrift Mitarbeiter', 14, y + 4);
  doc.line(130, y, 216, y);
  doc.text('Datum, Unterschrift Vorgesetzte/r', 130, y + 4);

  // Seitenzahlen
  const pages = doc.getNumberOfPages();
  for (let i = 1; i <= pages; i++) {
    doc.setPage(i);
    doc.setFontSize(8);
    doc.setTextColor(130);
    doc.text(`Seite ${i} von ${pages}`, pageWidth - 14, pageHeight - 8, { align: 'right' });
    doc.text(`${BRAND.company} · ${BRAND.product}`, 14, pageHeight - 8);
  }

  download(doc.output('blob'), `${file}.pdf`);
}
