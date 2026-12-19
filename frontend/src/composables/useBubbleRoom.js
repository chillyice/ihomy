import { computed, onScopeDispose, ref, shallowReactive, watch } from 'vue'
import { useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { roomApi } from '@/api'
import { useChatStore } from '@/stores/chat'
import { ElMessage } from '@/utils/overlayFeedback'
import { rememberRoomGame } from '@/utils/gameRoom'
import { createGame, MAX_ANGLE, shoot } from '@/utils/games/bubbleEngine'
import { useGameRoomPlay } from './useGameRoomPlay'

const CODE = 'game_bubble'

// 联机局有发数上限。只同步本局已确认的发射序列，接收方用同一引擎还原盘面、分数和动画。
function advance(state, move) {
  if (!Array.isArray(move) || move.length !== 4 || state.status !== 'playing') return null
  const [angle, swap, bomb, shooterId] = move
  if (!Number.isFinite(angle) || Math.abs(angle) > MAX_ANGLE || !Number.isSafeInteger(shooterId)) return null
  if (typeof swap !== 'boolean' || typeof bomb !== 'boolean' || (bomb && state.charge !== 100)) return null
  const result = shoot(state, { angle, swap, bomb })
  return result && { ...result, shooterId }
}

export function useBubbleRoom({ onState }) {
  const router = useRouter()
  const { t } = useI18n()
  const chat = useChatStore()
  const play = useGameRoomPlay({ onSignal })
  const opening = ref(false)
  const reportFailed = ref(false)
  const pending = ref(false)
  const synced = ref(false)
  const connected = computed(() => chat.socketStatus === 'open')
  const round = computed(() => (play.roomGameCode === CODE && play.myMember && (play.playing || play.ended) ? play.room.roundToken : null))
  const players = computed(() => play.members.filter((m) => m.role !== 'SPECTATOR'))
  // 合作只有房主的盘面。PK 各人独立操作，观战者看房主。
  const ownerId = computed(() => (play.coop || play.isSpectator ? play.room?.hostId : play.myId))
  const tables = shallowReactive(new Map())
  const current = computed(() => tables.get(ownerId.value))
  const syncing = computed(() => play.active && !play.gone && (!play.room || (play.playing && (!connected.value || !synced.value))))
  const canShoot = computed(
    () =>
      !!round.value &&
      play.playing &&
      !play.gone &&
      !play.isSpectator &&
      !play.myMember.finishedAt &&
      !play.reported &&
      !syncing.value &&
      !pending.value &&
      current.value?.state.status === 'playing',
  )
  const scores = computed(() =>
    players.value
      .map(({ userId, name, score, finishedAt }) => {
        const state = tables.get(userId)?.state
        return { userId, name, score: score ?? state?.score ?? 0, shots: state?.shots ?? 0, finished: !!finishedAt }
      })
      .sort((a, b) => b.score - a.score),
  )

  async function openRoom(mode = 'PK') {
    if (opening.value || play.active) return
    opening.value = true
    try {
      const mine = ((await roomApi.list()) || []).filter(
        (r) => ['WAITING', 'PLAYING'].includes(r.status) && r.members?.some((m) => m.userId === play.myId),
      )
      const existing = mine.find((r) => r.gameCode === CODE)
      const room = existing || (await roomApi.create({ gameCode: CODE, mode }))
      rememberRoomGame(CODE)
      if (existing) ElMessage.info(t('games.embedded.bubble.existingRoom'))
      else if (mine.length) ElMessage.info(t('games.embedded.bubble.otherRoom'))
      await router.push(`/games/room/${room.id}`)
    } catch (e) {
      ElMessage.warning(e?.response?.data?.message || t('games.room.createFailed'))
    } finally {
      opening.value = false
    }
  }

  function goBack() {
    // 房间已经切换游戏时只回大厅，不要误结束新一局。正在交卷时也保留席位。
    if (!round.value || play.gone) return play.exitToLobby()
    if (play.playing && !play.isHost && !play.myMember.finishedAt && !play.reported && !reporting) return play.leave()
    return play.exitToLobby({ aiGame: play.isHost })
  }

  // 数据库的 long 种子可能超过 JS 的安全整数，用完整字符串隔离每一局。
  const storageKey = () => `ihomy:games:bubble:room:${play.myId}`
  const send = (event, data = {}) => play.send(`bubble:${event}`, { ...data, token: round.value })
  const publish = (to) => {
    if (play.myId === ownerId.value && current.value) send('moves', { to, moves: current.value.moves })
  }
  let initial
  let timer
  let lastHost = 0
  let reporting = false

  function install(owner, state, moves, result) {
    tables.set(owner, { state, moves })
    if (owner !== ownerId.value) return
    try {
      localStorage.setItem(storageKey(), JSON.stringify({ token: round.value, owner, moves }))
    } catch {}
    onState(state, result)
  }

  function replay(owner, moves) {
    if (!Array.isArray(moves) || moves.length > initial.limit) return false
    const previous = tables.get(owner)
    if (previous && moves.length <= previous.moves.length) return moves.length === previous.moves.length
    // 常规更新只演算新的一发。重新入场或丢包后一次追到最新，不补播过期动画。
    const append =
      previous && previous.moves.every((m, i) => Array.isArray(moves[i]) && moves[i].length === 4 && m.every((v, j) => moves[i][j] === v))
    let state = append ? previous.state : initial
    let result = null
    for (let i = state.shots; i < moves.length; i++) {
      if (!play.coop && moves[i]?.[3] !== owner) return false
      result = advance(state, moves[i])
      if (!result) return false
      state = result.state
    }
    install(owner, state, moves, append && moves.length === previous.moves.length + 1 ? result : null)
    return true
  }

  async function retryReport() {
    if (reporting || !round.value || !play.playing || play.myId !== ownerId.value || play.reported || play.myMember.finishedAt) return
    const state = current.value?.state
    if (!state || state.status === 'playing') return
    const token = round.value
    reporting = true
    reportFailed.value = false
    try {
      const room = await roomApi.finish(play.roomId, state.score, { roundToken: token })
      if (token !== round.value) return
      play.finishResult = room
      play.reported = true
    } catch {
      if (token === round.value && play.playing && !play.myMember.finishedAt) reportFailed.value = true
    } finally {
      reporting = false
    }
    // 处理 WS 与 HTTP 的先后差异，也覆盖服务端已收分但响应丢失的情况。
    await play.load({ silent: true })
  }

  function commit(move) {
    const { state, moves } = current.value
    const result = advance(state, move)
    if (!result) return false
    install(play.myId, result.state, [...moves, move], result)
    publish()
    if (result.state.status !== 'playing') retryReport()
    return true
  }

  function fire({ angle, swap = false, bomb = false }) {
    if (!canShoot.value) return false
    if (play.myId === ownerId.value) return commit([angle, swap, bomb, play.myId])
    pending.value = true
    const sent = send('fire', { to: ownerId.value, revision: current.value.moves.length, angle, swap, bomb })
    if (!sent) pending.value = false
    return sent
  }

  function onSignal(data) {
    if (
      !round.value ||
      data.token !== round.value ||
      !initial ||
      data.from === play.myId ||
      !play.members.some((m) => m.userId === data.from)
    )
      return
    if (data.event === 'bubble:sync') {
      publish(data.from)
      return
    }
    if (!players.value.some((m) => m.userId === data.from)) return
    if (data.event === 'bubble:fire' && play.coop && play.isHost && play.playing) {
      // 同一发只采纳先到的一个操作。并发或过期请求只补发最新局面。
      if (data.revision !== current.value.moves.length || !commit([data.angle, data.swap, data.bomb, data.from])) publish(data.from)
      return
    }
    if (data.event !== 'bubble:moves' || (play.coop && data.from !== play.room.hostId)) return
    if (replay(data.from, data.moves) && data.from === ownerId.value) {
      lastHost = Date.now()
      synced.value = true
      pending.value = false
    }
  }

  function sync() {
    if (!connected.value || !round.value) return
    if (play.myId === ownerId.value) publish()
    if (!play.coop) send('sync')
    else if (!play.isHost) send('sync', { to: play.room.hostId })
  }

  watch(
    [round, () => play.myMember?.role],
    ([token]) => {
      clearInterval(timer)
      tables.clear()
      initial = null
      synced.value = pending.value = reportFailed.value = false
      lastHost = 0
      if (!token) return
      play.reported = !!play.myMember.finishedAt
      // 合作从中后段关卡中抽取一个；PK 共享同一开局和弹序。
      const seed = Number(token.slice(-9))
      initial = createGame({ mode: play.coop ? 'story' : 'duel', level: play.coop ? 5 + (seed % 6) : 1, seed })
      const owner = ownerId.value
      // 房主和独立 PK 玩家恢复自己的进度。合作访客重进时由房主提供当前盘面。
      if (owner === play.myId || play.ended) {
        try {
          const saved = JSON.parse(localStorage.getItem(storageKey()))
          if (saved?.token === token && saved.owner === owner) replay(owner, saved.moves)
        } catch {}
      }
      if (!current.value) install(owner, initial, [], null)
      synced.value = owner === play.myId
      sync()
      retryReport()
      if (owner === play.myId) return
      timer = setInterval(() => {
        if (!play.playing || !connected.value) return
        if (Date.now() - lastHost > 10000) synced.value = false
        if (pending.value || Date.now() - lastHost > 5000) send('sync', { to: owner })
      }, 3000)
    },
    { immediate: true },
  )
  watch(connected, async (open) => {
    if (!round.value) return
    if (!open) {
      if (ownerId.value !== play.myId) synced.value = false
      return
    }
    await play.load({ silent: true })
    sync()
    retryReport()
  })
  watch([() => play.myMember?.finishedAt, () => play.ended], ([finished, ended]) => {
    if (finished) play.reported = true
    if (finished || ended) reportFailed.value = false
  })
  onScopeDispose(() => clearInterval(timer))

  return { play, fire, canShoot, openRoom, opening, goBack, scores, syncing, reportFailed, retryReport }
}
