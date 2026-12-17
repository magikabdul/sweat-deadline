import { useEffect, useState } from 'react'

type Status = {
  application: string
  version: string
}

function App() {
  const [status, setStatus] = useState<Status | null>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    fetch('/api/status')
      .then((response) => {
        if (!response.ok) {
          throw new Error(`HTTP ${response.status}`)
        }
        return response.json() as Promise<Status>
      })
      .then(setStatus)
      .catch((reason: Error) => setError(reason.message))
  }, [])

  return (
    <main className="app">
      <h1>sweat-deadline</h1>
      <p>Garmin Connect challenges, daily progress and a morning plan.</p>
      {status && (
        <p className="status">
          Backend {status.application} {status.version} is up.
        </p>
      )}
      {error && <p className="status status--error">Backend unreachable: {error}</p>}
    </main>
  )
}

export default App
