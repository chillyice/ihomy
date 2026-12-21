<template>
  <div v-if="rows.length" class="drop-list" :class="{ compact }" :aria-label="$t('games.homestead.preparation.drops')" role="group">
    <component
      :is="row.item ? 'button' : 'div'"
      v-for="row in rows"
      :key="(row.item || row.patterns?.join('/') || row.kind) + (row.extra ? '+' : '')"
      :type="row.item ? 'button' : undefined"
      :data-hs-item="row.item || undefined"
      class="drop"
      :class="{ inactive: state(row), book: row.item?.startsWith('BOOK_') }"
      @click="row.item && $emit('inspect', row.item)"
    >
      <ReferenceIcon v-if="row.item" :code="row.item" :size="compact ? 20 : 24" />
      <GearIcon v-else-if="row.patterns" :code="row.patterns[0].slice(3)" />
      <StatIcon v-else code="RARE_BONUS" :size="18" />
      <span class="label">
        <template v-if="row.extra">{{ $t('games.homestead.arena.extraDrop') }} </template>
        {{
          row.item
            ? itemName(row.item) || row.item
            : row.patterns && !row.kind
              ? $t('games.homestead.arena.plans', { name: row.patterns.map(patternName).join(' / ') })
              : $t('games.homestead.remake.' + row.kind)
        }}
      </span>
      <span v-if="!compact || row.qty !== 1" class="qty">×{{ row.qty }}</span>
      <b v-if="state(row)">{{ state(row) }}</b>
      <b v-else>{{ row.ppm / 10000 }}%</b>
    </component>
  </div>
</template>

<script setup>
import { useI18n } from 'vue-i18n'
import ReferenceIcon from './ReferenceIcon.vue'
import GearIcon from './GearIcon.vue'
import StatIcon from './StatIcon.vue'
const props = defineProps({
  rows: { type: Array, required: true },
  itemName: { type: Function, required: true },
  patternName: Function,
  inventory: Object,
  learned: Array,
  mastered: Array,
  compact: Boolean,
})
defineEmits(['inspect'])
const { t } = useI18n()
function state({ item }) {
  if (!item?.startsWith('BOOK_')) return ''
  if (props.learned?.includes(item)) {
    if (props.mastered && !props.mastered.includes(item)) return ''
    return t('games.homestead.remake.learned')
  }
  return props.inventory?.[item] ? t('games.homestead.arena.inBag') : ''
}
</script>

<style scoped>
.drop-list {
  display: grid;
  min-width: 0;
  gap: 4px;
  margin: 6px 0;
  font-variant-numeric: tabular-nums;
}
.drop {
  display: flex;
  align-items: center;
  gap: 7px;
  min-width: 0;
  border: 0;
  border-radius: 6px;
  background: var(--hs-tone);
  color: var(--color-text);
  padding: 6px 8px;
  font: inherit;
  font-size: 13px;
  line-height: 1.35;
  text-align: left;
}
button.drop {
  cursor: pointer;
}
button.drop:hover,
button.drop:focus-visible {
  box-shadow: inset 0 0 0 1px var(--gs-accent);
}
.label {
  flex: 1;
  min-width: 0;
  overflow-wrap: anywhere;
}
.book .label {
  color: var(--gs-accent);
  font-weight: 600;
}
.drop b {
  color: var(--color-green);
  font-weight: 600;
}
.drop .qty,
.inactive b {
  color: var(--color-text-secondary);
}
.drop-list:not(.compact) b {
  min-width: 5.1em;
  text-align: right;
}
.compact {
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 178px), 1fr));
}
.compact .drop {
  font-size: 12px;
  padding: 4px 6px;
  gap: 5px;
}
</style>
