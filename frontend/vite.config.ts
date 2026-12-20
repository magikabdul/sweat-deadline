import react from '@vitejs/plugin-react'
import { defineConfig } from 'vitest/config'
import { mockApi } from './mock-server.ts'

// The production bundle lands in the Spring Boot classpath (static/), so the backend serves
// the UI from the same image. In development `npm run dev` proxies /api to the backend;
// `npm run dev:mock` (mode "mock") serves synthetic data instead, without a backend.
export default defineConfig(({ mode }) => ({
  plugins: [react(), ...(mode === 'mock' ? [mockApi()] : [])],
  build: {
    outDir: '../target/classes/static',
    emptyOutDir: true,
  },
  test: {
    environment: 'jsdom',
    // one test reads the stylesheet, to keep the card grid at four in a row
    css: true,
    coverage: {
      include: ['src/**'],
      reporter: ['text', 'lcov'],
    },
  },
  server: {
    proxy: mode === 'mock' ? undefined : { '/api': 'http://localhost:8080' },
  },
}))
