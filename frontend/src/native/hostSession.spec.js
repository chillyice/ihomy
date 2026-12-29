import { afterEach, describe, expect, it, vi } from 'vitest'

const applePage = (postMessage) => ({ webkit: { messageHandlers: { ihomyHost: { postMessage } } } })
const snapshot = { accessToken: 'short-lived', user: { id: 2, familyId: 7 }, appearance: { theme: 'warm', mode: 'dusk' } }
async function openPage(page, top = page) {
  vi.stubGlobal('window', Object.assign(page, { top }))
  return import('./hostSession')
}

afterEach(() => {
  vi.unstubAllGlobals()
  vi.resetModules()
  vi.useRealTimers()
})

describe('原生容器主框架会话', () => {
  it('浏览器和子框架不调用宿主', async () => {
    const post = vi.fn()
    expect((await openPage({})).isHostedPage).toBe(false)
    vi.resetModules()
    const host = await openPage(applePage(post), {})
    expect(await host.hostSession('open')).toBeNull()
    expect(post).not.toHaveBeenCalled()
  })

  it('宿主标记先出现，晚到的 Android 桥仍要完成本次 open', async () => {
    vi.useFakeTimers()
    const page = { navigator: { userAgent: 'Android WebView IhomyHost/1' } }
    const host = await openPage(page)
    expect(host.isHostedPage).toBe(true)
    const opening = host.hostSession('open')
    await vi.advanceTimersByTimeAsync(200)
    page.ihomyHost = { postMessage: vi.fn() }
    await vi.advanceTimersByTimeAsync(50)
    expect(JSON.parse(page.ihomyHost.postMessage.mock.calls[0][0])).toEqual({ id: 1, action: 'open', sentToken: '' })
    page.ihomyHost.onmessage({ data: JSON.stringify({ ...snapshot, id: 1 }) })
    expect(await opening).toMatchObject(snapshot)
    expect(vi.getTimerCount()).toBe(0)
  })

  it('单凭宿主标记不能取得身份，无桥时停在重试流程，子框架不接管', async () => {
    vi.useFakeTimers()
    const page = { navigator: { userAgent: 'AppleWebKit IhomyHost/1' } }
    const host = await openPage(page)
    expect(host.isHostedPage).toBe(true)
    const pending = expect(host.hostSession('open')).rejects.toThrow('unavailable')
    await vi.advanceTimersByTimeAsync(1000)
    await pending
    vi.resetModules()
    expect((await openPage({ ...page }, {})).isHostedPage).toBe(false)
  })

  it('退出具体游戏交给原生，房间、管理和旧端仍保留 Web 导航', async () => {
    const post = vi.fn().mockResolvedValueOnce({ handled: true }).mockResolvedValueOnce({ handled: false })
    const { allowHostedRoute } = await openPage(applePage(post))
    const from = { path: '/games/2048' }
    const lobby = { path: '/games', query: { category: 'PUZZLE' } }
    expect(await allowHostedRoute({ name: 'Login' }, from)).toBe(false)
    expect(await allowHostedRoute({ path: '/games/room/1' }, from)).toBe(true)
    expect(await allowHostedRoute({ path: '/games', query: { manage: '1' } }, from)).toBe(true)
    expect(await allowHostedRoute(lobby, { path: '/' })).toBe(true)
    expect(post).not.toHaveBeenCalled()
    expect(await allowHostedRoute(lobby, from)).toBe(false)
    expect(post).toHaveBeenCalledWith({ id: 1, action: 'back', sentToken: '' })
    expect(await allowHostedRoute(lobby, from)).toBe(true)
  })

  it('WK 直接收发对象，续期带上被拒绝的访问令牌', async () => {
    const post = vi.fn().mockResolvedValue(snapshot)
    const { hostSession } = await openPage(applePage(post))
    expect(await hostSession('refresh', 'old')).toEqual(snapshot)
    expect(post).toHaveBeenCalledWith({ id: 1, action: 'refresh', sentToken: 'old' })
    expect(await hostSession('logout', 'short-lived')).toBeNull()
  })

  it('返回只认明确的宿主应答，旧版会话快照不能当成操作成功', async () => {
    const post = vi.fn().mockResolvedValueOnce(snapshot).mockResolvedValueOnce({ handled: true })
    const { hostSession } = await openPage(applePage(post))
    expect(await hostSession('back')).toBe(false)
    expect(await hostSession('back')).toBe(true)
    expect(post).toHaveBeenLastCalledWith({ id: 2, action: 'back', sentToken: '' })
  })

  it('Android 只给对应的返回请求发送无凭证回执', async () => {
    const channel = { postMessage: vi.fn() }
    const { hostSession } = await openPage({ ihomyHost: channel })
    const result = hostSession('back')
    channel.onmessage({ data: JSON.stringify({ id: 1, handled: true }) })
    expect(await result).toBe(true)
    expect(JSON.parse(channel.postMessage.mock.calls[0][0])).toEqual({ id: 1, action: 'back', sentToken: '' })
  })

  it('Android 乱序应答只能命中对应调用，忽略损坏消息与过期应答', async () => {
    const channel = { postMessage: vi.fn() }
    const { hostSession } = await openPage({ ihomyHost: channel })
    const first = hostSession('open')
    const second = hostSession('refresh', 'old')
    channel.onmessage({ data: '{' })
    channel.onmessage({ data: JSON.stringify({ ...snapshot, id: 2 }) })
    channel.onmessage({ data: JSON.stringify({ ...snapshot, id: 1, accessToken: 'first' }) })
    expect((await first).accessToken).toBe('first')
    expect((await second).accessToken).toBe(snapshot.accessToken)
    expect(JSON.parse(channel.postMessage.mock.calls[1][0]).sentToken).toBe('old')
  })

  it('身份不完整和无响应时拒绝访问', async () => {
    vi.useFakeTimers()
    const host = await openPage(
      applePage(
        vi
          .fn()
          .mockResolvedValueOnce({ user: {} })
          .mockReturnValue(new Promise(() => {})),
      ),
    )
    await expect(host.hostSession('open')).rejects.toThrow('unavailable')
    const pending = expect(host.hostSession('open')).rejects.toThrow('timed out')
    await vi.advanceTimersByTimeAsync(20000)
    await pending
    expect(vi.getTimerCount()).toBe(0)
  })
})
