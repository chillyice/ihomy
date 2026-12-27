import { villageParents } from './villages'
import { localRoom } from './placeRooms'
import { areaOf, regions, trades, locate, jobTier } from './sceneAtlas'
export function gateFor(key, jobs, skills = null) {
  const index = regions.indexOf(key)
  const group = jobs.filter((j) => (index >= 0 ? areaOf(Number(j.tier)) === key : 'ZONE_' + j.skill + '_T' + j.tier === key))
  if (!group.length) return 0
  if (skills && group.some((j) => (skills.find((s) => s.code === j.skill)?.level || 1) >= j.level)) return 0
  return Math.min(...group.map((j) => Number(j.level)))
}
export function parentArea(scene) {
  if (Object.hasOwn(villageParents, scene)) return villageParents[scene]
  const room = localRoom(scene)
  if (room) return room.area
  if (scene === 'chamber' || scene === 'outskirts') return 'home'
  if (scene === 'home' || scene === 'town') return 'river'
  if (['pond', 'mulberry', 'bamboo'].includes(scene)) return 'field'
  if (scene.startsWith('z:')) return areaOf(Number(scene.split(':')[2]))
  if (['COOKING', 'BREWING', 'ALCHEMY'].includes(scene)) return 'kitchens'
  if (['ENHANCE', 'SALVAGE', 'SMITH'].includes(scene)) return 'foundry'
  if (scene === 'TRADE') return 'pier'
  if (['wood', 'SEWING'].includes(scene)) return 'town'
  if (regions.includes(scene) || scene === 'river') return 'world'
  return ''
}
export function routePin(map, place) {
  if (!place || place === map) return ''
  let current = place
  while (current) {
    const parent = parentArea(current)
    if (parent === map) return current
    current = parent
  }
  return ''
}
export function workLocation(action, jobs, service) {
  if (!action) return service || ''
  if (action.battle) return ''
  return locate(action, jobs)
}
export function workTier(action, jobs) {
  return action && trades.includes(action.skill) ? jobTier(action, jobs) : 0
}
export function climateAt(date, mode) {
  const hour = date.getHours()
  const month = date.getMonth()
  const season = ['spring', 'summer', 'autumn', 'winter'][Math.floor(((month + 10) % 12) / 3)]
  const light = hour < 5 || hour >= 20 ? 'night' : hour < 7 ? 'dawn' : hour >= 17 ? 'dusk' : 'day'
  const shower = (date.getDate() * 7 + month * 3 + Math.floor(hour / 3)) % 5 === 0
  return { season, light, weather: mode === 'auto' ? (shower ? (season === 'winter' ? 'snowfall' : 'rain') : 'clear') : mode }
}
