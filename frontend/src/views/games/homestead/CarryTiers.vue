<template>
  <section class="carry-tiers">
    <p v-if="instance?.max && instance.carryBonusBp != null">
      <strong>{{
        $t('games.homestead.carry.enhanced', { n: instance.enhance, effect: $t(bonusKey, { p: bpToPercent(instance.carryBonusBp) }) })
      }}</strong>
      <span v-if="instance.nextCarryBonusBp != null">
        {{
          $t('games.homestead.carry.nextEffect', {
            n: instance.enhance + 1,
            effect: $t(bonusKey, { p: bpToPercent(instance.nextCarryBonusBp) }),
          })
        }}
      </span>
    </p>
    <details>
      <summary>
        {{ $t('games.homestead.carry.progression')
        }}<b v-if="active"> · T{{ active.tier }} · {{ $t('games.homestead.carry.capacity', { n: active.cap }) }}</b>
      </summary>
      <dl>
        <template v-for="row in tiers" :key="row.tier">
          <dt :class="{ 'is-current': row.tier === instance?.carryTier }">T{{ row.tier }} · {{ row.qualityName }}</dt>
          <dd>
            <strong v-if="row.tier === instance?.carryTier">{{ $t('games.homestead.carry.currentTier') }} · </strong>
            <template v-if="row.available || row.tier === instance?.carryTier">
              {{ $t('games.homestead.carry.capacity', { n: row.cap }) }}
              <template v-if="row.bonusBp"> · {{ $t(bonusKey, { p: bpToPercent(row.bonusBp) }) }}</template>
            </template>
            <span v-if="!row.available">
              {{ $t(row.tier === instance?.carryTier ? 'games.homestead.carry.legacyTier' : 'games.homestead.carry.unavailableTier') }}
            </span>
          </dd>
        </template>
      </dl>
      <p v-if="firstEnhanceable">
        {{
          $t('games.homestead.carry.enhanceRule', {
            tier: firstEnhanceable.tier,
            step: bpToPercent(firstEnhanceable.enhanceStepBp),
            max: firstEnhanceable.maxEnhance,
            bonus: bpToPercent(firstEnhanceable.bonusBp + firstEnhanceable.enhanceStepBp * firstEnhanceable.maxEnhance),
          })
        }}
      </p>
    </details>
  </section>
</template>

<script setup>
import { computed } from 'vue'
import { bpToPercent } from '@/utils/games/homestead'

const props = defineProps({ tiers: Array, family: String, instance: Object })
const active = computed(() => props.tiers.find((row) => row.tier === props.instance?.carryTier) || props.tiers.find((row) => row.available))
const firstEnhanceable = computed(() => props.tiers.find((row) => row.available && row.maxEnhance > 0))
const bonusKey = computed(() => (props.family === 'BOX' ? 'games.homestead.carry.foodBonus' : 'games.homestead.carry.drinkBonus'))
</script>

<style scoped>
.carry-tiers summary {
  cursor: pointer;
  line-height: 1.55;
  color: var(--gs-accent);
  font-size: 13px;
}
.carry-tiers details[open] summary {
  margin-bottom: 6px;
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
.carry-tiers p span {
  display: block;
}
.is-current {
  font-weight: 700;
}
</style>
