import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createBackAwareRouter } from './browserBack'
import { navigateBack } from '@/utils/appBack'

vi.mock('@/utils/appBack', () => ({ navigateBack: vi.fn() }))
const host = vi.hoisted(() => ({ isHostedPage: false }))
vi.mock('@/native/hostSession', () => host)

// Vue Router 历史适配器的公开契约：pop 时 location/state 已更新；go(n, false) 仅通知浏览器。
function browser(landing, ua = 'iPhone', entries = [{ current: landing, position: 0 }]) {
  const win = new EventTarget()
  Object.assign(win, { navigator: { userAgent: ua }, screen: { width: 390, height: 844 } })
  let index = entries.length - 1
  let state = entries[index]
  const listeners = new Set()
  function move(delta, trigger = true) {
    queueMicrotask(() => {
      if (!entries[index + delta]) return
      index += delta
      const event = new Event('popstate', { cancelable: true })
      Object.assign(event, { state: entries[index], trigger, delta })
      win.dispatchEvent(event)
    })
  }
  const history = {
    get location() {
      return state.current
    },
    get state() {
      return state
    },
    replace(to, data) {
      entries[index] = { ...entries[index], ...data, current: to }
      state = entries[index]
    },
    push(to, data) {
      entries.splice(++index, Infinity, { ...data, current: to, position: index })
      state = entries[index]
    },
    go: move,
    listen(callback) {
      listeners.add(callback)
    },
  }
  win.history = { go: move, back: vi.fn(() => move(-1)) }
  const router = createBackAwareRouter(() => {
    win.addEventListener('popstate', (event) => {
      const previous = state
      state = event.state
      if (event.trigger) for (const listener of listeners) listener(state.current, previous.current, { delta: event.delta })
    })
    return { options: { history }, isReady: () => Promise.resolve() }
  }, win)
  const onNavigate = vi.fn()
  history.listen(onNavigate)
  return { router, history, win, entries, onNavigate }
}

// 让浏览器本次返回及内部位置还原的 popstate 全部落定。
const settled = () => new Promise((resolve) => setTimeout(resolve, 0))

beforeEach(() => {
  host.isHostedPage = false
  navigateBack.mockReset()
})

describe('浏览器的层级返回', () => {
  it('宿主直达游戏时不插入网页首页，系统返回仍由原生栈处理', () => {
    host.isHostedPage = true
    const { entries, history } = browser('/games/2048?room=7')
    expect(entries).toEqual([{ current: '/games/2048?room=7', position: 0 }])
    expect(history.leaveRoot).toBeUndefined()
  })

  it('外链直达时逐级回到首页，根页退出交给浏览器', async () => {
    const { history, win } = browser('/games/sudoku')
    for (const parent of ['/games?category=PUZZLE', '/games', '/home']) {
      navigateBack.mockImplementationOnce(() => history.replace(parent))
      history.go(-1)
      await settled()
      expect(history.location).toBe(parent)
    }
    navigateBack.mockImplementationOnce(() => history.leaveRoot())
    history.go(-1)
    await settled()
    expect(history.state.position).toBe(0)
    expect(win.history.back).toHaveBeenCalledOnce()
  })

  it('跨模块进入时改正返回目标，浏览器前进仍能打开原来的游戏', async () => {
    const { history, onNavigate } = browser('/blog/9')
    history.push('/games/sudoku')
    navigateBack.mockImplementation(() => history.replace('/games?category=PUZZLE'))
    history.go(-1)
    await settled()
    expect(history.location).toBe('/games?category=PUZZLE')
    history.go(1)
    await settled()
    expect(history.location).toBe('/games/sudoku')
    expect(navigateBack).toHaveBeenCalledOnce()
    expect(onNavigate).toHaveBeenCalledOnce()
  })

  it('关闭弹层或取消离开后，活动页面与历史位置都不变', async () => {
    const { history } = browser('/diary/edit/3')
    const position = history.state.position
    history.go(-1)
    await settled()
    expect(navigateBack).toHaveBeenCalledOnce()
    expect(history.location).toBe('/diary/edit/3')
    expect(history.state.position).toBe(position)
  })

  it('刷新时从原有历史创建新路由器，保留入口和逐级返回能力', async () => {
    const previous = browser('/blog')
    previous.history.push('/album/3')
    const historySize = previous.entries.length
    const { history, entries } = browser('/album/3', 'iPhone', previous.entries)
    expect(entries).toHaveLength(historySize)
    navigateBack.mockImplementationOnce(() => history.replace('/album'))
    history.go(-1)
    await settled()
    expect(history.location).toBe('/album')
  })

  it('桌面浏览器工具栏后退同样回到功能上级', async () => {
    const { history } = browser('/blog/9', 'Windows NT')
    history.push('/album/3')
    navigateBack.mockImplementationOnce(() => history.replace('/album'))
    history.go(-1)
    await settled()
    expect(history.location).toBe('/album')
    expect(navigateBack).toHaveBeenCalledOnce()
  })

  it('原生壳保留系统桥接，不重复注册浏览器返回', () => {
    vi.stubGlobal('window', { Capacitor: { isNativePlatform: () => true } })
    try {
      const { history, entries } = browser('/album/3')
      expect(entries).toHaveLength(1)
      expect(history.leaveRoot).toBeUndefined()
    } finally {
      vi.unstubAllGlobals()
    }
  })

  it('窗口目录单独压入同 URL，关闭时两个订阅者都收到一次真实返回', async () => {
    const { history, onNavigate } = browser('/blog/9')
    const onDirectory = vi.fn()
    history.listen(onDirectory)
    history.push('/blog/9', { windowDirectory: true })
    history.go(-1)
    await settled()
    expect(history.state.windowDirectory).toBeUndefined()
    expect(onDirectory).toHaveBeenCalledOnce()
    expect(onNavigate).toHaveBeenCalledOnce()
    expect(navigateBack).not.toHaveBeenCalled()
    navigateBack.mockImplementationOnce(() => history.replace('/blog'))
    history.go(-1)
    await settled()
    expect(history.location).toBe('/blog')
    expect(navigateBack).toHaveBeenCalledOnce()
  })

  it('相册面板返回关闭，浏览器前进恢复同一个相册', async () => {
    const { history, onNavigate } = browser('/album')
    history.push('/album', { ihomy: 'album-panel', albumId: 7 })
    history.go(-1)
    await settled()
    expect(history.state.ihomy).toBeUndefined()
    history.go(1)
    await settled()
    expect(history.state.albumId).toBe(7)
    expect(onNavigate).toHaveBeenCalledTimes(2)
    expect(navigateBack).not.toHaveBeenCalled()
  })
})
