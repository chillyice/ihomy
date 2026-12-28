import { computed, ref, watch } from 'vue'

// One pointer release can move a room and several pieces of furniture.
// Collect synchronous emissions as one edit, then persist in gesture order.
export function usePlanHistory(planKey, write, reload) {
  const past = ref([]),
    future = ref([])
  const pending = ref(0),
    replaying = ref(false)
  let batch = null,
    generation = 0,
    tail = Promise.resolve()
  function clear() {
    generation++
    batch = null
    past.value = []
    future.value = []
  }
  watch(planKey, clear, { flush: 'sync' })
  async function apply(changes, side) {
    for (const change of changes) await write(change.type, change.id, change[side])
  }
  const record = (changes) => {
    if (replaying.value || !changes.length) return
    if (batch) {
      batch.push(...changes)
      return tail
    }
    const group = (batch = [...changes])
    const epoch = generation
    pending.value++
    future.value = []
    queueMicrotask(() => {
      if (batch === group) batch = null
    })
    tail = tail.then(async () => {
      try {
        await apply(group, 'after')
        if (epoch !== generation) return false
        past.value.push(group)
        if (past.value.length > 50) past.value.shift()
        return true
      } catch {
        if (epoch === generation) {
          clear()
          await reload()
        }
        return false
      } finally {
        pending.value--
      }
    })
    return tail
  }
  const busy = computed(() => !!pending.value || replaying.value)
  async function step(redo) {
    if (busy.value) return
    const from = redo ? future : past,
      to = redo ? past : future
    const group = from.value.at(-1)
    if (!group) return
    const epoch = generation
    replaying.value = true
    try {
      await apply(group, redo ? 'after' : 'before')
      if (epoch === generation) to.value.push(from.value.pop())
    } catch {
      if (epoch === generation) clear()
    } finally {
      try {
        if (epoch === generation) await reload()
      } finally {
        replaying.value = false
      }
    }
  }
  return {
    record,
    step,
    clear,
    busy,
    replaying,
    canUndo: computed(() => !!past.value.length),
    canRedo: computed(() => !!future.value.length),
  }
}
