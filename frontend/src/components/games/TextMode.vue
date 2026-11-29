<template>
  <div class="tm">
    <div class="tm-body">
      <section v-for="block in blocks" :key="block.key" class="tm-block">
        <h3 class="tm-head">{{ block.title }}</h3>
        <div
          v-for="(row, i) in block.rows"
          :key="block.key + '-' + i"
          class="tm-line"
          :class="row.tone ? 'is-' + row.tone : ''"
          :role="row.bar ? 'progressbar' : null"
          :aria-valuenow="row.bar ? row.bar.pct : null"
          :aria-valuemin="row.bar ? 0 : null"
          :aria-valuemax="row.bar ? 100 : null"
          tabindex="0"
          @click="row.action && emit('pick', row.action)"
          @keydown.enter.prevent="row.action && emit('pick', row.action)"
        >
          {{ row.text }}
        </div>
      </section>

      <section class="tm-block" role="log" aria-live="polite">
        <h3 class="tm-head">{{ logTitle }}</h3>
        <p v-if="!logRows.length" class="tm-line is-dim">{{ logEmpty }}</p>
        <div v-for="(row, i) in logRows" :key="'log-' + i" class="tm-line" :class="row.tone ? 'is-' + row.tone : ''">
          {{ row.text }}
        </div>
      </section>
    </div>

    <form class="tm-prompt" @submit.prevent="submit">
      <span class="tm-caret" aria-hidden="true">›</span>
      <input
        ref="inputEl"
        v-model="line"
        class="tm-input"
        type="text"
        autocomplete="off"
        spellcheck="false"
        :placeholder="placeholder"
        :aria-label="placeholder"
        @keydown.esc.prevent="onEsc"
      />
    </form>
    <p class="tm-help">{{ help }}</p>
  </div>
</template>

<script setup>
// 文字模式渲染层:只做「行数组 → 可点行 + 键盘」,排版与命令解析全在 utils/games/homesteadText.js。
// 与图形模式共用同一份 state 与同一批接口:切换不重新请求、不重置进度插值(计划 §12.4)。
import { ref } from 'vue'

defineProps({
  blocks: { type: Array, default: () => [] },
  logRows: { type: Array, default: () => [] },
  logTitle: { type: String, default: '' },
  logEmpty: { type: String, default: '' },
  placeholder: { type: String, default: '' },
  help: { type: String, default: '' },
})
const emit = defineEmits(['run', 'pick', 'exit'])

const line = ref('')
const inputEl = ref(null)

function submit() {
  const text = line.value
  line.value = ''
  emit('run', text)
}

/** Esc:先清空输入,已经是空行时才退出文字模式 */
function onEsc() {
  if (line.value) {
    line.value = ''
    return
  }
  emit('exit')
}
</script>

<style scoped>
.tm {
  display: flex;
  flex-direction: column;
  gap: 6px;
  width: 100%;
  min-height: 0;
  padding: 10px 14px 12px;
  color: var(--color-text);
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, 'Liberation Mono', monospace;
  font-size: 13px;
  line-height: 1.5;
}
.tm-body {
  flex: 1 1 auto;
  min-height: 0;
  overflow: auto;
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.tm-block {
  display: flex;
  flex-direction: column;
  gap: 1px;
}
.tm-head {
  margin: 0 0 2px;
  color: var(--color-text-secondary);
  font-size: 12px;
  font-weight: 600;
  letter-spacing: 0.04em;
}
.tm-line {
  margin: 0;
  white-space: pre;
  overflow-x: auto;
  color: var(--color-text);
  font: inherit;
  outline: none;
}
.tm-line[role='progressbar'] {
  color: var(--color-text-secondary);
}
.tm-line[tabindex]:focus-visible {
  outline: 1px dashed var(--gs-accent, var(--color-brand));
  outline-offset: 1px;
}
.tm-line.is-dim {
  color: var(--color-text-tertiary);
}
.tm-line.is-rare {
  color: var(--color-warning);
}
.tm-line.is-level {
  color: var(--gs-accent, var(--color-brand));
}
.tm-line.is-warn {
  color: var(--color-danger);
}
.tm-prompt {
  display: flex;
  align-items: center;
  gap: 6px;
  border-top: 1px dashed var(--color-border);
  padding-top: 6px;
}
.tm-caret {
  color: var(--gs-accent, var(--color-brand));
}
.tm-input {
  flex: 1 1 auto;
  min-width: 0;
  border: none;
  background: none;
  color: var(--color-text);
  font: inherit;
  outline: none;
}
.tm-input::placeholder {
  color: var(--color-text-tertiary);
}
.tm-help {
  margin: 0;
  color: var(--color-text-tertiary);
  font-size: 11.5px;
  white-space: pre-wrap;
}
</style>
