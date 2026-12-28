import { computed, ref, shallowRef, watch } from 'vue'

// Canvas emits the room, linked walls and their furniture synchronously on one pointer release.
export function planPayload(changes, side, key) {
  const [houseId, floor] = key.split(':').map(Number)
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

export function usePlanHistory(planKey, write, reload) {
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
      await write(group, side, key)
      if (epoch !== generation) return false
      if (replay) {
        const undo = side === 'before'
        const source = undo ? past : future
        const destination = undo ? future : past
        destination.value.push(source.value.pop())
        await reload()
      } else {
        future.value = []
        past.value.push(group)
        if (past.value.length > 50) past.value.shift()
      }
      return true
    } catch {
      // A lost response can also mean the transaction committed. Re-read authoritative state.
      if (epoch === generation) {
        clear()
        await reload()
      }
      return false
    } finally {
      busy.value = false
    }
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
  return { record, step, clear, busy, canUndo: computed(() => !!past.value.length), canRedo: computed(() => !!future.value.length) }
}
