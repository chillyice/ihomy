import { computed, ref, shallowRef, watch, onBeforeUnmount } from 'vue'
import { junctionOptions } from './planJunction'
import { useI18n } from 'vue-i18n'
import { ElMessage, ElMessageBox } from 'element-plus'
import { editPreview, outlineOf, placed, roundCoord, translatedEdge, strandedFurniture } from './planEdit'
import { validOutline } from './roomDraft'

export function useRoomEditor({ floorPlan, planKey, history, canvasRef, mode, tool }) {
  const { t } = useI18n()
  const selection = ref(null),
    isolated = ref(false),
    preview = ref([]),
    dimensions = ref(true)
  const drawer = ref(false),
    locked = ref([]),
    reviewing = ref(false)
  const scale = computed(() => floorPlan.value.scale || 100)
  const room = computed(() =>
    selection.value && selection.value.kind !== 'furn'
      ? floorPlan.value.rooms.find((r) => r.id === selection.value.id && outlineOf(r).length >= 3)
      : null,
  )
  const furniture = computed(() =>
    selection.value?.kind === 'furn' ? floorPlan.value.furnitures.find((f) => f.id === selection.value.id && placed(f)) : null,
  )
  const inspector = computed(() => mode.value === 'edit' && tool.value === 'select' && (!!room.value || !!furniture.value))
  function pick(value) {
    if (mode.value !== 'edit' || tool.value !== 'select') value = null
    if (value?.id !== selection.value?.id || !value) isolated.value = false
    preview.value = []
    selection.value = value
    drawer.value = false
  }
  watch([mode, tool, planKey], () => pick(null), { flush: 'sync' })
  watch([mode, planKey], () => {
    locked.value = []
  })
  function toggleLock(id) {
    locked.value = locked.value.includes(id) ? locked.value.filter((x) => x !== id) : [...locked.value, id]
  }
  const junction = shallowRef(null)
  let complete = null
  function chooseWalls(kind) {
    if (!complete) return
    const resolve = complete
    complete = null
    const selected = kind ? junction.value[kind] : null
    junction.value = null
    reviewing.value = false
    resolve(selected)
  }
  watch([mode, planKey, () => floorPlan.value.planVersion], () => chooseWalls(null), { flush: 'sync' })
  onBeforeUnmount(() => chooseWalls(null))
  async function transform({ id, after, detach, moving = false, select, normalOnly = false }) {
    const key = planKey.value
    const source = floorPlan.value.rooms.find((r) => r.id === id)
    if (!source || reviewing.value || history.busy.value || !validOutline(after)) {
      canvasRef.value?.restoreCopies()
      ElMessage.warning(t('windowTools.invalidWall'))
      return false
    }
    const rooms = floorPlan.value.rooms
    const version = floorPlan.value.planVersion
    let result = editPreview(rooms, source, after, detach, moving, normalOnly)
    const options =
      result.changed && !moving && result.review.length
        ? junctionOptions(rooms, source, after, normalOnly, floorPlan.value.furnitures)
        : null
    if (options) {
      canvasRef.value?.restoreCopies()
      reviewing.value = true
      result = await new Promise((resolve) => {
        complete = resolve
        junction.value = { ...options, initial: detach ? 'alone' : options.partial ? null : 'linked' }
      })
      if (!result || key !== planKey.value || version !== floorPlan.value.planVersion || mode.value !== 'edit') return false
    }
    if (!result.valid || !result.changed) {
      if (!result.valid) ElMessage.warning(t('windowTools.invalidWall'))
      canvasRef.value?.restoreCopies()
      return false
    }
    const blocked = moving ? [] : strandedFurniture(result.changes, floorPlan.value.furnitures)
    if (blocked.length) {
      canvasRef.value?.restoreCopies()
      ElMessage.warning(t('planStudio.moveFirst', { names: blocked.map((f) => f.name).join(t('windowTools.nameSeparator')) }))
      if (!normalOnly) {
        pick({ kind: 'furn', id: blocked[0].id })
        canvasRef.value?.focusFurniture(blocked[0].id)
      }
      return false
    }
    if (!options && (result.review.length || result.overlap.length)) {
      reviewing.value = true
      const messages = [t('windowTools.adjustingRoom', { name: source.name })]
      if (result.review.length) {
        const affected = result.changes.slice(1).map((c) => c.name)
        const unchanged = result.detached
        if (unchanged.length) messages.push(t('windowTools.detachedConfirm', { names: unchanged.join(t('windowTools.nameSeparator')) }))
        if (affected.length) messages.push(t('windowTools.moreRoomsConfirm', { names: affected.join(t('windowTools.nameSeparator')) }))
      }
      if (result.overlap.length)
        messages.push(t('windowTools.overlapConfirm', { names: result.overlap.join(t('windowTools.nameSeparator')) }))
      const ok = await ElMessageBox.confirm(messages.join('\n'), t('windowTools.reviewChanges'), {
        type: 'warning',
        closeOnClickModal: false,
        customClass: 'item-change-review',
      }).then(
        () => true,
        () => false,
      )
      reviewing.value = false
      if (!ok || key !== planKey.value || version !== floorPlan.value.planVersion || mode.value !== 'edit') {
        canvasRef.value?.restoreCopies()
        return false
      }
    }
    const changes = result.changes.map((c) => ({
      type: 'room',
      id: c.id,
      before: floorPlan.value.rooms.find((r) => r.id === c.id).geometry,
      after: JSON.stringify(c.after),
    }))
    if (!moving) {
      for (const change of changes) {
        change.pins = (floorPlan.value.items || [])
          .filter((i) => !i.furnitureId && i.roomId === change.id && i.markSource === 'MANUAL' && i.relX != null && i.relY != null)
          .map(({ id, roomId, relX, relY }) => ({ id, roomId, relX, relY }))
      }
    }
    if (moving) {
      const orig = result.changes[0].before[0],
        dx = after[0].x - orig.x,
        dy = after[0].y - orig.y
      for (const f of floorPlan.value.furnitures) {
        if (f.roomId !== id || !placed(f)) continue
        const before = { x: f.x, y: f.y, w: f.w, h: f.h, ...(f.rotation != null ? { rotation: f.rotation } : {}) }
        changes.push({ type: 'furn', id: f.id, before, after: { ...before, x: roundCoord(f.x + dx), y: roundCoord(f.y + dy) } })
      }
    }
    if (!(await history.record(changes)) || key !== planKey.value) return false
    // 保存后重读服务端确认的坐标和散放点。
    preview.value = []
    if (select) pick(select)
    return true
  }
  function moveRoom(dx, dy) {
    if (!room.value) return
    const { index: i = 0, kind } = selection.value
    const poly = outlineOf(room.value),
      n = poly.length
    if (!poly[i]) return
    const move = { x: (dx * scale.value) / 100, y: (dy * scale.value) / 100 }
    const moved = (p) => ({ x: roundCoord(p.x + move.x), y: roundCoord(p.y + move.y) })
    const after = poly.map((p) => (kind === 'room' ? moved(p) : { ...p }))
    if (kind === 'edge') {
      const j = (i + 1) % n
      ;[after[i], after[j]] = translatedEdge(poly[i], poly[j], move)
    } else if (kind === 'vertex') {
      after[i] = moved(poly[i])
      if (!isolated.value) {
        const prev = (i + n - 1) % n,
          next = (i + 1) % n
        for (const [a, b] of [
          [prev, next],
          [next, prev],
        ]) {
          if (poly[a].x === poly[i].x && poly[b].y === poly[i].y) {
            after[a].x = after[i].x
            after[b].y = after[i].y
          }
        }
      }
    }
    return transform({ id: room.value.id, after, moving: kind === 'room', detach: isolated.value })
  }
  return {
    selection,
    junction,
    chooseWalls,
    isolated,
    preview,
    dimensions,
    drawer,
    locked,
    reviewing,
    scale,
    room,
    furniture,
    inspector,
    pick,
    toggleLock,
    transform,
    moveRoom,
  }
}
