<template>
  <g :transform="joint('Arm', shoulder)">
    <g
      class="pivot shoulder action-joint"
      :data-rig="lead ? 'arm' : 'support'"
      :class="{ loaded: held }"
      :style="pivot(shoulder, lead ? 'arm' : 'support')"
    >
      <path
        :d="
          near
            ? 'M138 256 Q143 239 157 240 Q174 243 170 260 L151 319 Q147 333 134 332 Q119 328 122 313Z'
            : 'M232 245 Q244 244 249 259 L263 312 Q266 324 255 329 Q244 332 240 319 L226 265 Q221 251 232 245Z'
        "
        fill="#91a08e"
        stroke="#514b40"
        stroke-width="3"
        :class="{ dyed: worn.BODY }"
      />
      <CharacterPart :name="side + 'Arm'" :class="{ dyed: worn.BODY }" />
      <g :transform="joint('Forearm', elbow)">
        <g
          class="pivot elbow action-joint"
          :data-rig="lead ? 'elbow' : 'supportElbow'"
          :style="pivot(elbow, lead ? 'elbow' : 'supportElbow')"
        >
          <path
            :d="
              near
                ? 'M121 320 Q124 307 138 308 Q154 309 153 323 L143 355 Q140 366 128 367 Q113 365 113 352Z'
                : 'M241 321 Q238 310 249 307 Q260 305 264 318 L274 350 Q277 361 266 365 Q255 368 252 357Z'
            "
            fill="#91a08e"
            stroke="#514b40"
            stroke-width="3"
            :class="{ dyed: worn.BODY }"
          />
          <path
            :d="
              near
                ? 'M117 353 Q129 351 140 360 L136 376 Q131 385 120 380 Q111 377 113 369Z'
                : 'M254 356 Q264 351 272 355 L276 370 Q275 378 266 380 Q257 381 255 371Z'
            "
            fill="#efc49e"
            stroke="#5d4c40"
            stroke-width="3"
            :class="{ gloved: worn.HANDS }"
          />
          <CharacterPart :name="side + 'Forearm'" :class="{ dyed: worn.BODY }" />
          <path
            v-if="worn.WRIST"
            :d="near ? 'M108 340 l41 11 -3 10 -41 -11Z' : 'M247 346 l27 -9 3 10 -27 9Z'"
            fill="#ad8656"
            stroke="#614b39"
            stroke-width="2.5"
          />
          <g :transform="joint('Hand', wrist)">
            <g
              class="pivot wrist action-joint"
              :data-rig="lead ? 'wrist' : 'supportWrist'"
              :style="pivot(wrist, lead ? 'wrist' : 'supportWrist')"
            >
              <g v-if="held" :transform="`translate(${palm.join(' ')})`">
                <g class="action-joint" :data-rig="lead ? 'implement' : 'supportImplement'" :style="implementMotion">
                  <CharacterWorkTool v-if="workTool" :skill="workTool" />
                  <g v-else :transform="`translate(${gripShift}) rotate(${mount.turn}) scale(${mount.flip ? -1 : 1} 1)`">
                    <CharacterGearArt
                      v-if="!drawBow || !lead"
                      :tile="held"
                      :size="mount.size"
                      :x="-mount.x * mount.size"
                      :y="-mount.y * mount.size"
                    />
                  </g>
                </g>
              </g>
              <g :class="near ? 'near-palm' : 'far-palm'">
                <CharacterPart :name="side + 'Hand'" :class="{ gloved: worn.HANDS }" />
              </g>
              <path
                v-if="held || ((paired || drawBow) && !lead)"
                :d="near ? 'M118 374 q2 -6 8 -4 l9 4 q4 4 0 7 q-3 2 -8 -1 l-5 -2' : 'M257 374 q1 -6 6 -6 l9 2 q5 2 3 6 q-2 3 -7 2 l-6 -1'"
                fill="#f3c9a5"
                stroke="#765a46"
                stroke-width="2"
                stroke-linecap="round"
                :class="{ gloved: worn.HANDS }"
              />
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
import { arms } from './characterRig'
import { jointMotion, weaponMount } from './characterActions'
import CharacterGearArt from './CharacterGearArt.vue'
import CharacterWorkTool from './CharacterWorkTool.vue'
import CharacterPart from './CharacterPart.vue'

const props = defineProps({
  near: Boolean,
  drawBow: Boolean,
  paired: Boolean,
  clip: Object,
  offActive: Boolean,
  worn: { type: Object, required: true },
  pose: { type: Object, required: true },
})
const side = computed(() => (props.near ? 'near' : 'far'))
const shoulder = computed(() => arms[side.value].shoulder)
const elbow = computed(() => arms[side.value].elbow)
const wrist = computed(() => arms[side.value].wrist)
const held = computed(() => props.worn[props.near ? 'OFF_HAND' : 'WEAPON'])
const palm = computed(() => arms[side.value].palm)
const gripShift = computed(() =>
  props.paired && lead.value && props.clip?.gripOffset ? props.clip.gripOffset.map((n) => -n).join(' ') : '0 0',
)
const workTool = computed(() => held.value?.workSkill || (held.value?.tool && held.value.artCode?.match(/^T_(.+)$/)?.[1]))
const mount = computed(() => weaponMount(held.value))
const lead = computed(() => props.near === props.offActive)
// Clip angles describe the implement in stage space. The fingers stay on its local origin.
const implementMotion = computed(() => {
  const clip = props.clip
  if (!clip?.implement || !lead.value) return jointMotion(null, 'implement')
  const residual = clip.implement.map((angle, i) =>
    ['torso', 'arm', 'elbow', 'wrist'].reduce((v, joint) => v - (clip[joint]?.[i] || 0), angle),
  )
  return jointMotion({ implement: residual }, 'implement')
})
const pivot = ([x, y], channel) => ({ transformOrigin: `${x}px ${y}px`, ...jointMotion(props.clip, channel) })
function joint(part, [x, y]) {
  const angle = props.pose[(props.near ? 'left' : 'right') + part]
  return Number.isFinite(angle) ? `rotate(${angle} ${x} ${y})` : undefined
}
</script>

<style scoped>
/* The palm cutouts meet the coat in the source drawing. Trim its edge off the moving fist. */
.near-palm {
  clip-path: path('M104 355 L148 364 Q146 377 136 387 Q125 400 112 387 Q101 378 104 355Z');
}
.far-palm {
  clip-path: path('M249 364 L277 355 Q284 368 277 381 Q267 393 256 384 Q250 380 249 364Z');
}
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
