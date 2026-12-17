<template>
  <div class="sol-card game-surface" :class="{ 'is-replaying': replaying }" @contextmenu.prevent @dblclick.prevent>
    <div class="sol-toolbar">
      <div class="sol-stats">
        <div class="sol-stat">
          <span class="sol-stat-label">{{ $t('games.freecell.moves') }}</span>
          <b class="sol-stat-value">{{ game.moves }}</b>
        </div>
        <div class="sol-stat">
          <span class="sol-stat-label">{{ $t('games.freecell.best') }}</span>
          <b class="sol-stat-value">{{ best || '—' }}</b>
        </div>
        <div class="sol-stat">
          <span class="sol-stat-label">{{ $t('games.freecell.time') }}</span>
          <b class="sol-stat-value">{{ formatClock(elapsed) }}</b>
        </div>
      </div>
      <div class="sol-actions">
        <el-button size="small" round :disabled="busy" @click="showHint">{{ $t('games.freecell.hint') }}</el-button>
        <el-button v-if="!play.active" size="small" round :disabled="busy || !history.length" @click="undo">{{
          $t('games.freecell.undo')
        }}</el-button>
        <el-button size="small" round :disabled="busy" @click="autoFinishAll">{{ $t('games.freecell.autoFinish') }}</el-button>
      </div>
    </div>

    <div ref="feltEl" class="sol-felt" :style="feltStyle" tabindex="0" role="region" :aria-label="$t('games.freecell.title')">
      <div class="sol-row sol-top sol-top-fc" :style="topStyle">
        <div class="sol-pile-group">
          <div
            v-for="(card, cell) in game.freeCells"
            :key="`free-${cell}`"
            class="sol-slot fc-cell"
            :class="{ 'hint-target': isCellHint(cell) }"
            data-drop="free"
            :data-cell="cell"
          >
            <div
              v-if="card && !isDragged(card)"
              class="sol-cardface"
              :class="[
                cardClass(card),
                {
                  selected: selected && selected.type === 'free' && selected.cell === cell,
                  'hint-source': isFreeHint(cell),
                },
              ]"
              @pointerdown="startDrag({ type: 'free', cell }, $event)"
              @click="onFreeClick(cell)"
            >
              <PlayingCard :card="card" />
            </div>
            <div v-else class="sol-empty fc-free-empty" @click="onFreeClick(cell)">＋</div>
          </div>
        </div>
        <div v-if="topRow.logoW > 0" class="sol-top-logo" aria-hidden="true">
          <IhomyWordmark />
        </div>
        <div class="sol-pile-group">
          <div
            v-for="suit in SUITS"
            :key="suit"
            class="sol-slot"
            :class="{ 'hint-target': isFoundationHint(suit) }"
            data-drop="foundation"
            :data-suit="suit"
          >
            <div
              v-if="foundationTop(suit) && !isDragged(foundationTop(suit))"
              class="sol-cardface"
              :class="[cardClass(foundationTop(suit)), { selected: selected && selected.type === 'foundation' && selected.suit === suit }]"
              @pointerdown="startDrag({ type: 'foundation', suit }, $event)"
              @click="onFoundationClick(suit)"
            >
              <PlayingCard :card="foundationTop(suit)" />
            </div>
            <div v-else class="sol-empty sol-found" @click="onFoundationClick(suit)">{{ SUIT_SYMBOL[suit] }}</div>
          </div>
        </div>
      </div>

      <div class="sol-row sol-tableau">
        <div
          v-for="(pile, pi) in game.tableau"
          :key="pi"
          class="sol-pile"
          :class="{ 'hint-target': isPileHint(pi) }"
          data-drop="tableau"
          :data-pile="pi"
          @click="onPileClick(pi)"
        >
          <div v-if="!pile.length" class="sol-empty"></div>
          <!-- 整列被提起来时在列顶留虚线空位:空位框留在原处,不跟着牌走 -->
          <div v-else-if="isPileLifted(pile)" class="sol-empty sol-lift-empty"></div>
          <div
            v-for="(card, ci) in pile"
            :key="card.id"
            class="sol-cardface"
            :class="[cardClass(card), { selected: isSelected(pi, ci), 'hint-source': isCardHint(pi, ci), 'is-dragged': isDragged(card) }]"
            :style="ci ? { marginTop: margins[pi][ci - 1] } : null"
            @pointerdown="onCardPointerDown(pi, ci, card, $event)"
            @click.stop="onCardClick(pi, ci)"
          >
            <PlayingCard :card="card" />
          </div>
        </div>
      </div>
    </div>

    <Transition name="game-overlay">
      <div v-if="isWon || isLost" class="sol-overlay game-overlay">
        <div class="sol-overlay-card game-overlay-card">
          <div class="sol-overlay-icon">{{ isWon ? '🏆' : '🚫' }}</div>
          <div class="sol-overlay-title">
            {{ isWon ? $t('games.freecell.win') : solvedOut ? $t('games.cards.solveOut') : $t('games.freecell.lose') }}
          </div>
          <div class="sol-overlay-meta">
            {{
              isWon
                ? $t('games.freecell.winMeta', { moves: game.moves })
                : solvedOut
                  ? $t('games.cards.solveOutMeta', { moves: game.moves })
                  : $t('games.freecell.loseMeta', { moves: game.moves })
            }}
          </div>
          <div v-if="rewardMsg" class="sol-overlay-reward">{{ rewardMsg }}</div>
          <div class="sol-overlay-actions">
            <el-button v-if="isLost && history.length" size="small" round @click="undo">{{ $t('games.freecell.undo') }}</el-button>
            <el-button type="primary" size="small" round @click="startNew">{{ $t('games.freecell.newGame') }}</el-button>
          </div>
        </div>
      </div>
    </Transition>

    <div v-if="busy" class="sol-replay-status" aria-live="polite">
      {{ solving ? $t('games.cards.solving') : $t('games.cards.replaying') }}
    </div>

    <CardDragGhost :drag="drag" />
  </div>
</template>

<script setup>
// 自由纸牌(FreeCell):发牌/叠牌/整段搬运上限/自动收纳/提示/无路可走判定全在 utils/games/freecell.js。
// 本组件负责点选与拖动移动、双击自动收纳、撤销快照、计时与最少步数纪录;牌面统一由 PlayingCard 渲染。
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from '@/utils/overlayFeedback'
import { gameApi } from '@/api'
import PlayingCard from '@/components/games/PlayingCard.vue'
import IhomyWordmark from '@/components/IhomyWordmark.vue'
import { useGameRoomPlay } from '@/composables/useGameRoomPlay'
import { cardRoomScore } from '@/utils/gameRoom'
import { seededRng } from '@/utils/games/seededRng'
import { useCardDrag } from '@/composables/useCardDrag'
import { formatClock } from '@/utils/games/gameClock'
import { CARD_RATIO, fitCardWidth, pileSteps } from '@/utils/games/cardLayout'
import {
  COLUMNS,
  STATUS,
  SUITS,
  autoFinish,
  autoMove,
  cardColor,
  cloneState,
  deal,
  findHints,
  isStuck,
  isValidState,
  isWon as isWonState,
  move,
  sourceCards,
} from '@/utils/games/freecell'
import { solveFreeCell } from '@/utils/games/freecellSolver'
import { replayStepDelay, replayWait, verifyReplay } from '@/utils/games/cardReplay'
import CardDragGhost from './CardDragGhost.vue'

const BEST_KEY = 'ihomy:games:freecell:best:v1'
const STATE_KEY = 'ihomy:games:freecell:state:v1'
const MAX_HISTORY = 100
const SUIT_SYMBOL = { S: '♠', H: '♥', D: '♦', C: '♣' }
const DOUBLE_TAP_MS = 320

const { t } = useI18n()

const feltEl = ref(null)
const feltSize = ref({ w: 0, h: 0 })
const play = useGameRoomPlay()
/** 房间模式的同种子发牌 */
let rng = null
const game = ref(deal())
const elapsed = ref(0)
const best = ref(0)
const rewardMsg = ref('')
const selected = ref(null)
const history = ref([])
const hint = ref(null)
/** 破局:求解中 / 回放中 / 本局由破局回放结束(判负) */
const solving = ref(false)
const replaying = ref(false)
const solvedOut = ref(false)
const busy = computed(() => solving.value || replaying.value)
let replayToken = 0

const isWon = computed(() => game.value.status === STATUS.WON)
const isLost = computed(() => game.value.status === STATUS.LOST)
/** 房间 PK 比为「分高者胜」:自由纸牌按步数/用时换算成越高越好的分数 */
const roomScore = computed(() => cardRoomScore(game.value.moves, elapsed.value))
const foundationTop = (suit) => {
  const pile = game.value.foundations[suit]
  return pile && pile.length ? pile[pile.length - 1] : null
}

const cardClass = (card) => ({ red: cardColor(card) === 'red' })
const isSelected = (pile, index) =>
  !!selected.value && selected.value.type === 'tableau' && selected.value.pile === pile && index >= selected.value.index

const isCardHint = (pile, index) => {
  const from = hint.value && hint.value.from
  return !!from && from.type === 'tableau' && from.pile === pile && index >= from.index
}
const isFreeHint = (cell) => {
  const from = hint.value && hint.value.from
  return !!from && from.type === 'free' && from.cell === cell
}
const isCellHint = (cell) => {
  const to = hint.value && hint.value.to
  return !!to && to.type === 'free' && to.cell === cell
}
const isPileHint = (pile) => {
  const to = hint.value && hint.value.to
  return !!to && to.type === 'tableau' && to.pile === pile
}
const isFoundationHint = (suit) => {
  const to = hint.value && hint.value.to
  return !!to && to.type === 'foundation' && to.suit === suit
}

// ---------- 一屏布局:八列,顶部自由格 + 花色堆占一行 ----------
const gap = computed(() => (feltSize.value.w > 0 && feltSize.value.w < 560 ? 4 : 6))
const layout = computed(() =>
  fitCardWidth({
    availW: feltSize.value.w,
    availH: feltSize.value.h,
    columns: COLUMNS,
    gap: gap.value,
    topUnits: CARD_RATIO,
  }),
)
const feltStyle = computed(() => ({
  '--sol-card-w': `${layout.value.cardW}px`,
  '--sol-cols': COLUMNS,
  '--sol-gap': `${gap.value}px`,
}))

// 顶行(自由格 + 花色堆)中间留一段放 ihomy 字标:字标宽度按牌宽取比例,
// 八张顶行牌相应等比缩窄,整行总宽仍与下方八列桌面一致。牌太小(手机竖屏)时不放字标。
const TOP_LOGO_MIN_CARD = 64
const topRow = computed(() => {
  const cardW = layout.value.cardW
  const g = gap.value
  if (cardW < TOP_LOGO_MIN_CARD) return { cardW, logoW: 0 }
  const rowW = COLUMNS * cardW + (COLUMNS - 1) * g
  const logoW = Math.round(Math.min(cardW * 0.82, 88))
  return { cardW: Math.floor((rowW - 8 * g - logoW) / COLUMNS), logoW }
})
const topStyle = computed(() => ({
  '--sol-top-card-w': `${topRow.value.cardW}px`,
  '--sol-logo-w': `${topRow.value.logoW}px`,
}))
const margins = computed(() =>
  game.value.tableau.map((pile) =>
    pileSteps(pile, layout.value.units, layout.value.cardW).map((step) => `-${((CARD_RATIO - step) * 100).toFixed(2)}%`),
  ),
)

let resizeObserver = null
const measureFelt = () => {
  const el = feltEl.value
  if (!el) return
  const cs = getComputedStyle(el)
  const w = el.clientWidth - (parseFloat(cs.paddingLeft) || 0) - (parseFloat(cs.paddingRight) || 0)
  const h = el.clientHeight - (parseFloat(cs.paddingTop) || 0) - (parseFloat(cs.paddingBottom) || 0)
  if (w > 0 && h > 0) feltSize.value = { w, h }
}
const observeFelt = () => {
  if (!feltEl.value || typeof ResizeObserver === 'undefined') return
  resizeObserver = new ResizeObserver(() => measureFelt())
  resizeObserver.observe(feltEl.value)
}

// ---------- 计时与存档 ----------
let timer = null
const startTimer = () => {
  if (timer) return
  timer = setInterval(() => {
    elapsed.value++
    if (elapsed.value % 5 === 0) saveState()
  }, 1000)
}
const stopTimer = () => {
  if (!timer) return
  clearInterval(timer)
  timer = null
}

const loadBest = () => {
  try {
    const n = Number(localStorage.getItem(BEST_KEY))
    best.value = Number.isFinite(n) && n > 0 ? Math.floor(n) : 0
  } catch (e) {
    best.value = 0
  }
}
const saveBest = () => {
  try {
    localStorage.setItem(BEST_KEY, String(best.value))
  } catch (e) {
    // 隐私模式忽略
  }
}
const saveState = () => {
  if (play.active) return
  try {
    localStorage.setItem(STATE_KEY, JSON.stringify({ game: game.value, elapsed: elapsed.value }))
  } catch (e) {
    // 忽略
  }
}
const clearState = () => {
  if (play.active) return
  try {
    localStorage.removeItem(STATE_KEY)
  } catch (e) {
    // 忽略
  }
}
const loadState = () => {
  if (play.active) return false
  try {
    const raw = JSON.parse(localStorage.getItem(STATE_KEY) || 'null')
    if (!raw || !isValidState(raw.game) || !Number.isInteger(raw.elapsed) || raw.elapsed < 0) return false
    if (raw.game.status !== STATUS.PLAYING) return false
    game.value = raw.game
    elapsed.value = raw.elapsed
    // 旧存档可能已经无路可走但状态还停在 PLAYING:读档时重新结算一次
    if (isWonState(game.value)) {
      game.value = { ...game.value, status: STATUS.WON }
      clearState()
    } else if (isStuck(game.value)) {
      game.value = { ...game.value, status: STATUS.LOST }
      clearState()
    }
    return true
  } catch (e) {
    return false
  }
}

// ---------- 提示:同一次局面内重复点击轮询所有提示 ----------
let hintTimer = null
let hintList = []
let hintIndex = -1
const clearHint = () => {
  if (hintTimer) {
    clearTimeout(hintTimer)
    hintTimer = null
  }
  hint.value = null
  hintList = []
  hintIndex = -1
}
const showHint = () => {
  if (busy.value || game.value.status !== STATUS.PLAYING) return
  if (hintTimer) {
    clearTimeout(hintTimer)
    hintTimer = null
  }
  if (!hintList.length) {
    hintList = findHints(game.value)
    hintIndex = -1
  }
  if (!hintList.length) {
    hint.value = null
    ElMessage.info(t('games.cards.hintNone'))
    return
  }
  hintIndex = (hintIndex + 1) % hintList.length
  hint.value = hintList[hintIndex]
  hintTimer = setTimeout(() => {
    hint.value = null
    hintTimer = null
  }, 3200)
}

// ---------- 游戏流程 ----------
const stopReplay = () => {
  replayToken++
  replaying.value = false
  solving.value = false
}

const startNew = () => {
  stopReplay()
  solvedOut.value = false
  stopTimer()
  clearHint()
  rng = play.active ? seededRng(play.seed) : null
  game.value = deal(rng || undefined)
  history.value = []
  selected.value = null
  elapsed.value = 0
  rewardMsg.value = ''
  clearState()
  startTimer()
  saveState()
}

const grantReward = async () => {
  if (play.active) return
  try {
    const res = await gameApi.freecellReward()
    rewardMsg.value =
      res && res.awarded > 0
        ? `${t('games.rewarded', { n: res.awarded })}（${t('points.points')} ${res.balance}）`
        : t('games.rewardCapped')
  } catch (e) {
    rewardMsg.value = t('games.rewardFailed')
  }
}

const finishWin = () => {
  stopTimer()
  if (!best.value || game.value.moves < best.value) {
    best.value = game.value.moves
    saveBest()
  }
  clearState()
  if (play.active) play.report(roomScore.value)
  grantReward()
}

const finishLose = () => {
  stopTimer()
  clearHint()
  clearState()
  selected.value = null
  if (play.active) play.report(0)
}

const commit = (next) => {
  if (busy.value || !next || next === game.value) return false
  history.value.push(cloneState(game.value))
  if (history.value.length > MAX_HISTORY) history.value.shift()
  game.value = next
  clearHint()
  if (game.value.status === STATUS.WON) finishWin()
  else if (game.value.status === STATUS.LOST) finishLose()
  else saveState()
  return true
}

// ---------- 破局:按求解器解法回放当前牌局,回放结束后本局判负 ----------
const applyReplayStep = (state, step) => move(state, step.from, step.to)

const solveAndReplay = async () => {
  if (busy.value || game.value.status !== STATUS.PLAYING) return
  stopReplay()
  const token = replayToken
  solving.value = true
  clearHint()
  selected.value = null
  cancelDrag()
  await nextTick()
  await replayWait(40)
  if (token !== replayToken) return
  const steps = solveFreeCell(game.value)
  if (token !== replayToken) return
  solving.value = false
  if (!steps || !verifyReplay(game.value, steps, applyReplayStep, isWonState)) {
    ElMessage.info(t('games.cards.solveNone'))
    return
  }
  replaying.value = true
  history.value = []
  stopTimer()
  clearState()
  const total = steps.length
  const delay = replayStepDelay(total)
  let current = game.value
  if (!total) {
    game.value = { ...current, status: STATUS.LOST }
  } else {
    for (let i = 0; i < total; i++) {
      if (token !== replayToken) return
      await replayWait(delay)
      if (token !== replayToken) return
      const next = applyReplayStep(current, steps[i])
      if (!next) {
        replaying.value = false
        ElMessage.info(t('games.cards.solveNone'))
        return
      }
      current = next
      game.value = i === total - 1 ? { ...next, status: STATUS.LOST } : next
    }
  }
  if (token !== replayToken) return
  replaying.value = false
  solvedOut.value = true
  finishLose()
}

const undo = () => {
  if (busy.value || game.value.status === STATUS.WON || !history.value.length) return
  solvedOut.value = false
  clearHint()
  game.value = history.value.pop()
  selected.value = null
  startTimer()
  saveState()
}

const autoFinishAll = () => {
  if (busy.value || game.value.status !== STATUS.PLAYING) return
  selected.value = null
  commit(autoFinish(game.value))
}

// ---------- 拖动 ----------
const { drag, startDrag, shouldIgnoreClick, cancelDrag } = useCardDrag({
  getCards: (from) => sourceCards(game.value, from),
  onDrop: (from, to) => {
    if (busy.value || !to || game.value.status !== STATUS.PLAYING) return
    selected.value = null
    if (to.type === 'foundation') commit(move(game.value, from, { type: 'foundation', suit: to.suit }))
    else if (to.type === 'free') commit(move(game.value, from, { type: 'free', cell: to.cell }))
    else if (to.type === 'tableau') commit(move(game.value, from, { type: 'tableau', pile: to.pile }))
  },
})
// 拖动中的牌在原位隐藏(显示已由跟随指针的幽灵接管),避免同张牌出现在两处;sourceCards 返回的就是牌桌上的对象,可按引用比对
const isDragged = (card) => drag.active && drag.cards.includes(card)
/** 整列都提在手上:源列顶上补一个虚线空位,免得空位框看着像被一起拎走 */
const isPileLifted = (pile) => drag.active && pile.length > 0 && pile.every((card) => drag.cards.includes(card))

// ---------- 点击与双击 ----------
let lastTapKey = ''
let lastTapAt = 0
const isDoubleTap = (key) => {
  const now = Date.now()
  const doubled = key === lastTapKey && now - lastTapAt < DOUBLE_TAP_MS
  lastTapKey = doubled ? '' : key
  lastTapAt = now
  return doubled
}

const onFreeClick = (cell) => {
  if (shouldIgnoreClick()) return
  if (busy.value || game.value.status !== STATUS.PLAYING) return
  const card = game.value.freeCells[cell]
  // 双击自由格的牌:自动收进花色堆,其次找能叠的桌面列(与桌面列双击同口径)
  if (card && isDoubleTap(`c${cell}`)) {
    selected.value = null
    commit(autoMove(game.value, { type: 'free', cell }))
    return
  }
  if (selected.value) {
    const from = selected.value
    selected.value = null
    if (from.type === 'free' && from.cell === cell) return
    commit(move(game.value, from, { type: 'free', cell }))
    return
  }
  if (card) selected.value = { type: 'free', cell }
}

const onFoundationClick = (suit) => {
  if (shouldIgnoreClick()) return
  if (busy.value || game.value.status !== STATUS.PLAYING) return
  if (selected.value) {
    const from = selected.value
    selected.value = null
    commit(move(game.value, from, { type: 'foundation', suit }))
    return
  }
  if (foundationTop(suit)) selected.value = { type: 'foundation', suit }
}

const onCardPointerDown = (pile, index, card, event) => {
  if (busy.value || game.value.status !== STATUS.PLAYING || !card.faceUp) return
  startDrag({ type: 'tableau', pile, index }, event)
}

const onCardClick = (pile, index) => {
  if (shouldIgnoreClick()) return
  if (busy.value || game.value.status !== STATUS.PLAYING) return
  if (isDoubleTap(`f${pile}-${index}`)) {
    selected.value = null
    commit(autoMove(game.value, { type: 'tableau', pile, index }))
    return
  }
  const current = selected.value
  if (current) {
    if (current.type === 'tableau' && current.pile === pile && current.index === index) {
      selected.value = null
      return
    }
    if (commit(move(game.value, current, { type: 'tableau', pile }))) {
      selected.value = null
      return
    }
  }
  selected.value = { type: 'tableau', pile, index }
}

const onPileClick = (pile) => {
  if (shouldIgnoreClick()) return
  if (busy.value || !selected.value || game.value.status !== STATUS.PLAYING) return
  const from = selected.value
  selected.value = null
  commit(move(game.value, from, { type: 'tableau', pile }))
}

// 切回前台恢复计时
let hiddenAt = 0
const onVisibility = () => {
  if (document.hidden) {
    hiddenAt = Date.now()
    return
  }
  if (!hiddenAt) return
  const missed = Math.floor((Date.now() - hiddenAt) / 1000)
  hiddenAt = 0
  if (missed > 0 && game.value.status === STATUS.PLAYING && !busy.value) elapsed.value += missed
}
const onResize = () => measureFelt()

// ---------- 外壳对接 ----------
/** 数据芯片(手机横屏进外壳左栏底边):步数/最少步数/用时 */
const stats = computed(() => [
  { label: t('games.freecell.moves'), value: game.value.moves },
  { label: t('games.freecell.best'), value: best.value || '—' },
  { label: t('games.freecell.time'), value: formatClock(elapsed.value) },
])
const canUndo = computed(() => !busy.value && game.value.status === STATUS.PLAYING && history.value.length > 0)

// 头部/控件行那份控件由 Cards.vue 渲染,棋盘只交出动作与数据
defineExpose({
  startNew,
  stats,
  canUndo,
  showHint,
  undo,
  autoFinishAll,
  solveAndReplay,
  solving,
  replaying,
  status: computed(() => game.value.status),
})

onMounted(async () => {
  document.addEventListener('visibilitychange', onVisibility)
  window.addEventListener('resize', onResize)
  observeFelt()
  loadBest()
  if (play.active) {
    await play.load()
    startNew()
  } else if (!loadState()) startNew()
  else if (game.value.status === STATUS.PLAYING) startTimer()
  else if (game.value.status === STATUS.LOST) finishLose()
  measureFelt()
  setTimeout(measureFelt, 320)
})

onBeforeUnmount(() => {
  stopReplay()
  stopTimer()
  clearHint()
  cancelDrag()
  if (game.value.status === STATUS.PLAYING) saveState()
  document.removeEventListener('visibilitychange', onVisibility)
  window.removeEventListener('resize', onResize)
  resizeObserver?.disconnect()
  resizeObserver = null
})
</script>
