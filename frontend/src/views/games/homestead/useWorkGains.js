import { computed, onScopeDispose, shallowRef } from 'vue'

// 一次只显示一种，窄屏也能读全件数。同批的精华、拆解材料依次显示。
// 对账比动画更密时，只合并待显示的同名物品，不改正在展示的件数。
const DISPLAY_MS = 1450

export function useWorkGains(nameOf) {
  const active = shallowRef(null)
  const pending = new Map()
  let serial = 0
  let timer

  function clearGains() {
    clearTimeout(timer)
    pending.clear()
    active.value = null
  }

  function next() {
    if (!pending.size) {
      active.value = null
      return
    }
    const [code, qty] = pending.entries().next().value
    pending.delete(code)
    active.value = { id: ++serial, code, qty, duration: DISPLAY_MS }
    timer = setTimeout(next, DISPLAY_MS)
  }

  function showGains(snapshot) {
    if (snapshot.offline || globalThis.document?.hidden) {
      clearGains()
      return
    }
    // 仅使用服务器本次结算的增量，已含多收、发现和精华。不能用背包差额或累计回执推算。
    for (const [code, qty] of Object.entries(snapshot.workGains || {})) {
      if (code && Number.isSafeInteger(qty) && qty > 0) pending.set(code, (pending.get(code) || 0) + qty)
    }
    if (!active.value && pending.size) next()
  }

  onScopeDispose(clearGains)
  const workGain = computed(() => {
    const row = active.value
    return row && { ...row, name: nameOf(row.code) || row.code }
  })
  return { workGain, showGains, clearGains }
}
