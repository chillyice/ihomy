<template>
  <div v-if="rows.length" class="pickup">
    <button v-for="row in rows" :key="row.skill" type="button" class="hs-mini is-main" :disabled="busy" @click="source.collect(row)">
      {{
        $t('games.homestead.materialsPlan.pickUp', {
          skill: source.skillName(row.skill),
          item: row.name,
          qty: (row.projected ? '≈' : '') + row.qty,
        })
      }}
    </button>
  </div>
</template>
<script setup>
import { computed, inject } from 'vue'
import { apprenticeSupplyKey, usefulStock } from '@/utils/games/homesteadApprentice'
const props = defineProps({ steps: Array, busy: Boolean })
const source = inject(apprenticeSupplyKey, null)
const rows = computed(() => (source && props.steps?.length ? usefulStock(props.steps, source.stock.value) : []))
</script>
<style scoped>
.pickup {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-top: 8px;
}
.pickup .hs-mini {
  text-align: start;
  white-space: normal;
  overflow-wrap: anywhere;
  min-height: 32px;
}
</style>
