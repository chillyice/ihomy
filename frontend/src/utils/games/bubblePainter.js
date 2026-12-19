import { W, H, R, SX, SY, WARN_Y, traceShot, center } from './bubbleEngine'
import { BOMB, colors, disc, drawOrb, drawLauncher } from './bubbleArt'

const distance = (a, b) => Math.hypot(a.x - b.x, a.y - b.y)
const clamp = (n) => Math.max(0, Math.min(1, n))

function drawGuide(ctx, state, angle, value) {
  const shot = traceShot(state, angle)
  if (!shot) return
  const path = shot.path
  const end = path.at(-1)
  const tint = colors[value][0]
  ctx.save()
  ctx.setLineDash([0.1, 13])
  ctx.lineWidth = 4
  ctx.lineCap = 'round'
  ctx.strokeStyle = tint
  ctx.beginPath()
  ctx.moveTo(SX, SY)
  for (const p of path.slice(1, -1)) ctx.lineTo(p.x, p.y)
  ctx.stroke()
  ctx.setLineDash([])
  for (const p of path.slice(1, -2)) disc(ctx, p.x, p.y, 5.5, tint, '#ffffff', 1)
  ctx.globalAlpha = 0.46
  drawOrb(ctx, end.x, end.y, value)
  ctx.globalAlpha = 1
  disc(ctx, end.x, end.y, R - 1, null, '#ffffffda', 1.8)
  if (value === BOMB) {
    ctx.setLineDash([4, 5])
    disc(ctx, end.x, end.y, R * 4.25, '#ffc42926', '#ffdb64', 1.6)
  }
  ctx.restore()
}

function drawLine(ctx, state) {
  const danger = state.grid.length >= 11 || state.untilPush === 1
  const line = danger ? '#ff646a' : '#ffa598b3'
  ctx.save()
  ctx.fillStyle = ctx.strokeStyle = line
  ctx.setLineDash([6, 7])
  ctx.lineWidth = danger ? 2.5 : 1.5
  ctx.beginPath()
  ctx.moveTo(0, WARN_Y)
  ctx.lineTo(W, WARN_Y)
  ctx.stroke()
  for (const x of [0, W]) {
    ctx.beginPath()
    ctx.moveTo(x, WARN_Y - 7)
    ctx.lineTo(x === 0 ? 10 : W - 10, WARN_Y)
    ctx.lineTo(x, WARN_Y + 7)
    ctx.fill()
  }
  ctx.restore()
}

function pointOnPath(path, travel) {
  for (let i = 1; i < path.length; i++) {
    const a = path[i - 1]
    const b = path[i]
    const length = distance(a, b)
    if (travel <= length && length > 0) return { x: a.x + ((b.x - a.x) * travel) / length, y: a.y + ((b.y - a.y) * travel) / length }
    travel -= length
  }
  return path.at(-1)
}

function drawFlight(ctx, { path, length, value }, progress) {
  for (let i = 4; i >= 0; i--) {
    const p = pointOnPath(path, Math.max(0, progress * length - i * 10))
    if (i === 0) drawOrb(ctx, p.x, p.y, value)
    else disc(ctx, p.x, p.y, 14 - i * 2.7, colors[value][0] + '80')
  }
}

// 消除由落点向外传播，悬空球延迟坠落，按实际时间采样以兼容高刷及后台切回。
function drawSplash(ctx, result, elapsed) {
  const target = result.path.at(-1)
  const f = clamp(elapsed / 370)
  ctx.save()
  if (result.bomb) {
    ctx.globalAlpha = 1 - f
    disc(ctx, target.x, target.y, 12 + f * 113, '#ffff9829', '#ffdb76', 6 * (1 - f) + 0.1)
  }
  for (const p of result.popped) {
    const t = clamp((elapsed - Math.min(120, distance(p, target) * 0.45)) / 220)
    if (t >= 1) continue
    ctx.globalAlpha = 1 - t
    if (t < 0.44) drawOrb(ctx, p.x, p.y, p.value, R * (1 + t * 0.48))
    disc(ctx, p.x, p.y, R + t * 11, null, colors[p.value % 10][0], 2.6 * (1 - t))
    for (let i = 0; i < 5; i++) {
      const a = i * 1.257 + p.x + p.y
      const d = 13 + 23 * t
      disc(ctx, p.x + Math.sin(a) * d, p.y + Math.cos(a) * d + 6 * t * t, 3.8 * (1 - t), i % 2 ? '#ffffff' : colors[p.value % 10][1])
    }
  }
  for (const p of result.cracked) {
    ctx.globalAlpha = 1 - f
    for (let i = 0; i < 5; i++) {
      const a = i * 1.257
      disc(ctx, p.x + Math.cos(a) * f * 31, p.y + Math.sin(a) * f * 31 + 22 * f * f, 3, '#c7ffff')
    }
  }
  for (const p of result.dropped) {
    const t = clamp((elapsed - 85) / 500)
    ctx.globalAlpha = 1 - t * t
    const star = p.value === 7
    const y = star ? p.y - 120 * t : p.y - 52 * t + 370 * t * t
    drawOrb(ctx, p.x + (p.x - SX) * t * 0.24, y, p.value, star ? R * (1 + t) : R * (1 - 0.23 * t))
  }
  if (result.points) {
    const p = clamp(elapsed / 620)
    const combo = result.state.combo
    ctx.globalAlpha = clamp((1 - p) * 3)
    ctx.textAlign = 'center'
    ctx.lineJoin = 'round'
    ctx.font = '900 25px system-ui, sans-serif'
    ctx.strokeStyle = '#073463'
    ctx.lineWidth = 5
    ctx.fillStyle = combo >= 2 ? '#ffeb79' : 'white'
    const text = '+' + result.points + (combo >= 2 ? '  ×' + combo : '')
    const x = Math.max(83, Math.min(W - 83, target.x))
    const y = Math.max(68, target.y + 4) - p * 42
    ctx.strokeText(text, x, y)
    ctx.fillText(text, x, y)
  }
  ctx.restore()
}

export function shotAnimation(before, result, reduced) {
  const { path, action } = result
  const length = path.slice(1).reduce((sum, p, i) => sum + distance(path[i], p), 0)
  return {
    before,
    result,
    path,
    length,
    angle: action?.angle ?? Math.atan2(path[1].x - SX, SY - path[1].y),
    value: result.bomb ? BOMB : result.color || (result.swap ? before.next : before.current),
    started: performance.now(),
    duration: reduced ? 50 : Math.min(450, length / 1.53),
    reduced,
    impacted: false,
  }
}

export function paintBoard(ctx, { state, angle, bomb, swap, active }, animation, now) {
  ctx.clearRect(0, 0, W, H)
  const elapsed = animation ? now - animation.started : 0
  const impact = animation ? elapsed - animation.duration : 0
  const flying = animation && impact < 0
  const board = flying ? animation.before : state
  drawLine(ctx, board)
  const shift = animation?.result.pushed && !animation.reduced ? Math.sqrt(3) * R * (1 - clamp(impact / 180)) ** 2 : 0
  board.grid.forEach((row, r) =>
    row.forEach((value, c) => {
      if (!value) return
      const p = center(board, r, c)
      drawOrb(ctx, p.x, p.y - (flying ? 0 : shift), value)
    }),
  )
  const value = bomb ? BOMB : swap ? state.next : state.current
  if (!flying && active) drawGuide(ctx, state, angle, value)
  drawLauncher(
    ctx,
    SX,
    SY,
    flying ? animation.angle : angle,
    flying ? 0 : value,
    flying && !animation.reduced ? Math.max(0, 8 - elapsed / 13) : 0,
  )
  if (flying) drawFlight(ctx, animation, clamp(elapsed / animation.duration))
  else if (animation && !animation.reduced) drawSplash(ctx, animation.result, impact)
}
