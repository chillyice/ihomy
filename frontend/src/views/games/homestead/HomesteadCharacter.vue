<template>
  <svg class="homestead-character" viewBox="0 0 160 188" aria-hidden="true">
    <!-- A sun disk and a ground shadow keep the silhouette legible on either theme. -->
    <circle cx="80" cy="82" r="63" fill="#caa36c" opacity=".16" />
    <circle cx="80" cy="82" r="59" stroke="#c49a61" stroke-width=".7" fill="none" opacity=".45" />
    <ellipse cx="80" cy="175" rx="38" ry="4" fill="#766449" opacity=".2" />
    <g stroke="#493b35" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round">
      <g :transform="joint('body', 80, 121)">
        <path class="breathing" v-if="worn.CLOAK" d="M66 79 Q49 84 44 143 Q66 152 81 145 Q99 152 116 143 Q109 89 94 79Z" fill="#79544e" />
        <g v-for="limb in limbs" :key="limb.side" :transform="limb.frame">
          <g :transform="joint(limb.side + 'Leg', 69, 124)">
            <path d="M59 120 L80 120 L78 146 L74 166 L60 166 L58 146Z" fill="#49585b" />
            <path d="M72 138 L66 155 M60 159 L74 157" fill="none" stroke="#718082" />
            <path d="M61 162 Q67 165 74 161 L75 171 Q69 175 54 172 Q51 168 59 166Z" fill="#443f3a" />
            <path v-if="worn.FEET" d="M58 148 L76 147 L74 166 L76 172 Q65 176 52 172 Q51 167 60 163Z" fill="#895d42" />
          </g>
        </g>
        <g class="breathing">
          <!-- Cross-collar work jacket, bound hem and a cloth sash. -->
          <path d="M68 76 Q80 73 92 76 L100 84 L95 106 L102 134 L78 137 L57 133 L64 106 L59 85Z" :fill="coat" />
          <path d="M69 77 L82 91 L90 77 M92 78 L69 108 L65 126" fill="none" stroke="#dfd0a6" stroke-width="4" />
          <path d="M59 130 Q79 136 100 131 M90 117 L95 127" fill="none" opacity=".55" />
          <path d="M64 107 Q79 111 95 106 L96 114 Q80 119 63 114Z" :fill="worn.WAIST ? '#b78c4e' : '#74604f'" />
          <path d="M91 111 L95 127 L90 124 L87 112Z" fill="#8d6948" />
          <path v-if="worn.CHARM" d="M91 112 Q99 118 94 124 M94 123 l4 5 -4 5 -4 -5Z" fill="#8eb39e" />
          <path d="M74 67 L86 67 L87 77 L80 84 L73 77Z" fill="#da9e78" />
          <path v-if="worn.NECK" d="M70 78 Q80 99 90 78 M80 87 l3 4 -3 4 -3 -4Z" fill="#e1b870" />
          <g v-for="limb in limbs" :key="limb.hand" :transform="limb.frame" :class="{ loaded: worn[limb.hand] }">
            <g :transform="joint(limb.side + 'Arm', 64, 84)">
              <g class="idle-joint shoulder">
                <path d="M64 79 Q56 78 53 89 L49 103 L61 109 L69 89" :fill="coat" />
                <path v-if="worn.SHOULDER" d="M66 79 Q54 75 50 91 L62 94 L69 84Z" fill="#9a8364" />
                <g :transform="joint(limb.side + 'Forearm', 55, 103)">
                  <g class="idle-joint elbow">
                    <path d="M50 101 L61 105 L57 119 L45 115Z" :fill="coat" />
                    <path d="M46 111 L59 115 L57 119 L45 116Z" :fill="worn.WRIST ? '#be9859' : '#e1d0aa'" />
                    <g :transform="joint(limb.side + 'Hand', 51, 117)">
                      <g class="idle-joint wrist">
                        <foreignObject v-if="worn[limb.hand]" x="30" y="95" width="32" height="32" class="held-item">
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
          <g :transform="joint('head', 80, 74)">
            <g class="idle-joint neck">
              <path
                v-if="appearance.hair === 'bob'"
                d="M58 44 Q52 62 55 76 L66 72 L69 49 M102 44 Q108 64 105 76 L94 72 L92 48"
                fill="#403733"
              />
              <g v-for="limb in limbs" :key="limb.side" :transform="limb.frame">
                <ellipse cx="59" cy="55" :rx="appearance.ears === 'round' ? 5 : 3.5" ry="5.5" fill="#e2a883" />
              </g>
              <path d="M58 46 Q57 27 79 26 Q101 25 103 45 L100 60 Q96 70 84 74 Q80 76 74 73 Q61 67 59 58Z" fill="#f1c8a4" />
              <path d="M64 61 l5 1 M91 62 l5 -1" stroke="#dfa181" stroke-width="3" />
              <g v-for="limb in limbs" :key="limb.hand" :transform="limb.frame">
                <path :d="appearance.brows === 'straight' ? 'M65 48 L74 48' : 'M65 49 Q69 46 74 48'" fill="none" stroke-width="2" />
                <path :d="appearance.eyes === 'almond' ? 'M65 54 Q69 50 74 54 Q70 58 65 54Z' : 'M66 53 Q69 51 73 53'" fill="#fff3dc" />
                <ellipse cx="70" cy="54" rx="1.9" :ry="appearance.eyes === 'almond' ? 1.6 : 2.7" fill="#413633" stroke="none" />
              </g>
              <path :d="appearance.nose === 'angular' ? 'M80 54 l-2 6 4 0' : 'M78 59 Q80 61 82 59'" stroke="#c18a68" fill="none" />
              <path :d="appearance.mouth === 'neutral' ? 'M76 65 Q80 64 84 65' : 'M75 64 Q80 69 85 64'" stroke="#935e50" fill="none" />
              <ellipse v-if="appearance.hair !== 'bob' && !worn.HEAD" cx="82" cy="24" rx="12" ry="10" fill="#423935" />
              <path d="M72 27 Q82 23 92 28" stroke="#ac7252" stroke-width="4" fill="none" />
              <path
                :d="
                  appearance.hair === 'bob'
                    ? 'M57 55 Q50 24 78 24 Q106 20 104 56 L97 45 L91 39 L89 45 L82 39 Q72 47 60 46Z'
                    : 'M57 56 Q51 30 71 26 Q93 17 102 37 Q107 44 101 55 L96 45 Q89 41 85 35 Q78 44 64 45Z'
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
const limbs = [
  { side: 'right', hand: 'WEAPON', ring: 'RING_A', frame: '' },
  { side: 'left', hand: 'OFF_HAND', ring: 'RING_B', frame: 'translate(160 0) scale(-1 1)' },
]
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
  font-size: 24px;
  line-height: 1;
}
</style>
