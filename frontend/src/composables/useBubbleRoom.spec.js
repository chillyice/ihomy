import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { effectScope, reactive } from 'vue'
import { useBubbleRoom } from './useBubbleRoom'
import { buildRoomInvitePayload, gameByCode } from '@/utils/chatMsg'
import { roomGame, roomGamePath } from '@/utils/gameRoom'
import { parentPathOf } from '@/utils/navParent'
import { isChildAllowedPath } from '@/utils/displayMode'

const mocks = vi.hoisted(() => ({
  transport: vi.fn(),
  store: vi.fn(),
  api: { list: vi.fn(), create: vi.fn(), finish: vi.fn() },
  push: vi.fn(),
  message: { info: vi.fn(), warning: vi.fn() },
}))
vi.mock('./useGameRoomPlay', () => ({ useGameRoomPlay: mocks.transport }))
vi.mock('@/stores/chat', () => ({ useChatStore: mocks.store }))
vi.mock('@/api', () => ({ roomApi: mocks.api }))
vi.mock('vue-router', () => ({ useRouter: () => ({ push: mocks.push }) }))
vi.mock('vue-i18n', () => ({ useI18n: () => ({ t: (key) => key }) }))
vi.mock('@/utils/overlayFeedback', () => ({ ElMessage: mocks.message }))

const token = '9223372036854775807'
const clients = new Map()

// 复用正式引擎。传输按服务端约定补 from，区分定向/广播，不回发自己，也不缓存断线消息。
function join(id, mode = 'COOP') {
  clients.get(id)?.scope.stop()
  const members = ['HOST', 'PLAYER', 'SPECTATOR'].map((role, i) => ({ userId: i + 1, name: role, role, score: null }))
  const client = {
    scope: effectScope(),
    socket: reactive({ socketStatus: 'open' }),
    updates: vi.fn((state) => (client.state = state)),
  }
  clients.set(id, client)
  mocks.store.mockReturnValue(client.socket)
  mocks.transport.mockImplementation(({ onSignal }) => {
    client.receive = onSignal
    return reactive({
      room: mode && { id: 8, hostId: 1, roundToken: token },
      roomId: 8,
      roomGameCode: mode && 'game_bubble',
      members,
      myId: id,
      myMember: members[id - 1],
      isSpectator: id === 3,
      isHost: id === 1,
      active: !!mode,
      coop: mode === 'COOP',
      playing: !!mode,
      ended: false,
      load: vi.fn(),
      leave: vi.fn(),
      exitToLobby: vi.fn(),
      send(event, data) {
        if (client.socket.socketStatus !== 'open') return false
        for (const [other, peer] of clients) {
          if (other !== id && (!data.to || other === data.to) && peer.socket.socketStatus === 'open') {
            peer.receive({ ...structuredClone(data), event, from: id })
          }
        }
        return true
      },
    })
  })
  client.room = client.scope.run(() => useBubbleRoom({ onState: client.updates }))
  return client
}

function finish(client) {
  for (let i = 0; i < client.state.limit && client.state.status === 'playing'; i++) {
    expect(client.room.fire({ angle: 0 })).toBe(true)
  }
  expect(client.state.status).not.toBe('playing')
}

describe('泡泡龙 · 一起玩', () => {
  beforeEach(() => {
    vi.useFakeTimers()
    vi.resetAllMocks()
    const saved = new Map()
    vi.stubGlobal('localStorage', { getItem: (key) => saved.get(key) || null, setItem: (key, value) => saved.set(key, value) })
    mocks.api.finish.mockResolvedValue({ status: 'FINISHED' })
  })
  afterEach(() => {
    for (const client of clients.values()) client.scope.stop()
    clients.clear()
    vi.useRealTimers()
    vi.unstubAllGlobals()
  })

  it('聊天邀请、大厅游戏和房间路由指向同一款六人游戏', () => {
    const spec = roomGame('game_bubble')
    expect(spec).toMatchObject({ modes: ['PK', 'COOP'], result: 'HIGH_SCORE', maxSeats: 6, ai: false })
    expect(buildRoomInvitePayload(spec.code, 8, 'COOP')).toEqual({ gameCode: spec.code, roomId: 8, mode: 'COOP' })
    expect(gameByCode(spec.code)).toMatchObject({ route: spec.path, nameKey: spec.nameKey })
    expect(roomGamePath(spec.code, 8)).toEqual({ path: '/games/embed/bubble', query: { room: '8' } })
    expect(parentPathOf('/games/embed/bubble?room=8')).toBe('/games/room/8')
    expect(isChildAllowedPath('/games/embed/bubble?room=8')).toBe(true)
    expect(isChildAllowedPath('/games/room/8')).toBe(true)
  })

  it('保留已有房的玩法，单独开合作房时不影响其他游戏，离线不重复开房', async () => {
    const { room } = join(1, null)
    const existing = { id: 2, status: 'PLAYING', mode: 'PK', gameCode: 'game_bubble', members: [{ userId: 1 }] }
    mocks.api.list
      .mockResolvedValueOnce([existing])
      .mockResolvedValueOnce([{ ...existing, gameCode: 'game_tetris' }])
      .mockRejectedValueOnce(new Error())
    mocks.api.create.mockResolvedValue({ id: 3 })
    await room.openRoom('COOP')
    expect(mocks.push).toHaveBeenLastCalledWith('/games/room/2')
    expect(mocks.api.create).not.toHaveBeenCalled()
    await room.openRoom('COOP')
    expect(mocks.push).toHaveBeenLastCalledWith('/games/room/3')
    expect(mocks.api.create).toHaveBeenCalledWith({ gameCode: 'game_bubble', mode: 'COOP' })
    await room.openRoom()
    expect(mocks.api.create).toHaveBeenCalledTimes(1)
    expect(mocks.message.warning).toHaveBeenCalledWith('games.room.createFailed')
    expect(room.opening.value).toBe(false)
  })

  it('房主只采纳当前发的首次合法操作，观战、伪造盘面、无蓄力炸弹和旧局消息无效', () => {
    const host = join(1),
      guest = join(2),
      watcher = join(3)
    expect(watcher.room.canShoot.value).toBe(false)
    expect(watcher.room.fire({ angle: 0 })).toBe(false)
    const attempt = { event: 'bubble:fire', from: 2, token, revision: 0, angle: -0.5, swap: true, bomb: false }
    host.receive({ ...attempt, from: 3 })
    host.receive({ ...attempt, from: 9 })
    host.receive({ ...attempt, angle: Infinity })
    host.receive({ ...attempt, token: 'old' })
    host.receive({ ...attempt, bomb: true })
    expect(host.state.shots).toBe(0)
    expect(guest.room.fire({ angle: -0.5, swap: true })).toBe(true)
    host.receive(attempt)
    host.receive({
      event: 'bubble:moves',
      from: 2,
      token,
      moves: [
        [0, false, false, 1],
        [0, false, false, 1],
      ],
    })
    expect(host.state.shots).toBe(1)
    expect(guest.state).toEqual(host.state)
    expect(watcher.state).toEqual(host.state)
    expect(watcher.updates.mock.lastCall[1]).toMatchObject({ shooterId: 2, action: { angle: -0.5, swap: true, bomb: false } })
    expect(host.room.fire({ angle: 0.1 })).toBe(true)
    expect(guest.state).toEqual(host.state)
    expect(guest.room.canShoot.value).toBe(true)
  })

  it('合作交替三连，房主、访客和观战者收到相同奖励，重连还原总分但不重播特效', () => {
    const host = join(1),
      guest = join(2),
      watcher = join(3)
    host.room.fire({ angle: -0.7 })
    guest.room.fire({ angle: -1 })
    host.room.fire({ angle: -0.9 })
    for (const client of [host, guest, watcher]) {
      expect(client.state).toMatchObject({ shots: 3, score: 268, bestCombo: 3, tidePoints: 50 })
      expect(client.updates.mock.lastCall[1]).toMatchObject({ points: 140, tideBonus: 50 })
    }
    const fresh = join(1)
    expect(fresh.state).toEqual(host.state)
    expect(fresh.updates.mock.lastCall[1]).toBeNull()
  })

  it('合作重连补发漏掉的多发，房主刷新后从本局记录继续', async () => {
    const host = join(1),
      guest = join(2)
    guest.socket.socketStatus = 'closed'
    await vi.advanceTimersByTimeAsync(1)
    expect(guest.room.syncing.value).toBe(true)
    host.room.fire({ angle: 0.4 })
    host.room.fire({ angle: -0.6 })
    expect(guest.state.shots).toBe(0)
    const fresh = join(1)
    expect(fresh.state).toEqual(host.state)
    guest.socket.socketStatus = 'open'
    await vi.advanceTimersByTimeAsync(1)
    expect(guest.state).toEqual(fresh.state)
    expect(guest.updates.mock.lastCall[1]).toBeNull()
    expect(guest.room.syncing.value).toBe(false)
    fresh.socket.socketStatus = 'closed'
    guest.room.fire({ angle: 0.2 })
    expect(guest.room.canShoot.value).toBe(false)
    await vi.advanceTimersByTimeAsync(12000)
    expect(guest.room.syncing.value).toBe(true)
    fresh.socket.socketStatus = 'open'
    await vi.advanceTimersByTimeAsync(1)
    expect(guest.room.canShoot.value).toBe(true)
  })

  it('合作只由房主上报，重复消息和观战者均不能代报', async () => {
    const host = join(1),
      guest = join(2),
      watcher = join(3)
    finish(guest)
    await vi.advanceTimersByTimeAsync(1)
    await guest.room.retryReport()
    await watcher.room.retryReport()
    await host.room.retryReport()
    expect(host.state).toEqual(guest.state)
    expect(watcher.state).toEqual(guest.state)
    expect(mocks.api.finish).toHaveBeenCalledTimes(1)
    expect(mocks.api.finish).toHaveBeenCalledWith(8, host.state.score, { roundToken: token })
  })

  it('PK 重新进入时恢复本人进度，切局重置，切换到其他游戏时返回不会误结束房间', async () => {
    const first = join(2, 'PK')
    first.room.fire({ angle: 0.3 })
    const guest = join(2, 'PK')
    expect(guest.state).toEqual(first.state)
    guest.room.play.room.roundToken = '33445566'
    await vi.advanceTimersByTimeAsync(1)
    expect(guest.state.shots).toBe(0)
    guest.room.goBack()
    expect(guest.room.play.leave).toHaveBeenCalledOnce()
    const host = join(1, 'PK')
    host.room.play.roomGameCode = 'game_petlink'
    expect(host.room.canShoot.value).toBe(false)
    host.room.goBack()
    expect(host.room.play.exitToLobby).toHaveBeenCalledWith()
  })

  it('PK 同局独立操作、实时显示进度，断网可重试交卷；只有未交卷访客中途退出才离席', async () => {
    const host = join(1, 'PK'),
      guest = join(2, 'PK'),
      watcher = join(3, 'PK')
    expect(host.state).toEqual(guest.state)
    expect(host.state.mode).toBe('duel')
    host.room.fire({ angle: 0 })
    expect(guest.state.shots).toBe(0)
    expect(watcher.state).toEqual(host.state)
    expect(guest.room.scores.value.find((row) => row.userId === 1).shots).toBe(1)
    expect(guest.room.scores.value).toHaveLength(2)
    host.room.goBack()
    watcher.room.goBack()
    expect(host.room.play.exitToLobby).toHaveBeenCalledWith({ aiGame: true })
    expect(watcher.room.play.leave).toHaveBeenCalledOnce()
    mocks.api.finish.mockRejectedValueOnce(new Error())
    finish(guest)
    await vi.advanceTimersByTimeAsync(1)
    expect(guest.room.reportFailed.value).toBe(true)
    await guest.room.retryReport()
    expect(guest.room.reportFailed.value).toBe(false)
    expect(mocks.api.finish).toHaveBeenCalledTimes(2)
    expect(mocks.api.finish).toHaveBeenLastCalledWith(8, guest.state.score, { roundToken: token })
    expect(guest.room.canShoot.value).toBe(false)
    guest.room.goBack()
    expect(guest.room.play.exitToLobby).toHaveBeenCalledWith({ aiGame: false })
    expect(guest.room.play.leave).not.toHaveBeenCalled()
  })
})
