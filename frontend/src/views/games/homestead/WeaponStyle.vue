<template>
  <div v-if="row.attackType" class="weapon-style">
    <strong>{{ $t('games.homestead.arsenal.' + (row.twoHanded ? 'two' : 'one')) }}</strong>
    <span v-if="row.baseIntervalMs">{{ $t('games.homestead.arsenal.tempo', { s: row.baseIntervalMs / 1000, n: row.basicPercent }) }}</span>
    <span>{{ $t('games.homestead.arsenal.styles.' + row.attackType) }}</span>
  </div>
  <div v-else-if="row.branch" class="weapon-style">{{ $t('games.homestead.arsenal.armorStyles.' + row.branch) }}</div>
  <ArtBook :row="row" :compact="compact" />
</template>
<script setup>
import ArtBook from './ArtBook.vue'
defineProps({ compact: Boolean, row: { type: Object, required: true } })
</script>
<style scoped>
.weapon-style {
  display: flex;
  align-items: center;
  gap: 3px 10px;
  flex-wrap: wrap;
  font-size: 12px;
  line-height: 1.55;
  color: var(--color-text-secondary);
  font-variant-numeric: tabular-nums;
}
strong {
  color: var(--gs-accent, var(--color-brand));
}
</style>
