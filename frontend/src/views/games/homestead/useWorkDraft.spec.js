import { describe, expect, it } from 'vitest'
import { ref } from 'vue'
import { useWorkDraft } from './useWorkDraft'

function setup() {
  const queue = ref([
    { action: 'A', entryId: 'one', current: true, loadout: 1, times: 10, done: 8 },
    { action: 'A', entryId: 'two', current: false, loadout: 2, times: 5, done: 0 },
  ])
  return { queue, draft: useWorkDraft(ref(''), () => queue.value) }
}

describe('工作弹窗与队列的同一批工作', () => {
  it('回看当前工作随进度更新，手填后保留输入，取消编辑恢复最新余量', () => {
    const { queue, draft } = setup()
    draft.begin('A')
    expect(draft.runTimes.value).toBe('2')
    expect(draft.loadoutIndex.value).toBeNull()
    queue.value[0].done++
    expect(draft.runTimes.value).toBe('1')
    draft.runTimes.value = '8a'
    expect(draft.dirty.value).toBe(true)
    queue.value[0].done = 10
    expect(draft.runTimesValue.value).toBe(8)
    draft.reset()
    expect(draft.dirty.value).toBe(false)
  })
  it('同名后一批接手时拦住旧按钮，不能误改收工对象', () => {
    const { queue, draft } = setup()
    draft.begin('A')
    draft.runTimes.value = '9'
    queue.value.shift()
    expect(draft.expired.value).toBe(true)
    expect(draft.editing.value).toBeUndefined()
    draft.begin('A')
    expect(draft.editing.value.entryId).toBe('two')
    expect(draft.loadoutIndex.value).toBe(2)
    queue.value[0].current = true
    expect(draft.loadoutIndex.value).toBeNull()
  })
  it('新批预填、已有订单和配方回溯互不覆盖', () => {
    const { queue, draft } = setup()
    draft.begin('A', 25, 2)
    expect(draft.appendOnly.value).toBe(true)
    expect(draft.runTimesValue.value).toBe(25)
    draft.edit(draft.existing.value)
    expect(draft.runTimesValue.value).toBe(2)
    draft.runTimes.value = ''
    const order = draft.snapshot()
    draft.begin('B')
    expect(draft.existing.value).toBeUndefined()
    draft.begin('A', 0, null, order)
    expect(draft.dirty.value).toBe(true)
    expect(draft.runTimesValue.value).toBe(0)
    draft.another()
    queue.value = []
    expect(draft.appendOnly.value).toBe(true)
    expect(draft.expired.value).toBe(false)
  })
  it('没有队列时清空上次目标和配装，不修改只读的旧餐饮工单', () => {
    const { queue, draft } = setup()
    draft.begin('A', 99999, 2)
    expect(draft.runTimesValue.value).toBe(9999)
    queue.value = [{ entryId: 'food', action: 'B', foodOrder: {} }]
    draft.begin('B')
    expect(draft.existing.value).toBeUndefined()
    expect(draft.runTimes.value).toBe('')
    expect(draft.loadoutIndex.value).toBeNull()
  })
})
