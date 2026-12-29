<template>
  <div class="plan-layers" ref="root" @keydown.esc.stop="close">
    <button v-if="showScene" class="scene-entry" @click="emit('scene')"><PlanGlyph name="cube" />{{ t('planStudio.scene') }}</button>
    <button
      ref="button"
      class="plan-layer-button"
      :title="t('planStudio.layers')"
      :aria-label="t('planStudio.layers')"
      :aria-expanded="opened"
      @click="opened = !opened"
    >
      <PlanGlyph name="layers" /><span>{{ t('planStudio.' + layers.style) }}</span>
    </button>
    <button v-if="!editing" class="fp-fit" :aria-label="t('item.fitView')" :title="t('item.fitView')" @click="emit('fit')">
      <PlanGlyph name="reset" />
    </button>
    <div v-if="opened" class="plan-layer-pop" role="group" :aria-label="t('planStudio.layers')">
      <div class="layer-styles">
        <button
          v-for="name in editing ? ['natural', 'sketch'] : ['natural', 'sketch', 'crayon']"
          :key="name"
          :aria-pressed="layers.style === name"
          @click="layers.style = name"
        >
          {{ t('planStudio.' + name) }}
        </button>
      </div>
      <label
        v-for="name in editing
          ? ['labels', 'captions', 'background']
          : ['furniture', 'labels', 'captions', 'background', 'dimensions', 'miniMap']"
        :key="name"
      >
        <input type="checkbox" v-model="layers[name]" />{{ t('planStudio.' + name) }}
      </label>
    </div>
  </div>
</template>
<script setup>
import { ref, onBeforeUnmount, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import PlanGlyph from './PlanGlyph.vue'
const { t } = useI18n()
defineProps({ showScene: Boolean, editing: Boolean })
const emit = defineEmits(['scene', 'fit'])
const layers = defineModel({ required: true })
const opened = ref(false),
  root = ref(null),
  button = ref(null)
function close() {
  opened.value = false
  button.value?.focus({ preventScroll: true })
}
function outside(e) {
  if (!root.value?.contains(e.target)) opened.value = false
}
watch(opened, (yes) => {
  if (yes) document.addEventListener('pointerdown', outside, true)
  else document.removeEventListener('pointerdown', outside, true)
})
onBeforeUnmount(() => document.removeEventListener('pointerdown', outside, true))
</script>
<style scoped>
.plan-layers {
  position: absolute;
  left: 12px;
  top: 12px;
  display: flex;
  align-items: center;
  gap: 3px;
  padding: 3px;
  background: var(--color-card);
  border-radius: 14px;
  border: 1px solid var(--color-border);
  box-shadow: 0 2px 12px #39372c13;
  z-index: var(--z-content);
}
.plan-layers button,
.plan-layer-pop label {
  font: inherit;
  font-size: 0.84rem;
  cursor: pointer;
  min-height: 44px;
  min-width: 44px;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  color: var(--color-text);
  border: none;
  background: none;
  border-radius: 10px;
  padding: 0 10px;
}
.plan-layers .scene-entry,
.layer-styles button[aria-pressed='true'] {
  background: #205c4e;
  color: white;
  font-weight: 600;
}
.plan-layers:has(.plan-layer-pop) {
  z-index: calc(var(--z-content) + 1);
}
.plan-layer-pop {
  position: absolute;
  top: calc(100% + 6px);
  left: 0;
  width: min(244px, 76vw);
  max-height: min(65dvh, 310px, var(--fp-layer-room));
  padding: 10px;
  overflow: auto;
  overscroll-behavior: contain;
  color: var(--color-text);
  background: var(--color-card);
  border-radius: 14px;
  border: 1px solid var(--color-border);
  box-shadow: 0 6px 25px #242b231c;
}
.layer-styles {
  display: flex;
  gap: 2px;
}
.layer-styles button {
  flex: 1;
  padding: 0 4px;
  min-width: 0;
}
.plan-layer-pop label {
  justify-content: flex-start;
  gap: 12px;
}
.plan-layer-pop input {
  accent-color: #205c4e;
  width: 18px;
  height: 18px;
}
.plan-layers :is(button, input):focus-visible {
  outline: 2px solid var(--color-brand);
  outline-offset: 1px;
}
@media (max-width: 760px) {
  .plan-layer-button span {
    display: none;
  }
  .plan-layers {
    top: 6px;
    left: 6px;
  }
}
</style>
