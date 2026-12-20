<template>
  <span
    class="attack-clock"
    :class="{ enemy, casting: bar?.cast || casting }"
    role="progressbar"
    :aria-label="$t('games.homestead.battle.casting')"
  >
    <i
      v-if="bar"
      :key="bar.key"
      :style="{
        '--from': bar.from || 0,
        animationDelay: (bar.delay || 0) + 'ms',
        animationDuration: Math.max(1, bar.ms) + 'ms',
        animationPlayState: paused ? 'paused' : 'running',
      }"
    />
  </span>
</template>
<script setup>
defineProps({ bar: Object, casting: Boolean, paused: Boolean, enemy: Boolean })
</script>
<style scoped>
.attack-clock {
  display: block;
  height: 5px;
  overflow: hidden;
  border-radius: 3px;
  background: rgba(var(--color-brand-rgb), 0.14);
}
.attack-clock i {
  --from: 0;
  display: block;
  height: 100%;
  transform-origin: left;
  background: var(--gs-accent, var(--color-brand));
  animation: charge linear both;
}
.attack-clock.enemy i {
  background: var(--color-danger);
}
.attack-clock.casting i {
  background: var(--color-warning);
}
@keyframes charge {
  from {
    transform: scaleX(var(--from));
  }
  to {
    transform: scaleX(1);
  }
}
@media (max-height: 530px) and (orientation: landscape) {
  .attack-clock {
    height: 3px;
  }
}
@media (prefers-reduced-motion: reduce) {
  .attack-clock i {
    animation: none;
  }
}
</style>
