import { defaultHeight, roomDesign, wallOpenings, floorColors } from '../roomDesign.js'

// 图纸为屏幕坐标，局部渲染采用 X 向右、Y 向下、Z 向上的米制坐标，导出时转为 glTF Y 向上。
function outline(r) {
  try {
    const p = r.poly ?? (typeof r.geometry === 'string' ? JSON.parse(r.geometry) : r.geometry)
    if (Array.isArray(p) && p.length >= 3 && p.every((q) => Number.isFinite(q.x) && Number.isFinite(q.y))) return p
  } catch {
    /* 历史残缺图形留在二维修正 */
  }
  return []
}
export function sceneSnapshot(layout, hidden = []) {
  const scale = +layout.scale > 0 && Number.isFinite(+layout.scale) ? +layout.scale : 100
  const exclude = new Set(hidden.map(String))
  const rooms = [],
    fs = [],
    roomIndex = new Map()
  let origin
  const toWorld = ([x, y]) => [(x - origin.x) / scale, (y - origin.y) / scale]
  let edges = 0
  for (const source of layout.rooms ?? []) {
    const id = String(source.id),
      points = outline(source)
    if (!points.length || exclude.has(id)) continue
    edges += points.length
    if (rooms.length >= 254 || edges > 4096) throw new RangeError('SCENE_COMPLEX')
    origin ??= points[0]
    const design = roomDesign(source)
    const r = {
      id,
      p: points.map((o) => toWorld([o.x, o.y])),
      n: source.name || '',
      zone: rooms.length + 1,
      c: design.floor,
      color: floorColors[design.floor],
      h: design.height ?? defaultHeight,
      openings: wallOpenings(design, points, scale).map((o) => ({ ...o, p: toWorld(o.p), q: toWorld(o.q) })),
    }
    const xs = r.p.map((a) => a[0]),
      ys = r.p.map((a) => a[1])
    r.b = [Math.min(...xs), Math.min(...ys), Math.max(...xs), Math.max(...ys)]
    roomIndex.set(id, r)
    rooms.push(r)
  }
  for (const o of layout.furnitures ?? []) {
    const room = roomIndex.get(String(o.roomId))
    if (!room || ![o.x, o.y, o.w, o.h].every((n) => n != null && n !== '' && Number.isFinite(+n)) || !(o.w > 0 && o.h > 0)) continue
    const [x, y] = toWorld([+o.x + o.w / 2, +o.y + o.h / 2]),
      d = [90, 180, 270].includes(+o.rotation) ? +o.rotation : 0
    fs.push({ id: String(o.id), number: fs.length + 1, r: room.id, k: o.type || '其他', x, y, d, w: o.w / scale, h: o.h / scale })
  }
  return { floor: layout.floor, rooms, fs, origin: origin ? { x: origin.x, y: origin.y } : null, scale }
}

export function sceneLocation(home, point) {
  if (!point || !home.origin || ![point.x, point.y].every(Number.isFinite)) return null
  const f = home.fs.find((o) => o.id === String(point.furnitureId ?? point.furniture?.id))
  const room = home.rooms.find((o) => o.id === (f?.r ?? String(point.roomId ?? point.room?.id)))
  if (!room) return null
  return {
    number: f?.number ?? 0,
    zone: room.zone,
    precise: point.level === 'point',
    xyz: [(point.x - home.origin.x) / home.scale, (point.y - home.origin.y) / home.scale, f ? Math.min(f.top ?? 0.8, 1.58) + 0.03 : 0.06],
  }
}

export function devicePosition(room, device) {
  const [x, y, X, Y] = room.b
  return [x + (X - x) * device.x, y + (Y - y) * device.y, Math.max(0.15, Math.min(device.height ?? 2.38, room.h))]
}

function lightColor(attrs) {
  if (Array.isArray(attrs?.rgb_color) && attrs.rgb_color.length === 3) return attrs.rgb_color.map((v) => Math.max(0, Math.min(1, v / 255)))
  const k = attrs?.color_temp_kelvin
  if (k >= 1000) {
    const t = Math.min(1, Math.max(0, (k - 2000) / 4500))
    return [1, 0.54 + 0.45 * t, 0.19 + 0.81 * t]
  }
  return [1, 0.68, 0.321]
}

// 每个房间保留四个独立光源。更多灯按距离合并入最近的一盏，避免重叠光晕过曝。
export function lightProfile(home, devices, day) {
  const data = new Float32Array(12 * 4 * (home.rooms.length + 1))
  const set = (zone, key, values) => data.set(values, zone * 48 + key * 4)
  for (const room of home.rooms) {
    const active = devices.filter((d) => String(d.roomId) === room.id && d.available === true)
    const cover = active.find((d) => d.domain === 'cover')
    const amount = cover?.attributes?.current_position
    const open = Number.isFinite(amount)
      ? Math.min(1, Math.max(0, amount / 100))
      : cover?.state === 'closed'
        ? 0
        : cover?.state === 'open'
          ? 1
          : null
    const screen = active.find((d) => d.domain === 'media_player' && ['on', 'playing', 'paused', 'idle'].includes(d.state))
    const target = screen ? devicePosition(room, screen) : [0, 0]
    const win = room.openings.find((o) => o.type === 'window')
    if (win) set(room.zone, 0, [(win.p[0] + win.q[0]) / 2, (win.p[1] + win.q[1]) / 2, (win.q[0] - win.p[0]) / 2, (win.q[1] - win.p[1]) / 2])
    set(room.zone, 1, [open ?? 1, screen ? 1 : 0, target[0], target[1]])
    const sources = []
    for (const device of active.filter((d) => d.domain === 'light' && d.state === 'on')) {
      let p = devicePosition(room, device),
        strength = Math.min(1, Math.max(0, (device.attributes?.brightness ?? 255) / 255)),
        color = lightColor(device.attributes)
      if (sources.length < 4) sources.push({ p, strength, color })
      else {
        const dist = (s) => Math.hypot(s.p[0] - p[0], s.p[1] - p[1])
        const near = sources.reduce((a, b) => (dist(a) < dist(b) ? a : b))
        const ratio = strength / (near.strength + strength || 1)
        near.p = p.map((v, i) => near.p[i] * (1 - ratio) + v * ratio)
        near.color = color.map((v, i) => near.color[i] * (1 - ratio) + v * ratio)
        near.strength = Math.min(1.6, near.strength + strength)
      }
    }
    sources.forEach((s, i) => {
      set(room.zone, 2 + i * 2, [...s.p, s.strength])
      set(room.zone, 3 + i * 2, [...s.color, 1])
    })
    set(room.zone, 10, [sources.length, open == null ? 0 : 1, day ? 1 : 0, 0])
  }
  return data
}
