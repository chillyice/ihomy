<template>
  <form class="hs-text-prompt tm-prompt" @submit.prevent="submit">
    <output v-if="recent" aria-live="polite">{{ recent }}</output>
    <span aria-hidden="true">›</span>
    <input
      v-model="line"
      type="text"
      autocomplete="off"
      spellcheck="false"
      :placeholder="$t('games.homestead.textMode.placeholder')"
      :aria-label="$t('games.homestead.textMode.placeholder')"
      @keydown.esc.prevent="escape"
    />
    <p>{{ $t('games.homestead.textMode.help') }}</p>
  </form>
</template>

<script setup>
import { ref } from 'vue'

defineProps({ recent: { type: String, default: '' } })
const emit = defineEmits(['run', 'exit'])
const line = ref('')
function submit() {
  emit('run', line.value)
  line.value = ''
}
function escape() {
  if (line.value) line.value = ''
  else emit('exit')
}
</script>

<style scoped>
.hs-text-prompt {
  flex: none;
  display: grid;
  grid-template-columns: auto minmax(0, 1fr);
  align-items: center;
  gap: 2px 6px;
  border-top: 1px dashed var(--color-border);
  padding: 5px 10px;
  color: var(--gs-accent, var(--color-brand));
  font:
    13px/1.4 ui-monospace,
    monospace;
}
.hs-text-prompt input {
  min-width: 0;
  border: 0;
  background: transparent;
  color: var(--color-text);
  font: inherit;
}
.hs-text-prompt input::placeholder,
.hs-text-prompt p {
  color: var(--color-text-tertiary);
}
.hs-text-prompt p,
.hs-text-prompt output {
  grid-column: 1 / -1;
  margin: 0;
  font-size: 11px;
}
</style>
