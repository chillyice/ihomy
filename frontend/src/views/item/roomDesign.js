// 门窗只解释用户实际标注的墙边。尺寸统一为米，绘制时才乘楼层比例。
export const finishes = ['wood', 'tile', 'walnut', 'stone', 'linen']
export const defaultHeight = 2.7
export const floorColors = { wood: '#e2bc94', tile: '#e6d9c6', walnut: '#bd906e', stone: '#cecfca', linen: '#d7d1b3' }
export function roomDesign(room) {
  let data
  try {
    data = typeof room?.design === 'string' ? JSON.parse(room.design) : room?.design
  } catch {
    data = null
  }
  return {
    floor: finishes.includes(data?.floor) ? data.floor : 'wood',
    height: Number.isFinite(data?.height) && data.height >= 1 && data.height <= 12 ? data.height : null,
    review: data?.review === true,
    openings: Array.isArray(data?.openings) ? data.openings.map((o) => ({ ...o })) : [],
  }
}

export function wallOpenings(design, points, scale) {
  const valid = []
  if (design.review || !points.length || !(scale > 0)) return valid
  for (const [index, o] of design.openings.entries()) {
    if (
      !Number.isInteger(o.edge) ||
      !points[o.edge] ||
      !['door', 'window', 'open'].includes(o.type) ||
      ![o.width, o.offset, o.sill, o.height].every(Number.isFinite) ||
      o.width < 0.1 ||
      o.height < 0.1 ||
      o.width > 50 ||
      o.offset < 0 ||
      o.offset > 1000 ||
      o.sill < 0 ||
      o.sill > 10 ||
      o.sill + o.height > (design.height ?? defaultHeight) + 1e-6 ||
      (o.type !== 'window' && o.sill !== 0) ||
      ![1, -1].includes(o.swing)
    )
      continue
    const a = points[o.edge],
      b = points[(o.edge + 1) % points.length],
      x = b.x - a.x,
      y = b.y - a.y,
      len = Math.hypot(x, y)
    if (
      o.offset + o.width > len / scale + 1e-6 ||
      len <= 0 ||
      valid.some((v) => v.edge === o.edge && v.offset < o.offset + o.width - 1e-6 && o.offset < v.offset + v.width - 1e-6)
    )
      continue
    const at = (distance) => [a.x + (x * distance * scale) / len, a.y + (y * distance * scale) / len]
    valid.push({ ...o, index, p: at(o.offset), q: at(o.offset + o.width), angle: (Math.atan2(y, x) * 180) / Math.PI })
  }
  return valid
}
export function localRatio(poly, p) {
  if (!poly?.length || !p) return null
  const xs = poly.map((v) => v.x),
    ys = poly.map((v) => v.y),
    x = Math.min(...xs),
    y = Math.min(...ys)
  const u = (p.x - x) / (Math.max(...xs) - x),
    v = (p.y - y) / (Math.max(...ys) - y)
  return u >= 0 && u <= 1 && v >= 0 && v <= 1 ? { x: u, y: v } : null
}
