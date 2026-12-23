import { computed, onScopeDispose, shallowRef } from 'vue'

// /state 本身就会结算。写操作和轮询必须按顺序应用，丢掉旧响应会漏掉该笔收获。
export function createWorkSync(readState, applyState) {
  let pending
  async function apply(call) {
    const sent = performance.now()
    const result = await call()
    applyState(result, sent, performance.now())
    return result
  }
  function refresh() {
    if (!pending) {
      pending = apply(readState)
        .catch(() => null)
        .finally(() => {
          pending = null
        })
    }
    return pending
  }
  async function write(call) {
    // 外层 busy 已阻止别的写入和新轮询，先收下到点的这一笔。
    if (pending) await pending
    return apply(call)
  }
  return { refresh, write }
}

// 同一批获取的物品同时列出，同名物品合并件数；每件独立计时消失，互不排队遮挡。
const DISPLAY_MS = 1450

const COINS = '$COINS'
export function useWorkGains(nameOf, coinName) {
  const items = shallowRef([])
  const total = shallowRef([])
  const workSkillXp = shallowRef({})
  function resetTotals() {
    clearGains()
    total.value = []
    workSkillXp.value = {}
  }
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
    for (const [skill, xp] of Object.entries(snapshot.workSkillXp || {})) {
      if (Number.isSafeInteger(xp) && xp > 0) workSkillXp.value = { ...workSkillXp.value, [skill]: (workSkillXp.value[skill] || 0) + xp }
    }
    // 仅使用服务器本次结算的增量，已含多收、发现和精华。不能用背包差额或累计回执推算。
    const nextCodes = Object.entries(snapshot.workGains || {}).filter(([code, qty]) => code && Number.isSafeInteger(qty) && qty > 0)
    // 议价仅计入当次入账。余额差、单独直售与累计回执都可能包含队列外的交易。
    if (Number.isSafeInteger(snapshot.workCoins) && snapshot.workCoins > 0) nextCodes.unshift([COINS, snapshot.workCoins])
    if (!nextCodes.length) return
    // 收货数字暂留一小会儿，累计单保留至本轮队列收工。两者都只读同一笔服务端增量。
    const ledger = new Map(total.value.map((row) => [row.code, row]))
    const byCode = new Map(items.value.map((row) => [row.code, row]))
    for (const [code, qty] of nextCodes) {
      const current = byCode.get(code)
      const extraYield = (current?.extraYield || 0) + (snapshot.extraYield?.[code] || 0)
      byCode.set(
        code,
        current ? { ...current, qty: current.qty + qty, extraYield } : { id: ++serial, code, qty, duration: DISPLAY_MS, extraYield },
      )
      const prior = ledger.get(code)
      ledger.set(code, {
        code,
        qty: (prior?.qty || 0) + qty,
        extraYield: (prior?.extraYield || 0) + (snapshot.extraYield?.[code] || 0),
      })
      arm(code)
    }
    total.value = [...ledger.values()]
    items.value = [...byCode.values()]
  }

  onScopeDispose(resetTotals)
  const named = (row) => (row.code === COINS ? { ...row, money: true, name: coinName() } : { ...row, name: nameOf(row.code) || row.code })
  const workGains = computed(() => items.value.map(named))
  const workTotals = computed(() => total.value.map(named))
  return { workGains, workTotals, workSkillXp, showGains, clearGains, resetTotals }
}
