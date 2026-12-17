<template>
  <div
    class="sol-card game-surface"
    :class="{ 'sol-no-anim': !boardReady, 'is-replaying': replaying }"
    @contextmenu.prevent
    @dblclick.prevent
  >
    <div class="sol-toolbar">
      <div class="sol-stats">
        <div class="sol-stat">
          <span class="sol-stat-label">{{ $t('games.spider.score') }}</span>
          <b class="sol-stat-value">{{ game.score }}</b>
        </div>
        <div class="sol-stat">
          <span class="sol-stat-label">{{ $t('games.spider.best') }}</span>
          <b class="sol-stat-value">{{ best }}</b>
        </div>
        <div class="sol-stat">
          <span class="sol-stat-label">{{ $t('games.spider.moves') }}</span>
          <b class="sol-stat-value">{{ game.moves }}</b>
        </div>
        <div class="sol-stat">
          <span class="sol-stat-label">{{ $t('games.spider.time') }}</span>
          <b class="sol-stat-value">{{ formatClock(elapsed) }}</b>
        </div>
      </div>
      <div class="sol-actions">
        <el-button size="small" round :disabled="busy" @click="showHint">{{ $t('games.spider.hint') }}</el-button>
        <el-button v-if="!play.active" size="small" round :disabled="busy || !history.length" @click="undo">{{
          $t('games.spider.undo')
        }}</el-button>
      </div>
    </div>

    <div ref="feltEl" class="sol-felt" :style="feltStyle" tabindex="0" role="region" :aria-label="$t('games.spider.title')">
      <div class="sol-row sol-top sp-top">
        <div class="sp-stock-wrap">
          <div class="sol-slot">
            <button
              v-if="game.stock.length"
              type="button"
              class="sol-stock sp-stock"
              :class="{ 'hint-source': hint && hint.kind === 'deal' }"
              :disabled="!canDealNow"
              :aria-label="$t('games.spider.deal')"
              @click="dealRow"
            >
              <span class="sol-stock-count">{{ dealsLeft }}</span>
            </button>
            <div v-else class="sol-empty"></div>
          </div>
          <span class="sp-deal-hint">{{ dealHint }}</span>
        </div>
        <div class="sp-completed" :class="{ 'is-bump': completedBump }">
          <span>{{ $t('games.spider.completed') }}</span>
          <b>{{ game.completed }}</b>
          <span>/ {{ COMPLETE_TARGET }}</span>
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
          <div
            v-for="(card, ci) in pile"
            :key="card.id"
            class="sol-cardface"
            :data-card-id="card.id"
            :class="[cardClass(card), { selected: isSelected(pi, ci), 'hint-source': isCardHint(pi, ci), 'is-dragged': isDragged(card) }]"
            :style="ci ? { marginTop: margins[pi][ci - 1] } : null"
            @pointerdown="onCardPointerDown(pi, ci, card, $event)"
            @click.stop="onCardClick(pi, ci, card)"
          >
            <CardFlip :card="card" />
          </div>
        </div>
      </div>
    </div>

    <Transition name="game-overlay">
      <div v-if="(isWon || isLost) && !overlayHold" class="sol-overlay game-overlay">
        <div class="sol-overlay-card game-overlay-card">
          <div class="sol-overlay-icon">{{ isWon ? '🏆' : '🚫' }}</div>
          <div class="sol-overlay-title">
            {{ isWon ? $t('games.spider.win') : solvedOut ? $t('games.cards.solveOut') : $t('games.spider.lose') }}
          </div>
          <div class="sol-overlay-meta">
            {{
              isWon
                ? $t('games.spider.winMeta', { score: game.score, moves: game.moves })
                : solvedOut
                  ? $t('games.cards.solveOutMeta', { moves: game.moves })
                  : $t('games.spider.loseMeta', { score: game.score, moves: game.moves })
            }}
          </div>
          <div v-if="rewardMsg" class="sol-overlay-reward">{{ rewardMsg }}</div>
          <div class="sol-overlay-actions">
            <el-button v-if="isLost && history.length" size="small" round @click="undo">{{ $t('games.spider.undo') }}</el-button>
            <el-button type="primary" size="small" round @click="startNew">{{ $t('games.spider.newGame') }}</el-button>
          </div>
        </div>
      </div>
    </Transition>

    <div v-if="busy" class="sol-replay-status" aria-live="polite">
      {{ solving ? $t('games.cards.solving') : $t('games.cards.replaying') }}
    </div>

    <CardDragGhost :drag="drag" />

    <!-- 收组动画:整组牌从原列位置收缩飞向顶部「已完成」计数,落点后计数弹一下 -->
    <Teleport :to="fxTarget">
      <div v-if="collectFx" ref="collectFxEl" class="sp-collect-fly" aria-hidden="true">
        <div
          v-for="(group, gi) in collectFx"
          :key="gi"
          class="sp-collect-stack"
          :style="{
            left: `${group.left}px`,
            top: `${group.top}px`,
            width: `${group.width}px`,
            height: `${group.height}px`,
            '--sol-card-w': `${group.width}px`,
          }"
        >
          <div v-for="(card, ci) in group.cards" :key="card.id" class="sol-cardface sp-collect-card" :style="{ zIndex: ci + 1 }">
            <PlayingCard :card="card" />
          </div>
        </div>
      </div>
    </Teleport>
  </div>
</template>

<script setup>
// 蜘蛛纸牌:规则/发牌/叠牌/自动收组/提示/无路可走判定全在 utils/games/spider.js(纯函数,单测覆盖)。
// 本组件负责点选与拖动移动、双击自动移动、撤销快照、计时与最高分;牌宽与叠牌步进来自 cardLayout.js,
// 牌面统一交给 CardFlip 渲染(双面 3D 翻牌,正面内用 PlayingCard)。
// 难度 1/2/4 色分别记录最高分与存档,通关按积分规则发奖励(后端 POST /game/spider/reward)。
import { computed, inject, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from '@/utils/overlayFeedback'
import { gameApi } from '@/api'
import { useCardDrag } from '@/composables/useCardDrag'
import { useGameRoomPlay } from '@/composables/useGameRoomPlay'
import { formatClock } from '@/utils/games/gameClock'
import { seededRng } from '@/utils/games/seededRng'
import { CARD_RATIO, fitCardWidth, pileSteps } from '@/utils/games/cardLayout'
import { dealtIds, flyCardsFrom, pileRect } from '@/utils/games/cardAnimations'
import {
  COLUMNS,
  COMPLETE_TARGET,
  STATUS,
  autoMove,
  canDealStock,
  cloneState,
  collectedGroups,
  deal,
  dealStock,
  findHints,
  isStuck,
  isValidState,
  isWon as isWonState,
  move,
  sourceCards,
} from '@/utils/games/spider'
import { solveSpider } from '@/utils/games/spiderSolver'
import { replayStepDelay, replayWait, verifyReplay } from '@/utils/games/cardReplay'
import PlayingCard from '@/components/games/PlayingCard.vue'
import CardDragGhost from './CardDragGhost.vue'
import CardFlip from './CardFlip.vue'

const BEST_KEY = 'ihomy:games:spider:best:v1'
const STATE_KEY = 'ihomy:games:spider:state:v1'
const MAX_HISTORY = 80
const DOUBLE_TAP_MS = 320

const { t } = useI18n()

const feltEl = ref(null)
const feltSize = ref({ w: 0, h: 0 })
const play = useGameRoomPlay()
/** 房间模式的同种子发牌 */
let rng = null
/** 难度:筛选控件在外壳头部(游戏名旁),竖屏/横屏共用这一份状态 */
const difficulty = defineModel('difficulty', { type: Number, default: 1 })
const game = ref(deal(1))
const elapsed = ref(0)
const bestMap = ref({})
const rewardMsg = ref('')
const selected = ref(null)
const history = ref([])
const hint = ref(null)
/** 首帧占位牌局换存档/重开局时 faceUp 会整体重排,画稳之前禁掉翻牌过渡,避免凭空假翻转 */
const boardReady = ref(false)
/** 破局:求解中 / 回放中 / 本局由破局回放结束(判负) */
const solving = ref(false)
const replaying = ref(false)
const solvedOut = ref(false)
const busy = computed(() => solving.value || replaying.value)
let replayToken = 0

const isWon = computed(() => game.value.status === STATUS.WON)
const isLost = computed(() => game.value.status === STATUS.LOST)
const best = computed(() => bestMap.value[game.value.difficulty] || 0)
const canDealNow = computed(() => canDealStock(game.value))
const dealsLeft = computed(() => Math.ceil(game.value.stock.length / COLUMNS))
const dealHint = computed(() => {
  if (!game.value.stock.length) return ''
  return canDealNow.value ? t('games.spider.dealsLeft', { n: dealsLeft.value }) : t('games.spider.cannotDeal')
})

const cardClass = (card) => ({ red: card.faceUp && (card.suit === 'H' || card.suit === 'D'), back: !card.faceUp })
const isSelected = (pile, index) => !!selected.value && selected.value.pile === pile && index >= selected.value.index
const isCardHint = (pile, index) => {
  const from = hint.value && hint.value.from
  return !!from && from.pile === pile && index >= from.index
}
const isPileHint = (pile) => !!(hint.value && hint.value.to && hint.value.to.pile === pile)

// ---------- 一屏布局:十列,顶部牌堆栏固定 44px ----------
const gap = computed(() => (feltSize.value.w > 0 && feltSize.value.w < 560 ? 4 : 6))
const layout = computed(() =>
  fitCardWidth({
    availW: feltSize.value.w,
    availH: feltSize.value.h,
    columns: COLUMNS,
    gap: gap.value,
    topUnits: CARD_RATIO,
    maxWidth: 96,
    minWidth: 44,
  }),
)
const feltStyle = computed(() => ({
  '--sol-card-w': `${layout.value.cardW}px`,
  '--sol-cols': COLUMNS,
  '--sol-gap': `${gap.value}px`,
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
    const raw = JSON.parse(localStorage.getItem(BEST_KEY) || 'null')
    bestMap.value = raw && typeof raw === 'object' ? raw : {}
  } catch (e) {
    bestMap.value = {}
  }
}
const saveBest = () => {
  try {
    localStorage.setItem(BEST_KEY, JSON.stringify(bestMap.value))
  } catch (e) {
    // 隐私模式忽略
  }
}
const saveState = () => {
  if (play.active) return
  try {
    const payload = { game: game.value, elapsed: elapsed.value }
    localStorage.setItem(STATE_KEY, JSON.stringify(payload))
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
    difficulty.value = raw.game.difficulty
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
const findCardEl = (id) => feltEl.value?.querySelector(`[data-card-id="${id}"]`) || null

const stopReplay = () => {
  replayToken++
  replaying.value = false
  solving.value = false
}

const startNew = async () => {
  stopReplay()
  solvedOut.value = false
  stopTimer()
  clearHint()
  // 动画中途重开局/离开:克隆层直接清掉,遮罩不要被按住
  collectFx.value = null
  overlayHold.value = false
  rng = play.active ? seededRng(play.seed) : null
  game.value = deal(difficulty.value, rng || undefined)
  history.value = []
  selected.value = null
  elapsed.value = 0
  rewardMsg.value = ''
  clearState()
  startTimer()
  saveState()
  // 开局发牌:整副桌面牌(54 张)从牌堆位置按次序飞到位(渲染后再量,避开首帧布局未定)
  await nextTick()
  const ids = game.value.tableau.flat().map((c) => c.id)
  flyCardsFrom(pileRect(feltEl.value, '.sp-stock-wrap .sol-slot'), ids.map(findCardEl).filter(Boolean), {
    duration: 260,
    stagger: 14,
  })
}

const grantReward = async () => {
  if (play.active) return
  try {
    const res = await gameApi.spiderReward()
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
  const key = game.value.difficulty
  if (game.value.score > (bestMap.value[key] || 0)) {
    bestMap.value = { ...bestMap.value, [key]: game.value.score }
    saveBest()
  }
  clearState()
  if (play.active) play.report(game.value.score)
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
  const collected = collectedGroups(game.value, next)
  history.value.push(cloneState(game.value))
  if (history.value.length > MAX_HISTORY) history.value.shift()
  // 通关(或无路可走)遮罩先按住,等整组牌飞进计数再出,否则会被遮罩挡掉
  if (collected.length && (next.status === STATUS.WON || next.status === STATUS.LOST)) overlayHold.value = true
  game.value = next
  clearHint()
  if (game.value.status === STATUS.WON) finishWin()
  else if (game.value.status === STATUS.LOST) finishLose()
  else saveState()
  if (collected.length) spawnCollectFx(collected)
  return true
}

// ---------- 破局:按求解器解法回放当前牌局,回放结束后本局判负 ----------
const applyReplayStep = (state, step) => (step.kind === 'deal' ? dealStock(state) : move(state, step.from, step.to))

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
  const steps = solveSpider(game.value)
  if (token !== replayToken) return
  solving.value = false
  if (!steps || !verifyReplay(game.value, steps, applyReplayStep, isWonState)) {
    ElMessage.info(t('games.cards.solveNone'))
    return
  }
  replaying.value = true
  history.value = []
  collectFx.value = null
  overlayHold.value = false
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
      if (next.completed > current.completed) bumpCompleted()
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

const dealRow = async () => {
  if (shouldIgnoreClick()) return
  if (busy.value || !canDealNow.value) return
  selected.value = null
  const prevStockIds = game.value.stock.map((c) => c.id)
  const next = dealStock(game.value)
  if (!commit(next)) return
  // 发一排:十张牌从牌堆位置按发牌次序飞进各列
  await nextTick()
  flyCardsFrom(
    pileRect(feltEl.value, '.sp-stock-wrap .sol-slot'),
    dealtIds(
      prevStockIds,
      next.stock.map((c) => c.id),
    )
      .map(findCardEl)
      .filter(Boolean),
    { duration: 300, stagger: 42 },
  )
}

// ---------- 拖动 ----------
const { drag, startDrag, shouldIgnoreClick, cancelDrag } = useCardDrag({
  getCards: (from) => sourceCards(game.value, from),
  onDrop: (from, to) => {
    if (busy.value || !to || to.type !== 'tableau' || game.value.status !== STATUS.PLAYING) return
    selected.value = null
    commit(move(game.value, from, { type: 'tableau', pile: to.pile }))
  },
})
// 拖动中的牌在原位隐藏(显示已由跟随指针的幽灵接管),避免同张牌出现在两处;sourceCards 返回的就是牌桌上的对象,可按引用比对
const isDragged = (card) => drag.active && drag.cards.includes(card)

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

const movable = (pile, index) => !!sourceCards(game.value, { type: 'tableau', pile, index })

const onCardPointerDown = (pile, index, card, event) => {
  if (busy.value || game.value.status !== STATUS.PLAYING || !card.faceUp) return
  startDrag({ type: 'tableau', pile, index }, event)
}

const onCardClick = (pile, index, card) => {
  if (shouldIgnoreClick()) return
  if (busy.value || game.value.status !== STATUS.PLAYING || !card.faceUp) return
  if (isDoubleTap(`s${pile}-${index}`)) {
    selected.value = null
    commit(autoMove(game.value, { type: 'tableau', pile, index }))
    return
  }
  const current = selected.value
  if (current) {
    if (current.pile === pile && current.index === index) {
      selected.value = null
      return
    }
    if (commit(move(game.value, current, { type: 'tableau', pile }))) {
      selected.value = null
      return
    }
  }
  selected.value = movable(pile, index) ? { type: 'tableau', pile, index } : null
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

// ---------- 收组飞牌 ----------
// 收组由规则引擎在 move/dealStock 里瞬间完成,桌面上那 13 张牌会直接消失。
// 这里在提交前用 prev→next 找出被收走的整组,提交后按「原列最后一个落点」摆一整叠克隆牌,
// 让它们依次收缩飞进顶部「已完成」计数,落定后计数弹一下;通关遮罩等动画放完再出。
const COLLECT_FLY_MS = 400
const COLLECT_STEP_MS = 14
const gameFullscreen = inject('gameFullscreen', ref(false))
const collectFx = ref(null)
const collectFxEl = ref(null)
const overlayHold = ref(false)
const completedBump = ref(false)
let bumpTimer = null

const fxTarget = computed(() => (gameFullscreen.value && typeof document !== 'undefined' && document.fullscreenElement) || 'body')
const reducedMotion = () =>
  typeof window !== 'undefined' && !!window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)').matches

const bumpCompleted = () => {
  if (bumpTimer) clearTimeout(bumpTimer)
  completedBump.value = false
  nextTick(() => {
    completedBump.value = true
    bumpTimer = setTimeout(() => {
      completedBump.value = false
      bumpTimer = null
    }, 560)
  })
}

/** 收组后该列剩的最后一张牌的位置(整组牌就是从这叠位置被抽走的) */
const pileOrigin = (pile) => {
  const pileEl = feltEl.value?.querySelector(`[data-pile="${pile}"]`)
  if (!pileEl) return null
  const cards = pileEl.querySelectorAll('[data-card-id]')
  const rect = (cards.length ? cards[cards.length - 1] : pileEl).getBoundingClientRect()
  if (!rect.width || !rect.height) return null
  return { left: rect.left, top: rect.top, width: rect.width, height: rect.height }
}

const runCollectFx = async (groups) => {
  const target = feltEl.value?.querySelector('.sp-completed b')
  const targetRect = target?.getBoundingClientRect()
  const stacks = groups.map((g) => ({ ...(pileOrigin(g.pile) || {}), cards: g.cards })).filter((g) => g.left != null)
  if (!targetRect?.width || !stacks.length) {
    overlayHold.value = false
    bumpCompleted()
    return
  }
  collectFx.value = stacks
  await nextTick()
  const stackEls = collectFxEl.value ? Array.from(collectFxEl.value.querySelectorAll('.sp-collect-stack')) : []
  const flights = []
  stackEls.forEach((stackEl, gi) => {
    const cardEls = Array.from(stackEl.querySelectorAll('.sp-collect-card'))
    cardEls.forEach((el, ci) => {
      const rect = el.getBoundingClientRect()
      if (!rect.width) return
      const dx = targetRect.left + targetRect.width / 2 - (rect.left + rect.width / 2)
      const dy = targetRect.top + targetRect.height / 2 - (rect.top + rect.height / 2)
      // 最上面的 A 先飞,整叠像被抽走一样依次收进计数
      const delay = gi * 140 + (cardEls.length - 1 - ci) * COLLECT_STEP_MS
      flights.push(
        el
          .animate(
            [
              { transform: `rotate(${(ci - 6) * 0.9}deg) scale(1)`, opacity: 1 },
              { transform: `translate(${dx}px, ${dy}px) rotate(${(ci - 6) * 2.6}deg) scale(0.14)`, opacity: 0.15 },
            ],
            { duration: COLLECT_FLY_MS, delay, easing: 'cubic-bezier(0.55, 0, 0.75, 0.35)', fill: 'forwards' },
          )
          .finished.catch(() => {}),
      )
    })
  })
  await Promise.all(flights)
  collectFx.value = null
  overlayHold.value = false
  bumpCompleted()
}

const spawnCollectFx = (groups) => {
  if (!groups || !groups.length) return
  if (reducedMotion() || collectFx.value || typeof Element === 'undefined' || !Element.prototype.animate) {
    overlayHold.value = false
    bumpCompleted()
    return
  }
  nextTick(() => runCollectFx(groups))
}

// ---------- 外壳对接 ----------
/** 数据芯片(手机横屏进外壳左栏底边):得分/最高/步数/用时 */
const stats = computed(() => [
  { label: t('games.spider.score'), value: game.value.score },
  { label: t('games.spider.best'), value: best.value },
  { label: t('games.spider.moves'), value: game.value.moves },
  { label: t('games.spider.time'), value: formatClock(elapsed.value) },
])
const canUndo = computed(() => !busy.value && game.value.status === STATUS.PLAYING && history.value.length > 0)

// 头部/控件行那份控件由 Cards.vue 渲染,棋盘只交出动作与数据
defineExpose({
  startNew,
  stats,
  canUndo,
  showHint,
  undo,
  solveAndReplay,
  solving,
  replaying,
  status: computed(() => game.value.status),
})

watch(difficulty, (value) => {
  if (busy.value || play.active || game.value.difficulty === value) return
  startNew()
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
  await nextTick()
  setTimeout(() => {
    boardReady.value = true
  }, 60)
})

onBeforeUnmount(() => {
  stopReplay()
  stopTimer()
  clearHint()
  cancelDrag()
  collectFx.value = null
  overlayHold.value = false
  if (bumpTimer) clearTimeout(bumpTimer)
  bumpTimer = null
  if (game.value.status === STATUS.PLAYING) saveState()
  document.removeEventListener('visibilitychange', onVisibility)
  window.removeEventListener('resize', onResize)
  resizeObserver?.disconnect()
  resizeObserver = null
})
</script>
