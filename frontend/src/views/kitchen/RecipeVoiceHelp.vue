<template>
  <dialog ref="panel" class="voice-help" aria-labelledby="recipe-voice-title" @cancel.prevent.stop="emit('close')" @keydown.stop>
    <div class="help-scroll">
      <h2 id="recipe-voice-title">
        <el-icon><Microphone /></el-icon>{{ v('title') }}
      </h2>
      <p>{{ v('intro') }}</p>
      <ul>
        <li v-for="key in ['nav', 'food', 'play', 'timing', 'timerActions', 'modes']" :key="key">{{ v(key) }}</li>
      </ul>
      <p>{{ v('usage') }}</p>
      <p class="privacy">{{ v('privacy') }}</p>
    </div>
    <footer>
      <button type="button" @click="emit('close')">{{ v(enabled ? 'back' : 'later') }}</button>
      <button v-if="!enabled" type="button" class="enable" @click="emit('enable')">{{ v('enable') }}</button>
    </footer>
  </dialog>
</template>

<script setup>
import { onMounted, onBeforeUnmount, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { Microphone } from '@element-plus/icons-vue'

defineProps({ enabled: Boolean })
const emit = defineEmits(['close', 'enable'])
const { t } = useI18n()
const v = (key) => t('kitchen.guide.voice.' + key)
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
.help-scroll p {
  margin: 8px 0 0;
  text-wrap: pretty;
}
ul {
  list-style: none;
  margin: 14px 0;
  background: var(--leaf-wash);
  border-radius: 14px;
  color: var(--leaf-ink);
  padding: 14px;
  font-weight: 600;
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
  padding: 8px 16px;
  border: 0;
  border-radius: 14px;
  cursor: pointer;
}
button.enable {
  color: var(--color-card);
  background: var(--leaf-ink);
}
</style>
