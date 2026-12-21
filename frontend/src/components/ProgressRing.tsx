import type { ChallengeView } from '../api/types.ts'
import { isLost } from '../format/forecast.ts'
import { PACE_TONES } from '../format/labels.ts'
import { challengeIcon } from '../format/names.ts'
import { share } from '../format/units.ts'

type Props = { challenge: ChallengeView; size?: number }

const RADIUS = 42
const CIRCUMFERENCE = 2 * Math.PI * RADIUS

function fraction(challenge: ChallengeView): number {
  const { standing } = challenge
  switch (true) {
    case standing !== null:
      return standing?.onPodium ? 1 : share(challenge.progress, standing?.rivalSteps ?? null)
    case challenge.earned:
      return 1
    case challenge.percent !== null:
      return Math.min(Math.max((challenge.percent ?? 0) / 100, 0), 1)
    default:
      return 0
  }
}

/** A Garmin-style badge: a ring filled to the challenge's progress around the sport's glyph. */
export function ProgressRing({ challenge, size = 76 }: Readonly<Props>) {
  const done = fraction(challenge)
  return (
    <div className={`ring ring--${isLost(challenge) ? 'muted' : PACE_TONES[challenge.pace.status]}`} style={{ width: size, height: size }}>
      <svg viewBox="0 0 100 100" aria-hidden="true">
        <circle className="ring__track" cx="50" cy="50" r={RADIUS} />
        <circle
          className="ring__value"
          cx="50"
          cy="50"
          r={RADIUS}
          strokeDasharray={`${done * CIRCUMFERENCE} ${CIRCUMFERENCE}`}
          transform="rotate(-90 50 50)"
        />
      </svg>
      <span className="ring__icon" style={{ fontSize: size * 0.38 }}>
        {challengeIcon(challenge)}
      </span>
    </div>
  )
}
