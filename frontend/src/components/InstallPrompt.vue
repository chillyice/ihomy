<!-- PWA 安装引导:Android/Chrome 弹原生安装条;iOS Safari 显示"添加到主屏幕"提示;已安装/已关闭不再出现 -->
<template>
  <aside
    v-if="visible && !paused && $route.name === 'Home'"
    class="install-prompt paper-surface"
    :class="{ 'is-inline': inline }"
    :aria-label="$t('pwa.title')"
  >
    <div class="install-inner">
      <div class="install-text">
        <div class="install-title">{{ $t(mac ? 'pwa.macTitle' : 'pwa.title') }}</div>
        <div class="install-desc">{{ $t(mac ? 'pwa.macHint' : ios ? 'pwa.iosHint' : 'pwa.desc') }}</div>
      </div>
      <el-button v-if="!ios && !mac" type="primary" size="small" round @click="install">{{ $t('pwa.install') }}</el-button>
      <el-button v-else size="small" round @click="dismiss">{{ $t('pwa.gotIt') }}</el-button>
      <button v-if="!ios && !mac" type="button" class="install-close" :aria-label="$t('common.close')" @click="dismiss"></button>
    </div>
  </aside>
</template>

<script setup>
import { ref, onMounted, onUnmounted } from 'vue'
import { isHostedPage } from '@/native/hostSession'
import { isIOS, isMacSafari, isNativeApp } from '@/utils/platform'

defineProps({ inline: Boolean, paused: Boolean })

const DISMISS_KEY = 'ihomy-install-dismissed'
const visible = ref(false)
const ios = isIOS()
const mac = isMacSafari(navigator.userAgent, navigator.maxTouchPoints)
let timer
let deferredPrompt = null

// 已安装(PWA standalone 模式)或用户关闭过 → 不再弹
const alreadyInstalled = () => window.matchMedia('(display-mode: standalone)').matches || window.navigator.standalone === true

const show = () => {
  if (localStorage.getItem(DISMISS_KEY) || alreadyInstalled()) return
  if (ios || mac || deferredPrompt) visible.value = true
}

// 安装按钮:触发浏览器原生安装面板(无事件时按钮不出现,仅提示)
const install = async () => {
  if (deferredPrompt) {
    deferredPrompt.prompt()
    deferredPrompt = null
  }
  visible.value = false
}

const dismiss = () => {
  visible.value = false
  localStorage.setItem(DISMISS_KEY, '1')
}

const onInstallPrompt = (event) => {
  event.preventDefault()
  deferredPrompt = event
  show()
}

onMounted(() => {
  if (isNativeApp() || isHostedPage || alreadyInstalled()) return
  window.addEventListener('beforeinstallprompt', onInstallPrompt)
  if (ios || mac) timer = window.setTimeout(show, 4000)
})
onUnmounted(() => {
  window.removeEventListener('beforeinstallprompt', onInstallPrompt)
  window.clearTimeout(timer)
})
</script>

<style scoped>
.install-prompt {
  position: fixed;
  bottom: 0;
  left: 0;
  right: 0;
  z-index: var(--z-action);
  background: var(--color-card);
  border-top: 1px solid rgba(0, 0, 0, 0.08);
  box-shadow: 0 -4px 16px rgba(0, 0, 0, 0.08);
  padding: 12px 16px calc(12px + env(safe-area-inset-bottom));
}
.install-prompt.is-inline {
  position: static;
  margin: 0 16px 12px;
  padding: 8px 12px;
  border: 1px solid var(--color-border);
  border-radius: 14px;
}
/* 暖居桌面壳用剩余高度分配主区，提示与主区分占行，不覆盖页面。 */
.gc-wrap > .install-prompt.is-inline {
  flex: none;
  margin: 10px 0 0;
}
.mobile-tab-content > .install-prompt.is-inline {
  margin: 12px 16px 0;
}
.app-main > .install-prompt.is-inline {
  margin-bottom: 36px;
}
.install-prompt.is-inline .install-desc {
  white-space: normal;
  overflow-wrap: anywhere;
}
.install-prompt .el-button {
  min-height: 44px;
}
.install-inner {
  max-width: 640px;
  margin: 0 auto;
  display: flex;
  align-items: center;
  gap: 12px;
}
.install-text {
  flex: 1;
  min-width: 0;
}
.install-title {
  font-size: 14px;
  font-weight: 600;
  color: var(--color-text);
}
.install-desc {
  font-size: 12px;
  color: var(--color-text-secondary);
  margin-top: 2px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.install-close {
  width: 44px;
  height: 44px;
  border: 0;
  background: transparent;
  cursor: pointer;
  position: relative;
  flex-shrink: 0;
}
.install-close::before,
.install-close::after {
  content: '';
  position: absolute;
  top: 50%;
  left: 50%;
  width: 14px;
  height: 1.5px;
  background: var(--color-text-secondary);
}
.install-close::before {
  transform: translate(-50%, -50%) rotate(45deg);
}
.install-close::after {
  transform: translate(-50%, -50%) rotate(-45deg);
}
</style>
