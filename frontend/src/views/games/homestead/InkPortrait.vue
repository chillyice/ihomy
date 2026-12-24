<template>
  <span class="ink-portrait" :class="{ female: profile?.appearance.value.gender === 'female' }" aria-hidden="true"></span>
</template>

<script setup>
import { inject } from 'vue'
import { characterKey } from './characterProfile'

const profile = inject(characterKey, null)
</script>

<style scoped>
.ink-portrait {
  display: block;
  width: 100%;
  height: 100%;
  aspect-ratio: 1;
  background: url('../../../assets/games/homestead/ink-portraits.webp') left center / 200% 100% no-repeat;
}
.ink-portrait.female {
  background-position: right center;
}
</style>
