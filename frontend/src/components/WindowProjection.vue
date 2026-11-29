<template>
  <canvas
    ref="surface"
    class="window-projection"
    :class="{ 'lightning-projection': scene.kind === 'lightning' }"
    aria-hidden="true"
  ></canvas>
</template>

<script setup>
import { onMounted, onBeforeUnmount, ref, watch } from 'vue'
import { drawWindowProjection } from '@/utils/windowProjection'
import { projectionCoordinate } from '@/utils/projectionMotion'
import { CASEMENTS, sashAtAngle } from '@/utils/windowSash'

const props = defineProps({
  calibration: Object,
  scene: { type: Object, required: true },
  sunMoveMs: { type: Number, default: 600 },
  standard: { type: String, default: 'corrected' },
  weather: { type: String, required: true },
  softness: Number,
  featherStrength: { type: Number, default: 50 },
  shadowAlpha: { type: Number, required: true },
  occluders: { type: Array, default: () => [] },
  deskCasters: { type: Array, default: () => [] },
  sashes: { type: Array, required: true },
})
const surface = ref(null)
const emit = defineEmits(['measure'])
let needsMeter = true
let lastMeterAt = -Infinity
let observer
let frame = 0
let breezeTimer
let reducedMotion
let strike
let foliageTime = 0
const sampleWeight = projectionCoordinate(props.standard === 'real' ? 1 : 0, true)
const sampleAltitude = projectionCoordinate(props.scene.altitude)
const sampleAzimuth = projectionCoordinate(props.scene.azimuth)
const sampleNoon = projectionCoordinate(props.scene.noonAltitude)
const sampleHinges = props.sashes.map((sash) => projectionCoordinate(sash.angle ?? 0, true))
let snapNextPaint = true

// Coalesce a resize, time step and slider change into one paint. Cloud cover
// and the lamp mask are composited by CSS and never invalidate the aperture.
function schedulePaint() {
  clearTimeout(breezeTimer)
  if (document.hidden || frame) return
  frame = requestAnimationFrame((now) => {
    frame = 0
    const canvas = surface.value
    const scene = props.scene
    const animate = !snapNextPaint && !reducedMotion.matches && scene.kind !== 'lightning'
    snapNextPaint = false
    const duration = animate ? 600 : 0
    const solarDuration = animate ? props.sunMoveMs : 0
    const weight = props.standard === 'real' ? 1 : 0
    const realWeight = sampleWeight(weight, now, duration)
    const altitude = sampleAltitude(scene.altitude, now, solarDuration)
    const azimuth = sampleAzimuth(scene.azimuth, now, solarDuration)
    const noonAltitude = sampleNoon(scene.noonAltitude, now, solarDuration)
    let moving = realWeight !== weight || altitude !== scene.altitude || azimuth !== scene.azimuth || noonAltitude !== scene.noonAltitude
    const sashes = props.sashes.map((sash, i) => {
      const angle = sampleHinges[i](sash.angle ?? 0, now, duration)
      if (angle === (sash.angle ?? 0)) return sash
      moving = true
      return sashAtAngle(CASEMENTS[i], angle)
    })
    if (!reducedMotion.matches) foliageTime = now / 1000
    const painted = drawWindowProjection(canvas, {
      ...props,
      scene: { ...scene, altitude, azimuth, noonAltitude },
      sashes,
      foliageTime,
      realWeight,
      // During continuous playback also meter the moving shadow, at most five times a second.
      onMeasure: needsMeter && scene.kind !== 'lightning' && (!moving || now - lastMeterAt >= 200) ? measure : null,
      width: canvas.clientWidth,
      height: canvas.clientHeight,
    })
    function measure(fraction) {
      lastMeterAt = now
      emit('measure', fraction)
    }
    needsMeter = moving
    if (moving) schedulePaint()
    // Slow movement only needs about twelve samples per second on a stationary window.
    else if (painted && scene.kind !== 'lightning' && !reducedMotion.matches) breezeTimer = setTimeout(schedulePaint, 80)
  })
}

function scheduleStrike() {
  strike?.cancel()
  if (!surface.value || props.scene.kind !== 'lightning' || document.hidden || reducedMotion.matches) return
  strike = surface.value.animate(
    [
      { opacity: 0 },
      { opacity: 1, offset: 0.08 },
      { opacity: 0.3, offset: 0.25 },
      { opacity: 0.85, offset: 0.33, easing: 'ease-out' },
      { opacity: 0 },
    ],
    { duration: 600, delay: 3000 + Math.random() * 7000 },
  )
  strike.onfinish = scheduleStrike
}

function refreshProjection() {
  snapNextPaint = true
  needsMeter = true
  schedulePaint()
  scheduleStrike()
}

onMounted(() => {
  reducedMotion = window.matchMedia('(prefers-reduced-motion: reduce)')
  reducedMotion.addEventListener('change', refreshProjection)
  document.addEventListener('visibilitychange', refreshProjection)
  scheduleStrike()
  observer = new ResizeObserver(refreshGeometry)
  observer.observe(surface.value)
})
watch(
  () => [
    props.standard,
    props.scene,
    props.weather,
    props.softness,
    props.featherStrength,
    props.calibration?.windowWidth,
    props.calibration?.equinoxDepth,
    props.calibration?.winterSummerRatio,
    props.shadowAlpha,
    props.sashes,
    props.deskCasters,
    ...props.occluders,
  ],
  refreshGeometry,
  {
    flush: 'post',
  },
)
function refreshGeometry() {
  needsMeter = true
  schedulePaint()
}
onBeforeUnmount(() => {
  document.removeEventListener('visibilitychange', refreshProjection)
  reducedMotion?.removeEventListener('change', refreshProjection)
  strike?.cancel()
  clearTimeout(breezeTimer)
  observer?.disconnect()
  cancelAnimationFrame(frame)
})
</script>

<style scoped>
.window-projection {
  position: fixed;
  inset: 0;
  width: 100%;
  height: 100%;
  z-index: calc(var(--z-deco) + 2);
  pointer-events: none;
  -webkit-mask-image: var(--lamp-mask, none);
  mask-image: var(--lamp-mask, none);
}
.lightning-projection {
  opacity: 0;
  z-index: calc(var(--z-atmos) + 6);
  mix-blend-mode: screen;
}
</style>
