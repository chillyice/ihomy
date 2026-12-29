<template>
  <dialog ref="panel" class="voice-help" aria-labelledby="recipe-voice-title" @cancel.prevent.stop="emit('close')" @keydown.stop>
    <div class="help-scroll">
      <h2 id="recipe-voice-title">
        <el-icon><Microphone /></el-icon>{{ v('title') }}
      </h2>
      <section v-if="testing" class="sample" aria-live="polite">
        <p>{{ !listening ? v('preparing') : !trial.round ? v('quiet') : v('sayLine', { n: trial.round }) }}</p>
        <strong v-if="trial.round">{{
          (probe.noisy.value ? v('prefix') : '') + v(['', 'tryNext', 'tryFood', 'tryTimer'][trial.round])
        }}</strong>
        <p>{{ v('trialOnly') }}</p>
      </section>
      <template v-else>
        <label class="noise-control">
          <span>{{ v('noiseMode') }}</span>
          <input v-model="noisy" type="checkbox" role="switch" />
        </label>
        <template v-if="!enabled">
          <section v-if="trial?.round === 4" class="sample" aria-live="polite">
            <strong>{{ v(probe.noisy.value ? 'noisyResult' : 'shortResult') }}</strong>
            <p>{{ v('score', trial) }}</p>
            <p v-if="trial.hits !== 3 || trial.ambient">{{ v('adjust') }}</p>
          </section>
          <p v-if="notice" role="status">{{ notice }}</p>
          <button class="trial" type="button" @click="probe.startTrial(noisy)">{{ v(trial ? 'tryAgain' : 'tryMic') }}</button>
        </template>
        <p aria-live="polite">{{ v(noisy ? 'noiseIntro' : 'intro') }}</p>
        <div class="commands">
          <p>{{ v('simpleNavigation') }}</p>
          <p>{{ v('simpleActions') }}</p>
          <details>
            <summary>{{ v('moreCommands') }}</summary>
            <ul>
              <li
                v-for="key in ['askProgress', 'askFood', 'askPreview', 'nav', 'food', 'play', 'timing', 'timerActions', 'modes']"
                :key="key"
              >
                {{ v(key) }}
              </li>
            </ul>
          </details>
        </div>
        <p class="privacy">{{ v('usage') }}</p>
      </template>
      <p class="privacy">{{ v('privacy') }}</p>
    </div>
    <footer v-if="testing">
      <button type="button" @click="probe.stopMic()">{{ v('stopTrial') }}</button>
    </footer>
    <footer v-else>
      <button type="button" @click="emit('close')">{{ v(enabled ? 'back' : 'later') }}</button>
      <button v-if="!enabled" type="button" class="enable" @click="emit('enable')">{{ v('enable') }}</button>
    </footer>
  </dialog>
</template>

<script setup>
import { onMounted, onBeforeUnmount, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { useRecipeSpeech } from './useRecipeSpeech'
import { Microphone } from '@element-plus/icons-vue'

defineProps({ enabled: Boolean })
const noisy = defineModel('noisy', { type: Boolean, required: true })
const emit = defineEmits(['close', 'enable'])
const { t, locale } = useI18n()
const v = (key, vars) => t('kitchen.guide.voice.' + key, vars)
const probe = useRecipeSpeech(
  () => (locale.value.startsWith('en') ? 'en-US' : 'zh-CN'),
  v,
  () => {},
)
const { trial, microphone: testing, listening, notice } = probe
function onVisibility() {
  if (document.hidden) probe.background()
}
onMounted(() => document.addEventListener('visibilitychange', onVisibility))
onBeforeUnmount(() => document.removeEventListener('visibilitychange', onVisibility))
const panel = ref(null)
onMounted(() => panel.value.showModal())
onBeforeUnmount(() => panel.value?.close())
</script>

<style scoped>
.voice-help {
  width: min(460px, 92vw);
  max-width: none;
  max-height: min(88dvh, 780px);
  margin: auto;
  padding: 0;
  color: var(--color-text);
  border: 0;
  background: var(--color-card);
  border-radius: 22px;
  overflow: hidden;
}
.voice-help[open] {
  display: flex;
  flex-direction: column;
}
.voice-help::backdrop {
  background: var(--overlay-scrim-strong);
}
.help-scroll {
  overflow: auto;
  overscroll-behavior: contain;
  padding: clamp(16px, 5vw, 26px);
  line-height: 1.6;
  font-size: 16px;
}
h2 {
  margin: 0;
  display: flex;
  align-items: center;
  font-size: 22px;
  gap: 8px;
}
h2 .el-icon {
  color: var(--leaf-ink);
}
.noise-control {
  display: flex;
  align-items: center;
  justify-content: space-between;
  min-height: 48px;
  margin-top: 12px;
  padding: 0 14px;
  background: var(--color-bg);
  border-radius: 14px;
  font-weight: 600;
  cursor: pointer;
}
.noise-control input {
  appearance: none;
  width: 46px;
  height: 26px;
  margin: 0;
  padding: 3px;
  border-radius: 20px;
  background: var(--color-text-secondary);
  cursor: pointer;
}
.noise-control input::before {
  content: '';
  display: block;
  width: 20px;
  height: 20px;
  border-radius: 50%;
  background: var(--color-card);
}
.noise-control input:checked {
  background: var(--leaf-ink);
}
.noise-control input:checked::before {
  transform: translateX(20px);
}
@media (forced-colors: active) {
  .noise-control input {
    appearance: auto;
  }
}
.help-scroll p {
  margin: 8px 0 0;
  text-wrap: pretty;
}
.commands {
  margin: 10px 0;
  background: var(--leaf-wash);
  border-radius: 14px;
  color: var(--leaf-ink);
  padding: 14px;
  font-weight: 600;
}
.commands p {
  margin: 0;
}
.commands summary {
  cursor: pointer;
  padding: 10px 0 4px;
  min-height: 40px;
}
.commands ul {
  margin: 6px 0;
  padding: 0;
  list-style: none;
  font-weight: 400;
}
footer button {
  min-width: 0;
  flex: 1 1 auto;
}
li + li {
  margin-top: 6px;
}
.privacy {
  color: var(--color-text-secondary);
  font-size: 14px;
}
footer {
  display: flex;
  gap: 12px;
  justify-content: flex-end;
  padding: 12px 16px;
  border-top: 1px solid var(--color-border);
}
button {
  background: var(--color-bg);
  color: inherit;
  font: inherit;
  font-weight: 600;
  min-height: 48px;
  padding: 8px 10px;
  border: 0;
  border-radius: 14px;
  cursor: pointer;
}
button.trial,
.sample {
  margin-top: 12px;
  width: 100%;
  color: var(--leaf-ink);
  background: var(--leaf-wash);
  border-radius: 14px;
}
.sample {
  padding: 14px;
  box-sizing: border-box;
}
.sample strong {
  font-size: 21px;
}
button.enable {
  color: var(--color-card);
  background: var(--leaf-ink);
}
</style>
