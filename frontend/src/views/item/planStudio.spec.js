import { describe, expect, it, vi, afterEach } from 'vitest'
import { ref, effectScope, nextTick } from 'vue'
import {
  editPreview,
  areaM,
  rectangleFrame,
  resizeRectangle,
  resizeOutline,
  strandedFurniture,
  nearbyWalls,
  rotatePlacement,
  furnitureOverlaps,
} from './planEdit'
import { roomDesign, localRatio, wallOpenings } from './roomDesign'
import { fullPage, cropPixels, stretchCrop, turnCrop, zoomCrop } from './planCrop'
import { usePlanPreferences } from './usePlanPreferences'
import { artTransform, knownType } from './furnitureArt'
import { lightProfile, sceneLocation, sceneSnapshot, devicePosition } from './scene/snapshot'
import { buildModel } from './scene/geometry'
import { rotatedView } from './scene/renderer'
import { makeGLB } from './scene/exportModel'
import { reached } from './usePlanDevices'
import { junctionOptions } from './planJunction'
import { sharedContacts, separationBands } from './planTranslation'
import { updatedLayoutObjects } from './planEdit'
import { overlappingObjects } from './planPick'
import { destinations } from './itemDraft'
import { roomCaption, wallLabels } from './planLabels'
import { roomFromPoly } from './floorPlanCanvasUtil'
import { pickDefaultFloor, isFloorNumber } from '@/utils/floorPlanGeom'

vi.mock('@/api', () => ({ iotApi: {} }))

const rect = (x, y, w, h) => [
  { x, y },
  { x: x + w, y },
  { x: x + w, y: y + h },
  { x, y: y + h },
]
const room = (id, x, y, w, h) => ({ id, poly: rect(x, y, w, h), name: '私密房间' + id })
const study = room('9007199254740993', 540, 340, 400, 350)
const living = room('9007199254740992', 0, 340, 540, 350)
const bedroom = room('B', 540, 0, 400, 340)
const rooms = [bedroom, living, study]
const cabinet = { id: '9007199254741001', roomId: living.id, x: 441, y: 364, w: 70, h: 40, rotation: 90, type: '柜子', name: '私密物品' }
const opening = { edge: 0, type: 'window', offset: 0.2, width: 1.2, height: 1.5, sill: 0.95, swing: 1 }
const design = { height: 2.7, floor: 'stone', openings: [opening] }
const layout = { floor: 0, scale: 100, rooms, furnitures: [cabinet] }
const side = {
  id: 'device',
  domain: 'light',
  x: 0.3,
  y: 0.4,
  height: 2.3,
  state: 'on',
  available: true,
  roomId: living.id,
  attributes: { brightness: 128 },
}
const floorRoom = (id, x, y, w, h) => ({ id, geometry: JSON.stringify(rect(x, y, w, h)) })

describe('D08/D17 · 移房时只量原共墙的法线间隔', () => {
  it('沿墙滑动、已越过墙角、同侧叠放和向内重叠不产生虚构的缝隙', () => {
    const source = room(1, 0, 0, 400, 300)
    const right = room(2, 400, 0, 300, 300)
    const links = sharedContacts(source.poly, [right, room(3, 0, 0, 400, 300)])
    expect(links).toHaveLength(1)
    for (const [x, y] of [
      [0, 60],
      [-30, 300],
      [20, 0],
      [0, 0],
    ])
      expect(separationBands(links, x, y)).toEqual([])
    expect(separationBands(links, -25, 0)[0]).toMatchObject({ name: right.name, width: 25 })
    expect(separationBands(links, -25, 70)[0].path).toContain('M400 70L400 300')
  })
  it('反向轮廓、分段共墙、斜墙及三房交汇均只测当前投影', () => {
    const source = room(1, 0, 0, 400, 300)
    const top = room(2, 400, 0, 300, 180)
    top.poly.reverse()
    const bottom = room(3, 400, 180, 300, 120)
    const links = sharedContacts(source.poly.reverse(), [top, bottom])
    expect(separationBands(links, -25, 0).map((g) => g.width)).toEqual([25, 25])
    expect(separationBands(links, -25, 200)).toHaveLength(1)
    const a = { x: 0, y: 0 },
      b = { x: 60, y: 80 }
    const edge = sharedContacts([a, b, { x: -80, y: 60 }], [{ name: '斜边', poly: [b, a, { x: 80, y: -60 }] }])
    expect(separationBands(edge, -5, 10)[0].width).toBeCloseTo(10)
    expect(separationBands(edge, 6, 8)).toEqual([])
  })
})
describe('D16/D17 · 固定外墙与相邻房的法线位移', () => {
  it('小数起点的模板选中后无修改，改宽度不会舍入其他墙的位置', () => {
    const r = room(1, 288.2353219734486, 193.96553426436913, 400, 300)
    const frame = rectangleFrame(r, [r], 100)
    const after = resizeRectangle(frame, 4, 3, 100)
    expect(after).toEqual(r.poly)
    expect(editPreview([r], r, after, false, false, true).changed).toBe(false)
    const wider = resizeRectangle(frame, 4.2, 3, 100)
    expect(wider.map((p) => p.y)).toEqual(r.poly.map((p) => p.y))
    expect(wider[0]).toEqual(r.poly[0])
    expect(resizeOutline(r.poly, 0, 4.2, 100, 'start')[3]).toEqual(r.poly[3])
  })
  it('半墙和三间交界要显式选择，预览两种方案后只移动实际重叠段', () => {
    const left = room(1, 0, 0, 400, 300),
      upper = room(2, 400, 0, 350, 120),
      lower = room(3, 400, 120, 350, 180)
    const group = [left, upper, lower],
      before = JSON.stringify(group)
    const result = junctionOptions(group, left, rect(0, 0, 420, 300), true, [{ id: 7, roomId: 2, x: 402, y: 40, w: 100, h: 60 }])
    expect(result.alone.changes).toHaveLength(1)
    expect(result.alone.overlap).toHaveLength(2)
    expect(result.linked.valid).toBe(true)
    expect(result.linked.changes.map((c) => areaM(c.after, 100))).toEqual(['12.60', '3.96', '5.94'])
    expect(result.linked.blocked.map((f) => f.id)).toEqual([7])
    expect(result.linked.overlap).toEqual([])
    expect(JSON.stringify(group)).toBe(before)
  })
  it('比邻墙短时保留两段原墙，碰到既有物品或自交不能强行保存', () => {
    const small = room(8, 0, 100, 300, 120),
      long = room(9, 300, 0, 420, 500)
    const result = junctionOptions([small, long], small, rect(0, 100, 315, 120), true, [])
    const b = result.linked.changes[1]
    expect(result.linked.valid).toBe(true)
    expect(b.after).toHaveLength(8)
    expect(b.after).toContainEqual({ x: 315, y: 220 })
    expect(areaM(b.after, 100)).toBe('20.82')
    expect(result.linked.overlap).toHaveLength(0)
    expect(junctionOptions([small, long], small, rect(0, 100, 750, 120), true, []).linked.valid).toBe(false)
  })
  it('改 4.20 只牵动客厅共墙，不拉歪上排卧室，预览不改变原数据', () => {
    const before = JSON.stringify(rooms)
    const frame = rectangleFrame(study, rooms, 100)
    expect(frame).toMatchObject({ fixRight: true, width: 4, depth: 3.5 })
    const after = resizeRectangle(frame, 4.2, 3.5, 100)
    const { changes, valid } = editPreview(rooms, study, after, false, false, true)
    expect(valid).toBe(true)
    expect(changes.map((r) => r.id)).toEqual([study.id, living.id])
    expect(changes.map((r) => areaM(r.after, 100))).toEqual(['14.70', '18.20'])
    expect(changes[0].after[0]).toEqual(changes[1].after[1])
    expect(changes[0].after[3]).toEqual(changes[1].after[2])
    expect(changes[0].after[1].x).toBe(940)
    expect(strandedFurniture(changes, [cabinet])).toEqual([])
    expect(JSON.stringify(rooms)).toEqual(before)
  })
  it('扩到 4.50 会碰到柜子，已越界、未摆放和无关楼层不阻塞本次调整', () => {
    const after = resizeRectangle(rectangleFrame(study, rooms, 100), 4.5, 3.5, 100)
    const { changes } = editPreview(rooms, study, after, false, false, true)
    expect(
      strandedFurniture(changes, [cabinet, { ...cabinet, x: null }, { ...cabinet, x: 930 }, { ...cabinet, roomId: 'another' }]),
    ).toEqual([cabinet])
    expect(editPreview(rooms, study, after, true, false, true).changes).toHaveLength(1)
    expect(rectangleFrame({ poly: after.slice(0, 3) }, rooms, 100)).toBeNull()
    expect(resizeRectangle(null, 1, 1, 100)).toEqual([])
  })
  it('支持不同原点、厘米转换与逆时针顶点', () => {
    const other = { id: 12, poly: rect(-600, -450, 600, 450).reverse() }
    const frame = rectangleFrame(other, [other], 150)
    const p = resizeRectangle({ ...frame, fixRight: true, fixBottom: true }, 4.25, 3, 150)
    expect(p[0]).toEqual({ x: -637.5, y: 0 })
    expect(areaM(p, 150)).toBe('12.75')
  })
})

describe('R01 · 冲突刷新', () => {
  it('only offers visible changed shapes on the same floor', () => {
    const r = { ...study, geometry: JSON.stringify(study.poly) }
    const base = { houseId: 37, floor: 0, rooms: [r], furnitures: [cabinet, { ...cabinet, id: 77, name: '不可再见' }] }
    const update = { ...base, rooms: [{ ...r, name: '新房名' }], furnitures: [{ ...cabinet, rotation: 180 }] }
    expect(updatedLayoutObjects(base, update)).toEqual([
      { id: r.id, name: '新房名', kind: 'room' },
      { id: cabinet.id, name: cabinet.name, kind: 'furn' },
    ])
    expect(updatedLayoutObjects(base, { ...update, floor: 1 })).toEqual([])
    expect(updatedLayoutObjects(base, { ...update, houseId: 9 })).toEqual([])
    expect(updatedLayoutObjects(base, { ...base, furnitures: [] })).toEqual([])
  })
})

describe('F01/S07 · 重叠和同名候选', () => {
  it('按真实轮廓筛候选，房间和家具 ID 独立，数值不经浮点 ID 转换', () => {
    const r = {
      ...living,
      poly: [
        { x: 0, y: 0 },
        { x: 500, y: 0 },
        { x: 500, y: 200 },
        { x: 200, y: 200 },
        { x: 200, y: 400 },
        { x: 0, y: 400 },
      ],
    }
    const other = room('C', 100, 100, 400, 300)
    const shape = overlappingObjects('room', { x: 120, y: 320 }, [r, other], [], 100)
    expect(shape.options.map((o) => o.id)).toEqual([r.id, other.id])
    expect(shape.options[0].hint).toContain('14.00 m²')
    expect(overlappingObjects('room', { x: 400, y: 320 }, [r, other], [], 100)).toBeNull()
    const pair = [cabinet, { ...cabinet, id: '9007199254741002', x: 449 }]
    const boxes = overlappingObjects('furn', { x: 455, y: 385 }, rooms, pair, 100)
    expect(boxes.options.map((o) => o.id)).toEqual(pair.map((f) => f.id))
    expect(boxes.options[0].hint).toContain(living.name)
    expect(boxes.options[1].hint).toContain('0.70 × 0.40 m')
    expect(overlappingObjects('furn', { x: 445, y: 380 }, rooms, pair, 100)).toBeNull()
    const targets = destinations([], rooms, pair, { none: '未定位', library: '库' }).slice(-2)
    expect(targets[0].label).toContain('#' + pair[0].id)
    expect(targets[1].label).toContain('#' + pair[1].id)
    const missingRoom = destinations([], [], pair, { none: '未定位', library: '库' })
    expect(missingRoom.map((row) => row.key)).toEqual(['none'])
  })
})

describe('F01–F03 · 旋转与贴墙', () => {
  it('四次旋转回到相同的方向和尺寸，不改变中心或字符串 ID', () => {
    const start = { ...cabinet, width: '0.7', depth: '0.4' }
    const next = rotatePlacement(start)
    expect(next).toMatchObject({ rotation: 180, width: '0.4', depth: '0.7' })
    expect(rotatePlacement(rotatePlacement(rotatePlacement(next)))).toEqual(start)
    expect(artTransform(cabinet)).toContain('rotate(90) translate(-20 -35)')
    expect(knownType('双人床')).toBe(true)
    expect(knownType('书架')).toBe(true)
  })
  it('分别提供水平与垂直贴墙位置，排除自身、地毯、仅相切的家具', () => {
    const walls = nearbyWalls(cabinet, living.poly)
    expect(walls.map((v) => v.axis)).toEqual(['y', 'x'])
    expect(walls.map((v) => v.distance)).toEqual([24, 29])
    const shelf = { ...cabinet, id: 2, x: 510 }
    expect(furnitureOverlaps(cabinet, [cabinet, shelf, { ...shelf, x: 511 }, { ...shelf, type: '地毯' }])).toEqual([shelf])
  })
})

describe('D20 · 每页独立的裁切坐标', () => {
  it('旋转四次没有像素偏差，缩放以指尖为中心并限制在图片内', () => {
    const initial = { x: 0.17, y: 0.1, w: 0.54, h: 0.6 }
    let current = initial
    for (let i = 0; i < 4; i++) current = turnCrop(current)
    expect(cropPixels(current, 1200, 800)).toEqual({ x: 204, y: 80, w: 648, h: 480 })
    expect(zoomCrop(fullPage(), 0.5, { x: 1, y: 0 })).toEqual({ x: 0.5, y: 0, w: 0.5, h: 0.5 })
    expect(zoomCrop(initial, 8)).toEqual(fullPage())
  })
  it('边界、越界拖拽及极小图始终生成有效的整数像素区域', () => {
    expect(stretchCrop(fullPage(), 'nw', 2, 2).w).toBeCloseTo(0.04)
    expect(cropPixels(stretchCrop(fullPage(), 'se', -3, -3), 1, 1)).toEqual({ x: 0, y: 0, w: 1, h: 1 })
    expect(stretchCrop({ x: 0, y: 0, w: 0.4, h: 0.5 }, null, 2, -1)).toEqual({ x: 0.6, y: 0, w: 0.4, h: 0.5 })
  })
})

describe('V01/V04 · 图层偏好隔离', () => {
  it('truncates a long label inside both wall margins without changing the accessible name', () => {
    const name = '南边的卧室'.repeat(8)
    const r = roomFromPoly({ name }, rect(0, 0, 500, 350))
    for (const k of [0.19, 0.6, 1]) {
      const caption = roomCaption(r, k, [], true)
      expect(caption.text.endsWith('…')).toBe(true)
      expect(caption.w + 12).toBeLessThanOrEqual(500 * k)
    }
    expect(r.name).toBe(name)
  })

  it('短墙先标选边，窄屏未选中时为房名让出空白', () => {
    const r = roomFromPoly({ id: 's', name: '壁龛' }, rect(0, 0, 34, 170))
    const preview = { rooms: new Map(), labels: [] },
      view = { tx: 80, ty: 78, k: 1 },
      wrap = { w: 320, h: 500 }
    const selected = wallLabels([r], { kind: 'edge', id: 's', index: 0 }, 100, view, wrap, preview)
    expect(selected.byRoom.get('s')[0]).toMatchObject({ index: 0, leader: true })
    expect(
      selected.boxes.every((b, i) =>
        selected.boxes.every((c, j) => i === j || b.x + b.w <= c.x || b.y + b.h <= c.y || c.x + c.w <= b.x || c.y + c.h <= b.y),
      ),
    ).toBe(true)
    const empty = wallLabels([r, bedroom, living], null, 100, view, wrap, preview)
    expect(empty.boxes).toHaveLength(0)
    const wide = roomFromPoly({ id: 'b', name: '主卧' }, rect(540, 0, 400, 340))
    expect(roomCaption(wide, 0.247, [{ x: 614, y: 8.5, w: 192, h: 215 }], false, empty.boxes)?.text).toBe('主卧')
  })
  it('相邻房间的完整共墙在图面上只标一次', () => {
    const a = roomFromPoly({ id: 1 }, rect(0, 0, 400, 300)),
      b = roomFromPoly({ id: 2 }, rect(400, 0, 320, 300))
    const result = wallLabels([a, b], null, 100, { tx: 50, ty: 60, k: 1 }, { w: 900, h: 440 }, { rooms: new Map(), labels: [] })
    expect(result.boxes).toHaveLength(7)
  })
  it('楼层只采纳合法编号，零层、地下室和边界编号不受脏配置影响', () => {
    expect(pickDefaultFloor('{"-2":{},"2147483648":{},"floorOrder":[5]}', [null, '', false, undefined])).toBe(-2)
    expect(pickDefaultFloor('{"0":{},"-1":{}}', [-8])).toBe(0)
    expect(pickDefaultFloor('["ignored"]', [-4])).toBe(-4)
    expect(isFloorNumber('-2147483648')).toBe(true)
    expect(isFloorNumber(2147483647)).toBe(true)
    expect(isFloorNumber('1.2')).toBe(false)
  })
  afterEach(() => vi.unstubAllGlobals())
  it('切换账号不继承样式和隐藏开关，旧坏值回退，禁止存储仍可使用', async () => {
    const values = new Map([['ihomy:plan:layers:2', '{"style":"x","labels":"0","miniMap":true}']])
    vi.stubGlobal('localStorage', { getItem: (k) => values.get(k), setItem: (k, v) => values.set(k, v) })
    const scope = effectScope(),
      who = ref('1')
    try {
      const layers = scope.run(() => usePlanPreferences(who))
      layers.value.style = 'sketch'
      layers.value.furniture = false
      await nextTick()
      who.value = '2'
      expect(layers.value).toMatchObject({ style: 'natural', labels: true, furniture: true, miniMap: true })
      who.value = '1'
      expect(layers.value).toMatchObject({ style: 'sketch', furniture: false })
      vi.stubGlobal('localStorage', {
        getItem: () => {
          throw Error('denied')
        },
        setItem: () => {
          throw Error('denied')
        },
      })
      who.value = '3'
      layers.value.style = 'crayon'
      await nextTick()
      expect(layers.value.style).toBe('crayon')
    } finally {
      scope.stop()
    }
  })
})

describe('H01 · 模型、门窗、定位与 GLB', () => {
  it('按真实墙边换算米制开口，跳过过宽、重叠、超高和待核对项', () => {
    const meta = roomDesign({ design: JSON.stringify(design) })
    expect(roomDesign({ design: '{' })).toEqual({ floor: 'wood', height: null, openings: [], review: false })
    expect(wallOpenings({ ...meta, review: true }, study.poly, 100)).toEqual([])
    const ops = [
      opening,
      opening,
      { ...opening, edge: 20 },
      { ...opening, offset: 3.1 },
      { ...opening, sill: 1.6 },
      { ...opening, width: -1 },
    ]
    const windows = wallOpenings({ ...meta, openings: ops }, study.poly, 100)
    expect(windows).toHaveLength(1)
    expect(windows[0]).toMatchObject({ p: [560, 340], q: [680, 340] })
    expect(localRatio(study.poly, { x: 540, y: 340 })).toEqual({ x: 0, y: 0 })
    expect(localRatio(study.poly, { x: 541, y: 0 })).toBeNull()
  })
  it('两间完整共墙合为一面，部分重合分段，无重复片段', () => {
    const a = floorRoom('a', 0, 0, 400, 300)
    const complete = floorRoom('b', 400, 0, 200, 300)
    const part = floorRoom('c', 400, 50, 200, 150)
    const model = (b) => buildModel(sceneSnapshot({ scale: 100, rooms: [a, b] }), true)
    expect(model(complete).walls).toBe(7)
    expect(model(part).walls).toBe(9)
    const pane = model({ ...complete, design: JSON.stringify({ ...design, openings: [{ ...opening, edge: 3 }] }) })
    expect(pane.walls).toBe(9)
    expect(pane.groups.some((g) => g.name.startsWith('Window '))).toBe(true)
  })
  it('改墙、改比例、隐藏长 ID 房间和家具时不写回二维快照', () => {
    const hash = JSON.stringify(layout)
    const home = sceneSnapshot(layout)
    const hidden = sceneSnapshot(layout, [living.id])
    expect(hidden.fs).toEqual([])
    expect(hidden.rooms.at(-1).id).toBe(study.id)
    expect(home.fs[0]).toMatchObject({ id: cabinet.id, r: living.id, w: 0.7, h: 0.4, d: 90 })
    const loc = { x: 441, y: 364, roomId: living.id, furnitureId: cabinet.id, level: 'point' }
    expect(sceneLocation(home, loc)).toMatchObject({ number: 1, zone: 2, precise: true })
    expect(sceneLocation(hidden, loc)).toBeNull()
    expect(sceneLocation(home, { ...loc, level: 'furniture' }).precise).toBe(false)
    expect(sceneSnapshot({ ...layout, scale: 200 }).fs[0].w).toBe(0.35)
    expect(buildModel(home, true).geo.every(Number.isFinite)).toBe(true)
    expect(JSON.stringify(layout)).toBe(hash)
  })
  it('不把物品、设备、名称或家庭标识带入导出模型，缓冲区长度与头部一致', async () => {
    const model = buildModel(sceneSnapshot({ ...layout, rooms: [{ ...living, design }] }), true)
    const data = await makeGLB(model).arrayBuffer()
    const header = new Uint32Array(data, 0, 5)
    expect([...header.slice(0, 3)]).toEqual([0x46546c67, 2, data.byteLength])
    const metadata = new TextDecoder().decode(new Uint8Array(data, 20, header[3]))
    expect(metadata).not.toMatch(/私密|900719925474|Curtain|Ground|entityId|http/)
    const doc = JSON.parse(metadata)
    expect(doc.asset.version).toBe('2.0')
    expect(doc.buffers[0].byteLength + header[3] + 28).toBe(data.byteLength)
    for (const a of doc.accessors) expect(a.count % 3).toBe(0)
    expect(doc.nodes.some((n) => n.name.startsWith('Object '))).toBe(true)
  })
  it('导出在单精度下剔除零面积面，并让镜像零件的面朝向与法线一致', async () => {
    const v = (x, y, n = 1) => [x, y, 1, 0, 0, n, 0.3, 0.5, 0.7, 0, 0, 0, 0]
    const geo = new Float32Array([
      ...v(5, 2),
      ...v(5, 2),
      ...v(5, 3),
      ...v(0, 0),
      ...v(1, 0),
      ...v(0, 1),
      ...v(0, 0),
      ...v(0, 1, -1),
      ...v(1, 0),
    ])
    const buffer = await makeGLB({ groups: [{ name: 'Object 1', start: 0 }], geo, vertexCount: 9, x0: 0, y0: 0 }).arrayBuffer()
    const size = new DataView(buffer).getUint32(12, true)
    const doc = JSON.parse(new TextDecoder().decode(new Uint8Array(buffer, 20, size)))
    const attr = doc.meshes[0].primitives[0].attributes
    const read = (id) => {
      const a = doc.accessors[id],
        b = doc.bufferViews[a.bufferView]
      return [...new Float32Array(buffer, 28 + size + b.byteOffset, a.count * 3)]
    }
    expect(doc.accessors[attr.POSITION]).toMatchObject({ min: [0, 1, 0], max: [1, 1, 1], count: 6 })
    expect(read(attr.POSITION)).toEqual([0, 1, 0, 0, 1, 1, 1, 1, 0, 0, 1, 0, 0, 1, 1, 1, 1, 0])
    expect(read(attr.NORMAL).filter((_, i) => i % 3 === 1)).toEqual([1, 1, 1, 1, 1, 1])
  })
  it('按要求同时反转水平与竖向拖动，极限俯仰不翻转', () => {
    const view = { spin: 0, elevation: 68.5 }
    expect(rotatedView(view, 90, -33)).toEqual({ spin: -39.6, elevation: 58.93 })
    expect(rotatedView(view, -100, 100)).toEqual({ spin: 44, elevation: 90 })
    expect(rotatedView(view, 0, -250).elevation).toBe(24)
  })
})

describe('H02–H05 · 设备状态与渲染', () => {
  it('每房独立光源，断开的设备不发光，离线窗帘无百分比', () => {
    const home = sceneSnapshot(layout)
    const rows = [side, { ...side, id: 2, x: 0.8 }, { ...side, id: 3, available: false }, { ...side, id: 4, state: 'off' }]
    const profile = lightProfile(home, rows, true)
    expect(profile[2 * 48 + 40]).toBe(2)
    expect(profile[3 * 48 + 40]).toBe(0)
    expect(profile[2 * 48 + 11]).toBeCloseTo(128 / 255)
    expect(devicePosition(home.rooms[1], { ...side, height: 8 })[2]).toBe(2.7)
    const cover = { ...side, domain: 'cover', state: 'open', attributes: { current_position: 34 } }
    expect(lightProfile(home, [cover], false)[2 * 48 + 4]).toBeCloseTo(0.34)
    expect(lightProfile(home, [{ ...cover, available: false }], false)[2 * 48 + 41]).toBe(0)
  })
  it('同房额外灯源合并，颜色与强度保持有限值', () => {
    const inputs = Array.from({ length: 9 }, (_, id) => ({ ...side, id, x: id / 10 }))
    const profile = lightProfile(sceneSnapshot(layout), inputs, false)
    expect(profile[2 * 48 + 40]).toBe(4)
    expect(profile.every(Number.isFinite)).toBe(true)
  })
  it('核验亮度、开合、空调温度和模式必须匹配，收到服务应答不等于状态达成', () => {
    const verify = (state, attributes, method, data) => reached({ ...side, state, attributes }, method, data)
    expect(reached({ ...side, available: false }, 'turn_on')).toBe(false)
    expect(reached(side, 'turn_on', { brightness: 128 })).toBe(true)
    expect(reached(side, 'turn_on', { brightness: 140 })).toBe(false)
    expect(verify('opening', { current_position: 25 }, 'set_cover_position', { position: 25 })).toBe(false)
    expect(verify('open', { current_position: 25 }, 'set_cover_position', { position: 25 })).toBe(true)
    expect(verify('cool', { temperature: 23 }, 'set_temperature', { temperature: 24 })).toBe(false)
    expect(verify('cool', {}, 'set_hvac_mode', { hvac_mode: 'cool' })).toBe(true)
    expect(reached(side, 'toggle')).toBe(false)
  })
})
