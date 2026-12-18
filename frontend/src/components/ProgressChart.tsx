import type { ChallengeUnit, DayProgress } from '../api/types.ts'
import { formatDayShort } from '../format/time.ts'
import { formatValue } from '../format/units.ts'

type Props = { days: DayProgress[]; goal: number | null; unit: ChallengeUnit; unitId: number | null }

const WIDTH = 640
const HEIGHT = 220
const PAD = { left: 8, right: 8, top: 12, bottom: 24 }

type Point = { x: number; y: number; day: DayProgress }

function plot(days: DayProgress[], top: number): (Point | null)[] {
  const inner = WIDTH - PAD.left - PAD.right
  const height = HEIGHT - PAD.top - PAD.bottom
  const step = days.length > 1 ? inner / (days.length - 1) : 0
  return days.map((day, index) =>
    day.progress === null ? null : { x: PAD.left + index * step, y: PAD.top + height - (day.progress / top) * height, day },
  )
}

/** Runs of consecutive days with a reading: a day without one breaks the line instead of being bridged. */
function segments(plotted: (Point | null)[]): Point[][] {
  const runs: Point[][] = []
  let current: Point[] = []
  for (const point of plotted) {
    if (point) {
      current.push(point)
    } else if (current.length > 0) {
      runs.push(current)
      current = []
    }
  }
  return current.length > 0 ? [...runs, current] : runs
}

function path(points: Point[]): string {
  return points.map((point, index) => `${index === 0 ? 'M' : 'L'}${point.x.toFixed(1)},${point.y.toFixed(1)}`).join(' ')
}

function area(points: Point[]): string {
  const base = HEIGHT - PAD.bottom
  return `${path(points)} L${points.at(-1)?.x},${base} L${points[0].x},${base} Z`
}

/** Cumulative progress by day; days without a reading are gaps in the line, never zeros. */
export function ProgressChart({ days, goal, unit, unitId }: Readonly<Props>) {
  const maxProgress = Math.max(0, ...days.map((day) => day.progress ?? 0))
  const top = Math.max(goal ?? 0, maxProgress) || 1
  const plotted = plot(days, top)
  const points = plotted.filter((point) => point !== null)
  const runs = segments(plotted).filter((run) => run.length > 1)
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
        {runs.map((run) => (
          <g key={run[0].day.date}>
            <path className="chart__area" d={area(run)} />
            <path className="chart__line" d={path(run)} />
          </g>
        ))}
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
