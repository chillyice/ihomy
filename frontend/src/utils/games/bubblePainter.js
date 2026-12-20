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

// 每发只生成一次轨迹时标和碎片速度，绘制时直接采样。长帧、重放或新一发接管都不会改变粒子轨迹。
export const SPLASH_MS = 900
const gold = '#ffdb55'
const white = '#fffde2'
const easeOut = (t) => 1 - (1 - t) ** 3

function glint(ctx, x, y, size, tint) {
  ctx.fillStyle = tint
  ctx.beginPath()
  ctx.moveTo(x, y - size)
  ctx.quadraticCurveTo(x, y, x + size * 0.72, y)
  ctx.quadraticCurveTo(x, y, x, y + size)
  ctx.quadraticCurveTo(x, y, x - size * 0.72, y)
  ctx.quadraticCurveTo(x, y, x, y - size)
  ctx.fill()
}

function halo(ctx, x, y, radius, tint) {
  const gradient = ctx.createRadialGradient(x, y, 0, x, y, radius)
  gradient.addColorStop(0, tint + 'dc')
  gradient.addColorStop(0.52, tint + '62')
  gradient.addColorStop(1, tint + '00')
  disc(ctx, x, y, radius, gradient)
}

function drawJet(ctx, { x, y, angle }, t, tint) {
  if (t < 0 || t >= 1) return
  ctx.save()
  ctx.translate(x, y)
  ctx.rotate(angle)
  ctx.globalAlpha = 1 - t
  halo(ctx, 0, 0, 44, tint)
  ctx.strokeStyle = white
  ctx.lineWidth = 3 * (1 - t)
  ctx.beginPath()
  ctx.ellipse(0, 0, 12 + t * 31, 6 + t * 10, 0, 0, 2 * Math.PI)
  ctx.stroke()
  for (let i = -3; i <= 3; i++) {
    const a = i * 0.47
    const d = 13 + easeOut(t) * (i % 2 ? 40 : 23)
    glint(ctx, Math.sin(a) * d, -Math.cos(a) * d, (i % 2 ? 7 : 12) * (1 - t), i % 2 ? tint : white)
  }
  ctx.restore()
}

function drawFlight(ctx, { path, length, value, duration }, elapsed) {
  const travel = length * clamp(elapsed / duration)
  const { x, y } = pointOnPath(path, travel)
  const tint = value === BOMB ? gold : colors[value][3]
  ctx.save()
  // 拖尾沿真实折线倒采样，撞墙时不会穿过反射面。
  // 同一层合成一次，避免半透明尾焰在重叠处出现横纹。
  for (const core of [false, true]) {
    ctx.beginPath()
    for (let i = 1; i < 22 && travel >= i * 4; i++) {
      const p = pointOnPath(path, travel - i * 4)
      const size = (core ? 8 : 18) * (1 - i / 22)
      ctx.moveTo(p.x + size, p.y)
      ctx.arc(p.x, p.y, size, 0, Math.PI * 2)
    }
    ctx.globalAlpha = core ? 0.8 : 0.53
    ctx.fillStyle = core ? white : tint
    ctx.fill()
  }
  for (let i = 1; i <= 5 && travel >= i * 16; i++) {
    const p = pointOnPath(path, travel - i * 16)
    ctx.globalAlpha = 1 - i / 6
    glint(ctx, p.x + Math.sin(i * 8) * 14, p.y + Math.cos(i * 8) * 14, 6 - i * 0.65, i % 2 ? white : tint)
  }
  ctx.globalAlpha = 0.85
  halo(ctx, x, y, 36, tint)
  ctx.globalAlpha = 1
  drawOrb(ctx, x, y, value)
  ctx.restore()
}

function buildSplash(result) {
  const origin = result.path.at(-1)
  const count = result.popped.length + result.dropped.length
  const heavy = result.bomb || count >= 8
  const combo = Math.min(result.state.combo, 5)
  const bits = []
  const bursts = []
  const drops = []
  const rescued = []
  function scatter(p, delay, ice, n) {
    for (let i = 0; i < n; i++) {
      const phase = (i + 1) * 2.39996 + p.x * 0.39 + p.y * 0.53
      const speed = (ice ? 65 : 42) + ((i * 37 + p.x) % 39)
      bits.push({
        x: p.x,
        y: p.y,
        delay,
        dx: Math.cos(phase) * speed,
        dy: Math.sin(phase) * speed - 34,
        life: 360 + ((i * 83 + p.x) % 190),
        ice,
        tint: ice ? (i % 2 ? '#a7edff' : '#f1ffff') : i % 3 === 0 ? gold : i % 3 === 1 ? white : colors[p.value % 10][3],
        star: !ice && i % 3 === 0,
      })
    }
  }
  for (const p of result.cracked) scatter(p, 0, true, 8)
  const perOrb = Math.min(7 + combo, Math.max(1, Math.floor(116 / Math.max(1, result.popped.length))))
  for (const p of result.popped) {
    const delay = Math.min(192, distance(origin, p) * (result.bomb ? 0.72 : 0.92))
    bursts.push({ ...p, delay })
    if (p.value === 7) rescued.push({ ...p, delay })
    scatter(p, delay + 42, p.value > 10, perOrb)
  }
  for (const p of result.dropped) {
    const delay = 82 + Math.min(122, distance(origin, p) * 0.48)
    if (p.value === 7) rescued.push({ ...p, delay })
    else drops.push({ ...p, delay, dx: (p.x - SX) * 0.27 + Math.sin(p.y + p.x) * 33, dy: 45 + ((p.x * 5 + p.y) % 58) })
  }
  return { origin, count, heavy, combo, bursts, drops, bits, rescued }
}

function drawFragments(ctx, bits, elapsed) {
  for (const p of bits) {
    const t = (elapsed - p.delay) / p.life
    if (t < 0 || t >= 1) continue
    const spread = 0.19 + 0.81 * t
    const x = p.x + p.dx * spread
    const y = p.y + p.dy * spread + (p.ice ? 140 : 65) * t * t
    ctx.globalAlpha = 1 - t * t
    if (p.ice) {
      const size = 8 * (1 - t * 0.58)
      const u = Math.cos(t * 9 + p.x) * size
      const v = Math.sin(t * 9 + p.x) * size
      ctx.beginPath()
      ctx.moveTo(x + u, y + v)
      ctx.lineTo(x - u - v * 0.64, y - v + u * 0.64)
      ctx.lineTo(x + v * 0.45, y - u * 0.45)
      ctx.fillStyle = p.tint
      ctx.fill()
    } else if (p.star) glint(ctx, x, y, 12 * (1 - t), p.tint)
    else disc(ctx, x, y, 4.2 * (1 - t), p.tint)
  }
}

function drawRescue(ctx, p, t) {
  if (t < 0) {
    ctx.globalAlpha = 1
    drawOrb(ctx, p.x, p.y, p.value)
    return
  }
  if (t >= 1) return
  // 顶行海星先跃到场内，再随气泡升起。
  const x = p.x + (SX - p.x) * t * 0.25 + Math.sin(7 * t) * 9
  const y = p.y + (p.y < 80 ? 60 : -35) * Math.sin(t * Math.PI) - 138 * t * t
  const radius = R * (1 + 0.58 * Math.sin(Math.PI * t))
  ctx.globalAlpha = clamp((1 - t) * 3)
  halo(ctx, x, y, radius * 2, gold)
  drawOrb(ctx, x, y, 7, radius)
  for (let i = 0; i < 5; i++) {
    const a = 1.257 * i + t * 3
    glint(ctx, x + Math.sin(a) * (radius + 9), y + Math.cos(a) * (radius + 9), 9, i % 2 ? white : gold)
  }
}

function drawSplash(ctx, { splash, result, value }, elapsed) {
  if (elapsed < 0 || elapsed >= SPLASH_MS || !splash) return
  const { origin, count, heavy, combo, bursts, bits, drops, rescued } = splash
  const { x, y } = origin
  ctx.save()
  const t = elapsed / (heavy ? 420 : count ? 290 : 150)
  if (t < 1) {
    const tint = heavy || combo >= 2 ? gold : colors[value][0]
    const radius = R + easeOut(t) * (result.bomb ? 118 : heavy ? 97 : count ? 42 + combo * 5 : 17)
    ctx.globalAlpha = (1 - t) ** 2
    halo(ctx, x, y, heavy ? 102 : 49, tint)
    ctx.globalAlpha = 1 - t
    disc(ctx, x, y, radius, null, tint, (heavy ? 7 : 3) * (1 - t))
    if (heavy) {
      disc(ctx, x, y, radius * 0.79, null, white, 2 * (1 - t))
      for (let i = 0; i < 14; i++) {
        const a = (i * Math.PI) / 7
        const d = radius * (i % 2 ? 0.82 : 1.04)
        glint(ctx, x + Math.cos(a) * d, y + Math.sin(a) * d, 15 * (1 - t), i % 2 ? gold : white)
      }
    }
  }
  for (const p of bursts) {
    if (p.value === 7) continue
    const f = (elapsed - p.delay) / 228
    if (f >= 1) continue
    ctx.globalAlpha = 1 - clamp(f)
    if (f < 0.31) drawOrb(ctx, p.x, p.y, p.value, R * (1 + Math.max(0, f) * 0.82))
    if (f < 0) continue
    disc(ctx, p.x, p.y, R + easeOut(f) * 13, null, colors[p.value % 10][0], 3.7 * (1 - f))
    if (f > 0.24) glint(ctx, p.x, p.y, 26 * (1 - f), white)
  }
  for (const p of drops) {
    const f = clamp((elapsed - p.delay) / 590)
    if (f >= 1) continue
    const dy = p.y - p.dy * f + 504 * f * f
    if (dy > WARN_Y + R) continue
    ctx.globalAlpha = (1 - f * f) * clamp((WARN_Y + R - dy) / 72)
    ctx.save()
    ctx.translate(p.x + p.dx * f, dy)
    ctx.rotate(p.dx * 0.05 * f)
    drawOrb(ctx, 0, 0, p.value, R * (1 - 0.33 * f))
    ctx.restore()
  }
  drawFragments(ctx, bits, elapsed)
  for (const p of rescued) drawRescue(ctx, p, (elapsed - p.delay) / 675)
  ctx.restore()
}

export function shotAnimation(before, result, reduced) {
  const { path, action } = result
  const angle = action?.angle ?? Math.atan2(path[1].x - SX, SY - path[1].y)
  let length = 0
  const jets = []
  for (let i = 1; i < path.length; i++) {
    const p = path[i]
    length += distance(path[i - 1], p)
    // 末两点分别是碰撞点和吸附格心，不属于反弹点。
    if (i < path.length - 2) jets.push({ x: p.x < SX ? 2 : W - 2, y: p.y, angle: p.x < SX ? Math.PI / 2 : -Math.PI / 2, travel: length })
  }
  const duration = reduced ? 50 : Math.max(108, Math.min(422, length / 1.82))
  jets.push({ x: SX + 47 * Math.sin(angle), y: SY - 47 * Math.cos(angle), angle, travel: 28 })
  return {
    before,
    result,
    path,
    length,
    angle,
    value: result.bomb ? BOMB : result.color || (result.swap ? before.next : before.current),
    started: performance.now(),
    duration,
    reduced,
    impacted: false,
    jets: reduced ? [] : jets.map((j) => ({ ...j, at: (duration * j.travel) / length })),
    splash: reduced ? null : buildSplash(result),
  }
}

function drawEffects(ctx, animation, now) {
  if (!animation || animation.reduced) return
  const elapsed = now - animation.started
  const impact = elapsed - animation.duration
  if (impact >= SPLASH_MS) return
  if (impact < 200) {
    const tint = animation.result.bomb ? gold : colors[animation.value][0]
    for (const jet of animation.jets) drawJet(ctx, jet, (elapsed - jet.at) / 200, tint)
  }
  drawSplash(ctx, animation, impact)
}

export function paintBoard(ctx, { state, angle, bomb, swap, active, trails = [] }, animation, now) {
  ctx.clearRect(0, 0, W, H)
  const elapsed = animation ? now - animation.started : 0
  const impact = animation ? elapsed - animation.duration : 0
  const flying = animation && impact < 0
  const board = flying ? animation.before : state
  drawLine(ctx, board)
  const shift = animation?.result.pushed && !animation.reduced && !flying ? Math.sqrt(3) * R * (1 - clamp(impact / 180)) ** 2 : 0
  // 仅震动落点周围的已落位球，发射器、准星和界面始终固定。
  const splash = animation?.splash
  const kick = splash?.heavy && impact >= 0 && impact < 108 ? 3.6 * Math.sin(impact * 0.156) * (1 - impact / 108) : 0
  board.grid.forEach((row, r) =>
    row.forEach((value, c) => {
      if (!value) return
      const p = center(board, r, c)
      const nudge = kick ? kick * clamp(1 - distance(p, splash.origin) / 170) : 0
      drawOrb(ctx, p.x + nudge, p.y - shift + nudge * 0.58, value)
    }),
  )
  // 前一发只续播已结算的余波，留在瞄准线与下一发的弹道之后。
  for (const trail of trails) {
    if (trail === animation || trail.reduced || animation?.reduced) continue
    drawSplash(ctx, trail, now - trail.started - trail.duration)
  }
  drawEffects(ctx, animation, now)
  const value = bomb ? BOMB : swap ? state.next : state.current
  if (!flying && active) drawGuide(ctx, state, angle, value)
  drawLauncher(
    ctx,
    SX,
    SY,
    flying ? animation.angle : angle,
    flying ? (animation.reduced ? animation.value : 0) : value,
    flying && !animation.reduced ? 11 * Math.sin(clamp(elapsed / 110) * Math.PI) * (1 - clamp(elapsed / 152)) : 0,
  )
  if (flying && !animation.reduced) drawFlight(ctx, animation, elapsed)
}
