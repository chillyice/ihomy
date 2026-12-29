import { computed, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import {
  centerOf,
  fitsRoom,
  furnitureRect,
  nearbyWalls,
  furnitureOverlaps,
  outlineOf,
  placed,
  projectFurniture,
  roundCoord,
} from './planEdit'

export const furnPresets = [
  { type: '衣柜', w: 120, h: 60 },
  { type: '床', w: 150, h: 200 },
  { type: '书桌', w: 120, h: 60 },
  { type: '餐桌', w: 140, h: 80 },
  { type: '沙发', w: 180, h: 90 },
  { type: '茶几', w: 90, h: 50 },
  { type: '冰箱', w: 70, h: 70 },
  { type: '柜子', w: 80, h: 40 },
  { type: '书架', w: 90, h: 34 },
  { type: '其他' },
  { type: '橱柜', w: 260, h: 61, label: 'furnKitchen' },
  { type: '电视柜', w: 215, h: 35, label: 'furnTV' },
  { type: '床头柜', w: 46, h: 44, label: 'furnNight' },
  { type: '边柜', w: 132, h: 43, label: 'furnSide' },
  { type: '绿植', w: 52, h: 52, label: 'furnPlant' },
  { type: '单椅', w: 82, h: 82, label: 'furnChair' },
  { type: '地毯', w: 188, h: 118, label: 'furnRug' },
]
const dimensions = (v) => Math.round(v * 1000) / 1000
const coords = ({ x, y, w, h, roomId, rotation }) => ({ x, y, w, h, roomId, ...(rotation == null ? {} : { rotation }) })
export function useFurnishing({
  floorPlan,
  currentFloor,
  scale,
  furnitures,
  libraryFurnitures,
  canvasRef,
  pick,
  chosenFurniture,
  locked,
  tool,
  drawer,
  history,
  switchFloor,
  writePlacement,
  saveNew,
  refresh,
  busy,
  planReady,
}) {
  const { t } = useI18n()
  const pendingFurniture = ref(null),
    furnitureQuery = ref('')
  const validRooms = computed(() => floorPlan.value.rooms.filter((r) => outlineOf(r).length >= 3))
  const presetName = (type) => {
    const idx = furnPresets.findIndex((p) => p.type === type)
    if (furnPresets[idx]?.label) return t('planStudio.' + furnPresets[idx].label)
    return idx < 0 ? type : t('windowTools.furn' + idx)
  }
  const roomOf = (f) => floorPlan.value.rooms.find((r) => r.id === f.roomId)
  const furnitureSections = computed(() => {
    const onFloor = floorPlan.value.furnitures
    const query = furnitureQuery.value.trim().toLowerCase()
    const filter = (f) =>
      !query || [f.name, roomOf(f)?.name, f.type, f.note, '#' + f.id, presetName(f.type)].some((s) => s?.toLowerCase().includes(query))
    const here = onFloor.filter(placed)
    const needsWork = here.filter((f) => !fitsRoom(f, outlineOf(roomOf(f) ?? {})))
    return [
      { title: 'windowTools.furnFix', rows: needsWork, drawn: true },
      { title: 'item.placedFurniture', rows: here.filter((f) => !needsWork.includes(f)), drawn: true },
      { title: 'windowTools.furnBack', rows: onFloor.filter((f) => !placed(f)) },
      { title: 'item.library', rows: libraryFurnitures.value },
    ].map((group) => ({ ...group, rows: group.rows.filter(filter) }))
  })
  function selectFurn(f) {
    tool.value = 'select'
    pick({ kind: 'furn', id: f.id })
    canvasRef.value?.focusFurniture(f.id)
  }
  function beginPlace(f, center = null, adjusted = null) {
    if (!f || pendingFurniture.value || busy.value) return
    if (!validRooms.value.length && !f.id) return ElMessage.warning(t('item.drawRoomFirst'))
    if (f.id && locked.value.includes(f.id)) return
    let name = f.name
    if (!name && f.w) {
      let n = 1
      const base = presetName(f.type)
      while (furnitures.value.some((x) => x.name === base + n)) n++
      name = base + n
    }
    const source = adjusted || f
    const units = f.id && placed(f) ? f.placementScale || scale.value : 100
    pendingFurniture.value = {
      id: f.id,
      name: name || '',
      type: f.type,
      rotation: f.rotation ?? 0,
      sourceFloor: currentFloor.value,
      roomId: adjusted ? null : f.roomId,
      width: source.w ? dimensions(source.w / units) : undefined,
      depth: source.h ? dimensions(source.h / units) : undefined,
      center: center ?? (placed(source) ? centerOf(source) : null),
    }
    tool.value = 'place'
    drawer.value = false
  }
  function finishPlace() {
    pendingFurniture.value = null
    tool.value = 'select'
    canvasRef.value?.restoreCopies()
  }
  const placement = computed(() => {
    const p = pendingFurniture.value
    if (!p || !p.center || !p.width || !p.depth || !planReady.value) return null
    const input = furnitureRect(p.center, p.width * scale.value, p.depth * scale.value)
    const { box, ...result } = projectFurniture(input, validRooms.value, p.roomId)
    const pos = {
      ...box,
      id: p.id,
      roomId: result.room?.id,
      type: p.type,
      rotation: floorPlan.value.capabilities?.includes('FACING') ? p.rotation : undefined,
    }
    const walls = result.room ? nearbyWalls(box, outlineOf(result.room)) : []
    const overlaps = furnitureOverlaps(pos, floorPlan.value.furnitures).map((f) => f.name)
    return { ...pos, ...result, wall: walls[0], walls, overlaps }
  })
  function placePoint(point) {
    if (!pendingFurniture.value) return
    pendingFurniture.value.center = point
    if (!placement.value?.options.some((r) => r.id === pendingFurniture.value.roomId)) pendingFurniture.value.roomId = null
  }
  function nudgeFurniture(dx, dy) {
    if (!pendingFurniture.value) beginPlace(chosenFurniture.value)
    const p = pendingFurniture.value?.center
    if (p) placePoint({ x: roundCoord(p.x + (dx * scale.value) / 100), y: roundCoord(p.y + (dy * scale.value) / 100) })
  }
  async function moveToFloor(level) {
    if (!pendingFurniture.value) beginPlace(chosenFurniture.value)
    if (!pendingFurniture.value || level === currentFloor.value) return
    pendingFurniture.value.center = null
    pendingFurniture.value.roomId = null
    await switchFloor(level, true)
  }
  async function storeMove(f, box) {
    const before = coords(f),
      after = coords(box)
    if (!Object.keys(before).some((k) => before[k] !== after[k])) return true
    if (!(await history.record([{ type: 'furn', id: f.id, before, after }]))) return false

    return true
  }
  async function confirmPlace() {
    const p = pendingFurniture.value,
      b = placement.value
    if (!b?.valid || !p?.name.trim() || busy.value) return
    const source = floorPlan.value.furnitures.find((f) => f.id === p.id)
    const contents = coords(b)
    if (source && placed(source)) {
      if (!(await storeMove(source, b))) return
    } else {
      const ok = await (p.id ? writePlacement(p.id, contents) : saveNew({ name: p.name.trim(), type: p.type, ...contents }))
      if (!ok) return
      history.clear()
      await refresh()
    }
    finishPlace()
    if (p.id) pick({ kind: 'furn', id: p.id })
  }
  async function onSaveFurnitureGeometry(id, data) {
    const f = floorPlan.value.furnitures.find((o) => o.id === id)
    canvasRef.value?.restoreCopies()
    if (!f || locked.value.includes(id) || busy.value) return
    const { box, ...result } = projectFurniture(data, validRooms.value, null)
    if (
      !result.valid ||
      result.room.id !== f.roomId ||
      result.options.length !== 1 ||
      furnitureOverlaps({ ...f, ...box }, floorPlan.value.furnitures).length
    ) {
      beginPlace(f, centerOf(box), box)
      return
    }
    await storeMove(f, { ...box, roomId: f.roomId, rotation: f.rotation })
  }
  function onPlaceFurnitureFromDrop({ id, x, y }) {
    const f = furnitures.value.find((o) => String(o.id) === String(id))
    if (f && (!f.roomId || roomOf(f))) beginPlace(f, { x, y })
  }
  function onCreateFurniture({ type, x, y }) {
    beginPlace(
      furnPresets.find((p) => p.type === type),
      { x, y },
    )
  }
  return {
    pendingFurniture,
    placement,
    furnitureQuery,
    furnitureSections,
    selectFurn,
    beginPlace,
    finishPlace,
    nudgeFurniture,
    placePoint,
    confirmPlace,
    moveToFloor,
    onSaveFurnitureGeometry,
    onPlaceFurnitureFromDrop,
    onCreateFurniture,
    presetName,
  }
}
