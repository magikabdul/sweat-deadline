import { cleanup, render, screen } from '@testing-library/react'
import { afterEach, expect, test, vi } from 'vitest'
import App from './App.tsx'

afterEach(() => {
  cleanup()
  vi.unstubAllGlobals()
})

test('shows the application name and version reported by the backend', async () => {
  const fetchMock = vi.fn().mockResolvedValue(
    Response.json({ application: 'sweat-deadline', version: '1.2.3' }),
  )
  vi.stubGlobal('fetch', fetchMock)

  render(<App />)

  expect(await screen.findByText('Backend sweat-deadline 1.2.3 is up.')).toBeDefined()
  expect(fetchMock).toHaveBeenCalledWith('/api/status')
})

test('shows the HTTP status when the backend answers with an error', async () => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue(new Response(null, { status: 503 })))

  render(<App />)

  expect(await screen.findByText('Backend unreachable: HTTP 503')).toBeDefined()
})
