<!-- 桌宠:一只沿桌沿散步的 DeepSeek 小鲸鱼(娘化)。装饰层,默认关闭,开关在「窗下桌面」设置卡。 -->
<template>
  <Teleport to="body">
    <div v-if="seat" class="desk-pet-layer" data-desk-layer>
      <button
        type="button"
        class="desk-pet"
        :class="{ walking: moving, sleeping, happy }"
        :style="petStyle"
        :title="t('windowDesk.petPat')"
        tabindex="-1"
        aria-hidden="true"
        @click="pat"
      >
        <span class="pet-shadow"></span>
        <span class="pet-body">
          <span class="pet-float">
            <svg class="pet-svg" viewBox="0 0 200 200" focusable="false">
              <defs>
                <clipPath id="pet-body-clip">
                  <path d="M100 42C132 42 157 67 159 101C161 138 135 163 100 163C65 163 39 138 41 101C43 67 68 42 100 42Z" />
                </clipPath>
                <linearGradient id="pet-body-fill" x1="0" y1="0" x2="0" y2="1">
                  <stop offset="0%" stop-color="#657BF0" />
                  <stop offset="62%" stop-color="#5A6FE4" />
                  <stop offset="100%" stop-color="#4D60CE" />
                </linearGradient>
              </defs>

              <!-- 尾鳍压在身后,散步时轻轻摆 -->
              <path
                class="pet-tail"
                d="M149 124C164 112 180 116 186 130C175 133 169 143 164 152C159 143 154 133 149 124Z"
                fill="#4A5BC4"
                stroke="#3D4AA4"
                stroke-width="2.4"
                stroke-linejoin="round"
              />

              <!-- 两侧胸鳍 -->
              <path
                class="pet-fin pet-fin-left"
                d="M48 110C33 117 26 128 30 140C38 133 45 127 54 123Z"
                fill="#5A6FE4"
                stroke="#3D4AA4"
                stroke-width="2.2"
                stroke-linejoin="round"
              />
              <path
                class="pet-fin pet-fin-right"
                d="M152 110C167 117 174 128 170 140C162 133 155 127 146 123Z"
                fill="#5A6FE4"
                stroke="#3D4AA4"
                stroke-width="2.2"
                stroke-linejoin="round"
              />

              <!-- 圆滚滚的身体 -->
              <path
                d="M100 42C132 42 157 67 159 101C161 138 135 163 100 163C65 163 39 138 41 101C43 67 68 42 100 42Z"
                fill="url(#pet-body-fill)"
                stroke="#3D4AA4"
                stroke-width="2.6"
              />

              <!-- 奶油白肚皮与手绘边 -->
              <ellipse cx="100" cy="137" rx="42" ry="25" fill="#E7ECFF" clip-path="url(#pet-body-clip)" />
              <path
                d="M60 128C72 146 128 146 140 128"
                fill="none"
                stroke="#C9D3F7"
                stroke-width="2"
                stroke-linecap="round"
                clip-path="url(#pet-body-clip)"
              />
              <ellipse
                cx="88"
                cy="76"
                rx="26"
                ry="13"
                fill="#F1F4FF"
                opacity="0.24"
                transform="rotate(-18 88 76)"
                clip-path="url(#pet-body-clip)"
              />
              <!-- 两三笔干笔痕 -->
              <path d="M120 58C128 63 134 70 138 78" fill="none" stroke="#8FA0F5" stroke-width="2" stroke-linecap="round" opacity="0.7" />
              <path d="M54 122C56 132 60 140 66 147" fill="none" stroke="#8FA0F5" stroke-width="1.8" stroke-linecap="round" opacity="0.5" />

              <!-- 眼睛、睫毛、腮红、ω 嘴 -->
              <g class="pet-eyes">
                <ellipse cx="78" cy="101" rx="8.4" ry="10.6" fill="#2B2A36" />
                <ellipse cx="122" cy="101" rx="8.4" ry="10.6" fill="#2B2A36" />
                <circle cx="75.2" cy="96.6" r="2.9" fill="#FFFDF6" />
                <circle cx="119.2" cy="96.6" r="2.9" fill="#FFFDF6" />
                <circle cx="81" cy="105.4" r="1.4" fill="#FFFDF6" opacity="0.75" />
                <circle cx="125" cy="105.4" r="1.4" fill="#FFFDF6" opacity="0.75" />
                <g stroke="#2B2A36" stroke-width="1.7" stroke-linecap="round">
                  <path d="M69 92.4 65 88.6" />
                  <path d="M73.4 89.6 71 85" />
                  <path d="M78.6 88.6 77.4 83.8" />
                  <path d="M131 92.4 135 88.6" />
                  <path d="M126.6 89.6 129 85" />
                  <path d="M121.4 88.6 122.6 83.8" />
                </g>
              </g>
              <ellipse cx="64" cy="121" rx="10" ry="5.4" fill="#E8836B" opacity="0.34" />
              <ellipse cx="136" cy="121" rx="10" ry="5.4" fill="#E8836B" opacity="0.34" />
              <path d="M92 116Q100 124 108 116" fill="none" stroke="#2B2A36" stroke-width="2.6" stroke-linecap="round" />

              <!-- 头顶小蝴蝶结 -->
              <g transform="rotate(-14 70 52)">
                <g class="pet-bow">
                  <path d="M70 52 56 44 54 55 67 58Z" fill="#E07A5F" stroke="#C9654C" stroke-width="1.6" stroke-linejoin="round" />
                  <path d="M70 52 84 42 86 53 73 58Z" fill="#E88C74" stroke="#C9654C" stroke-width="1.6" stroke-linejoin="round" />
                  <circle cx="70" cy="52" r="4.2" fill="#F2A891" stroke="#C9654C" stroke-width="1.4" />
                </g>
              </g>

              <!-- 头顶水花,一直慢慢地冒 -->
              <g class="pet-spout">
                <circle class="pet-bubble b1" cx="95" cy="30" r="4.6" fill="#D7E2FF" stroke="#9FB2F4" stroke-width="1.2" />
                <circle class="pet-bubble b2" cx="105" cy="20" r="3.4" fill="#E3EAFF" stroke="#9FB2F4" stroke-width="1.1" />
                <circle class="pet-bubble b3" cx="99" cy="11" r="2.5" fill="#EDF2FF" stroke="#9FB2F4" stroke-width="1" />
              </g>
            </svg>
          </span>
          <span class="pet-hearts"><i></i><i></i><i></i></span>
          <span class="pet-zzz">z</span>
        </span>
      </button>
    </div>
  </Teleport>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, ref, shallowRef, watch } from 'vue'
import { useRoute } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { DESK_FLOATS, deskLanes, placeDeskPet } from '@/utils/deskSpace'
import {
  petBodyRadius,
  petFits,
  petFirstDelay,
  petIdleDelay,
  petRetryDelay,
  petSleepMs,
  petSpan,
  petWalkDuration,
  petWalkTarget,
} from '@/utils/deskPet'
import { inDeskPlayback } from '@/utils/deskPlayback'

// 与爪印共用一套桌沿与占用:小物、侧栏、浮窗、弹窗都算障碍。
// 暖居把整块工作台居中放进 .gc-studio,窗口一窄两侧留白就被它吃掉,不整块避让会站到左栏导航上。
const OBSTACLES = [DESK_FLOATS, '.app-sidebar', '.window-rail', '.gc-studio', '.gc-topbar', '.desk-object', '[role="dialog"]'].join(',')

const { t } = useI18n()
const route = useRoute()
const seat = shallowRef(null)
const moving = ref(false)
const sleeping = ref(false)
const happy = ref(false)
const duration = ref(0)
const lean = ref(0)
const blinkDelay = ref('0s')

const petStyle = computed(() => {
  const spot = seat.value
  if (!spot) return {}
  return {
    '--pet-x': spot.x + 'px',
    '--pet-y': spot.y + 'px',
    '--pet-size': spot.size + 'px',
    '--pet-move': duration.value + 's',
    '--pet-lean': lean.value + 'deg',
    '--pet-blink-delay': blinkDelay.value,
  }
})

let timer = 0
let walkTimer = 0
let happyTimer = 0
let frame = 0
let reduced = null
let lastCheck = 0

function clearTimers() {
  clearTimeout(timer)
  clearTimeout(walkTimer)
  clearTimeout(happyTimer)
  timer = walkTimer = happyTimer = 0
}

function scene() {
  const width = document.documentElement.clientWidth
  // 与爪印同口径:只在两侧的窄边留白里活动,手机优先让出触摸区。
  const lanes = deskLanes(width, window.innerHeight, 0, null, Math.min(180, Math.max(84, width * 0.1)))
  const obstacles = [...document.querySelectorAll(OBSTACLES)]
    .map((el) => el.getBoundingClientRect())
    .filter((rect) => rect.width && rect.height)
  return { lanes, obstacles }
}

function schedule(delay) {
  clearTimeout(timer)
  timer = setTimeout(step, delay)
}

function hide() {
  clearTimers()
  moving.value = false
  sleeping.value = false
  happy.value = false
  seat.value = null
}

function place() {
  if (!reduced || reduced.matches || document.hidden || inDeskPlayback()) return
  const { lanes, obstacles } = scene()
  const size = Math.round(Math.min(132, Math.max(88, window.innerHeight * 0.115)))
  const spot = placeDeskPet(lanes, obstacles, size)
  if (!spot) {
    schedule(petRetryDelay())
    return
  }
  duration.value = 0
  moving.value = false
  sleeping.value = false
  lean.value = 0
  blinkDelay.value = (-Math.random() * 5.6).toFixed(2) + 's'
  seat.value = spot
  schedule(petIdleDelay())
}

function walk() {
  const spot = seat.value
  if (!spot) return
  const { lanes, obstacles } = scene()
  const lane = lanes.find((entry) => spot.x >= entry.left && spot.x <= entry.right)
  if (!lane) return hide()
  const span = petSpan(spot.y, spot.x, petBodyRadius(spot.size), lane, obstacles)
  const target = petWalkTarget(spot.y, span)
  if (target == null) return schedule(petIdleDelay())
  const distance = Math.abs(target - spot.y)
  duration.value = petWalkDuration(distance) / 1000
  lean.value = target > spot.y ? 7 : -7
  moving.value = true
  seat.value = { ...spot, y: target }
  walkTimer = setTimeout(() => {
    moving.value = false
    lean.value = 0
    duration.value = 0
    schedule(petIdleDelay())
  }, petWalkDuration(distance))
}

function step() {
  if (!seat.value) return place()
  if (!reduced || reduced.matches || document.hidden || inDeskPlayback()) return hide()
  const roll = Math.random()
  if (roll < 0.5) walk()
  else if (roll < 0.62) {
    sleeping.value = true
    timer = setTimeout(() => {
      sleeping.value = false
      schedule(petIdleDelay())
    }, petSleepMs())
  } else schedule(petIdleDelay())
}

// 摸一下:醒来、蹦两下、冒几颗心,不跳转也不改数据。
function pat() {
  if (!seat.value) return
  sleeping.value = false
  happy.value = true
  clearTimeout(happyTimer)
  happyTimer = setTimeout(() => {
    happy.value = false
  }, 1500)
  schedule(petIdleDelay())
}

// 翻页、滚动或浮层换位后,桌沿变了就先把位置让出来,过一会儿再找。
function recheck() {
  const spot = seat.value
  if (!spot || !reduced || document.hidden) return
  const now = performance.now()
  if (now - lastCheck < 500) return
  lastCheck = now
  const { lanes, obstacles } = scene()
  if (inDeskPlayback() || !petFits(spot, lanes, obstacles)) {
    const retry = petRetryDelay()
    hide()
    schedule(retry)
  }
}

function restart() {
  if (!reduced) return
  clearTimers()
  if (document.hidden || reduced.matches) return hide()
  schedule(seat.value ? petIdleDelay() : petFirstDelay())
}

watch(
  () => route.fullPath,
  () => {
    // 新页面的正文边界要等渲染完才有,晚一拍再量。
    setTimeout(recheck, 380)
  },
)

onMounted(() => {
  reduced = matchMedia('(prefers-reduced-motion: reduce)')
  reduced.addEventListener('change', restart)
  document.addEventListener('visibilitychange', restart)
  document.addEventListener('fullscreenchange', recheck)
  document.addEventListener('webkitbeginfullscreen', recheck, true)
  window.addEventListener('resize', recheck)
  document.addEventListener('scroll', recheck, { capture: true, passive: true })
  restart()
})

onBeforeUnmount(() => {
  clearTimers()
  cancelAnimationFrame(frame)
  reduced?.removeEventListener('change', restart)
  document.removeEventListener('visibilitychange', restart)
  document.removeEventListener('fullscreenchange', recheck)
  document.removeEventListener('webkitbeginfullscreen', recheck, true)
  window.removeEventListener('resize', recheck)
  document.removeEventListener('scroll', recheck, true)
  reduced = null
})
</script>

<style scoped>
.desk-pet-layer {
  position: fixed;
  inset: 0;
  z-index: var(--z-desk);
  overflow: clip;
  pointer-events: none;
  contain: layout style;
}
.desk-pet {
  --pet-size: 100px;
  --pet-x: 0px;
  --pet-y: 0px;
  --pet-move: 0s;
  --pet-lean: 0deg;
  --pet-blink-delay: 0s;
  position: absolute;
  left: 0;
  top: 0;
  width: var(--pet-size);
  height: var(--pet-size);
  padding: 0;
  border: 0;
  background: none;
  color: inherit;
  cursor: pointer;
  pointer-events: auto;
  touch-action: manipulation;
  -webkit-tap-highlight-color: transparent;
  transform: translate3d(var(--pet-x), var(--pet-y), 0) translate(-50%, -50%);
  transition: transform var(--pet-move) linear;
}
.desk-pet:focus-visible {
  outline: 2px solid var(--leaf-accent);
  outline-offset: -8px;
  border-radius: 50%;
}
.pet-shadow {
  position: absolute;
  left: 50%;
  bottom: 7%;
  width: 58%;
  height: 15%;
  translate: -50% 0;
  border-radius: 50%;
  background: radial-gradient(50% 50% at 50% 50%, rgba(93, 74, 45, 0.26), rgba(93, 74, 45, 0.1) 62%, rgba(93, 74, 45, 0));
  pointer-events: none;
}
.pet-body {
  position: relative;
  display: block;
  width: 100%;
  height: 100%;
  transform: rotate(var(--pet-lean));
  transition: transform 320ms ease;
}
.pet-float {
  display: block;
  width: 100%;
  height: 100%;
  animation: pet-bob 3.6s ease-in-out infinite;
}
.pet-svg {
  display: block;
  width: 100%;
  height: 100%;
  overflow: visible;
}
html.dark .pet-svg {
  filter: brightness(0.9) saturate(0.92);
}
.pet-tail,
.pet-fin,
.pet-eyes,
.pet-bow,
.pet-bubble {
  transform-box: view-box;
}
.pet-tail {
  transform-origin: 152px 128px;
  animation: pet-tail 2.6s ease-in-out infinite;
}
.pet-fin-left {
  transform-origin: 50px 118px;
  animation: pet-fin 3.4s ease-in-out infinite;
}
.pet-fin-right {
  transform-origin: 150px 118px;
  animation: pet-fin 3.4s ease-in-out infinite reverse;
}
.pet-eyes {
  transform-box: fill-box;
  transform-origin: center;
  animation: pet-blink 5.6s infinite;
  animation-delay: var(--pet-blink-delay, 0s);
}
.pet-bow {
  transform-origin: 70px 52px;
  animation: pet-bow-sway 4.8s ease-in-out infinite;
}
.pet-bubble {
  transform-box: fill-box;
  transform-origin: center;
  animation: pet-bubble 4s ease-in-out infinite;
}
.pet-bubble.b2 {
  animation-delay: -1.3s;
}
.pet-bubble.b3 {
  animation-delay: -2.6s;
}
.desk-pet.walking .pet-float {
  animation-duration: 1.1s;
}
.desk-pet.walking .pet-tail {
  animation-duration: 0.9s;
}
.desk-pet.sleeping .pet-float {
  animation-duration: 6s;
}
.desk-pet.sleeping .pet-eyes {
  animation: none;
  transform: scaleY(0.08);
}
.desk-pet.happy .pet-float {
  animation: pet-hop 0.38s ease-out 3;
}
.desk-pet:hover .pet-body,
.desk-pet:focus-visible .pet-body {
  transform: rotate(var(--pet-lean, 0deg)) scale(1.04);
}
.pet-hearts {
  position: absolute;
  inset: 0;
  pointer-events: none;
}
.pet-hearts i {
  position: absolute;
  width: 9px;
  height: 9px;
  border-radius: 50% 50% 50% 0;
  background: #e8836b;
  rotate: -45deg;
  opacity: 0;
}
.pet-hearts i:nth-child(1) {
  left: 16%;
  top: 40%;
}
.pet-hearts i:nth-child(2) {
  left: 66%;
  top: 30%;
}
.pet-hearts i:nth-child(3) {
  left: 42%;
  top: 22%;
}
.desk-pet.happy .pet-hearts i {
  animation: pet-heart 1.2s ease-out;
}
.desk-pet.happy .pet-hearts i:nth-child(2) {
  animation-delay: 0.12s;
}
.desk-pet.happy .pet-hearts i:nth-child(3) {
  animation-delay: 0.24s;
}
.pet-zzz {
  position: absolute;
  right: 6%;
  top: 18%;
  font-size: 15px;
  font-weight: 600;
  color: #6a7bd8;
  opacity: 0;
  pointer-events: none;
}
.desk-pet.sleeping .pet-zzz {
  animation: pet-zzz 3.2s ease-in-out infinite;
}
@keyframes pet-bob {
  0%,
  100% {
    transform: translateY(0);
  }
  50% {
    transform: translateY(-4%);
  }
}
@keyframes pet-tail {
  0%,
  100% {
    transform: rotate(0deg);
  }
  50% {
    transform: rotate(-9deg);
  }
}
@keyframes pet-fin {
  0%,
  100% {
    transform: rotate(0deg);
  }
  50% {
    transform: rotate(8deg);
  }
}
@keyframes pet-blink {
  0%,
  91%,
  100% {
    transform: scaleY(1);
  }
  94% {
    transform: scaleY(0.08);
  }
  97% {
    transform: scaleY(1);
  }
}
@keyframes pet-bow-sway {
  0%,
  100% {
    transform: rotate(0deg);
  }
  50% {
    transform: rotate(6deg);
  }
}
@keyframes pet-bubble {
  0% {
    opacity: 0;
    transform: translateY(4px) scale(0.8);
  }
  30% {
    opacity: 0.95;
  }
  70% {
    opacity: 0.8;
  }
  100% {
    opacity: 0;
    transform: translateY(-10px) scale(1.05);
  }
}
@keyframes pet-hop {
  0%,
  100% {
    transform: translateY(0);
  }
  40% {
    transform: translateY(-14%);
  }
}
@keyframes pet-heart {
  0% {
    opacity: 0;
    translate: 0 0;
    scale: 0.6;
  }
  25% {
    opacity: 0.95;
  }
  100% {
    opacity: 0;
    translate: 0 -26px;
    scale: 1.1;
  }
}
@keyframes pet-zzz {
  0% {
    opacity: 0;
    translate: 0 6px;
  }
  30% {
    opacity: 0.8;
  }
  100% {
    opacity: 0;
    translate: 6px -18px;
  }
}
@media (prefers-reduced-motion: reduce) {
  .desk-pet-layer {
    display: none;
  }
}
</style>
