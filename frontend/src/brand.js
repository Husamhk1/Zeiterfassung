// Firmen-Branding an einer Stelle.
// - Name und Farben hier ändern.
// - Logo: Datei frontend/public/logo.svg durch das eigene Logo ersetzen
//   (SVG oder PNG; bei PNG den Pfad unten anpassen, z. B. '/logo.png').
//   Für das Browser-Symbol (Favicon) zusätzlich frontend/public/favicon.svg ersetzen.
// Die Farben für die Oberfläche stehen als CSS-Variablen am Anfang von styles.css.

export const BRAND = {
  company: 'Muster Firma',
  product: 'Zeiterfassung',
  tagline: 'Arbeitszeiten einfach erfassen, auswerten und exportieren.',
  logoSrc: '/logo.svg',
  colors: {
    primary: [22, 50, 92], // #16325c – Dunkelblau
    accent: [31, 78, 140], // #1f4e8c
    soft: [232, 238, 247], // #e8eef7
  },
};

let logoPngPromise = null;

/**
 * Logo als PNG-Daten-URL (für den PDF-Export). Wird einmal erzeugt und gemerkt.
 * Liefert null, wenn das Logo nicht geladen werden kann – der Export funktioniert dann ohne Logo.
 */
export function logoAsPng(size = 256) {
  if (!logoPngPromise) {
    logoPngPromise = new Promise((resolve) => {
      const img = new Image();
      img.onload = () => {
        try {
          const canvas = document.createElement('canvas');
          canvas.width = size;
          canvas.height = size;
          canvas.getContext('2d').drawImage(img, 0, 0, size, size);
          resolve(canvas.toDataURL('image/png'));
        } catch {
          resolve(null);
        }
      };
      img.onerror = () => resolve(null);
      img.src = BRAND.logoSrc;
    });
  }
  return logoPngPromise;
}
