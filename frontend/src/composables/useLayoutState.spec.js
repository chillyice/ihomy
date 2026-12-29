import { beforeEach, describe, expect, it, vi } from 'vitest'
import { useLayoutState } from './useLayoutState'

const context = vi.hoisted(() => ({ currentRoute: { value: {} }, generation: 1, unmount: null }))
vi.mock('vue', () => ({
  onBeforeUnmount: (cb) => {
    context.unmount = cb
  },
}))
vi.mock('vue-router', () => ({ useRouter: () => context }))
vi.mock('@/stores/app', () => ({ useAppStore: () => context }))

describe('同一路由切换外壳', () => {
  beforeEach(() => {
    context.currentRoute.value = { path: '/library' }
    context.generation = 1
  })

  it('恢复卸载前的筛选和选中项且只消费一次', () => {
    const page = { value: 1 }
    const selected = { value: null }
    expect(useLayoutState({ page, selected })).toBe(false)
    page.value = 4
    selected.value = 17
    context.unmount()
    page.value = 1
    selected.value = null
    expect(useLayoutState({ page, selected })).toBe(true)
    expect([page.value, selected.value]).toEqual([4, 17])
    expect(useLayoutState({ page, selected })).toBe(false)
  })

  it('家庭、账号或分享上下文更新后不恢复', () => {
    useLayoutState({ keyword: { value: 'song' } })
    context.unmount()
    context.generation++
    const keyword = { value: '' }
    expect(useLayoutState({ keyword })).toBe(false)
    expect(keyword.value).toBe('')
  })

  it('同名路由重新打开不使用上一趟的状态', () => {
    useLayoutState({ page: { value: 8 } })
    context.unmount()
    context.currentRoute.value = { path: '/library' }
    expect(useLayoutState({ page: { value: 1 } })).toBe(false)
  })

  it('日历切换日期后再换外壳，只把草稿交给当前页面', () => {
    context.currentRoute.value = { path: '/plan', query: { date: '2026-12-25' } }
    const time = { value: '12:35' }
    useLayoutState({ time }, { followQuery: true })
    context.currentRoute.value = { path: '/plan', query: { date: '2026-12-24' } }
    context.unmount()
    time.value = ''
    expect(useLayoutState({ time }, { followQuery: true })).toBe(true)
    expect(time.value).toBe('12:35')
    context.currentRoute.value = { path: '/tools/almanac' }
    context.unmount()
    expect(useLayoutState({ time })).toBe(false)
  })
})
