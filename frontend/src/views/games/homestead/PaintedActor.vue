<template>
  <span
    class="painted-actor"
    :class="{ greeting: skill === 'greeting', repeating: !battle, active, paused }"
    :style="style"
    aria-hidden="true"
  ></span>
</template>
<script setup>
import { actorFrames } from './actorMotion'
import { computed } from 'vue'
const props = defineProps({ skill: String, battle: Boolean, active: Boolean, paused: Boolean, duration: Number })
const art = import.meta.glob('../../../assets/games/homestead/atlas/motion-*.webp', { eager: true, import: 'default' })
const style = computed(() => {
  const { sheet, ms, size, positions } = actorFrames(props.skill)
  return {
    backgroundImage: 'url(' + art['../../../assets/games/homestead/atlas/motion-' + sheet + '.webp'] + ')',
    backgroundSize: size * 100 + '% ' + size * 100 + '%',
    animationDuration: (props.duration || ms) + 'ms',
    ...Object.fromEntries(positions.map((position, i) => ['--pose' + i, position])),
  }
})
</script>
<style scoped>
.painted-actor {
  --pose0: 0% 0%;
  --pose1: 100% 0%;
  --pose2: 0% 100%;
  --pose3: 100% 100%;
  display: block;
  aspect-ratio: 1;
  background-repeat: no-repeat;
  background-position: var(--pose0);
  pointer-events: none;
}
@media (prefers-reduced-motion: no-preference) {
  .painted-actor.active,
  .painted-actor.repeating {
    animation-name: painted-move;
    animation-timing-function: steps(1, end);
    animation-fill-mode: both;
  }
  .painted-actor.repeating {
    animation-iteration-count: infinite;
  }
  .painted-actor.greeting.repeating {
    animation-name: painted-greeting;
  }
  .painted-actor.paused {
    animation-play-state: paused;
  }
}
@keyframes painted-move {
  0% {
    background-position: var(--pose0);
  }
  18% {
    background-position: var(--pose1);
  }
  42% {
    background-position: var(--pose2);
  }
  66% {
    background-position: var(--pose3);
  }
  92%,
  100% {
    background-position: var(--pose0);
  }
}
@keyframes painted-greeting {
  0%,
  27%,
  55%,
  100% {
    background-position: var(--pose0);
  }
  30%,
  49% {
    background-position: var(--pose1);
  }
  35% {
    background-position: var(--pose2);
  }
}
</style>
