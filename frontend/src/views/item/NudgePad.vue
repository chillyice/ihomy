<template>
  <div class="nudge" role="group" :aria-label="$t('windowTools.nudge')">
    <small>{{ $t('windowTools.nudge') }}</small>
    <button
      type="button"
      v-for="{ key, angle, dx, dy } in dirs"
      :key="key"
      :disabled="disabled"
      @click="$emit('move', dx, dy)"
      :title="$t('windowTools.' + key)"
      :aria-label="$t('windowTools.' + key)"
    >
      <svg viewBox="0 0 24 24" :style="{ transform: 'rotate(' + angle + 'deg)' }"><path d="M4 12h16m-7-7 7 7-7 7" /></svg>
    </button>
  </div>
</template>
<script setup>
defineProps({ disabled: Boolean })
defineEmits(['move'])
const dirs = [
  { key: 'left', angle: 180, dx: -1, dy: 0 },
  { key: 'up', angle: 270, dx: 0, dy: -1 },
  { key: 'down', angle: 90, dx: 0, dy: 1 },
  { key: 'right', angle: 0, dx: 1, dy: 0 },
]
</script>
<style scoped>
.nudge {
  display: flex;
  align-items: center;
  gap: 4px;
  flex-wrap: wrap;
}
small {
  font-size: 12px;
  color: var(--color-text-secondary);
  flex: 1;
}
button {
  border-radius: 8px;
  display: grid;
  place-items: center;
  min-height: 36px;
  width: 36px;
  background: var(--color-card-2);
  border: 1px solid var(--color-border);
  color: var(--color-text);
  cursor: pointer;
}
button:disabled {
  opacity: 0.55;
  cursor: default;
}
button:not(:disabled):hover {
  background: rgba(var(--color-brand-rgb), 0.1);
}
svg {
  width: 16px;
  fill: none;
  stroke: currentColor;
  stroke-width: 1.75;
}
@media (pointer: coarse) {
  button {
    min-height: 44px;
    width: 44px;
  }
}
</style>
