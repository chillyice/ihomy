import { jobTier, trades, sceneForTarget, areaOf } from './sceneAtlas'
export const stations = ['COOKING', 'BREWING', 'CRAFT', 'SEWING', 'SMITH', 'ALCHEMY']

// 地图的首阶别名、作坊主台和备料台都要到同一套场内操作。
export function playableSite(target) {
  const to = target.replace(/^work:/, '')
  const [kind, code, param] = to.split(':')
  const station = kind === 'recipe' ? code : to === 'wood' ? 'CRAFT' : to
  if (stations.includes(station)) return { id: sceneForTarget(station), skill: station, tier: 0, recipe: kind === 'recipe' ? param : '' }
  const skill = to === 'mulberry' ? 'WOOD' : to === 'pond' ? 'FISHING' : kind === 'z' ? code : ''
  const tier = kind === 'z' ? Number(param) : 1
  if (trades.includes(skill) && areaOf(tier)) return { id: sceneForTarget('z:' + skill + ':' + tier), skill, tier, recipe: '' }
  return null
}
const stateOrder = { READY: 0, MATERIALS: 1, BUILDING: 2, LOCKED: 3 }
export function sceneChoices(rows, jobs, tier) {
  return rows
    .filter((r) => !r.battle && !r.code.startsWith('RECYCLE_') && (!tier || jobTier(r.definition, jobs) === tier))
    .sort((a, b) => (stateOrder[a.state] ?? 4) - (stateOrder[b.state] ?? 4))
}
export function timeLeft(timer, now) {
  if (!timer) return null
  const spent = Math.max(0, now - timer.start)
  const remaining = Math.max(0, timer.unit * timer.cycles - spent)
  return { cycle: Math.min(remaining, timer.unit - (spent % timer.unit)), total: Number.isFinite(remaining) ? remaining : null }
}
export const quantity = (o) => (o.qtyMax > o.qty ? o.qty + '–' + o.qtyMax : o.qty)
export const capFor = (plan) => (plan ? Math.min(9999, Math.max(0, plan.available)) : 9999)

export function remainingRuns(head, t) {
  return head?.times ? t('times', { n: Math.max(0, head.times - (head.done || 0)) }) : '∞'
}
