// Angles at anticipation and contact. Negative turns reach forward in the C-facing rig.
// Each arm inherits the shoulder, elbow and wrist rotations of its own chain.
export const combatActions = {
  UNARMED: { torso: [-4, 6], arm: [14, -48], elbow: [-52, -12], support: [-20, 6] },
  THRUST: { torso: [-4, 5], arm: [12, -42], elbow: [-38, -18], wrist: [8, 17], implement: [20, 44], support: [-15, 8] },
  SLASH: { torso: [-7, 9], arm: [-58, -16], elbow: [-34, -8], wrist: [-12, 16], implement: [-52, 70], support: [4, -15] },
  BASH: { torso: [-5, 10], arm: [-42, -18], elbow: [-65, -12], wrist: [-16, 20], support: [-23, -35] },
  BOW: {
    torso: [2, -4],
    arm: [-53, -56],
    elbow: [-17, -19],
    wrist: [10, 14],
    implement: [24, 29],
    support: [-65, -44],
    supportElbow: [-48, -87],
  },
  CROSSBOW: {
    torso: [5, -2],
    arm: [-29, -23],
    elbow: [-46, -51],
    wrist: [9, 12],
    implement: [32, 38],
    support: [-42, -37],
    supportElbow: [-21, -28],
  },
  THROW: { torso: [-8, 8], arm: [22, -63], elbow: [-83, -10], wrist: [-28, 27], support: [-22, 10] },
  METAL: { torso: [-3, 5], arm: [-48, -35], elbow: [-29, -12], wrist: [-28, 24] },
  WOOD: { torso: [5, -2], arm: [-12, -42], elbow: [-16, -40], support: [-8, -31] },
  WATER: { torso: [-4, 4], arm: [-31, -22], elbow: [-44, -15], wrist: [-40, 35] },
  FIRE: { torso: [-6, 7], arm: [7, -48], elbow: [-60, -11], wrist: [-23, 19] },
  EARTH: { torso: [-3, 8], arm: [-44, -9], elbow: [-46, -7], support: [-30, -9] },
}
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
  WOOD: chop,
  STONE: { ...chop, wrist: [-35, 12], implement: [-48, 42] },
  SMITH: { ...chop, elbow: [-55, -8], implement: [-48, 54] },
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
export const workImpactPoints = { WOOD: [399, 464], STONE: [410, 453], SMITH: [379, 428] }
