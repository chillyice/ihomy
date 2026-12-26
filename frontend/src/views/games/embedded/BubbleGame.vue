<!-- 潮汐岛：原泡泡龙入口（原版基于 litegame-hub, MIT © 2026 DongGuoTao），独立的棋盘、绘制及房间逻辑。 -->
<template>
  <BubbleClassic v-if="screen === 'classic'" @menu="home" />
  <GameShell
    v-else
    class="bb-shell gs-on-dark"
    :title="$t('games.embedded.bubble.title')"
    :sound="true"
    :default-wide="true"
    :room-mode="play.active"
    :on-back="play.active ? goBack : null"
    :new-game="!play.active && !!state"
    :new-game-confirm="screen === 'game' || screen === 'handoff'"
    @new-game="home"
    :rules-pages="[text('how'), text('special'), text('multi')]"
  >
    <template #rules="{ page }">
      <p v-for="line in rules[page]" :key="line">{{ text(line) }}</p>
    </template>

    <BubbleMenu v-if="screen === 'menu'" :text="text" :level="suggested" :locale="locale" @choose="choose" />

    <section v-if="state" class="bb-game">
      <div class="bb-meta">
        <div class="bb-mission">
          <span>{{ stageName }}</span>
          <strong v-if="state.goal"><BubbleOrb :value="7" />{{ text('rescue') }} {{ hud.saved }}/{{ state.goal }}</strong>
          <strong v-else-if="state.mode === 'story'">{{ text('clear') }}</strong>
          <strong v-else-if="local">{{ text(waitingOpponent ? 'turnHint' : 'left', { n: turnLeft }) }}</strong>
          <strong v-else>{{ text('wave', { n: hud.wave }) }}</strong>
        </div>
        <div class="bb-numbers">
          <span
            ><small>{{ text('score') }}</small
            ><b ref="scoreNumber" :aria-label="String(hud.score)">{{ hud.score }}</b></span
          >
          <span v-if="state.limit"
            ><small>{{ text('shots') }}</small
            ><b :class="{ 'is-low': remaining <= 3 }">{{ remaining }}</b></span
          >
          <span v-if="hud.untilPush"
            ><small>{{ text('push') }}</small
            ><b :class="{ 'is-low': hud.untilPush === 1 }">{{ hud.untilPush }}</b></span
          >
          <span v-if="!state.limit"
            ><small>{{ text('best') }}</small
            ><b>{{ Math.max(previousBest, hud.score) }}</b></span
          >
        </div>
      </div>
      <div class="bb-table">
        <BubbleBoard
          ref="board"
          :state="hud"
          :text="text"
          :hint="hint"
          :sound="sound"
          :active="active"
          @fire="launch"
          @impact="impact"
          @settled="settled"
        />
        <BubbleRewards :state="hud" :hit="hit" :text="text" />
        <img :src="dragon" class="bb-sidekick" :class="{ 'is-cheering': !!hit }" alt="" />
      </div>
      <div v-if="local" class="bb-opponents">
        <span v-for="(b, i) in boards" :key="i" :class="{ 'is-me': i === player }"
          >{{ text('player', { n: i + 1 }) }} <b>{{ i === player ? hud.score : b.score }}</b></span
        >
      </div>
      <div v-else-if="play.active && !play.coop" class="bb-opponents">
        <span v-for="s in scores" :key="s.userId" :class="{ 'is-me': s.userId === play.myId }"
          >{{ s.name }} <b>{{ s.userId === play.myId ? hud.score : s.score }}</b></span
        >
      </div>
    </section>

    <div v-if="screen !== 'menu' && (screen !== 'game' || roomPanel)" class="bb-cover" :class="{ 'over-board': !!state }">
      <div class="bb-panel" :class="{ 'is-map': screen === 'levels' }">
        <template v-if="screen === 'levels'">
          <div class="bb-panel-title">
            <h2>{{ text('map') }}</h2>
            <b>★ {{ progress.stars.reduce((sum, n) => sum + n, 0) }} / {{ LEVEL_COUNT * 3 }}</b>
          </div>
          <div class="bb-levels">
            <button type="button" v-for="n in LEVEL_COUNT" :key="n" :class="{ 'is-next': n === suggested }" @click="start('story', n)">
              <b>{{ n }}</b
              ><span>{{ text('names.' + (n - 1)) }}</span>
              <span class="bb-stars"><i v-for="s in 3" :key="s" :class="{ lit: progress.stars[n - 1] >= s }">★</i></span>
            </button>
          </div>
          <button type="button" class="bb-secondary" @click="home">{{ text('back') }}</button>
        </template>

        <template v-else-if="screen === 'online'">
          <h2>{{ text('friends') }}</h2>
          <p>{{ text('onlineHint') }}</p>
          <button
            type="button"
            v-for="mode of ['pk', 'coop']"
            :key="mode"
            class="bb-choice"
            :disabled="opening"
            @click="openRoom(mode.toUpperCase())"
          >
            <BubbleOrb :value="mode === 'pk' ? 1 : 7" />
            <span
              ><b>{{ text(mode) }}</b
              ><small>{{ text(mode + 'Hint') }}</small></span
            >
            <el-icon><ArrowRightBold /></el-icon>
          </button>
          <button type="button" class="bb-secondary" :disabled="opening" @click="home">{{ text('back') }}</button>
        </template>

        <template v-else-if="screen === 'local' || screen === 'handoff'">
          <h2>{{ screen === 'local' ? text('local') : text('turn', { n: player + 1 }) }}</h2>
          <p>{{ screen === 'local' ? text('localHint') : text('left', { n: turnLeft }) }}</p>
          <div class="bb-row">
            <button type="button" class="bb-primary" @click="screen === 'local' ? start('duel') : resume()">
              {{ screen === 'local' ? text('first') : text('ready') }}
            </button>
            <button v-if="screen === 'local'" type="button" class="bb-secondary" @click="home">{{ text('back') }}</button>
          </div>
        </template>

        <template v-else-if="play.active">
          <h2>{{ roomTitle }}</h2>
          <BubbleSummary
            v-if="play.coop && state && !invalidRoom && state.status !== 'playing'"
            :state="state"
            :stars="stars"
            :sound="sound"
            :text="text"
            coop
          />
          <p v-else-if="play.coop && state">{{ text('team') }} · {{ state.score }}</p>
          <ol v-if="!play.coop && state && !invalidRoom" class="bb-standings">
            <li v-for="s in scores" :key="s.userId" :class="{ 'is-me': s.userId === play.myId }">
              <span>{{ s.name }}</span
              ><small>{{ s.finished ? text('finished') : text('shotsCount', { n: s.shots }) }}</small
              ><b>{{ s.score }}</b>
            </li>
          </ol>
          <div class="bb-row">
            <button v-if="reportFailed" type="button" class="bb-primary" @click="retryReport">{{ text('resend') }}</button>
            <button v-else-if="syncing && !play.loading" type="button" class="bb-primary" @click="play.load()">
              {{ text('reconnect') }}
            </button>
            <button type="button" class="bb-secondary" @click="goBack">{{ text('roomReturn') }}</button>
          </div>
        </template>

        <template v-else-if="screen === 'result'">
          <h2 aria-live="polite">{{ resultTitle }}</h2>
          <ol v-if="local" class="bb-standings">
            <li v-for="(b, i) of boards" :key="i">
              <span>{{ text('player', { n: i + 1 }) }}</span>
              <small>{{ text('highest') }} {{ b.bestCombo }}</small>
              <b>{{ b.score }}</b>
            </li>
          </ol>
          <BubbleSummary
            v-else
            :state="state"
            :stars="stars"
            :sound="sound"
            :text="text"
            :previous-best="previousBest"
            :best="state.mode === 'story' ? progress.scores[state.level - 1] : progress.endless"
          />
          <div class="bb-row">
            <button type="button" v-if="stars && state.level < LEVEL_COUNT" class="bb-primary" @click="start('story', state.level + 1)">
              {{ text('next') }}
            </button>
            <button
              type="button"
              :class="stars && state.level < LEVEL_COUNT ? 'bb-secondary' : 'bb-primary'"
              @click="start(state.mode, state.level)"
            >
              {{ state.mode === 'story' ? text('again') : text('retry') }}
            </button>
            <button type="button" class="bb-secondary" @click="home">{{ text('menu') }}</button>
          </div>
        </template>
      </div>
    </div>
  </GameShell>
</template>
<script setup>
import { defineAsyncComponent, computed, inject, onBeforeUnmount, onMounted, ref, shallowRef, watch } from 'vue'
import { useRoute } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { ArrowRightBold } from '@element-plus/icons-vue'
import { gsap } from 'gsap'
import GameShell from '@/components/games/GameShell.vue'
import BubbleMenu from '@/components/games/bubble/BubbleMenu.vue'
import BubbleBoard from '@/components/games/bubble/BubbleBoard.vue'
import BubbleRewards from '@/components/games/bubble/BubbleRewards.vue'
import BubbleSummary from '@/components/games/bubble/BubbleSummary.vue'
import BubbleOrb from '@/components/games/bubble/BubbleOrb.vue'
import messages from '@/components/games/bubble/messages'
import { createGame, shoot, LEVEL_COUNT } from '@/utils/games/bubbleEngine'
import { earnedStars, readProgress, recordProgress, nextPlayer, TURN_SIZE } from '@/utils/games/bubbleSession'
import { createBubbleSound } from '@/utils/games/bubbleSound'
import { gameMuted } from '@/utils/games/gameSound'
import { useBubbleRoom } from '@/composables/useBubbleRoom'
import { SUN_LIGHT_KEY } from '@/utils/useSunLight'
import dragon from '@/assets/games/bubble/dragon.svg'

const { t: text, locale } = useI18n({ useScope: 'local', messages })
const rules = [
  ['rulesAim', 'rulesKeyboard', 'rulesPop'],
  ['rulesGoal', 'rulesBomb', 'rulesSpecial', 'rulesEndless'],
  ['localHint', 'rulesRoom'],
]
const sunLight = inject(SUN_LIGHT_KEY, null)
const sound = createBubbleSound()
watch(gameMuted, sound.mute)
const board = ref(null)
const state = shallowRef(null)
// 房间与存档立即接收新局面，计分牌和道具只在命中帧切换。
const flyingFrom = shallowRef(null)
const hud = computed(() => flyingFrom.value ?? state.value)
const hit = shallowRef(null)
const scoreNumber = ref(null)
const previousBest = ref(0)
const boards = shallowRef([])
const BubbleClassic = defineAsyncComponent(() => import('@/components/games/bubble/BubbleClassic.vue'))
const screen = ref(useRoute().query.room ? 'game' : 'menu')
const player = ref(0)
const animating = ref(false)
const { play, fire, canShoot, openRoom, opening, goBack, scores, syncing, reportFailed, retryReport } = useBubbleRoom({ onState })
const progress = ref(readProgress(play.myId))
const suggested = computed(() => {
  const incomplete = progress.value.stars.indexOf(0)
  return incomplete < 0 ? 1 : incomplete + 1
})
const remaining = computed(() => hud.value.limit - hud.value.shots)
const waitingOpponent = computed(() => boards.value[1 - player.value]?.status === 'playing')
const turnLeft = computed(() => {
  if (!waitingOpponent.value) return remaining.value
  const taken = hud.value.shots % TURN_SIZE
  if (hud.value.status !== 'playing' || (!taken && animating.value && !flyingFrom.value)) return 0
  return Math.min(remaining.value, TURN_SIZE - taken)
})
const local = computed(() => boards.value.length === 2)
const stars = computed(() => earnedStars(state.value))
const invalidRoom = computed(
  () =>
    play.gone ||
    (play.room && (!play.myMember || play.roomGameCode !== 'game_bubble' || !play.room.roundToken || (!play.playing && !play.ended))),
)
const roomPanel = computed(
  () =>
    play.active &&
    (invalidRoom.value ||
      !state.value ||
      (!animating.value &&
        (reportFailed.value ||
          syncing.value ||
          play.ended ||
          state.value.status !== 'playing' ||
          (play.myMember?.finishedAt && !play.isSpectator)))),
)
const active = computed(
  () =>
    screen.value === 'game' &&
    !animating.value &&
    !roomPanel.value &&
    !!state.value &&
    state.value.status === 'playing' &&
    (!play.active || canShoot.value),
)

const stageName = computed(() => {
  if (play.isSpectator) return text('watch')
  if (local.value) return text('player', { n: player.value + 1 })
  if (play.active) return text(play.coop ? 'coop' : 'pk')
  if (state.value.mode === 'endless') return text('endless')
  const n = state.value.level
  return text('level', { n }) + ' · ' + text('names.' + (n - 1))
})
const hint = computed(() => {
  if (!active.value) return ''
  const s = state.value
  if (s.untilPush === 1) return text('dropHint')
  if (s.level === 1 && s.mode === 'story' && s.charge === 100) return text('bombHint')
  if (!s.shots && s.mode === 'story') {
    if (s.level === 1) return text('initial')
    if (s.level === 5) return text('rockHint')
    if (s.level === 7) return text('iceHint')
    if (s.goal && s.level <= 4) return text('rescueHint')
  }
  return ''
})
const resultTitle = computed(() => {
  if (local.value) {
    const first = boards.value[0].score
    const second = boards.value[1].score
    return first === second ? text('draw') : text('won', { n: first > second ? 1 : 2 })
  }
  if (state.value.status === 'won') {
    if (!play.active && progress.value.stars.every(Boolean)) return text('allClear')
    return text(state.value.goal ? 'rescued' : 'cleared')
  }
  return text(state.value.limit && remaining.value === 0 ? 'spent' : 'lost')
})
const roomTitle = computed(() => {
  if (invalidRoom.value) return text('invalid')
  if (reportFailed.value) return text('report')
  if (!state.value || syncing.value) return text('joining')
  if (play.coop && state.value.status !== 'playing') return resultTitle.value
  if (play.ended) return text(play.coop ? 'roomEnd' : 'standings')
  return text('roomWait')
})

function home() {
  sound.click()
  clearEffects()
  state.value = null
  boards.value = []
  animating.value = false
  screen.value = 'menu'
}
function choose(mode) {
  if (mode === 'story' || mode === 'endless') start(mode, suggested.value)
  else {
    sound.click()
    screen.value = mode
  }
}
function resume() {
  sound.click()
  board.value?.reset(true)
  screen.value = 'game'
  animating.value = false
}
function start(mode, level = 1) {
  const seed = mode === 'story' ? level * 701 : Math.floor(Math.random() * 2147483647)
  clearEffects()
  previousBest.value = mode === 'story' ? progress.value.scores[level - 1] : progress.value.endless
  state.value = createGame({ mode, level, seed })
  // 引擎每发返回新状态，开局共享同一个只读初始盘面。
  boards.value = mode === 'duel' ? [state.value, state.value] : []
  player.value = 0
  resume()
}
function launch(action) {
  if (!active.value) return
  if (play.active) {
    fire(action)
    return
  }
  const result = shoot(state.value, action)
  if (!result) return
  if (local.value) {
    const next = boards.value.slice()
    next[player.value] = result.state
    boards.value = next
  } else recordProgress(play.myId, progress.value, result.state)
  onState(result.state, result)
}
function onState(next, result) {
  const before = state.value
  clearEffects()
  state.value = next
  if (before && result && board.value) {
    animating.value = true
    flyingFrom.value = before
    const handoff = local.value && nextPlayer(boards.value, player.value) !== player.value
    board.value.animate(before, result, handoff)
  } else {
    animating.value = false
    board.value?.reset()
  }
}
function clearEffects() {
  flyingFrom.value = null
  hit.value = null
}
function impact(result, before) {
  flyingFrom.value = null
  if (!result.points) return
  const { state: after } = result
  hit.value = {
    ...result,
    rescued: after.saved - before.saved,
    waveClear: after.wave > before.wave,
    charged: after.charge === 100 && before.charge < 100 && after.status === 'playing',
  }
}
watch(
  hit,
  (reward, _, onCleanup) => {
    const el = scoreNumber.value
    if (!el || !reward || window.matchMedia('(prefers-reduced-motion: reduce)').matches) return
    const total = reward.state.score
    const pulse = gsap.timeline()
    pulse.fromTo(
      el,
      { textContent: total - reward.points },
      { textContent: total, snap: { textContent: 1 }, ease: 'power2.out', duration: 0.38 },
    )
    pulse.fromTo(el, { scale: 1.27, color: '#ffea66' }, { scale: 1, color: '#fff', duration: 0.48, clearProps: 'transform,color' }, 0)
    onCleanup(() => {
      pulse.kill()
      el.style.removeProperty('color')
      el.style.removeProperty('transform')
      if (hud.value) el.textContent = String(hud.value.score)
    })
  },
  { flush: 'post' },
)
function settled() {
  animating.value = false
  if (play.active) return
  if (!local.value) {
    if (state.value.status !== 'playing') screen.value = 'result'
    return
  }
  const next = nextPlayer(boards.value, player.value)
  if (next === null) screen.value = 'result'
  else if (next !== player.value) {
    clearEffects()
    player.value = next
    state.value = boards.value[next]
    board.value.reset()
    screen.value = 'handoff'
  }
}

onMounted(() => sunLight?.suspendEffects())
onBeforeUnmount(() => {
  sound.close()
  sunLight?.restoreEffects()
})
</script>
<style scoped>
.bb-shell.gs-on-dark {
  --bb-span: 100%;
  --gs-accent: #097d94;
  --gs-bg: url('@/assets/games/bubble/reef.svg') center / var(--bb-span) 100% no-repeat #074475;
  color: #f3ffff;
}
html.dark .bb-shell.gs-on-dark {
  --gs-bg: linear-gradient(#0316332e, #00204140), url('@/assets/games/bubble/reef.svg') center / var(--bb-span) 100% no-repeat #093960;
}
@media (orientation: portrait) {
  .bb-shell.gs-on-dark {
    --bb-span: 150%;
  }
}
.bb-game {
  --top: clamp(54px, 9cqh, 82px);
  --foot: 16px;
  --size: min(calc(100cqw - 18px), calc((100cqh - var(--top) - var(--foot)) * 5 / 7));
  display: grid;
  grid-template-areas: 'meta' 'board' 'vs';
  grid-template-rows: var(--top) auto var(--foot);
  width: var(--size);
  color: white;
  font-variant-numeric: tabular-nums;
}
.bb-game:has(.bb-opponents) {
  --foot: 50px;
}
.bb-meta {
  grid-area: meta;
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding-bottom: 12px;
  line-height: 1.15;
  gap: 6px;
  font-size: clamp(11px, 1.65cqh, 16px);
  text-shadow:
    0 1px 3px #003866,
    0 1px 8px #002546;
}
.bb-mission {
  display: grid;
  gap: 3px;
  white-space: nowrap;
  min-width: 0;
}
.bb-mission > span {
  font-weight: 700;
  overflow: hidden;
  text-overflow: ellipsis;
}
.bb-mission strong {
  display: flex;
  align-items: center;
  gap: 4px;
  color: #ffed93;
  font-size: 1.2em;
}
.bb-mission .bb-orb {
  width: 1.35em;
}
.bb-numbers {
  display: flex;
  align-items: center;
  gap: clamp(9px, 2.4cqh, 24px);
}
.bb-numbers span {
  display: grid;
  gap: 2px;
  text-align: right;
}
.bb-numbers b {
  font-size: 1.45em;
  font-weight: 900;
}
.bb-numbers small {
  white-space: nowrap;
  font-size: 1em;
  font-weight: 600;
}
.bb-numbers b.is-low {
  color: #ffac96;
}
.bb-table {
  grid-area: board;
  position: relative;
  width: 100%;
  isolation: isolate;
}
.bb-sidekick {
  position: absolute;
  width: 34%;
  right: 101%;
  bottom: 2%;
  pointer-events: none;
  filter: drop-shadow(0 6px 6px #00294f55);
}
@media (prefers-reduced-motion: no-preference) {
  .bb-sidekick.is-cheering {
    animation: cheer 560ms ease-out;
    transform-origin: 50% 90%;
  }
}
@keyframes cheer {
  12% {
    transform: scale(1.05, 0.92);
  }
  45% {
    transform: translateY(-17%) rotate(-9deg);
  }
  81% {
    transform: scale(1.04, 0.95);
  }
}
.bb-table:has(.bb-field:active) .bb-rewards {
  opacity: 0.2;
}
.bb-opponents {
  grid-area: vs;
  display: flex;
  align-items: center;
  justify-content: safe center;
  gap: 12px;
  padding-top: 12px;
  overflow: auto;
  font-size: clamp(12px, 1.8cqh, 17px);
  font-weight: 700;
  text-shadow: 0 2px 3px #001c4d;
  scrollbar-width: none;
}
.bb-opponents span {
  white-space: nowrap;
}
.is-me,
.bb-panel b {
  color: #ffe480;
}
.bb-cover {
  position: absolute;
  inset: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  color: white;
}
.bb-cover.over-board {
  background: #00244e5c;
}
.bb-panel {
  width: min(440px, 96%);
  padding: clamp(16px, 4cqh, 34px) clamp(16px, 3cqw, 30px);
  max-height: 96%;
  overflow: auto;
  overscroll-behavior: contain;
  text-align: center;
  background: linear-gradient(#10587af7, #063364fa);
  border: 2px solid #73dfea;
  box-shadow:
    inset 0 0 0 4px #409bb24a,
    0 6px 0 #052b54,
    0 18px 34px #0220485e;
  border-radius: 28px;
  font-size: clamp(14px, 2cqh, 17px);
  line-height: 1.6;
  scrollbar-width: thin;
}
.bb-panel h2 {
  margin: 0;
  color: white;
  font-size: clamp(21px, 4.2cqh, 30px);
  line-height: 1.25;
  font-weight: 950;
  text-shadow: 0 3px #063668;
}
.bb-panel p {
  margin: 14px 0 18px;
  color: #dcf7ff;
  text-wrap: pretty;
}
.bb-panel p b {
  font-size: 1.23em;
  padding-inline: 4px;
}
.bb-panel button {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-height: 42px;
  border-radius: 24px;
  color: white;
  font: inherit;
  font-weight: 800;
  line-height: 1.2;
  padding: 9px 18px;
  border: 1px solid #9deaff78;
  background: #2184ab69;
  cursor: pointer;
  touch-action: manipulation;
}
.bb-panel button:focus-visible {
  outline: 2px solid white;
  outline-offset: 3px;
}
.bb-panel button:disabled {
  opacity: 0.6;
  cursor: default;
}
.bb-row {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 12px;
  flex-wrap: wrap;
  margin-top: 18px;
}
.bb-panel .bb-primary,
.bb-levels button.is-next {
  background: linear-gradient(#fff18a, #ffb932);
  border: 2px solid #fff3a8;
  box-shadow: 0 4px #c9531a;
  color: #753300;
}
.bb-panel button:enabled:active {
  transform: translateY(2px);
}
.bb-panel .bb-choice {
  display: flex;
  width: 100%;
  margin: 0 auto 15px;
  text-align: left;
  justify-content: space-between;
  gap: 14px;
  padding: 14px;
  border-radius: 18px;
}
.bb-choice span {
  flex: 1;
}
.bb-choice b {
  display: block;
  font-size: 1.16em;
  margin-bottom: 4px;
}
.bb-choice small {
  font-weight: 500;
  line-height: 1.35;
}
.bb-choice .bb-orb {
  width: 42px;
}
.bb-panel.is-map {
  width: min(610px, 97%);
}
.bb-panel-title {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 18px;
}
.bb-levels {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 10px;
  margin-bottom: 20px;
}
.bb-levels button {
  display: flex;
  flex-direction: column;
  border-radius: 16px;
  padding: 8px 1px;
  gap: 4px;
  font-size: clamp(10px, 1.9cqw, 14px);
}
.bb-levels b {
  font-size: 1.7em;
  color: inherit;
}
.bb-stars {
  color: #729bb7;
  font-size: 1.15em;
  line-height: 1.16;
  display: flex;
  justify-content: center;
  gap: 0.12em;
}
.bb-stars i {
  font-style: normal;
}
.bb-stars i.lit {
  color: #ffda4b;
  text-shadow: 0 1px #de7c25;
}
.is-next .bb-stars {
  color: #a75311;
}
.is-next .bb-stars i.lit {
  color: #ffface;
}
.bb-standings {
  padding: 0;
  list-style: none;
}
.bb-standings li {
  display: flex;
  gap: 12px;
  margin: 6px 0;
  align-items: center;
}
.bb-standings li span {
  flex: 1;
  text-align: left;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
@media (hover: hover) {
  .bb-panel button:hover {
    border-color: white;
    filter: brightness(1.12);
  }
}
@container (width < 490px) {
  .bb-levels {
    grid-template-columns: repeat(3, 1fr);
    gap: 8px;
  }
  .bb-levels button {
    font-size: 12px;
  }
  .bb-panel {
    padding: 18px 12px;
  }
  .bb-panel .bb-row button {
    padding: 8px 13px;
  }
}
@container (aspect-ratio < 1.24 / 1) {
  .bb-sidekick {
    display: none;
  }
}
@container (height < 470px) and (aspect-ratio > 1.1 / 1) {
  .bb-game,
  .bb-game:has(.bb-opponents) {
    --size: min(calc(100cqw - 148px), calc((100cqh - 22px) * 5 / 7));
    grid-template-columns: 116px var(--size);
    grid-template-areas: 'meta board' 'vs board';
    grid-template-rows: 1fr auto;
    gap: 10px 20px;
    width: auto;
  }
  .bb-meta {
    display: flex;
    flex-direction: column;
    align-items: stretch;
    justify-content: center;
    gap: 18px;
    padding: 0;
  }
  .bb-numbers {
    flex-direction: column;
    align-items: stretch;
  }
  .bb-numbers span {
    display: flex;
    align-items: center;
    justify-content: space-between;
  }
  .bb-opponents {
    align-items: flex-start;
    flex-direction: column;
    max-height: 24cqh;
    gap: 2px;
    padding: 0;
  }
  .bb-sidekick {
    display: none;
  }
  .bb-levels {
    gap: 6px;
    margin-bottom: 10px;
  }
  .bb-levels button {
    display: grid;
    grid-template-columns: 1.4em auto;
    gap: 2px;
    border-radius: 11px;
    padding: 4px;
  }
  .bb-levels b {
    grid-row: span 2;
    font-size: 1.4em;
  }
  .bb-panel-title {
    margin-bottom: 10px;
  }
  .bb-panel .bb-choice {
    margin-bottom: 8px;
    padding: 8px;
  }
  .bb-panel p {
    margin: 8px 0;
  }
}
</style>
