import { nextTick, reactive } from 'vue'
import { afterEach, expect, it, vi } from 'vitest'
import { installCallActivity } from './callActivity'

const sync = vi.hoisted(() => vi.fn())
const call = reactive({})
const user = reactive({})
vi.mock('./call', () => ({ syncCallActivity: sync }))
vi.mock('@/stores/user', () => ({ useUserStore: () => user }))
vi.mock('@/stores/call', () => ({ useCallStore: () => call }))

let stop
afterEach(() => {
  stop()
  sync.mockReset()
})

function start() {
  user.isLoggedIn = true
  Object.assign(call, { status: 'connecting', startedAt: 123, muted: false, isVideo: true, peerName: 'private' })
  stop = installCallActivity()
}

it('冷启动清理，接通才显示，不传姓名，静音和退出时同步', async () => {
  start()
  await nextTick()
  expect(sync).toHaveBeenCalledWith({ startedAt: 0 })
  call.status = 'active'
  await vi.waitFor(() => expect(sync).toHaveBeenLastCalledWith({ startedAt: 123, video: true, muted: false }))
  call.muted = true
  await vi.waitFor(() => expect(sync).toHaveBeenLastCalledWith({ startedAt: 123, video: true, muted: true }))
  user.isLoggedIn = false
  await vi.waitFor(() => expect(sync).toHaveBeenLastCalledWith({ startedAt: 0 }))
})

it('原生调用失败或挂断发生在更新途中，仍按序结束', async () => {
  sync.mockRejectedValueOnce(new Error('old shell'))
  const update = Promise.withResolvers()
  sync.mockReturnValueOnce(update.promise)
  start()
  call.status = 'active'
  await vi.waitFor(() => expect(sync).toHaveBeenCalledTimes(2))
  call.status = 'ended'
  await nextTick()
  expect(sync).toHaveBeenCalledTimes(2)
  update.resolve()
  await vi.waitFor(() => expect(sync).toHaveBeenCalledTimes(3))
  expect(sync).toHaveBeenLastCalledWith({ startedAt: 0 })
})
