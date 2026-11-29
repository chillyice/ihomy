// Each coordinate owns its clock so a new solar sample cannot restart a moving sash.
export function projectionCoordinate(initial, eased = false) {
  let start = initial
  let end = initial
  let startedAt = 0
  let moveMs = 0
  return (target, now, duration) => {
    if (!duration) {
      end = target
      moveMs = 0
      return target
    }
    const progress = moveMs ? Math.min(1, (now - startedAt) / moveMs) : 1
    const blend = eased ? progress * progress * (3 - 2 * progress) : progress
    const current = progress === 1 ? end : start + (end - start) * blend
    if (end !== target) {
      start = current
      end = target
      startedAt = now
      moveMs = duration
    }
    return current
  }
}
