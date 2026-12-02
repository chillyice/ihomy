<template>
  <article class="bs-side" :class="[tone, { boss, beaten }]">
    <header class="bs-side-head">
      <b>{{ name }}</b>
      <span v-if="boss" class="bs-badge">{{ $t('games.homestead.battle.boss') }}</span>
      <span v-if="count > 1" class="bs-badge count">{{ $t('games.homestead.battle.foeCount', { n: count }) }}</span>
    </header>
    <div class="bs-gauge hp" role="progressbar" :aria-label="$t('games.homestead.battle.hp')" :aria-valuenow="hp" :aria-valuemax="hpMax">
      <i :style="{ width: percent(hp, hpMax) }" />
      <em>{{ hp }} / {{ hpMax }}</em>
    </div>
    <div class="bs-gauge mp" role="progressbar" :aria-label="$t('games.homestead.battle.mp')" :aria-valuenow="mp" :aria-valuemax="mpMax">
      <i :style="{ width: percent(mp, mpMax) }" />
      <em>{{ mp }} / {{ mpMax }}</em>
    </div>
    <div class="bs-castbar" role="progressbar" :aria-label="$t('games.homestead.battle.casting')" :aria-valuemin="0" :aria-valuemax="100">
      <i
        v-if="bar"
        :key="bar.key"
        :class="{ idle: !casting }"
        :style="{
          animationDuration: Math.max(120, Number(bar.ms) || 0) + 'ms',
          animationPlayState: paused ? 'paused' : 'running',
        }"
      />
    </div>
  </article>
</template>
<script setup>
import { computed } from 'vue'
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
  --bs-mp: #5b7fb9;
  display: grid;
  gap: 6px;
  min-width: 0;
}
.bs-side-head {
  display: flex;
  gap: 8px;
  align-items: baseline;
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
.bs-castbar {
  position: relative;
  height: 4px;
  overflow: hidden;
  background: rgba(var(--color-brand-rgb), 0.08);
  border-radius: 2px;
}
.bs-castbar i {
  position: absolute;
  inset: 0 auto 0 0;
  width: 0;
  background: var(--gs-accent, var(--color-brand));
  animation: bs-cast-fill linear forwards;
}
/* 等待下一次出手(触发间隔)读得淡一些,施法读条才是亮的 */
.bs-castbar i.idle {
  opacity: 0.4;
}
.bs-side.foe .bs-castbar i {
  background: var(--color-danger);
}
@keyframes bs-cast-fill {
  from {
    width: 0;
  }
  to {
    width: 100%;
  }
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
  .bs-castbar {
    height: 3px;
  }
}
@media (prefers-reduced-motion: reduce) {
  .bs-castbar i {
    width: 100%;
    animation: none;
  }
}
@media (prefers-reduced-motion: reduce) {
  .bs-gauge i {
    transition: none;
  }
}
</style>
