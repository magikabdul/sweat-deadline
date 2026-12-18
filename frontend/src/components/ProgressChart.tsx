import type { ChallengeUnit, DayProgress } from '../api/types.ts'
import { formatDayShort } from '../format/time.ts'
import { formatValue } from '../format/units.ts'

type Props = { days: DayProgress[]; goal: number | null; unit: ChallengeUnit; unitId: number | null }

const WIDTH = 640
const HEIGHT = 220
const PAD = { left: 8, right: 8, top: 12, bottom: 24 }

type Point = { x: number; y: number; day: DayProgress }

function plot(days: DayProgress[], top: number): Point[] {
  const inner = WIDTH - PAD.left - PAD.right
  const height = HEIGHT - PAD.top - PAD.bottom
  const step = days.length > 1 ? inner / (days.length - 1) : 0
  return days
    .filter((day) => day.progress !== null)
    .map((day) => ({
      x: PAD.left + days.indexOf(day) * step,
      y: PAD.top + height - ((day.progress ?? 0) / top) * height,
      day,
    }))
}

function path(points: Point[]): string {
  return points.map((point, index) => `${index === 0 ? 'M' : 'L'}${point.x.toFixed(1)},${point.y.toFixed(1)}`).join(' ')
}

/** Cumulative progress by day; days without a reading are gaps in the line, never zeros. */
export function ProgressChart({ days, goal, unit, unitId }: Readonly<Props>) {
  const maxProgress = Math.max(0, ...days.map((day) => day.progress ?? 0))
  const top = Math.max(goal ?? 0, maxProgress) || 1
  const points = plot(days, top)
  const goalY = goal === null ? null : PAD.top + (HEIGHT - PAD.top - PAD.bottom) * (1 - goal / top)
  const first = days[0]
  const last = days.at(-1)
  return (
    <figure className="chart">
      <svg viewBox={`0 0 ${WIDTH} ${HEIGHT}`} role="img" aria-label="Wykres narastającego postępu wyzwania">
        <line className="chart__axis" x1={PAD.left} x2={WIDTH - PAD.right} y1={HEIGHT - PAD.bottom} y2={HEIGHT - PAD.bottom} />
        {goalY !== null && (
          <>
            <line className="chart__goal" x1={PAD.left} x2={WIDTH - PAD.right} y1={goalY} y2={goalY} />
            <text className="chart__label" x={WIDTH - PAD.right} y={goalY - 4} textAnchor="end">
              cel {formatValue(goal ?? 0, unit, unitId)}
            </text>
          </>
        )}
        {points.length > 1 && <path className="chart__area" d={`${path(points)} L${points.at(-1)?.x},${HEIGHT - PAD.bottom} L${points[0].x},${HEIGHT - PAD.bottom} Z`} />}
        {points.length > 1 && <path className="chart__line" d={path(points)} />}
        {points.map((point) => (
          <circle key={point.day.date} className="chart__dot" cx={point.x} cy={point.y} r={3}>
            <title>{`${formatDayShort(point.day.date)}: ${formatValue(point.day.progress ?? 0, unit, unitId)}`}</title>
          </circle>
        ))}
        {first && (
          <text className="chart__label" x={PAD.left} y={HEIGHT - 6}>
            {formatDayShort(first.date)}
          </text>
        )}
        {last && days.length > 1 && (
          <text className="chart__label" x={WIDTH - PAD.right} y={HEIGHT - 6} textAnchor="end">
            {formatDayShort(last.date)}
          </text>
        )}
      </svg>
    </figure>
  )
}
