const degrees = Math.PI / 180
const mountTilt = -29
const tips = [
  [-30, -79],
  [-30, 79],
]
// Stations along the draw axis: rest, nock, full draw, loose, follow-through, recover.
const draw = [
  [0, 54],
  [0.32, 74],
  [0.58, 112],
  [0.63, 124],
  [0.72, 119],
  [0.86, 65],
  [1, 54],
]
function drawLength(phase) {
  const end = draw.findIndex(([time]) => phase <= time)
  if (end <= 0) return draw[0][1]
  const [a, start] = draw[end - 1],
    [b, finish] = draw[end]
  const t = (phase - a) / (b - a)
  return start + (finish - start) * t * t * (3 - 2 * t)
}
export function bowHandGrip(phase) {
  const length = drawLength(phase)
  return [-length * Math.cos(mountTilt * degrees), -length * Math.sin(mountTilt * degrees)]
}
function segment(start, end) {
  const dx = end[0] - start[0],
    dy = end[1] - start[1]
  return `translate(${start[0]}px,${start[1]}px) rotate(${Math.atan2(dy, dx) / degrees}deg) scaleX(${Math.hypot(dx, dy)})`
}
function placement([x, y], angle, scale = 1) {
  return `translate(${x}px,${y}px) rotate(${angle}deg) scale(${scale})`
}
export function bowTransforms({ leadPalm, supportPalm, angle, phase, releaseState }) {
  const tilt = angle + mountTilt
  const cos = Math.cos(tilt * degrees),
    sin = Math.sin(tilt * degrees)
  const point = ([x, y]) => [leadPalm[0] + x * cos - y * sin, leadPalm[1] + x * sin + y * cos]
  // Hold the nock through the release frame. The string springs back independently
  // while the fingers continue a little to the rear.
  let center = supportPalm
  if (phase > 0.58 && phase < 0.86) {
    const elapsed = phase - 0.58
    const stretch = 112 - 30
    const rebound = -30 - stretch * Math.exp(-42 * elapsed) * Math.cos(95 * elapsed)
    const returnToHand = Math.max(0, Math.min(1, (phase - 0.78) / 0.08))
    const [x, y] = point([rebound, 0])
    center = [x + (supportPalm[0] - x) * returnToHand, y + (supportPalm[1] - y) * returnToHand]
  }
  const aiming = Math.atan2(leadPalm[1] - supportPalm[1], leadPalm[0] - supportPalm[0]) / degrees
  let arrow = placement(supportPalm, aiming)
  if (phase <= 0.580001) {
    releaseState.nock = supportPalm
    releaseState.angle = aiming
  } else if (phase < 0.86) {
    const travel = (phase - 0.58) * 650
    const direction = releaseState.angle * degrees
    const [x, y] = releaseState.nock
    arrow = placement([x + travel * Math.cos(direction), y + travel * Math.sin(direction)], releaseState.angle, phase < 0.81 ? 1 : 0)
  } else {
    // Re-nock in the last part of the loop, with no second projectile in flight.
    arrow = placement(supportPalm, aiming, Math.min(1, (phase - 0.86) / 0.1))
  }
  return {
    bowBody: placement(leadPalm, tilt),
    bowUpperString: segment(point(tips[0]), center),
    bowLowerString: segment(point(tips[1]), center),
    bowArrow: arrow,
  }
}
