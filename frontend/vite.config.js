import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';

// Entwicklung: `npm run dev` (Port 5173), Anfragen an /api gehen an Spring Boot (Port 8080).
// Produktion: `npm run build` schreibt die fertige Oberfläche nach src/main/resources/static,
// dann liefert Spring Boot sie unter http://localhost:8080/ aus.
export default defineConfig({
  plugins: [react()],
  server: {
    proxy: {
      '/api': 'http://localhost:8080',
    },
  },
  build: {
    outDir: '../src/main/resources/static',
    emptyOutDir: true,
    // exceljs/jspdf werden erst beim Export nachgeladen
    chunkSizeWarningLimit: 1200,
  },
});
