<template>
  <g aria-hidden="true" class="drawn-bow">
    <g fill="none" stroke="#685946" stroke-width="2">
      <path d="M0 0 H1" data-rig="bowUpperString" />
      <path d="M0 0 H1" data-rig="bowLowerString" />
    </g>
    <g data-rig="bowArrow">
      <path v-if="volley" d="M3 0 109-15l-6-3 15 1-13 6 4-4M3 0l106 15-5-4 14 6-15 1 6-3" stroke="#7b4431" stroke-width="2.5" fill="none" />
      <path d="M0 0 H119" fill="none" stroke="#725338" stroke-width="2.8" />
      <path d="M2 0 l-5 -4 9 1 4 3 -5 3 -8 1Z" fill="#b98f69" stroke="#78583e" stroke-width="1" />
      <path d="M116 -3 l12 3 -12 4 2 -4Z" fill="#89928b" stroke="#554b41" stroke-width="1.5" />
    </g>
    <g data-rig="bowBody" stroke-linecap="round" stroke-linejoin="round">
      <path
        d="M-30 -79 C-27 -68 -18 -68 -12 -53 Q-2 -37 2 -14 L4 -7 4 7 2 14 Q-4 40 -12 54 C-18 68 -27 68 -30 79 Q-28 62 -22 52 Q-8 26 -6 9 L-6 -9 Q-9 -29 -22 -52 Q-28 -63 -30 -79Z"
        :fill="volley ? '#a4473d' : '#b78a54'"
        stroke="#5d4834"
        stroke-width="3"
      />
      <path d="M-24 -64 Q-10 -47 -3 -20 M-4 24 Q-11 45 -21 59" stroke="#e0b87d" stroke-width="2.5" fill="none" />
      <path v-if="volley" d="m-20-53 20 3 6-8-5 25-10 3Zm0 106 20-3 6 8-5-25-10-3Z" :fill="trim" stroke="#563728" stroke-width="2.6" />
      <path
        v-else-if="tile?.artCode?.startsWith('AR_BOW_AIM_')"
        d="m-31-78 20 12-6 13-10-6Zm0 156 20-12-6-13-10 6Z"
        :fill="trim"
        stroke="#563728"
        stroke-width="2.5"
      />
      <path d="M-7 -13 L4 -15 5 13 -7 15Z" :fill="binding" stroke="#574435" stroke-width="2" />
      <path d="M-5 -7 l8 -3 m-8 9 8 -3 m-8 9 8 -3" stroke="#d4b377" stroke-width="2" fill="none" />
    </g>
  </g>
</template>

<script setup>
import { computed } from 'vue'
import { arsenalTrim } from './characterActions'
const props = defineProps({ tile: Object })
const volley = computed(() => props.tile?.artCode?.startsWith('AR_BOW_VOLLEY_'))
const trim = computed(() => arsenalTrim(props.tile?.artCode))
const binding = computed(() => ({ RARE: '#48685e', EPIC: '#705674', LEGENDARY: '#997438' })[props.tile?.quality] || '#785b40')
</script>
