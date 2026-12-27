import { beforeEach, describe, expect, it, vi } from 'vitest'
import { invalidateFamilies, useAudience } from './useAudience'

const { get, shareDefaults, user } = vi.hoisted(() => ({
  get: vi.fn(),
  shareDefaults: vi.fn(),
  user: { isLoggedIn: true, userInfo: { id: 7, familyId: 1 } },
}))
vi.mock('@/api', () => ({ audienceApi: { get }, familyApi: { shareDefaults } }))
vi.mock('@/stores/user', () => ({ useUserStore: () => user }))

function delayed() {
  let finish
  const promise = new Promise((resolve) => {
    finish = resolve
  })
  return { promise, finish }
}

describe('分享范围请求与当前编辑对象一致', () => {
  beforeEach(() => {
    invalidateFamilies()
    vi.resetAllMocks()
    user.userInfo = { id: 7, familyId: 1 }
    shareDefaults.mockResolvedValue({ families: [{ id: 3 }], targetFamilyIds: [3] })
  })

  it('首个请求晚到不改变第二条已手选的家庭', async () => {
    const panel = useAudience('wish')
    await panel.load(null, 'wish', { applyDefaults: true })
    expect(panel.state.selected).toEqual([3])
    const old = delayed()
    get.mockReturnValueOnce(old.promise).mockResolvedValueOnce({ canShare: true, selectedFamilyIds: [3] })
    const pending = panel.load(10)
    expect(panel.state.loaded).toBe(false)
    await panel.load(11)
    panel.state.selected = []
    old.finish({ canShare: false, selectedFamilyIds: [100] })
    await pending
    expect(panel.state).toMatchObject({ loaded: true, canShare: true, selected: [] })
    expect(get).toHaveBeenLastCalledWith('wish', 11)
  })

  it('上一次编辑请求失败也不会提前放开正在读取的分享面板', async () => {
    const panel = useAudience('album')
    await panel.load()
    const current = delayed()
    get.mockRejectedValueOnce(new Error('old')).mockReturnValueOnce(current.promise)
    const old = panel.load(12)
    const pending = panel.load(13)
    await old
    expect(panel.state.loaded).toBe(false)
    current.finish({ canShare: true, selectedFamilyIds: [42] })
    await pending
    expect(panel.state.selected).toEqual([42])
  })

  it('同家庭换成员时忽略旧清单，不将旧响应写入缓存', async () => {
    const previous = delayed()
    shareDefaults.mockReturnValueOnce(previous.promise)
    const panel = useAudience('item')
    const pending = panel.load(14)
    user.userInfo.id++
    previous.finish({ families: [{ id: 8 }], targetFamilyIds: [8] })
    await pending
    expect(get).not.toHaveBeenCalled()
    expect(panel.state).toMatchObject({ canShare: false, selected: [], families: [] })
    await panel.load(null, 'item', { applyDefaults: true })
    expect(panel.state.selected).toEqual([3])
    user.userInfo.id++
    await panel.load()
    expect(shareDefaults).toHaveBeenCalledTimes(3)
  })

  it('保存了新家庭默认值后，早先在途的查询不会让缓存倒退', async () => {
    const previous = delayed()
    shareDefaults.mockReturnValueOnce(previous.promise)
    const panel = useAudience('wish')
    const pending = panel.load(null, 'wish', { applyDefaults: true })
    panel.setFamilies({ families: [{ id: 5 }], targetFamilyIds: [5] })
    previous.finish({ targetFamilyIds: [4] })
    await pending
    const second = useAudience('wish')
    await second.load(null, 'wish', { applyDefaults: true })
    expect(second.state.selected).toEqual([5])
    expect(shareDefaults).toHaveBeenCalledTimes(1)
  })
})
