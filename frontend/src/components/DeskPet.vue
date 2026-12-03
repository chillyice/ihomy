<!-- 桌宠:一只沿桌沿走动的小老虎(圆润插画风)。装饰层,默认关闭,开关在「窗下桌面」设置卡。 -->
<template>
  <Teleport to="body">
    <div v-if="seat" class="desk-pet-layer" data-desk-layer>
      <button
        type="button"
        class="desk-pet"
        :class="{ walking: moving, sleeping, happy }"
        :data-pose="pose"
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
              <!-- 走:侧身行走,四腿交替 -->
              <g class="pose pose-walk">
                <g class="leg leg-hind-far">
                  <rect x="92" y="140" width="12" height="36" rx="6" fill="#C9762F" />
                  <ellipse cx="98" cy="176" rx="8" ry="5" fill="#E4C49F" />
                </g>
                <g class="leg leg-front-far">
                  <rect x="130" y="140" width="12" height="36" rx="6" fill="#C9762F" />
                  <ellipse cx="136" cy="176" rx="8" ry="5" fill="#E4C49F" />
                </g>
                <g class="tail">
                  <circle cx="66" cy="128" r="10" fill="#E08A3C" />
                  <circle cx="58" cy="114" r="10" fill="#3A2A20" />
                  <circle cx="54" cy="100" r="9.5" fill="#E08A3C" />
                  <circle cx="56" cy="86" r="8.5" fill="#3A2A20" />
                  <circle cx="62" cy="74" r="7.5" fill="#E08A3C" />
                </g>
                <rect x="72" y="104" width="92" height="46" rx="21" fill="#E08A3C" />
                <path d="M84 108 q-3 12 0 22" stroke="#3A2A20" stroke-width="6" stroke-linecap="round" fill="none" />
                <path d="M102 105 q-2 14 0 26" stroke="#3A2A20" stroke-width="6" stroke-linecap="round" fill="none" />
                <path d="M120 108 q-2 12 0 22" stroke="#3A2A20" stroke-width="6" stroke-linecap="round" fill="none" />
                <ellipse cx="110" cy="144" rx="30" ry="8" fill="#FBE9CF" />
                <ellipse cx="152" cy="126" rx="9" ry="16" fill="#FBE9CF" />
                <g class="leg leg-hind-near">
                  <rect x="74" y="142" width="14" height="36" rx="7" fill="#E08A3C" />
                  <ellipse cx="81" cy="178" rx="9" ry="6" fill="#FBE9CF" />
                </g>
                <g class="leg leg-front-near">
                  <rect x="144" y="142" width="14" height="36" rx="7" fill="#E08A3C" />
                  <ellipse cx="151" cy="178" rx="9" ry="6" fill="#FBE9CF" />
                </g>
                <g class="head">
                  <circle cx="136" cy="50" r="14" fill="#E08A3C" />
                  <circle cx="136" cy="50" r="8" fill="#E0A17F" />
                  <circle cx="172" cy="48" r="14" fill="#D07B2E" />
                  <circle cx="172" cy="48" r="8" fill="#D99A79" />
                  <rect x="122" y="42" width="62" height="62" rx="26" fill="#E08A3C" />
                  <path d="M142 52 q-1 8 0 13" stroke="#3A2A20" stroke-width="5" stroke-linecap="round" fill="none" />
                  <path d="M152 50 q-1 9 0 15" stroke="#3A2A20" stroke-width="5" stroke-linecap="round" fill="none" />
                  <path d="M162 52 q-1 8 0 13" stroke="#3A2A20" stroke-width="5" stroke-linecap="round" fill="none" />
                  <path d="M126 74 q6 3 9 1" stroke="#3A2A20" stroke-width="4" stroke-linecap="round" fill="none" />
                  <path d="M125 84 q6 3 9 1" stroke="#3A2A20" stroke-width="4" stroke-linecap="round" fill="none" />
                  <g class="eye">
                    <ellipse cx="158" cy="76" rx="10" ry="11" fill="#FFFDF6" />
                    <circle cx="159" cy="77" r="7" fill="#C98A38" />
                    <circle cx="160" cy="78" r="3.6" fill="#2E2620" />
                    <circle cx="156" cy="72" r="2.4" fill="#FFFDF6" />
                  </g>
                  <ellipse cx="170" cy="94" rx="17" ry="10" fill="#FBE9CF" />
                  <path d="M166 87 q4 -3 8 0 q-1 5 -4 5 q-3 0 -4 -5 Z" fill="#8C4A3A" />
                  <path d="M170 92 v4 M166 97 q4 4 8 0" stroke="#8A5A38" stroke-width="2" stroke-linecap="round" fill="none" />
                  <path d="M184 92 h7 M184 97 h8" stroke="#B08055" stroke-width="1.6" stroke-linecap="round" fill="none" />
                </g>
              </g>

              <!-- 坐:后腿收在身下,尾巴绕到前爪 -->
              <g class="pose pose-sit">
                <g class="tail">
                  <circle cx="72" cy="158" r="9" fill="#E08A3C" />
                  <circle cx="60" cy="165" r="9" fill="#3A2A20" />
                  <circle cx="46" cy="168" r="8.5" fill="#E08A3C" />
                  <circle cx="33" cy="166" r="8" fill="#3A2A20" />
                  <circle cx="24" cy="158" r="7" fill="#E08A3C" />
                </g>
                <ellipse cx="86" cy="146" rx="30" ry="27" fill="#E08A3C" />
                <rect x="94" y="88" width="48" height="88" rx="24" fill="#E08A3C" />
                <path d="M104 100 q-3 15 0 28" stroke="#3A2A20" stroke-width="6" stroke-linecap="round" fill="none" />
                <path d="M115 96 q-3 17 0 32" stroke="#3A2A20" stroke-width="6" stroke-linecap="round" fill="none" />
                <ellipse cx="124" cy="126" rx="11" ry="20" fill="#FBE9CF" />
                <g class="leg-static">
                  <rect x="132" y="140" width="14" height="36" rx="7" fill="#C9762F" />
                  <ellipse cx="139" cy="178" rx="9" ry="6" fill="#E4C49F" />
                </g>
                <g class="leg-static">
                  <rect x="112" y="140" width="14" height="36" rx="7" fill="#E08A3C" />
                  <ellipse cx="119" cy="178" rx="9" ry="6" fill="#FBE9CF" />
                </g>
                <g class="head">
                  <circle cx="114" cy="34" r="14" fill="#E08A3C" />
                  <circle cx="114" cy="34" r="8" fill="#E0A17F" />
                  <circle cx="150" cy="32" r="14" fill="#D07B2E" />
                  <circle cx="150" cy="32" r="8" fill="#D99A79" />
                  <rect x="100" y="26" width="62" height="62" rx="26" fill="#E08A3C" />
                  <path d="M120 36 q-1 8 0 13" stroke="#3A2A20" stroke-width="5" stroke-linecap="round" fill="none" />
                  <path d="M130 34 q-1 9 0 15" stroke="#3A2A20" stroke-width="5" stroke-linecap="round" fill="none" />
                  <path d="M140 36 q-1 8 0 13" stroke="#3A2A20" stroke-width="5" stroke-linecap="round" fill="none" />
                  <path d="M104 58 q6 3 9 1" stroke="#3A2A20" stroke-width="4" stroke-linecap="round" fill="none" />
                  <path d="M103 68 q6 3 9 1" stroke="#3A2A20" stroke-width="4" stroke-linecap="round" fill="none" />
                  <g class="eye">
                    <ellipse cx="136" cy="60" rx="10" ry="11" fill="#FFFDF6" />
                    <circle cx="137" cy="61" r="7" fill="#C98A38" />
                    <circle cx="138" cy="62" r="3.6" fill="#2E2620" />
                    <circle cx="134" cy="56" r="2.4" fill="#FFFDF6" />
                  </g>
                  <ellipse cx="148" cy="78" rx="17" ry="10" fill="#FBE9CF" />
                  <path d="M144 71 q4 -3 8 0 q-1 5 -4 5 q-3 0 -4 -5 Z" fill="#8C4A3A" />
                  <path d="M148 76 v4 M144 81 q4 4 8 0" stroke="#8A5A38" stroke-width="2" stroke-linecap="round" fill="none" />
                  <path d="M162 76 h7 M162 81 h8" stroke="#B08055" stroke-width="1.6" stroke-linecap="round" fill="none" />
                </g>
              </g>

              <!-- 趴:身子贴地,前爪伸出去,尾巴沿地 -->
              <g class="pose pose-lie">
                <g class="tail">
                  <circle cx="56" cy="164" r="9" fill="#E08A3C" />
                  <circle cx="44" cy="168" r="8.5" fill="#3A2A20" />
                  <circle cx="32" cy="166" r="8" fill="#E08A3C" />
                  <circle cx="22" cy="158" r="7" fill="#3A2A20" />
                </g>
                <rect x="58" y="122" width="98" height="54" rx="26" fill="#E08A3C" />
                <path d="M74 126 q-3 14 0 26" stroke="#3A2A20" stroke-width="6" stroke-linecap="round" fill="none" />
                <path d="M92 124 q-2 16 0 30" stroke="#3A2A20" stroke-width="6" stroke-linecap="round" fill="none" />
                <path d="M110 126 q-3 14 0 26" stroke="#3A2A20" stroke-width="6" stroke-linecap="round" fill="none" />
                <ellipse cx="96" cy="166" rx="34" ry="8" fill="#FBE9CF" />
                <g class="leg-static">
                  <rect x="148" y="152" width="26" height="14" rx="7" fill="#C9762F" />
                  <ellipse cx="174" cy="159" rx="8" ry="6" fill="#E4C49F" />
                </g>
                <g class="leg-static">
                  <rect x="138" y="160" width="28" height="15" rx="7.5" fill="#E08A3C" />
                  <ellipse cx="166" cy="168" rx="9" ry="6" fill="#FBE9CF" />
                </g>
                <g class="head">
                  <circle cx="140" cy="98" r="14" fill="#E08A3C" />
                  <circle cx="140" cy="98" r="8" fill="#E0A17F" />
                  <circle cx="174" cy="96" r="14" fill="#D07B2E" />
                  <circle cx="174" cy="96" r="8" fill="#D99A79" />
                  <rect x="126" y="90" width="62" height="62" rx="26" fill="#E08A3C" />
                  <path d="M146 100 q-1 8 0 13" stroke="#3A2A20" stroke-width="5" stroke-linecap="round" fill="none" />
                  <path d="M156 98 q-1 9 0 15" stroke="#3A2A20" stroke-width="5" stroke-linecap="round" fill="none" />
                  <path d="M166 100 q-1 8 0 13" stroke="#3A2A20" stroke-width="5" stroke-linecap="round" fill="none" />
                  <path d="M130 122 q6 3 9 1" stroke="#3A2A20" stroke-width="4" stroke-linecap="round" fill="none" />
                  <path d="M129 132 q6 3 9 1" stroke="#3A2A20" stroke-width="4" stroke-linecap="round" fill="none" />
                  <g class="eye">
                    <ellipse cx="162" cy="124" rx="10" ry="11" fill="#FFFDF6" />
                    <circle cx="163" cy="125" r="7" fill="#C98A38" />
                    <circle cx="164" cy="126" r="3.6" fill="#2E2620" />
                    <circle cx="160" cy="120" r="2.4" fill="#FFFDF6" />
                  </g>
                  <g class="lid">
                    <ellipse cx="162" cy="124" rx="12" ry="13" fill="#E08A3C" />
                    <path d="M154 124 q8 7 16 0" stroke="#3A2A20" stroke-width="2.5" stroke-linecap="round" fill="none" />
                  </g>
                  <ellipse cx="174" cy="142" rx="17" ry="10" fill="#FBE9CF" />
                  <path d="M170 135 q4 -3 8 0 q-1 5 -4 5 q-3 0 -4 -5 Z" fill="#8C4A3A" />
                  <path d="M174 140 v4 M170 145 q4 4 8 0" stroke="#8A5A38" stroke-width="2" stroke-linecap="round" fill="none" />
                  <path d="M188 140 h7 M188 145 h8" stroke="#B08055" stroke-width="1.6" stroke-linecap="round" fill="none" />
                </g>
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
// 三种样子:走、坐、趴。睡觉就是趴着闭眼。
const pose = ref('sit')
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
  pose.value = 'sit'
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
  lean.value = target > spot.y ? 6 : -6
  pose.value = 'walk'
  moving.value = true
  seat.value = { ...spot, y: target }
  walkTimer = setTimeout(() => {
    moving.value = false
    lean.value = 0
    duration.value = 0
    pose.value = 'sit'
    schedule(petIdleDelay())
  }, petWalkDuration(distance))
}

function step() {
  if (!seat.value) return place()
  if (!reduced || reduced.matches || document.hidden || inDeskPlayback()) return hide()
  const roll = Math.random()
  if (roll < 0.46) walk()
  else if (roll < 0.72) {
    pose.value = 'sit'
    schedule(petIdleDelay())
  } else if (roll < 0.88) {
    pose.value = 'lie'
    schedule(petIdleDelay())
  } else {
    pose.value = 'lie'
    sleeping.value = true
    timer = setTimeout(() => {
      sleeping.value = false
      schedule(petIdleDelay())
    }, petSleepMs())
  }
}

// 摸一下:醒来、坐好、蹦两下、冒几颗心,不跳转也不改数据。
function pat() {
  if (!seat.value) return
  sleeping.value = false
  pose.value = 'sit'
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
  transform-origin: 50% 92%;
  animation: pet-breathe 4.4s ease-in-out infinite;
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

/* 三种样子叠在一起,靠 data-pose 交叉淡化切换,避免硬切 */
.pose {
  opacity: 0;
  transition: opacity 220ms ease-out;
}
.desk-pet[data-pose='walk'] .pose-walk,
.desk-pet[data-pose='sit'] .pose-sit,
.desk-pet[data-pose='lie'] .pose-lie {
  opacity: 1;
}

/* 眨眼:每个姿态各有一只眼睛,统一按随机延时眨 */
.eye {
  transform-box: fill-box;
  transform-origin: 50% 55%;
  animation: pet-blink 5.6s infinite;
  animation-delay: var(--pet-blink-delay, 0s);
}
/* 睡觉:趴着的姿态换成闭眼线,眼睛隐掉 */
.pose-lie .lid {
  opacity: 0;
  transition: opacity 240ms ease;
}
.desk-pet.sleeping .pose-lie .eye {
  opacity: 0;
}
.desk-pet.sleeping .pose-lie .lid {
  opacity: 1;
}
.pet-svg .lid {
  transform-box: fill-box;
}

/* 尾巴:每种姿态的根部位置不同,各自指定旋转点 */
.tail {
  transform-box: view-box;
}
.pose-walk .tail {
  transform-origin: 66px 128px;
  animation: pet-tail 3s ease-in-out infinite;
}
.pose-sit .tail {
  transform-origin: 72px 158px;
  animation: pet-tail 3.4s ease-in-out infinite;
}
.pose-lie .tail {
  transform-origin: 56px 164px;
  animation: pet-tail 3.8s ease-in-out infinite;
}

/* 走路时四条腿前后摆,身体轻微颠 */
.leg {
  transform-box: view-box;
}
.leg-hind-far {
  transform-origin: 98px 140px;
}
.leg-front-far {
  transform-origin: 136px 140px;
}
.leg-hind-near {
  transform-origin: 81px 142px;
}
.leg-front-near {
  transform-origin: 151px 142px;
}
.desk-pet[data-pose='walk'] .leg-hind-far,
.desk-pet[data-pose='walk'] .leg-front-near {
  animation: pet-step 0.56s ease-in-out infinite alternate;
}
.desk-pet[data-pose='walk'] .leg-front-far,
.desk-pet[data-pose='walk'] .leg-hind-near {
  animation: pet-step 0.56s ease-in-out infinite alternate-reverse;
}
.desk-pet[data-pose='walk'] .pet-float {
  animation: pet-trot 0.56s ease-in-out infinite alternate;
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
  right: 8%;
  top: 30%;
  font-size: 15px;
  font-weight: 600;
  color: #7c6650;
  opacity: 0;
  pointer-events: none;
}
.desk-pet.sleeping .pet-zzz {
  animation: pet-zzz 3.2s ease-in-out infinite;
}
@keyframes pet-breathe {
  0%,
  100% {
    transform: scale(1, 1);
  }
  50% {
    transform: scale(1.008, 1.018);
  }
}
@keyframes pet-trot {
  0% {
    transform: translateY(0);
  }
  100% {
    transform: translateY(-2.4%);
  }
}
@keyframes pet-step {
  from {
    transform: rotate(-11deg);
  }
  to {
    transform: rotate(11deg);
  }
}
@keyframes pet-tail {
  0%,
  100% {
    transform: rotate(0deg);
  }
  50% {
    transform: rotate(-7deg);
  }
}
@keyframes pet-blink {
  0%,
  91%,
  100% {
    transform: scaleY(1);
  }
  94% {
    transform: scaleY(0.12);
  }
  97% {
    transform: scaleY(1);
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
