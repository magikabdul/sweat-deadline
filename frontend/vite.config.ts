import react from '@vitejs/plugin-react'
import { defineConfig } from 'vitest/config'

// The production bundle lands in the Spring Boot classpath (static/), so the backend serves
// the UI from the same image. In development `npm run dev` proxies /api to the backend.
export default defineConfig({
  plugins: [react()],
  build: {
    outDir: '../target/classes/static',
    emptyOutDir: true,
  },
  test: {
    environment: 'jsdom',
    coverage: {
      include: ['src/**'],
      reporter: ['text', 'lcov'],
    },
  },
  server: {
    proxy: {
      '/api': 'http://localhost:8080',
    },
  },
})
