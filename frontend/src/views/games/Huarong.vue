<template>
  <GameShell
    ref="shell"
    class="hr-shell"
    :title="tr('title')"
    default-wide
    sound
    :new-game="!demo"
    :new-game-confirm="!won && run.moves.length > 0"
    @new-game="restart"
  >
    <template #rules>
      <p>
        <strong>{{ tr('rules.goal') }}</strong>
      </p>
      <ul>
        <li v-for="key in ['play', 'count', 'keys', 'help', 'save']" :key="key">{{ tr('rules.' + key) }}</li>
      </ul>
    </template>
    <template #overlay>
      <el-dialog
        v-model="levelsOpen"
        :title="tr('choose')"
        width="min(560px, 95vw)"
        :append-to-body="!shell?.isFullscreen"
        :lock-scroll="false"
      >
        <p class="hr-progress">{{ tr('cleared', { n: progress.runs.filter((r) => r.best).length, total: LEVELS.length }) }}</p>
        <div class="hr-levels">
          <button
            v-for="(item, i) in LEVELS"
            :key="item.id"
            type="button"
            class="hr-level"
            :aria-current="i === progress.index"
            @click="changeLevel(i)"
          >
            <span class="hr-mini" aria-hidden="true">
              <i v-for="(pos, j) in item.board" :key="j" :style="preview(pos, j)"></i>
            </span>
            <b>{{ item.id }} · {{ tr('names.l' + item.id) }}</b>
            <span :class="{ 'has-record': progress.runs[i].best }">
              <el-icon v-if="progress.runs[i].best"><Medal /></el-icon>
              {{ levelInfo(i) }}
            </span>
          </button>
        </div>
      </el-dialog>
      <el-dialog
        v-model="wonOpen"
        :title="tr(run.cursor === level.par ? 'perfect' : 'won')"
        center
        width="min(380px, 92vw)"
        :append-to-body="!shell?.isFullscreen"
        :lock-scroll="false"
      >
        <div class="hr-result">
          <img :src="cao" alt="" />
          <strong>{{ tr('result', { n: run.cursor, time: formatClock(run.elapsed) }) }}</strong>
          <span
            >{{ run.cursor === level.par ? tr('perfectNote') : tr('parMoves', { n: level.par }) }} ·
            {{ tr('record', { n: run.best }) }}</span
          >
        </div>
        <template #footer>
          <el-button @click="restart">{{ tr('again') }}</el-button>
          <el-button type="primary" @click="advance">{{ nextLabel }}</el-button>
        </template>
      </el-dialog>
    </template>

    <div class="hr-stage">
      <div class="hr-heading">
        <div class="hr-chapter">
          <span>{{ tr('level', { n: level.id }) }}</span>
          <h2>{{ tr('names.l' + level.id) }}</h2>
        </div>
        <el-button class="hr-choose" :icon="Grid" @click="openLevels">{{ tr('levels') }}</el-button>
      </div>
      <dl class="hr-stats">
        <div v-for="stat in stats" :key="stat.key">
          <dt>{{ tr(stat.key) }}</dt>
          <dd>{{ stat.value }}</dd>
        </div>
      </dl>
      <div class="hr-playfield">
        <HuarongBoard
          :key="level.id"
          :board="board"
          :selected="selected"
          :suggestion="suggestion"
          :locked="!!demo || won"
          :describe="describe"
          @select="select"
          @move="move"
        />
      </div>
      <p class="hr-objective" role="status" :class="{ 'is-hint': suggestion }">
        <el-icon><component :is="suggestion ? Opportunity : won ? Medal : Flag" /></el-icon>
        {{ status }}
      </p>
      <div v-if="demo" class="hr-demo">
        <div class="hr-line">
          <strong>{{ tr('watch') }}</strong
          ><b>{{ step }} / {{ demo.moves.length }}</b>
        </div>
        <input
          type="range"
          min="0"
          :max="demo.moves.length"
          :value="step"
          :aria-label="tr('watch')"
          @input="seek(Number($event.target.value))"
        />
        <div class="hr-transport">
          <el-button :icon="ArrowLeft" :disabled="step === 0" :title="tr('prev')" :aria-label="tr('prev')" @click="seek(step - 1)" />
          <el-button type="primary" :icon="playing ? VideoPause : VideoPlay" @click="togglePlay">
            {{ tr(playing ? 'pause' : step === demo.moves.length ? 'replay' : 'play') }}
          </el-button>
          <el-button
            :icon="ArrowRight"
            :disabled="step === demo.moves.length"
            :title="tr('forward')"
            :aria-label="tr('forward')"
            @click="seek(step + 1)"
          />
          <el-button @click="closeDemo">{{ tr('resume') }}</el-button>
        </div>
      </div>
      <div v-else-if="won" class="hr-finish">
        <el-button @click="restart">{{ tr('again') }}</el-button>
        <el-button type="primary" @click="advance">{{ nextLabel }}</el-button>
      </div>
      <div v-else class="hr-actions">
        <el-button :icon="RefreshLeft" :disabled="!run.cursor" @click="history(-1)">{{ tr('undo') }}</el-button>
        <el-button :icon="RefreshRight" :disabled="run.cursor === run.moves.length" @click="history(1)">{{ tr('redo') }}</el-button>
        <el-button :icon="VideoPlay" :disabled="thinking" @click="requestHelp(true)">{{ tr('demo') }}</el-button>
        <el-button
          :icon="suggestion ? Right : Opportunity"
          type="primary"
          :loading="thinking"
          @click="suggestion ? move(suggestion) : requestHelp(false)"
        >
          {{ tr(suggestion ? 'apply' : 'hint') }}
        </el-button>
      </div>
    </div>
  </GameShell>
</template>

<script setup>
import { ref, computed } from 'vue'
import { useI18n } from 'vue-i18n'
import {
  Grid,
  Flag,
  Medal,
  RefreshLeft,
  RefreshRight,
  Opportunity,
  VideoPause,
  VideoPlay,
  ArrowLeft,
  ArrowRight,
  Right,
} from '@element-plus/icons-vue'
import GameShell from '@/components/games/GameShell.vue'
import { formatClock } from '@/utils/games/gameClock'
import { getMoves, PIECES, LEVELS } from '@/utils/games/huarong'
import { direction } from '@/utils/games/huarongInput'
import cao from '@/assets/games/huarong/cao.webp'
import HuarongBoard from './huarong/HuarongBoard.vue'
import { useHuarong } from './huarong/useHuarong'

const shell = ref(null)
const { t } = useI18n()
const tr = (key, values) => t('games.huarong.' + key, values)
const {
  progress,
  level,
  run,
  board,
  selected,
  won,
  wonOpen,
  levelsOpen,
  thinking,
  suggestion,
  demo,
  step,
  playing,
  select,
  changeLevel,
  move,
  history,
  seek,
  togglePlay,
  closeDemo,
  requestHelp,
  openLevels,
} = useHuarong()

const restart = () => changeLevel(progress.value.index, true)
const lastLevel = computed(() => progress.value.index === LEVELS.length - 1)
const nextLabel = computed(() => tr(lastLevel.value ? 'levels' : 'next'))
const advance = () => (lastLevel.value ? openLevels() : changeLevel(progress.value.index + 1))
const stats = computed(() => [
  { key: 'moves', value: run.value.cursor },
  { key: 'time', value: formatClock(run.value.elapsed) },
  { key: 'par', value: level.value.par },
  { key: 'best', value: run.value.best ?? '—' },
])

const name = (i) => tr('pieces.' + (i < 6 ? PIECES[i].id : 'bing'))
const describe = (m) => {
  const pos = board.value[m.piece]
  const label = m.piece < 6 ? name(m.piece) : tr('position', { name: name(m.piece), row: Math.floor(pos / 4) + 1, column: (pos % 4) + 1 })
  return tr('slide', { name: label, dir: tr(direction(m)), n: Math.abs(m.dx || m.dy) })
}
const status = computed(() => {
  if (suggestion.value) return describe(suggestion.value)
  if (demo.value) return tr('demoEnd')
  if (won.value) return tr('won')
  if (selected.value === null) return tr('goal')
  const piece = name(selected.value)
  return getMoves(board.value, selected.value).length ? tr('pick', { piece }) : tr('blocked', { name: piece })
})

function levelInfo(i) {
  const { best, cursor } = progress.value.runs[i]
  if (best) return tr('record', { n: best })
  return cursor > 0 ? tr('inProgress', { n: cursor }) : tr('parMoves', { n: LEVELS[i].par })
}
function preview(pos, i) {
  const { w, h } = PIECES[i]
  return { gridColumn: (pos % 4) + 1 + ' / span ' + w, gridRow: Math.floor(pos / 4) + 1 + ' / span ' + h }
}
</script>

<style scoped>
.hr-shell {
  --gs-accent: #ac432d;
  --hr-ink: #482c20;
  --hr-note: #674b37;
  --hr-wash: #fff3ddce;
  --gs-bg:
    linear-gradient(90deg, transparent 70%, #faebd444 84%, transparent),
    url('@/assets/games/huarong/passage.webp') center / 100% 100% no-repeat;
}
html.dark .hr-shell {
  --gs-accent: #ae4933;
  --hr-ink: #fff1cf;
  --hr-note: #e2c7a6;
  --hr-wash: #31231cde;
  --gs-bg:
    linear-gradient(100deg, #181210b8, #211915e8 70%, #181210b8), url('@/assets/games/huarong/passage.webp') center / 100% 100% no-repeat;
}
@media (orientation: portrait) {
  .hr-shell {
    --gs-bg:
      linear-gradient(#fbeed785 10%, transparent 36% 67%, #fbeed7cc 93%),
      url('@/assets/games/huarong/passage.webp') center / 100% 100% no-repeat;
  }
}
.page.game-shell.hr-shell:fullscreen {
  background: var(--gs-bg);
}
.hr-stage {
  --rail: clamp(236px, 24cqw, 310px);
  --gap: clamp(24px, 4cqw, 72px);
  --board: min(calc(100cqw - var(--rail) - var(--gap) - 16px), 74cqh);
  display: grid;
  /* 左侧棋盘按真实高度参与排版，右侧留白分给上下两端。WebView 不再从零高度的格子向外绘制。 */
  grid-template-areas: 'board .' 'board heading' 'board stats' 'board objective' 'board actions' 'board .';
  grid-template-rows: 1fr auto auto auto auto 1fr;
  grid-template-columns: var(--board) var(--rail);
  column-gap: var(--gap);
  row-gap: clamp(16px, 3.8cqh, 34px);
  align-items: center;
  color: var(--hr-ink);
  font-variant-numeric: tabular-nums;
  margin: auto;
  /* 单独合成关卡与操作区，避免棋盘动画让 WebView 重复平铺右栏。 */
  will-change: transform;
}
.hr-playfield {
  grid-area: board;
  min-width: 0;
  display: flex;
  align-items: center;
  aspect-ratio: 436 / 560;
}
/* 尺寸在棋盘上取，方向在外壳上判断。短屏的棋盘槽本身可能比高更宽。 */
.hr-playfield :deep(.hr-rim) {
  width: var(--rim-width, 100%);
}
.hr-heading {
  grid-area: heading;
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 6px;
}
.hr-chapter {
  display: flex;
  align-items: center;
  gap: 12px;
}
.hr-chapter span {
  display: inline-block;
  flex-shrink: 0;
  padding: 4px;
  color: #fff6dd;
  background: #ad422a;
  border-radius: 4px;
  box-shadow:
    inset 0 0 0 1px #ffedc8,
    0 0 0 2px #ad422a;
  font-size: 13px;
  font-weight: 700;
  letter-spacing: 0.12em;
  writing-mode: vertical-rl;
  text-orientation: upright;
  white-space: nowrap;
  word-spacing: -0.75em;
}
.hr-chapter h2 {
  font-size: clamp(24px, 2.4cqw, 32px);
  font-weight: 900;
  letter-spacing: 0.08em;
  line-height: 1.2;
  margin: 0;
}
:lang(en) .hr-chapter {
  flex-direction: column;
  align-items: flex-start;
  gap: 7px;
}
:lang(en) .hr-chapter span {
  writing-mode: horizontal-tb;
  letter-spacing: 0.03em;
  padding: 2px 6px;
  font-size: 11px;
  word-spacing: normal;
}
:lang(en) .hr-chapter h2 {
  letter-spacing: 0;
  font-size: clamp(20px, 2cqw, 26px);
}
.hr-stats {
  grid-area: stats;
  margin: 0;
  border-block: 1px solid color-mix(in srgb, var(--hr-ink) 24%, transparent);
  padding-block: clamp(14px, 3cqh, 28px);
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: clamp(12px, 2.8cqh, 24px) 20px;
}
.hr-stats dt {
  color: var(--hr-note);
  font-size: 14px;
  font-weight: 600;
}
.hr-stats dd {
  margin: 3px 0 0;
  font-size: clamp(22px, 3.9cqh, 38px);
  font-weight: 750;
  line-height: 1.1;
}
.hr-stats div:first-child dd,
.hr-objective.is-hint {
  color: #a03928;
}
html.dark .hr-stats div:first-child dd,
html.dark .hr-objective.is-hint {
  color: #ffaa78;
}
.hr-objective {
  grid-area: objective;
  display: flex;
  align-items: center;
  gap: 7px;
  margin: 0;
  min-height: 2.7em;
  font-size: clamp(14px, 1.35cqw, 17px);
  line-height: 1.35;
  font-weight: 650;
}
.hr-objective .el-icon {
  font-size: 1.12em;
  flex-shrink: 0;
}
.hr-actions,
.hr-finish,
.hr-demo {
  grid-area: actions;
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 10px;
}
.hr-stage .el-button {
  margin: 0;
  font-weight: 600;
  min-width: 0;
  height: 42px;
  padding: 0 10px;
}
.hr-stage .el-button:not(.el-button--primary) {
  background: var(--hr-wash) !important;
  border-color: color-mix(in srgb, var(--hr-note) 26%, transparent) !important;
  color: var(--hr-ink) !important;
}
.hr-stage .el-button.is-disabled {
  opacity: 0.55 !important;
}
.hr-stage .hr-choose {
  height: 34px;
}
.hr-stage .el-button:enabled:focus-visible,
.hr-level:focus-visible {
  outline: 3px solid var(--color-accent);
  outline-offset: 3px;
}
@media (hover: hover) {
  .hr-shell:not(.gs-hoverless) .hr-stage .el-button:not(.el-button--primary):enabled:hover {
    border-color: var(--gs-accent) !important;
    background: var(--color-card) !important;
  }
}
.hr-demo {
  grid-template-columns: 1fr;
}
.hr-line,
.hr-transport {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 6px;
}
.hr-demo input {
  width: 100%;
  margin: 0;
  accent-color: var(--gs-accent);
  cursor: pointer;
}
.hr-transport {
  display: grid;
  grid-template-columns: 40px 1fr 40px;
}
.hr-transport .el-button:last-child {
  grid-column: span 3;
}
@container (height < 495px) and (aspect-ratio >= 1/1) {
  .hr-stage {
    --rail: 210px;
    --gap: 16px;
    row-gap: 10px;
  }
  .hr-stats {
    gap: 10px;
    padding-block: 10px;
  }
  .hr-stats div {
    display: flex;
    flex-direction: column;
  }
  .hr-stats dt {
    font-size: 12px;
  }
  .hr-stats dd {
    font-size: 18px;
  }
  .hr-objective {
    font-size: 13px;
    min-height: 1.4em;
  }
  .hr-stage .el-button {
    height: 32px;
    font-size: 13px;
    padding: 0 5px;
  }
  .hr-actions,
  .hr-demo {
    gap: 6px;
  }
  .hr-chapter h2 {
    font-size: 20px;
  }
  .hr-chapter span {
    font-size: 10px;
    writing-mode: horizontal-tb;
    word-spacing: normal;
  }
  .hr-transport .el-button:last-child {
    height: 28px;
  }
  .hr-stage:has(.hr-demo) .hr-stats {
    display: none;
  }
}
@container (height < 330px) or ((width < 460px) and (aspect-ratio >= 1/1)) {
  .hr-stage {
    --rail: min(185px, 46cqw);
    --gap: 9px;
    row-gap: 5px;
  }
  .hr-chapter,
  :lang(en) .hr-chapter {
    gap: 4px;
  }
  .hr-chapter h2,
  :lang(en) .hr-chapter h2 {
    font-size: 15px;
  }
  .hr-chapter span {
    display: none;
  }
  .hr-stats {
    padding-block: 4px;
    gap: 4px 9px;
  }
  .hr-stats div {
    flex-direction: row;
    align-items: center;
    justify-content: space-between;
  }
  .hr-stats dd {
    margin: 0;
    font-size: 13px;
  }
  .hr-stats dt {
    font-size: 10px;
  }
  .hr-objective {
    font-size: 11px;
  }
  .hr-stage .el-button:not(.is-circle) {
    min-height: 0;
    height: 26px;
    padding: 0 3px;
    font-size: 12px;
  }
  .hr-stage :deep(.el-button .el-icon + span) {
    margin: 0;
  }
  .hr-actions :deep(.el-icon),
  .hr-choose :deep(.el-icon) {
    display: none;
  }
  .hr-transport {
    grid-template-columns: 30px 1fr 30px;
  }
}
@container (aspect-ratio < 1/1) or ((width < 525px) and (height >= 495px)) {
  .hr-stage {
    width: min(100%, max(356px, 73cqh));
    height: min(100%, calc(128cqw + 258px));
    grid-template-columns: 100%;
    grid-template-areas: 'heading' 'stats' 'board' 'objective' 'actions';
    grid-template-rows: auto auto minmax(0, 1fr) auto auto;
    row-gap: clamp(9px, 1.9cqh, 18px);
  }
  .hr-playfield {
    width: 100%;
    height: 100%;
    aspect-ratio: auto;
    container-type: size;
    justify-content: center;
    --rim-width: min(calc(100cqw - 6px), 76cqh);
  }
  .hr-chapter,
  :lang(en) .hr-chapter {
    flex-direction: row;
    align-items: center;
    gap: 10px;
  }
  .hr-chapter h2 {
    font-size: clamp(19px, 5.6cqw, 28px);
  }
  .hr-chapter span {
    writing-mode: horizontal-tb;
    word-spacing: normal;
    padding: 3px 6px;
    font-size: 12px;
  }
  .hr-stats {
    grid-template-columns: repeat(4, 1fr);
    padding-block: 7px;
    gap: 4px;
    text-align: center;
    border-bottom: none;
  }
  .hr-stats dt {
    font-size: 12px;
  }
  .hr-stats dd {
    font-size: clamp(18px, 5.1cqw, 26px);
  }
  .hr-objective {
    min-height: 24px;
    justify-content: center;
    text-align: center;
  }
  .hr-actions {
    grid-template-columns: repeat(4, 1fr);
    gap: 6px;
  }
  .hr-actions .el-button,
  .hr-transport .el-button {
    padding: 0 4px;
    font-size: 13px;
  }
  .hr-transport {
    grid-template-columns: 40px 1fr 40px 1.35fr;
  }
  .hr-transport .el-button:last-child {
    grid-column: auto;
  }
  .hr-stage:has(.hr-demo) .hr-stats {
    display: none;
  }
  .hr-stage:has(.hr-demo) {
    grid-template-areas: 'heading' 'board' 'objective' 'actions';
    grid-template-rows: auto minmax(0, 1fr) auto auto;
  }
  .hr-demo {
    gap: 4px;
  }
}
@container (height < 650px) and (aspect-ratio < 1/1) {
  .hr-stage {
    row-gap: 6px;
  }
  .hr-stage .el-button {
    height: 32px;
  }
  .hr-stats {
    padding-block: 2px;
  }
  .hr-objective {
    font-size: 13px;
  }
}
@container (width < 342px) {
  .hr-actions :deep(.el-icon),
  .hr-choose :deep(.el-icon) {
    display: none;
  }
  .hr-stage :deep(.el-button .el-icon + span) {
    margin: 0;
  }
}
/* 默认聊天浮球离屏幕底部 68px。在它旁边放居中的目标文字，把操作留在它下方。
   只在有浮球的页面预留位置，内嵌页面和已关闭聊天的家庭不占空位。 */
@media (max-width: 768px) and (orientation: portrait) {
  :global(body:has(.chat-float-ball) .hr-shell .hr-stage) {
    height: 100%;
  }
  :global(body:has(.chat-float-ball) .hr-objective) {
    min-height: 62px;
    padding-inline: 56px;
  }
  :global(body:has(.chat-float-ball) .hr-demo) {
    padding-inline-end: 60px;
  }
}
@media (orientation: landscape) and (max-height: 520px) {
  :global(body:has(.chat-float-ball) .hr-shell .hr-stage) {
    --board: min(calc(100cqw - var(--rail) - var(--gap) - 74px), 74cqh);
    margin-inline-end: max(64px, calc((100% - var(--board) - var(--rail) - var(--gap)) / 2));
  }
}
.hr-progress {
  margin: 0 0 12px;
  color: var(--color-text-secondary);
}
.hr-levels {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 8px;
  max-height: 63dvh;
  overflow: auto;
  padding: 4px;
}
.hr-level {
  border-radius: var(--radius);
  border: 1px solid var(--color-border);
  background: var(--color-card);
  color: var(--color-text);
  display: flex;
  flex-direction: column;
  align-items: center;
  padding: 10px 0;
  gap: 5px;
  font-size: clamp(12px, 3vw, 14px);
  cursor: pointer;
}
.hr-level[aria-current='true'],
.hr-level:hover {
  border-color: var(--color-accent);
  background: color-mix(in srgb, var(--color-accent) 9%, var(--color-card));
}
.hr-level span:last-child {
  font-size: 12px;
  color: var(--color-text-secondary);
}
.hr-level .has-record {
  display: flex;
  align-items: center;
  gap: 2px;
}
.hr-mini {
  width: clamp(36px, 6dvh, 60px);
  aspect-ratio: 4/5;
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  grid-template-rows: repeat(5, 1fr);
  gap: 1px;
  padding: 2px;
  background: #542b19;
  border-radius: 4px;
}
.hr-mini i {
  background: #6793b9;
  border-radius: 1.5px;
}
.hr-mini i:first-child {
  background: #ed6242;
}
.hr-mini i:nth-child(2) {
  background: #54ad8c;
}
.hr-mini i:nth-child(n + 7) {
  background: #f8bf5e;
}
.hr-result {
  display: grid;
  justify-items: center;
  gap: 10px;
  color: var(--color-text-secondary);
}
.hr-result img {
  width: 105px;
}
.hr-result strong {
  font-size: 17px;
  color: var(--color-text);
}
</style>
