<template>
  <div class="ms" :class="['ms-cond-' + scene, { 'ms-night': night, 'ms-still morning-cloud-still': !animated }]" aria-hidden="true">
    <img
      v-if="photo"
      :key="photo"
      class="ms-photo"
      :class="{ 'ms-loaded': loadedPhoto === photo }"
      :src="photo"
      alt=""
      decoding="async"
      fetchpriority="high"
      @load="loadedPhoto = $event.currentTarget.getAttribute('src')"
    />
    <div v-if="solar" class="ms-solar" :style="solarStyle">
      <div class="ms-solar-glow"></div>
      <div class="ms-source">
        <div v-for="(style, i) in rayStyles" :key="i" class="ms-ray" :style="style"></div>
      </div>
    </div>

    <RandomClouds :scene="scene" :night="night" :wind-scale="windScale" :wind-deg="windDeg" :wind-dir="windDir" :animated="animated" />

    <div v-if="animated && scene === 'thunder'" :key="'storm-' + sceneKey" class="ms-lightning">
      <div v-for="(style, i) in strikes" :key="i" class="ms-strike" :style="style">
        <div class="ms-flash"></div>
        <img class="ms-bolt" :src="lightning" alt="" decoding="async" />
      </div>
    </div>

    <template v-if="landscapeHour != null">
      <div class="ms-tint" :style="{ '--sky': skyTint }"></div>
      <div
        class="ms-land ms-distance"
        :class="{ 'ms-city': distant === skyline }"
        :style="{ backgroundImage: 'url(' + JSON.stringify(distant) + ')' }"
      ></div>
      <picture
        ><source media="(min-aspect-ratio: 1/1)" :srcset="near === park ? parkWide : sillWide" />
        <img class="ms-land" :src="near" alt=""
      /></picture>
    </template>
    <div v-if="particles.length" :key="'particles-' + sceneKey" class="ms-motion" :style="particleFlow">
      <span v-for="(style, i) in particles" :key="i" class="ms-particle" :class="'ms-' + motion" :style="style"></span>
    </div>
    <div v-if="landscapeHour == null" class="ms-scrim"></div>
    <div v-else class="ms-morning-shade"></div>
  </div>
</template>

<script setup>
import { computed, ref, shallowRef, watch } from 'vue'
import { MORNING_SCENES } from '@/utils/morning'
import { getSunScene } from '@/utils/windowLight'
import parkWide from '@/assets/morning/park-wide.svg'
import sillWide from '@/assets/morning/sill-wide.svg'
import ridges from '@/assets/morning/ridges.svg'
import skyline from '@/assets/morning/skyline.svg'
import park from '@/assets/morning/park.svg'
import sill from '@/assets/morning/sill.svg'
import lightning from '@/assets/morning/lightning.webp'
import { pickMorningBackdrop } from './backdrops'
import { morningWindVector } from './cloudMotion'
import RandomClouds from './RandomClouds.vue'

const distant = Math.random() < 0.5 ? ridges : skyline
const near = Math.random() < 0.5 ? park : sill
const skyTint = computed(() => {
  const hour = props.landscapeHour
  if (props.night) return '#11203eb4'
  if (hour < 8) return '#ed9b7689'
  if (hour < 12) return '#4ca8e045'
  return hour < 17 ? '#3876c539' : '#e4815699'
})
const props = defineProps({
  landscapeHour: { type: Number, default: null },
  condition: { type: String, default: 'clear' },
  night: { type: Boolean, default: false },
  sunScene: { type: Object, default: null },
  windScale: { type: [Number, String], default: 0 },
  windDeg: { type: [Number, String], default: null },
  windDir: { type: String, default: '' },
  precipLevel: { type: [Number, String], default: 2 },
  animated: { type: Boolean, default: true },
})

const photo = ref('')
const loadedPhoto = ref('')
const scene = computed(() => {
  const condition = String(props.condition).toLowerCase()
  return MORNING_SCENES.includes(condition) ? condition : 'clear'
})
const rand = (min, max) => min + Math.random() * (max - min)
const sceneKey = computed(() => scene.value + (props.night ? '-night' : '-day'))

// 晴、多云与光尘共用太阳方位和色温,夜里预览白天时用代表光向。
const sampleDaylight = getSunScene({ sunrise: '06:00', sunset: '18:00', slots: [{ time: '14:30', azimuth: 219.6, altitude: 36 }] }, 0)
const solar = computed(() => {
  if (props.night || !['clear', 'cloud'].includes(scene.value)) return null
  const light = props.sunScene
  if (!light || light.isNight) return sampleDaylight
  if (light.hasDirectLight) return light
  if (light.altitude <= 0) return null
  // 光尘的窗面收不到直射时,户外仍能看到地平线上方的太阳。
  return { ...sampleDaylight, source: light.source, rotation: light.rotation }
})
const solarStyle = computed(() => {
  const { source, rotation, palette, lightOpacity } = solar.value
  return {
    '--sun-x': source.x,
    '--sun-angle': Math.max(-52, Math.min(52, rotation)) + 'deg',
    '--sun-bloom': palette.bloom,
    '--sun-mid': palette.mid,
    '--sun-strength': Math.max(0.72, lightOpacity),
  }
})
// 小屏按比例收拢光束之间的距离,太阳方位和角度保持一致。
const beamSpan = (size) => {
  const compact = size * 0.46
  return `clamp(${Math.min(size, compact)}px, ${size / 10}vw, ${Math.max(size, compact)}px)`
}
const rayStyles = computed(() => {
  const { rays, palette } = solar.value
  return rays.map(({ width, offset, opacity, blur }, i) => ({
    '--beam-width': beamSpan(width),
    '--beam-angle': -offset * 0.045 + 'deg',
    '--beam-alpha': Math.max(0.32, opacity) * (scene.value === 'cloud' ? 0.95 : 0.83),
    animationDuration: 6 + i * 1.55 + 's',
    animationDelay: -i * 1.25 + 's',
    filter: `blur(${blur * 0.38}px)`,
    background: `linear-gradient(to bottom, ${palette.core}, ${palette.mid} 23%, transparent 66%)`,
  }))
})

const bound = (value, max, fallback) => {
  const n = Number.parseFloat(value)
  return Number.isFinite(n) ? Math.min(max, Math.max(0, n)) : fallback
}
const wind = computed(() => bound(props.windScale, 12, 0))
const level = computed(() => bound(props.precipLevel, 6, 2))

const drift = computed(() => morningWindVector(props.windDeg, props.windDir))

const strikes = shallowRef([])

function createStrikes() {
  const period = rand(13.5, 17.5)
  return [rand(65, 80), rand(24, 40)].map((x, index) => ({
    '--strike-x': x + '%',
    '--strike-y': rand(16, 27) + '%',
    '--strike-height': rand(41, 55) + 'vh',
    '--strike-mirror': index === 0 ? 1 : -1,
    animationDuration: period + 's',
    animationDelay: index === 0 ? '0s' : period * rand(0.43, 0.55) + 's',
  }))
}

// 同一场景固定素材；云层由 RandomClouds 自管,这里只换底图与闪电。
watch(
  sceneKey,
  () => {
    photo.value = pickMorningBackdrop(scene.value, props.night)
    loadedPhoto.value = ''
    strikes.value = scene.value === 'thunder' ? createStrikes() : []
  },
  { immediate: true },
)

const motion = computed(() => {
  if (!props.animated) return ''
  if (scene.value === 'rain' || scene.value === 'thunder') return 'rain'
  if (scene.value === 'snow') return 'snow'
  return wind.value >= 4 && !props.night ? 'leaf' : ''
})
const particleFlow = computed(() => {
  const push = drift.value.x * Math.min(16, wind.value * 1.6)
  return {
    '--fall-x': push + 'vw',
    '--tilt': -Math.atan2(push, 110) * (180 / Math.PI) + 'deg',
    '--leaf-from': drift.value.x < 0 ? '105%' : '-5%',
    '--leaf-to': drift.value.x < 0 ? '-112vw' : '112vw',
  }
})

const particles = shallowRef([])
const count = computed(() => {
  if (motion.value === 'rain') return Math.round(level.value * 8)
  if (motion.value === 'snow') return Math.round(level.value * 7)
  if (motion.value === 'leaf') return Math.round(wind.value * 1.2)
  return 0
})
watch(
  [sceneKey, motion, count],
  ([key, type, size], [lastKey, lastType] = []) => {
    const retained = key === lastKey && type === lastType ? particles.value.slice(0, size) : []
    const added = Array.from({ length: size - retained.length }, () => {
      const duration = type === 'rain' ? rand(0.65, 1.35) : type === 'snow' ? rand(8, 17) : rand(8, 14) * (4 / wind.value)
      return {
        left: type === 'leaf' ? 'var(--leaf-from)' : rand(-8, 108) + '%',
        top: type === 'leaf' ? rand(55, 97) + '%' : '-5vh',
        width: (type === 'rain' ? rand(0.7, 1.4) : type === 'snow' ? rand(1.4, 4) : rand(4, 8)) + 'px',
        height: type === 'rain' ? rand(12, 34) + 'px' : undefined,
        opacity: type === 'leaf' ? rand(0.4, 0.72) : rand(0.2, 0.62),
        animationDuration: duration + 's',
        animationDelay: -rand(0, duration) + 's',
        '--sway': rand(-24, 24) + 'px',
      }
    })
    particles.value = [...retained, ...added]
  },
  { immediate: true },
)
</script>

<style scoped>
.ms {
  position: absolute;
  inset: 0;
  overflow: hidden;
  pointer-events: none;
  contain: layout style paint;
  background: linear-gradient(#3e7395, #536a69);
}
.ms-cond-cloud {
  background: linear-gradient(#456d8b, #536a69);
}
.ms-cond-overcast {
  background: linear-gradient(#687886, #515a5a);
}
.ms-cond-rain {
  background: linear-gradient(#435464, #354347);
}
.ms-cond-snow {
  background: linear-gradient(#8799a7, #566776);
}
.ms-cond-fog {
  background: linear-gradient(#88989f, #4d6669);
}
.ms-cond-thunder {
  background: linear-gradient(#273644, #293639);
}
.ms-night {
  background: linear-gradient(#101b2d, #172433);
}

.ms-photo {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  object-fit: cover;
  object-position: 50% 56%;
  opacity: 0;
}
.ms-loaded {
  opacity: 1;
}
/* 上缘外同一点发出光晕和光束；水平位置与入射方向继续沿用光尘。 */
.ms-solar {
  --sun-x: 50%;
  --sun-y: min(-28px, -5vmin);
  --sun-angle: 0deg;
  --sun-bloom: transparent;
  --sun-mid: transparent;
  --sun-strength: 1;
  --solar-mask: linear-gradient(#000 17%, rgba(0, 0, 0, 0.77) 39%, transparent 84%);
  position: absolute;
  inset: 0;
  mix-blend-mode: screen;
  -webkit-mask-image: var(--solar-mask);
  mask-image: var(--solar-mask);
}
.ms-solar-glow,
.ms-source {
  position: absolute;
  left: var(--sun-x);
  top: var(--sun-y);
}
.ms-solar-glow {
  width: clamp(232px, 51vmin, 530px);
  aspect-ratio: 1;
  transform: translate(-50%, -50%) scale(0.94);
  background: radial-gradient(circle, var(--sun-bloom) 0%, var(--sun-mid) 30%, transparent 69%);
  filter: blur(19px);
  opacity: calc(var(--sun-strength) * 0.8);
  animation: ms-glow-drift 11s ease-in-out infinite alternate;
}
.ms-source {
  width: 0;
  height: 0;
  transform: rotate(var(--sun-angle));
  transition: transform 1.8s ease;
}
.ms-ray {
  --beam-width: 0px;
  --beam-angle: 0deg;
  --beam-alpha: 0;
  position: absolute;
  top: 0;
  left: calc(var(--beam-width) * -0.5);
  width: var(--beam-width);
  height: 116vh;
  opacity: var(--beam-alpha);
  transform: rotate(var(--beam-angle)) scaleX(0.83);
  transform-origin: top center;
  animation: ms-beam-drift ease-in-out infinite alternate;
}
.ms-cond-cloud .ms-solar-glow {
  animation-duration: 8s;
}
.ms-cond-cloud .ms-ray {
  animation-name: ms-beam-through-cloud;
}
@keyframes ms-glow-drift {
  from {
    opacity: calc(var(--sun-strength) * 0.64);
    transform: translate(-50%, -50%) scale(0.9);
  }
  to {
    opacity: var(--sun-strength);
    transform: translate(-50%, -50%) scale(1.12);
  }
}
@keyframes ms-beam-drift {
  from {
    opacity: calc(var(--beam-alpha) * 0.57);
    transform: rotate(calc(var(--beam-angle) - 1.5deg)) scaleX(0.7);
  }
  to {
    opacity: var(--beam-alpha);
    transform: rotate(calc(var(--beam-angle) + 1.5deg)) scaleX(1.08);
  }
}
@keyframes ms-beam-through-cloud {
  from {
    opacity: calc(var(--beam-alpha) * 0.28);
    transform: rotate(calc(var(--beam-angle) - 1.7deg)) scaleX(0.68);
  }
  to {
    opacity: var(--beam-alpha);
    transform: rotate(calc(var(--beam-angle) + 1.7deg)) scaleX(1.14);
  }
}

/* 闪电和云内亮斑一同出现,天空其余区域保持原亮度。 */
.ms-lightning,
.ms-strike,
.ms-flash {
  position: absolute;
  inset: 0;
}
.ms-lightning {
  mix-blend-mode: screen;
}
.ms-strike {
  --strike-x: 74%;
  --strike-y: 20%;
  --strike-height: 48vh;
  --strike-mirror: 1;
  opacity: 0;
  animation: ms-lightning-strike 15s linear infinite;
}
.ms-flash {
  background: radial-gradient(ellipse 46% 34% at var(--strike-x) var(--strike-y), rgba(185, 211, 247, 0.44), transparent 78%);
}
.ms-bolt {
  position: absolute;
  left: var(--strike-x);
  top: var(--strike-y);
  height: min(var(--strike-height), 500px);
  width: auto;
  transform: translate(-50%, -13%) scaleX(var(--strike-mirror));
}
@keyframes ms-lightning-strike {
  0%,
  7%,
  10%,
  100% {
    opacity: 0;
  }
  7.4% {
    opacity: 0.86;
  }
  8.1% {
    opacity: 0.05;
  }
  8.6% {
    opacity: 0.57;
  }
}

.ms-motion,
.ms-scrim {
  position: absolute;
  inset: 0;
}
.ms-motion {
  --fall-x: 0vw;
  --tilt: 0deg;
  --leaf-from: -5%;
  --leaf-to: 112vw;
}
.ms-particle {
  --sway: 0px;
  position: absolute;
  animation-timing-function: linear;
  animation-iteration-count: infinite;
}
.ms-rain {
  background: linear-gradient(transparent, #dceaff 85%, transparent);
  animation-name: ms-rain-fall;
}
.ms-snow {
  aspect-ratio: 1;
  border-radius: 50%;
  background: #f4f8fb;
  animation-name: ms-snow-fall;
}
.ms-leaf {
  aspect-ratio: 1.85;
  border-radius: 0 75%;
  background: linear-gradient(140deg, #ba9a68, #6d693d);
  animation-name: ms-leaf-fly;
}
@keyframes ms-rain-fall {
  0% {
    transform: rotate(var(--tilt));
  }
  100% {
    transform: translate(var(--fall-x), 111vh) rotate(var(--tilt));
  }
}
@keyframes ms-snow-fall {
  45% {
    transform: translate(calc(var(--fall-x) * 0.45 + var(--sway)), 49vh);
  }
  100% {
    transform: translate(var(--fall-x), 110vh);
  }
}
@keyframes ms-leaf-fly {
  45% {
    transform: translate(calc(var(--leaf-to) * 0.45), var(--sway)) rotate(190deg);
  }
  100% {
    transform: translate(var(--leaf-to), -12vh) rotate(390deg);
  }
}

.ms-scrim {
  background: linear-gradient(180deg, rgba(11, 23, 36, 0.51), rgba(11, 23, 36, 0.47) 55%, rgba(8, 16, 28, 0.67));
}
.ms-cond-clear:not(.ms-night) .ms-scrim,
.ms-cond-cloud:not(.ms-night) .ms-scrim {
  background: linear-gradient(180deg, rgba(11, 23, 36, 0.35), rgba(11, 23, 36, 0.38) 55%, rgba(8, 16, 28, 0.57));
}
.ms-night .ms-scrim {
  background: linear-gradient(180deg, rgba(5, 10, 22, 0.15), rgba(5, 10, 22, 0.13) 55%, rgba(5, 10, 22, 0.45));
}
.ms-still .ms-source,
.ms-still .ms-ray,
.ms-still .ms-solar-glow {
  animation: none !important;
  transition: none;
}
@media (prefers-reduced-motion: reduce) {
  .ms-motion,
  .ms-lightning {
    display: none;
  }
  .ms-source,
  .ms-ray,
  .ms-solar-glow {
    animation: none;
    transition: none;
  }
}
.ms-land,
.ms-tint,
.ms-morning-shade {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
}
.ms-land {
  top: auto;
  height: 43%;
}
.ms-tint {
  --sky: #4ca8e045;
  background: linear-gradient(transparent 20%, var(--sky) 61%, #93b7cd 78%);
}
.ms-cond-snow .ms-tint,
.ms-cond-rain .ms-tint,
.ms-cond-fog .ms-tint,
.ms-cond-thunder .ms-tint {
  background: linear-gradient(transparent 25%, #7493ab66 54%, #91aabb 76%);
}
.ms-night .ms-tint {
  background: linear-gradient(transparent 20%, #11203e99 55%, #263d5a 77%);
}
.ms-distance {
  background-size: 100% 100%;
}
@media (min-aspect-ratio: 1/1) {
  .ms-city {
    background-size: auto 100%;
    background-repeat: repeat-x;
  }
}
.ms-morning-shade {
  background: linear-gradient(#092137ae, #09213786 43%, transparent 71%, #081627b2);
}
.ms-night .ms-morning-shade {
  background: linear-gradient(#09192caf, #14224466 71%, #081627bc);
}
</style>
