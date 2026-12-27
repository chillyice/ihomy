import { effectScope, reactive } from 'vue'
import { describe, expect, it, vi } from 'vitest'
import { useBookManager } from './useBookManager'

function panel(fetchList) {
  const props = reactive({ visible: false })
  const scope = effectScope()
  const emit = vi.fn()
  const state = scope.run(() => useBookManager(props, emit, fetchList))
  return { props, scope, emit, ...state }
}

describe('账本管理弹窗', () => {
  it('已保存且列表读取失败时仍刷新月账本，重试只请求列表', async () => {
    const fetch = vi
      .fn()
      .mockResolvedValueOnce({ rows: [] })
      .mockRejectedValueOnce(new Error('offline'))
      .mockResolvedValueOnce({ rows: [{ id: 8 }], accounts: [{ id: 7 }] })
    const p = panel(fetch)
    p.props.visible = true
    await Promise.resolve()
    const result = p.saved()
    expect(p.emit).toHaveBeenCalledWith('saved')
    await result
    expect(p.failed.value).toBe(true)
    expect(p.loading.value).toBe(false)
    await p.load()
    expect(p.emit).toHaveBeenCalledTimes(1)
    expect(p.failed.value).toBe(false)
    expect(p.rows.value).toEqual([{ id: 8 }])
    expect(p.accounts.value).toEqual([{ id: 7 }])
    p.scope.stop()
  })

  it('关闭再打开时旧请求不能覆盖新的账户和列表', async () => {
    const old = Promise.withResolvers()
    const current = Promise.withResolvers()
    const p = panel(vi.fn().mockReturnValueOnce(old.promise).mockReturnValueOnce(current.promise))
    p.props.visible = true
    p.props.visible = false
    p.props.visible = true
    old.resolve({ rows: [{ id: 1 }], accounts: [{ id: 11 }] })
    await old.promise
    expect(p.loading.value).toBe(true)
    expect(p.rows.value).toEqual([])
    expect(p.accounts.value).toEqual([])
    current.resolve({ rows: [{ id: 2 }], accounts: [{ id: 22 }] })
    await current.promise
    expect(p.loading.value).toBe(false)
    expect(p.rows.value).toEqual([{ id: 2 }])
    p.props.visible = false
    expect(p.accounts.value).toEqual([])
    expect(p.rows.value).toEqual([])
    p.scope.stop()
  })
})
