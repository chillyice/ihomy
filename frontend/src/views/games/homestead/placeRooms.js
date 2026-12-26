import { isTraining } from './trainingPeak'
import { workshops, sceneForTarget, zoneId } from './sceneAtlas'
import { trails } from './tripRoutes'
import { districts } from './districtScenes'

// “进入”与“营建”分开。进场只换镜头，场内写操作仍由原工作单和营建窗确认。
export const sites = {
  LUMBER_YARD: ['green', 'timber', 'WOOD', 52, 59, 'sawLogs', 19, 43, 'CRAFT', 'bench'],
  HERB_SHED: ['green', 'herbs', 'FORAGE', 51, 62, 'pickHerbs', 83, 49, 'ALCHEMY', 'alchemy'],
  FISH_POND: ['fisher', 'pondSite', 'FISHING', 51, 62, 'castNet', 24, 44, 'COOKING', 'stove'],
  STONE_SHOP: ['mine', 'quarry', 'STONE', 54, 65, 'cutRock', 85, 41, 'SMITH', 'forge'],
  BARN: ['green', 'barn', 'RANCH', 40, 61, 'pasture', 76, 45, 'SEWING', 'dye'],
  THRESHING_FLOOR: ['green', 'thresh', 'FARM', 52, 57, 'fieldwork', 19, 44, 'BREWING', 'wine'],
  GRANARY: ['estate', 'store', 'BAG', 52, 66, 'inventoryBook', 22, 42, 'CHAIN', 'supplies'],
  WELL: ['estate', 'wellSite', 'SKILLS', 44, 54, 'planWork', 78, 44, 'GEAR', 'prepareGear'],
  DRYING_YARD: ['estate', 'drySite', 'BAG', 54, 57, 'inventoryBook', 84, 42, 'TRADE', 'trade'],
  TASK_DESK: ['estate', 'notice', 'QUEST', 49, 46, 'takeQuest', 81, 54, 'WEEKLY', 'weekly'],
  ACADEMY: ['river', 'school', 'APPRENTICE', 23, 55, 'students', 48, 73, 'place:TASK_DESK', 'notice'],
}
export const marketNames = { GRAIN: 'grain', HARVEST: 'harvest', MOUNTAIN: 'mountain', CRAFT: 'craftFair' }
const roads = Object.entries(districts).flatMap(([area, entries]) => entries.map(([, , key, target]) => ({ area, key, target })))

export function roomFor(row) {
  if (!row || row.group === 'DECOR') return ''
  if (row.code === 'ACADEMY') return 'school'
  if (isTraining(row.code) || Object.hasOwn(sites, row.code)) return 'place:' + row.code
  if (Object.hasOwn(workshops, row.skill)) return sceneForTarget(row.skill)
  return ''
}

export function localRoom(id) {
  if (id === 'school') return { code: 'ACADEMY', title: 'school', art: 'school', area: 'river', indoor: true }
  const [type, code] = id.split(':')
  if (type === 'place') {
    if (isTraining(code)) return { code, title: code, practice: true, area: 'dojo' }
    const site = sites[code]
    if (site) return { code, title: site[1], area: site[0], art: code, indoor: code === 'GRANARY', site }
  }
  if (type === 'trip' || type === 'stall') {
    const road = roads.find((p) => p.target === id)
    if (!road) return
    if (type === 'trip' && trails[code]) {
      const [sheet, index] = trails[code]
      return { title: road.key, area: road.area, trip: code, tile: { sheet, index, title: road.key } }
    }
    if (type === 'stall' && marketNames[code]) return { title: road.key, area: road.area, market: code, art: code }
  }
}

// 一处产地会有多条采集工序，沿实际动作表合并同阶目标，预览只读背包。
export function harvestRoutes(skill, jobs, skills, inventory) {
  const level = skills.find((row) => row.code === skill)?.level || 1
  const routes = new Map()
  for (const job of jobs) {
    if (job.skill !== skill) continue
    const tier = Number(job.tier)
    const group = routes.get(tier) || { tier, title: zoneId(skill, tier), target: 'z:' + skill + ':' + tier, items: [], level: job.level }
    group.level = Math.min(group.level, job.level)
    group.locked = level < group.level
    for (const { item } of job.targets || []) {
      if (item && !group.items.some((row) => row.code === item)) group.items.push({ code: item, qty: inventory[item] || 0 })
    }
    routes.set(tier, group)
  }
  return [...routes.values()].sort((a, b) => a.tier - b.tier)
}

export function roomStops(room, route, decor) {
  if (room.practice)
    return [
      [50, 50, 'manage', 'site:' + room.code],
      [25, 40, 'GEAR', 'GEAR'],
      [75, 40, 'profession', 'PROF:' + room.code],
    ]
  if (room.market)
    return [
      [36, 49, 'seeStall', 'stall:' + room.market],
      [68, 65, 'inventoryBook', 'BAG'],
    ]
  if (room.trip)
    return [
      [51, 48, 'prepareTrip', 'trip:' + room.trip],
      [25, 62, 'prepareGear', 'GEAR'],
    ]
  const [, , target, x, y, action, dx, dy, next, label] = room.site
  const entries = [
    [x, y, action, route?.target || target],
    [dx, dy, label, next],
    [50, 29, 'manage', 'site:' + room.code],
  ]
  if (decor) entries.push([dx < 50 ? 80 : 20, 59, 'furnish', 'site:' + decor.code])
  return entries
}
