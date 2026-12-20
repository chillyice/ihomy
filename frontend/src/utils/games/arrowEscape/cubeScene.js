import { colorBoard, disk, limit, mix, paint, star, tint } from './drawing'

// 绘制与点选共用正交相机坐标系，转动视角时始终命中最前面的积木。
export function cubeScene(board, level) {
  const { size, pieces } = board,
    palette = colorBoard(board, level)
  const axis = [
    [1, 0, 0],
    [0, 1, 0],
    [0, 0, 1],
  ]
  const dot = (a, b) => a[0] * b[0] + a[1] * b[1] + a[2] * b[2]
  const unit = (a) => {
    const n = Math.hypot(...a)
    return a.map((v) => v / n)
  }
  const cross = (a, b) => [a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]]
  const plus = (a, b, k = 1) => a.map((v, i) => v + k * b[i])
  const pose = (front) => {
    const f = unit(front),
      r = unit(cross([0, 1, 0], f))
    return [r, cross(f, r), f]
  }
  const diagonal = Math.hypot(...size)
  // 缓存每个面的邻居，完全被遮住的面无需绘制箭头。
  const cells = new Map()
  for (const p of pieces) for (const pt of p.points) cells.set(pt.join(), p.id)
  const blocks = pieces.map((p) => {
    const center = p.points[0].map((x, i) => (x + p.points.at(-1)[i] + 1 - size[i]) / 2)
    const half = p.dir.map((x) => (x ? p.points.length / 2 : 0.5) - 0.021)
    const a = p.dir.findIndex(Boolean)
    const adjacent = axis.map((step) =>
      [-1, 1].map((s) => p.points.map((pt) => cells.get(plus(pt, step, s).join())).filter((other) => other !== p.id)),
    )
    return { id: p.id, center, dir: p.dir, half, a, adjacent, color: palette[p.id], out: diagonal + p.points.length }
  })
  const home = () => pose([5, 4.8, 7])
  let [right, up, front] = home(),
    u,
    ox,
    oy,
    hitList = [],
    turn = null
  function resize(w, h) {
    u = (h * 0.879) / diagonal
    ox = w * 0.5
    oy = h * 0.471
  }
  function project(p) {
    return [dot(p, right), -dot(p, up)]
  }
  function center(id) {
    const [x, y] = project(blocks[id].center)
    return [x * u + ox, y * u + oy]
  }
  function rotate(dx, dy) {
    turn = null
    const ax = (dx / (u * diagonal)) * 3.45,
      ay = (dy / (u * diagonal)) * 3.45
    right = unit(
      plus(
        right.map((k) => k * Math.cos(ax)),
        front,
        Math.sin(ax),
      ),
    )
    front = cross(right, up)
    up = unit(
      plus(
        up.map((k) => k * Math.cos(ay)),
        front,
        -Math.sin(ay),
      ),
    )
    front = unit(cross(right, up))
    right = cross(up, front)
  }
  // 用两个相机姿态间的较短转动路径回正或展示提示。
  function quaternion([r, v, f]) {
    const a = [r, v, f]
    let best = 0
    for (let i = 1; i < 3; i++) if (a[i][i] > a[best][best]) best = i
    const trace = r[0] + v[1] + f[2],
      q = [0, 0, 0, 0]
    if (trace > 0) {
      const k = Math.sqrt(1 + trace) * 2
      return [(f[1] - v[2]) / k, (r[2] - f[0]) / k, (v[0] - r[1]) / k, k / 4]
    }
    const i = best,
      j = (i + 1) % 3,
      k = (i + 2) % 3
    const n = 2 * Math.sqrt(1 + a[i][i] - a[j][j] - a[k][k])
    q[i] = n / 4
    q[j] = (a[i][j] + a[j][i]) / n
    q[k] = (a[i][k] + a[k][i]) / n
    q[3] = (a[k][j] - a[j][k]) / n
    return q
  }
  function orient([x, y, z, w]) {
    right = [1 - 2 * (y * y + z * z), 2 * (x * y - z * w), 2 * (x * z + y * w)]
    up = [2 * (x * y + z * w), 1 - 2 * (x * x + z * z), 2 * (y * z - x * w)]
    front = cross(right, up)
  }
  function moveTo(goal, instant) {
    const from = quaternion([right, up, front])
    let to = quaternion(goal)
    if (dot(from, to) + from[3] * to[3] < 0) to = to.map((v) => -v)
    if (instant) {
      turn = null
      ;[right, up, front] = goal
    } else turn = { from, to, start: performance.now() }
  }
  function tick(now) {
    if (!turn) return false
    const k = limit((now - turn.start) / 440),
      t = k * k * (3 - 2 * k)
    orient(unit(turn.from.map((v, i) => mix(v, turn.to[i], t))))
    if (k >= 1) turn = null
    return !!turn
  }
  function reveal(id, instant) {
    const b = blocks[id]
    // 对齐畅通的出口，让藏在深处的可移动积木也能被看到。
    const dest = b.dir.map((v, i) => v || [0.066, 0.054, 0.072][i])
    moveTo(pose(dest), instant)
  }
  function pick(px, py, alive) {
    const x = (px - ox) / u,
      y = (py - oy) / u
    const point = right.map((v, k) => x * v - y * up[k])
    let best = -Infinity,
      chosen = null
    for (const { origin, half, id } of hitList) {
      if (!alive.has(id)) continue
      const { min, max } = interval(origin, point, half, null)
      if (min <= max && max > best) {
        best = max
        chosen = id
      }
    }
    return chosen
  }
  // 将三个坐标轴的相交区间取交集，同时用于点选与判断投影遮挡。
  function interval(a, b, ha, hb) {
    let min = -Infinity,
      max = Infinity
    for (let k = 0; k < 3; k++) {
      const d = a[k] - b[k],
        r = ha[k] + (hb ? hb[k] : 0.018)
      if (Math.abs(front[k]) < 1e-8) {
        if (Math.abs(d) > r) return { min: 1, max: -1 }
        continue
      }
      const u = (d - r) / front[k],
        v = (d + r) / front[k]
      min = Math.max(min, Math.min(u, v))
      max = Math.min(max, Math.max(u, v))
      if (min > max) break
    }
    return { min, max }
  }
  function outline(origin, half, inset) {
    const verts = []
    for (let i = 0; i < 8; i++) {
      const p = origin.map((v, j) => v + ((i >> j) & 1 ? 1 : -1) * (half[j] - inset))
      verts.push(project(p))
    }
    verts.sort((p, q) => p[0] - q[0] || p[1] - q[1])
    const chain = (pts) => {
      const s = []
      for (const p of pts) {
        while (s.length > 1) {
          const a = s.at(-2),
            b = s.at(-1)
          if ((b[0] - a[0]) * (p[1] - a[1]) - (b[1] - a[1]) * (p[0] - a[0]) > 1e-8) break
          s.pop()
        }
        s.push(p)
      }
      s.pop()
      return s
    }
    return chain(verts).concat(chain(verts.reverse()))
  }
  function polygon(poly) {
    const p = new Path2D()
    p.moveTo(...poly[0])
    for (let j = 1; j < poly.length; j++) p.lineTo(...poly[j])
    p.closePath()
    return p
  }
  // 长条积木可能相互遮挡成环，记录逆序的遮挡关系并裁掉对应的覆盖区域。
  function depthSort(active) {
    const n = active.length,
      counts = new Uint16Array(n),
      next = Array.from({ length: n }, () => [])
    for (let i = 0; i < n; i++)
      for (let j = i + 1; j < n; j++) {
        const p = active[i],
          q = active[j]
        const { min, max } = interval(q.origin, p.origin, q.half, p.half)
        if (min > max) continue
        const a = min + max >= 0 ? i : j,
          b = a === i ? j : i
        next[a].push(b)
        counts[b]++
      }
    const order = [],
      taken = new Set()
    while (order.length < n) {
      let choice = -1
      for (let j = 0; j < n; j++)
        if (!taken.has(j) && (!counts[j] || choice < 0 || counts[j] < counts[choice])) {
          choice = j
          if (!counts[j]) break
        }
      taken.add(choice)
      order.push(active[choice])
      for (const index of next[choice]) {
        if (taken.has(index)) (active[choice].cuts ??= []).push(active[index])
        else counts[index]--
      }
    }
    return order
  }
  function face(c, b, k, base, glow, mark) {
    const towards = front[k] >= 0 ? 1 : -1
    const normal = axis[k].map((a) => a * towards),
      p = plus(b.origin, normal, b.half[k])
    const isEnd = k === b.a
    const ai = isEnd ? (k + 1) % 3 : b.a,
      bi = 3 - k - ai
    const a = isEnd ? axis[ai] : b.dir,
      perp = axis[bi]
    let [x, y] = project(p),
      [ax, ay] = project(a),
      [bx, by] = project(perp)
    const w = b.half[ai] - 0.016,
      h = b.half[bi] - 0.016
    const ny = -dot(normal, up),
      nx = dot(normal, right)
    const light = limit(-ny * 0.255 - nx * 0.132 + 0.035, -0.21, 0.32)
    const color = tint(base, light)
    c.save()
    c.transform(ax, ay, bx, by, x, y)
    const panel = new Path2D()
    panel.roundRect(-w, -h, 2 * w, 2 * h, 0.096)
    c.lineJoin = 'round'
    c.lineCap = 'round'
    const dir = ay + 0.31 * ax,
      side = by + 0.31 * bx
    const gx = w * dir,
      gy = h * side
    c.fillStyle = paint(c, -gx, -gy, gx, gy, [tint(color, 0.16), color, tint(color, -0.072)])
    c.fill(panel)
    c.lineWidth = 0.027
    c.strokeStyle = glow ? '#fffbd4' : paint(c, -gx, -gy, gx, gy, [tint(color, 0.56), tint(color, 0.32), tint(color, -0.06)])
    c.stroke(panel)
    const ink = new Path2D()
    if (isEnd) {
      ink.arc(0, 0, 0.202, 0, 2 * Math.PI)
      if (towards === b.dir[k]) {
        ink.moveTo(0.037, 0)
        ink.arc(0, 0, 0.037, 0, 2 * Math.PI)
      } else {
        ink.moveTo(-0.059, -0.059)
        ink.lineTo(0.059, 0.059)
        ink.moveTo(-0.059, 0.059)
        ink.lineTo(0.059, -0.059)
      }
    } else {
      const len = Math.min(0.59, w * 0.61)
      ink.moveTo(-len, 0)
      ink.lineTo(len - 0.026, 0)
      ink.moveTo(len - 0.213, -0.218)
      ink.lineTo(len, 0.0)
      ink.lineTo(len - 0.213, 0.218)
    }
    const thick = isEnd ? 0.068 : 0.136
    c.lineWidth = thick + 0.038
    c.strokeStyle = tint(color, -0.205)
    c.stroke(ink)
    c.translate(-0.014 * dir, -0.018 * side)
    c.lineWidth = thick
    c.strokeStyle = glow ? '#fffbee' : '#fff'
    c.stroke(ink)
    if (mark) {
      disk(c, 0, 0, 0.236, 'white')
      disk(c, 0, 0, 0.195, '#f14345')
      c.beginPath()
      c.moveTo(-0.078, -0.078)
      c.lineTo(0.078, 0.078)
      c.moveTo(0.078, -0.078)
      c.lineTo(-0.078, 0.078)
      c.lineWidth = 0.06
      c.strokeStyle = 'white'
      c.stroke()
    }
    c.restore()
  }
  function render(c, v) {
    const active = []
    for (const b of blocks) {
      const anim = v.motion.get(b.id)
      if (!v.alive.has(b.id) && !anim) continue
      const len = anim ? (anim.kind === 'fly' ? b.out : anim.distance - 0.958) * anim.progress : 0
      active.push({ ...b, origin: plus(b.center, b.dir, len), anim })
    }
    hitList = active
    c.save()
    c.translate(ox, oy)
    c.scale(u, u)
    if (active.length) {
      c.save()
      c.translate(0, diagonal * 0.403)
      c.scale(1, 0.125)
      const r = diagonal * (0.155 + 0.215 * Math.sqrt(active.length / blocks.length))
      const g = c.createRadialGradient(0, 0, 0, 0, 0, r)
      g.addColorStop(0, '#2c78b439')
      g.addColorStop(1, '#5897c100')
      disk(c, 0, 0, r, g)
      c.restore()
    }
    const faces = [0, 1, 2].filter((k) => Math.abs(front[k]) > 0.005).sort((a, b) => Math.abs(front[a]) - Math.abs(front[b]))
    for (const b of depthSort(active)) {
      const { id, origin, half, anim } = b
      const shape = polygon(outline(origin, half, 0.106))
      const focus = v.focus === id,
        glow = v.hint === id || focus
      let base = b.color
      if (v.hover === id || focus) base = tint(base, 0.2)
      if (v.hint !== null && !glow) base = tint(base, 0.53)
      if (glow) base = tint(base, 0.135 * v.pulse)
      const flash = v.flashes.get(id) || 0
      if (flash) base = tint(base, -0.34 * flash)
      if (anim?.kind === 'hit') base = '#ff5151'
      c.save()
      c.lineJoin = 'round'
      c.lineCap = 'round'
      c.globalAlpha = anim?.alpha ?? 1
      if (b.cuts)
        for (const bar of b.cuts) {
          const cut = polygon(outline(bar.origin, bar.half, 0.017))
          cut.rect(-30, -30, 60, 60)
          c.clip(cut, 'evenodd')
        }
      if (glow || flash || id === v.hover) {
        c.lineWidth = glow ? 0.37 + 0.07 * v.pulse : 0.3
        c.strokeStyle = flash ? '#ff3e37' : glow ? '#ffad0a' : '#94deff'
        c.stroke(shape)
      }
      c.lineWidth = 0.234
      c.strokeStyle = glow ? '#fffac9' : tint(base, -0.24)
      c.stroke(shape)
      c.lineWidth = 0.203
      c.fillStyle = c.strokeStyle = tint(base, -0.07)
      c.fill(shape)
      c.stroke(shape)
      for (const k of faces) {
        if (!anim && b.adjacent[k][front[k] > 0 ? 1 : 0].every((j) => v.alive.has(j) && !v.motion.has(j))) continue
        face(c, b, k, base, glow, anim?.kind === 'hit' && anim.flash > 0.25)
      }
      c.restore()
    }
    c.restore()
    if (v.hint !== null && v.alive.has(v.hint)) {
      const [x, y] = center(v.hint),
        r = u * (0.515 + v.pulse * 0.08)
      c.save()
      c.beginPath()
      c.arc(x, y, r, 0, Math.PI * 2)
      c.lineWidth = u * 0.079
      c.strokeStyle = '#fffef4'
      c.stroke()
      c.lineWidth = u * 0.043
      c.strokeStyle = '#ffae13'
      c.stroke()
      star(c, x + r * 0.81, y - r * 0.61, u * 0.146, '#ffb410')
      star(c, x - r * 0.86, y + r * 0.49, u * 0.117, '#ffcb13')
      c.restore()
    }
  }
  return { resize, center, pick, render, rotate, tick, reveal, home: (instant) => moveTo(home(), instant), extent: (id) => blocks[id].out }
}
