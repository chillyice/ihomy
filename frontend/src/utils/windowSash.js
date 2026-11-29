import { resolveMorningWeather } from './morningWeather'

// Measure from the meeting line outwards, keeping the clear pane width fixed.
export const WINDOW_WIDTH_RATIO = 0.95
export const WINDOW_CALIBRATION = Object.freeze({ winterSummerRatio: 1.4, equinoxDepth: 90, windowWidth: WINDOW_WIDTH_RATIO * 100 })
const paneWidth = 0.452
const meetingStile = 0.04
const hingeStile = 0.03
const glassEdge = 0.5 - meetingStile
const glassStart = glassEdge - paneWidth
const hinge = glassStart - hingeStile
export const CASEMENTS = [
  { hinge, glassStart, glassEdge, latch: 0.5 },
  { hinge: 1 - hinge, glassStart: 1 - glassStart, glassEdge: 1 - glassEdge, latch: 0.5 },
]

export function weatherClosesWindow(weather) {
  if (!weather) return false
  const mode = resolveMorningWeather(weather)
  if (mode === 'thunder' || ((mode === 'rain' || mode === 'snow') && Number(weather.precipLevel) >= 3)) return true
  // Some severe conditions fall into the provider's generic light-precipitation bucket.
  if (/大雨|暴雨|强阵雨|极端降雨|大雪|暴雪|冻雨|冰雹|沙尘暴|台风/.test(weather.text ?? weather.nowFull?.text ?? '')) return true
  const scales = String(weather.nowFull?.windScale ?? weather.windScale ?? '').match(/\d+(?:\.\d+)?/g) ?? []
  return scales.some((scale) => Number(scale) >= 6) || Number.parseFloat(weather.nowFull?.windSpeed ?? weather.windSpeed) >= 39
}

// The tip follows an arc about the hinge, including between two stationary poses.
export function sashAtAngle(sash, angle) {
  if (!angle) return sash
  const span = sash.latch - sash.hinge
  return { ...sash, angle, tipX: sash.hinge + span * Math.cos(angle), depth: Math.abs(span) * Math.sin(angle) }
}

export function chooseWindowSashes(allowClosed, random = Math.random) {
  if (allowClosed && random() < 0.45) return CASEMENTS
  const openings = ['left', 'right', 'both'][Math.floor(random() * 3)]
  return CASEMENTS.map((sash, index) => {
    const side = index === 0 ? 'left' : 'right'
    if (openings !== 'both' && openings !== side) return sash
    const angle = ((30 + random() * 45) * Math.PI) / 180
    return sashAtAngle(sash, angle)
  })
}
