// Firmen-Branding an einer Stelle.
// - Name und Farben hier ändern.
// - Logos liegen in frontend/public/:
//     logo.png       Original (für helle Flächen, PDF)
//     logo-hell.png  helle Variante mit weißer Schrift (für die dunkle Seitenleiste)
//     logo-icon.png  nur das Bildzeichen (quadratisch)
//     favicon.png    Symbol im Browser-Tab
//   Zum Austauschen einfach die Dateien mit gleichem Namen ersetzen.
// Die Farben der Oberfläche stehen als CSS-Variablen am Anfang von styles.css.

export const BRAND = {
  company: 'TRADUI Technologies',
  product: 'Zeiterfassung',
  tagline: 'Arbeitszeiten einfach erfassen, auswerten und exportieren.',
  logoSrc: '/logo.png',
  logoLightSrc: '/logo-hell.png',
  iconSrc: '/logo-icon.png',
  colors: {
    primary: [31, 32, 35], // #1f2023 – Anthrazit (Schrift im Logo)
    accent: [242, 147, 39], // #f29327 – Orange (TECHNOLOGIES)
    soft: [253, 241, 227], // #fdf1e3 – helles Orange
  },
};

let logoPngPromise = null;

/**
 * Logo als PNG-Daten-URL mit Seitenverhältnis (für den PDF-Export). Wird einmal erzeugt und gemerkt.
 * Liefert null, wenn das Logo nicht geladen werden kann – der Export funktioniert dann ohne Logo.
 */
export function logoAsPng(maxWidth = 900) {
  if (!logoPngPromise) {
    logoPngPromise = new Promise((resolve) => {
      const img = new Image();
      img.onload = () => {
        try {
          const scale = Math.min(1, maxWidth / img.naturalWidth);
          const canvas = document.createElement('canvas');
          canvas.width = Math.round(img.naturalWidth * scale);
          canvas.height = Math.round(img.naturalHeight * scale);
          canvas.getContext('2d').drawImage(img, 0, 0, canvas.width, canvas.height);
          resolve({ data: canvas.toDataURL('image/png'), ratio: canvas.width / canvas.height });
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
