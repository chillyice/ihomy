import { segOverlap } from '@/utils/floorPlanGeom'
import { polysOverlap, signedArea, pts } from './floorPlanCanvasUtil'
import { copyOutline } from './planPointer'

// 房间平移不改变房间内的相对坐标。在一次手势内只移动三类 SVG 组，
// 结束后再统一更新轮廓、尺寸与家具。多指接管、失焦、取消都只撤下预览。
function rectangle(poly) {
  return (
    poly.length === 4 &&
    poly.every((p, i) => {
      const q = poly[(i + 1) % poly.length]
      return p.x === q.x || p.y === q.y
    })
  )
}
// 只在手势开始时寻找共线且分处墙两侧的邻房。之后沿墙的切向裁短，
// 沿法线测距，以免把顺墙滑动的距离、斜墙包围盒或同侧重叠误算成缝隙。
export function sharedContacts(poly, neighbors) {
  const edges = []
  const winding = Math.sign(signedArea(poly))
  for (const other of neighbors) {
    const turn = winding * Math.sign(signedArea(other.poly))
    for (let i = 0; i < poly.length; i++) {
      const a = poly[i],
        b = poly[(i + 1) % poly.length]
      const dx = b.x - a.x,
        dy = b.y - a.y
      const length = Math.hypot(dx, dy)
      if (!length) continue
      const ux = dx / length,
        uy = dy / length
      for (let j = 0; j < other.poly.length; j++) {
        const c = other.poly[j],
          d = other.poly[(j + 1) % other.poly.length]
        if (((d.x - c.x) * ux + (d.y - c.y) * uy) * turn >= 0 || !segOverlap(a, b, c, d)) continue
        const s = (c.x - a.x) * ux + (c.y - a.y) * uy,
          t = (d.x - a.x) * ux + (d.y - a.y) * uy
        edges.push({ a, ux, uy, nx: -uy * winding, ny: ux * winding, length, start: Math.min(s, t), end: Math.max(s, t), name: other.name })
      }
    }
  }
  return edges
}
export function separationBands(edges, x, y) {
  const bands = []
  for (const { a, ux, uy, nx, ny, start, end, length, name } of edges) {
    const normal = x * nx + y * ny
    if (normal <= 0.001) continue
    const along = x * ux + y * uy
    const lo = Math.max(start, along),
      hi = Math.min(end, along + length)
    if (hi - lo <= 0.001) continue
    const u = a.x + lo * ux,
      v = a.y + lo * uy,
      i = a.x + hi * ux,
      j = a.y + hi * uy
    const dx = nx * normal,
      dy = ny * normal
    bands.push({ name, width: normal, path: `M${u} ${v}L${i} ${j}l${dx} ${dy}L${u + dx} ${v + dy}Z` })
  }
  return bands
}
export function translationPreview(svg, rooms, moving, announce = null) {
  const layers = Array.from(svg.querySelectorAll('g[data-room-layer]')).filter((node) => node.dataset.roomLayer === String(moving.id))
  const guide = svg.querySelector('[data-move-guide]')
  const trace = svg.querySelector('[data-move-trace]')
  const fill = svg.querySelector('[data-move-gaps]')
  const shape = layers[0]?.querySelector('.fp-room')
  const original = copyOutline(moving.poly)
  const simple = rectangle(original)
  const neighbors = rooms
    .filter((r) => r.id !== moving.id && r.poly.length >= 3)
    .map((r) => ({
      name: r.name,
      minX: r.minX,
      minY: r.minY,
      maxX: r.maxX,
      maxY: r.maxY,
      poly: copyOutline(r.poly),
      simple: rectangle(r.poly),
    }))
  const contacts = sharedContacts(original, neighbors)
  trace?.setAttribute('points', pts(original))
  const vertices = neighbors.flatMap((r) => r.poly)
  const { minX, minY, maxX, maxY } = moving
  let offset = { x: 0, y: 0 },
    visible = false,
    over = false,
    held = null
  function update(rawX, rawY, radius) {
    let x = rawX,
      y = rawY,
      link = null,
      best = radius * radius
    if (held && radius > 0 && Math.hypot(rawX - held.x, rawY - held.y) <= radius * 1.5) {
      x = held.x
      y = held.y
      link = { x1: held.x2 + rawX - x, y1: held.y2 + rawY - y, x2: held.x2, y2: held.y2 }
    } else
      for (const p of original) {
        const a = p.x + rawX,
          b = p.y + rawY
        for (const v of vertices) {
          const dx = v.x - a,
            dy = v.y - b,
            d = dx * dx + dy * dy
          if (d >= best) continue
          best = d
          x = v.x - p.x
          y = v.y - p.y
          link = { x1: a, y1: b, x2: v.x, y2: v.y }
        }
      }
    held = link ? { x, y, x2: link.x2, y2: link.y2 } : null
    if (guide) {
      if (link) for (const [key, value] of Object.entries(link)) guide.setAttribute(key, String(value))
      if (visible !== !!link) {
        visible = !!link
        guide.setAttribute('visibility', visible ? 'visible' : 'hidden')
      }
    }
    if (x === offset.x && y === offset.y) return
    const movedAway = !!(x || y)
    if (movedAway !== !!(offset.x || offset.y)) trace?.setAttribute('visibility', movedAway ? 'visible' : 'hidden')
    offset = { x, y }
    // WebView 在首次 3D 变换时会停顿，二维平移能沿用原 SVG 的坐标系。
    const matrix = `translate(${x}px,${y}px)`
    for (const g of layers) g.style.transform = matrix
    let moved
    const collides = neighbors.some(
      (r) =>
        r.maxX > minX + x &&
        r.minX < maxX + x &&
        r.maxY > minY + y &&
        r.minY < maxY + y &&
        ((simple && r.simple) || polysOverlap((moved ??= outline()), r.poly)),
    )
    const gaps = movedAway && contacts.length ? separationBands(contacts, x, y) : []
    if (fill && contacts.length) fill.setAttribute('d', gaps.map((gap) => gap.path).join(''))
    announce?.(collides, movedAway ? gaps : [])
    if (over !== collides) {
      over = collides
      shape?.classList.toggle('is-colliding', collides)
    }
  }
  function outline() {
    return original.map((p) => ({ x: p.x + offset.x, y: p.y + offset.y }))
  }
  function release() {
    for (const g of layers) g.style.transform = ''
    shape?.classList.remove('is-colliding')
    guide?.setAttribute('visibility', 'hidden')
    trace?.setAttribute('visibility', 'hidden')
    fill?.removeAttribute('d')
    announce?.(false, [])
  }
  return { update, release, outline, shift: () => offset }
}
