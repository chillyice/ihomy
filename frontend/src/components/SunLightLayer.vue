<!-- 全局窗光投影与天气氛围，光影层级随 --z-deco / --z-atmos 盖在弹窗之上。 -->
<template>
  <div class="sun-light-layer" :class="{ 'is-preview': lightTestMode }" aria-hidden="true">
    <!-- 背景色块:5 个 blur 色块随机飘动(可开关) -->
    <div v-if="blobsEnabled" class="bg-blobs">
      <div class="blob blob-1"></div>
      <div class="blob blob-2"></div>
      <div class="blob blob-3"></div>
      <div class="blob blob-4"></div>
      <div class="blob blob-5"></div>
    </div>

    <!-- 毛玻璃背景层:全屏固定,半透明米色覆盖色块(不用 backdrop-filter 避免与面板叠加) -->
    <div class="glass-bg"></div>

    <!-- 同一白底乘色层内合成天光、窗影和补光，完全受光处透出页面原色。 -->
    <div class="room-lighting" :class="{ 'is-daylit': lightLayerOpacity > 0 && !stormLight }" :style="{ '--room-lamp-mask': lampMask }">
      <div
        v-if="shadowEnabled && skyTint.opacity > 0"
        class="bright-spot sky-tint"
        :style="{ background: skyTint.background, '--sky-opacity': skyTint.opacity }"
      ></div>
      <div v-if="shadowEnabled && diffuseSkyStyle" class="bright-spot" :style="layerStyle(diffuseSkyStyle)"></div>
      <div v-if="shadowEnabled && roomShadeLayer" class="room-shade" :style="layerStyle(roomShadeLayer)"></div>
      <WindowProjection
        v-if="lightLayerOpacity > 0 || stormLight"
        :key="stormLight ? 'lightning' : 'sun'"
        :scene="stormLight ? LIGHTNING_SOURCE : sunScene"
        :sun-move-ms="lightTestMode && !lightTestPaused ? testStepMs : undefined"
        :weather="weatherMode"
        :softness="stormLight ? undefined : skyLight.softness"
        :calibration="windowCalibration"
        :feather-strength="featherStrength"
        :standard="projectionStandard"
        :shadow-alpha="castShade"
        @measure="litFraction = $event"
        :occluders="occluders"
        :desk-casters="deskCasters"
        :sashes="windowSashes"
        :style="stormLight ? { '--lamp-mask': 'none' } : { opacity: projectionOpacity }"
      />

      <!-- 柔和暗角:边缘微压暗,台灯 mask 挖洞(阴影开关可关闭) -->
      <div v-if="shadowEnabled" class="vignette"></div>

      <!-- 体积光:丁达尔效应,screen,光源在页面外上方(天气系数实时应用,opacity 为 0 时完全移除) -->
      <div v-if="themeStore.theme === 'warm' && lightLayerOpacity > 0" class="light-layer" :style="{ opacity: lightLayerOpacity }">
        <div
          class="light-bloom"
          :style="{
            ...sourceStyle,
            background: `radial-gradient(circle, ${sunScene.palette.bloom}, ${sunScene.palette.mid} 35%, transparent 70%)`,
          }"
        ></div>
        <div class="light-source" :style="sourceStyle">
          <div v-for="(rs, i) in rayStyles" :key="i" class="light-ray" :style="rs"></div>
        </div>
      </div>

      <!-- 台灯光源:左上黄金分割点 + 钟摆运动,最顶层(opacity 为 0 时移除) -->
      <div
        v-if="(lampDivOpacity ?? 0) > 0.01"
        class="lamp-light lamp-light-pendulum"
        :style="{
          opacity: sceneOpacity(lampDivOpacity),
          top: '38.2%',
          width: lampRadius * 2 + 'vmax',
          height: lampRadius * 2 + 'vmax',
          background:
            'radial-gradient(circle, rgba(' +
            lampColor +
            ',0.6) 0%, rgba(' +
            lampColor +
            ',0.45) 15%, rgba(' +
            lampColor +
            ',0.3) 35%, rgba(' +
            lampColor +
            ',0.18) 55%, rgba(' +
            lampColor +
            ',0.08) 75%, transparent 95%)',
        }"
      ></div>
    </div>
    <WindowDrift
      :window-width="windowCalibration.windowWidth / 100"
      v-if="openSashes.length && shadowEnabled && weatherEffectEnabled && driftKind"
      :key="driftKind"
      :kind="driftKind"
      :open-sashes="openSashes"
    />
    <!-- 灰尘粒子:光路中的飘浮微粒(天气系数实时应用,opacity 为 0 时移除) -->
    <div v-if="(lightLayerOpacity ?? 0) > 0.01" class="dust-layer" :style="{ opacity: sceneOpacity(lightLayerOpacity ?? 0) }">
      <div
        v-for="d in dustParticles"
        :key="d.id"
        class="dust"
        :style="{
          left: d.left,
          top: d.top,
          width: d.size + 'px',
          height: d.size + 'px',
          animationDuration: d.duration + 's',
          animationDelay: d.delay + 's',
          '--drift': d.drift + 'px',
        }"
      ></div>
    </div>

    <!-- 雪花粒子:从页面最顶端飘落到最底端,数量=降水等级×10,六瓣雪花样式 -->
    <div v-if="snowParticles.length" class="snow-layer">
      <div
        v-for="s in snowParticles"
        :key="s.id"
        class="snowflake"
        :style="{
          left: s.left,
          fontSize: s.size + 'px',
          opacity: s.opacity,
          animationDuration: s.duration + 's',
          animationDelay: s.delay + 's',
          '--drift': s.drift + 'px',
        }"
      >
        ❄
      </div>
    </div>

    <!-- 雨滴粒子:快速下落,数量=降水等级×10 -->
    <div v-if="rainParticles.length" class="rain-layer">
      <div
        v-for="r in rainParticles"
        :key="r.id"
        class="raindrop"
        :style="{
          left: r.left,
          height: r.height + 'px',
          opacity: r.opacity,
          animationDuration: r.duration + 's',
          animationDelay: r.delay + 's',
        }"
      ></div>
    </div>

    <!-- 雾和阴天共用短暂的贴地雾，压光与台灯独立控制。 -->
    <Transition name="fog">
      <div v-if="fogVisible" class="fog-layer" aria-hidden="true"></div>
    </Transition>
  </div>
</template>

<script setup>
import { computed, inject } from 'vue'
import { useThemeStore } from '@/stores/theme'
import { SUN_LIGHT_KEY } from '@/utils/useSunLight'
import { LIGHTNING_SOURCE } from '@/utils/windowProjection'
import WindowProjection from './WindowProjection.vue'
import WindowDrift from './WindowDrift.vue'

const themeStore = useThemeStore()
// 日照时整层一次合成，夜间 display: contents 时在各自亮度上衰减，不改变光影时钟或用户设置。
const sceneOpacity = (opacity) => `calc(${opacity ?? 1} * var(--local-strength, 1))`
const layerStyle = (style) => ({ ...style, opacity: sceneOpacity(style.opacity) })
defineProps({ occluders: { type: Array, default: () => [] } })

// 从 App.vue 注入同一 useSunLight 实例(与 AppSidebar 控制台灯共享状态)
const light = inject(SUN_LIGHT_KEY)
if (!light) {
  console.warn('[SunLightLayer] 未注入光影状态,确保 App.vue 调用了 provide(SUN_LIGHT_KEY, useSunLight())')
}
const {
  sunScene,
  lightTestMode,
  lightTestPaused,
  testStepMs,
  deskCasters,
  windowSashes,
  lampMask,
  lampDivOpacity,
  lampRadius,
  lampColor,
  shadowEnabled,
  windowCalibration,
  projectionStandard,
  featherStrength,
  castShade,
  litFraction,
  roomShadeLayer,
  lightLayerOpacity,
  projectionOpacity,
  blobsEnabled,
  dustParticles,
  snowParticles,
  rainParticles,
  weatherMode,
  weatherEffectEnabled,
  precipLevel,
  skyTint,
  skyLight,
  diffuseSkyStyle,
  fogVisible,
} = light || {}

const stormLight = computed(() => shadowEnabled.value && weatherMode.value === 'thunder')
const openSashes = computed(() => windowSashes.value.filter((sash) => sash.depth > 0))
const driftKind = computed(() => {
  const mode = weatherMode.value
  if (mode === 'rain' || mode === 'thunder' || mode === 'snow') return precipLevel.value > 0 ? (mode === 'snow' ? 'snow' : 'rain') : null
  return 'leaf'
})

const sourceStyle = computed(() => ({ left: sunScene.value.source.x, top: sunScene.value.source.y }))
const rayStyles = computed(() => {
  const { rays, rotation, palette } = sunScene.value
  return rays.map((ray) => ({
    width: ray.width + 'px',
    transform: `translateX(${ray.offset}px) rotate(${rotation}deg)`,
    opacity: ray.opacity,
    filter: `blur(${ray.blur}px)`,
    background: `linear-gradient(to bottom, ${palette.core}, ${palette.mid} 35%, transparent 75%)`,
  }))
})
</script>

<style scoped>
.sun-light-layer {
  pointer-events: none;
  /* 不设 position/inset/z-index:子元素都是 fixed,各自在 root stacking context 中 */
  /* 这样 z-index 270/300 等与页面内容(z=10)、弹窗(z=200)在同一 context 比较,和以前 Home.vue 一样 */
}

/* 毛玻璃背景层:全屏固定,半透明米色,覆盖色块使其柔和(不用 backdrop-filter 避免与面板叠加) */
.glass-bg {
  position: fixed;
  inset: 0;
  z-index: 2;
  pointer-events: none;
  background: var(--light-glass-bg, rgba(250, 246, 236, 0.25));
  transform: translateZ(0);
}

/* 背景色块:清新淡雅,随机飘动(fixed 固定不随页面滚动) */
/* ponytail: 用预模糊 radial-gradient 替代 filter:blur(80px) —— 带 filter 的层随 scale 动画
   会被 Chromium 周期性重栅格化,叠加上方 N 张 backdrop-filter 卡片即首页频闪根因;
   渐变纹理一次栅格化,translate-only 漂移纯合成器变换,视觉等效零滤波成本 */
.bg-blobs {
  position: fixed;
  inset: 0;
  z-index: 1;
  overflow: hidden;
  pointer-events: none;
  transform: translateZ(0);
}
.blob {
  position: absolute;
  border-radius: 50%;
  opacity: 0.25;
  will-change: transform;
  transition:
    opacity 1s ease,
    box-shadow 1s ease;
}
html.dark .blob {
  opacity: 0.08;
}
html.dark .blob-1 {
  box-shadow: 0 0 120px 40px rgba(var(--blob-1), 0.4);
}
html.dark .blob-2 {
  box-shadow: 0 0 120px 40px rgba(var(--blob-2), 0.4);
}
html.dark .blob-3 {
  box-shadow: 0 0 120px 40px rgba(var(--blob-3), 0.4);
}
html.dark .blob-4 {
  box-shadow: 0 0 120px 40px rgba(var(--blob-4), 0.4);
}
html.dark .blob-5 {
  box-shadow: 0 0 120px 40px rgba(var(--blob-5), 0.4);
}
.blob-1 {
  width: 480px;
  height: 480px;
  top: -120px;
  left: -100px;
  background: radial-gradient(circle, rgb(var(--blob-1)) 0%, rgba(var(--blob-1), 0.55) 45%, transparent 70%);
  animation: drift1 22s ease-in-out infinite;
}
.blob-2 {
  width: 560px;
  height: 560px;
  top: 25%;
  right: -180px;
  background: radial-gradient(circle, rgb(var(--blob-2)) 0%, rgba(var(--blob-2), 0.55) 45%, transparent 70%);
  animation: drift2 26s ease-in-out infinite;
}
.blob-3 {
  width: 420px;
  height: 420px;
  bottom: -120px;
  left: 18%;
  background: radial-gradient(circle, rgb(var(--blob-3)) 0%, rgba(var(--blob-3), 0.55) 45%, transparent 70%);
  animation: drift3 20s ease-in-out infinite;
}
.blob-4 {
  width: 380px;
  height: 380px;
  top: 35%;
  left: 32%;
  background: radial-gradient(circle, rgb(var(--blob-4)) 0%, rgba(var(--blob-4), 0.55) 45%, transparent 70%);
  animation: drift4 24s ease-in-out infinite;
}
.blob-5 {
  width: 300px;
  height: 300px;
  bottom: 20%;
  right: 22%;
  background: radial-gradient(circle, rgb(var(--blob-5)) 0%, rgba(var(--blob-5), 0.55) 45%, transparent 70%);
  animation: drift5 18s ease-in-out infinite;
}
/* ponytail: 纯 translate 漂移(无 scale)——scale 变化会触发层重栅格化,是频闪诱因之一 */
@keyframes drift1 {
  0%,
  100% {
    transform: translate(0, 0);
  }
  33% {
    transform: translate(180px, 120px);
  }
  66% {
    transform: translate(-80px, 200px);
  }
}
@keyframes drift2 {
  0%,
  100% {
    transform: translate(0, 0);
  }
  33% {
    transform: translate(-200px, 150px);
  }
  66% {
    transform: translate(120px, -120px);
  }
}
@keyframes drift3 {
  0%,
  100% {
    transform: translate(0, 0);
  }
  50% {
    transform: translate(240px, -160px);
  }
}
@keyframes drift4 {
  0%,
  100% {
    transform: translate(0, 0);
  }
  40% {
    transform: translate(-160px, -120px);
  }
  70% {
    transform: translate(200px, 80px);
  }
}
@keyframes drift5 {
  0%,
  100% {
    transform: translate(0, 0);
  }
  50% {
    transform: translate(-120px, -180px);
  }
}

.sun-light-layer.scene-reading:not(.is-preview) {
  --scene-strength: 0.35;
}
.sun-light-layer.scene-work:not(.is-preview) {
  --scene-strength: 0.58;
}
:global(body.el-popup-parent--hidden .sun-light-layer:not(.is-preview)),
:global(body:has(.el-overlay:not([style*='display: none']), .cmd-panel, .long-press-menu) .sun-light-layer:not(.is-preview)) {
  --scene-strength: 0.18;
}
.sun-light-layer {
  --local-strength: var(--scene-strength, 1);
}
.room-lighting {
  --room-lamp-mask: none;
  --lamp-mask: var(--room-lamp-mask);
  display: contents;
}
.room-lighting.is-daylit {
  opacity: var(--scene-strength, 1);
  --local-strength: 1;
  --lamp-mask: none;
  -webkit-mask-image: var(--room-lamp-mask);
  mask-image: var(--room-lamp-mask);
  display: block;
  position: fixed;
  inset: 0;
  pointer-events: none;
  z-index: var(--z-deco);
  background: white;
  mix-blend-mode: multiply;
}
.is-daylit .vignette {
  z-index: var(--z-deco);
}
.is-daylit .lamp-light {
  mix-blend-mode: screen;
}
.bright-spot {
  position: fixed;
  inset: 0;
  z-index: var(--z-deco);
  pointer-events: none;
  mix-blend-mode: multiply;
  -webkit-mask-image: var(--lamp-mask, none);
  mask-image: var(--lamp-mask, none);
  transform: translateZ(0);
}

.sky-tint {
  --sky-opacity: 0;
  opacity: calc(var(--sky-opacity) * var(--local-strength));
}
html.dark .sky-tint {
  opacity: calc(var(--sky-opacity) * 0.62 * var(--local-strength));
}

/* 台灯光源:氛围层最高(盖在弹窗之上,像灯照在纸面) */
.lamp-light {
  position: fixed;
  border-radius: 50%;
  z-index: calc(var(--z-atmos) + 8);
  pointer-events: none;
  filter: blur(20px);
}

/* 背光处仅受环境天光影响；台灯补光处仍由同一遮罩透光。
   乘色与不透明度都由 roomShadeLayer 给(暖褐,亮度按 ambientShadeLayer 回推)。 */
.room-shade {
  position: fixed;
  inset: 0;
  z-index: calc(var(--z-deco) + 1);
  pointer-events: none;
  mix-blend-mode: multiply;
  -webkit-mask-image: var(--lamp-mask, none);
  mask-image: var(--lamp-mask, none);
}

/* 柔和暗角:氛围层,盖在弹窗之上(压边走暗,弹窗居中不受影响) */
/* 体积光层:丁达尔效应,screen(背景光影,盖在弹窗之上) */
.light-layer {
  position: fixed;
  inset: 0;
  z-index: calc(var(--z-deco) + 6);
  pointer-events: none;
  mix-blend-mode: screen;
  overflow: hidden;
  transition: opacity 3s ease;
  transform: translateZ(0);
}
.light-bloom {
  position: absolute;
  width: 700px;
  height: 700px;
  margin-left: -350px;
  margin-top: -350px;
  border-radius: 50%;
  filter: blur(60px);
  transition:
    background 3s ease,
    left 3s ease,
    top 3s ease;
}
.light-source {
  position: absolute;
  width: 0;
  height: 0;
  transition:
    left 3s ease,
    top 3s ease;
}
.light-ray {
  position: absolute;
  top: 0;
  left: 50%;
  height: 200vh;
  transform-origin: top center;
  transition:
    opacity 3s ease,
    filter 3s ease,
    transform 3s ease,
    background 3s ease;
}

/* 控制台每次跳转或步进都直接显示所选时刻。 */
.sun-light-layer.is-preview :is(.blob, .light-layer, .light-bloom, .light-source, .light-ray) {
  transition: none;
}

.vignette {
  opacity: var(--local-strength);
  position: fixed;
  inset: 0;
  z-index: var(--z-atmos);
  pointer-events: none;
  -webkit-mask-image: var(--lamp-mask, none);
  mask-image: var(--lamp-mask, none);
  background: radial-gradient(
    ellipse 90% 75% at 50% 42%,
    transparent 0%,
    transparent 55%,
    rgba(60, 38, 12, 0.08) 80%,
    rgba(45, 25, 8, 0.18) 100%
  );
  transform: translateZ(0);
}

/* 灰尘粒子:screen 发光,氛围层 */
.dust-layer {
  position: fixed;
  inset: 0;
  z-index: calc(var(--z-atmos) + 2);
  pointer-events: none;
  overflow: hidden;
  mix-blend-mode: screen;
  transform: translateZ(0);
}
.dust {
  position: absolute;
  border-radius: 50%;
  background: var(--light-dust, rgba(255, 238, 185, 0.85));
  box-shadow: 0 0 8px var(--light-dust-glow, rgba(255, 225, 150, 0.7));
  animation: dust-float linear infinite;
}
@keyframes dust-float {
  0% {
    transform: translate(0, 0);
    opacity: 0;
  }
  12% {
    opacity: 0.9;
  }
  28% {
    transform: translate(calc(var(--drift, 60px) * 0.5), calc(var(--drift, 60px) * 1));
    opacity: 1;
  }
  46% {
    transform: translate(calc(var(--drift, 60px) * -0.25), calc(var(--drift, 60px) * 2.5));
    opacity: 0.9;
  }
  64% {
    transform: translate(calc(var(--drift, 60px) * 0.45), calc(var(--drift, 60px) * 4));
    opacity: 0.7;
  }
  82% {
    transform: translate(calc(var(--drift, 60px) * 0.15), calc(var(--drift, 60px) * 6.3));
    opacity: 0.4;
  }
  100% {
    transform: translate(calc(var(--drift, 60px) * -0.3), calc(var(--drift, 60px) * 8.6));
    opacity: 0;
  }
}

/* 雪花层:从顶端飘到底端,六瓣雪花样式(氛围层,雪落在弹窗上) */
.snow-layer {
  position: fixed;
  inset: 0;
  z-index: calc(var(--z-atmos) + 4);
  pointer-events: none;
  overflow: hidden;
  transform: translateZ(0);
}
.snowflake {
  position: absolute;
  top: -20px;
  color: rgba(255, 255, 255, 0.9);
  text-shadow: 0 0 4px rgba(255, 255, 255, 0.6);
  line-height: 1;
  user-select: none;
  animation: snow-fall linear infinite;
}
@keyframes snow-fall {
  0% {
    transform: translate(0, 0) rotate(0deg);
    opacity: 0;
  }
  10% {
    opacity: 1;
  }
  90% {
    opacity: 1;
  }
  100% {
    transform: translate(var(--drift, 50px), 100vh) rotate(360deg);
    opacity: 0;
  }
}

/* 雨滴层:快速下落(氛围层,雨落在弹窗上) */
.rain-layer {
  position: fixed;
  inset: 0;
  z-index: calc(var(--z-atmos) + 4);
  pointer-events: none;
  overflow: hidden;
  transform: translateZ(0);
}
.raindrop {
  position: absolute;
  top: -20px;
  width: 1.5px;
  background: linear-gradient(to bottom, transparent, rgba(180, 200, 230, 0.7));
  animation: rain-fall linear infinite;
}
@keyframes rain-fall {
  0% {
    transform: translateY(0);
    opacity: 0;
  }
  10% {
    opacity: 1;
  }
  100% {
    transform: translateY(100vh);
    opacity: 0.3;
  }
}

/* 底雾始终连成一片，两层低频纹理错开取景，同向缓移。下沿多留出消散上浮的距离。 */
.fog-layer {
  position: fixed;
  inset: 0 0 -2vh;
  z-index: calc(var(--z-deco) + 8);
  overflow: hidden;
  pointer-events: none;
  background: rgba(212, 219, 230, 0.09);
  -webkit-mask-image: linear-gradient(to top, #000 0%, rgba(0, 0, 0, 0.75) 40%, rgba(0, 0, 0, 0.3) 72%, transparent 94%);
  mask-image: linear-gradient(to top, #000 0%, rgba(0, 0, 0, 0.75) 40%, rgba(0, 0, 0, 0.3) 72%, transparent 94%);
}
.fog-layer::before,
.fog-layer::after {
  content: '';
  position: absolute;
  inset: -4% -9%;
  /* 竖屏只取横向雾带的一段，避免挤成竖条。 */
  min-width: 120vh;
  background: url('@/assets/materials/ground-fog.svg') center / 100% 100% no-repeat;
  opacity: 0.21;
  animation: fog-drift 12s linear infinite alternate;
}
.fog-layer::after {
  inset: -22% -9% -9% min(-34%, -31vh);
  opacity: 0.13;
  animation-duration: 22s;
}
@keyframes fog-drift {
  to {
    transform: translate3d(8vw, -2vh, 0);
  }
}
/* 进入快速浮现,消散缓慢淡出并轻微上浮,像雾被风带走 */
.fog-enter-active {
  transition: opacity 0.6s ease;
}
.fog-leave-active {
  transition:
    opacity 2.2s ease,
    transform 2.2s ease;
}
.fog-enter-from,
.fog-leave-to {
  opacity: 0;
}
.fog-leave-to {
  transform: translateY(-2vh);
}

/* 台灯钟摆运动:CSS @keyframes 驱动,不经过 Vue 响应式 */
.lamp-light-pendulum {
  --lamp-swing: min(3vmax, 5vw);
  left: 38.2%;
  transform: translate(-50%, -50%);
  animation: lampSwing 8s ease-in-out infinite;
}
@keyframes lampSwing {
  0%,
  100% {
    transform: translate(calc(-50% - var(--lamp-swing)), -50%) scaleX(0.97);
  }
  50% {
    transform: translate(calc(-50% + var(--lamp-swing)), -50%) scaleX(1.03);
  }
}
.snow-layer,
.rain-layer,
.fog-layer {
  opacity: var(--scene-strength, 1);
}
@media (prefers-contrast: more), (prefers-reduced-transparency: reduce) {
  .sun-light-layer:not(.is-preview) {
    --scene-strength: 0 !important;
  }
}
@media (prefers-reduced-motion: reduce) {
  .sun-light-layer:not(.is-preview) :is(.dust-layer, .snow-layer, .rain-layer) {
    display: none;
  }
}
</style>
