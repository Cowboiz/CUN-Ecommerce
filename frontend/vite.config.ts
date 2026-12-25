import tailwindcss from '@tailwindcss/vite';
import react from '@vitejs/plugin-react';
import { defineConfig } from 'vite';

export default defineConfig({
  plugins: [react(), tailwindcss()],
  server: {
    port: 5173,
    // Fail instead of silently using another port.
    strictPort: true,
    // The browser sees one origin, as behind nginx, so the backend needs no CORS. "vite preview" uses it too.
    proxy: { '/api': 'http://localhost:8080' },
  },
});
