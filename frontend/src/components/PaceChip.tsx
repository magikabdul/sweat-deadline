import type { PaceStatus } from '../api/types.ts'
import { PACE_LABELS, PACE_TONES } from '../format/labels.ts'

export function PaceChip({ status }: Readonly<{ status: PaceStatus }>) {
  return <span className={`chip chip--${PACE_TONES[status]}`}>{PACE_LABELS[status]}</span>
}
