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
    <template v-else-if="['SMITH', 'ENHANCE', 'CRAFT', 'SALVAGE'].includes(skill)">
      <path d="M-5 5 L30 -38" stroke-width="8" stroke="#906b46" />
      <path d="M9 -44 l12 -16 8 4 1 4 18 12 4 0 7 6 -12 17 -8 -6 0 -4 -18 -12 -5 1Z" fill="#77817e" />
      <path d="M14 -45 l8 -10 m13 12 13 9" stroke="#b3bab0" fill="none" />
    </template>
    <template v-else-if="skill === 'SEWING'">
      <path d="M-3 3 L33 -30" stroke="#929b97" />
      <path d="M31 -29 Q53 -42 49 -20 T68 -16" stroke="#b78666" stroke-width="2" fill="none" />
    </template>
    <template v-else-if="['COOKING', 'BREWING', 'ALCHEMY', 'CONVERT', 'DAIRY'].includes(skill)">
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
      <path d="M90 -70 Q99 -42 98 -2" stroke="#928a75" fill="none" stroke-width="1.5" />
      <ellipse cx="98" cy="0" rx="3" ry="5" fill="#bf7356" />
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
    <g v-else-if="skill === 'TRADE'" fill="#caa357">
      <ellipse cx="6" cy="-3" rx="13" ry="6" />
      <ellipse cx="7" cy="-7" rx="12" ry="5" />
    </g>
  </g>
</template>

<script setup>
import toolAtlas from '@/assets/games/homestead/gear-tools.webp'

// Scale about the palm at (0, 0). Fine tools keep a smaller silhouette than striking tools.
const toolScale = {
  TONGS: 1.06,
  WOOD: 3.06,
  STONE: 1.8,
  FARM: 1.75,
  SMITH: 1.7,
  ENHANCE: 1.7,
  CRAFT: 1.6,
  SALVAGE: 1.6,
  FISHERY: 1.55,
  SEWING: 1.2,
  TRADE: 1.2,
}
defineProps({ skill: { type: String, required: true } })
</script>
