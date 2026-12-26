<template>
  <g stroke="#402b23" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" :transform="right ? '' : 'scale(-1 1)'">
    <g v-if="tier === 9">
      <path d="M-5 3Q-20-15-47-21Q-34-4-20 1Q-43-4-51 8Q-41 13-27 11Q-41 22-42 30Q-20 28-5 3" fill="#167e76" />
      <path d="M-12 8L-36 25M-12 8L-43 8M-10 5L-40-16" fill="none" stroke="#f8c943" stroke-width="3" />
      <path d="M5 8L0 28H9M16 8L13 28H23" fill="none" stroke-width="4" />
      <path d="M-22 0Q-11-8 9-9Q18-8 16-23Q17-40 31-37Q44-34 40-20Q26-15 28-3Q27 13 14 16Q-11 20-22 0" fill="#ee5732" />
      <path d="M-22 0Q-3-15 15-1Q9 10-13 9Z" fill="#ffd354" />
      <path d="M36-24L49-19L36-17Z" fill="#f3a322" />
      <path d="M20-32Q9-35 5-48Q20-46 23-38L32-51L34-37" fill="#ec4927" />
      <circle cx="31" cy="-26" r="3" fill="#361a18" />
    </g>
    <g v-else>
      <path d="M-23 4L-20 27H-13L-11 2M8 6L10 27H16L19 3" fill="#7b5541" />
      <path d="M-23-8Q-43-15-44 4Q-43 13-39 14L-36 7Q-41-4-26-3" :fill="coat" />
      <path d="M-26-6Q-25-14-10-13L12-12L15-25L29-21L26-5Q25 12 13 14H-9Q-32 13-26-6" :fill="coat" />
      <path v-if="tier === 6" d="M-24-9Q-17-35-9-18Q-1-36 11-11" :fill="coat" />
      <path d="M-16 7Q0 14 18 2Q16 14-1 14Q-14 14-16 7" fill="#edd3a2" stroke="none" />
      <path d="M-22 7L-29 24Q-30 30-23 30H-20L-12 11M14 8L17 29H24L23 4" :fill="coat" />
      <path d="M-30 25L-22 25L-21 30H-31ZM16 25L24 25L26 30H16Z" fill="#49332b" />
      <path
        v-if="tier === 2 || tier === 5"
        d="M-29-3Q-36-14-23-17Q-16-26-8-18Q0-26 7-18Q24-23 22-9Q30-2 19 5Q15 16 6 10Q-1 20-9 12Q-19 18-22 8Q-31 6-29-3Z"
        fill="#fff3cd"
      />
      <g v-if="[3, 4, 7].includes(tier)">
        <path
          v-for="color in ['#513220', '#cd9243']"
          :key="color"
          d="M17-29L5-41L1-56M6-40L-5-42L-10-50M2-51L9-57M28-31L36-47L34-57M36-46L44-50L46-56"
          fill="none"
          :stroke="color"
          :stroke-width="color === '#513220' ? 5 : 2"
        />
        <ellipse v-for="n in 5" :key="n" :cx="-18 + 6 * n" :cy="-8 + (n % 2) * 4" rx="2.4" ry="1.8" fill="#fbe1ad" stroke="none" />
      </g>
      <path v-if="tier === 1" d="M16-26Q-1-37 0-51Q14-50 22-32M21-29Q17-55 27-54Q34-48 28-28" :fill="coat" />
      <path v-else d="M20-27Q7-40 0-34Q6-19 20-20M24-27Q33-44 42-38Q41-28 32-23" :fill="coat" />
      <path v-if="tier === 2" d="M12-28C-8-38-11-9 4-13Q11-16 5-21Q1-24 0-18" fill="#c68e4d" />
      <path d="M12-18Q11-34 25-32Q34-33 38-20L43-13Q46-4 35-2L23-5Q9-8 12-18" :fill="coat" />
      <path d="M24-8Q26-19 38-16Q48-16 46-8Q44 0 31-2Q26-3 24-8" fill="#f0d7b6" />
      <circle cx="39" cy="-11" r="1.5" fill="#36201a" />
      <circle cx="26" cy="-21" r="4" fill="#302221" /><circle cx="27" cy="-22" r="1.6" fill="#fffde9" stroke="none" />
      <path d="M11-11Q17-5 24-7" fill="none" stroke="#b53f26" stroke-width="4" />
      <circle cx="20" cy="-3" r="4" fill="#ffda66" />
    </g>
  </g>
</template>
<script setup>
import { computed } from 'vue'
const props = defineProps({ tier: Number, right: Boolean })
const coat = computed(
  () => ['#a38b73', '#785541', '#b87d47', '#976142', '#fee3bb', '#d2a460', '#ca7136', '#83523c'][props.tier - 1] || '#b58a57',
)
</script>
