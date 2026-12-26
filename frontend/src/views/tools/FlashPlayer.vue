<!-- Flash 播放器(Ruffle):本地加载 .swf(不托管/不分发)或按 src 加载已导入的游戏;支持全屏。 -->
<template>
  <div class="page">
    <!-- 顶栏:返回 + 全屏(工具按钮统一进顶栏,与物品定位一致) -->
    <PageToolbar root-class="game-topbar" :holder-margin="0" always>
      <div class="game-top-actions">
        <el-button v-if="showBack" class="gt-back" size="small" round @click="navigateBack(router)">
          <el-icon><ArrowLeft /></el-icon>
          <span class="gt-label">{{ $t('tools.flash.back') }}</span>
        </el-button>
        <el-button
          v-if="fileName || src"
          class="gt-fullscreen"
          size="small"
          round
          :title="isFullscreen ? $t('tools.flash.exitFullscreen') : $t('tools.flash.fullscreen')"
          :aria-label="isFullscreen ? $t('tools.flash.exitFullscreen') : $t('tools.flash.fullscreen')"
          @click="toggleFullscreen"
        >
          <el-icon><FullScreen /></el-icon>
          <span class="gt-label">{{ isFullscreen ? $t('tools.flash.exitFullscreen') : $t('tools.flash.fullscreen') }}</span>
        </el-button>
      </div>
    </PageToolbar>

    <div class="flash-card card game-surface" @contextmenu.prevent @dblclick.prevent>
      <!-- 本地模式:拖拽/点击选择 .swf -->
      <div
        v-a11y-click
        v-if="!fileName && !src"
        class="drop-zone game-file-paper"
        :class="{ dragging }"
        @click="pick"
        @dragover.prevent="dragging = true"
        @dragleave="dragging = false"
        @drop.prevent="onDrop"
      >
        <div class="drop-icon">🎮</div>
        <div class="drop-title">{{ $t('tools.flash.dropTitle') }}</div>
        <div class="drop-sub">{{ $t('tools.flash.dropSub') }}</div>
      </div>

      <!-- 已加载:播放器 + 操作条 -->
      <template v-else>
        <div class="flash-bar game-file-paper">
          <span class="flash-name">{{ fileName }}</span>
          <el-button v-if="!src" size="small" round @click="pick">{{ $t('tools.flash.reselect') }}</el-button>
          <el-button v-if="!src" size="small" round text type="danger" @click="close">{{ $t('tools.flash.close') }}</el-button>
        </div>
        <div ref="stage" class="flash-stage">
          <div ref="container" class="flash-stage-inner"></div>
        </div>
      </template>

      <div v-if="loading" class="flash-status">{{ $t('tools.flash.loading') }}</div>
      <div v-if="error" class="flash-status error" role="alert">
        <span>{{ error }}</span>
        <el-button size="small" @click="retry">{{ $t('common.retry') }}</el-button>
      </div>

      <input v-if="!src" ref="fileInput" type="file" accept=".swf" class="hidden-input" @change="onPick" />
    </div>
  </div>
</template>

<script setup>
// Flash 播放器:动态加载 /ruffle/ruffle.js(Ruffle 自托管运行时)。
// 无 src 时为本地模式(Blob URL 播放本地 .swf);有 src 时直接按 URL 播放已导入的游戏。支持浏览器原生全屏。
import { ref, onMounted, onBeforeUnmount, nextTick, inject } from 'vue'
import { useRouter } from 'vue-router'
import { navigateBack } from '@/utils/appBack'
import { useI18n } from 'vue-i18n'
import { ElMessage } from '@/utils/overlayFeedback'
import { FullScreen, ArrowLeft } from '@element-plus/icons-vue'
import PageToolbar from '@/components/PageToolbar.vue'
import { loadRuffle, ruffleLoadOptions } from '@/utils/ruffle'
import { isIOS } from '@/utils/platform'
import { SUN_LIGHT_KEY } from '@/utils/useSunLight'

const props = defineProps({
  src: { type: String, default: '' },
  title: { type: String, default: '' },
  showBack: { type: Boolean, default: false },
})

const router = useRouter()
const { t } = useI18n()
const sunLight = inject(SUN_LIGHT_KEY, null)
const container = ref(null)
const stage = ref(null)
const fileInput = ref(null)
const fileName = ref('')
const dragging = ref(false)
const loading = ref(false)
const error = ref('')
const isFullscreen = ref(false)

let player = null
let objectUrl = null
let loadId = 0

const pick = () => fileInput.value?.click()

const removePlayerElement = () => {
  if (player) {
    try {
      player.remove()
    } catch (e) {
      /* 忽略卸载异常 */
    }
    player = null
  }
}

const revokeObjectUrl = () => {
  if (objectUrl) {
    URL.revokeObjectURL(objectUrl)
    objectUrl = null
  }
}

const destroyPlayer = () => {
  loadId++
  loading.value = false
  removePlayerElement()
  revokeObjectUrl()
}

/** iPadOS/Safari 禁止在全屏网页里键入:Flash 文本框获得焦点时 Ruffle 会聚焦它自己的隐藏输入
 *  (#virtual-keyboard),系统随即弹「不允许在全屏显示的网站键入」,手写笔连续点击会反复弹。
 *  全屏期间禁用该输入、退出全屏恢复;键盘事件走 window keydown,硬件键盘不受影响。 */
const syncVirtualKeyboardGuard = () => {
  const kb = player?.shadowRoot?.getElementById('virtual-keyboard')
  if (!kb) return
  kb.disabled = isIOS() && !!document.fullscreenElement
}

/** 只显示最近一次选择。关闭、离开、换文件时，先前异步完成的加载不得复活播放器。 */
const mountAndLoad = async (url) => {
  const request = ++loadId
  loading.value = true
  error.value = ''
  removePlayerElement()
  try {
    const RufflePlayer = await loadRuffle()
    if (request !== loadId) return
    await nextTick()
    if (request !== loadId || !container.value) return
    const p = RufflePlayer.newest().createPlayer()
    p.style.width = '100%'
    p.style.height = '100%'
    player = p
    container.value.appendChild(p)
    syncVirtualKeyboardGuard()
    const api = typeof p.ruffle === 'function' ? p.ruffle() : p
    await api.load(ruffleLoadOptions(url))
  } catch {
    if (request !== loadId) return
    removePlayerElement()
    error.value = t('tools.flash.loadFailed')
  } finally {
    if (request === loadId) loading.value = false
  }
}

const retry = () => {
  const url = props.src || objectUrl
  if (url && !loading.value) mountAndLoad(url)
}

const playFile = async (file) => {
  if (!file) return
  if (!/\.swf$/i.test(file.name)) {
    ElMessage.warning(t('tools.flash.invalidType'))
    return
  }
  fileName.value = file.name
  // 先释放旧 blob,再建新 blob;新 URL 用局部变量传入,避免 mountAndLoad 卸载旧播放器时把它 revoke 掉
  revokeObjectUrl()
  const url = URL.createObjectURL(file)
  objectUrl = url
  await mountAndLoad(url)
}

const loadUrl = (url) => {
  revokeObjectUrl()
  fileName.value = props.title || url.split('/').pop() || ''
  mountAndLoad(url)
}

const onPick = (e) => {
  const f = e.target.files?.[0]
  if (f) playFile(f)
  e.target.value = ''
}
const onDrop = (e) => {
  dragging.value = false
  const f = e.dataTransfer?.files?.[0]
  if (f) playFile(f)
}
const close = () => {
  destroyPlayer()
  fileName.value = ''
  error.value = ''
}

// 全屏:对 .flash-stage 走浏览器原生 Fullscreen API,Ruffle 播放器随容器尺寸自适应
const toggleFullscreen = () => {
  if (!stage.value) return
  if (!document.fullscreenElement) {
    stage.value.requestFullscreen?.()
  } else {
    document.exitFullscreen?.()
  }
}
const onFullscreenChange = () => {
  isFullscreen.value = !!document.fullscreenElement
  syncVirtualKeyboardGuard()
}

onMounted(() => {
  document.addEventListener('fullscreenchange', onFullscreenChange)
  // 播放 Flash/小游戏时关闭全局光影特效(与图片/视频/看书一致),离开时恢复
  sunLight?.suspendEffects()
  if (props.src) loadUrl(props.src)
})
onBeforeUnmount(() => {
  document.removeEventListener('fullscreenchange', onFullscreenChange)
  destroyPlayer()
  sunLight?.restoreEffects()
})
</script>

<style scoped>
.flash-card {
  padding: 24px;
}
.drop-zone {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 8px;
  min-height: 260px;
  border: 2px dashed rgba(0, 0, 0, 0.14);
  border-radius: 14px;
  cursor: pointer;
  transition: all 0.2s ease;
  padding: 32px;
  text-align: center;
}
.drop-zone:hover,
.drop-zone.dragging {
  border-color: var(--color-accent, var(--color-brand));
  background: rgba(var(--color-brand-rgb, 184, 140, 110), 0.06);
}
.drop-icon {
  font-size: 42px;
}
.drop-title {
  font-size: 16px;
  font-weight: 600;
  color: var(--color-text-primary, #333);
}
.drop-sub {
  font-size: 13px;
  color: var(--color-text-secondary, #888);
}
.flash-bar {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 14px;
}
.flash-name {
  flex: 1;
  font-size: 14px;
  font-weight: 600;
  color: var(--color-text-primary, #333);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
/* 沉浸式游戏由 MobileGameChrome 在左上角显示返回和全屏按钮，留出按钮及安全区。 */
html.game-mobile-immersive .flash-card {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;
  box-sizing: border-box;
  padding: 8px 12px 12px;
}
html.game-mobile-immersive .flash-bar {
  flex: none;
  min-height: 38px;
  padding-inline-start: 88px;
  margin-bottom: 8px;
}
html.game-mobile-immersive .flash-stage {
  flex: 1;
  min-height: 0;
  height: auto;
}
.flash-stage {
  position: relative;
  height: 480px;
  border-radius: 12px;
  background: #000;
  overflow: hidden;
}
.flash-stage-inner {
  width: 100%;
  height: 100%;
}
.flash-stage:fullscreen {
  width: 100vw;
  height: 100vh;
  border-radius: 0;
}
.flash-status {
  margin-top: 14px;
  font-size: 13px;
  color: var(--color-text-secondary, #888);
  text-align: center;
}
.flash-status.error {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 12px;
  flex-wrap: wrap;
  color: var(--color-danger);
}
.hidden-input {
  display: none;
}
@media (max-width: 768px) {
  .flash-stage {
    height: 320px;
  }
}
</style>
