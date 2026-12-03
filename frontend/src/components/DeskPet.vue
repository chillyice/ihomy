<!-- 桌宠:一只沿桌沿走动的狸花猫(方块风)。装饰层,默认关闭,开关在「窗下桌面」设置卡。 -->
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
              <!-- 走:四条腿一前一后 -->
              <g class="pose pose-walk">
                <g class="tail">
                  <rect x="30" y="118" width="16" height="16" fill="#A98D72" />
                  <polygon points="30,118 46,118 56,112 40,112" fill="#C1A688" />
                  <rect x="18" y="104" width="16" height="16" fill="#6E5847" />
                  <polygon points="18,104 34,104 44,98 28,98" fill="#A98D72" />
                  <rect x="16" y="88" width="16" height="16" fill="#A98D72" />
                  <polygon points="16,88 32,88 42,82 26,82" fill="#C1A688" />
                  <rect x="26" y="74" width="14" height="14" fill="#5F4B3B" />
                  <polygon points="26,74 40,74 50,68 36,68" fill="#6E5847" />
                </g>
                <g class="leg leg-hind-far">
                  <rect x="80" y="140" width="12" height="32" fill="#8C7359" />
                  <rect x="80" y="164" width="12" height="8" fill="#DCCDB3" />
                </g>
                <g class="leg leg-front-far">
                  <rect x="118" y="140" width="12" height="32" fill="#8C7359" />
                  <rect x="118" y="164" width="12" height="8" fill="#DCCDB3" />
                </g>
                <polygon points="46,104 146,104 156,98 56,98" fill="#C1A688" />
                <rect x="46" y="104" width="100" height="36" fill="#A98D72" />
                <rect x="58" y="104" width="7" height="24" fill="#5F4B3B" opacity="0.82" />
                <rect x="74" y="104" width="7" height="28" fill="#5F4B3B" opacity="0.82" />
                <rect x="90" y="104" width="7" height="24" fill="#5F4B3B" opacity="0.82" />
                <rect x="106" y="104" width="7" height="26" fill="#5F4B3B" opacity="0.7" />
                <polygon points="64,98 74,98 84,92 74,92" fill="#5F4B3B" opacity="0.42" />
                <polygon points="92,98 102,98 112,92 102,92" fill="#5F4B3B" opacity="0.42" />
                <rect x="60" y="132" width="52" height="8" fill="#F1E6D2" />
                <rect x="126" y="104" width="20" height="36" fill="#F1E6D2" />
                <g class="leg leg-hind-near">
                  <rect x="62" y="140" width="12" height="32" fill="#A98D72" />
                  <rect x="62" y="164" width="12" height="8" fill="#F1E6D2" />
                </g>
                <g class="leg leg-front-near">
                  <rect x="134" y="140" width="12" height="32" fill="#A98D72" />
                  <rect x="134" y="164" width="12" height="8" fill="#F1E6D2" />
                </g>
                <g class="head">
                  <polygon points="126,52 178,52 188,46 136,46" fill="#C1A688" />
                  <polygon points="132,36 148,36 158,30 142,30" fill="#C1A688" />
                  <rect x="132" y="36" width="16" height="16" fill="#A98D72" />
                  <rect x="136" y="40" width="8" height="9" fill="#D9A79B" />
                  <polygon points="160,36 176,36 186,30 170,30" fill="#C1A688" />
                  <rect x="160" y="36" width="16" height="16" fill="#8C7359" />
                  <rect x="164" y="40" width="8" height="9" fill="#D9A79B" />
                  <rect x="126" y="52" width="52" height="56" fill="#A98D72" />
                  <rect x="138" y="52" width="5" height="12" fill="#5F4B3B" opacity="0.62" />
                  <rect x="148" y="52" width="5" height="10" fill="#5F4B3B" opacity="0.62" />
                  <rect x="158" y="52" width="5" height="12" fill="#5F4B3B" opacity="0.62" />
                  <rect x="130" y="92" width="14" height="4" fill="#5F4B3B" opacity="0.45" />
                  <rect x="130" y="100" width="12" height="4" fill="#5F4B3B" opacity="0.45" />
                  <g class="eye">
                    <rect x="148" y="70" width="16" height="16" fill="#FFFDF6" />
                    <rect x="150" y="72" width="12" height="12" fill="#A9BF6B" />
                    <rect x="154" y="75" width="6" height="6" fill="#2E2B2A" />
                    <rect x="151" y="73" width="3" height="3" fill="#FFFDF6" />
                  </g>
                  <rect x="158" y="86" width="20" height="18" fill="#F1E6D2" />
                  <rect x="166" y="88" width="8" height="6" fill="#D98C7E" />
                  <path d="M170 94v4M166 96l-6 2M174 96l6 2" stroke="#7C5C49" stroke-width="1.6" stroke-linecap="round" fill="none" />
                </g>
              </g>

              <!-- 坐:后腿收在身下,尾巴绕到前爪 -->
              <g class="pose pose-sit">
                <g class="tail">
                  <rect x="50" y="148" width="14" height="12" fill="#A98D72" />
                  <rect x="36" y="156" width="14" height="12" fill="#6E5847" />
                  <rect x="26" y="164" width="14" height="8" fill="#A98D72" />
                  <rect x="38" y="168" width="20" height="4" fill="#5F4B3B" />
                  <rect x="56" y="168" width="18" height="4" fill="#A98D72" />
                </g>
                <polygon points="54,122 96,122 106,116 64,116" fill="#C1A688" />
                <rect x="54" y="122" width="42" height="50" fill="#A98D72" />
                <rect x="44" y="164" width="46" height="8" fill="#F1E6D2" />
                <polygon points="78,98 124,98 134,92 88,92" fill="#C1A688" />
                <rect x="78" y="98" width="46" height="60" fill="#A98D72" />
                <rect x="84" y="98" width="6" height="20" fill="#5F4B3B" opacity="0.55" />
                <rect x="94" y="98" width="7" height="28" fill="#5F4B3B" opacity="0.82" />
                <rect x="106" y="104" width="18" height="42" fill="#F1E6D2" />
                <rect class="leg-static" x="128" y="138" width="13" height="34" fill="#8C7359" />
                <rect x="128" y="164" width="13" height="8" fill="#DCCDB3" />
                <rect class="leg-static" x="112" y="140" width="13" height="32" fill="#A98D72" />
                <rect x="112" y="164" width="13" height="8" fill="#F1E6D2" />
                <g class="head">
                  <polygon points="104,44 156,44 166,38 114,38" fill="#C1A688" />
                  <polygon points="110,28 126,28 136,22 120,22" fill="#C1A688" />
                  <rect x="110" y="28" width="16" height="16" fill="#A98D72" />
                  <rect x="114" y="32" width="8" height="9" fill="#D9A79B" />
                  <polygon points="138,28 154,28 164,22 148,22" fill="#C1A688" />
                  <rect x="138" y="28" width="16" height="16" fill="#8C7359" />
                  <rect x="142" y="32" width="8" height="9" fill="#D9A79B" />
                  <rect x="104" y="44" width="52" height="52" fill="#A98D72" />
                  <rect x="116" y="44" width="5" height="12" fill="#5F4B3B" opacity="0.62" />
                  <rect x="126" y="44" width="5" height="10" fill="#5F4B3B" opacity="0.62" />
                  <rect x="136" y="44" width="5" height="12" fill="#5F4B3B" opacity="0.62" />
                  <rect x="108" y="84" width="14" height="4" fill="#5F4B3B" opacity="0.45" />
                  <rect x="108" y="92" width="12" height="4" fill="#5F4B3B" opacity="0.45" />
                  <g class="eye">
                    <rect x="126" y="62" width="16" height="16" fill="#FFFDF6" />
                    <rect x="128" y="64" width="12" height="12" fill="#A9BF6B" />
                    <rect x="132" y="67" width="6" height="6" fill="#2E2B2A" />
                    <rect x="129" y="65" width="3" height="3" fill="#FFFDF6" />
                  </g>
                  <rect x="136" y="78" width="20" height="18" fill="#F1E6D2" />
                  <rect x="144" y="80" width="8" height="6" fill="#D98C7E" />
                  <path d="M148 86v4M144 88l-6 2M152 88l6 2" stroke="#7C5C49" stroke-width="1.6" stroke-linecap="round" fill="none" />
                </g>
              </g>

              <!-- 趴:身子贴地,前爪伸出去,尾巴沿地 -->
              <g class="pose pose-lie">
                <g class="tail">
                  <rect x="44" y="156" width="16" height="10" fill="#A98D72" />
                  <rect x="30" y="162" width="16" height="10" fill="#6E5847" />
                  <rect x="14" y="166" width="16" height="6" fill="#A98D72" />
                  <rect x="28" y="166" width="18" height="6" fill="#5F4B3B" />
                </g>
                <polygon points="50,118 86,118 96,112 60,112" fill="#C1A688" />
                <rect x="50" y="118" width="36" height="54" fill="#A98D72" />
                <polygon points="60,128 150,128 160,122 70,122" fill="#C1A688" />
                <rect x="60" y="128" width="90" height="44" fill="#A98D72" />
                <rect x="70" y="128" width="7" height="30" fill="#5F4B3B" opacity="0.82" />
                <rect x="86" y="128" width="7" height="34" fill="#5F4B3B" opacity="0.82" />
                <rect x="102" y="128" width="7" height="30" fill="#5F4B3B" opacity="0.82" />
                <polygon points="76,122 86,122 96,116 86,116" fill="#5F4B3B" opacity="0.42" />
                <polygon points="102,122 112,122 122,116 112,116" fill="#5F4B3B" opacity="0.42" />
                <rect class="leg-static" x="140" y="144" width="14" height="20" fill="#A98D72" />
                <rect class="leg-static" x="156" y="148" width="12" height="16" fill="#8C7359" />
                <rect x="140" y="160" width="20" height="12" fill="#F1E6D2" />
                <rect x="158" y="162" width="18" height="10" fill="#DCCDB3" />
                <g class="head">
                  <polygon points="132,98 184,98 194,92 142,92" fill="#C1A688" />
                  <polygon points="138,82 154,82 164,76 148,76" fill="#C1A688" />
                  <rect x="138" y="82" width="16" height="16" fill="#A98D72" />
                  <rect x="142" y="86" width="8" height="9" fill="#D9A79B" />
                  <polygon points="166,82 182,82 192,76 176,76" fill="#C1A688" />
                  <rect x="166" y="82" width="16" height="16" fill="#8C7359" />
                  <rect x="170" y="86" width="8" height="9" fill="#D9A79B" />
                  <rect x="132" y="98" width="52" height="58" fill="#A98D72" />
                  <rect x="144" y="98" width="5" height="12" fill="#5F4B3B" opacity="0.62" />
                  <rect x="154" y="98" width="5" height="10" fill="#5F4B3B" opacity="0.62" />
                  <rect x="164" y="98" width="5" height="12" fill="#5F4B3B" opacity="0.62" />
                  <rect x="136" y="140" width="14" height="4" fill="#5F4B3B" opacity="0.45" />
                  <rect x="136" y="148" width="12" height="4" fill="#5F4B3B" opacity="0.45" />
                  <g class="eye">
                    <rect x="154" y="120" width="16" height="16" fill="#FFFDF6" />
                    <rect x="156" y="122" width="12" height="12" fill="#A9BF6B" />
                    <rect x="160" y="125" width="6" height="6" fill="#2E2B2A" />
                    <rect x="157" y="123" width="3" height="3" fill="#FFFDF6" />
                  </g>
                  <g class="lid">
                    <rect x="152" y="118" width="20" height="20" fill="#A98D72" />
                    <path d="M154 130h16" stroke="#5F4B3B" stroke-width="2" stroke-linecap="round" />
                  </g>
                  <rect x="164" y="138" width="20" height="18" fill="#F1E6D2" />
                  <rect x="172" y="140" width="8" height="6" fill="#D98C7E" />
                  <path d="M176 146v4M172 148l-6 2M180 148l6 2" stroke="#7C5C49" stroke-width="1.6" stroke-linecap="round" fill="none" />
                </g>
              </g>

              <!-- 老吴:往后一仰,肚子挺出来,一只爪子搭在肚皮上,一条后腿伸出去 -->
              <g class="pose pose-lao">
                <g class="tail">
                  <rect x="40" y="156" width="14" height="12" fill="#A98D72" />
                  <rect x="26" y="162" width="14" height="8" fill="#6E5847" />
                  <rect x="12" y="166" width="14" height="6" fill="#A98D72" />
                </g>
                <polygon points="42,124 88,124 98,118 52,118" fill="#C1A688" />
                <rect x="42" y="124" width="46" height="48" fill="#A98D72" />
                <polygon points="74,104 126,104 134,98 82,98" fill="#C1A688" />
                <polygon points="84,172 132,172 126,104 74,104" fill="#A98D72" />
                <path d="M76 120 L83 166 L90 166 L83 120 Z" fill="#5F4B3B" opacity="0.72" />
                <path d="M92 116 L99 164 L106 164 L99 116 Z" fill="#5F4B3B" opacity="0.62" />
                <rect x="112" y="128" width="26" height="44" fill="#F1E6D2" />
                <polygon points="106,160 150,160 158,155 114,155" fill="#C1A688" />
                <rect x="106" y="160" width="44" height="12" fill="#A98D72" />
                <rect x="138" y="162" width="16" height="10" fill="#F1E6D2" />
                <rect x="98" y="136" width="24" height="12" fill="#A98D72" />
                <rect x="114" y="136" width="12" height="12" fill="#F1E6D2" />
                <rect class="leg-static" x="120" y="144" width="12" height="28" fill="#A98D72" />
                <rect x="120" y="164" width="12" height="8" fill="#F1E6D2" />
                <g class="head" transform="rotate(-6 126 104)">
                  <polygon points="100,48 152,48 162,42 110,42" fill="#C1A688" />
                  <polygon points="106,32 122,32 132,26 116,26" fill="#C1A688" />
                  <rect x="106" y="32" width="16" height="16" fill="#A98D72" />
                  <rect x="110" y="36" width="8" height="9" fill="#D9A79B" />
                  <polygon points="134,32 150,32 160,26 144,26" fill="#C1A688" />
                  <rect x="134" y="32" width="16" height="16" fill="#8C7359" />
                  <rect x="138" y="36" width="8" height="9" fill="#D9A79B" />
                  <rect x="100" y="48" width="52" height="54" fill="#A98D72" />
                  <rect x="112" y="48" width="5" height="12" fill="#5F4B3B" opacity="0.62" />
                  <rect x="122" y="48" width="5" height="10" fill="#5F4B3B" opacity="0.62" />
                  <rect x="132" y="48" width="5" height="12" fill="#5F4B3B" opacity="0.62" />
                  <rect x="104" y="90" width="14" height="4" fill="#5F4B3B" opacity="0.45" />
                  <rect x="104" y="98" width="12" height="4" fill="#5F4B3B" opacity="0.45" />
                  <g class="eye">
                    <rect x="124" y="68" width="16" height="16" fill="#FFFDF6" />
                    <rect x="126" y="70" width="12" height="12" fill="#A9BF6B" />
                    <rect x="130" y="73" width="6" height="6" fill="#2E2B2A" />
                    <rect x="127" y="71" width="3" height="3" fill="#FFFDF6" />
                    <rect x="124" y="68" width="16" height="6" fill="#A98D72" />
                    <path d="M125 74h14" stroke="#5F4B3B" stroke-width="2" stroke-linecap="round" />
                  </g>
                  <rect x="132" y="84" width="20" height="18" fill="#F1E6D2" />
                  <rect x="140" y="86" width="8" height="6" fill="#D98C7E" />
                  <path d="M144 92v4M140 94l-6 2M148 94l6 2" stroke="#7C5C49" stroke-width="1.6" stroke-linecap="round" fill="none" />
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
// 四种样子:走、坐、趴、老吴。老吴是偶尔才摊一次的彩蛋姿势。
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
  } else if (roll < 0.86) {
    pose.value = 'lie'
    schedule(petIdleDelay())
  } else if (roll < 0.93) {
    pose.value = 'lao'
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

/* 四种样子叠在一起,靠 data-pose 交叉淡化切换,避免硬切 */
.pose {
  opacity: 0;
  transition: opacity 220ms ease-out;
}
.desk-pet[data-pose='walk'] .pose-walk,
.desk-pet[data-pose='sit'] .pose-sit,
.desk-pet[data-pose='lie'] .pose-lie,
.desk-pet[data-pose='lao'] .pose-lao {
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
  transform-origin: 46px 132px;
  animation: pet-tail 3s ease-in-out infinite;
}
.pose-sit .tail {
  transform-origin: 56px 154px;
  animation: pet-tail 3.4s ease-in-out infinite;
}
.pose-lie .tail {
  transform-origin: 56px 161px;
  animation: pet-tail 3.8s ease-in-out infinite;
}
.pose-lao .tail {
  transform-origin: 50px 162px;
  animation: pet-tail 3.2s ease-in-out infinite;
}

/* 走路时四条腿前后摆,身体轻微颠 */
.leg {
  transform-box: view-box;
}
.leg-hind-far {
  transform-origin: 86px 140px;
}
.leg-front-far {
  transform-origin: 124px 140px;
}
.leg-hind-near {
  transform-origin: 68px 140px;
}
.leg-front-near {
  transform-origin: 140px 140px;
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
