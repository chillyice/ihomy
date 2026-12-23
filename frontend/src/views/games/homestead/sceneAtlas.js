import { regionalSites } from './regionalSites'
import { villagePins } from './villages'
export const regions = ['field', 'sheaf', 'peach', 'cliff', 'ridge', 'ferry', 'lake', 'citadel', 'snow']
export const trades = ['WOOD', 'FORAGE', 'FISHING', 'STONE', 'RANCH', 'FARM']
export const zoneId = (skill, tier) => 'ZONE_' + skill + '_T' + tier
export const areaOf = (tier) => regions[tier - 1]
export function resolveJob(actions, jobs, skill, tier) {
  const codes = new Set(actions.map((a) => a.code))
  const job = jobs.find((j) => j.skill === skill && Number(j.tier) === tier)
  const action = job?.targets?.find((t) => codes.has(t.action))?.action
  return action || (codes.has(zoneId(skill, tier)) ? zoneId(skill, tier) : null)
}
export function jobTier(action, jobs) {
  if (!action || !trades.includes(action.skill)) return 1
  const job = jobs.find((j) => j.targets?.some((t) => t.action === action.code))
  return Number(job?.tier || action.tier || [1, 13, 25, 37, 50, 62, 75, 88, 100].filter((n) => n <= (action.level || 1)).length)
}
export function locate(action, jobs) {
  if (!action) return 'home'
  if (action.battle) return 'field'
  if (action.skill === 'CRAFT') return 'wood'
  if (!trades.includes(action.skill)) return workshops[action.skill] ? action.skill : 'town'
  const tier = jobTier(action, jobs)
  return areaOf(tier) ? sceneForTarget('z:' + action.skill + ':' + tier) : 'field'
}
export function sceneForTarget(to) {
  if (to === 'z:WOOD:1') return 'mulberry'
  if (to === 'z:FISHING:1') return 'pond'
  if (to === 'CRAFT') return 'wood'
  return to
}
export const yardScenes = ['outskirts', 'home', 'chamber']
export const maps = ['world', 'river', 'town', ...regions, ...Object.keys(villagePins)]
export const pins = {
  ...villagePins,
  home: [
    pin('home', 'chamber'),
    pin('home', 'outskirts'),
    pin('home', 'bench', 'CRAFT'),
    pin('home', 'stove', 'COOKING'),
    pin('home', 'wine', 'BREWING'),
    pin('home', 'estate'),
  ],
  chamber: [
    pin('chamber', 'courtyard', 'home'),
    pin('chamber', 'CODEX'),
    pin('chamber', 'GEAR'),
    pin('chamber', 'QUEST'),
    pin('chamber', 'warehouse', 'BAG'),
    pin('chamber', 'sewingRoom', 'SEWING'),
  ],
  outskirts: [
    pin('outskirts', 'courtyard', 'home'),
    pin('outskirts', 'forge', 'SMITH'),
    pin('outskirts', 'alchemy', 'ALCHEMY'),
    pin('outskirts', 'notice', 'QUEST'),
    pin('outskirts', 'river'),
    pin('outskirts', 'world'),
  ],
  wood: [
    [43, 53, 'bench', 'CRAFT'],
    [64, 32, 'upgrade', 'site:WORKSHOP'],
  ],
  world: [
    [51, 46, 'river'],
    [15, 72, 'field'],
    [38, 70, 'sheaf'],
    [16, 44, 'peach'],
    [25, 22, 'cliff'],
    [85, 21, 'ridge'],
    [64, 69, 'ferry'],
    [86, 67, 'lake'],
    [86, 44, 'citadel'],
    [53, 18, 'snow'],
  ],
  river: [pin('river', 'home'), pin('river', 'town'), pin('river', 'market', 'SHOP'), pin('river', 'school'), pin('river', 'dojo')],
  town: [
    [19, 28, 'wood'],
    [40, 26, 'dye', 'SEWING'],
    [60, 26, 'forge', 'SMITH'],
    [79, 29, 'quench', 'ENHANCE'],
    [17, 51, 'alchemy', 'ALCHEMY'],
    [36, 48, 'stove', 'COOKING'],
    [60, 46, 'wine', 'BREWING'],
    [81, 52, 'salvage', 'SALVAGE'],
    [18, 74, 'trade', 'TRADE'],
    [39, 73, 'craftFair', 'stall:CRAFT'],
    [60, 74, 'pier', 'RIVER'],
    [80, 75, 'waters'],
  ],
  mulberry: [[29, 48, 'pick', 'z:WOOD:1']],
  pond: [[45, 57, 'fish', 'z:FISHING:1']],
  bamboo: [[31, 29, 'bamboo', 'w:0']],
  field: [pin('field', 'green'), pin('field', 'bamboo'), pin('field', 'explore', 'EXPLORE')],
  sheaf: [pin('sheaf', 'fisher')],
  cliff: [pin('cliff', 'mine')],
  citadel: [pin('citadel', 'pass')],
  snow: [pin('snow', 'sanctuary')],
}

function pin(region, site, target, label = site) {
  const [x, y] = regionalSites[region][site]
  return [x / 5, y / 2.8125, label, target]
}

// 按 HomesteadDungeon.Region.rank 排列，编码末尾的 1、4、7 是旧分组。
const encounters = [
  ['hunt', 'HUNT_1'],
  ['granary', 'WARD_1'],
  ['well', 'EXORCISE_1'],
  ['tiger', 'HUNT_4'],
  ['temple', 'WARD_4'],
  ['ghost', 'EXORCISE_4'],
  ['marsh', 'HUNT_7'],
  ['city', 'WARD_7'],
  ['mirror', 'EXORCISE_7'],
]
// 风铃竹海在一阶竹林内，其余野外路线按 HomesteadWild.Route.tier 展示。
const wildPins = { 4: ['kiln', 'w:1'], 7: ['moon', 'w:2'], 9: ['stars', 'w:3'] }
export function encounterTier(region) {
  const code = region?.replace(/_DEEP$/, '')
  return encounters.findIndex((row) => row[1] === code) + 1
}
export const workshops = {
  COOKING: 'stove',
  BREWING: 'wine',
  SEWING: 'dye',
  CRAFT: 'bench',
  ALCHEMY: 'alchemy',
  SMITH: 'forge',
  TRADE: 'trade',
  ENHANCE: 'quench',
  SALVAGE: 'salvage',
}
export function sceneTile(id) {
  if (id.startsWith('z:')) {
    const [, skill, n] = id.split(':')
    return { sheet: skill, index: Number(n) - 1, title: zoneId(skill, n) }
  }
  if (workshops[id]) return { sheet: 'townwork', index: Object.keys(workshops).indexOf(id), title: workshops[id] }
}
export function points(id) {
  const tile = sceneTile(id)
  if (tile) return [[46, 53, tile.title, id]]
  const tier = regions.indexOf(id) + 1
  if (!tier) return pins[id]
  const [site, code] = encounters[tier - 1]
  return [
    ...(pins[id] || []),
    pin(id, site, 'd:' + code),
    ...(wildPins[tier] ? [pin(id, ...wildPins[tier])] : []),
    ...trades.map((skill) => pin(id, skill, sceneForTarget('z:' + skill + ':' + tier), zoneId(skill, tier))),
  ]
}

export function battleTerrain(region) {
  const i = Math.max(0, encounterTier(region) - 1)
  return { backgroundPosition: (i % 3) * 50 + '% ' + Math.floor(i / 3) * 50 + '%' }
}
