<template>
  <div class="hs-tiles" :aria-label="label" role="group">
    <button
      v-for="row in rows"
      :key="row.key ?? row.code"
      type="button"
      class="hs-tile"
      :class="{ 'is-chosen': (row.key ?? row.code) === selected, 'is-muted': row.muted }"
      :aria-pressed="(row.key ?? row.code) === selected"
      @click="select(row, $event)"
    >
      <span class="hs-tile-name">{{ row.name }}</span>
      <small v-if="row.badge != null" class="hs-tile-count">{{ row.badge }}</small>
    </button>
  </div>
</template>
<script setup>
import { nextTick } from 'vue'
defineProps({ rows: { type: Array, required: true }, selected: [String, Number], label: String })
const emit = defineEmits(['select'])
async function select(row, event) {
  const bench = event.currentTarget.closest('.hs-bench')
  emit('select', row)
  await nextTick()
  const inspector = bench?.querySelector('.hs-inspector')
  const scroller = bench?.closest('.hs-main')
  if (
    inspector &&
    scroller &&
    (inspector.getBoundingClientRect().top > scroller.getBoundingClientRect().bottom - 50 ||
      inspector.getBoundingClientRect().bottom < scroller.getBoundingClientRect().top)
  ) {
    inspector.scrollIntoView({ block: 'start' })
  }
}
</script>
<style scoped>
.hs-tiles {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(92px, 1fr));
  gap: 6px;
  align-content: start;
}
.hs-tile {
  position: relative;
  display: grid;
  place-items: center;
  min-height: 68px;
  padding: 10px 6px 20px;
  border: 1px solid var(--color-border);
  border-radius: 8px;
  background: var(--color-card);
  color: var(--color-text);
  font: inherit;
  cursor: pointer;
}
.hs-tile-name {
  font-size: 13px;
  font-weight: 600;
  line-height: 1.35;
  overflow-wrap: anywhere;
}
.hs-tile-count {
  position: absolute;
  right: 5px;
  bottom: 3px;
  font-size: 10px;
  color: var(--color-text-secondary);
  font-variant-numeric: tabular-nums;
}
.hs-tile.is-muted {
  background: transparent;
  color: var(--color-text-secondary);
}
.hs-tile.is-chosen,
.hs-tile:hover {
  border-color: var(--gs-accent);
}
.hs-tile.is-chosen {
  box-shadow: inset 0 -3px var(--gs-accent);
  background: rgb(var(--color-brand-rgb) / 9%);
}
</style>
