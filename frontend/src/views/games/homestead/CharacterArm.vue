<template>
  <g :transform="joint('Arm', shoulder)">
    <g class="pivot shoulder action-joint" :class="{ loaded: held }" :style="pivot(shoulder, lead ? 'arm' : 'support')">
      <ellipse :cx="elbow[0]" :cy="elbow[1]" :rx="near ? 19 : 12" ry="7" fill="#8d9c8a" :class="{ dyed: worn.BODY }" />
      <CharacterPart :name="side + 'Arm'" :class="{ dyed: worn.BODY }" />
      <g :transform="joint('Forearm', elbow)">
        <g class="pivot elbow action-joint" :style="pivot(elbow, lead ? 'elbow' : 'supportElbow')">
          <ellipse :cx="wrist[0]" :cy="wrist[1]" :rx="near ? 15 : 10" ry="6" fill="#eac09b" :class="{ gloved: worn.HANDS }" />
          <CharacterPart :name="side + 'Forearm'" :class="{ dyed: worn.BODY }" />
          <path
            v-if="worn.WRIST"
            :d="near ? 'M108 340 l41 11 -3 10 -41 -11Z' : 'M247 346 l27 -9 3 10 -27 9Z'"
            fill="#ad8656"
            stroke="#614b39"
            stroke-width="2.5"
          />
          <g :transform="joint('Hand', wrist)">
            <g class="pivot wrist action-joint" :style="pivot(wrist, lead ? 'wrist' : 'supportWrist')">
              <CharacterWorkTool v-if="held?.workSkill" :skill="held.workSkill" />
              <CharacterGearArt v-else-if="held" :tile="held" :size="heldSize" :x="grip.x" :y="grip.y" />
              <CharacterPart :name="side + 'Hand'" :class="{ gloved: worn.HANDS }" />
              <path
                v-if="worn[near ? 'RING_B' : 'RING_A']"
                :d="near ? 'M109 377 q5 4 11 3' : 'M265 379 l9 -4'"
                stroke="#d4ae63"
                stroke-width="4"
                fill="none"
              />
            </g>
          </g>
        </g>
      </g>
      <CharacterGearArt v-if="near && worn.SHOULDER" :tile="worn.SHOULDER" :x="102" :y="224" :size="97" />
    </g>
  </g>
</template>

<script setup>
import { computed } from 'vue'
import { jointMotion } from './characterActions'
import CharacterGearArt from './CharacterGearArt.vue'
import CharacterWorkTool from './CharacterWorkTool.vue'
import CharacterPart from './CharacterPart.vue'

const props = defineProps({
  near: Boolean,
  clip: Object,
  offActive: Boolean,
  worn: { type: Object, required: true },
  pose: { type: Object, required: true },
})
const side = computed(() => (props.near ? 'near' : 'far'))
const shoulder = computed(() => (props.near ? [155, 253] : [232, 256]))
const elbow = computed(() => (props.near ? [137, 320] : [251, 317]))
const wrist = computed(() => (props.near ? [128, 362] : [263, 362]))
const held = computed(() => props.worn[props.near ? 'OFF_HAND' : 'WEAPON'])
const heldSize = computed(() => (held.value?.tool || (props.near && !held.value?.attackType) ? 88 : 199))
const grip = computed(() => {
  const [x, y] = props.near ? [126, 379] : [267, 375]
  // Long weapons in the atlas run from a lower-left grip to an upper-right tip.
  if (['BOW', 'CROSSBOW', 'BASH', 'THROW'].includes(held.value?.attackType)) {
    return { x: x - heldSize.value * 0.5, y: y - heldSize.value * 0.52 }
  }
  const shaft = !held.value?.tool && (!props.near || held.value?.attackType)
  return { x: x - heldSize.value * (shaft ? 28 / 199 : 0.48), y: y - heldSize.value * (shaft ? 176 / 199 : 0.7) }
})
const lead = computed(() => props.near === props.offActive)
const pivot = ([x, y], channel) => ({ transformOrigin: `${x}px ${y}px`, ...jointMotion(props.clip, channel) })
function joint(part, [x, y]) {
  const angle = props.pose[(props.near ? 'left' : 'right') + part]
  return Number.isFinite(angle) ? `rotate(${angle} ${x} ${y})` : undefined
}
</script>

<style scoped>
.dyed {
  filter: sepia(0.22) hue-rotate(95deg) saturate(0.8);
}
.gloved {
  filter: brightness(0.58) sepia(0.55);
}
@media (prefers-reduced-motion: no-preference) {
  .pivot {
    transform-box: view-box;
    animation: arm-breath 4.4s ease-in-out infinite;
    animation-delay: var(--lag);
  }
  .shoulder {
    --angle: 2.4deg;
    --lag: 0s;
  }
  .shoulder.loaded {
    --angle: 1.5deg;
  }
  .elbow {
    --angle: -1.7deg;
    --lag: 0.13s;
  }
  .wrist {
    --angle: 1.4deg;
    --lag: 0.25s;
  }
}
@keyframes arm-breath {
  0%,
  100% {
    transform: rotate(0deg);
  }
  42% {
    transform: rotate(var(--angle));
  }
}
</style>
