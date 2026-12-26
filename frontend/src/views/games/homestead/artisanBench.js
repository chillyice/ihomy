// 只管理本轮手上动作。成败以外不产生任何物品、经验或开工请求。
export const doses = [1, 3, 5]
export const strikeX = [226, 330, 434]
export function balanceTilt({ target, weight }) {
  return Math.max(-31, Math.min(31, (target - weight) * 6))
}
export const jointX = [132, 330, 528]
export const needlePoints = [
  [330, 65],
  [432, 107],
  [475, 210],
  [432, 313],
  [330, 355],
  [228, 313],
  [185, 210],
  [228, 107],
]
const hammerPaths = [
  [0, 1, 2, 1, 0],
  [2, 1, 0, 1, 2],
  [1, 0, 2, 0, 1],
]

export function prepareBench(skill, tier = 1, round = 0) {
  const pattern = Math.max(0, Math.floor(tier) + Math.floor(round))
  const state = { skill, done: false, step: 0, hint: '' }
  switch (skill) {
    case 'CRAFT':
      return { ...state, pieces: [0, 1, 2].map((n) => (n + 1 + (pattern % 2)) % 3), joints: [], picked: null }
    case 'SEWING':
      return { ...state, holes: needlePoints.map((_, n) => (pattern + (pattern % 2 ? -n : n) + 8) % 8) }
    case 'SMITH':
      return { ...state, heat: 0, strikes: hammerPaths[pattern % 3] }
    case 'ALCHEMY':
      return { ...state, target: 11 + (pattern % 8), weight: 0, portions: [] }
    default:
      throw new Error('Unsupported workshop')
  }
}

export function workBench(state, action, n) {
  if (state.done) return state
  const next = { ...state, hint: '' }
  switch (state.skill) {
    case 'CRAFT': {
      if (!Number.isInteger(n) || !jointX[n]) return state
      if (action === 'pick' && !state.joints.includes(state.pieces[n])) return { ...next, picked: n }
      if (action !== 'fit' || state.joints.includes(n)) return state
      if (state.picked === null) return { ...next, hint: 'pickFirst' }
      if (state.pieces[state.picked] !== n) return { ...next, hint: 'wrongJoint' }
      return { ...next, picked: null, joints: [...state.joints, n], step: state.step + 1, done: state.step === 2 }
    }
    case 'SEWING': {
      if (action !== 'sew') return state
      if (state.holes[state.step] !== n) return { ...next, hint: 'wrongHole' }
      return { ...next, step: state.step + 1, done: state.step + 1 === state.holes.length }
    }
    case 'SMITH': {
      if (state.step === state.strikes.length) return action === 'quench' ? { ...next, heat: 0, done: true } : state
      if (action === 'pump') return { ...next, heat: Math.min(100, state.heat + 40) }
      if (action === 'cool') return state.heat > 0 ? { ...state, heat: Math.max(0, state.heat - 5) } : state
      if (action !== 'hammer') return state
      if (state.heat < 40) return { ...next, hint: 'tooCold' }
      if (state.strikes[state.step] !== n) return { ...next, hint: 'missStrike' }
      return { ...next, heat: state.heat - 15, step: state.step + 1 }
    }
    case 'ALCHEMY': {
      if (action === 'undo' && state.portions.length)
        return { ...next, weight: state.weight - doses[state.portions.at(-1)], portions: state.portions.slice(0, -1) }
      if (action === 'seal') return state.weight === state.target ? { ...next, done: true } : state
      if (action !== 'dose' || !doses[n]) return state
      if (state.weight >= state.target) return state
      const weight = state.weight + doses[n]
      return { ...next, weight, portions: [...state.portions, n], hint: weight > state.target ? 'over' : '' }
    }
  }
  return state
}

export function benchCue(state) {
  if (state.done) return 'finish'
  if (state.hint) return state.hint
  switch (state.skill) {
    case 'CRAFT':
      return state.picked === null ? 'join' : 'align'
    case 'SEWING':
      return 'stitch'
    case 'SMITH':
      return state.step === state.strikes.length ? 'temper' : state.heat < 40 ? 'pump' : 'beat'
    case 'ALCHEMY':
      return state.weight === state.target ? 'seal' : 'weigh'
  }
}
