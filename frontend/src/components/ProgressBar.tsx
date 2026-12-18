import type { PaceStatus } from '../api/types.ts'
import { PACE_TONES } from '../format/labels.ts'

type Props = { percent: number | null; status: PaceStatus; expectedPercent?: number | null; label: string }

export function ProgressBar({ percent, status, expectedPercent = null, label }: Readonly<Props>) {
  const value = Math.min(Math.max(percent ?? 0, 0), 100)
  return (
    <div
      className={`bar bar--${PACE_TONES[status]}`}
      role="progressbar"
      aria-label={label}
      aria-valuemin={0}
      aria-valuemax={100}
      aria-valuenow={value}
    >
      <div className="bar__fill" style={{ width: `${value}%` }} />
      {expectedPercent !== null && expectedPercent > 0 && expectedPercent < 100 && (
        <div className="bar__expected" style={{ left: `${expectedPercent}%` }} title="Gdzie powinieneś być dzisiaj" />
      )}
    </div>
  )
}
