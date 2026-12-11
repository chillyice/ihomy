<template>
  <g transform="translate(267 375)" stroke="#594738" stroke-width="3" stroke-linecap="round" stroke-linejoin="round">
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
      <path d="M-7 6 L35 -28" stroke="#9c7750" stroke-width="7" />
      <ellipse cx="38" cy="-31" rx="13" ry="7" transform="rotate(-30 38 -31)" fill="#b69362" />
    </template>
    <template v-else-if="skill === 'MILL'">
      <path d="M-4 3 L17 -12 L33 1 L47 -12" fill="none" stroke="#8c694d" stroke-width="7" />
    </template>
    <template v-else-if="skill === 'FISHERY'">
      <path d="M-5 6 L33 -34" stroke="#93764d" stroke-width="6" />
      <ellipse cx="48" cy="-42" rx="22" ry="12" fill="#baceb8" />
      <path d="M32 -46 l14 14 m-2 -20 17 15 m-25 2 17 -17" stroke-width="1.5" fill="none" />
    </template>
    <CharacterGearArt v-else :tile="{ tool: true, artCode: 'T_' + skill }" :x="-39" :y="-67" :size="88" />
  </g>
</template>

<script setup>
import CharacterGearArt from './CharacterGearArt.vue'
defineProps({ skill: { type: String, required: true } })
</script>
