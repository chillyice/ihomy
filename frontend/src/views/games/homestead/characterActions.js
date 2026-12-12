import { combatActions } from './characterCombatActions'

export { combatActions }
const chop = { torso: [-5, 9], arm: [-46, -9], elbow: [-39, -10], wrist: [-12, 18], implement: [-48, 69], support: [-26, -8] }
const gather = { torso: [2, 15], arm: [-7, -37], elbow: [-34, -6], implement: [-12, 20], support: [-14, -20] }
const stir = { torso: [2, 5], arm: [-18, -30], elbow: [-31, -14], wrist: [-8, 10], implement: [-16, 18], support: [-13, -16] }
const fine = {
  torso: [4, 7],
  arm: [-12, -21],
  elbow: [-40, -30],
  wrist: [-9, 11],
  implement: [-14, 14],
  support: [-24, -23],
  supportElbow: [-28, -34],
}
export const workActions = {
  WOOD: {
    supportGrip: [-24.48, 36.72],
    rest: { torso: -2, arm: 55, elbow: -123, wrist: -3, implement: 8.2, weightX: -2, weightY: 3 },
    torso: [-10, 8, 7, 2],
    arm: [-80, 38, 54, 59],
    elbow: [-97, -138, -140, -132],
    wrist: [-5, 1, -3, 0],
    implement: [-40, 39.2, 45.2, 27.2],
    weightX: [-8, 5, -3, -1],
    weightY: [6, 8, 9, 6],
    frontLeg: [6, -6, -5, 2],
    backLeg: [-8, 8, 6, -3],
    neck: [5, -7, -4, -1],
  },
  STONE: {
    supportGrip: [-28, 34],
    rest: { torso: 1, arm: 60, elbow: -121, wrist: 0, implement: 25, weightX: -1, weightY: 2 },
    torso: [-11, 11, 12, 4],
    arm: [-70, 26, 34, 56],
    elbow: [-115, -100, -113, -127],
    wrist: [-4, 0, 1, 0],
    implement: [-46, 67, 70, 40],
    weightX: [-8, 8, 6, 2],
    weightY: [4, 7, 9, 5],
    frontLeg: [5, -4, -3, 1],
    backLeg: [-5, 6, 3, -2],
    neck: [4, -6, -3, 1],
  },
  SMITH: {
    supportTool: 'TONGS',
    supportStation: [235, 332],
    rest: { torso: -2, arm: 60, elbow: -125, wrist: 0, implement: 3, weightX: -2, weightY: 3 },
    torso: [-7, 9, 8, 4],
    arm: [-51, 19, 21, 46],
    elbow: [-130, -124, -129, -132],
    wrist: [0, 0, 0, 0],
    implement: [-30, 54, 48, 36],
    weightX: [-6, 8, 5, 2],
    weightY: [5, 7, 7, 4],
    frontLeg: [5, -4, -3, 1],
    backLeg: [-5, 6, 3, -2],
    neck: [4, -6, -3, 1],
  },
  FORAGE: gather,
  FARM: { ...gather, arm: [-35, -8] },
  RANCH: { ...gather, torso: [1, 7], wrist: [0, -17] },
  FISHING: { torso: [-4, 3], arm: [-52, -20], elbow: [-28, -10], wrist: [-14, 16], implement: [-42, 18] },
  FISHERY: { ...gather, support: [-32, -5] },
  DAIRY: { ...fine, supportElbow: [-10, -42] },
  MILL: { ...stir, torso: [-3, 7], arm: [-38, -10] },
  COOKING: stir,
  BREWING: { ...stir, wrist: [24, -34] },
  ALCHEMY: { ...stir, elbow: [-49, -27] },
  CONVERT: { ...stir, support: [-30, -12] },
  CRAFT: fine,
  SEWING: { ...fine, elbow: [-58, -20] },
  SALVAGE: { ...fine, wrist: [-30, 30] },
  TRADE: { ...fine, arm: [2, -32], support: [-28, 4] },
  ENHANCE: { ...chop, arm: [-24, -8], elbow: [-43, -20] },
}
export function jointMotion(clip, joint) {
  const [ready, contact] = clip?.[joint] || [0, 0]
  return { '--ready': ready + 'deg', '--contact': contact + 'deg' }
}

// Atlas coordinates are fractions of one inventory cell. Pivot on the physical
// grip, including swords drawn hilt-up and compact items supported in the palm.
export function weaponMount(tile) {
  const code = tile?.artCode || ''
  const type = tile?.attackType || tile?.gear?.attackType || code.split('_').find((part) => part in combatActions)
  if (type === 'SLASH' || ['STONE_KNIFE', 'IRON_SWORD', 'STEEL_SWORD', 'STAR_SABRE'].includes(code))
    return { x: 0.76, y: 0.22, size: 175, turn: 180 }
  if (type === 'BOW') return { x: 0.41, y: 0.52, size: 185, turn: 0, flip: true }
  if (type === 'CROSSBOW') return { x: 0.39, y: 0.64, size: 152, turn: 0 }
  if (type === 'BASH') return { x: 0.49, y: 0.53, size: 110, turn: 0 }
  if (type === 'METAL') return { x: 0.57, y: 0.21, size: 88, turn: 0 }
  if (['WATER', 'EARTH', 'FIRE', 'THROW'].includes(type)) return { x: 0.48, y: 0.65, size: 66, turn: 0 }
  if (type === 'THRUST' || type === 'WOOD') return { x: 28 / 199, y: 176 / 199, size: 226, turn: 0 }
  return { x: 0.5, y: 0.55, size: 96, turn: 0 }
}

// Stage coordinates of the cutting edge, pick tip and hammer face at the 58% contact pose.
export const workImpactPoints = { WOOD: [450, 335], STONE: [376, 460], SMITH: [392, 359] }
