<template>
  <g :transform="`scale(${toolScale[skill] ?? 1.4})`" stroke="#594738" stroke-width="3" stroke-linecap="round" stroke-linejoin="round">
    <g v-if="skill === 'TONGS'" transform="rotate(2.4)">
      <path
        d="M-11 -5 Q21 0 57 8 L108 20 Q120 25 128 23 L136 20 M-11 5 Q26 5 57 8 L110 16 Q120 13 130 14 L136 17"
        fill="none"
        stroke="#424c4e"
        stroke-width="5.5"
      />
      <circle cx="57" cy="8" r="3.3" stroke-width="1.5" fill="#b8b8a5" />
    </g>
    <template v-else-if="skill === 'SMITH'">
      <path d="M-5 5 L30 -38" stroke-width="8" stroke="#906b46" />
      <path d="M9 -44 l12 -16 8 4 1 4 18 12 4 0 7 6 -12 17 -8 -6 0 -4 -18 -12 -5 1Z" fill="#77817e" />
      <path d="M14 -45 l8 -10 m13 12 13 9" stroke="#b3bab0" fill="none" />
    </template>
    <template v-else-if="skill === 'BASKET'">
      <path d="M-31 34 Q0 -42 32 34" stroke="#ad8053" fill="none" stroke-width="6" />
      <path d="M-45 30 Q0 37 45 30 L32 77 Q0 90 -32 77Z" fill="#c59c5e" />
      <path d="M-42 42 Q0 52 42 42 M-36 59 Q0 68 36 59 M-24 35 L-16 80 M24 35 L16 80 M0 37 V82" fill="none" stroke="#916444" />
      <path d="M-17 32 Q-39 31 -41 11 Q-19 11 -17 32 M3 30 Q7 7 28 11 Q25 29 3 30" fill="#95a562" />
      <path d="M-11 27 a10 10 0 1 1 20 1" fill="#ce7857" />
    </template>
    <template v-else-if="skill === 'CRAFT'">
      <path d="M-16 15 Q-22 -8 -9 -12 L9 -13 L15 12" fill="#a9794b" />
      <path d="M20 17 L11 -17 L22 -21 L33 19Z" fill="#77817e" />
      <path d="M-26 9 H61 V26 H-26Z" fill="#b77948" />
      <path d="M-19 15 H17 M33 15 H55" stroke="#eac388" fill="none" />
      <path d="M-27 23 H61" stroke="#6b4c39" stroke-width="5" />
    </template>
    <template v-else-if="skill === 'ENHANCE'">
      <path d="M-19 11 L43 1 L78 -13 L85 -9 M-20 -9 L43 1 L78 5 L85 -3" fill="none" stroke="#505255" stroke-width="6" />
      <circle cx="43" cy="1" r="4" fill="#c2b5a2" />
      <path d="M76 -13 L102 -14 L104 -1 L78 3Z" fill="#e6904b" />
      <path d="M82 -9 L98 -10" stroke="#ffe0a2" />
    </template>
    <template v-else-if="skill === 'SALVAGE'">
      <path d="M-17 24 L50 -56 L61 -55 L70 -44" stroke="#5b594f" stroke-width="12" fill="none" />
      <path d="M-17 24 L50 -56 L61 -55 L70 -44" stroke="#99a8a5" stroke-width="6" fill="none" />
    </template>
    <template v-else-if="skill === 'GEMCUTTING'">
      <path d="M22 -6 L56 0 L22 6Z" fill="#b0c9c4" />
      <path d="M-18 -7 H27 V7 H-18Z" fill="#9c674b" />
      <path d="M21 -7 V7" stroke="#dfb965" stroke-width="6" />
    </template>
    <template v-else-if="skill === 'LOUPE'">
      <path d="M-10 5 L43 -21" stroke="#704632" stroke-width="9" />
      <circle cx="64" cy="-29" r="23" fill="#cae6e1" fill-opacity=".72" stroke="#a27940" stroke-width="6" />
      <path d="M50 -29 Q52 -38 62 -41" stroke="white" fill="none" stroke-width="4" />
    </template>
    <template v-else-if="skill === 'STARGAZING'">
      <path d="M-26 -11 H41 L149 -21 V21 L41 11 H-26Z" fill="#426662" />
      <path d="M-29 -14 H-17 V14 H-29Z M30 -15 H41 V15 H30Z M79 -18 H90 V18 H79Z M132 -25 H151 V25 H132Z" fill="#cfaa5d" />
      <path d="M-13 -6 H26 M44 -7 L77 -9 M94 -10 L127 -14" stroke="#93b9aa" stroke-width="4" />
      <ellipse cx="151" rx="6" ry="24" fill="#96ccd9" />
      <ellipse cx="151" cy="-8" rx="2.5" ry="9" fill="#f3f5d6" stroke="none" />
    </template>
    <template v-else-if="skill === 'SEWING'">
      <path d="M17 -19 L-12 16" stroke="#6e766d" stroke-width="4" />
      <ellipse cx="18" cy="-20" rx="4" ry="5" fill="#d4d7c7" stroke="#766c5b" />
    </template>
    <template v-else-if="skill === 'BREWING'">
      <path d="M8 -19 Q-11 -22 -12 -3 Q-12 16 15 13" fill="none" stroke-width="7" stroke="#81543b" />
      <path d="M6 -27 L40 -27 L44 3 L57 -26 L65 -20 L47 23 Q24 40 4 22Z" fill="#b6714b" />
      <path d="M4 -24 H42 M6 11 Q24 17 42 11" fill="none" stroke="#f0c183" stroke-width="5" />
    </template>
    <template v-else-if="skill === 'ALCHEMY'">
      <path d="M-15 -25 Q-6 -38 1 -24 L34 51 Q57 73 38 81 Q19 87 18 61Z" fill="#bcb098" />
      <path d="M5 -1 L26 48" stroke="#f2dec0" stroke-width="4" />
    </template>
    <template v-else-if="skill === 'CONVERT'">
      <path d="M-29 0 H51 M0 0 V52 M-26 1 L-43 42 H-9Z M49 1 L32 42 H66Z" fill="none" stroke-width="3" />
      <path d="M-43 42 Q-25 64 -9 42Z M32 42 Q50 64 66 42Z" fill="#c6a363" />
    </template>
    <template v-else-if="['COOKING', 'DAIRY'].includes(skill)">
      <path d="M-5 -9 L22 38" stroke="#9c7750" stroke-width="7" />
      <ellipse cx="25" cy="41" rx="13" ry="7" transform="rotate(55 25 41)" fill="#b69362" />
    </template>
    <template v-else-if="skill === 'MILL'">
      <path d="M-4 3 L17 -12 L33 1 L47 -12" fill="none" stroke="#8c694d" stroke-width="7" />
    </template>
    <template v-else-if="skill === 'FISHERY'">
      <path d="M-5 6 L33 -34" stroke="#93764d" stroke-width="6" />
      <ellipse cx="48" cy="-42" rx="22" ry="12" fill="#baceb8" />
      <path d="M32 -46 l14 14 m-2 -20 17 15 m-25 2 17 -17" stroke-width="1.5" fill="none" />
    </template>
    <!-- T_WOOD is the first 80px atlas cell. The palm is at (25,48) on the handle. -->
    <svg v-else-if="skill === 'WOOD'" x="-25" y="-48" width="80" height="80" viewBox="0 0 80 80" overflow="hidden">
      <image :href="toolAtlas" width="320" height="320" />
    </svg>
    <template v-else-if="['STONE', 'FARM'].includes(skill)">
      <path :d="skill === 'FARM' ? 'M-10 12 L39 -47' : 'M-28 34 Q0 0 39 -47'" stroke-width="9" />
      <path :d="skill === 'FARM' ? 'M-10 12 L39 -47' : 'M-28 34 Q0 0 39 -47'" stroke="#b48b60" stroke-width="5" />
      <path v-if="skill === 'STONE'" d="M1 -61 Q27 -64 48 -49 Q69 -33 75 -13 Q57 -33 39 -39 Q25 -49 1 -61Z" fill="#88928d" />
      <path v-else d="M26 -53 L48 -40 L41 -21 L30 -24 L36 -38 L23 -46Z" fill="#89918a" />
    </template>
    <template v-else-if="skill === 'FISHING'">
      <path d="M-9 12 Q23 -29 59 -57 Q78 -71 90 -70" stroke="#94734e" fill="none" stroke-width="5" />
      <path d="M-9 12 L13 -14" stroke="#514e40" stroke-width="8" />
      <path d="M26 -30 l4 4 M58 -60 l3 5 M88 -73 v5" stroke="#ce9658" stroke-width="3" />
      <circle cx="16" cy="-7" r="7" fill="#c69e5d" />
    </template>
    <template v-else-if="skill === 'FORAGE'">
      <path d="M-6 7 L18 -19" stroke="#986e45" stroke-width="7" />
      <path d="M16 -17 Q30 -42 50 -30 Q34 -32 23 -11Z" fill="#a5afa4" />
    </template>
    <template v-else-if="skill === 'RANCH'">
      <path d="M-4 5 L20 -13" stroke="#a27e54" stroke-width="6" />
      <path d="M12 -18 l28 -8 3 12 -28 9Z" fill="#bd9667" />
      <path d="M18 -6 l3 5 m4 -7 3 5 m5 -8 3 5 m3 -7 3 5" stroke="#967952" />
    </template>
    <g v-else-if="skill === 'LEDGER'" fill="#caa357">
      <ellipse cx="6" cy="-3" rx="13" ry="6" />
      <ellipse cx="7" cy="-7" rx="12" ry="5" />
    </g>
    <path v-else-if="skill === 'TRADE'" d="M-12 0 H31" stroke="#885535" stroke-width="7" />
  </g>
</template>

<script setup>
import toolAtlas from '@/assets/games/homestead/gear-tools.webp'

// Scale about the palm at (0, 0). Fine tools keep a smaller silhouette than striking tools.
const toolScale = {
  BASKET: 1,
  LEDGER: 1.3,
  LOUPE: 1,
  STARGAZING: 1,
  GEMCUTTING: 1,
  BREWING: 1,
  ALCHEMY: 1,
  CONVERT: 1,
  TONGS: 1.06,
  WOOD: 3.06,
  STONE: 1.8,
  FARM: 1.75,
  SMITH: 1.7,
  ENHANCE: 1,
  CRAFT: 1,
  SALVAGE: 1.6,
  FISHERY: 1.55,
  SEWING: 1,
  TRADE: 1,
}
defineProps({ skill: { type: String, required: true } })
</script>
