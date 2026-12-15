import { bowTransforms, bowHandGrip } from './characterBow'

// Rest pivots are in C's drawing coordinates. Both arms share the same torso frame.
export const arms = {
  near: { shoulder: [155, 253], elbow: [137, 320], wrist: [128, 362], palm: [126, 379] },
  far: { shoulder: [232, 256], elbow: [251, 317], wrist: [263, 362], palm: [267, 375] },
}

const defaultTiming = [0.32, 0.58, 0.72, 0.86]
const channels = [
  'handX',
  'handY',
  'lineX',
  'lineY',
  'torso',
  'arm',
  'elbow',
  'wrist',
  'support',
  'supportElbow',
  'supportWrist',
  'implement',
  'weightX',
  'weightY',
  'frontLeg',
  'backLeg',
  'neck',
]
const radians = Math.PI / 180
const vector = (start, end) => [end[0] - start[0], end[1] - start[1]]
const length = ([x, y]) => Math.hypot(x, y)
const bearing = ([x, y]) => Math.atan2(y, x) / radians
function rotate([x, y], origin, degrees) {
  const angle = degrees * radians,
    dx = x - origin[0],
    dy = y - origin[1]
  return [origin[0] + dx * Math.cos(angle) - dy * Math.sin(angle), origin[1] + dx * Math.sin(angle) + dy * Math.cos(angle)]
}

function palmPosition(pose, primary) {
  let palm = rotate(primary.palm, primary.wrist, pose.wrist)
  palm = rotate(palm, primary.elbow, pose.elbow)
  palm = rotate(palm, primary.shoulder, pose.arm)
  return palm
}

function localPoint(pose, [x, y]) {
  return rotate([x - pose.weightX, y - pose.weightY], [196, 388], -pose.torso)
}

// Two-link inverse kinematics. Keep elbows below the line from shoulder to target.
function reachPoint(supporting, target) {
  const reach = vector(supporting.shoulder, target)
  const upper = vector(supporting.shoulder, supporting.elbow),
    lower = vector(supporting.elbow, supporting.palm)
  const a = length(upper),
    b = length(lower)
  const scale = Math.max(1, length(reach) / (a + b))
  const d = Math.min(a + b - 0.001, Math.max(Math.abs(a - b) + 0.001, length(reach) / scale))
  const elbowBend = -Math.acos((d * d - a * a - b * b) / (2 * a * b))
  const shoulderAngle = bearing(reach) - Math.atan2(b * Math.sin(elbowBend), a + b * Math.cos(elbowBend)) / radians
  return { arm: shoulderAngle - bearing(upper), elbow: elbowBend / radians + bearing(upper) - bearing(lower), scale }
}

// The assisting palm tracks a point on the moving handle throughout the swing.
function supportPose(pose, clip, primary, supporting) {
  const [dx, dy] = rotate(clip.supportGrip || [0, 0], [0, 0], pose.implement - pose.torso)
  const [x, y] = palmPosition(pose, primary)
  const target = clip.supportStation ? localPoint(pose, clip.supportStation) : [x + dx, y + dy]
  const { arm, elbow, scale } = reachPoint(supporting, target)
  return { support: arm, supportElbow: elbow, supportWrist: 0, supportScale: scale }
}

export function articulated(clip) {
  return !!clip && (clip.rest || clip.supportGrip || Object.values(clip).some((value) => Array.isArray(value) && value.length === 4))
}

function jointTracks(clip) {
  const count = clip.timing?.length ?? defaultTiming.length
  return Object.fromEntries(
    channels.map((channel) => {
      const rest = clip.rest?.[channel] ?? 0
      const values = clip[channel] || []
      const keys = Array.from({ length: count }, (_, i) => values[i] ?? (i === 2 && values.length === 2 ? (values[1] + rest) / 2 : rest))
      return [channel, [rest, ...keys, clip.end?.[channel] ?? rest]]
    }),
  )
}

// Workshop gestures specify a palm path on the work surface instead of guessed elbow angles.
function samplePose(clip, tracks, primary, i, blend) {
  const pose = Object.fromEntries(channels.map((key) => [key, tracks[key][i] + (tracks[key][i + 1] - tracks[key][i]) * blend]))
  if (clip.handX) {
    const target = localPoint(pose, [pose.handX, pose.handY])
    const { arm, elbow } = reachPoint(primary, target)
    Object.assign(pose, { arm, elbow, wrist: 0 })
  }
  return pose
}

function worldPalm(pose, arm, support = false) {
  const angles = support ? { wrist: pose.supportWrist, arm: pose.support, elbow: pose.supportElbow } : pose
  let palm = palmPosition(angles, arm)
  if (support && pose.supportScale) palm = palm.map((n, i) => arm.shoulder[i] + (n - arm.shoulder[i]) * pose.supportScale)
  const p = rotate(palm, [196, 388], pose.torso)
  return [p[0] + pose.weightX, p[1] + pose.weightY]
}
export function stageGrip(clip, nearLead, frameIndex = 1) {
  const tracks = jointTracks(clip)
  const primary = nearLead ? arms.near : arms.far
  const pose = samplePose(clip, tracks, primary, Math.max(0, frameIndex), frameIndex < 0 ? 0 : 1)
  const [x, y] = worldPalm(pose, primary)
  return {
    x,
    y,
    angle: clip.implement ? pose.implement : pose.torso + pose.arm + pose.elbow + pose.wrist,
  }
}
export function actionFrames(clip, nearLead, paired, drawBow = false) {
  const tracks = jointTracks(clip)
  const phases = [0, ...(clip.timing ?? defaultTiming), 1]
  const primary = nearLead ? arms.near : arms.far,
    supporting = nearLead ? arms.far : arms.near
  const frames = []
  const releaseState = {}
  // Sample the continuous grip constraint once per clip. The browser then plays transforms natively.
  for (let i = 0; i < phases.length - 1; i++) {
    const steps = Math.ceil((phases[i + 1] - phases[i]) * 50)
    for (let n = 0; n < steps + (i === phases.length - 2 ? 1 : 0); n++) {
      const u = n / steps,
        blend = u * u * (3 - 2 * u)
      const pose = samplePose(clip, tracks, primary, i, blend)
      const offset = phases[i] + (phases[i + 1] - phases[i]) * u
      if (drawBow) Object.assign(pose, supportPose(pose, { supportGrip: bowHandGrip(offset) }, primary, supporting))
      else if (paired || clip.supportStation) Object.assign(pose, supportPose(pose, clip, primary, supporting))
      const residual = clip.implement ? pose.implement - pose.torso - pose.arm - pose.elbow - pose.wrist : 0
      const transforms = { weight: `translate(${pose.weightX}px,${pose.weightY}px)`, implement: `rotate(${residual}deg)` }
      for (const key of ['torso', 'arm', 'elbow', 'wrist', 'support', 'supportElbow', 'supportWrist', 'neck', 'frontLeg', 'backLeg'])
        transforms[key] = `rotate(${pose[key]}deg)`
      if (clip.supportStation)
        transforms.supportImplement = `rotate(${-pose.torso - pose.support - pose.supportElbow}deg) scale(${1 / pose.supportScale})`
      if (drawBow || paired || clip.supportStation) transforms.support += ` scale(${pose.supportScale})`
      if (clip.thread) {
        const [x, y] = worldPalm(pose, primary)
        const [dx, dy] = rotate(clip.thread, [0, 0], pose.implement)
        const span = [pose.lineX - x - dx, pose.lineY - y - dy]
        transforms.thread = `translate(${x + dx}px,${y + dy}px) rotate(${bearing(span)}deg) scaleX(${length(span) / 100})`
        transforms.marker = `translate(${pose.lineX}px,${pose.lineY}px)`
      }
      if (drawBow) {
        const leadPalm = worldPalm(pose, primary)
        const supportPalm = worldPalm(pose, supporting, true)
        Object.assign(
          transforms,
          bowTransforms({ leadPalm, supportPalm, angle: pose.implement, phase: offset, canDraw: true, releaseState }),
        )
      }
      frames.push({ offset, transforms })
    }
  }
  return frames
}
