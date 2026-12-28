import { computed, ref, shallowRef, watch } from 'vue'

// Canvas emits the room, linked walls and their furniture synchronously on one pointer release.
export function planPayload(changes, side, key) {
  const [raw, level] = key.split(':')
  const houseId = Number.isSafeInteger(Number(raw)) ? Number(raw) : raw
  const floor = Number(level)
  const rooms = [],
    furnitures = []
  for (const change of changes) {
    const data = change[side]
    if (change.type === 'room') rooms.push({ id: change.id, geometry: data })
    else if (change.type === 'furn') furnitures.push({ id: change.id, ...data })
    else throw new Error('Unsupported floor plan change')
  }
  return { houseId, floor, rooms, furnitures }
}

// 每次同房屋事务恰好推进一版。保存和回读之间若还有别人的改动，旧撤销绝不能套用新版本。
export function followsPlanRevision(before, after) {
  if (before == null || after == null) return false
  if (typeof before === 'number' && !Number.isSafeInteger(before)) return false
  if (typeof after === 'number' && !Number.isSafeInteger(after)) return false
  return /^\d+$/.test(before) && /^\d+$/.test(after) && BigInt(after) === BigInt(before) + 1n
}

export function usePlanHistory(planKey, write, reload, revision) {
  const past = ref([])
  const future = ref([])
  const busy = shallowRef(false)
  let batch = null
  let generation = 0

  function clear() {
    generation++
    batch = null
    past.value = []
    future.value = []
  }
  watch(planKey, clear, { flush: 'sync' })

  async function commit(group, side, replay) {
    const key = planKey.value
    const epoch = generation
    busy.value = true
    try {
      // The current gesture is still collecting synchronous save events.
      if (!replay) {
        await Promise.resolve()
        batch = null
      }
      const version = revision?.()
      await write(group, side, key)
      if (epoch !== generation) return false
      if (revision && !followsPlanRevision(version, revision())) {
        clear()
        return true
      }
      if (replay) {
        const undo = side === 'before'
        const source = undo ? past : future
        const destination = undo ? future : past
        destination.value.push(source.value.pop())
        await reload()
      } else {
        remember(group)
      }
      return true
    } catch {
      // A lost response can also mean the transaction committed. Re-read authoritative state.
      if (epoch === generation) {
        clear()
        await reload(true)
      }
      return false
    } finally {
      busy.value = false
    }
  }

  // A marker can also be saved atomically with a metadata edit in the item dialog.
  function remember(group) {
    if (!group.length) return
    future.value = []
    past.value.push(group)
    if (past.value.length > 50) past.value.shift()
  }
  function record(changes) {
    if (!changes.length) return false
    if (batch) {
      batch.changes.push(...changes)
      return batch.done
    }
    // Editing controls are inert for the duration of a request. Don't queue stale positions.
    if (busy.value) return false
    const group = [...changes]
    batch = { changes: group, done: commit(group, 'after', false) }
    return batch.done
  }

  function step(redo) {
    if (busy.value) return false
    const group = (redo ? future : past).value.at(-1)
    if (!group) return false
    return commit(group, redo ? 'after' : 'before', true)
  }
  return {
    record,
    remember,
    step,
    clear,
    busy,
    canUndo: computed(() => !!past.value.length),
    canRedo: computed(() => !!future.value.length),
  }
}
