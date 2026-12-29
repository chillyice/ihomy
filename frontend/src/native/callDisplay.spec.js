import { afterEach, expect, it, vi } from 'vitest'
import { nextTick, reactive } from 'vue'
import { installHostedCallDisplay } from './callDisplay'

const call = reactive({})
const user = reactive({})
vi.mock('@/stores/user', () => ({ useUserStore: () => user }))
vi.mock('@/stores/call', () => ({ useCallStore: () => call }))

function phone() {
  const postMessage = vi.fn()
  const page = { location: { pathname: '/chat' }, addEventListener: vi.fn(), webkit: { messageHandlers: { ihomyHost: { postMessage } } } }
  page.top = page
  return { postMessage, page }
}

let stop
afterEach(() => {
  stop?.()
  stop = undefined
})

it('子框架、非通话页、Android 和普通浏览器不安装', () => {
  const { page, postMessage } = phone()
  expect(installHostedCallDisplay({ ...page })).toBeUndefined()
  page.location.pathname = '/games'
  expect(installHostedCallDisplay(page)).toBeUndefined()
  page.location.pathname = '/chat'
  page.webkit = undefined
  page.ihomyHost = { postMessage }
  expect(installHostedCallDisplay(page)).toBeUndefined()
  expect(postMessage).not.toHaveBeenCalled()
})

it('只传真实通话状态，旧宿主失败不妨碍挂断，离开后停止更新', async () => {
  const { postMessage, page } = phone()
  postMessage.mockRejectedValueOnce(new Error('unsupported'))
  Object.assign(call, { status: 'connecting', startedAt: 123, isVideo: false, muted: false, peerName: 'private' })
  user.isLoggedIn = true
  stop = installHostedCallDisplay(page)
  await nextTick()
  expect(postMessage).toHaveBeenCalledWith({ action: 'callDisplay', startedAt: 0 })
  call.status = 'active'
  await vi.waitFor(() =>
    expect(postMessage).toHaveBeenLastCalledWith({ action: 'callDisplay', startedAt: 123, video: false, muted: false }),
  )
  call.muted = true
  await vi.waitFor(() => expect(postMessage).toHaveBeenLastCalledWith({ action: 'callDisplay', startedAt: 123, video: false, muted: true }))
  user.isLoggedIn = false
  await vi.waitFor(() => expect(postMessage).toHaveBeenCalledTimes(4))
  expect(postMessage).toHaveBeenLastCalledWith({ action: 'callDisplay', startedAt: 0 })
  page.addEventListener.mock.calls[0][1]()
  user.isLoggedIn = true
  await nextTick()
  await nextTick()
  expect(postMessage).toHaveBeenCalledTimes(4)
})
