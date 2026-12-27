// 只模拟手上动作。物品与经验不在这里产生。
export function newHearth(skill, tier, round) {
  const brew = skill === 'BREWING'
  const shift = ((round * 3 + tier) % 7) - 3
  const spread = 13 - Math.floor(tier / 3)
  const centers = brew ? [33 + shift, 72 - shift, 54] : [51 + shift, 77 - shift, 41 + shift]
  return {
    brew,
    zones: centers.map((center, i) => {
      const width = brew && i < 2 ? spread - 5 : spread
      return [center - width, center + width]
    }),
    stage: 0,
    value: brew ? 0 : 15,
    progress: 0,
    danger: 0,
    pressed: false,
    phase: 'idle',
  }
}
export function inZone(s) {
  const [low, high] = s.zones[s.stage]
  return s.value >= low && s.value <= high
}
export function needsHold(s) {
  return !s.brew || s.stage === 2
}
export function hearthReady(s) {
  return s.phase === 'running' && inZone(s) && (!needsHold(s) || s.progress >= 1)
}
export function pressHearth(s, pressed) {
  if (s.phase === 'idle' && pressed) s.phase = 'running'
  if (s.phase === 'running') s.pressed = pressed
}
export function heatStep(s, seconds) {
  if (s.phase !== 'running') return
  const pouring = !needsHold(s)
  const rate = pouring ? (s.pressed ? 21 : 0) : s.brew ? (s.pressed ? -32 : 18) : s.pressed ? 32 : -17
  s.value = Math.max(s.brew ? 0 : 12, Math.min(100, s.value + rate * seconds))
  if (pouring && s.value > s.zones[s.stage][1]) s.phase = 'spill'
  if (!pouring) {
    const danger = s.value > 94
    s.danger = danger ? s.danger + seconds : Math.max(0, s.danger - seconds)
    if (s.danger >= 0.65) s.phase = s.brew ? 'spill' : 'burn'
    if (inZone(s)) s.progress = Math.min(1, s.progress + seconds / (s.brew ? 2.3 : 1.15))
    else s.progress = Math.max(0, s.progress - seconds * 0.36)
  }
  if (s.phase !== 'running') s.pressed = false
}
export function tendHearth(s) {
  if (!hearthReady(s)) return false
  s.pressed = false
  if (s.stage === 2) {
    s.phase = 'done'
  } else {
    s.stage++
    s.progress = 0
    s.danger = 0
    if (s.brew && s.stage === 2) s.value = 25
  }
  return true
}
