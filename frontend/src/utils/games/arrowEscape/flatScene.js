import { direction } from './board'
import { colorBoard, disk, limit, mix, paint, star, tint } from './drawing'

export function flatScene(board, level) {
  const { cols, rows, pieces } = board,
    palette = colorBoard(board, level)
  let u, ox, oy, w, h
  const lines = pieces.map((p) => {
    const ps = p.points,
      [x, y] = ps.at(-1)
    const [dx, dy] = direction(p),
      steps = ps.length - 1
    const distance = dx > 0 ? cols - x : dx < 0 ? x + 1 : dy > 0 ? rows - y : y + 1
    const path = ps.filter((_, i) => !i || i === steps || (ps[i - 1][0] !== ps[i + 1][0] && ps[i - 1][1] !== ps[i + 1][1]))
    return { path, x, y, dx, dy, out: distance + steps + 0.5, steps, color: palette[p.id], angle: Math.atan2(dy, dx) }
  })
  function resize(width, height) {
    w = width
    h = height
    u = Math.min(w / (cols + 0.86), h / (rows + 0.62))
    ox = (w - (cols - 1) * u) * 0.5
    oy = (h - (rows - 1) * u) * 0.5
  }
  function center(id) {
    const { x, y } = lines[id]
    return [ox + x * u, oy + y * u]
  }
  function pick(px, py, alive) {
    const x = (px - ox) / u,
      y = (py - oy) / u
    let closest = null,
      best = 0.485 * 0.485
    for (const id of alive) {
      const ps = lines[id].path
      for (let i = 1; i < ps.length; i++) {
        const [a, b] = ps[i - 1],
          [d, e] = ps[i]
        const ax = limit(x, Math.min(a, d), Math.max(a, d)),
          ay = limit(y, Math.min(b, e), Math.max(b, e))
        const score = (x - ax) ** 2 + (y - ay) ** 2
        if (score < best) {
          best = score
          closest = id
        }
      }
    }
    return closest
  }
  // 箭头沿最后一段向前滑，尾端等距缩短，尚未经过的转角保持原位。
  function geometry(line, dist) {
    const { path, x, y, dx, dy, angle } = line
    const x1 = x + dx * dist,
      y1 = y + dy * dist
    const pts = path.slice(0, -1)
    pts.push([x1 - dx * 0.09, y1 - dy * 0.09])
    while (pts.length > 1 && dist > 0) {
      const [a, b] = pts[0],
        [f, g] = pts[1],
        len = Math.abs(f - a) + Math.abs(g - b)
      if (dist >= len) {
        dist -= len
        pts.shift()
      } else {
        pts[0] = [mix(a, f, dist / len), mix(b, g, dist / len)]
        break
      }
    }
    const [tx, ty] = pts[0]
    const shaft = new Path2D()
    shaft.moveTo(tx, ty)
    for (let i = 1; i < pts.length - 1; i++) {
      const [a, b] = pts[i],
        [e, f] = pts[i + 1],
        [m, n] = pts[i - 1]
      shaft.arcTo(a, b, e, f, Math.min(0.33, Math.hypot(m - a, n - b) * 0.5))
    }
    shaft.lineTo(...pts.at(-1))
    const head = new Path2D()
    const pt = (a, b) => [x1 + a * dx - b * dy, y1 + a * dy + b * dx]
    head.moveTo(...pt(0.317, -0.069))
    head.quadraticCurveTo(...pt(0.423, 0), ...pt(0.317, 0.069))
    head.lineTo(...pt(-0.145, 0.336))
    head.quadraticCurveTo(...pt(-0.28, 0.406), ...pt(-0.264, 0.25))
    head.lineTo(...pt(-0.217, 0))
    head.lineTo(...pt(-0.264, -0.25))
    head.quadraticCurveTo(...pt(-0.28, -0.406), ...pt(-0.145, -0.336))
    head.closePath()
    return { tx, ty, x: x1, y: y1, shaft, head, angle }
  }
  const staticShapes = lines.map((l) => geometry(l, 0))
  function drawLine(c, line, g, v, id) {
    const { tx, ty, x, y, shaft, head } = g
    const anim = v.motion.get(id)
    const hint = v.hint === id,
      focus = v.focus === id,
      hover = v.hover === id
    const pulse = v.pulse
    let color = line.color
    const bumped = v.flashes.get(id) || 0
    if (bumped) color = tint(color, -bumped * 0.32)
    if (hover || focus) color = tint(color, 0.105)
    if (anim?.kind === 'hit') color = '#ff4a42'
    c.save()
    c.lineJoin = 'round'
    c.lineCap = 'round'
    c.globalAlpha = anim?.alpha ?? 1
    if (v.hint !== null && !hint) c.globalAlpha *= 0.43
    const width = hover || focus ? 0.324 : 0.294
    function layer(dy, r, style, border = 0) {
      c.save()
      c.translate(0, dy)
      c.strokeStyle = c.fillStyle = style
      c.lineWidth = r
      c.stroke(shaft)
      if (border) {
        c.lineWidth = border
        c.stroke(head)
      }
      c.fill(head)
      c.restore()
    }
    if (focus || hint || bumped) {
      const aura = bumped ? '#ff8b67' : focus ? '#307cf9' : '#ffb300'
      c.save()
      c.globalAlpha *= bumped ? 0.45 * bumped : 0.3 + pulse * 0.26
      layer(0.018, width + 0.275, aura, 0.275)
      c.restore()
      layer(0.015, width + 0.105, '#ffffff', 0.106)
    }
    if (hint) {
      c.save()
      c.setLineDash([0.12, 0.16])
      c.lineWidth = 0.066
      c.strokeStyle = '#ffae18'
      c.beginPath()
      c.moveTo(x + line.dx * 0.5, y + line.dy * 0.5)
      c.lineTo(x + line.dx * cols, y + line.dy * rows)
      c.stroke()
      c.restore()
    }
    layer(0.085, width + 0.011, '#226b9b1c', 0.018)
    layer(0.043, width, tint(color, -0.175))
    const shine = paint(c, 0, Math.min(ty, y) - 0.42, 0, Math.max(ty, y) + 0.42, [tint(color, 0.105), color, tint(color, -0.015)])
    layer(-0.009, width, shine)
    c.save()
    c.translate(0, -0.093)
    c.strokeStyle = '#ffffff33'
    c.lineWidth = 0.045
    c.stroke(shaft)
    c.restore()
    disk(c, tx - 0.032, ty - 0.066, 0.041, '#ffffff59')
    c.save()
    c.translate(x, y)
    c.rotate(line.angle)
    c.strokeStyle = '#ffffff73'
    c.lineWidth = 0.047
    c.beginPath()
    c.moveTo(-0.166, -0.247)
    c.lineTo(0.031, -0.136)
    c.stroke()
    c.restore()
    if (hint) {
      star(c, x - 0.39, y - 0.4, 0.17 + 0.06 * pulse, '#ffa400')
      star(c, x + 0.41, y - 0.34, 0.115, '#ffb700')
      c.beginPath()
      c.arc(x, y, 0.51 + pulse * 0.16, 0, Math.PI * 2)
      c.strokeStyle = '#ffad00'
      c.lineWidth = 0.065
      c.stroke()
    }
    if (anim?.kind === 'hit' && anim.flash > 0) {
      const px = x + line.dx * 0.405,
        py = y + line.dy * 0.405
      c.globalAlpha = anim.flash
      disk(c, px, py, 0.245, 'white')
      disk(c, px, py, 0.2, '#fb5146')
      c.strokeStyle = 'white'
      c.lineWidth = 0.069
      c.beginPath()
      c.moveTo(px - 0.078, py - 0.078)
      c.lineTo(px + 0.078, py + 0.078)
      c.moveTo(px + 0.078, py - 0.078)
      c.lineTo(px - 0.078, py + 0.078)
      c.stroke()
    }
    c.restore()
  }
  function render(c, v) {
    c.save()
    c.translate(ox, oy)
    c.scale(u, u)
    c.beginPath()
    for (let i = 0; i < cols; i++)
      for (let j = 0; j < rows; j++) {
        const r = Math.max(0.06, 1.3 / u)
        c.moveTo(i + r, j)
        c.arc(i, j, r, 0, Math.PI * 2)
      }
    c.fillStyle = '#cee1f3'
    c.fill()
    const ids = pieces.map((p) => p.id).filter((i) => v.alive.has(i) || v.motion.has(i))
    const priority = (id) => (v.motion.has(id) ? 3 : id === v.hint ? 2 : id === v.hover ? 1 : 0)
    ids.sort((a, b) => priority(a) - priority(b))
    for (const id of ids) {
      const line = lines[id],
        anim = v.motion.get(id)
      let shape = staticShapes[id]
      if (anim) {
        const dist = anim.kind === 'fly' ? line.out : anim.distance - 0.714
        shape = geometry(line, dist * anim.progress)
      }
      drawLine(c, line, shape, v, id)
    }
    c.restore()
  }
  return { resize, center, pick, render, extent: (id) => lines[id].out }
}
