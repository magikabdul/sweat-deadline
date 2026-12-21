import type { PaceStatus, Standing } from '../api/types.ts'
import { PACE_LABELS, PACE_TONES } from '../format/labels.ts'

type Props = Readonly<{ status: PaceStatus; standing?: Standing | null; lost?: boolean }>

/** A ranking says where the owner stands instead of how the pace goes. */
function label(status: PaceStatus, standing: Standing | null): string {
  if (standing === null) {
    return PACE_LABELS[status]
  }
  return standing.onPodium ? 'Na podium' : 'Poza podium'
}

export function PaceChip({ status, standing = null, lost = false }: Props) {
  if (lost) {
    return <span className="chip chip--muted">Nierealne</span>
  }
  return <span className={`chip chip--${PACE_TONES[status]}`}>{label(status, standing)}</span>
}
