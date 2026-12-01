<template>
  <div class="qp" :class="{ 'is-disabled': disabled }">
    <div class="qp-row">
      <button
        type="button"
        class="qp-step"
        :disabled="disabled || value <= min"
        :aria-label="$t('games.homestead.qtyLess')"
        @pointerdown="hold(-1)"
        @pointerup="releaseHold"
        @pointerleave="releaseHold"
        @pointercancel="releaseHold"
      >
        −
      </button>
      <input
        class="qp-input"
        type="text"
        inputmode="numeric"
        :value="text"
        :disabled="disabled"
        :aria-label="$t('games.homestead.qtyValue')"
        @input="onInput"
        @blur="onBlur"
        @keydown.enter.prevent="confirm"
      />
      <button
        type="button"
        class="qp-step"
        :disabled="disabled || value >= max"
        :aria-label="$t('games.homestead.qtyMore')"
        @pointerdown="hold(1)"
        @pointerup="releaseHold"
        @pointerleave="releaseHold"
        @pointercancel="releaseHold"
      >
        +
      </button>
      <button
        v-for="preset in presets"
        :key="preset"
        type="button"
        class="qp-chip"
        :class="{ 'is-on': value === preset }"
        :disabled="disabled"
        @click="pick(preset)"
      >
        {{ preset === max ? $t('games.homestead.qtyAll') : preset }}
      </button>
    </div>
    <p v-if="hint || (unitPrice > 0 && unit)" class="qp-meta">
      <span v-if="hint">{{ hint }}</span>
      <span v-if="unitPrice > 0 && unit">{{ $t('games.homestead.qtyTotal', { n: total, unit }) }}</span>
    </p>
  </div>
</template>

<script setup>
// 数量选择(买/卖/用/兑换共用):行内不弹二次框,上限与取整口径来自 utils/games/qty.js,
// 与服务端同一式;非法输入回落 1,失焦按上限夹取(计划 §12.5)。
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { clampQty, qtyPresets, qtyTotal } from '@/utils/games/qty'

const props = defineProps({
  modelValue: { type: Number, default: 1 },
  max: { type: Number, default: 9999 },
  min: { type: Number, default: 1 },
  unitPrice: { type: Number, default: 0 },
  bonusBp: { type: Number, default: 0 },
  unit: { type: String, default: '' },
  hint: { type: String, default: '' },
  disabled: { type: Boolean, default: false },
})
const emit = defineEmits(['update:modelValue', 'confirm'])

const bounds = computed(() => ({ min: props.min, max: props.max }))
const value = computed(() => clampQty(props.modelValue, bounds.value))
const presets = computed(() => qtyPresets(props.max, { min: props.min }))
const total = computed(() => qtyTotal(props.unitPrice, value.value, props.bonusBp))

/** 输入框用文本态:保留用户正在敲的空串,提交/失焦时才夹取 */
const text = ref(String(value.value))
watch(value, (next) => {
  if (Number(text.value) !== next) text.value = String(next)
})

function emitQty(next) {
  const clamped = clampQty(next, bounds.value)
  text.value = String(clamped)
  if (clamped !== props.modelValue) emit('update:modelValue', clamped)
}

function onInput(event) {
  const raw = String(event.target.value || '').replace(/[^\d]/g, '')
  text.value = raw
  if (raw !== '') emitQty(Number(raw))
}

function onBlur() {
  emitQty(text.value === '' ? props.min : Number(text.value))
  text.value = String(value.value)
}

function pick(preset) {
  emitQty(preset)
}

function confirm() {
  emitQty(text.value === '' ? props.min : Number(text.value))
  emit('confirm', value.value)
}

// 按住连发:80ms 起,越按越快(最快 40ms);pointerup/leave 取消
let timer = 0
let delay = 80
function tick(dir) {
  emitQty(value.value + dir)
  delay = Math.max(40, delay - 6)
  timer = setTimeout(() => tick(dir), delay)
}
function hold(dir) {
  if (props.disabled) return
  releaseHold()
  emitQty(value.value + dir)
  delay = 80
  timer = setTimeout(() => tick(dir), delay)
}
function releaseHold() {
  if (timer) clearTimeout(timer)
  timer = 0
}
onBeforeUnmount(releaseHold)
</script>

<style scoped>
.qp {
  display: flex;
  flex-direction: column;
  gap: 4px;
  min-width: 0;
}
.qp-row {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 4px;
}
.qp-step {
  width: 32px;
  height: 32px;
  padding: 0;
  border: 1px solid var(--color-border);
  border-radius: 8px;
  background: none;
  color: var(--color-text);
  font: inherit;
  font-size: 16px;
  line-height: 1;
  cursor: pointer;
  touch-action: manipulation;
}
.qp-step:disabled {
  opacity: 0.4;
  cursor: default;
}
.qp-input {
  width: 64px;
  height: 32px;
  padding: 0 6px;
  border: 1px solid var(--color-border);
  border-radius: 8px;
  background: var(--color-surface);
  color: var(--color-text);
  font: inherit;
  text-align: center;
}
.qp-input:focus {
  border-color: var(--gs-accent, var(--color-brand));
  outline: none;
}
.qp-chip {
  height: 32px;
  padding: 0 8px;
  border: 1px solid transparent;
  border-radius: 8px;
  background: rgba(var(--color-brand-rgb), 0.06);
  color: var(--color-text-secondary);
  font: inherit;
  font-size: 12px;
  cursor: pointer;
}
.qp-chip.is-on {
  border-color: var(--gs-accent, var(--color-brand));
  color: var(--gs-accent, var(--color-brand));
  font-weight: 600;
}
.qp-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 4px 10px;
  margin: 0;
  color: var(--color-text-secondary);
  font-size: 12px;
}
@media (max-width: 480px) {
  .qp-step,
  .qp-input,
  .qp-chip {
    height: 36px;
  }
  .qp-step {
    width: 36px;
  }
}
</style>
