<!-- 照片瀑布(相册内视图):家庭照片随风飘落的沉浸式浏览,悬停暂停看信息,点击进全屏查看器。
     原独立页 /cascade 已并入相册:由相册页「照片瀑布」按钮或 /album?cascade=1 唤起,不再单独占导航入口。 -->
<template>
  <div v-if="visible" class="pc-overlay">
    <div class="pc-head">
      <span class="pc-title paper-surface">{{ $t('cascade.title') }}</span>
      <span v-if="!still" class="desktop-hint pc-hint">{{ $t('cascade.hint') }}</span>
      <span class="pc-close" v-a11y-click :title="$t('common.close')" @click="close">
        <el-icon><Close /></el-icon>
      </span>
    </div>

    <div ref="stage" class="cascade-stage" :class="{ still }">
      <div v-for="c in cards" :key="c.key" class="leaf-wrap" :class="{ fading: c.fading }" :style="still ? undefined : cardStyle(c)">
        <div class="leaf-swing" @animationiteration.self="turnCard(c)">
          <div
            v-a11y-click
            class="leaf-card"
            :class="{ hovered: c.hovered }"
            @mouseenter="pauseCard(c)"
            @mouseleave="resumeCard(c)"
            @touchstart="pauseCard(c)"
            @touchend="resumeCard(c)"
            @touchcancel="resumeCard(c)"
            @click.stop="openViewer(c)"
          >
            <AlbumThumbnail :url="c.photo.url" :alt="c.photo.description || c.photo.title || $t('device.photos')" />
            <div v-if="c.hovered" class="photo-info">
              <div v-if="c.photo.description" class="info-desc">{{ c.photo.description }}</div>
              <div class="info-meta">
                <span v-if="c.photo.sharedFrom">{{
                  $t('audience.sharedFrom', { name: c.photo.sharedFrom.alias || c.photo.sharedFrom.familyName })
                }}</span>
                <span v-if="c.photo.uploaderName">{{ c.photo.uploaderName }}</span>
                <span v-if="c.photo.takenAt">{{ formatDate(c.photo.takenAt) }}</span>
              </div>
            </div>
          </div>
        </div>
      </div>
    </div>

    <div v-if="loading" class="cascade-empty" role="status">{{ $t('common.loading') }}</div>
    <div v-else-if="failed" class="cascade-empty" role="alert">
      <el-empty :description="$t('common.loadFailed')">
        <el-button type="primary" @click="load">{{ $t('common.retry') }}</el-button>
      </el-empty>
    </div>
    <div v-else-if="!photos.length" class="cascade-empty">
      <el-empty :description="$t('cascade.empty')" />
    </div>

    <PhotoViewer v-model:visible="viewerVisible" :photos="photos" :initial-index="viewerIdx" />
  </div>
</template>

<script setup>
import { ref, watch, onBeforeUnmount } from 'vue'
import { Close } from '@element-plus/icons-vue'
import { photoApi } from '@/api'
import { useAppStore } from '@/stores/app'
import PhotoViewer from '@/components/PhotoViewer.vue'
import { usePlaybackLighting } from '@/utils/useSunLight'
import AlbumThumbnail from '@/components/AlbumThumbnail.vue'

const props = defineProps({ visible: { type: Boolean, default: false } })
usePlaybackLighting(() => props.visible)
const emit = defineEmits(['update:visible'])

const stage = ref(null)
const motionPreference = window.matchMedia('(prefers-reduced-motion: reduce)')
const still = ref(motionPreference.matches)
const syncMotion = () => {
  still.value = motionPreference.matches
}
motionPreference.addEventListener('change', syncMotion)
const photos = ref([])
const cards = ref([])
const loading = ref(true)
const appStore = useAppStore()
const failed = ref(false)
let loadId = 0
const viewerVisible = ref(false)
const viewerIdx = ref(0)

let cardSeq = 0
let spawnTimer = null
let fadeTimers = []

const clearTimers = () => {
  loadId++
  if (spawnTimer) {
    clearInterval(spawnTimer)
    spawnTimer = null
  }
  fadeTimers.forEach((t) => clearTimeout(t))
  fadeTimers = []
}

// Leave room for the smaller drift that accompanies the photo's tilt.
const swingDistance = (limit) => limit * (0.4 + Math.random() * 0.4)

const turnCard = (card) => {
  // Alternate iterations meet at one edge. Change only the opposite destination.
  if (card.headingRight) card.leftSwing = swingDistance(card.reach)
  else card.rightSwing = swingDistance(card.reach)
  card.headingRight = !card.headingRight
}

const spawnCard = (index = -1) => {
  if (!photos.value.length) return
  const photo = photos.value[index] || photos.value[Math.floor(Math.random() * photos.value.length)]
  // 首批在不同高度入场。接口返回后即可点开相片，后续卡片仍从屏幕上边缘进入。
  const first = index >= 0
  const start = first ? (photos.value.length === 1 ? 0.53 : 0.36 + index * 0.17) : 0
  const lane = first ? (photos.value.length === 1 ? 0.5 : [0.2, 0.8, 0.45][index]) : Math.random()
  // 窄屏(移动端)缩小卡片尺寸,避免超出视口被 overflow:hidden 裁掉
  const narrow = window.innerWidth < 768
  const maxSize = narrow ? 150 : 220
  const minSize = narrow ? 90 : 130
  const size = minSize + Math.random() * (maxSize - minSize)
  const width = stage.value?.clientWidth || window.innerWidth
  const room = Math.max(0, width - size)
  const reach = Math.min(room * 0.35, narrow ? 65 : 145)
  const card = {
    key: ++cardSeq,
    photo,
    x: reach + lane * Math.max(0, room - 2 * reach),
    start,
    duration: 20 + Math.random() * 12,
    size,
    rot: (Math.random() - 0.5) * 14,
    reach,
    leftSwing: swingDistance(reach),
    rightSwing: swingDistance(reach),
    headingRight: true,
    swing: 3.2 + Math.random() * 1.8,
    phase: -Math.random() * 1.5,
    breeze: reach * (Math.random() < 0.5 ? -0.2 : 0.2),
    flutter: 6 + Math.random() * 4,
    flutterPhase: -Math.random() * 6,
    hovered: false,
    fading: false,
  }
  cards.value.push(card)
  if (cards.value.length > 20) {
    const old = cards.value[0]
    old.fading = true
    const expire = setTimeout(() => {
      fadeTimers = fadeTimers.filter((t) => t !== expire)
      cards.value = cards.value.filter((c) => c !== old)
    }, 1500)
    fadeTimers.push(expire)
  }
}

const pauseCard = (c) => {
  c.hovered = true
}
const resumeCard = (c) => {
  c.hovered = false
}

const cardStyle = (c) => ({
  left: c.x + 'px',
  width: c.size + 'px',
  animationDuration: c.duration + 's',
  animationDelay: -c.duration * c.start + 's',
  '--swing-time': c.swing + 's',
  '--swing-phase': c.phase + 's',
  '--breeze': c.breeze + 'px',
  '--flutter-time': c.flutter + 's',
  '--flutter-phase': c.flutterPhase + 's',
  '--leaf-rot': c.rot + 'deg',
  '--left-swing': -c.leftSwing + 'px',
  '--right-swing': c.rightSwing + 'px',
  animationPlayState: c.hovered ? 'paused' : 'running',
})

const openViewer = (c) => {
  const idx = photos.value.findIndex((p) => p.id === c.photo.id)
  viewerIdx.value = Math.max(0, idx)
  viewerVisible.value = true
}

const formatDate = (d) => {
  if (!d) return ''
  // 纯日期串(10 位)补上 T00:00:00 再解析:new Date('yyyy-MM-dd') 按 UTC 解析,
  // 在东八区会退成前一天,补时间后按本地时区解析才对得上拍摄日期
  const dt = new Date(String(d).length === 10 ? d + 'T00:00:00' : d)
  return `${dt.getFullYear()}-${String(dt.getMonth() + 1).padStart(2, '0')}-${String(dt.getDate()).padStart(2, '0')}`
}

const close = () => emit('update:visible', false)

// 系统关闭动态效果时不能把卡片留在动画起点（屏幕上方）。改用可滚动的完整照片网格。
const arrange = () => {
  const count = photos.value.length
  if (!count) return
  if (still.value) {
    cards.value = photos.value.map((photo) => ({ key: ++cardSeq, photo, hovered: false, fading: false }))
    return
  }
  cards.value = []
  const initial = Math.min(3, count)
  for (let i = 0; i < initial; i++) spawnCard(i)
  for (let i = initial; i < 5; i++) {
    fadeTimers.push(setTimeout(() => spawnCard(), (i - initial + 1) * 1000))
  }
  spawnTimer = setInterval(() => spawnCard(), 3000)
}

watch(still, () => {
  if (!props.visible || loading.value) return
  clearTimers()
  arrange()
})

const load = async () => {
  clearTimers()
  const request = loadId
  loading.value = true
  failed.value = false
  cards.value = []
  photos.value = []
  try {
    const list = (await photoApi.cascade()) || []
    if (request !== loadId || !props.visible) return
    photos.value = list
    arrange()
  } catch {
    if (request === loadId) failed.value = true
  } finally {
    if (request === loadId) loading.value = false
  }
}

watch(
  [() => props.visible, () => appStore.generation],
  ([visible]) => {
    viewerVisible.value = false
    if (visible) load()
    else {
      clearTimers()
      photos.value = []
      cards.value = []
    }
  },
  { immediate: true },
)

onBeforeUnmount(() => {
  clearTimers()
  motionPreference.removeEventListener('change', syncMotion)
})
</script>

<style scoped>
.pc-overlay {
  position: fixed;
  inset: 0;
  z-index: var(--z-immersive);
  overflow: hidden;
  background: var(--color-bg);
}
.pc-head {
  position: absolute;
  top: 0;
  left: 0;
  right: 0;
  z-index: var(--z-content);
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 14px 20px;
  pointer-events: none;
}
.pc-title {
  font-size: 16px;
  font-weight: 600;
  color: var(--color-text);
}
html.warm-paper-page .pc-title {
  flex: none;
  padding: 2px 8px;
  border-radius: 4px;
  background-color: var(--color-card);
}
.pc-hint {
  font-size: 12px;
  color: var(--color-text-secondary);
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.pc-close {
  margin-left: auto;
  pointer-events: auto;
  flex: none;
  width: 32px;
  height: 32px;
  display: flex;
  align-items: center;
  justify-content: center;
  border-radius: 50%;
  cursor: pointer;
  color: var(--color-text-secondary);
  background: var(--color-card);
  border: 1px solid var(--color-border);
  transition:
    color 0.2s,
    transform 0.2s;
}
.pc-close:hover {
  color: var(--color-primary);
  transform: scale(1.08);
}

.cascade-stage {
  position: absolute;
  inset: 0;
  overflow: hidden;
  pointer-events: auto;
}

.leaf-wrap {
  --left-swing: -48px;
  --right-swing: 48px;
  --swing-time: 3s;
  --swing-phase: 0s;
  --breeze: 10px;
  --flutter-time: 8s;
  --flutter-phase: 0s;
  position: absolute;
  top: -200px;
  animation: leaf-fall linear infinite;
  will-change: transform;
}
.leaf-wrap.fading .leaf-swing {
  opacity: 0;
}
.leaf-card {
  border-radius: 8px;
  overflow: hidden;
  box-shadow: 0 4px 16px rgba(0, 0, 0, 0.15);
  cursor: pointer;
  animation: leaf-flutter var(--flutter-time) ease-in-out var(--flutter-phase) infinite;
  animation-play-state: inherit;
  transform-origin: 48% 35%;
  transition:
    scale 0.3s ease,
    box-shadow 0.3s ease;
}
.leaf-card img {
  display: block;
  width: 100%;
  height: auto;
  pointer-events: none;
}
.leaf-card.hovered {
  scale: 1.15;
  box-shadow: 0 12px 40px rgba(0, 0, 0, 0.35);
}

@keyframes leaf-fall {
  from {
    transform: translateY(0);
  }
  to {
    transform: translateY(calc(100vh + 260px));
  }
}
.leaf-swing {
  animation: leaf-swing var(--swing-time) cubic-bezier(0.5, 0, 0.5, 1) var(--swing-phase) infinite alternate;
  animation-play-state: inherit;
  transition: opacity 1.5s ease;
}
@keyframes leaf-swing {
  from {
    transform: translateX(var(--left-swing)) rotate(-6deg);
  }
  to {
    transform: translateX(var(--right-swing)) rotate(6deg);
  }
}
/* The window leaf catches a breeze, folds slightly, then drifts back.
   Give that motion its own rhythm so it carries through each turn. */
@keyframes leaf-flutter {
  0%,
  100% {
    transform: translate(0, 0) rotate(var(--leaf-rot)) scaleX(0.99);
  }
  24% {
    transform: translate(var(--breeze), -7px) rotate(calc(var(--leaf-rot) + 7deg)) scaleX(0.93);
  }
  60% {
    transform: translate(calc(var(--breeze) * 0.3), 5px) rotate(calc(var(--leaf-rot) - 5deg)) scaleX(1);
  }
}

.photo-info {
  position: absolute;
  right: 6px;
  bottom: 6px;
  max-width: 90%;
  background: rgba(0, 0, 0, 0.75);
  color: #fff;
  padding: 4px 8px;
  border-radius: 6px;
  font-size: 11px;
  line-height: 1.4;
}
.info-desc {
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.info-meta {
  display: flex;
  gap: 8px;
  opacity: 0.85;
  flex-wrap: nowrap;
  overflow: hidden;
  white-space: nowrap;
}

.cascade-empty {
  position: absolute;
  top: 50%;
  left: 50%;
  transform: translate(-50%, -50%);
  z-index: var(--z-content);
}

.cascade-stage.still {
  inset: 64px 0 0;
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(min(150px, 100%), 1fr));
  align-content: start;
  gap: 12px;
  padding: 8px 16px max(16px, env(safe-area-inset-bottom));
  overflow-y: auto;
  overscroll-behavior: contain;
}
.still .leaf-wrap {
  position: static;
  will-change: auto;
}
.still .leaf-wrap,
.still .leaf-swing,
.still .leaf-card {
  animation: none;
  scale: 1;
}
.still .leaf-card {
  position: relative;
}

@media (max-width: 768px) {
  .pc-close {
    width: 44px;
    height: 44px;
  }
  .leaf-card {
    border-radius: 6px;
  }
  .photo-info {
    font-size: 10px;
  }
  .pc-hint {
    display: none;
  }
}
</style>
