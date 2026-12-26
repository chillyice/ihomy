import { beforeEach, describe, expect, it, vi } from 'vitest'
import { bookApi, financeApi, loanApi } from '@/api'
import { syncLoanRepays, useNetWorth } from './useLoanRepays'

const user = vi.hoisted(() => ({}))
vi.mock('@/stores/user', () => ({ useUserStore: () => user }))
vi.mock('@/api', () => ({
  loanApi: { list: vi.fn(), netWorth: vi.fn(), syncRepay: vi.fn(), reconcile: vi.fn() },
  bookApi: { accounts: vi.fn() },
  financeApi: { list: vi.fn() },
}))

beforeEach(() => {
  vi.resetAllMocks()
  Object.assign(user, {
    userInfo: { id: 1, familyId: 7 },
    isLoggedIn: true,
    isOwner: false,
    hasPerm: (p) => p === 'loan:view',
    canReadBook: true,
    canWriteBook: true,
  })
})

describe('已保存贷款对账', () => {
  it('同账号同家庭并发请求复用，不上传分期，且不跨家庭复用', async () => {
    loanApi.reconcile.mockResolvedValue({ created: 1 })
    const first = syncLoanRepays()
    const second = syncLoanRepays()
    user.userInfo.familyId = 8
    await Promise.all([first, second, syncLoanRepays()])
    expect(loanApi.reconcile.mock.calls).toEqual([[], []])
    expect(loanApi.list).not.toHaveBeenCalled()
    expect(loanApi.syncRepay).not.toHaveBeenCalled()
  })

  it('只读或未获贷款权限不写', async () => {
    user.canWriteBook = false
    await syncLoanRepays()
    user.canWriteBook = true
    user.hasPerm = () => false
    await syncLoanRepays()
    expect(loanApi.reconcile).not.toHaveBeenCalled()
  })

  it.each([403, 500, 'ECONNABORTED'])('拒绝或超时不双写 %s', async (code) => {
    loanApi.reconcile.mockRejectedValue({ code })
    await expect(syncLoanRepays()).rejects.toEqual({ code })
    expect(loanApi.list).not.toHaveBeenCalled()
    expect(loanApi.syncRepay).not.toHaveBeenCalled()
  })

  it('明确旧接口时按 200 条拆批，合并结果', async () => {
    loanApi.reconcile.mockRejectedValue({ response: { status: 404 } })
    loanApi.list.mockResolvedValue([
      { id: 9, accountId: 6, amount: 20100, rate: 0, months: 201, method: 'EQUAL_PRINCIPAL', firstPayDate: '2000-01-31' },
    ])
    loanApi.syncRepay.mockImplementation(async (items) => ({ created: items.length }))
    await expect(syncLoanRepays()).resolves.toEqual({ created: 201, moved: 0, adjusted: 0 })
    expect(loanApi.syncRepay.mock.calls.map(([items]) => items.length)).toEqual([200, 1])
  })
})

describe('净资产', () => {
  it('切家庭后忽略迟到的旧资产', async () => {
    const { loadAssets, assetCard } = useNetWorth()
    loanApi.netWorth.mockResolvedValue({ available: true, fund: 20, invest: 0, debt: 0, net: 20 })
    const old = loadAssets()
    user.userInfo.familyId = 9
    await old
    expect(assetCard.value).toBeNull()
  })

  it('缺少债务数据或授权时不展示净值', async () => {
    const { loadAssets, assetCard, assetError } = useNetWorth()
    loanApi.netWorth.mockResolvedValueOnce({ available: true, fund: 20, invest: 0, net: 20 })
    await loadAssets()
    expect(assetCard.value).toBeNull()
    user.hasPerm = () => false
    await loadAssets()
    expect(loanApi.netWorth).toHaveBeenCalledTimes(1)
    expect(assetError.value).toBe('book.ledger.netForbidden')
  })

  it('仅旧服务器回退，任意一项失败不展示净值', async () => {
    const { loadAssets, assetCard } = useNetWorth()
    loanApi.netWorth.mockRejectedValue({ code: 404 })
    bookApi.accounts.mockResolvedValue([{ balance: 12.34 }])
    financeApi.list.mockResolvedValue([])
    loanApi.list.mockResolvedValueOnce([]).mockRejectedValueOnce({ code: 403 })
    await loadAssets()
    expect(assetCard.value?.net).toBe(12.34)
    await loadAssets()
    expect(assetCard.value).toBeNull()
  })
})
