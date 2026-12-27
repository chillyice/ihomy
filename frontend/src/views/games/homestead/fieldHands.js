// 所有坐标按 540 × 320 的近景画面。这里只推进手上的动作，不计算物品或经验。
const plants = [
  [111, 116],
  [237, 94],
  [390, 106],
  [165, 218],
  [297, 222],
  [433, 201],
]
const seams = [
  [112, 195],
  [218, 209],
  [320, 160],
  [421, 131],
]
const furrows = [
  [187, 111],
  [379, 114],
  [285, 200],
]

function shuffle(list, seed) {
  const values = [...list]
  let n = seed
  for (let i = values.length - 1; i > 0; i--) {
    n = (Math.imul(n, 1664525) + 1013904223) >>> 0
    const j = Math.floor((n / 4294967296) * (i + 1))
    ;[values[i], values[j]] = [values[j], values[i]]
  }
  return values
}

export const penPoint = (id) => [74 + 96 * (id % 5), 121 + 71 * Math.floor(id / 5)]
export const adjacent = (from, to) => Math.abs((from % 5) - (to % 5)) + Math.abs(Math.floor(from / 5) - Math.floor(to / 5)) === 1

export function createField(skill, tier, round) {
  const seed = (round + 1) * 101 + (tier + 1) * 17
  const base = { skill, tier, step: 0, done: false }
  if (skill === 'FORAGE') {
    const kinds = shuffle([0, 1, 2, 0, 1, 2], seed)
    // 先认齐三种，再复辨第一种。高阶采集转为辨别茧、网和藤。
    const order = shuffle([0, 1, 2], seed * 7)
    return { ...base, kinds, order: [...order, order[0]], picked: [] }
  }
  if (skill === 'STONE')
    return { ...base, mirror: seed % 2 === 0, vein: seams.map(([x, y]) => [seed % 2 ? x : 540 - x, y + ((seed % 5) - 2) * 4]) }
  if (skill === 'RANCH') {
    // 两排石障各留一个缺口，左右缺口相反，始终有路可走。
    const blocks = seed % 2 ? [1, 6, 8, 13] : [6, 11, 3, 8]
    return { ...base, blocks, position: 5, right: true, trail: [5] }
  }
  return { ...base, tilled: [], sown: [], watered: 0 }
}

export const farmJob = (state) => (state.tilled.length < 3 ? 'hoe' : state.sown.length < 3 ? 'sow' : 'water')

export function fieldTargets(state) {
  if (state.done) return []
  if (state.skill === 'RANCH')
    return Array.from({ length: 15 }, (_, id) => ({ id, at: penPoint(id) })).filter(
      ({ id }) => adjacent(state.position, id) && !state.blocks.includes(id),
    )
  if (state.skill === 'STONE') return [{ id: state.step, at: state.vein[state.step] }]
  if (state.skill === 'FORAGE') return plants.map((at, id) => ({ id, at })).filter(({ id }) => !state.picked.includes(id))
  const job = farmJob(state)
  if (job === 'water') return [{ id: 3, at: [68, 205] }]
  const used = job === 'hoe' ? state.tilled : state.sown
  return furrows.map((at, id) => ({ id, at })).filter(({ id }) => !used.includes(id))
}

export const herbPoint = (id) => plants[id]
export const plotPoint = (id) => furrows[id]
export const gateSeconds = 0.64
export const chargeMs = 1650
export function pickForce(elapsed) {
  const cycle = (Math.max(elapsed, 0) / chargeMs) % 2
  return cycle > 1 ? 2 - cycle : cycle
}

export function takeStep(state, id, force = 0) {
  if (!fieldTargets(state).some((t) => t.id === id)) return ''
  let feedback
  if (state.skill === 'FORAGE') {
    if (state.kinds[id] !== state.order[state.step]) return 'mismatch'
    state.picked.push(id)
    feedback = 'picked'
    state.done = state.picked.length === state.order.length
  } else if (state.skill === 'STONE') {
    if (force < 0.39) return 'weak'
    if (force > 0.79) return 'hard'
    feedback = 'cracked'
    state.done = state.step === state.vein.length - 1
  } else if (state.skill === 'RANCH') {
    if (id % 5 !== state.position % 5) state.right = id % 5 > state.position % 5
    const back = state.trail.indexOf(id)
    if (back === -1) state.trail.push(id)
    else state.trail.length = back + 1
    state.position = id
    feedback = 'guided'
    state.done = id === 9
  } else {
    const job = farmJob(state)
    if (job === 'hoe') state.tilled.push(id)
    else if (job === 'sow') state.sown.push(id)
    else state.watered++
    state.done = state.watered === 3
    feedback = { hoe: 'turned', sow: 'seeded', water: 'sprout' }[job]
  }
  state.step++
  return feedback
}
