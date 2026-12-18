import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

const mocks = vi.hoisted(() => ({ open: vi.fn(), confirm: vi.fn(), warn: vi.fn(), info: vi.fn(), add: vi.fn() }))
vi.mock('@capacitor/app', () => ({ App: { addListener: mocks.add } }))
vi.mock('@capacitor/browser', () => ({ Browser: { open: mocks.open } }))
vi.mock('@/utils/overlayFeedback', () => ({
  ElMessage: { warning: mocks.warn, info: mocks.info },
  ElMessageBox: { confirm: mocks.confirm },
}))
vi.mock('@/i18n', () => ({ default: { global: { t: (key) => key } } }))
vi.mock('./version', () => ({ getAppVersion: () => '18.1' }))

const response = (data) => ({ ok: true, json: async () => data })
const fetchPublic = vi.fn()

beforeEach(() => {
  vi.resetModules()
  vi.resetAllMocks()
  vi.useFakeTimers()
  vi.setSystemTime(new Date('2026-12-18T00:00:00Z'))
  const store = new Map()
  vi.stubGlobal('localStorage', { getItem: (key) => store.get(key) ?? null, setItem: (key, value) => store.set(key, value) })
  vi.stubGlobal('document', { hidden: false })
  vi.stubGlobal('navigator', { onLine: true })
  vi.stubGlobal('fetch', fetchPublic)
  mocks.add.mockResolvedValue({})
})

afterEach(() => {
  vi.unstubAllGlobals()
  vi.useRealTimers()
})

describe('iOS 更新检查', () => {
  it('每日最多自动检查一次，关闭后只允许手动检查，不携带凭证', async () => {
    const { checkIosUpdate, setIosAutoCheck } = await import('./iosUpdate')
    fetchPublic.mockResolvedValue(response({ artifacts: [] }))
    await Promise.all([checkIosUpdate(), checkIosUpdate()])
    await checkIosUpdate()
    expect(fetchPublic).toHaveBeenCalledTimes(1)
    expect(fetchPublic).toHaveBeenCalledWith(
      'https://api.github.com/repos/chillyice/ihomy/actions/artifacts?per_page=30',
      expect.objectContaining({ credentials: 'omit', redirect: 'error', referrerPolicy: 'no-referrer' }),
    )
    expect(mocks.add).toHaveBeenCalledTimes(1)
    vi.advanceTimersByTime(86400000)
    setIosAutoCheck(false)
    await checkIosUpdate()
    expect(fetchPublic).toHaveBeenCalledTimes(1)
    await checkIosUpdate(true)
    expect(fetchPublic).toHaveBeenCalledTimes(2)
    expect(mocks.info).toHaveBeenCalledOnce()
  })

  it('网络失败时只有手动检查会提醒', async () => {
    const { checkIosUpdate } = await import('./iosUpdate')
    fetchPublic.mockRejectedValue(new Error('offline'))
    await checkIosUpdate()
    expect(mocks.warn).not.toHaveBeenCalled()
    await checkIosUpdate(true)
    expect(mocks.warn).toHaveBeenCalledOnce()
    expect(mocks.open).not.toHaveBeenCalled()
  })

  it('发现新版后只有确认查看才会打开浏览器', async () => {
    const { checkIosUpdate } = await import('./iosUpdate')
    const ref = { id: 501, repository_id: 1, head_repository_id: 1, head_branch: 'main', head_sha: 'a'.repeat(40) }
    const artifact = { name: 'ihomy-ios-V18.2-5-resign', expired: false, expires_at: '2026-12-21T00:00:00Z', workflow_run: ref }
    const repo = { full_name: 'chillyice/ihomy' }
    const run = {
      ...ref,
      repository: repo,
      head_repository: repo,
      event: 'push',
      status: 'completed',
      conclusion: 'success',
      path: '.github/workflows/ios-ipa.yml',
      run_number: 5,
    }
    fetchPublic.mockImplementation(async (url) => response(url.endsWith('/runs/501') ? run : { artifacts: [artifact] }))
    mocks.confirm.mockRejectedValueOnce('cancel').mockResolvedValueOnce('confirm')
    await checkIosUpdate()
    expect(mocks.open).not.toHaveBeenCalled()
    await checkIosUpdate(true)
    expect(mocks.open).toHaveBeenCalledOnce()
    expect(mocks.open).toHaveBeenCalledWith({ url: 'https://github.com/chillyice/ihomy/actions/runs/501' })
  })
})
