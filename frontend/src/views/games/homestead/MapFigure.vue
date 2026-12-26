<template>
  <svg class="map-figure" :class="{ lit, unplaced: isTraining(code) && !level && !phase }" viewBox="0 0 192 192" aria-hidden="true">
    <ellipse
      v-if="frames.length && isTraining(code) && level"
      class="footprint"
      cx="98"
      cy="173"
      :rx="practiceSize(code, level) * 0.4"
      ry="8"
    />
    <g v-for="(picture, i) of frames" :key="i" :class="{ cycling: frames.length > 1 }" :style="{ animationDelay: (i - 4) * 0.4 + 's' }">
      <image
        v-if="isTraining(code) && level"
        class="cast"
        :href="picture.src"
        width="192"
        height="192"
        :transform="shadowProjection(code)"
      />
      <image class="figure" :href="picture.src" width="192" height="192" />
      <path :transform="picture.transform" :d="picture.d" fill="transparent" pointer-events="visibleFill" />
    </g>
  </svg>
</template>
<script>
import worker from '../../../assets/games/homestead/yard-carpenter.webp'
import { yardLayers } from './yardLandmark'
import { isTraining, practiceDepth } from './trainingPeak'
const cache = new Map(),
  images = new Map()
function load(src) {
  if (!images.has(src)) {
    const img = new Image()
    img.src = src
    images.set(
      src,
      img
        .decode()
        .then(() => img)
        .catch((err) => {
          images.delete(src)
          throw err
        }),
    )
  }
  return images.get(src)
}
function snapshot(canvas, ctx) {
  // Hit-test only painted pixels. Each run is one scanline, including holes under eaves.
  const size = canvas.width
  const pixels = ctx.getImageData(0, 0, size, size).data
  let d = ''
  for (let y = 0; y < size; y++) {
    let start = -1
    for (let x = 0; x <= size; x++) {
      const on = x < size && pixels[4 * (y * size + x) + 3] > 55
      if (on && start < 0) start = x
      if (!on && start >= 0) {
        d += 'M' + start + ' ' + y + 'H' + x + 'v1H' + start + 'Z'
        start = -1
      }
    }
  }
  return { d, transform: 'scale(' + 192 / size + ')', src: canvas.toDataURL() }
}
const propsLayout = { stock: [5, 186, 60], rail: [117, 186, 64], side: [2, 148, 42], cart: [126, 163, 64] }
// 将同一幅器具的剪影从接地点投向画面右下方，投影不参与命中。
function shadowProjection(code) {
  const low = code === 'QI' || code === 'MAGIC' || code === 'VITALITY'
  const dx = low ? 0.12 : 0.36,
    dy = low ? 0.09 : 0.18
  return 'matrix(1 0 ' + -dx + ' ' + -dy + ' ' + 174 * dx + ' ' + 174 * (1 + dy) + ')'
}
function practiceSize(code, level = 0) {
  if (code === 'MAGIC') return 151 + level * 3

  return code === 'VITALITY' ? 85 + level * 9 : 132 + level * 5
}
async function compose(code, level, phase) {
  const canvas = document.createElement('canvas')
  canvas.width = canvas.height = 320
  const ctx = canvas.getContext('2d', { willReadFrequently: true })
  ctx.scale(320 / 192, 320 / 192)
  for (const { position, style } of yardLayers(code, level || 0)) {
    const img = await load(style.backgroundImage.slice(5, -2))
    const [cols, rows] = style.backgroundSize.split(' ').map((n) => parseFloat(n) / 100)
    const [x, y] = style.backgroundPosition.split(' ').map(parseFloat)
    const w = img.width / cols,
      h = img.height / rows
    const size = practiceSize(code, level)
    const [left, bottom, width] = propsLayout[position] || [96 - size / 2, 181, size]
    const height = (width * h * practiceDepth(code, level)) / w
    ctx.drawImage(
      img,
      Math.round((x * (cols - 1)) / 100) * w + 1,
      Math.round((y * (rows - 1)) / 100) * h + 1,
      w - 2,
      h - 2,
      left,
      bottom - height,
      width,
      height,
    )
  }
  if (!phase) return [snapshot(canvas, ctx)]
  if (phase === 'confirming') return [snapshot(canvas, ctx)]
  const base = ctx.getImageData(0, 0, canvas.width, canvas.height),
    img = await load(worker),
    w = img.width / 4,
    h = img.height / 2
  return [0, 1, 2, 3].map((i) => {
    ctx.putImageData(base, 0, 0)
    ctx.drawImage(img, i * w + 1, phase === 'planning' ? 1 : h + 1, w - 2, h - 2, 79, 74, 112, 112)
    return snapshot(canvas, ctx)
  })
}
</script>
<script setup>
import { shallowRef, watchEffect } from 'vue'
const props = defineProps({ code: String, level: Number, phase: String, lit: Boolean })
const frames = shallowRef([])
watchEffect((onCleanup) => {
  let active = true
  onCleanup(() => (active = false))
  const args = [props.code, props.level, props.phase],
    key = args.join('|')
  if (!cache.has(key)) {
    if (cache.size >= 80) cache.delete(cache.keys().next().value)
    cache.set(key, compose(...args))
  }
  frames.value = []
  cache
    .get(key)
    .then((p) => {
      if (active) frames.value = p
    })
    .catch(() => cache.delete(key))
})
</script>
<style scoped>
.map-figure {
  display: block;
  pointer-events: none;
  overflow: visible;
  filter: drop-shadow(0 4px 3px #24170399);
  transition: filter 0.2s;
}
.map-figure.training {
  filter: sepia(0.07) saturate(0.94) drop-shadow(0 1px 1px #32170355);
}
.map-figure .cast {
  pointer-events: none;
  opacity: 0.38;
  filter: brightness(0.1) sepia(1) blur(4px);
}
.footprint {
  pointer-events: none;
  fill: #381b0d80;
  filter: blur(6px);
}
.map-figure.unplaced:not(:hover, .lit) image {
  opacity: 0.58;
  filter: saturate(0.35);
}
.map-figure path {
  cursor: pointer;
  pointer-events: fill;
}
.map-figure image {
  pointer-events: none;
  transition: transform 0.22s;
}
.map-figure:is(:hover, .lit),
button:focus-visible .map-figure {
  filter: drop-shadow(1px 0 #fff1a7) drop-shadow(-1px 0 #ffe289) drop-shadow(0 -2px #fff3ae) drop-shadow(0 0 6px #ffc14c)
    drop-shadow(0 10px 6px #241700cc);
}
.map-figure.training:is(:hover, .lit) {
  filter: brightness(1.13) saturate(1.08) drop-shadow(0 7px 5px #27190873);
}
@media (prefers-reduced-motion: no-preference) {
  .map-figure:is(:hover, .lit) .figure {
    transform: translateY(-5px);
  }
}

.cycling:not(:first-child) {
  display: none;
}
@media (prefers-reduced-motion: no-preference) {
  .map-figure .cycling:nth-child(n) {
    display: block;
    animation: site-frame 1.6s steps(1, end) infinite;
  }
}
@keyframes site-frame {
  0% {
    visibility: visible;
  }
  25%,
  100% {
    visibility: hidden;
  }
}
.map-figure g[style] path {
  pointer-events: visibleFill;
}
</style>
