<template>
  <button type="button" class="combat-vitals" :aria-label="label" :title="label">
    <span v-for="bar in bars" :key="bar.code" class="vital" :class="bar.code" aria-hidden="true">
      <StatIcon :code="bar.code" :size="16" />
      <span>{{ bar.value }}/{{ bar.max }}</span>
      <i><b :style="{ transform: 'scaleX(' + ratio(bar.value, bar.max) + ')' }" /></i>
    </span>
  </button>
</template>

<script setup>
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { ratio } from '@/utils/games/homesteadBattle'
import { vitalBars } from './currentWorkBattle'
import StatIcon from './StatIcon.vue'

const props = defineProps({ campaign: { type: Object, required: true }, now: Number })
const { t } = useI18n()
const bars = computed(() => vitalBars(props.campaign, props.now))
const label = computed(() =>
  [
    t('games.homestead.battle.tabs.field'),
    ...bars.value.map(({ code, value, max }) => t('games.homestead.battle.' + code.toLowerCase()) + ' ' + value + '/' + max),
  ].join(' · '),
)
</script>

<style scoped>
.combat-vitals {
  flex: none;
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  align-items: center;
  gap: 8px;
  width: clamp(184px, 23vw, 252px);
  min-height: 28px;
  margin-inline-start: auto;
  padding: 0;
  border: none;
  background: none;
  color: var(--color-text);
  font: inherit;
  font-size: 11px;
  font-variant-numeric: tabular-nums;
  cursor: pointer;
}
.vital {
  display: grid;
  grid-template-columns: auto 1fr;
  align-items: center;
  line-height: 16px;
  gap: 1px 3px;
  white-space: nowrap;
}
.vital i {
  grid-column: 1/-1;
  height: 4px;
  background: var(--color-border);
  border-radius: 2px;
  overflow: hidden;
}
.vital b {
  display: block;
  height: 100%;
  transform-origin: left;
  background: var(--color-green);
}
.vital.MP b {
  background: #5b7fb9;
}
@media (min-width: 860px) {
  .combat-vitals {
    font-size: 12px;
  }
}
@media (max-height: 480px) and (min-width: 561px) and (max-width: 820px) {
  .combat-vitals {
    grid-template-columns: 1fr;
    gap: 2px;
    width: 96px;
  }
  .vital i {
    height: 2px;
  }
}
</style>
