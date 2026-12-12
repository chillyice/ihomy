import { expect, it } from 'vitest'
import { combatActions, workActions, workImpactPoints } from './characterActions'
import { actionFrames, arms, stageGrip } from './characterRig'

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
])('keeps the supporting palm on the %s shaft through wind-up, contact and recovery', (_, clip) => {
  expect(clip.supportGrip).toHaveLength(2)
  for (const { transforms } of actionFrames(clip, false, true)) {
    expect(distance(stagePoint(transforms, true), stagePoint(transforms, false, clip.supportGrip))).toBeLessThan(0.01)
  }
})

// Local cutting edge / tip / hammer face from CharacterWorkTool, including its art scale.
it.each([
  ['WOOD', [71.25, -62.25], 1.8],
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

it('clears the face silhouette with the axe blade at full wind-up', () => {
  const { x, angle } = stageGrip(workActions.WOOD, false, 0)
  // The leftmost hair contour is near x=80 in this pose; the tooth and heel must both read outside it.
  for (const point of [
    [58, -69],
    [79, -50],
  ]) {
    const [offset] = turn(point, [0, 0], angle, 1.8)
    expect(x + offset).toBeLessThan(80)
  }
})
