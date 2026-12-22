<template>
  <section v-if="rows.length" class="hs-bag-group">
    <h3 class="hs-sub">{{ label }}</h3>
    <ItemTiles :rows="tiles" :label="label" :selected="selectedId ? 'GEAR:' + selectedId : ''" @select="$emit('inspect', $event)">
      <template #marker="{ row }">
        <span v-if="row.wornSlot || row.locked || row.pending || row.reservedForMerge" class="markers">
          <span v-if="row.wornSlot" role="img" :aria-label="$t('games.homestead.gear.worn')">✓</span>
          <span v-if="row.locked" role="img" :aria-label="$t('games.homestead.compareGear.locked')">🔒</span>
          <span
            v-if="row.pending || row.reservedForMerge"
            role="img"
            :aria-label="$t('games.homestead.compareGear.' + (row.pending ? 'upgrading' : 'reserved'))"
            >⏳</span
          >
        </span>
      </template>
    </ItemTiles>
  </section>
</template>

<script setup>
import { computed } from 'vue'
import { inventoryTile } from '@/utils/games/homesteadDoll'
import ItemTiles from './ItemTiles.vue'

const props = defineProps({
  rows: { type: Array, required: true },
  label: { type: String, required: true },
  selectedId: Number,
  describe: Function,
  fallback: Function,
})
defineEmits(['inspect'])
const tiles = computed(() =>
  props.rows.map((row) => ({
    ...inventoryTile(row),
    icon: row.icon || props.fallback?.(row),
    tileTitle: props.describe?.(row),
    opensDialog: true,
  })),
)
</script>

<style scoped>
.markers {
  position: absolute;
  top: 2px;
  left: 50%;
  z-index: 2;
  transform: translateX(-50%);
  display: flex;
  gap: 1px;
  align-items: center;
  padding: 0 2px;
  border-radius: 4px;
  background: color-mix(in srgb, var(--color-card) 78%, transparent);
  font-size: 9px;
  line-height: 14px;
  color: var(--gs-accent);
  font-weight: 700;
  pointer-events: none;
}
</style>
