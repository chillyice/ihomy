import { workshops, trades } from './sceneAtlas'

const rooms = import.meta.glob('../../../assets/games/homestead/atlas/{kitchen,wine,dye,bench,alchemy,forge,trade,quench}/*.webp', {
  eager: true,
  import: 'default',
})
// Match building codes, since the paired decorations share the workshop's skill.
const roomByCode = {
  STOVE_HOUSE: 'kitchen',
  WINE_CELLAR: 'wine',
  DYE_WORKS: 'dye',
  WORKSHOP: 'bench',
  ALCHEMY_LAB: 'alchemy',
  SMITHY: 'forge',
  TRADE_OFFICE: 'trade',
  QUENCH_ROOM: 'quench',
}
export function workshopScene(row, level = row?.level) {
  const room = roomByCode[row?.code]
  if (!room || row.group === 'DECOR') return
  return rooms['../../../assets/games/homestead/atlas/' + room + '/' + level + '.webp']
}

export function siteSkill(id) {
  if (id === 'wood' || id === 'mulberry') return id === 'wood' ? 'CRAFT' : 'WOOD'
  if (id === 'pond') return 'FISHING'
  if (id.startsWith('z:')) return id.split(':')[1]
  return Object.hasOwn(workshops, id) ? id : ''
}
export function siteDestination(row) {
  if (!row || row.group === 'DECOR') return ''
  if (Object.hasOwn(workshops, row.skill)) return row.skill
  return { ACADEMY: 'APPRENTICE', GRANARY: 'BAG', TASK_DESK: 'QUEST' }[row.code] || ''
}
export function siteInterior(skill, level) {
  const index = Object.keys(workshops).indexOf(skill)
  if (index < 0) return null
  return { sheet: level >= 9 ? 'masterwork' : level >= 5 ? 'guild' : 'townwork', index, title: workshops[skill] }
}
export function projectUpdates(before, after) {
  return after.filter((row) => before?.some((old) => old.code === row.code && old.phase && old.level < row.level))
}
export function projectEffects(effects, level) {
  return (effects || []).map((effect) => ({ ...effect, bp: (effect.bp || 0) * level, hours: (effect.hours || 0) * level }))
}
export function siteBackdrop(row, level) {
  if (row.group === 'DECOR') return null
  if (trades.includes(row.skill)) return { sheet: row.skill, index: 0 }
  return siteInterior(row.skill, level)
}

// Reduce whole units only. Keep the final fraction of one item that completes the job.
export function fitInvestment(picks, remaining) {
  if (!(remaining > 0)) return []
  let excess = picks.reduce((total, p) => total + p.qty * p.valueMs, 0) - remaining
  return picks
    .map((p) => {
      if (!(p.valueMs > 0)) return { ...p, qty: 0 }
      const drop = Math.max(0, Math.min(p.qty, Math.floor(excess / p.valueMs)))
      excess -= drop * p.valueMs
      return { ...p, qty: p.qty - drop }
    })
    .filter((p) => p.qty > 0)
}
