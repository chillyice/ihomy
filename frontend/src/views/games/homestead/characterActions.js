import { combatActions } from './characterCombatActions'

export { combatActions }

export function arsenalTrim(code) {
  const level = code?.split('_').at(-1)
  return { 25: '#b3784d', 50: '#77b9ab', 75: '#e3b04d', 100: '#9086de' }[level] || '#b78a54'
}
// Palm coordinates, angles and weight shifts use the same SVG units as characterRig.
// First value is rest, then reach, contact, follow-through and recovery.
function gesture({ supportStation, supportTool, thread, timing, ...tracks }) {
  const clip = { rest: {}, supportStation, supportTool, thread, timing }
  for (const [channel, [start, ...keys]] of Object.entries(tracks)) {
    clip.rest[channel] = start
    clip[channel] = keys
  }
  return clip
}

// Shift weight, look into the distance, adjust the sash and release the shoulders.
export const idleGesture = gesture({
  timing: [0.09, 0.18, 0.29, 0.37, 0.45, 0.56, 0.65, 0.73, 0.81, 0.92],
  torso: [0, -0.8, 0.4, -1.6, -1.4, -0.5, 0, 0.7, 1.1, 0.4, -0.6],
  neck: [0, -1, 0.8, -5.2, -4.5, -0.8, 0, 3.5, 5, 1, -1],
  weightX: [0, 1, 0, -3, -3, -2, 0, 2, 3, 2, 1],
  weightY: [0, -0.7, 0, -1, -0.5, 0, -0.7, 0.5, 1.4, 0, -1],
  frontLeg: [0, 0.5, 0, -1.5, -1.5, -1, 0, 1, 1.5, 1, 0.5],
  backLeg: [0, 0.5, 0, -1.5, -1.5, -1, 0, 1, 1.5, 1, 0.5],
  arm: [0, 1, 0, 3, 3, 2, 0, -4, -2, 0, 1],
  elbow: [0, -2, 0, -5, -4, -3, 0, -6, -4, -1, -2],
  support: [0, 2, 0, 3, 4, 1, -1, 12, 9, -6, 1],
  supportElbow: [0, -2, 0, -4, -5, -2, 0, -63, -73, -12, -1],
  supportWrist: [0, 0, 0, -2, -1, 0, 0, 9, 3, -5, 0],
})

export const idleEquipped = {
  rest: {},
  torso: idleGesture.torso,
  timing: idleGesture.timing,
  neck: idleGesture.neck,
  weightX: idleGesture.weightX,
  weightY: idleGesture.weightY,
  frontLeg: idleGesture.frontLeg,
  backLeg: idleGesture.backLeg,
  arm: idleGesture.arm,
  elbow: idleGesture.elbow,
  support: [2, 0, 3, 4, 1, -1, 1, 2, 0, 1],
  supportElbow: [-2, 0, -4, -5, -2, 0, -3, -2, 0, -1],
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
  FORAGE: gesture({
    handX: [285, 342, 316, 274, 266],
    handY: [337, 319, 360, 329, 309],
    implement: [42, 54, 75, 58, 24],
    torso: [1, 9, 12, 6, 1],
    neck: [2, 0, 3, 4, 6],
    weightX: [0, 6, 9, 3, 0],
    weightY: [1, 4, 9, 4, 0],
    supportStation: [225, 344],
    supportTool: 'BASKET',
  }),
  FARM: gesture({
    handX: [268, 291, 328, 290, 268],
    handY: [307, 224, 355, 362, 343],
    implement: [22, -9, 104, 116, 71],
    torso: [1, -5, 12, 12, 5],
    neck: [2, 5, -4, -3, 1],
    weightX: [0, -5, 7, 4, 2],
    weightY: [0, 1, 11, 12, 4],
    frontLeg: [0, -3, 5, 3, 1],
    backLeg: [0, -3, 4, 2, 1],
    support: [-12, 2, -32, -25, -19],
    supportElbow: [-23, 0, -32, -22, -17],
  }),
  RANCH: gesture({
    handX: [298, 353, 312, 286, 309],
    handY: [320, 320, 336, 329, 306],
    implement: [24, 28, 20, 14, -8],
    torso: [1, 10, 7, 3, 2],
    weightX: [0, 6, 3, 1, 0],
    weightY: [0, 4, 4, 2, 1],
    neck: [2, -2, 0, -1, 1],
    support: [-5, -21, -25, -19, -10],
    supportElbow: [-28, -46, -44, -33, -29],
  }),
  FISHING: gesture({
    timing: [0.37, 0.58, 0.69, 0.82],
    handX: [300, 312, 320, 294, 281],
    handY: [320, 324, 336, 269, 254],
    implement: [4, 11, 21, -11, -23],
    torso: [0, 3, 6, -4, -5],
    weightX: [0, 2, 4, -3, -4],
    weightY: [0, 2, 4, 1, 0],
    neck: [3, 3, 6, -1, -3],
    support: [-11, -14, -27, -10, -6],
    supportElbow: [-37, -42, -46, -70, -64],
    thread: [126, -98],
    lineX: [440, 451, 458, 430, 378],
    lineY: [463, 460, 480, 409, 363],
  }),
  COOKING: gesture({
    handX: [289, 324, 328, 294, 275],
    handY: [306, 308, 339, 337, 310],
    implement: [4, -10, 3, 21, 14],
    torso: [2, 5, 9, 6, 3],
    weightX: [0, 4, 6, 4, 2],
    weightY: [0, 1, 4, 4, 1],
    neck: [0, 2, 0, 3, 2],
    supportStation: [245, 344],
  }),
  BREWING: gesture({
    handX: [283, 311, 321, 322, 304],
    handY: [342, 287, 274, 275, 299],
    implement: [0, 8, 52, 48, 0],
    torso: [4, 3, 5, 5, 3],
    weightX: [1, 0, 3, 3, 2],
    neck: [4, 1, 5, 6, 4],
    support: [-10, -14, -19, -18, -12],
    supportElbow: [-28, -36, -44, -42, -33],
  }),
  ALCHEMY: gesture({
    handX: [289, 323, 321, 296, 288],
    handY: [320, 276, 330, 330, 321],
    implement: [-18, 1, 9, 1, -12],
    torso: [2, 0, 8, 7, 4],
    weightX: [0, 1, 5, 3, 0],
    weightY: [1, 0, 7, 6, 4],
    neck: [3, 2, 1, 4, 4],
    supportStation: [245, 345],
  }),
  CRAFT: gesture({
    timing: [0.21, 0.58, 0.69, 0.84],
    handX: [281, 273, 337, 344, 305],
    handY: [330, 343, 343, 331, 312],
    implement: [-6, 0, 0, 1, -8],
    torso: [2, 2, 11, 10, 5],
    weightX: [0, 0, 9, 9, 4],
    weightY: [0, 3, 7, 6, 3],
    frontLeg: [0, 0, 4, 4, 2],
    backLeg: [0, 0, 5, 4, 2],
    neck: [4, 6, -1, 0, 3],
    supportStation: [243, 351],
  }),
  SEWING: gesture({
    timing: [0.21, 0.58, 0.7, 0.84],
    handX: [314, 297, 300, 320, 330],
    handY: [269, 314, 341, 314, 254],
    implement: [-6, 8, 20, 6, -22],
    torso: [1, 4, 6, 4, 1],
    weightX: [0, 1, 4, 3, 0],
    neck: [4, 6, 7, 5, 2],
    supportStation: [241, 342],
    thread: [18, -20],
    lineX: [311, 311, 311, 311, 311],
    lineY: [357, 357, 357, 357, 357],
  }),
  TRADE: gesture({
    handX: [293, 302, 328, 335, 302],
    handY: [278, 316, 317, 339, 341],
    implement: [3, 0, 0, 9, -2],
    torso: [0, 3, 6, 7, 4],
    weightX: [0, 2, 4, 5, 2],
    neck: [3, 4, 3, 4, 6],
    supportStation: [244, 337],
    supportTool: 'LEDGER',
  }),
  ENHANCE: gesture({
    handX: [282, 293, 312, 315, 307],
    handY: [304, 255, 335, 336, 277],
    implement: [8, 0, 55, 59, 22],
    torso: [0, -2, 8, 8, 1],
    neck: [3, 2, 1, 2, 3],
    weightX: [0, -2, 6, 6, 2],
    weightY: [0, 0, 4, 6, 1],
    support: [-7, -4, -16, -18, -10],
    supportElbow: [-25, -23, -38, -40, -26],
  }),
  STARGAZING: gesture({
    timing: [0.26, 0.58, 0.69, 0.88],
    handX: [303, 303, 303, 303, 303],
    handY: [276, 276, 276, 276, 276],
    implement: [-15, -29, -42, -42, -27],
    torso: [1, 5, 9, 9, 4],
    neck: [-4, -9, -16, -17, -10],
    weightX: [0, 3, 6, 6, 2],
    weightY: [0, 0, 1, 0, 0],
    support: [-9, -20, -27, -27, -19],
    supportElbow: [-25, -48, -63, -61, -41],
  }),
  GEMCUTTING: gesture({
    handX: [302, 333, 329, 328, 314],
    handY: [313, 268, 326, 311, 302],
    implement: [27, 21, 53, 38, 29],
    torso: [3, 6, 8, 6, 4],
    weightX: [0, 3, 5, 4, 1],
    weightY: [1, 0, 3, 2, 1],
    neck: [4, 3, 5, 5, 4],
    supportStation: [241, 342],
    supportTool: 'LOUPE',
  }),
  // Legacy jobs still appear in saved queues and in the character editor.
  FISHERY: { torso: [2, 15], arm: [-7, -37], elbow: [-34, -6], implement: [-12, 20], support: [-32, -5] },
  DAIRY: { torso: [1, 6], arm: [-15, -24], elbow: [-45, -28], wrist: [-12, 12], implement: [-15, 21], supportElbow: [-10, -42] },
  MILL: { torso: [-3, 7], arm: [-38, -10], elbow: [-31, -14], implement: [-16, 18], support: [-13, -16] },
  CONVERT: { torso: [1, 5], arm: [-18, -30], elbow: [-31, -14], wrist: [-8, 10], implement: [-16, 18], support: [-30, -12] },
  SALVAGE: { torso: [4, 7], arm: [-12, -21], elbow: [-40, -30], wrist: [-30, 30], implement: [-14, 14], support: [-24, -23] },
}
export function jointMotion(clip, joint) {
  const [ready, contact] = clip?.[joint] || [0, 0]
  return { '--ready': ready + 'deg', '--contact': contact + 'deg' }
}

// Atlas coordinates are fractions of one inventory cell. Pivot on the physical
// grip, including swords drawn hilt-up and compact items supported in the palm.
export function weaponMount(tile) {
  const code = tile?.artCode || ''
  // 武库原图的握点、刃尖和弩箭在整格内的位置，与旧武器的角度不同。
  if (code.startsWith('AR_')) {
    const branch = code.split('_')[1]
    if (branch === 'HAMMER') return { x: 0.34, y: 0.71, size: 157, turn: 7, tip: [0.58, 0.41] }
    if (branch === 'MAUL') return { x: 0.42, y: 0.58, size: 237, turn: 2, tip: [0.64, 0.36] }
    if (branch === 'LANCE') return { x: 0.44, y: 0.56, size: 240, turn: 1, tip: [0.916, 0.068] }
    if (branch === 'GREATSWORD') return { x: 0.31, y: 0.7, size: 240, turn: 1, tip: [0.916, 0.068] }
    if (branch === 'STAFF') return { x: 0.42, y: 0.58, size: 232, turn: 1, tip: [0.76, 0.23] }
    if (branch === 'BOW') return { x: 0.65, y: 0.5, size: 177, turn: -29, tip: [0.95, 0.5] }
    if (branch === 'CROSSBOW') return { x: 0.39, y: 0.73, size: 142, turn: 26, tip: [0.7, 0.08] }
  }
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
