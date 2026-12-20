<template>
  <GameShell class="arrow-escape" :title="tr('title')" body-align="stretch" sound default-wide>
    <template #settings>
      <el-button-group>
        <el-button
          v-for="name in ['flat', 'cube']"
          :key="name"
          size="small"
          :class="'ae-' + name"
          :aria-pressed="mode === name"
          :type="mode === name ? 'primary' : 'default'"
          @click="switchMode(name)"
        >
          <el-icon><Grid v-if="name === 'flat'" /><Box v-else /></el-icon>
          <span>{{ tr(name) }}</span>
        </el-button>
      </el-button-group>
    </template>
    <template #actions>
      <el-button size="small" class="ae-undo" :disabled="!canUndo" @click="undo">{{ tr('undo') }}</el-button>
      <el-button size="small" class="ae-restart" :disabled="winning" @click="restart">{{ tr('restart') }}</el-button>
      <el-button size="small" class="ae-hint" type="primary" :disabled="winning" @click="hint">
        <el-icon><Sunny /></el-icon><span>{{ tr('hint') }}</span>
      </el-button>
    </template>
    <template #rules>
      <p>
        <strong>{{ tr('rules.goal') }}</strong>
      </p>
      <ul>
        <li>{{ tr('yarnRule') }}</li>
        <li v-for="item in ['flat', 'cube', 'zoom', 'keys', 'save']" :key="item">{{ tr('rules.' + item) }}</li>
      </ul>
    </template>

    <div class="ae-stage" :style="scenery">
      <div class="ae-play">
        <h2 class="ae-level">
          <svg viewBox="0 0 66 40" aria-hidden="true"><path :d="wing" /></svg>
          <span>{{ tr('level', { n: level }) }}</span>
          <svg viewBox="0 0 66 40" aria-hidden="true"><path :d="wing" /></svg>
        </h2>
        <div class="ae-stats">
          <span>{{ tr(easyLevel(level) ? 'easy' : 'hard') }} · {{ remaining }}</span>
          <strong :key="combo" :class="{ hot: combo >= 12 }" :style="{ '--kick': 1 + intensity(combo) * 0.35 }"
            >{{ tr('combo') }} ×{{ combo }}</strong
          >
          <button type="button" :aria-label="tr('collection') + ' ' + tr('meters', { n: yarn })" @click="album = true">
            🧶 {{ tr('meters', { n: yarn }) }} ›
          </button>
        </div>
        <div class="ae-frame">
          <div class="ae-surface">
            <canvas
              ref="boardEl"
              class="arrow-board"
              tabindex="0"
              role="application"
              :aria-label="tr('board', { mode: tr(mode), n: level, count: remaining })"
              :aria-description="tr('rules.keys')"
              @wheel.prevent="wheel"
              @pointerdown="down"
              @pointermove="move"
              @pointerup="up"
              @pointercancel="cancel"
              @lostpointercapture="cancel"
              @pointerleave="leave"
              @contextmenu.prevent
              @blur="blur"
              @keydown="keydown"
            />
            <template v-if="mode === 'cube' && !zoomed && !winning">
              <span class="ae-rotate"
                ><el-icon><Refresh /></el-icon>{{ tr('drag') }}</span
              >
              <button type="button" class="ae-focus" :aria-label="tr('recenter')" :title="tr('recenter')" @click="home">
                <el-icon><Aim /></el-icon>
              </button>
            </template>
            <div v-if="victory" class="ae-win" role="status">
              <YarnDoll v-if="won" :kind="won" class="ae-prize" />
              <strong>{{ won ? tr('won', { name: tr(won) }) : tr('cleared') }}</strong>
              <small>{{ tr('earned', { n: gained }) }} · {{ tr('best', { n: best }) }}</small>
              <small>{{ tr('next', { n: level + 1 }) }}</small>
            </div>
            <canvas ref="effectsEl" class="ae-effects" aria-hidden="true" />
          </div>
          <button
            v-if="zoomed && !winning"
            type="button"
            class="ae-focus ae-reset"
            :title="tr('reset')"
            :aria-label="tr('reset')"
            @click="overview"
          >
            <el-icon><FullScreen /></el-icon>
          </button>
        </div>
        <span class="ae-live" role="status">{{ announcement }}</span>
      </div>
    </div>
    <el-dialog v-model="album" :title="tr('collection')" class="dialog-sm" append-to-body>
      <div class="ae-total">
        <b>🧶 {{ tr('meters', { n: yarn }) }}</b
        ><span>{{ tr('left', { n: nextGoal(yarn) - yarn }) }} · {{ tr(dolls[count % dolls.length]) }}</span>
      </div>
      <el-progress :percentage="100 * (1 - (nextGoal(yarn) - yarn) / (count ? 100 : 25))" :show-text="false" :stroke-width="9" />
      <div class="ae-dolls">
        <div v-for="(kind, i) in dolls" :key="kind">
          <YarnDoll :kind="kind" :class="{ locked: count <= i }" />
          <b>{{ tr(kind) }}</b>
          <span>{{ count > i ? '×' + Math.ceil((count - i) / dolls.length) : tr('meters', { n: 25 + i * 100 }) }}</span>
        </div>
      </div>
      <p>{{ tr('yarnRule') }}</p>
    </el-dialog>
  </GameShell>
</template>

<script setup>
import { ref, computed } from 'vue'
import YarnDoll from './arrowEscape/YarnDoll.vue'
import { dolls, dollCount, nextGoal, intensity, easyLevel } from '@/utils/games/arrowEscape/rewards'
import { Aim, Box, FullScreen, Grid, Refresh, Sunny } from '@element-plus/icons-vue'
import GameShell from '@/components/games/GameShell.vue'
import seaside from '@/assets/games/arrow-escape/seaside.webp'
import coast from '@/assets/games/arrow-escape/mobile.webp'
import { useArrowEscape } from './arrowEscape/useArrowEscape'

const scenery = { '--ae-wide': 'url("' + seaside + '")', '--ae-tall': 'url("' + coast + '")' }
const wing = 'M64 12C47 13 21 5 2 3Q6 16 21 17L56 20ZM56 23 16 20Q20 29 31 30L50 31ZM51 34 31 33Q38 41 47 39Z'
const {
  tr,
  combo,
  best,
  yarn,
  gained,
  boardEl,
  effectsEl,
  mode,
  level,
  remaining,
  announcement,
  zoomed,
  canUndo,
  victory,
  winning,
  switchMode,
  undo,
  restart,
  hint,
  overview,
  home,
  wheel,
  down,
  move,
  up,
  cancel,
  leave,
  blur,
  keydown,
} = useArrowEscape()
const album = ref(false)
const count = computed(() => dollCount(yarn.value))
const won = computed(() => (count.value > dollCount(yarn.value - gained.value) ? dolls[(count.value - 1) % dolls.length] : null))
</script>

<style scoped>
.ae-stage {
  --ae-wide: none;
  --ae-tall: none;
  width: 100%;
  height: 100%;
  display: grid;
  place-items: center;
  position: relative;
  overflow: hidden;
  isolation: isolate;
  border-radius: var(--gs-radius);
  background: #248fe0 var(--ae-wide) center / 100% 100% no-repeat;
  user-select: none;
  -webkit-user-select: none;
}
.ae-play {
  --board-width: min(95cqw, 90cqh);
  width: var(--board-width);
  position: relative;
  margin-bottom: 2.4cqh;
}
.ae-stats,
.ae-total {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 4px;
  margin-bottom: 1.5cqh;
}
.ae-stats {
  color: #14539b;
  font-weight: 800;
  font-size: clamp(12px, min(2.4cqh, 3.6cqw), 20px);
  background: #f3fbffed;
  border-radius: 22px;
  padding: 3px 4px 3px 12px;
  box-shadow: 0 2px #1873bb55;
}
.ae-stats button {
  border: 0;
  border-radius: 18px;
  background: #ffe594;
  color: #743b16;
  font: inherit;
  cursor: pointer;
  padding: 0.22em 0.65em;
}
.ae-stats strong {
  --kick: 1;
  color: #a33662;
}
.ae-stats .hot {
  color: #c64200;
  text-shadow: 0 0 7px #ffbd24;
}
@media (prefers-reduced-motion: no-preference) {
  .ae-stats strong {
    animation: ae-pop 0.28s ease-out;
  }
}
@keyframes ae-pop {
  40% {
    transform: scale(var(--kick)) rotate(-4deg);
  }
}
.ae-prize {
  width: min(24%, 18cqh);
}
.ae-dolls {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 8px;
  margin: 20px 0;
  text-align: center;
}
.ae-dolls div {
  display: grid;
  gap: 4px;
  justify-items: center;
}
.ae-dolls svg {
  width: 100%;
  max-width: 96px;
}
.locked {
  filter: grayscale(1);
  opacity: 0.4;
}
.ae-level {
  margin: 0 0 1.7cqh;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 0.35em;
  font-size: clamp(18px, min(5.2cqh, 6cqw), 49px);
  font-weight: 900;
  line-height: 1.15;
  color: #fff;
  filter: drop-shadow(0 0.07em #1561ad) drop-shadow(0 0.09em 0.08em #005da97d);
}
.ae-level span {
  paint-order: stroke fill;
  -webkit-text-stroke: 0.13em #1566ba;
  letter-spacing: 0.03em;
}
.ae-level svg {
  width: 1.54em;
  height: 1em;
  fill: currentColor;
}
.ae-level svg:last-child {
  transform: scaleX(-1);
}
.ae-frame {
  --edge: clamp(4px, calc(var(--board-width) * 0.012), 10px);
  --rim: clamp(6px, calc(var(--board-width) * 0.015), 15px);
  --round: clamp(18px, calc(var(--board-width) * 0.055), 48px);
  box-sizing: border-box;
  width: 100%;
  aspect-ratio: 1.17;
  padding: var(--rim);
  position: relative;
  border-radius: var(--round);
  background: linear-gradient(151deg, #fff, #d0f4ff 30%, #e0f9ff 60%, #9ee3ff);
  box-shadow:
    inset 0 0 0 2px #fff,
    0 var(--edge) 0 #77caf7,
    0 calc(var(--edge) * 1.35) 0 #188acf,
    0 16px 30px #005f9952;
}
.ae-surface {
  width: 100%;
  height: 100%;
  position: relative;
  overflow: hidden;
  border-radius: calc(var(--round) - var(--rim) + 1px);
  background: linear-gradient(#fff 55%, #f9fdff);
  box-shadow:
    inset 0 2px 4px 1px #6aa9d34d,
    0 1px 0 #fff;
}
.arrow-board,
.ae-effects {
  position: absolute;
  inset: 0;
  display: block;
  width: 100%;
  height: 100%;
  border-radius: inherit;
}
.arrow-board {
  touch-action: none;
  outline: none;
}
.arrow-board:focus-visible {
  outline: 3px solid #2788e9;
  outline-offset: -4px;
}
.ae-effects,
.ae-rotate,
.ae-win {
  pointer-events: none;
}
.ae-rotate {
  position: absolute;
  bottom: 2%;
  left: 0;
  right: 0;
  display: flex;
  justify-content: center;
  align-items: center;
  gap: 0.4em;
  color: #336fa8;
  font-weight: 650;
  font-size: clamp(12px, calc(var(--board-width) * 0.025), 20px);
}
.ae-focus {
  position: absolute;
  right: 2%;
  top: 2%;
  display: grid;
  place-items: center;
  padding: 0;
  width: clamp(32px, calc(var(--board-width) * 0.068), 48px);
  aspect-ratio: 1;
  border: 1px solid #b5dfff;
  border-radius: 50%;
  color: #1e78d0;
  background: #f3fbff;
  box-shadow: 0 2px 1px #a5cee8aa;
  font-size: clamp(18px, calc(var(--board-width) * 0.042), 28px);
  cursor: pointer;
}
.ae-focus:active {
  transform: translateY(1px);
}
.ae-reset {
  top: auto;
  bottom: 2%;
  right: 1%;
}
.ae-win {
  position: absolute;
  inset: 0;
  display: grid;
  align-content: center;
  justify-items: center;
  gap: 0.5em;
  background: #fffe;
  color: #1765c2;
  font-size: clamp(22px, calc(var(--board-width) * 0.066), 60px);
}
.ae-win strong {
  font-weight: 900;
  color: #ffda3a;
  paint-order: stroke fill;
  -webkit-text-stroke: 0.125em #0e63bf;
  text-shadow: 0 0.075em #0d60b0;
}
.ae-win small {
  font-weight: 650;
  font-size: 0.5em;
}
.ae-live {
  position: absolute;
  height: 1px;
  width: 1px;
  overflow: hidden;
  clip-path: inset(100%);
  white-space: nowrap;
  top: 0;
  left: 0;
}
@container (aspect-ratio < 4/5) {
  .ae-stage {
    background-image: var(--ae-tall);
  }
  .ae-play {
    margin-bottom: 15cqh;
  }
  .ae-level {
    margin-bottom: 3cqh;
    font-size: clamp(22px, 7cqw, 45px);
  }
}
@container (aspect-ratio > 2/1) {
  .ae-stage {
    background-size: cover;
    background-position: center 73%;
  }
}
html.dark .ae-stage {
  background-blend-mode: multiply;
  background-color: #7292b4;
}
html.dark .ae-frame {
  background: linear-gradient(150deg, #8fc8e5, #5799ca);
  box-shadow:
    inset 0 0 0 2px #97ceec,
    0 var(--edge) 0 #26587e,
    0 16px 30px #04264369;
}
html.dark .ae-surface {
  background: linear-gradient(#172d48, #152740);
  box-shadow: inset 0 2px 5px #071a2f;
}
html.dark .ae-rotate {
  color: #abd9ff;
}
html.dark .ae-focus {
  background: #1d4364;
  border-color: #427ba9;
  color: #b1e0ff;
  box-shadow: none;
}
html.dark .ae-win {
  background: #152740ee;
  color: #d9ecff;
}
</style>
