import tailwindcss from '@tailwindcss/vite';
import react from '@vitejs/plugin-react';
import { defineConfig } from 'vitest/config';

const BANKING_API = process.env.BANKING_API_URL ?? 'http://localhost:18080';
const NOTIFICATION_API = process.env.NOTIFICATION_API_URL ?? 'http://localhost:18081';

export default defineConfig({
  plugins: [react(), tailwindcss()],
  server: {
    proxy: {
      '/api/v1/notifications': NOTIFICATION_API,
      '/api': BANKING_API,
    },
  },
  test: {
    globals: true,
    environment: 'jsdom',
    testTimeout: 20_000,
    setupFiles: './src/test/setup.ts',
    include: ['src/**/*.test.{ts,tsx}'],
    coverage: { include: ['src/**/*.{ts,tsx}'], exclude: ['src/test/**', 'src/main.tsx'], reporter: ['text-summary', 'lcov'] },
  },
});
