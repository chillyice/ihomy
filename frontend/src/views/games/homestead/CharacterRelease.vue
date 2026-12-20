<template>
  <g v-if="clip && source" class="release" aria-hidden="true">
    <g v-if="attack === 'SLASH' || attack === 'BLUNT'">
      <path
        class="release-effect blade-trail"
        :d="bladeTrail"
        pathLength="1"
        fill="none"
        :stroke="attack === 'BLUNT' ? '#e5a056' : '#c6a674'"
        :stroke-width="attack === 'BLUNT' ? 8 : 4"
        stroke-linecap="round"
      />
    </g>
    <g v-else :transform="`translate(${source.x} ${source.y})`">
      <g class="release-effect projectile">
        <path v-if="attack === 'BOW' || attack === 'CROSSBOW'" :d="art.shape" fill="#c59a63" stroke="#75553c" stroke-width="2.5" />
        <path v-else :d="art.shape" :fill="art.color" stroke="#fff1d2" stroke-width="2" />
      </g>
    </g>
  </g>
</template>

<script setup>
import { computed } from 'vue'
import { stageGrip } from './characterRig'
import { weaponMount } from './characterActions'

const props = defineProps({ attack: String, clip: Object, nearLead: Boolean, tile: Object })

// Attachment points in normalized inventory cells, before grip alignment and mirroring.
const marks = {
  BOW: { tip: [0.41, 0.52], shape: 'M-37 0 H4 L-2 -4 13 0 -2 5 4 0' },
  CROSSBOW: { tip: [0.75, 0.29], shape: 'M-24 0 H3 L-2 -3 10 0 -2 4 3 0' },
  THROW: { tip: [0.48, 0.65], color: '#b7a37b', shape: 'M-9 -4 L-1 -3 6 -9 5 -1 11 5 3 4 -4 10 -4 2Z' },
  METAL: { tip: [0.5, 0.75], color: '#c6b367', shape: 'M-8 7 L16 -4 0 12Z' },
  WOOD: { tip: [0.82, 0.15], color: '#81ab75', shape: 'M-8 6 Q-9 -9 13 -9 Q11 7 -8 6Z' },
  WATER: { tip: [0.58, 0.29], color: '#74b6ce', shape: 'M9 -11 Q15 6 3 9 Q-13 9 9 -11Z' },
  FIRE: { tip: [0.62, 0.22], color: '#dc8b55', shape: 'M-9 7 Q-9 0 1 -11 L0 -3 9 -9 Q15 8 -9 7Z' },
  EARTH: { tip: [0.48, 0.2], color: '#b7986d', shape: 'M-12 5 L-8 -7 5 -9 12 1 4 8Z' },
  SLASH: { tip: [0.1, 0.9] },
  BLUNT: { tip: [0.58, 0.41] },
}
const art = computed(() => marks[props.attack])
const mount = computed(() => weaponMount({ ...props.tile, attackType: props.attack }))
function tipAt(frame) {
  const grip = stageGrip(props.clip, props.nearLead, frame)
  const { x, y, size, turn, flip } = mount.value
  const tip = mount.value.tip ?? art.value.tip
  const dx = (tip[0] - x) * size * (flip ? -1 : 1)
  const dy = (tip[1] - y) * size
  const radians = ((turn + grip.angle) * Math.PI) / 180
  return { x: grip.x + dx * Math.cos(radians) - dy * Math.sin(radians), y: grip.y + dx * Math.sin(radians) + dy * Math.cos(radians) }
}
const source = computed(() => (props.clip && art.value ? tipAt(1) : null))
const bladeTrail = computed(() => {
  const contact = source.value
  const follow = tipAt(2)
  const grip = stageGrip(props.clip, props.nearLead, 1)
  const dx = contact.x - grip.x
  const dy = contact.y - grip.y
  // Tangent for a clockwise arc, starting at the blade tip on the contact frame.
  return `M${contact.x} ${contact.y} q${-dy * 0.5} ${dx * 0.5} ${follow.x - contact.x} ${follow.y - contact.y}`
})
</script>

<style scoped>
.release-effect {
  opacity: 0;
}
@media (prefers-reduced-motion: no-preference) {
  .projectile {
    animation: flight var(--action-period) linear var(--action-repeat) both;
  }
  .blade-trail {
    stroke-dasharray: 1;
    animation: follow-blade var(--action-period) ease-in-out var(--action-repeat) both;
  }
}
@keyframes flight {
  0%,
  57.99% {
    opacity: 0;
    transform: translateX(0);
  }
  58% {
    opacity: 1;
    transform: translateX(0);
  }
  76% {
    opacity: 1;
  }
  88%,
  100% {
    opacity: 0;
    transform: translateX(135px);
  }
}
@keyframes follow-blade {
  0%,
  57.99% {
    opacity: 0;
    stroke-dashoffset: 1;
  }
  58% {
    opacity: 0.15;
    stroke-dashoffset: 1;
  }
  68% {
    opacity: 0.48;
  }
  72% {
    opacity: 0.32;
    stroke-dashoffset: 0;
  }
  81%,
  100% {
    opacity: 0;
    stroke-dashoffset: -1;
  }
}
</style>
