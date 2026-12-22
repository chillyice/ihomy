<template>
  <svg
    v-if="phase === 'planning' || phase === 'constructing'"
    viewBox="0 0 64 64"
    aria-hidden="true"
    fill="none"
    stroke="#542f1d"
    stroke-width="2.2"
    stroke-linecap="round"
    stroke-linejoin="round"
    class="yard-activity"
  >
    <g v-if="phase === 'planning'">
      <path fill="#f3ce8a" d="M12 17h36l9 36H16Z" />
      <path fill="#ffefbe" d="M9 15h37q-1 19 9 35H13Q5 33 9 15Z" />
      <path fill="#d79e53" d="M9 15q-6 2-3 10h39q-2-8 1-10Z" />
      <path stroke="#985a37" d="M14 19h24" />
      <path stroke="#487571" d="M17 36l10-7 11 7m-17-2v10h14v-9" />
      <g class="pencil">
        <path fill="#f1b643" d="M24 41l3-10L48 7l7 6-22 24Z" />
        <path fill="#f9deac" d="M24 41l3-10 6 6Z" />
        <path stroke="#fff4af" d="M32 29l13-15" />
        <path fill="#b8482b" d="M44 11l5-6 7 6-5 6Z" />
      </g>
    </g>
    <g v-else>
      <path fill="#a45728" d="M12 46h8l-5 14H7Zm29 0h8l6 14h-8Z" />
      <rect x="4" y="41" width="52" height="10" rx="2" fill="#de8f42" />
      <path stroke="#ffdc8a" d="M7 44h44" />
      <path stroke="#8f4621" d="M13 48h10m12-1h12" />
      <path d="M17 40v-5m-3 0h6" stroke-width="3" />
      <g class="mallet">
        <path fill="#c77234" d="M18 22h39q5 3 0 7H18Z" />
        <path stroke="#ffe199" d="M29 24h24" />
        <path fill="#54898b" d="M44 22h11v7H44Z" />
        <rect x="7" y="14" width="21" height="21" rx="3" fill="#b85d2a" />
        <path fill="#f2ae54" d="M8 16h19v10H8Z" />
        <path stroke="#fff3ac" d="M10 18h15" />
        <path d="M13 15v19m10-19v19" stroke-width="3" stroke="#50352b" />
      </g>
      <g class="chips" stroke="#b6551c" stroke-width="1.5" fill="#ffde6e">
        <path d="M10 40 1 36l2-5Zm14-1 8-8 2 5ZM8 32l-4-9 5 1Z" />
      </g>
    </g>
  </svg>
</template>

<script setup>
defineProps({ phase: String })
</script>

<style scoped>
.yard-activity {
  position: absolute;
  pointer-events: none;
  width: 44%;
  top: 3%;
  right: 1%;
  filter: drop-shadow(0 1px 1px #fff4bf);
}
.mallet {
  transform-origin: 49px 26px;
  transform: rotate(24deg);
}
.chips {
  opacity: 0;
  transform-origin: 17px 40px;
}
@media (prefers-reduced-motion: no-preference) {
  .mallet {
    animation: hammer 1.4s steps(1, end) infinite;
  }
  .chips {
    animation: scatter 1.4s steps(1, end) infinite;
  }
  .pencil {
    animation: sketch 1.8s steps(1, end) infinite;
  }
}
@keyframes hammer {
  0%,
  76% {
    transform: rotate(24deg);
  }
  16% {
    transform: rotate(34deg);
  }
  30% {
    transform: rotate(15deg);
  }
  39% {
    transform: rotate(0);
  }
  48% {
    transform: rotate(11deg);
  }
  60% {
    transform: rotate(6deg);
  }
}
@keyframes scatter {
  39% {
    opacity: 1;
    transform: scale(0.75);
  }
  48% {
    opacity: 1;
    transform: translateY(-5px);
  }
  60% {
    opacity: 0;
  }
}
@keyframes sketch {
  0%,
  85% {
    transform: translate(-5px, -5px);
  }
  15% {
    transform: translate(0, -9px);
  }
  30% {
    transform: translate(5px, -10px);
  }
  45% {
    transform: translate(10px, -6px);
  }
  57% {
    transform: translate(10px, 2px);
  }
  70% {
    transform: translate(-3px, 2px);
  }
}
</style>
