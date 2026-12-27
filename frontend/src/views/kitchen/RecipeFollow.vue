<template>
  <Teleport to="body">
    <dialog
      ref="dialog"
      class="cook-mode"
      :aria-label="name"
      :class="{ large, preparing: showPrep }"
      @cancel.prevent="close"
      @keydown="onKey"
    >
      <header class="cook-top">
        <button type="button" class="square" :aria-label="t('kitchen.guide.close')" @click="close">
          <el-icon><Close /></el-icon>
        </button>
        <strong>{{ name }}</strong>
        <span v-if="awake === true" class="awake"
          ><el-icon><Sunny /></el-icon>{{ t('kitchen.guide.wake') }}</span
        >
        <button
          type="button"
          class="square font-toggle"
          :aria-pressed="large"
          :aria-label="t(large ? 'kitchen.guide.normal' : 'kitchen.guide.bigger')"
          @click="large = !large"
        >
          A<sup>+</sup>
        </button>
        <button v-if="hasPrep" type="button" class="prep-toggle" :aria-expanded="showPrep" @click="showPrep = !showPrep">
          <el-icon><List /></el-icon>{{ t(showPrep ? 'kitchen.guide.back' : 'kitchen.guide.all') }}
        </button>
      </header>
      <div class="cook-body" :class="{ alone: !hasPrep }">
        <aside v-if="hasPrep" class="prep">
          <div class="prep-title">
            <h2>{{ t('kitchen.guide.prep') }}</h2>
            <span aria-live="polite">{{
              t('kitchen.guide.ready', { n: checked.length, total: ingredients.length + equipment.length })
            }}</span>
          </div>
          <h2 v-if="ingredients.length">{{ t('kitchen.guide.totals') }}</h2>
          <label v-for="(item, i) in ingredients" :key="i" :class="{ needed: uses.has(item.name) }">
            <input v-model="checked" type="checkbox" :value="i" />
            <span>{{ item.name }}</span
            ><b>{{ item.quantity }}{{ item.unit }}</b>
          </label>
          <template v-if="equipment.length">
            <h2>{{ t('kitchen.equipment') }}</h2>
            <label v-for="(item, i) in equipment" :key="i">
              <input v-model="checked" type="checkbox" :value="ingredients.length + i" />
              <span>{{ item.name }}</span>
            </label>
          </template>
        </aside>
        <section class="guide">
          <div class="step-top">
            <b aria-live="polite">{{ t('kitchen.guide.progress', { n: index + 1, total: steps.length }) }}</b>
            <progress :value="index + 1" :max="steps.length" :aria-label="t('kitchen.steps')" />
            <span v-if="step.heat" class="heat">{{ t('kitchen.guide.' + step.heat) }}</span>
          </div>
          <div ref="viewport" class="viewport">
            <div
              class="step-inner"
              :key="index"
              :class="{ visual: step.image_url || step.video_url, 'media-only': mediaOnly }"
              @play.capture="solo"
            >
              <div v-if="step.image_url || step.video_url" class="media">
                <RecipeStepVideo v-if="step.video_url" v-model="rotations[index]" :src="assetUrl(step.video_url)" @error="failed = true" />
                <button
                  v-if="step.image_url"
                  type="button"
                  :class="{ thumb: step.video_url }"
                  :aria-label="t('kitchen.guide.openImage')"
                  @click="enlarged = true"
                >
                  <img :src="assetUrl(step.image_url)" :alt="t('kitchen.guide.stepImage', { n: index + 1 })" />
                </button>
              </div>
              <div v-if="!mediaOnly" class="directions">
                <div v-if="step.ingredients.length" class="amounts">
                  <strong>{{ t('kitchen.guide.use') }}</strong>
                  <span v-for="(item, i) in step.ingredients" :key="i"
                    >{{ item.name }} <b>{{ item.quantity }}{{ item.unit }}</b></span
                  >
                </div>
                <p v-if="step.content" aria-live="polite">{{ step.content }}</p>
                <div v-if="step.audio_url" class="voice">
                  <strong
                    ><el-icon><Microphone /></el-icon>{{ t('kitchen.guide.audio') }}</strong
                  >
                  <audio :src="assetUrl(step.audio_url)" controls preload="metadata" @error="failed = true" />
                </div>
                <p v-if="failed" class="fail" role="alert">{{ t('kitchen.guide.mediaError') }}</p>
              </div>
            </div>
          </div>
          <div v-if="owner >= 0" class="running" :class="{ ended: finished }">
            <strong v-if="finished" role="alert">{{ t('kitchen.guide.timed', { n: owner + 1 }) }}</strong>
            <template v-else>
              <span>{{ t('kitchen.guide.step', { n: owner + 1 }) }}</span>
              <button
                type="button"
                class="count"
                :aria-label="t(running ? 'kitchen.guide.pause' : 'kitchen.guide.resume')"
                @click="toggle(index, step.timer_seconds)"
              >
                <el-icon><VideoPause v-if="running" /><VideoPlay v-else /></el-icon><span role="timer">{{ clockText(left) }}</span>
              </button>
            </template>
            <button type="button" @click="reset">{{ t(finished ? 'kitchen.guide.ok' : 'kitchen.guide.cancelTimer') }}</button>
          </div>
          <footer class="cook-foot">
            <button type="button" :disabled="index === 0" @click="move(-1)">
              <el-icon><ArrowLeft /></el-icon>{{ t('kitchen.guide.prev') }}
            </button>
            <button
              v-if="step.timer_seconds && owner === -1"
              type="button"
              class="start-clock"
              :aria-label="t('kitchen.guide.startTimer') + ' ' + clockText(step.timer_seconds)"
              @click="toggle(index, step.timer_seconds)"
            >
              <el-icon><Timer /></el-icon>{{ clockText(step.timer_seconds) }}
            </button>
            <button type="button" class="primary" @click="move(1)">
              {{ t(index === steps.length - 1 ? 'kitchen.guide.finish' : 'kitchen.guide.next')
              }}<el-icon><Check v-if="index === steps.length - 1" /><ArrowRight v-else /></el-icon>
            </button>
          </footer>
        </section>
      </div>
      <div v-if="awake === false" class="wake-note" role="status">{{ t('kitchen.guide.noWake') }}</div>
      <button v-if="enlarged" type="button" class="lightbox" :aria-label="t('kitchen.guide.closeImage')" @click="enlarged = false">
        <img :src="assetUrl(step.image_url)" :alt="t('kitchen.guide.stepImage', { n: index + 1 })" /><el-icon><Close /></el-icon>
      </button>
      <div v-if="confirmExit" class="exit-prompt">
        <section role="alertdialog" :aria-label="t('kitchen.guide.closeTimer')">
          <p>{{ t('kitchen.guide.closeTimer') }}</p>
          <div>
            <button type="button" @click="emit('close')">{{ t('kitchen.guide.close') }}</button>
            <button type="button" class="primary" @click="confirmExit = false">{{ t('kitchen.guide.continue') }}</button>
          </div>
        </section>
      </div>
    </dialog>
  </Teleport>
</template>

<script setup>
import { ref, computed, onMounted, onBeforeUnmount, watch, inject } from 'vue'
import { onBeforeRouteLeave } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { ArrowLeft, ArrowRight, Check, Close, List, Microphone, Sunny, Timer, VideoPause, VideoPlay } from '@element-plus/icons-vue'
import { assetUrl } from '@/utils/assetUrl'
import { clockText } from './recipeSteps'
import { useCookingTimer } from './useCookingTimer'
import RecipeStepVideo from './RecipeStepVideo.vue'

const props = defineProps({
  name: { type: String, required: true },
  steps: { type: Array, required: true },
  ingredients: { type: Array, required: true },
  equipment: { type: Array, required: true },
  start: { type: Number, default: 0 },
})
const emit = defineEmits(['close'])
const releaseShell = inject('holdRecipeShell', null)?.()
const { t } = useI18n()
const dialog = ref(null)
const viewport = ref(null)
const index = ref(props.start)
const checked = ref([])
const rotations = ref({})
const step = computed(() => props.steps[index.value])
const hasPrep = computed(() => props.ingredients.length || props.equipment.length)
const uses = computed(() => new Set(step.value.ingredients.map((i) => i.name.trim())))
const large = ref(false)
const showPrep = ref(false)
const enlarged = ref(false)
const confirmExit = ref(false)
const failed = ref(false)
const mediaOnly = computed(() => {
  const { image_url, video_url, content, ingredients, audio_url } = step.value
  return Boolean((image_url || video_url) && !content.trim() && !ingredients.length && !audio_url && !failed.value)
})
const awake = ref(null)
const { owner, left, running, finished, toggle, reset, tick } = useCookingTimer()
let lock,
  disposed = false,
  oldOverflow,
  pending = false,
  notice
function solo(event) {
  viewport.value?.querySelectorAll('audio,video').forEach((el) => {
    if (el !== event?.target) el.pause()
  })
}
watch([showPrep, enlarged, confirmExit], () => solo())
// 竖屏清单覆盖步骤。转为分栏后清掉覆盖状态，避免下次旋转或退出时仍需要多点一次。
const columns = window.matchMedia('(min-width: 740px) and (min-height: 511px)')
function onLayout() {
  if (columns.matches) showPrep.value = false
}
function onVisibility() {
  if (document.hidden) solo()
  else wake()
}
watch(finished, (done) => {
  if (done) {
    enlarged.value = false
    showPrep.value = false
    confirmExit.value = false
    solo()
  }
})
function move(delta) {
  if (index.value + delta >= props.steps.length) return close()
  if (index.value + delta < 0) return
  solo()
  failed.value = false
  index.value += delta
  viewport.value.scrollTop = 0
}
function close() {
  if (enlarged.value) enlarged.value = false
  else if (confirmExit.value) confirmExit.value = false
  else if (showPrep.value) showPrep.value = false
  else if (owner.value >= 0 && !finished.value) confirmExit.value = true
  else emit('close')
}
function onKey(e) {
  if (confirmExit.value || enlarged.value || showPrep.value || ['AUDIO', 'VIDEO', 'INPUT'].includes(e.target.tagName)) return
  if (e.key === 'ArrowRight' || e.key === 'ArrowLeft') {
    e.stopPropagation()
    e.preventDefault()
    move(e.key === 'ArrowRight' ? 1 : -1)
  }
}
async function wake() {
  tick()
  if (document.hidden || pending || disposed || (lock && !lock.released)) return
  pending = true
  try {
    const next = await navigator.wakeLock.request('screen')
    if (disposed || document.hidden) return void next.release().catch(() => {})
    lock = next
    awake.value = true
    next.addEventListener('release', () => {
      if (lock === next) {
        lock = null
        awake.value = null
      }
    })
  } catch {
    if (!disposed) {
      awake.value = false
      clearTimeout(notice)
      notice = setTimeout(() => {
        if (awake.value === false) awake.value = null
      }, 4500)
    }
  } finally {
    pending = false
  }
}
onBeforeRouteLeave(() => {
  close()
  return false
})
onMounted(() => {
  oldOverflow = document.body.style.overflow
  document.body.style.overflow = 'hidden'
  dialog.value.showModal()
  columns.addEventListener('change', onLayout)
  document.addEventListener('visibilitychange', onVisibility)
  wake()
})
onBeforeUnmount(() => {
  releaseShell?.()
  disposed = true
  solo()
  clearTimeout(notice)
  lock?.release().catch(() => {})
  columns.removeEventListener('change', onLayout)
  document.removeEventListener('visibilitychange', onVisibility)
  document.body.style.overflow = oldOverflow
  dialog.value?.close()
})
</script>

<style scoped>
.cook-mode {
  --pad: clamp(14px, 3vw, 40px);
  --line: 1px solid var(--color-border);
  position: fixed;
  inset: 0;
  z-index: var(--z-immersive);
  margin: 0;
  border: none;
  padding: env(safe-area-inset-top) env(safe-area-inset-right) env(safe-area-inset-bottom) env(safe-area-inset-left);
  box-sizing: border-box;
  width: 100%;
  max-width: none;
  height: 100%;
  height: 100dvh;
  max-height: none;
  overflow: hidden;
  background: var(--color-card);
  color: var(--color-text);
  overscroll-behavior: contain;
}
.cook-mode[open] {
  display: flex;
  flex-direction: column;
}
.cook-mode::backdrop {
  background: var(--overlay-scrim-strong);
}
.cook-mode button {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 7px;
  padding: 8px 14px;
  cursor: pointer;
  font: inherit;
  font-weight: 600;
  color: inherit;
  min-width: 44px;
  min-height: 44px;
  border: 0;
  background: var(--color-bg);
  border-radius: 14px;
  touch-action: manipulation;
}
.cook-mode button:disabled {
  opacity: 0.48;
  cursor: default;
}
.cook-mode button:active:not(:disabled) {
  transform: scale(0.98);
}
.cook-mode button.primary {
  background: var(--leaf-ink);
  color: var(--color-card);
}
.cook-mode button:focus-visible {
  outline: 3px solid var(--leaf-accent);
  outline-offset: -3px;
}
.cook-top,
.step-top,
.prep-title,
.cook-foot,
.running,
.awake {
  display: flex;
  align-items: center;
  gap: 12px;
}
.cook-top {
  padding: 8px var(--pad);
  border-bottom: var(--line);
}
.cook-top strong {
  font-size: clamp(17px, 2.4vw, 25px);
  white-space: nowrap;
  text-overflow: ellipsis;
  overflow: hidden;
  flex: 1;
}
.cook-top .square {
  padding: 0;
  background: transparent;
  font-size: 21px;
  gap: 0;
}
.cook-top .font-toggle {
  font-size: 19px;
}
.font-toggle[aria-pressed='true'] {
  color: var(--leaf-ink);
  background: var(--leaf-wash);
}
.awake {
  color: var(--color-text-secondary);
  font-size: 14px;
  gap: 6px;
}
.cook-top .prep-toggle {
  display: none;
}
.cook-body {
  flex: 1;
  min-height: 0;
  display: grid;
  grid-template-columns: clamp(230px, 28vw, 380px) minmax(0, 1fr);
}
.cook-body.alone {
  grid-template-columns: 1fr;
}
.prep {
  padding: var(--pad) clamp(14px, 2vw, 28px);
  background: var(--color-bg);
  overflow: auto;
  overscroll-behavior: contain;
  overflow-wrap: anywhere;
  border-right: var(--line);
}
.prep-title {
  justify-content: space-between;
  margin-bottom: 12px;
  flex-wrap: wrap;
}
.prep h2 {
  margin: 0;
  font-size: clamp(18px, 2vw, 24px);
}
.prep-title span,
.prep p {
  color: var(--color-text-secondary);
}
.prep label {
  min-height: 54px;
  padding: 8px 10px;
  display: grid;
  grid-template-columns: auto 1fr auto;
  align-items: center;
  gap: 12px;
  cursor: pointer;
  font-size: clamp(17px, 1.8vw, 22px);
  border-radius: 12px;
  margin: 4px 0;
}
.prep label b {
  max-width: 9ch;
}
.prep input {
  width: 21px;
  height: 21px;
  accent-color: var(--leaf-ink);
  margin: 0;
}
.needed {
  background: var(--leaf-wash);
  color: var(--leaf-ink);
  font-weight: 650;
}
.prep input:checked + span {
  text-decoration: line-through;
}
.prep > h2 {
  padding-top: 22px;
}
.prep p {
  font-size: 18px;
  line-height: 1.6;
}
.guide {
  min-height: 0;
  min-width: 0;
  width: min(100%, 1230px);
  margin: auto;
  height: 100%;
  display: flex;
  flex-direction: column;
}
.step-top {
  padding: clamp(10px, 2vh, 22px) var(--pad);
  font-size: clamp(16px, 1.85vw, 21px);
}
.step-top progress {
  flex: 1;
  height: 6px;
  min-width: 20px;
  appearance: none;
  border: none;
  border-radius: 6px;
  background: var(--color-bg);
  overflow: hidden;
  accent-color: var(--leaf-ink);
}
.step-top progress::-webkit-progress-bar {
  background: var(--color-bg);
}
.step-top progress::-webkit-progress-value {
  background: var(--leaf-ink);
}
.heat {
  font-weight: 700;
  color: var(--color-accent);
}
.viewport {
  min-height: 0;
  flex: 1;
  padding: 0 var(--pad);
  overflow: auto;
  overscroll-behavior: contain;
}
.step-inner {
  display: flex;
  justify-content: center;
  flex-direction: column;
  min-height: 100%;
  gap: clamp(12px, 2.4dvh, 26px);
  padding: 0 0 16px;
}
.media {
  display: flex;
  gap: 10px;
  justify-content: center;
  position: relative;
}
.media .step-video,
.media img {
  width: 100%;
  height: clamp(170px, 41dvh, 540px);
  object-fit: contain;
  border-radius: 18px;
  background: var(--color-bg);
}
.media img {
  display: block;
}
.media button {
  padding: 0;
  width: 100%;
  background: transparent;
}
.media .thumb {
  position: absolute;
  top: 10px;
  right: 10px;
  width: 20%;
  max-width: 110px;
  background: var(--color-card);
  padding: 3px;
}
.media .thumb img {
  height: clamp(55px, 9dvh, 84px);
  border-radius: 11px;
  object-fit: cover;
}
.directions {
  display: grid;
  gap: clamp(13px, 2.4dvh, 28px);
  min-width: 0;
  overflow-wrap: anywhere;
}
.directions p {
  white-space: pre-wrap;
  font-size: clamp(23px, 3.2vw, 39px);
  line-height: 1.57;
  margin: 0;
  font-weight: 550;
  letter-spacing: 0.015em;
}
.large .directions p {
  font-size: clamp(30px, 4.1vw, 54px);
}
.amounts {
  display: flex;
  flex-wrap: wrap;
  gap: 6px 22px;
  color: var(--leaf-ink);
  font-size: clamp(19px, 2.3vw, 30px);
  font-weight: 550;
}
.amounts strong {
  align-self: center;
  font-size: 0.8em;
  color: var(--color-text-secondary);
}
.large .amounts,
.large .prep label {
  font-size: clamp(23px, 2.7vw, 34px);
}
.voice {
  min-width: 0;
  max-width: 560px;
  display: grid;
  gap: 10px;
  color: var(--color-text-secondary);
}
.voice strong {
  display: flex;
  align-items: center;
  gap: 7px;
  font-size: 17px;
}
.voice audio {
  width: 100%;
  min-width: 0;
}
.directions .fail {
  color: var(--color-expense);
  font-size: 16px;
}
.cook-foot {
  padding: clamp(10px, 2vh, 18px) var(--pad);
  border-top: var(--line);
}
.cook-foot button {
  flex: 1;
  min-height: clamp(56px, 8vh, 78px);
  font-size: clamp(18px, 2.2vw, 26px);
  font-variant-numeric: tabular-nums;
}
.cook-foot .primary {
  flex: 1.3;
}
.cook-foot .start-clock,
.running {
  background: var(--leaf-wash);
  color: var(--leaf-ink);
}
.running {
  padding: 6px var(--pad);
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 6px;
  font-size: 17px;
}
.running button {
  background: transparent;
  padding: 4px 8px;
  font-size: 16px;
}
.running .count {
  font-variant-numeric: tabular-nums;
  font-size: 23px;
}
.running.ended {
  background: var(--color-accent);
  color: var(--color-card);
}
.wake-note {
  padding: 6px var(--pad);
  color: var(--color-text-secondary);
  text-align: center;
  font-size: 13px;
}
.cook-mode .lightbox,
.exit-prompt {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  background: var(--overlay-scrim-strong);
  border-radius: 0;
  display: grid;
  place-items: center;
}
.lightbox img {
  width: 100%;
  height: 100%;
  object-fit: contain;
  min-height: 0;
}
.lightbox .el-icon {
  position: absolute;
  right: var(--pad);
  top: calc(20px + env(safe-area-inset-top));
  width: 48px;
  height: 48px;
  background: var(--color-card);
  border-radius: 50%;
}
.exit-prompt section {
  width: min(90%, 420px);
  padding: 20px;
  border-radius: 20px;
  background: var(--color-card);
  font-size: 18px;
}
.exit-prompt p {
  margin: 0 0 20px;
}
.exit-prompt section div {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
  flex-wrap: wrap;
}
@media (max-width: 739px), (max-height: 510px) {
  .cook-body {
    display: flex;
  }
  .prep,
  .awake {
    display: none;
  }
  .preparing .prep {
    display: block;
    width: 100%;
    border: 0;
  }
  .preparing .guide {
    display: none;
  }
  .cook-top .prep-toggle {
    display: inline-flex;
    font-size: 15px;
    padding: 6px 10px;
  }
  .cook-top,
  .cook-foot {
    gap: 6px;
  }
  .cook-foot button {
    padding-inline: 6px;
    gap: 4px;
    min-width: 0;
    overflow-wrap: anywhere;
  }
  .step-inner.visual {
    justify-content: flex-start;
  }
  .media img,
  .media .step-video {
    height: clamp(156px, 34dvh, 400px);
  }
}
@media (max-width: 380px) {
  .cook-foot button {
    font-size: 16px;
  }
  .cook-foot .el-icon:not(.start-clock .el-icon),
  .prep-toggle .el-icon {
    display: none;
  }
  .running {
    font-size: 14px;
  }
  .running button {
    font-size: 14px;
  }
  .running .count {
    font-size: 19px;
  }
}
@media (max-height: 510px) {
  .cook-top,
  .cook-foot,
  .step-top {
    padding-block: 3px;
  }
  .step-inner.visual {
    display: grid;
    grid-template-columns: 42% minmax(0, 1fr);
    align-items: center;
  }
  .media img,
  .media .step-video {
    height: 43dvh;
    min-height: 110px;
  }
  .directions p {
    font-size: 20px;
  }
  .cook-foot button {
    min-height: 46px;
  }
}

/* 纯视频或照片占满步骤区，给固定的计时、翻步和安全区留出空间。 */
.step-inner.media-only {
  display: flex;
  align-items: stretch;
  height: 100%;
  min-height: 0;
  padding-bottom: 4px;
}
.media-only .media,
.media-only .media > .step-video,
.media-only .media > button:not(.thumb),
.media-only .media > button:not(.thumb) img {
  height: 100%;
  min-height: 0;
  min-width: 0;
}
</style>
