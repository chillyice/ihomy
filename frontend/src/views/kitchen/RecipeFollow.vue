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
        <div class="speech-actions">
          <button
            type="button"
            class="read-step"
            :aria-pressed="reading || speaking"
            :aria-label="v(reading || speaking ? 'stop' : 'read')"
            @click="toggleReading"
          >
            <el-icon><Headset /></el-icon>{{ v(speaking ? 'speaking' : reading ? 'reading' : 'read') }}
          </button>
          <button
            type="button"
            class="listen"
            :class="{ listening }"
            :aria-pressed="microphone"
            :aria-label="v(microphone ? 'off' : 'mic')"
            @click="toggleMic"
          >
            <el-icon><Microphone /></el-icon
            ><span aria-live="polite">{{ v(listening ? (noisy ? 'noisyListening' : 'listening') : microphone ? 'enabled' : 'mic') }}</span>
          </button>
          <button type="button" class="phrases" aria-haspopup="dialog" @click="help = true">
            <el-icon><QuestionFilled /></el-icon>{{ v('phrases') }}
          </button>
        </div>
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
      <div v-if="notice" class="speech-notice" role="status">{{ notice }}</div>
      <RecipeVoiceHelp v-if="help" v-model:noisy="noisy" :enabled="microphone" @close="help = false" @enable="enableMic" />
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
              @pause.capture="updateOutput"
              @ended.capture="updateOutput"
              @error.capture="updateOutput"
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
              @click="startDishTimer"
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
            <button type="button" @click="emit('finish')">{{ t('kitchen.guide.finishTimer') }}</button>
            <button type="button" class="primary" @click="confirmExit = false">{{ t('kitchen.guide.continue') }}</button>
          </div>
        </section>
      </div>
    </dialog>
  </Teleport>
</template>

<script setup>
import { ref, computed, onMounted, onBeforeUnmount, watch, inject, nextTick } from 'vue'
import { onBeforeRouteLeave } from 'vue-router'
import { useI18n } from 'vue-i18n'
import {
  ArrowLeft,
  ArrowRight,
  Check,
  Close,
  Headset,
  List,
  Microphone,
  QuestionFilled,
  Sunny,
  Timer,
  VideoPause,
  VideoPlay,
} from '@element-plus/icons-vue'
import { assetUrl } from '@/utils/assetUrl'
import { clockText } from './recipeSteps'
import { dishList, dishLabel, tDish, requestDishAlerts } from './dishTasks'
import { useCookingTimer } from './useCookingTimer'
import { cookingPrompts } from './recipeCommands'
import { useRecipeSpeech } from './useRecipeSpeech'
import RecipeVoiceHelp from './RecipeVoiceHelp.vue'
import RecipeStepVideo from './RecipeStepVideo.vue'

const props = defineProps({
  name: { type: String, required: true },
  recipeId: { type: String, required: true },
  steps: { type: Array, required: true },
  ingredients: { type: Array, required: true },
  equipment: { type: Array, required: true },
  restored: Object,
  tapAction: { type: String, default: '' },
  start: { type: Number, default: 0 },
})
const emit = defineEmits(['close', 'save', 'finish'])
const releaseShell = inject('holdRecipeShell', null)?.()
const { t, locale } = useI18n()
const dialog = ref(null)
const viewport = ref(null)
const index = ref(props.start)
const checked = ref([...(props.restored?.checked ?? [])])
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
const { owner, left, running, finished, toggle, reset, tick, snapshot } = useCookingTimer(
  (source, seconds) => {
    if (source !== index.value) return false
    const items = prompts.value.preparation(props.steps[source + 1])
    return !items || speech.preparation(prompts.value.duration(seconds), items)
  },
  props.restored,
  save,
)
function save() {
  emit('save', { step: index.value, checked: [...checked.value].sort((a, b) => a - b), ...snapshot() })
}
watch([index, checked], save, { deep: true, flush: 'sync' })
onMounted(() => {
  if ((props.restored?.step ?? 0) !== index.value) save()
})
const help = ref(false)
const english = computed(() => locale.value.startsWith('en'))
const prompts = computed(() => cookingPrompts(t, english.value))
const v = (key, vars) => prompts.value.voice(key, vars)
const speech = useRecipeSpeech(() => (english.value ? 'en-US' : 'zh-CN'), v, handleCommand)
const { noisy, reading, microphone, listening, speaking, notice } = speech
noisy.value = true
let explained = false
let lock,
  disposed = false,
  oldOverflow,
  pending = false,
  wakeNotice
function solo(event) {
  viewport.value?.querySelectorAll('audio,video').forEach((el) => {
    if (el !== event?.target) el.pause()
  })
  updateOutput()
}
function updateOutput() {
  const media = Array.from(viewport.value?.querySelectorAll('audio,video') ?? [])
  speech.block(help.value || confirmExit.value || enlarged.value || media.some((el) => !el.paused && !el.ended && !el.error))
}
watch([showPrep, enlarged, confirmExit, help], () => solo(), { flush: 'sync' })

function enableMic() {
  help.value = false
  explained = true
  solo()
  speech.startMic()
}
function toggleMic() {
  if (microphone.value) speech.stopMic()
  else if (explained) enableMic()
  else help.value = true
}
function toggleReading() {
  if (reading.value || speaking.value) {
    reading.value = false
    speech.stopSpeech()
  } else handleCommand({ action: 'read' })
}
async function playClip(kind) {
  const from = index.value
  showPrep.value = false
  await nextTick()
  if (disposed || document.hidden || from !== index.value || enlarged.value || confirmExit.value || help.value) return
  const el = viewport.value.querySelector(kind)
  if (!el) return speech.say(v(kind === 'audio' ? 'noAudio' : 'noVideo'))
  el.scrollIntoView({ block: 'nearest' })
  speech.block(true)
  try {
    el.currentTime = 0
    await el.play()
  } catch (error) {
    if (disposed || from !== index.value) return
    updateOutput()
    if (error.name !== 'AbortError') speech.message('manual')
  }
}
function readStep() {
  showPrep.value = false
  solo()
  viewport.value.scrollTop = 0
  const item = step.value
  speech.say(prompts.value.step(item, index.value, props.steps.length), () => {
    if (!item.content.trim() && item.audio_url) playClip('audio')
  })
}
let lastIngredient
watch(
  [index, microphone],
  () => {
    lastIngredient = undefined
  },
  { flush: 'sync' },
)
function handleCommand(command) {
  const { action, value } = command
  if (action === 'ask') {
    const { name, reply } = prompts.value.answer(command, props.steps, index.value, props.ingredients, lastIngredient)
    lastIngredient = name
    return speech.say(reply)
  }
  lastIngredient = undefined
  switch (action) {
    case 'dishes': {
      const now = Date.now()
      const items = dishList(now)
        .slice(0, 3)
        .map((row) => dishLabel(row, now, prompts.value.duration))
      return speech.say(items.join(english.value ? '. ' : '。') || tDish('noDishes'))
    }
    case 'progress':
      tick()
      return speech.say(prompts.value.progress(props.steps, index.value, owner.value, left.value, running.value))
    case 'prepare': {
      const next = props.steps[index.value + 1]
      const items = prompts.value.preparation(next)
      return speech.say(items ? v('prepareNext', { items }) : v(next ? 'noPrep' : 'last'))
    }
    case 'next':
      return index.value === props.steps.length - 1 ? speech.say(v('last')) : move(1)
    case 'prev':
      return index.value === 0 ? speech.say(v('first')) : move(-1)
    case 'step':
      return value > props.steps.length ? speech.say(v('total', { n: props.steps.length })) : move(value - 1 - index.value)
    case 'read':
      reading.value = true
      return readStep()
    case 'repeat':
      return readStep()
    case 'ingredients':
    case 'all': {
      const all = action === 'all' || !step.value.ingredients.length
      return speech.say(prompts.value.food(all ? props.ingredients : step.value.ingredients, all))
    }
    case 'audio':
    case 'video':
      return playClip(action)
    case 'mute':
      reading.value = false
      return speech.say(v('muted'))
    case 'micOff':
      speech.stopMic()
      return speech.say(v('micOff'))
    case 'help':
      return speech.say(v(noisy.value ? 'noisyHelp' : 'help'))
    default: {
      const alreadyDone = finished.value
      tick()
      if (!alreadyDone && finished.value) return
      const { message, change, seconds } = prompts.value.timer(command, step.value.timer_seconds, owner.value, left.value, running.value)
      if (change === 'cancel') reset()
      else if (change) toggle(index.value, seconds)
      return speech.say(message)
    }
  }
}
// 竖屏清单覆盖步骤。转为分栏后清掉覆盖状态，避免下次旋转或退出时仍需要多点一次。
const columns = window.matchMedia('(min-width: 740px) and (min-height: 511px)')
function onLayout() {
  if (columns.matches) showPrep.value = false
}
function onVisibility() {
  if (document.hidden) background()
  else wake()
}
function background() {
  speech.background()
  solo()
}
watch(finished, (done) => {
  if (done) {
    help.value = false
    enlarged.value = false
    showPrep.value = false
    confirmExit.value = false
    solo()
    if (reading.value || microphone.value) speech.say(tDish('dishDone', { name: props.name, n: owner.value + 1 }))
  }
})
function move(delta) {
  if (index.value + delta >= props.steps.length) {
    if (owner.value >= 0 && !finished.value) confirmExit.value = true
    else emit('finish')
    return
  }
  if (index.value + delta < 0) return
  // 手动翻步也要丢掉上一步尚未返回的识别结果，避免连翻两次。
  speech.block(true)
  showPrep.value = false
  solo()
  failed.value = false
  index.value += delta
  viewport.value.scrollTop = 0
  if (reading.value) readStep()
}
function close() {
  if (help.value) help.value = false
  else if (enlarged.value) enlarged.value = false
  else if (confirmExit.value) confirmExit.value = false
  else if (showPrep.value) showPrep.value = false
  else emit('close')
}
function onKey(e) {
  if (help.value || confirmExit.value || enlarged.value || showPrep.value || ['AUDIO', 'VIDEO', 'INPUT'].includes(e.target.tagName)) return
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
      clearTimeout(wakeNotice)
      wakeNotice = setTimeout(() => {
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
function startDishTimer() {
  toggle(index.value, step.value.timer_seconds)
  requestDishAlerts()
}
const announced = new Set()
let dishTick
function checkDishes() {
  if (document.hidden) return
  const now = Date.now()
  const row = dishList(now).find(
    (r) => r.id !== props.recipeId && r.end <= now && r.end >= now - 60000 && !announced.has(r.id + ':' + r.end),
  )
  if (row && speech.dishDue(dishLabel(row, now))) announced.add(row.id + ':' + row.end)
}
onMounted(() => {
  dishTick = setInterval(checkDishes, 1000)
  oldOverflow = document.body.style.overflow
  document.body.style.overflow = 'hidden'
  dialog.value.showModal()
  columns.addEventListener('change', onLayout)
  document.addEventListener('visibilitychange', onVisibility)
  window.addEventListener('pagehide', background)
  wake()
  if (props.tapAction === 'COOK') toggleReading()
  if (props.tapAction === 'LESSON') playClip('video')
})
onBeforeUnmount(() => {
  clearInterval(dishTick)
  releaseShell?.()
  disposed = true
  solo()
  clearTimeout(wakeNotice)
  lock?.release().catch(() => {})
  columns.removeEventListener('change', onLayout)
  document.removeEventListener('visibilitychange', onVisibility)
  window.removeEventListener('pagehide', background)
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
.speech-actions {
  display: flex;
  align-items: center;
  gap: 8px;
}
.speech-actions button {
  padding-inline: 12px;
  font-size: 16px;
  white-space: nowrap;
}
.speech-actions .el-icon {
  font-size: 19px;
}
.speech-actions .phrases {
  color: var(--color-text-secondary);
  background: transparent;
  padding-inline: 6px;
}
.speech-actions button[aria-pressed='true'],
.font-toggle[aria-pressed='true'] {
  color: var(--leaf-ink);
  background: var(--leaf-wash);
}
.speech-actions .listen.listening {
  background: var(--leaf-ink);
  color: var(--color-card);
}
.speech-notice {
  background: var(--leaf-wash);
  color: var(--leaf-ink);
  text-align: center;
  padding: 7px var(--pad);
  font-size: 15px;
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
  height: clamp(170px, 41dvh, 540px);
}
.media .step-video,
.media img {
  width: 100%;
  height: 100%;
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
  height: 100%;
  background: transparent;
}
.media .thumb {
  position: absolute;
  top: 10px;
  right: 10px;
  width: 20%;
  height: auto;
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
  text-wrap: balance;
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
  .media {
    height: clamp(156px, 34dvh, 400px);
  }
}
/* 大字、计时条和提示占用空间时让图片适度缩小。长步骤仍可从头滚到末尾。 */
@media (min-height: 701px) {
  .step-inner.visual:not(.media-only) {
    height: 100%;
    justify-content: flex-start;
  }
  .visual:not(.media-only) .media {
    min-height: min(21dvh, 210px);
  }
  .visual .directions {
    flex: none;
  }
}
@media (min-height: 701px) and (min-width: 740px) {
  .visual:not(.media-only) .media {
    margin-top: auto;
  }
  .visual .directions {
    margin-bottom: auto;
  }
}
/* 小屏竖握时先看做法和用量。保持顺序稳定，计时条出现时不挪动正在读的文字。 */
@media (min-height: 511px) and (max-height: 700px) {
  .step-inner.visual:not(.media-only) .directions {
    order: -1;
  }
}
@media (max-width: 870px) {
  .awake {
    display: none;
  }
}
@media (min-width: 680px) {
  .speech-actions .listen,
  .speech-actions .read-step {
    min-width: calc(4em + 50px);
  }
}
@media (max-width: 679px) {
  .cook-top {
    flex-wrap: wrap;
  }
  .speech-actions {
    order: 1;
    width: 100%;
    gap: 6px;
  }
  .speech-actions button {
    padding-inline: 5px;
    font-size: 15px;
    gap: 4px;
  }
  .speech-actions .listen,
  .speech-actions .read-step {
    flex: 1;
  }
  .speech-actions .phrases .el-icon {
    display: none;
  }
}
@media (max-width: 380px) {
  .speech-actions button {
    font-size: 14px;
  }
  .speech-actions .el-icon {
    display: none;
  }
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
@media (max-height: 510px) and (min-width: 520px) and (max-width: 739px) {
  .cook-top {
    flex-wrap: nowrap;
  }
  .speech-actions {
    order: 0;
    width: auto;
  }
  .speech-actions .el-icon,
  .prep-toggle .el-icon {
    display: none;
  }
  .speech-actions button {
    padding-inline: 6px;
    font-size: 14px;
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
  .media {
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
