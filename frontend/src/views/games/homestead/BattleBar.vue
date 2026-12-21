<template>
  <article class="bs-side" :class="[tone, { boss, beaten }]">
    <header class="bs-side-head">
      <slot name="portrait" />
      <b>{{ name }}</b>
      <span v-if="boss" class="bs-badge">{{ $t('games.homestead.battle.boss') }}</span>
      <span v-if="count > 1" class="bs-badge count">{{ $t('games.homestead.battle.foeCount', { n: count }) }}</span>
    </header>
    <div class="bs-gauge hp" role="progressbar" :aria-label="$t('games.homestead.battle.hp')" :aria-valuenow="hp" :aria-valuemax="hpMax">
      <i :style="{ width: percent(hp, hpMax) }" />
      <StatIcon code="HP" :size="14" /><em>{{ hp }} / {{ hpMax }}</em>
    </div>
    <div class="bs-gauge mp" role="progressbar" :aria-label="$t('games.homestead.battle.mp')" :aria-valuenow="mp" :aria-valuemax="mpMax">
      <i :style="{ width: percent(mp, mpMax) }" />
      <StatIcon code="MP" :size="14" /><em>{{ mp }} / {{ mpMax }}</em>
    </div>
    <BattleClock :bar="bar" :casting="casting" :enemy="tone === 'foe'" :paused="paused" />
  </article>
</template>
<script setup>
import { computed } from 'vue'
import BattleClock from './BattleClock.vue'
import StatIcon from './StatIcon.vue'
import { ratio } from '@/utils/games/homesteadBattle.js'

const props = defineProps({
  name: String,
  tone: { type: String, default: 'you' },
  hp: Number,
  hpMax: Number,
  mp: Number,
  mpMax: Number,
  boss: Boolean,
  count: { type: Number, default: 1 },
  casting: Boolean,
  // 本方正在读的一段:{ key, ms };key 在整段内不变,让同一条读条一路走完
  bar: { type: Object, default: null },
  paused: Boolean,
})
const percent = (value, max) => (ratio(value, max) * 100).toFixed(1) + '%'
const beaten = computed(() => Number(props.hp) <= 0)
</script>
<style scoped>
.bs-side {
  container-type: inline-size;
  --bs-mp: #5b7fb9;
  display: grid;
  gap: 6px;
  min-width: 0;
}
.bs-side-head {
  display: flex;
  gap: 8px;
  align-items: center;
  min-width: 0;
}
.bs-side-head b {
  min-width: 0;
  overflow-wrap: anywhere;
}
.bs-badge {
  padding: 0 6px;
  font-size: 11px;
  color: var(--color-danger);
  border: 1px solid currentColor;
  border-radius: 6px;
}
.bs-badge.count {
  color: var(--color-text-secondary);
  font-variant-numeric: tabular-nums;
}
.bs-gauge {
  position: relative;
  height: 18px;
  overflow: hidden;
  background: var(--color-card-2);
  border-radius: 6px;
}
.bs-gauge i {
  position: absolute;
  inset: 0 auto 0 0;
  width: 0;
  transition: width 0.22s linear;
}
.bs-gauge.hp i {
  background: var(--color-green);
}
.bs-gauge.mp i {
  background: var(--bs-mp);
}
.bs-side.foe .bs-gauge.hp i {
  background: var(--color-danger);
}
.bs-gauge .hs-stat-icon {
  position: absolute;
  left: 3px;
  top: 50%;
  transform: translateY(-50%);
}
.bs-gauge em {
  position: absolute;
  inset: 0 6px 0 auto;
  font-size: 12px;
  font-style: normal;
  line-height: 18px;
  color: var(--color-text);
  font-variant-numeric: tabular-nums;
  text-shadow:
    0 0 3px var(--color-card),
    0 0 3px var(--color-card);
}
.bs-side.beaten {
  opacity: 0.6;
}
@media (max-height: 530px) and (orientation: landscape) {
  .bs-side {
    gap: 2px;
  }
  .bs-side-head {
    gap: 4px;
    font-size: 13px;
    line-height: 1.25;
  }
  .bs-gauge {
    height: 14px;
  }
  .bs-gauge em {
    font-size: 11px;
    line-height: 14px;
  }
}
@container (max-width: 118px) {
  .bs-gauge em {
    right: 3px;
    font-size: 10px;
  }
}
@media (prefers-reduced-motion: reduce) {
  .bs-gauge i {
    transition: none;
  }
}
</style>
