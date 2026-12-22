<template>
  <span v-if="phase === 'planning' || phase === 'constructing'" class="yard-activity" :class="phase" aria-hidden="true"></span>
</template>

<script setup>
defineProps({ phase: String })
</script>

<style scoped>
.yard-activity {
  position: absolute;
  pointer-events: none;
  width: 43%;
  aspect-ratio: 1;
  top: 24%;
  right: 0;
  background: url('@/assets/games/homestead/yard-carpenter.webp') no-repeat 0 0 / 400% 200%;
}
.constructing {
  background-position-y: 100%;
}
@media (prefers-reduced-motion: no-preference) {
  .planning {
    animation: draw-plan 2.4s steps(4, end) infinite;
  }
  .constructing {
    animation: drive-nail 1.4s steps(1, end) infinite;
  }
}
/* 4 列共用一张图，横向每移动一格为剩余宽度的 1/3。 */
@keyframes draw-plan {
  to {
    background-position-x: calc(400% / 3);
  }
}
@keyframes drive-nail {
  0%,
  78% {
    background-position-x: 0;
  }
  21% {
    background-position-x: calc(100% / 3);
  }
  42%,
  67% {
    background-position-x: calc(200% / 3);
  }
  50% {
    background-position-x: 100%;
  }
}
</style>
