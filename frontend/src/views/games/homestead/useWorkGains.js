import { computed, onScopeDispose, shallowRef } from 'vue'

// 同一批获取的物品同时列出，同名物品合并件数；每件独立计时消失，互不排队遮挡。
const DISPLAY_MS = 1450

export function useWorkGains(nameOf) {
  const items = shallowRef([])
  const timers = new Map()
  let serial = 0

  function clearGains() {
    for (const timer of timers.values()) clearTimeout(timer)
    timers.clear()
    if (items.value.length) items.value = []
  }

  function drop(code) {
    clearTimeout(timers.get(code))
    timers.delete(code)
    items.value = items.value.filter((row) => row.code !== code)
  }

  function arm(code) {
    clearTimeout(timers.get(code))
    timers.set(
      code,
      setTimeout(() => drop(code), DISPLAY_MS),
    )
  }

  function showGains(snapshot) {
    if (snapshot.offline || globalThis.document?.hidden) {
      clearGains()
      return
    }
    // 仅使用服务器本次结算的增量，已含多收、发现和精华。不能用背包差额或累计回执推算。
    const nextCodes = Object.entries(snapshot.workGains || {}).filter(([code, qty]) => code && Number.isSafeInteger(qty) && qty > 0)
    if (!nextCodes.length) return
    const byCode = new Map(items.value.map((row) => [row.code, row]))
    for (const [code, qty] of nextCodes) {
      const current = byCode.get(code)
      const extraYield = (current?.extraYield || 0) + (snapshot.extraYield?.[code] || 0)
      byCode.set(
        code,
        current ? { ...current, qty: current.qty + qty, extraYield } : { id: ++serial, code, qty, duration: DISPLAY_MS, extraYield },
      )
      arm(code)
    }
    items.value = [...byCode.values()]
  }

  onScopeDispose(clearGains)
  const workGains = computed(() => items.value.map((row) => ({ ...row, name: nameOf(row.code) || row.code })))
  return { workGains, showGains, clearGains }
}
