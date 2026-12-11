<template>
  <g stroke="#594738" stroke-width="3" stroke-linecap="round" stroke-linejoin="round">
    <template v-if="['SMITH', 'ENHANCE', 'CRAFT', 'SALVAGE'].includes(skill)">
      <path d="M-5 5 L30 -38" stroke-width="8" stroke="#906b46" />
      <path d="M12 -43 l9 -10 28 20 -8 12Z" fill="#77817e" />
      <path d="M16 -43 l6 -6 22 17" stroke="#b3bab0" fill="none" />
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
    <template v-else-if="['WOOD', 'STONE', 'FARM'].includes(skill)">
      <path d="M-10 12 L39 -47" stroke-width="9" />
      <path d="M-10 12 L39 -47" stroke="#b48b60" stroke-width="5" />
      <path v-if="skill === 'WOOD'" d="M27 -44 L38 -54 Q46 -44 58 -42 Q56 -30 46 -23 Q41 -35 29 -37Z" fill="#929c96" />
      <path v-else-if="skill === 'STONE'" d="M11 -57 Q34 -58 51 -43 Q64 -31 67 -19 Q52 -34 39 -39 L31 -42Z" fill="#88928d" />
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
defineProps({ skill: { type: String, required: true } })
</script>
