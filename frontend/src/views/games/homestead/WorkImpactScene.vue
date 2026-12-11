<template>
  <g :transform="`translate(${point[0]} ${point[1]})`" class="work-target" aria-hidden="true">
    <g stroke="#53483d" stroke-width="3.5" stroke-linejoin="round" stroke-linecap="round">
      <g v-if="skill === 'WOOD'">
        <ellipse cx="3" cy="58" rx="60" ry="7" fill="#806e59" opacity=".19" stroke="none" />
        <path d="M-45 8 Q-46 33 -49 48 L-57 57 Q-48 61 -37 55 Q-6 69 37 57 L51 60 45 45 43 7Z" fill="#9d7550" />
        <path d="M-32 19 Q-32 42 -37 52 M-17 26 l-2 23 M15 25 q-1 20 4 29 M34 20 l4 23" fill="none" stroke="#75543e" />
        <ellipse cy="9" rx="44" ry="11" fill="#d7b17b" />
        <ellipse cy="9" rx="28" ry="6" fill="none" stroke="#ad8559" stroke-width="2" />
        <path d="M-10 0 l10 5 8 -4" fill="none" stroke="#85603c" />
      </g>
      <g v-else-if="skill === 'STONE'">
        <ellipse cy="69" rx="65" ry="7" fill="#806e59" opacity=".19" stroke="none" />
        <path d="M-65 59 L-45 24 -13 3 0 0 26 6 49 27 60 58 46 69 -34 72Z" fill="#91958d" />
        <path d="M-64 58 L-43 26 -18 31 -32 64Z" fill="#a9aca1" stroke="none" />
        <path d="M-18 31 L0 0 26 6 31 33 11 53Z" fill="#b9bbaf" stroke="none" />
        <path d="M60 58 L31 33 11 53 -8 69 45 66Z" fill="#747c77" stroke="none" />
        <path d="M0 1 l-4 12 9 10 -4 10 M5 23 l10 -3" fill="none" stroke="#626963" stroke-width="2.5" />
      </g>
      <g v-else>
        <ellipse cx="6" cy="95" rx="63" ry="7" fill="#806e59" opacity=".19" stroke="none" />
        <path d="M-33 66 L37 65 43 92 Q3 101 -39 92Z" fill="#936c4e" />
        <path d="M-46 10 L58 10 54 24 32 29 Q13 44 24 56 L40 62 40 69 -29 69 -30 62 -15 55 Q-4 41 -18 31 Q-42 30 -64 15Z" fill="#626f70" />
        <path d="M-60 14 L58 10 54 18 -36 21Z" fill="#a3aaa1" stroke-width="2" />
        <path d="M-23 1 L22 0 26 7 20 11 -24 11Z" fill="#e69a54" />
        <path d="M-18 3 L17 2" stroke="#ffcd75" stroke-width="2" />
      </g>
    </g>
    <g v-if="active" class="impact-burst">
      <g v-for="(flight, i) in flights" :key="i" :style="flight" class="fragment">
        <path v-if="skill === 'WOOD'" d="M-6 0 L6 -2 3 2 -4 3Z" fill="#d7ac70" stroke="#885f3b" stroke-width="1.2" />
        <path v-else-if="skill === 'STONE'" d="M-4 -1 L0 -4 5 -1 3 3 -3 3Z" fill="#a1a79f" stroke="#626b65" stroke-width="1.3" />
        <path v-else d="M-8 0 L2 -2 6 0 1 2Z" fill="#ffcf70" stroke="#d87e38" stroke-width="1.3" />
      </g>
    </g>
  </g>
</template>

<script setup>
defineProps({ skill: String, point: Array, active: Boolean })
const flights = [
  [-34, -23, -58, 10, -54],
  [-16, -37, -26, -8, -92],
  [15, -29, 26, 2, 68],
  [37, -24, 67, 13, 35],
  [25, -47, 42, -19, 76],
].map(([x, y, endX, endY, angle]) => ({
  '--arc-x': x + 'px',
  '--arc-y': y + 'px',
  '--end-x': endX + 'px',
  '--end-y': endY + 'px',
  '--spin': angle + 'deg',
}))
</script>

<style scoped>
.fragment {
  --arc-x: 0px;
  --arc-y: 0px;
  --end-x: 0px;
  --end-y: 0px;
  --spin: 0deg;
  opacity: 0;
}
@media (prefers-reduced-motion: no-preference) {
  .fragment {
    animation: work-fragment var(--action-period) linear var(--action-repeat) both;
  }
}
@keyframes work-fragment {
  0%,
  57.99%,
  100% {
    opacity: 0;
    transform: translate(0, 0) scale(0.3);
  }
  58% {
    opacity: 1;
    transform: translate(0, 0) scale(0.35);
    animation-timing-function: ease-out;
  }
  68% {
    opacity: 1;
    transform: translate(var(--arc-x), var(--arc-y)) rotate(var(--spin));
    animation-timing-function: ease-in;
  }
  83%,
  99.99% {
    opacity: 0;
    transform: translate(var(--end-x), var(--end-y)) rotate(var(--spin)) scale(0.6);
  }
}
</style>
