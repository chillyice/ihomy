import { polysOverlap } from './floorPlanCanvasUtil'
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
export function translationPreview(svg, rooms, moving) {
  const layers = Array.from(svg.querySelectorAll('g[data-room-layer]')).filter((node) => node.dataset.roomLayer === String(moving.id))
  const guide = svg.querySelector('[data-move-guide]')
  const shape = layers[0]?.querySelector('.fp-room')
  const original = copyOutline(moving.poly)
  const simple = rectangle(original)
  const neighbors = rooms
    .filter((r) => r.id !== moving.id && r.poly.length >= 3)
    .map((r) => ({
      minX: r.minX,
      minY: r.minY,
      maxX: r.maxX,
      maxY: r.maxY,
      poly: copyOutline(r.poly),
      simple: rectangle(r.poly),
    }))
  const vertices = neighbors.flatMap((r) => r.poly)
  const { minX, minY, maxX, maxY } = moving
  let offset = { x: 0, y: 0 },
    visible = false,
    over = false
  function update(rawX, rawY, radius) {
    let x = rawX,
      y = rawY,
      link = null,
      best = radius * radius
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
    if (guide) {
      if (link) for (const [key, value] of Object.entries(link)) guide.setAttribute(key, String(value))
      if (visible !== !!link) {
        visible = !!link
        guide.setAttribute('visibility', visible ? 'visible' : 'hidden')
      }
    }
    if (x === offset.x && y === offset.y) return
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
  }
  return { update, release, outline, shift: () => offset }
}
