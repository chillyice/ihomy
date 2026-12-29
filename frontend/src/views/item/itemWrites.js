import { computed, inject, provide, ref, shallowRef, onScopeDispose } from 'vue'
import { itemApi } from '@/api'
import { ElMessage } from 'element-plus'
import { useI18n } from 'vue-i18n'

const writes = Symbol('itemWrites')
export const useItemWrites = () => inject(writes)
export const planSupported = (p) => p?.capabilities?.includes('ITEM_REQUEST_V1') === true
export function requestId() {
  if (globalThis.crypto?.randomUUID) return crypto.randomUUID()
  const bytes = crypto.getRandomValues(new Uint8Array(16))
  bytes[6] = (bytes[6] & 15) | 64
  bytes[8] = (bytes[8] & 63) | 128
  return [...bytes].map((b, i) => ([4, 6, 8, 10].includes(i) ? '-' : '') + b.toString(16).padStart(2, '0')).join('')
}
export function responseCode(error) {
  return Number(error?.response?.data?.code ?? error?.response?.status ?? error?.code) || 0
}
export function describePlanImpact(info, t) {
  const names = info.rooms.map((r) => r.name).join(t('windowTools.nameSeparator'))
  const details = [
    t('windowTools.impactSummary', {
      rooms: info.rooms.length,
      furn: info.furnitureCount,
      items: info.itemCount,
      loose: info.scatterCount,
    }),
    names ? t('windowTools.impactRooms', { names }) : '',
  ]
  if (info.newFloor) details.push(t('windowTools.newTargetFloor'))
  if (info.sourceScale != null && info.targetScale != null && info.sourceScale !== info.targetScale)
    details.push(t('windowTools.transferScale', { from: Number(info.sourceScale.toFixed(3)), to: Number(info.targetScale.toFixed(3)) }))
  if (info.overlapRooms?.length)
    details.push(t('windowTools.overlapConfirm', { names: info.overlapRooms.join(t('windowTools.nameSeparator')) }))
  return details.filter(Boolean).join('\n')
}
export function versionedPayload(method, data, houseId, houses, plan, uuid, target = data.houseId ?? houseId) {
  const revision =
    target == null
      ? undefined
      : String(target) === String(houseId) && plan?.planVersion != null
        ? plan.planVersion
        : houses.find((h) => String(h.id) === String(target))?.planVersion
  const result = { ...data, requestId: uuid, expectedPlanVersion: revision }
  if (!['saveFloorGeometry', 'reshapeRooms'].includes(method)) {
    const versions = revision == null ? {} : { [target]: revision }
    result.expectedPlanVersions = { ...versions, ...data.expectedPlanVersions }
    if (target != null) result.expectedPlanVersion = result.expectedPlanVersions[target]
  }
  // 重试沿用确认时的内容；表单、选区和刚加载的其他楼层不能改变它。
  return JSON.parse(JSON.stringify(result))
}

export async function trySave(send, check) {
  try {
    return { data: await send() }
  } catch (e) {
    const code = responseCode(e)
    if (code && (code < 500 || code >= 600)) throw e
    // A decoded application error is a definite rejection. A gateway 5xx or a
    // broken connection leaves the transaction outcome unknown.
    if (code === 500 && e?.code === 500 && e?.message) throw e
    try {
      const status = await check()
      if (['SAVED', 'UNDONE'].includes(status?.status)) return { data: { id: status.resultId }, recovered: true }
    } catch (checkError) {
      const result = responseCode(checkError)
      if (result === 401 || result === 403) throw checkError
      // 没查到回执不等于请求未提交。
    }
    return { unknown: true }
  }
}

export function provideItemWrites({ houses, currentHouseId, floorPlan, planReady, savedEdit, refresh, reset, identity }) {
  const { t } = useI18n()
  const busy = ref(false),
    notice = ref(''),
    retry = shallowRef(null),
    unknown = ref(false),
    reloading = ref(false)
  const supported = computed(() => planReady.value && planSupported(floorPlan.value))
  let epoch = 0,
    pendingRead = null
  function invalidate() {
    epoch++
    pendingRead = null
    reloading.value = false
    retry.value?.(false)
    retry.value = null
    unknown.value = false
    notice.value = ''
    busy.value = false
    savedEdit.value = false
  }
  onScopeDispose(invalidate)
  // 回执已确认以后，重试只共用本轮回读。迟到的失败不能清掉新账号的图纸。
  function reload(afterSave = false, method) {
    const house = currentHouseId.value
    if (pendingRead && pendingRead.house === house && pendingRead.afterSave === afterSave && pendingRead.method === method)
      return pendingRead.promise
    const read = { house, afterSave, method }
    pendingRead = read
    reloading.value = true
    read.promise = readBack(read)
    return read.promise
  }
  async function readBack(read) {
    try {
      const loaded = await refresh(read.method, read.afterSave)
      if (pendingRead !== read) return false
      if (!loaded) throw Error('reload')
      notice.value = ''
      return true
    } catch (e) {
      if (pendingRead !== read) return false
      if ([401, 403, 404].includes(responseCode(e))) await rejectChange(e)
      else notice.value = read.afterSave ? 'confirmedOffline' : 'conflictPlan'
      return false
    } finally {
      if (pendingRead === read) {
        pendingRead = null
        reloading.value = false
      }
    }
  }
  async function rejectChange(error) {
    const code = responseCode(error)
    if ([401, 403, 404].includes(code)) {
      invalidate()
      reset()
      notice.value = 'revokedPlan'
      ElMessage.warning(t('windowTools.revokedPlan'))
    } else if (code === 409) {
      notice.value = 'conflictPlan'
      ElMessage.warning(t('windowTools.conflictPlan'))
      await reload()
    }
  }
  function permission() {
    if (!houses.value.length || supported.value) return
    ElMessage.warning(t('windowTools.oldService'))
    throw Object.assign(Error('upgrade'), { code: 400 })
  }
  async function write(method, data = {}, id = null, { houseId = currentHouseId.value, after } = {}) {
    if (busy.value || notice.value) throw Object.assign(Error('busy'), { code: 409 })
    permission()
    const session = epoch,
      account = identity.value,
      started = Date.now()
    const payload = versionedPayload(
      method,
      data,
      currentHouseId.value,
      houses.value,
      planReady.value ? floorPlan.value : null,
      requestId(),
      data.houseId ?? houseId,
    )
    const send = () => (id == null ? itemApi[method](payload) : itemApi[method](id, payload))
    busy.value = true
    savedEdit.value = false
    try {
      while (session === epoch && identity.value === account) {
        if (Date.now() - started >= 86400000) throw Object.assign(Error('expired'), { code: 409 })
        const response = await trySave(send, () => itemApi.operation(payload.requestId))
        if (session !== epoch || identity.value !== account) break
        if (response.unknown) {
          unknown.value = true
          const resume = await new Promise((resolve) => {
            retry.value = resolve
          })
          retry.value = null
          if (!resume) break
          continue
        }
        unknown.value = false
        savedEdit.value = true
        try {
          await after?.(response.data)
        } catch {
          if (epoch === session) notice.value = 'confirmedOffline'
        }
        if (epoch !== session || identity.value !== account) throw Object.assign(Error('expired'), { abandoned: true })
        if (!notice.value) await reload(true, method)
        return response.data ?? {}
      }
      throw Object.assign(Error('expired'), { abandoned: true })
    } catch (e) {
      if (epoch === session) await rejectChange(e)
      throw e
    } finally {
      if (epoch === session) {
        busy.value = false
        unknown.value = false
        retry.value = null
      }
    }
  }
  async function preview(intent) {
    permission()
    const session = epoch
    const expectedPlanVersion =
      String(currentHouseId.value) === String(intent.houseId)
        ? floorPlan.value.planVersion
        : houses.value.find((h) => String(h.id) === String(intent.houseId))?.planVersion
    try {
      const result = await itemApi.preview({ ...intent, expectedPlanVersion })
      if (epoch !== session || !result?.previewId) throw Object.assign(Error('preview'), { abandoned: true })
      return result
    } catch (e) {
      if (epoch === session) await rejectChange(e)
      throw e
    }
  }
  const api = { busy, unknown, notice, retry, reloading, supported, write, preview, invalidate, reload, rejectChange }
  provide(writes, api)
  return api
}
