<template>
  <svg class="homestead-character" viewBox="0 0 160 188" aria-hidden="true">
    <!-- A sun disk and a ground shadow keep the silhouette legible on either theme. -->
    <circle cx="80" cy="82" r="63" fill="#caa36c" opacity=".16" />
    <circle cx="80" cy="82" r="59" stroke="#c49a61" stroke-width=".7" fill="none" opacity=".45" />
    <ellipse cx="80" cy="175" rx="38" ry="4" fill="#766449" opacity=".2" />
    <g stroke="#493b35" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round">
      <g :transform="joint('body', 80, 121)">
        <path class="breathing" v-if="worn.CLOAK" d="M66 79 Q49 84 44 143 Q66 152 81 145 Q99 152 116 143 Q109 89 94 79Z" fill="#79544e" />
        <g v-for="limb in limbs" :key="limb.side" :transform="limb.legFrame">
          <g :transform="joint(limb.side + 'Leg', 69, 124)">
            <path d="M59 120 L80 120 L78 146 L74 166 L60 166 L58 146Z" fill="#49585b" />
            <path d="M72 138 L66 155 M60 159 L74 157" fill="none" stroke="#718082" />
            <path d="M60 162 Q67 165 74 161 L76 166 Q84 167 84 171 Q80 174 59 172Z" fill="#443f3a" />
            <path v-if="worn.FEET" d="M59 148 L76 147 L75 164 Q85 166 85 171 Q80 175 58 172Z" fill="#895d42" />
          </g>
        </g>
        <g class="breathing">
          <!-- Paint the far arm behind the jacket and the near arm over it. -->
          <template v-for="limb in limbs" :key="limb.side">
            <g v-if="limb.side === 'right'">
              <!-- Cross-collar work jacket, bound hem and a cloth sash. -->
              <path d="M69 77 Q77 73 88 75 Q96 76 100 84 L97 106 L102 132 Q93 137 81 137 L58 133 L65 105 L62 85Z" :fill="coat" />
              <path d="M73 77 L89 91 L93 78 M94 79 Q88 97 76 109 L71 126" fill="none" stroke="#dfd0a6" stroke-width="4" />
              <path d="M59 130 Q79 136 100 131 M90 117 L95 127" fill="none" opacity=".55" />
              <path d="M64 107 Q79 111 95 106 L96 114 Q80 119 63 114Z" :fill="worn.WAIST ? '#b78c4e' : '#74604f'" />
              <path d="M91 111 L95 127 L90 124 L87 112Z" fill="#8d6948" />
              <path v-if="worn.CHARM" d="M91 112 Q99 118 94 124 M94 123 l4 5 -4 5 -4 -5Z" fill="#8eb39e" />
              <path d="M75 67 L88 67 L89 77 L84 83 L74 77Z" fill="#da9e78" />
              <path v-if="worn.NECK" d="M70 78 Q80 99 90 78 M80 87 l3 4 -3 4 -3 -4Z" fill="#e1b870" />
            </g>
            <g :transform="limb.armFrame" :class="{ loaded: worn[limb.hand] }">
              <g :transform="joint(limb.side + 'Arm', 64, 84)">
                <g class="idle-joint shoulder">
                  <path d="M64 79 Q56 78 53 89 L49 103 L61 109 L69 89" :fill="coat" />
                  <path v-if="worn.SHOULDER" d="M67 78 Q54 76 49 90 L47 98 Q56 102 63 97 L70 84Z" fill="#9a8364" />
                  <g :transform="joint(limb.side + 'Forearm', 55, 103)">
                    <g class="idle-joint elbow">
                      <path d="M50 101 L61 105 L57 119 L45 115Z" :fill="coat" />
                      <path d="M46 111 L59 115 L57 119 L45 116Z" :fill="worn.WRIST ? '#be9859' : '#e1d0aa'" />
                      <g :transform="joint(limb.side + 'Hand', 51, 117)">
                        <g class="idle-joint wrist">
                          <foreignObject
                            v-if="worn[limb.hand]"
                            :x="limb.side === 'left' ? -54 : 46"
                            :transform="limb.side === 'left' ? 'scale(-1 1)' : undefined"
                            y="76"
                            width="50"
                            height="50"
                            class="held-item"
                          >
                            <GearIcon :code="worn[limb.hand].artCode" :fallback="worn[limb.hand].tool?.icon || worn[limb.hand].icon" />
                          </foreignObject>
                          <path d="M47 116 Q43 120 46 125 Q50 130 54 125 L57 119Z" :fill="worn.HANDS ? '#845f48' : '#edbc95'" />
                          <path v-if="worn[limb.ring]" d="M46 123 l4 2" stroke="#e9bd64" stroke-width="2.5" />
                        </g>
                      </g>
                    </g>
                  </g>
                </g>
              </g>
            </g>
          </template>
          <g :transform="joint('head', 80, 74)">
            <g class="idle-joint neck">
              <path
                v-if="appearance.hair === 'bob'"
                d="M58 44 Q52 62 55 76 L66 72 L69 49 M102 44 Q108 64 105 76 L94 72 L92 48"
                fill="#403733"
              />
              <path
                d="M58 45 Q59 27 81 26 Q101 26 104 44 L103 53 Q107 57 103 59 L101 60 Q99 69 89 73 Q83 76 76 72 Q64 68 60 57Z"
                fill="#f1c8a4"
              />
              <ellipse cx="62" cy="55" :rx="appearance.ears === 'round' ? 5 : 3.5" ry="5.5" fill="#e2a883" />
              <path d="M70 61 l5 1 M97 61 l3 -1" stroke="#dfa181" stroke-width="3" />
              <g v-for="frame in eyeFrames" :key="frame" :transform="frame">
                <path :d="appearance.brows === 'straight' ? 'M65 48 L74 48' : 'M65 49 Q69 46 74 48'" fill="none" stroke-width="2" />
                <path :d="appearance.eyes === 'almond' ? 'M65 54 Q69 50 74 54 Q70 58 65 54Z' : 'M66 53 Q69 51 73 53'" fill="#fff3dc" />
                <ellipse cx="70" cy="54" rx="1.9" :ry="appearance.eyes === 'almond' ? 1.6 : 2.7" fill="#413633" stroke="none" />
              </g>
              <path
                transform="translate(11 0)"
                :d="appearance.nose === 'angular' ? 'M80 54 l-2 6 4 0' : 'M78 59 Q80 61 82 59'"
                stroke="#c18a68"
                fill="none"
              />
              <path
                transform="translate(9 0)"
                :d="appearance.mouth === 'neutral' ? 'M76 65 Q80 64 84 65' : 'M75 64 Q80 69 85 64'"
                stroke="#935e50"
                fill="none"
              />
              <ellipse v-if="appearance.hair !== 'bob' && !worn.HEAD" cx="76" cy="24" rx="12" ry="10" fill="#423935" />
              <path d="M67 27 Q77 23 87 28" stroke="#ac7252" stroke-width="4" fill="none" />
              <path
                :d="
                  appearance.hair === 'bob'
                    ? 'M58 56 Q50 29 73 24 Q98 18 104 43 L104 50 L97 44 L93 39 L90 45 L86 40 Q76 48 66 47 L63 54Z'
                    : 'M59 55 Q51 49 56 36 Q60 24 76 24 Q96 21 102 36 L104 46 Q96 43 90 35 Q85 42 74 46 Q68 48 65 54 L63 50Z'
                "
                fill="#423935"
              />
              <path d="M61 39 Q69 29 79 29 M90 30 Q96 33 99 39" stroke="#736054" fill="none" />
              <g v-if="worn.HEAD">
                <path d="M55 41 Q59 23 79 20 Q101 21 106 41Z" fill="#b9955d" />
                <path d="M48 43 Q79 29 112 43 Q105 48 94 44 Q76 39 61 46Z" fill="#d7b977" />
              </g>
            </g>
          </g>
        </g>
      </g>
    </g>
  </svg>
</template>

<script setup>
import { computed } from 'vue'
import GearIcon from './GearIcon.vue'

const props = defineProps({
  tiles: { type: Array, default: () => [] },
  appearance: { type: Object, default: () => ({}) },
  // Angles in each joint's local frame. Both sides use the same mirrored drawing.
  pose: { type: Object, default: () => ({}) },
})
// C stance: the left limbs recede on the far (screen-right) side.
const limbs = [
  {
    side: 'left',
    hand: 'OFF_HAND',
    ring: 'RING_B',
    armFrame: 'translate(141 0) scale(-0.74 0.98)',
    legFrame: 'translate(33 -1) scale(0.86 0.99)',
  },
  { side: 'right', hand: 'WEAPON', ring: 'RING_A', armFrame: 'translate(6 1)', legFrame: 'translate(-1 0)' },
]
// The near eye keeps its full width. Compress the far brow and eye together.
const eyeFrames = ['translate(8 0)', 'translate(147 -0.5) scale(-0.72 1)']
const worn = computed(() =>
  Object.fromEntries(props.tiles.filter((tile) => !tile.reserved && (tile.item || tile.tool)).map((tile) => [tile.code, tile])),
)
const coat = computed(() => (worn.value.BODY ? '#526979' : '#839789'))
function joint(name, x, y) {
  const angle = props.pose[name]
  return Number.isFinite(angle) ? `rotate(${angle} ${x} ${y})` : undefined
}
</script>

<style scoped>
.homestead-character {
  display: block;
  justify-self: center;
  width: min(100%, 150px);
  height: auto;
}
@media (prefers-reduced-motion: no-preference) {
  .idle-joint {
    transform-box: view-box;
    animation: idle-pivot 4.4s ease-in-out infinite;
    animation-delay: var(--lag);
  }
  .shoulder {
    transform-origin: 64px 84px;
    --angle: 3.8deg;
    --lag: 0s;
  }
  .loaded .shoulder {
    --angle: 2.7deg;
  }
  .elbow {
    transform-origin: 55px 103px;
    --angle: -2.2deg;
    --lag: 0.13s;
  }
  .wrist {
    transform-origin: 51px 117px;
    --angle: 1.8deg;
    --lag: 0.25s;
  }
  .neck {
    transform-origin: 80px 74px;
    --angle: -1.35deg;
    --lag: 0.1s;
  }
  .breathing {
    transform-box: view-box;
    transform-origin: 80px 125px;
    animation: homestead-breath 4.4s ease-in-out infinite;
  }
}
@keyframes idle-pivot {
  0%,
  100% {
    transform: rotate(0deg);
  }
  42% {
    transform: rotate(var(--angle));
  }
}
@keyframes homestead-breath {
  0%,
  100% {
    transform: none;
  }
  42% {
    transform: translateY(-0.8px) rotate(0.65deg);
  }
}
.held-item {
  font-size: 40px;
  line-height: 1;
}
</style>
