import { computed, onBeforeUnmount, onMounted, reactive, ref, shallowRef, watch } from 'vue'
import { iotApi } from '@/api'

const onlineLinks = ['live', 'poll']
const missingData = () => ({ devices: [], choices: [], scenes: [], manage: false, control: false, link: 'connecting' })
export const idEqual = (a, b) => a != null && b != null && String(a) === String(b)

export function reached(device, service, data = {}) {
  if (!device?.available || ['unavailable', 'unknown'].includes(device.state)) return false
  const a = device.attributes || {},
    s = device.state
  switch (service) {
    case 'turn_on':
      return (
        ['on', 'playing', 'paused', 'idle', 'heat', 'cool', 'auto', 'dry', 'heat_cool', 'fan_only'].includes(s) &&
        (data.brightness == null || a.brightness === data.brightness)
      )
    case 'turn_off':
      return s === 'off'
    case 'open_cover':
      return s === 'open' && (a.current_position ?? 100) === 100
    case 'close_cover':
      return s === 'closed' && (a.current_position ?? 0) === 0
    case 'set_cover_position':
      return s !== 'opening' && s !== 'closing' && a.current_position === data.position
    case 'set_hvac_mode':
      return s === data.hvac_mode
    case 'set_temperature':
      return a.temperature === data.temperature
    case 'media_play':
      return s === 'playing'
    case 'media_pause':
      return s === 'paused'
    default:
      return false
  }
}

export function usePlanDevices(props, changed) {
  const snapshot = shallowRef(missingData()),
    status = reactive({}),
    saving = ref(false)
  const devices = computed(() => snapshot.value.devices || [])
  const canAct = computed(() => !props.searching && !props.shared && snapshot.value.control && onlineLinks.includes(snapshot.value.link))
  const visible = ref(false)
  const pending = new Map(),
    monitor = new Map()
  let epoch = 0,
    controller,
    retryTimer,
    rev = 0,
    reloadedFloor = null,
    stopped = false
  const params = () => ({ houseId: props.plan.houseId, floor: props.plan.floor })
  const context = () => ({ ...params(), expectedPlanVersion: props.plan.planVersion })
  const valid = (key) => !stopped && epoch === key
  function finish(id, flag) {
    const op = pending.get(String(id))
    if (op) {
      clearTimeout(op.notice)
      clearTimeout(op.check)
      pending.delete(String(id))
    }
    if (flag) status[id] = flag
    else delete status[id]
  }
  function reset() {
    epoch++
    controller?.abort()
    clearTimeout(retryTimer)
    for (const id of Object.keys(status)) finish(id)
    monitor.clear()
    snapshot.value = missingData()
    saving.value = false
  }
  function apply(response) {
    const before = snapshot.value
    if (response.planVersion != null && !idEqual(response.planVersion, props.plan.planVersion)) {
      reset()
      snapshot.value = { ...missingData(), link: 'changed' }
      // 父级重读后会传入新的户型对象。持续错版时只自动刷新一次，等待手动重试或快照对齐。
      const floor = `${props.plan.houseId}:${props.plan.floor}`
      if (reloadedFloor !== floor) {
        reloadedFloor = floor
        changed()
      }
      return
    }
    reloadedFloor = null
    const next = { ...missingData(), ...response }
    for (const d of next.devices) {
      const old = before.devices.find((row) => idEqual(row.id, d.id))
      if (
        old?.stateMicros != null &&
        d.stateMicros != null &&
        BigInt(old.stateMicros) > BigInt(d.stateMicros) &&
        idEqual(d.anchorVersion, old.anchorVersion)
      ) {
        Object.assign(d, { attributes: old.attributes, stateMicros: old.stateMicros, state: old.state })
      }
    }
    snapshot.value = next
    for (const id of Object.keys(status)) {
      const d = devices.value.find((row) => idEqual(row.id, id))
      const op = pending.get(id),
        prior = before.devices.find((row) => idEqual(row.id, id))
      if (
        !d ||
        !next.control ||
        (prior && !idEqual(d.anchorVersion, prior.anchorVersion)) ||
        (op && !idEqual(d.anchorVersion, op.dto.anchorVersion))
      ) {
        finish(id)
        monitor.delete(id)
        continue
      }
      if (op && !d.available) finish(id, 'unknown')
      else if (
        op &&
        reached(d, op.dto.service, op.dto.data) &&
        d.stateMicros != null &&
        (op.time == null || BigInt(d.stateMicros) > BigInt(op.time))
      )
        finish(id, 'confirmed')
      const watch = monitor.get(id)
      if (watch && (!d.available || Date.now() > watch.until)) {
        monitor.delete(id)
        finish(id, 'unknown')
      } else if (watch && d.stateMicros != null && BigInt(d.stateMicros) > BigInt(watch.time ?? 0)) {
        finish(id, 'observed')
        monitor.delete(id)
      }
    }
  }
  async function refresh(key = epoch, wait = false) {
    if (!valid(key) || !visible.value || props.shared || props.searching) return
    clearTimeout(retryTimer)
    controller?.abort()
    const c = (controller = new AbortController())
    const seq = ++rev
    const current = () => valid(key) && !c.signal.aborted && seq === rev
    try {
      if (wait && snapshot.value.stamp) await iotApi.watchPlan({ ...params(), stamp: snapshot.value.stamp }, c.signal)
      if (!current()) return
      const response = await iotApi.plan(params(), c.signal)
      if (!current()) return
      if (!Array.isArray(response?.devices)) throw Error('INVALID_SNAPSHOT')
      apply(response)
      if (current() && response.link !== 'disabled') retryTimer = setTimeout(() => refresh(key, true), 200)
    } catch (err) {
      if (!current()) return
      reset()
      const denied = [401, 403, 404].includes(err?.response?.status ?? err?.code)
      snapshot.value = { ...missingData(), link: denied ? 'disabled' : 'offline' }
      if (!denied) retryTimer = setTimeout(() => refresh(), 6500)
    }
  }
  // 浏览器报告脱网时立即撤掉旧控件。内网可能仍然可达，重试只请求当前快照，不重发任何操作。
  function disconnect() {
    reset()
    if (props.shared || props.searching || !visible.value) return
    snapshot.value = { ...missingData(), link: 'offline' }
    const key = epoch
    retryTimer = setTimeout(() => refresh(key), 6500)
  }
  function resume() {
    visible.value = !document.hidden
    reset()
    if (visible.value) void refresh()
  }
  watch(() => [props.plan.houseId, props.plan.floor, props.plan.planVersion, props.shared, props.searching], resume, { flush: 'sync' })
  onMounted(() => {
    document.addEventListener('visibilitychange', resume)
    window.addEventListener('online', resume)
    window.addEventListener('offline', disconnect)
    resume()
  })
  onBeforeUnmount(() => {
    stopped = true
    document.removeEventListener('visibilitychange', resume)
    window.removeEventListener('online', resume)
    window.removeEventListener('offline', disconnect)
    reset()
  })
  async function bind(d, point) {
    if (
      props.searching ||
      props.shared ||
      !snapshot.value.manage ||
      saving.value ||
      pending.has(String(d.id)) ||
      !snapshot.value.choices.some((item) => idEqual(item.id, d.id) && idEqual(item.anchorVersion, d.anchorVersion))
    )
      return false
    const key = epoch
    saving.value = true
    try {
      await iotApi.bindPlan(d.id, { ...context(), anchorVersion: d.anchorVersion, ...point })
      if (!valid(key)) return false
      await refresh(key)
      return valid(key)
    } catch {
      if (valid(key)) await refresh(key)
      return false
    } finally {
      if (valid(key)) saving.value = false
    }
  }
  function reconcile(d, op, response, last = false) {
    const id = String(d.id)
    if (!valid(op.key) || pending.get(id) !== op) return
    if (response?.confirmed && idEqual(response.id, d.id) && idEqual(response.anchorVersion, d.anchorVersion)) {
      finish(id, 'confirmed')
    } else if (last) finish(id, 'unknown')
    void refresh(op.key)
  }
  async function command(d, service, data = {}) {
    const id = String(d.id)
    const current = devices.value.find((row) => idEqual(row.id, id))
    if (
      saving.value ||
      !canAct.value ||
      !current?.available ||
      !current.controllable ||
      pending.has(id) ||
      !idEqual(current.anchorVersion, d.anchorVersion) ||
      service === 'toggle'
    )
      return
    const dto = { ...context(), roomId: d.roomId, anchorVersion: d.anchorVersion, service, data }
    const op = { key: epoch, dto, time: current.stateMicros }
    pending.set(id, op)
    monitor.delete(id)
    status[id] = 'pending'
    op.notice = setTimeout(() => {
      if (pending.get(id) === op) status[id] = 'waiting'
    }, 3000)
    op.check = setTimeout(async () => {
      if (!valid(op.key) || pending.get(id) !== op) return
      try {
        reconcile(d, op, await iotApi.verifyPlan(d.id, dto), true)
      } catch {
        reconcile(d, op, null, true)
      }
    }, 8000)
    try {
      reconcile(d, op, await iotApi.planCommand(d.id, dto))
    } catch (e) {
      if (!valid(op.key) || pending.get(id) !== op) return
      // 无响应时保留同一次状态核对，不自动重发已送出的指令。
      if (e?.response || Number.isFinite(e?.code)) {
        finish(id, 'failed')
        void refresh(op.key)
      } else status[id] = 'waiting'
    }
  }
  const busy = (id) => ['pending', 'waiting'].includes(status[id])
  async function scene(d) {
    if (
      !canAct.value ||
      saving.value ||
      !snapshot.value.scenes.some(
        (s) => idEqual(s.id, d.id) && s.ids.length === d.ids.length && s.ids.every((id, i) => idEqual(id, d.ids[i])),
      )
    )
      return
    const key = epoch,
      current = devices.value.filter((v) => d.ids.some((id) => idEqual(id, v.id)))
    if (
      current.length !== d.ids.length ||
      current.some((x) => !x.available || busy(x.id) || !idEqual(x.anchorVersion, d.anchorVersions?.[x.id]))
    )
      return
    saving.value = true
    for (const row of current) {
      status[row.id] = 'waiting'
      monitor.set(String(row.id), { time: row.stateMicros, until: Date.now() + 15000 })
    }
    try {
      await iotApi.planScene(d.id, { ...context(), ids: d.ids, anchorVersions: d.anchorVersions })
      if (!valid(key)) return
      for (const row of current) if (status[row.id] === 'waiting') status[row.id] = 'unknown'
      await refresh(key)
    } catch {
      if (valid(key))
        for (const row of current) {
          monitor.delete(String(row.id))
          if (status[row.id] === 'waiting') status[row.id] = 'failed'
        }
    } finally {
      if (valid(key)) saving.value = false
    }
  }
  return { snapshot, devices, status, saving, canAct, busy, refresh: () => refresh(), bind, command, scene }
}
