<template>
  <section class="carry-tiers">
    <h4>{{ $t('games.homestead.carry.progression') }}</h4>
    <dl>
      <template v-for="row in tiers" :key="row.tier">
        <dt :class="{ 'is-current': row.tier === current }">T{{ row.tier }} · {{ row.qualityName }}</dt>
        <dd>
          <strong v-if="row.tier === current">{{ $t('games.homestead.carry.currentTier') }} · </strong>
          <template v-if="row.available || row.tier === current">
            {{ $t('games.homestead.carry.capacity', { n: row.cap }) }}
            <template v-if="row.bonusBp"> · {{ $t(bonusKey, { p: bpToPercent(row.bonusBp) }) }}</template>
          </template>
          <span v-if="!row.available">
            {{ $t(row.tier === current ? 'games.homestead.carry.legacyTier' : 'games.homestead.carry.unavailableTier') }}
          </span>
        </dd>
      </template>
    </dl>
  </section>
</template>

<script setup>
import { computed } from 'vue'
import { bpToPercent } from '@/utils/games/homestead'

const props = defineProps({ tiers: Array, family: String, current: Number })
const bonusKey = computed(() => (props.family === 'BOX' ? 'games.homestead.carry.foodBonus' : 'games.homestead.carry.drinkBonus'))
</script>

<style scoped>
.carry-tiers h4 {
  margin: 0 0 4px;
}
.carry-tiers dl {
  display: grid;
  grid-template-columns: max-content 1fr;
  gap: 3px 12px;
  margin: 0;
  font-size: 13px;
}
.carry-tiers dd {
  margin: 0;
}
.is-current {
  font-weight: 700;
}
</style>
