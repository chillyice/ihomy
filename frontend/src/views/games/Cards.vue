<template>
  <GameShell
    ref="shellEl"
    class="cards-shell"
    :title="$t(modes[currentGame])"
    body-align="stretch"
    :new-game="!inRoom"
    :new-game-confirm="board?.status === 'PLAYING'"
    :room-mode="inRoom"
    :default-wide="inRoom"
    @new-game="onNewGame"
  >
    <template #rules>
      <p>{{ $t(modeRules[currentGame]) }}</p>
      <div v-if="!inRoom" class="cards-rule-solve">
        <p class="cards-rule-solve-tip">{{ $t('games.cards.solveTip') }}</p>
        <el-button type="warning" plain size="small" round :disabled="!canSolve" @click="onSolve">
          {{ $t('games.cards.solve') }}
        </el-button>
      </div>
    </template>

    <!-- 模式筛选(翻牌数/难度)贴在游戏名后面:竖屏、桌面、手机横屏同一位置 -->
    <template #titleExtra>
      <el-select
        v-if="currentGame === 'klondike'"
        v-model="drawCount"
        class="cards-mode"
        :teleported="!isFullscreen"
        :disabled="inRoom || boardBusy"
      >
        <el-option :value="1" :label="$t('games.solitaire.draw1')" />
        <el-option :value="3" :label="$t('games.solitaire.draw3')" />
      </el-select>
      <el-select
        v-else-if="currentGame === 'spider'"
        v-model="difficulty"
        class="cards-mode"
        :teleported="!isFullscreen"
        :disabled="inRoom || boardBusy"
      >
        <el-option v-for="d in DIFFICULTIES" :key="d" :value="d" :label="difficultyLabel(d)" />
      </el-select>
    </template>

    <!-- 积分/时间:手机横屏进外壳左栏底边(芯片一行);竖屏用棋盘上方那条工具条,这一份隐藏 -->
    <template #stats>
      <span v-for="item in boardStats" :key="item.label" class="gh-chip">
        <span>{{ item.label }}</span
        ><b>{{ item.value }}</b>
      </span>
    </template>

    <!-- 棋盘左侧放不下的操作按钮:手机横屏进外壳左栏第三行;竖屏用工具条 -->
    <template #actions>
      <el-button size="small" round :disabled="boardBusy" @click="board?.showHint?.()">{{ $t(labels.hint) }}</el-button>
      <el-button v-if="!inRoom" size="small" round :disabled="boardBusy || !board?.canUndo" @click="board?.undo?.()">
        {{ $t(labels.undo) }}
      </el-button>
      <el-button v-if="labels.autoFinish" size="small" round :disabled="boardBusy" @click="board?.autoFinishAll?.()">
        {{ $t(labels.autoFinish) }}
      </el-button>
    </template>

    <div class="cards-stage">
      <KlondikeBoard v-if="currentGame === 'klondike'" ref="board" v-model:draw-count="drawCount" />
      <SpiderBoard v-else-if="currentGame === 'spider'" ref="board" v-model:difficulty="difficulty" />
      <FreeCellBoard v-else ref="board" />
    </div>

    <!-- 新游戏:外壳确认后选翻牌数/花色;空当接龙没有开局选项,确认后直接发牌 -->
    <template #overlay>
      <GameSetupDialog v-model="setupOpen" :fields="setupFields" :append-to-body="!isFullscreen" @confirm="onSetupConfirm" />
    </template>
  </GameShell>
</template>

<script setup>
import { computed, inject, onBeforeUnmount, onMounted, provide, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { useRoute } from 'vue-router'
import GameShell from '@/components/games/GameShell.vue'
import { recordDoing } from '@/utils/lastDoing'
import GameSetupDialog from '@/components/games/GameSetupDialog.vue'
import { SUN_LIGHT_KEY } from '@/utils/useSunLight'
import { useUndoHotkey } from '@/composables/useUndoHotkey'
import { DIFFICULTIES } from '@/utils/games/spider'
import KlondikeBoard from './cards/KlondikeBoard.vue'
import SpiderBoard from './cards/SpiderBoard.vue'
import FreeCellBoard from './cards/FreeCellBoard.vue'
import './cards/cards.css'

const MODE_KEY = 'ihomy:games:cards:mode:v1'
const modes = {
  klondike: 'games.solitaire.title',
  spider: 'games.spider.title',
  freecell: 'games.freecell.title',
}

/** 各玩法的玩法说明(规则弹窗内容) */
const modeRules = {
  klondike: 'games.solitaire.tip',
  spider: 'games.spider.tip',
  freecell: 'games.freecell.tip',
}

/** 各玩法在外壳头部/控件行用的按钮文案(棋盘只交动作,文案留在页面) */
const modeLabels = {
  klondike: { hint: 'games.solitaire.hint', undo: 'games.solitaire.undo', autoFinish: 'games.solitaire.autoFinish' },
  spider: { hint: 'games.spider.hint', undo: 'games.spider.undo', autoFinish: '' },
  freecell: { hint: 'games.freecell.hint', undo: 'games.freecell.undo', autoFinish: 'games.freecell.autoFinish' },
}

function savedMode() {
  try {
    const mode = localStorage.getItem(MODE_KEY)
    if (Object.hasOwn(modes, mode)) return mode
  } catch {
    // Storage may be disabled.
  }
  return 'klondike'
}

const { t } = useI18n()
const route = useRoute()
const sunLight = inject(SUN_LIGHT_KEY, null)
// 绑上 ref 才能取到外壳的全屏态:棋盘里的下拉/浮层按它决定挂在哪一层
const shellEl = ref(null)
/** 牌桌按这个标志切换弹窗 teleport 与快捷键(三桌 inject) */
const isFullscreen = computed(() => !!shellEl.value?.isFullscreen)
provide('gameFullscreen', isFullscreen)

/** 房间对局:牌桌模式固定由房主定,不给重开、不改模式、不给撤销 */
const inRoom = computed(() => !!route.query.room)
/** 当前挂着的牌桌(只挂一个,三桌共用一个 ref) */
const board = ref(null)
/** 翻牌数/难度由页面持有(头部有控件),棋盘用 v-model 同步 */
const drawCount = ref(1)
const difficulty = ref(1)

const initialMode = savedMode()
const currentGame = computed(() => (Object.hasOwn(modes, route.params.game) ? route.params.game : initialMode))
const labels = computed(() => modeLabels[currentGame.value])
const boardStats = computed(() => board.value?.stats || [])
/** 破局求解/回放进行中:外壳与工具条按钮统一禁用 */
const boardBusy = computed(() => !!(board.value?.solving || board.value?.replaying))
const canSolve = computed(() => !inRoom.value && board.value?.status === 'PLAYING' && !boardBusy.value)
const onSolve = () => {
  if (!canSolve.value) return
  shellEl.value?.closeRules?.()
  board.value?.solveAndReplay?.()
}
const difficultyLabel = (d) =>
  ({ 1: t('games.spider.oneSuit'), 2: t('games.spider.twoSuits'), 4: t('games.spider.fourSuits') })[d] || String(d)

// ---------- 新游戏:外壳确认后选模式(翻牌数/花色) ----------
const setupOpen = ref(false)
const setupFields = computed(() => {
  if (currentGame.value === 'klondike') {
    return [
      {
        key: 'drawCount',
        label: t('games.setup.drawCount'),
        value: drawCount.value,
        options: [
          { value: 1, label: t('games.solitaire.draw1') },
          { value: 3, label: t('games.solitaire.draw3') },
        ],
      },
    ]
  }
  if (currentGame.value === 'spider') {
    return [
      {
        key: 'difficulty',
        label: t('games.setup.difficulty'),
        value: difficulty.value,
        options: DIFFICULTIES.map((d) => ({ value: d, label: difficultyLabel(d) })),
      },
    ]
  }
  return []
})
const onNewGame = () => {
  if (!setupFields.value.length) {
    board.value?.startNew?.()
    return
  }
  setupOpen.value = true
}
const onSetupConfirm = (values) => {
  if (currentGame.value === 'klondike') {
    drawCount.value = values.drawCount
    board.value?.startNew?.()
    return
  }
  // 蜘蛛牌换花色由棋盘自己的 watch 开新局;花色没变就手动开
  if (difficulty.value === values.difficulty) board.value?.startNew?.()
  else difficulty.value = values.difficulty
}

watch(
  currentGame,
  (mode) => {
    if (route.path === '/games/cards' && !inRoom.value) recordDoing({ kind: 'GAME', id: '/games/cards/' + mode, title: t(modes[mode]) })
    try {
      localStorage.setItem(MODE_KEY, mode)
    } catch {
      // Storage may be disabled.
    }
  },
  { immediate: true },
)

// Ctrl/⌘+Z = 撤销(与外壳上的撤销键同一动作);房间局不给撤销,开局弹窗里也不抢
useUndoHotkey(() => board.value?.undo?.(), {
  enabled: () => !inRoom.value && !setupOpen.value && !!board.value?.canUndo,
})

onMounted(() => sunLight?.suspendEffects())
onBeforeUnmount(() => sunLight?.restoreEffects())
</script>

<style scoped>
/* 模式筛选必须有定宽:el-select 不定宽时在 flex 行里会被压成只有箭头(文字区宽 0);
   128 是「四色(困难)」这类最长档位全显示所需(再窄就只剩省略号) */
.cards-mode {
  width: 128px;
}

.cards-stage {
  display: flex;
  /* 拉满外壳游戏区:牌桌内部 fitCardWidth 按 felt 实测宽高自适应 */
  flex: 1 1 320px;
  min-height: 0;
  flex-direction: column;
  gap: 8px;
  min-width: 0;
}

.cards-rule-solve {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 8px 12px;
  margin-top: 14px;
  padding-top: 12px;
  border-top: 1px solid var(--el-border-color-lighter);
}

.cards-rule-solve-tip {
  flex: 1 1 220px;
  margin: 0;
  color: var(--el-text-color-secondary);
  font-size: 12px;
  line-height: 1.5;
}
</style>
