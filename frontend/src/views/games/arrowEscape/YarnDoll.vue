<template>
  <svg viewBox="0 0 100 110" aria-hidden="true" :style="{ color: fur }">
    <ellipse cx="50" cy="102" rx="34" ry="5" fill="#32629b25" />
    <g stroke="#552f39" stroke-width="2.4" stroke-linejoin="round" fill="currentColor">
      <g v-for="side in [1, -1]" :key="side" :transform="side === 1 ? '' : 'translate(100 0) scale(-1 1)'">
        <path v-if="kind === 'cat'" d="M17 43L19 12Q20 8 42 27Z" />
        <ellipse
          v-else
          cx="29"
          :cy="rabbit ? 24 : 31"
          :rx="rabbit ? 10 : 14"
          :ry="rabbit ? 22 : 14"
          transform="rotate(-14 29 30)"
          :fill="panda ? '#494359' : 'currentColor'"
        />
        <ellipse v-if="!panda" cx="27" cy="26" rx="5" :ry="rabbit ? 14 : 6" fill="#ff9698" stroke="none" />
        <ellipse cx="26" cy="78" rx="9" ry="13" transform="rotate(32 26 78)" />
      </g>
      <rect x="29" y="58" width="42" height="43" rx="20" />
      <path d="M36 81Q50 91 64 81M36 87Q50 97 64 87" stroke="#fff9" stroke-dasharray="3 2" fill="none" />
      <ellipse v-for="x in [32, 68]" :key="x" :cx="x" cy="95" rx="12" ry="10" :fill="panda ? '#494359' : 'currentColor'" />
      <path d="M28 66Q50 73 72 66L70 77Q50 82 30 77Z" fill="#2ab6ab" />
      <rect x="15" y="22" width="70" height="50" rx="25" />
      <path d="M28 35Q50 22 72 35" fill="none" stroke="#95505966" stroke-dasharray="3 3" />
      <g v-for="x in [34, 66]" :key="x" stroke="none">
        <ellipse v-if="panda" :cx="x" cy="48" rx="10" ry="11" fill="#494359" />
        <circle :cx="x" cy="48" r="4.3" fill="#362333" />
        <circle :cx="x - 1" cy="47" r="1.5" fill="white" />
        <ellipse :cx="x === 34 ? 28 : 72" cy="56" rx="6" ry="3" fill="#ff8291" />
      </g>
      <ellipse cx="50" cy="56" rx="11" ry="8" fill="#fff3db" stroke="none" />
      <path d="M47 52H53L50 55Z M44 57Q47 61 50 56Q53 61 56 57" fill="#573242" stroke-linecap="round" />
    </g>
  </svg>
</template>
<script setup>
import { computed } from 'vue'
const props = defineProps({ kind: { type: String, required: true } })
const rabbit = computed(() => props.kind === 'bunny')
const panda = computed(() => props.kind === 'panda')
const fur = computed(() => ({ bear: '#da9968', bunny: '#ffc7cc', cat: '#ffba50', panda: '#fff7ed' })[props.kind])
</script>
