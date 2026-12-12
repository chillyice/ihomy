<template>
  <g :transform="`translate(${point[0]} ${point[1]})`" class="work-target" aria-hidden="true">
    <g stroke="#53483d" stroke-width="3.5" stroke-linejoin="round" stroke-linecap="round">
      <g v-if="skill === 'WOOD'">
        <ellipse cx="29" cy="184" rx="81" ry="9" fill="#756d52" opacity=".18" stroke="none" />
        <g :class="{ 'working-canopy': active }">
          <path
            d="M-75 -195 Q-92 -218 -77 -238 Q-83 -259 -60 -270 Q-58 -291 -34 -292 Q-23 -312 -2 -306 Q19 -324 43 -306 Q67 -312 81 -289 Q107 -287 108 -262 Q129 -253 120 -231 Q133 -208 109 -193 Q104 -168 75 -171 Q51 -149 27 -165 Q1 -149 -23 -168 Q-52 -159 -60 -181 Q-77 -178 -75 -195Z"
            fill="#687f52"
            stroke="#516448"
          />
          <path
            d="M39 -250 Q58 -248 67 -261 Q88 -269 101 -254 Q120 -250 115 -232 Q122 -212 99 -211 Q98 -197 80 -197 Q66 -185 50 -197 Q35 -193 25 -207Z"
            fill="#91a166"
            stroke="none"
          />
          <path
            d="M-78 -235 Q-87 -254 -68 -269 Q-69 -289 -47 -295 Q-32 -314 -12 -307 Q8 -324 30 -309 Q52 -307 54 -289 Q75 -274 61 -255 Q58 -230 36 -232 Q18 -211 -5 -226 Q-23 -209 -40 -224 Q-65 -215 -78 -235Z"
            fill="#8d9f63"
            stroke="#5d714c"
          />
          <path
            d="M-60 -269 Q-55 -284 -40 -282 Q-33 -298 -17 -292 M 8 -298 Q24 -309 37 -296 M 83 -245 q10 -5 16 3"
            fill="none"
            stroke="#b3bb7a"
            stroke-width="5"
          />
        </g>
        <path
          d="M-42 184 Q-12 168 -8 146 Q1 96 -2 41 L-3 13 0 0 -7 -8 Q-3 -65 -12 -106 Q-19 -137 -49 -158 Q-62 -167 -67 -183 L-60 -185 Q-43 -165 -22 -157 Q-17 -155 -14 -155 Q-25 -184 -19 -205 L-13 -207 Q-12 -182 -4 -168 Q8 -153 14 -139 Q24 -176 18 -219 L26 -221 Q35 -193 33 -171 Q48 -177 64 -193 L72 -193 Q64 -173 44 -160 Q34 -153 31 -133 Q26 -103 35 -61 Q43 -16 37 44 L40 123 Q39 153 53 168 L89 185 Q62 189 42 178 L53 190 Q31 188 23 177 Q14 182 8 190 Q-5 194 -8 186 L1 171 Q-18 184 -42 184Z"
          fill="#a27e57"
        />
        <path
          d="M23 -213 Q33 -176 21 -143 Q14 -122 23 -73 Q30 -24 27 35 L27 106 Q27 153 37 176 L53 186 Q35 184 24 174 Q16 152 17 111 Q18 64 12 27 Q14 -3 9 -34 Q5 -77 8 -106 Q8 -132 16 -152 Q24 -179 23 -213Z"
          fill="#856344"
          stroke="none"
        />
        <path
          d="M-3 -84 Q6 -57 4 -29 M5 24 Q10 57 7 87 M28 58 Q24 81 30 104 M7 138 Q5 157 -3 168"
          fill="none"
          stroke="#c09a6b"
          stroke-width="3"
        />
        <path d="M-6 -9 L12 -1 0 4 -4 13 Q-1 5 -6 -9Z" fill="#e1b779" stroke="#71533b" stroke-width="2" />
        <path d="M1 -4 l6 3 -5 2" fill="none" stroke="#ba8952" stroke-width="1.5" />
        <path d="M-42 182 l-5 -9 9 6 3 -13 3 12 8 -3 -5 9 M68 181 l4 -11 4 9 7 -4 -4 8" fill="#83905b" stroke="none" />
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
        <ellipse cx="-5" cy="159" rx="97" ry="10" fill="#806e59" opacity=".2" stroke="none" />
        <path d="M-73 98 Q-7 89 59 99 L65 151 Q6 174 -81 154Z" fill="#997451" />
        <path d="M-67 116 l-4 29 m20 -34 -3 31 m86 -29 2 32" stroke="#76573d" fill="none" />
        <path d="M-77 131 Q-9 144 62 127 L63 138 Q-5 156 -78 142Z" fill="#656863" stroke-width="2" />
        <path
          d="M-94 10 L45 10 46 22 Q81 21 117 15 Q108 31 84 39 Q68 45 41 45 L27 50 Q8 62 16 77 L47 88 55 94 55 102 -66 103 -67 94 -56 87 -33 81 Q-19 60 -34 48 Q-45 39 -71 38 L-86 36Z"
          fill="#657070"
        />
        <path d="M-37 47 Q-10 50 -10 65 Q-8 80 -23 87 L-50 94 -5 95 19 88 42 89 15 79 Q3 62 22 50Z" fill="#505c5d" stroke="none" />
        <path d="M-95 10 L-84 6 45 6 52 11 46 18 -91 18Z" fill="#a7b0aa" stroke-width="2" />
        <path d="M47 24 Q80 25 110 18 Q80 31 46 33Z" fill="#879291" stroke="none" />
        <path d="M-80 10 l12 -1 2 3 -13 1Z" fill="#455152" stroke="none" />
        <path d="M-56 95 L46 94" stroke="#929b96" stroke-width="3" />
        <path d="M-19 2 Q-6 -2 21 0 L27 7 20 11 -22 10Z" fill="#df9050" />
        <path d="M-12 3 Q2 1 17 2" stroke="#ffd99a" stroke-width="3" />
      </g>
    </g>
    <g v-if="active" class="impact-burst" :transform="skill === 'WOOD' ? 'rotate(-67)' : undefined">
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
  .working-canopy {
    transform-origin: 24px -143px;
    animation: canopy-impact var(--action-period) linear var(--action-repeat) both;
  }
  .fragment {
    animation: work-fragment var(--action-period) linear var(--action-repeat) both;
  }
}
@keyframes canopy-impact {
  0%,
  58%,
  86%,
  100% {
    transform: rotate(0deg);
  }
  64% {
    transform: rotate(1.7deg);
  }
  74% {
    transform: rotate(-0.8deg);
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
