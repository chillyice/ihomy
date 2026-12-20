import { expect, it } from 'vitest'
import { combatActions, idleEquipped, idleGesture, workActions, workImpactPoints } from './characterActions'
import { actionFrames, arms, stageGrip } from './characterRig'
import { armedGesture } from './characterCombatActions'

// Evaluate the actual keyframe transforms in their SVG nesting order.
function turn([x, y], pivot, angle, scale = 1) {
  const radians = (angle * Math.PI) / 180
  const dx = (x - pivot[0]) * scale
  const dy = (y - pivot[1]) * scale
  return [pivot[0] + dx * Math.cos(radians) - dy * Math.sin(radians), pivot[1] + dx * Math.sin(radians) + dy * Math.cos(radians)]
}
function applyJoint(point, pivot, transform) {
  const angle = Number(transform.match(/rotate\(([^)]+)deg\)/)[1])
  const scale = Number(transform.match(/scale\(([^)]+)\)/)?.[1] ?? 1)
  return turn(point, pivot, angle, scale)
}
function stagePoint(transforms, support, toolPoint = [0, 0]) {
  const arm = support ? arms.near : arms.far
  const implement = support ? transforms.supportImplement : transforms.implement
  const offset = implement ? applyJoint(toolPoint, [0, 0], implement) : toolPoint
  let point = [arm.palm[0] + offset[0], arm.palm[1] + offset[1]]
  point = applyJoint(point, arm.wrist, transforms[support ? 'supportWrist' : 'wrist'])
  point = applyJoint(point, arm.elbow, transforms[support ? 'supportElbow' : 'elbow'])
  point = applyJoint(point, arm.shoulder, transforms[support ? 'support' : 'arm'])
  point = applyJoint(point, [196, 388], transforms.torso)
  const [, dx, dy] = transforms.weight.match(/translate\(([^,]+)px,\s*([^,)]+)px\)/)
  return [point[0] + Number(dx), point[1] + Number(dy)]
}
const distance = (a, b) => Math.hypot(a[0] - b[0], a[1] - b[1])

it.each([
  ['axe', workActions.WOOD],
  ['pickaxe', workActions.STONE],
  ['spear', combatActions.THRUST],
  ['maul', armedGesture('AR_MAUL_50', combatActions.BLUNT)],
  ['greatsword', armedGesture('AR_GREATSWORD_75', combatActions.SLASH)],
  ['lance', armedGesture('AR_LANCE_25', combatActions.THRUST)],
  ['staff', armedGesture('AR_STAFF_FIRE_100', combatActions.FIRE)],
])('keeps the supporting palm on the %s shaft through wind-up, contact and recovery', (_, clip) => {
  expect(clip.supportGrip).toHaveLength(2)
  for (const { transforms } of actionFrames(clip, false, true)) {
    expect(distance(stagePoint(transforms, true), stagePoint(transforms, false, clip.supportGrip))).toBeLessThan(0.01)
  }
})

// Local cutting edge / tip / hammer face from CharacterWorkTool, including its art scale.
it.each([
  ['WOOD', [48, -28], 3.06],
  ['STONE', [75, -13], 1.8],
  ['SMITH', [53, -25.5], 1.7],
])('lands the %s tool on the particle source at contact', (skill, point, scale) => {
  const clip = workActions[skill]
  const { x, y, angle } = stageGrip(clip, false)
  const edge = point.map((value) => value * scale)
  const rotated = turn(edge, [0, 0], angle)
  const strike = [x + rotated[0], y + rotated[1]]
  const contact = actionFrames(clip, false, !!clip.supportGrip).find((f) => Math.abs(f.offset - 0.58) < 1e-8)
  expect(distance(strike, stagePoint(contact.transforms, false, edge))).toBeLessThan(0.01)
  expect(distance(strike, workImpactPoints[skill])).toBeLessThan(1)
})

it('holds the tong hand and its jaw still against the billet as the body rocks', () => {
  const clip = workActions.SMITH
  expect(clip.supportTool).toBe('TONGS')
  const jaw = turn([136, 20], [0, 0], 2.4, 1.06)
  const clamped = [clip.supportStation[0] + jaw[0], clip.supportStation[1] + jaw[1]]
  for (const { transforms } of actionFrames(clip, false, false)) {
    expect(distance(stagePoint(transforms, true), clip.supportStation)).toBeLessThan(0.01)
    expect(distance(stagePoint(transforms, true, jaw), clamped)).toBeLessThan(0.01)
  }
})

it('raises the axe outside the head and keeps its cutting edge visible throughout the swing', () => {
  const frames = actionFrames(workActions.WOOD, false, true)
  const tooth = [48 * 3.06, -28 * 3.06]
  const heel = [31 * 3.06, -2 * 3.06]
  const ready = frames.find((frame) => frame.offset === 0.32)
  expect(stagePoint(ready.transforms, false, tooth)[1]).toBeLessThan(51)
  for (const { transforms } of frames) {
    // Both right corners of the head atlas cell move with the neck and torso.
    const dx = Number(transforms.weight.match(/translate\(([^,]+)px/)[1])
    const headRight = Math.max(
      ...[51, 234].map((y) => {
        const corner = applyJoint([266, y], [195, 226], transforms.neck)
        return applyJoint(corner, [196, 388], transforms.torso)[0] + dx
      }),
    )
    expect(stagePoint(transforms, false, tooth)[0]).toBeGreaterThan(headRight)
    expect(stagePoint(transforms, false, heel)[0]).toBeGreaterThan(headRight)
  }
})

// Coordinates in the local tool drawing (including art scale) and the painted work surface.
it.each([
  ['FARM', [41 * 1.75, -21 * 1.75], [346, 434]],
  ['FORAGE', [70, -42], [375, 417]],
  ['RANCH', [44, 11], [350, 361]],
  ['FISHING', [126, -98], [473, 290]],
  ['COOKING', [35, 57.4], [360, 398]],
  ['BREWING', [58, -21], [373, 307]],
  ['ALCHEMY', [35, 76], [344, 411]],
  ['TRADE', [31, 0], [359, 317]],
  ['CRAFT', [61, 26], [398, 369]],
  ['ENHANCE', [89, -6], [368, 404]],
  ['STARGAZING', [154, 0], [417, 173]],
  ['GEMCUTTING', [56, 0], [363, 371]],
  ['SEWING', [-12, 16], [283, 352]],
])('keeps the %s tip in frame and hits its work surface', (skill, tip, contact) => {
  const clip = workActions[skill]
  const frames = actionFrames(clip, false, false)
  const hit = frames.find((frame) => Math.abs(frame.offset - 0.58) < 1e-8)
  expect(distance(stagePoint(hit.transforms, false, tip), contact)).toBeLessThan(1)
  for (const { transforms } of frames) {
    const [x, y] = stagePoint(transforms, false, tip)
    expect(x > 210 && x < 530 && y > 0 && y < 520).toBe(true)
    if (clip.supportStation) expect(distance(stagePoint(transforms, true), clip.supportStation)).toBeLessThan(0.01)
  }
})

it.each(['FISHING', 'SEWING'])('keeps both ends of the %s thread attached', (name) => {
  const clip = workActions[name]
  for (const { transforms } of actionFrames(clip, false, false)) {
    const start = stagePoint(transforms, false, clip.thread)
    const [x, y, angle, scale] = transforms.thread.match(/-?\d+(?:\.\d+)?/g).map(Number)
    expect(distance(start, [x, y])).toBeLessThan(0.01)
    const [dx, dy] = turn([100 * scale, 0], [0, 0], angle)
    const marker = transforms.marker.match(/-?\d+(?:\.\d+)?/g).map(Number)
    expect(distance([x + dx, y + dy], marker)).toBeLessThan(0.01)
  }
})

it('loops idle and work poses cleanly, and supports a held final pose for one-shot clips', () => {
  for (const clip of [idleGesture, idleEquipped, ...Object.values(workActions)]) {
    const frames = actionFrames(clip, false, !!clip.supportGrip)
    expect(frames[0].transforms).toEqual(frames.at(-1).transforms)
    expect(
      frames.some((frame) => frame.transforms.neck !== frames[0].transforms.neck || frame.transforms.arm !== frames[0].transforms.arm),
    ).toBe(true)
  }
  const keyframes = actionFrames(
    { rest: { neck: 2 }, timing: [0.18, 0.44, 0.6, 0.85], neck: [5, 9, 10, 7], end: { neck: 6 } },
    false,
    false,
  )
  expect(keyframes.find(({ offset }) => offset === 0.44).transforms.neck).toBe('rotate(9deg)')
  expect(keyframes.at(-1).transforms.neck).toBe('rotate(6deg)')
})
