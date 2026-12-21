import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

const mocks = vi.hoisted(() => ({
  webInfo: vi.fn(),
  webReady: vi.fn(),
  stageWeb: vi.fn(),
  get: vi.fn(),
  listen: vi.fn(),
  ios: vi.fn(),
  shell: vi.fn(),
  page: vi.fn(),
}))
vi.mock('@capacitor/app', () => ({ App: { addListener: mocks.listen } }))
vi.mock('@capacitor/core', () => ({
  registerPlugin: (name) => (name === 'IhomyUpdater' ? mocks : null),
  CapacitorHttp: { get: mocks.get },
}))
vi.mock('@/utils/platform', () => ({ isIOSApp: mocks.ios, getWebVersion: mocks.page }))
vi.mock('./version', () => ({ getAppVersion: mocks.shell }))

const manifest = { version: 'V18.4', minShell: 'V18.2', minIOS: 'V18.3', sha256: 'a'.repeat(64), size: 36879, signature: 'signed' }
const info = { signedUpdates: true, version: '', pendingVersion: '', failedVersion: '' }
const minute = 60000
const hour = 3600000

beforeEach(() => {
  vi.resetModules()
  vi.resetAllMocks()
  vi.useFakeTimers()
  vi.setSystemTime(new Date('2026-12-18T10:00:00Z'))
  const storage = new Map()
  vi.stubGlobal('localStorage', { getItem: (key) => storage.get(key) ?? null, setItem: (key, value) => storage.set(key, value) })
  vi.stubGlobal('navigator', { onLine: true })
  mocks.ios.mockReturnValue(true)
  mocks.shell.mockResolvedValue('18.3')
  mocks.page.mockReturnValue('V18.3')
  mocks.listen.mockResolvedValue({})
  mocks.webInfo.mockResolvedValue(info)
  mocks.webReady.mockResolvedValue({ ok: true })
  mocks.stageWeb.mockResolvedValue({ pendingVersion: manifest.version })
  mocks.get.mockResolvedValue({ status: 200, data: manifest })
})

afterEach(() => {
  vi.unstubAllGlobals()
  vi.useRealTimers()
})

describe('原生客户端共用页面包', () => {
  it('首屏先确认运行版本，再匿名获取固定清单，仅将签名字段传给原生', async () => {
    const { webPainted, webUpdateState } = await import('./webUpdate')
    mocks.get.mockResolvedValue({ status: 200, data: JSON.stringify({ ...manifest, url: 'https://other.invalid/', notes: 'test' }) })
    expect(await webPainted()).toBe('pending')
    expect(mocks.webReady).toHaveBeenCalledWith({ version: 'V18.3' })
    expect(mocks.webReady).toHaveBeenCalledBefore(mocks.get)
    const request = mocks.get.mock.calls[0][0]
    expect(request.url).toBe('https://ihomy.top/files/app/web/latest.json?t=' + Date.now())
    expect(request.headers).not.toHaveProperty('Authorization')
    expect(request.headers.Cookie).toBe('')
    expect(request.disableRedirects).toBe(true)
    expect(mocks.stageWeb).toHaveBeenCalledWith(manifest)
    expect(webUpdateState).toMatchObject({ checking: false, downloading: false, pendingVersion: 'V18.4' })
    expect(mocks.page()).toBe('V18.3')
  })

  it('关掉自动检查也确认首屏，未联网不拉取，恢复后可以手动检查', async () => {
    localStorage.setItem('ihomy:web:autoUpdate', '0')
    const { webPainted, checkWebUpdate } = await import('./webUpdate')
    navigator.onLine = false
    await webPainted()
    expect(mocks.webReady).toHaveBeenCalledOnce()
    navigator.onLine = true
    await checkWebUpdate()
    expect(mocks.get).not.toHaveBeenCalled()
    expect(await checkWebUpdate(true)).toBe('pending')
    expect(mocks.stageWeb).toHaveBeenCalledOnce()
  })

  it('进入后台时不拉取，回前台的检查和启动共用小时节流，手动检查绕过节流', async () => {
    const { webPainted, checkWebUpdate } = await import('./webUpdate')
    mocks.get.mockResolvedValue({ status: 404 })
    await webPainted()
    const listener = mocks.listen.mock.calls[0][1]
    listener({ isActive: true })
    expect(mocks.get).toHaveBeenCalledOnce()
    vi.advanceTimersByTime(hour)
    listener({ isActive: false })
    expect(mocks.get).toHaveBeenCalledOnce()
    listener({ isActive: true })
    expect(await checkWebUpdate()).toBe('latest')
    expect(mocks.get).toHaveBeenCalledTimes(2)
    await checkWebUpdate(true)
    expect(mocks.get).toHaveBeenCalledTimes(3)
  })

  it('清单请求失败后只在一分钟后回到前台时重试，成功后恢复一小时节流', async () => {
    const { webPainted, checkWebUpdate } = await import('./webUpdate')
    mocks.get.mockRejectedValueOnce(new Error('offline'))
    expect(await webPainted()).toBe('unavailable')
    const listener = mocks.listen.mock.calls[0][1]
    vi.advanceTimersByTime(minute - 1)
    listener({ isActive: true })
    vi.advanceTimersByTime(1)
    listener({ isActive: false })
    expect(mocks.get).toHaveBeenCalledOnce()
    listener({ isActive: true })
    expect(await checkWebUpdate()).toBe('pending')
    expect(mocks.get).toHaveBeenCalledTimes(2)
    vi.advanceTimersByTime(hour - 1)
    expect(await checkWebUpdate()).toBe('disabled')
    vi.advanceTimersByTime(1)
    mocks.webInfo.mockResolvedValue({ ...info, pendingVersion: manifest.version })
    expect(await checkWebUpdate()).toBe('pending')
    expect(mocks.get).toHaveBeenCalledTimes(3)
    expect(mocks.stageWeb).toHaveBeenCalledOnce()
  })

  it('未完成暂存时被结束进程，下一次冷启动只受一分钟限制', async () => {
    const first = await import('./webUpdate')
    mocks.stageWeb.mockImplementationOnce(() => new Promise(() => {}))
    void first.webPainted()
    await vi.waitFor(() => expect(mocks.stageWeb).toHaveBeenCalledOnce())
    vi.resetModules()
    const second = await import('./webUpdate')
    expect(await second.webPainted()).toBe('disabled')
    vi.advanceTimersByTime(minute)
    vi.resetModules()
    const third = await import('./webUpdate')
    expect(await third.webPainted()).toBe('pending')
    expect(mocks.stageWeb).toHaveBeenCalledTimes(2)
  })

  it('慢下载在失败或未返回待启动版本时，从结束时再等一分钟', async () => {
    const { webPainted, checkWebUpdate } = await import('./webUpdate')
    mocks.stageWeb
      .mockImplementationOnce(async () => {
        vi.advanceTimersByTime(2 * minute)
        throw new Error('download-failed')
      })
      .mockResolvedValueOnce({ pendingVersion: '' })
    expect(await webPainted()).toBe('unavailable')
    expect(await checkWebUpdate()).toBe('disabled')
    vi.advanceTimersByTime(minute)
    expect(await checkWebUpdate()).toBe('unavailable')
    vi.advanceTimersByTime(minute)
    expect(await checkWebUpdate()).toBe('pending')
    expect(mocks.stageWeb).toHaveBeenCalledTimes(3)
  })

  it.each([
    { code: 'invalid-signature' },
    new Error('bad-signature'),
    new Error('checksum-mismatch'),
    new Error('extract-failed'),
    new Error('bad-entry'),
  ])('原生拒绝更新包 %o 后仍按小时自动检查，手动检查不受影响', async (error) => {
    const { webPainted, checkWebUpdate } = await import('./webUpdate')
    mocks.stageWeb.mockRejectedValueOnce(error)
    expect(await webPainted()).toBe('unavailable')
    vi.advanceTimersByTime(hour - 1)
    expect(await checkWebUpdate()).toBe('disabled')
    expect(mocks.stageWeb).toHaveBeenCalledOnce()
    expect(await checkWebUpdate(true)).toBe('pending')
  })

  it('手动检查加入在途请求，关掉自动检查后不会发起新下载', async () => {
    const { webPainted, setWebAutoUpdate, checkWebUpdate } = await import('./webUpdate')
    mocks.get.mockImplementationOnce(async () => {
      setWebAutoUpdate(false)
      return { status: 200, data: manifest }
    })
    expect(await webPainted()).toBe('disabled')
    expect(mocks.stageWeb).not.toHaveBeenCalled()
    setWebAutoUpdate(true)
    vi.advanceTimersByTime(hour)
    await Promise.all([checkWebUpdate(), checkWebUpdate(true), checkWebUpdate(true)])
    expect(mocks.stageWeb).toHaveBeenCalledOnce()
  })

  it.each([
    [true, '18.2', 'V18.2', 'requiresShell'],
    [false, 'V18.2', 'V18.2', 'pending'],
    [false, 'V18.1', 'V18.2', 'requiresShell'],
    [true, '18.3', 'V18.4', 'latest'],
    [false, 'V18.3', 'V18.5', 'latest'],
    [true, 'unknown', 'V18.3', 'unavailable'],
  ])('iOS=%s 在客户端 %s、页面 %s 下返回 %s', async (ios, shell, page, expected) => {
    const { webPainted } = await import('./webUpdate')
    mocks.ios.mockReturnValue(ios)
    mocks.shell.mockResolvedValue(shell)
    mocks.page.mockReturnValue(page)
    expect(await webPainted()).toBe(expected)
    expect(mocks.stageWeb).toHaveBeenCalledTimes(expected === 'pending' ? 1 : 0)
  })

  it.each([
    [{ pendingVersion: 'V18.4' }, 'pending'],
    [{ pendingVersion: 'V18.5' }, 'pending'],
    [{ failedVersion: 'V18.4' }, 'rolledBack'],
  ])('不重复下载已暂存或启动失败的版本 %o', async (state, expected) => {
    const { webPainted, checkWebUpdate } = await import('./webUpdate')
    mocks.webInfo.mockResolvedValue({ ...info, ...state })
    expect(await webPainted()).toBe(expected)
    expect(await checkWebUpdate(true)).toBe(expected)
    expect(mocks.stageWeb).not.toHaveBeenCalled()
  })

  it.each([{ minIOS: '' }, { signature: '' }, { version: '../' }, { sha256: 'abc' }, { size: -10 }])('忽略错误清单 %o', async (fields) => {
    const { webPainted, checkWebUpdate } = await import('./webUpdate')
    mocks.get.mockResolvedValue({ status: 200, data: { ...manifest, ...fields } })
    expect(await webPainted()).toBe('unavailable')
    vi.advanceTimersByTime(minute)
    expect(await checkWebUpdate()).toBe('disabled')
    expect(mocks.stageWeb).not.toHaveBeenCalled()
  })

  it('试用未确认或旧版壳不支持签名包时，不检查更新', async () => {
    const { webPainted } = await import('./webUpdate')
    mocks.webReady.mockResolvedValueOnce({ ok: false })
    await webPainted()
    mocks.webInfo.mockResolvedValue({ version: 'V18.0' })
    await webPainted()
    expect(mocks.listen).not.toHaveBeenCalled()
    expect(mocks.get).not.toHaveBeenCalled()
  })

  it.each([
    ['invalid-signature', 'verification'],
    ['checksum-mismatch', 'verification'],
    ['extract-failed', 'archive'],
    ['invalid-manifest', 'manifest'],
    ['download-failed', 'download'],
  ])('手动检查显示 %s 对应的阶段，重试成功后清除', async (code, issue) => {
    const { webPainted, webUpdateState, checkWebUpdate } = await import('./webUpdate')
    mocks.get.mockRejectedValueOnce(new Error('private-details'))
    expect(await webPainted()).toBe('unavailable')
    expect(webUpdateState.issue).toBe('check')
    mocks.stageWeb.mockRejectedValueOnce({ code, message: 'private-details' })
    expect(await checkWebUpdate(true)).toBe('unavailable')
    expect(webUpdateState.issue).toBe(issue)
    expect(await checkWebUpdate(true)).toBe('pending')
    expect(webUpdateState.issue).toBe('')
  })

  it('网络出错或原生验签拒绝时，不标记待启动，也不改变现有页面', async () => {
    const { webPainted, webUpdateState, checkWebUpdate } = await import('./webUpdate')
    mocks.get.mockRejectedValueOnce(new Error('offline'))
    expect(await webPainted()).toBe('unavailable')
    mocks.stageWeb.mockRejectedValueOnce(new Error('invalid-signature'))
    expect(await checkWebUpdate(true)).toBe('unavailable')
    expect(webUpdateState).toMatchObject({ pendingVersion: '', checking: false, downloading: false })
  })
})
