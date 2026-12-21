<template>
  <div class="mobile-header">
    <span v-a11y-click class="back-btn" :aria-label="$t('common.back')" @click="navigateBack(router)">
      <el-icon><ArrowLeft /></el-icon>
    </span>
    <!-- 直达首页:详情/编辑页的返回只上一级,想一步回首页走这个键 -->
    <span v-a11y-click class="home-btn" :title="$t('mobile.home')" @click="goHome">
      <el-icon><HomeFilled /></el-icon>
    </span>
    <span class="header-title">{{ title }}</span>
    <span id="mobile-header-actions" class="header-right">
      <slot name="right" />
    </span>
  </div>
</template>

<script setup>
import { ArrowLeft, HomeFilled } from '@element-plus/icons-vue'
import { useRouter } from 'vue-router'
import { navigateBack } from '@/utils/appBack'
defineProps({ title: { type: String, default: '' } })
const router = useRouter()
const goHome = () => router.replace('/home')
</script>

<style scoped>
.mobile-header {
  position: fixed;
  top: 0;
  left: 0;
  right: 0;
  height: calc(48px + var(--safe-area-inset-top, env(safe-area-inset-top, 0px)));
  padding-top: var(--safe-area-inset-top, env(safe-area-inset-top, 0px));
  display: flex;
  align-items: center;
  gap: 4px;
  padding-left: 8px;
  padding-right: 12px;
  background: rgba(255, 255, 255, 0.92);
  backdrop-filter: blur(20px) saturate(1.1);
  -webkit-backdrop-filter: blur(20px) saturate(1.1);
  border-bottom: 1px solid rgba(0, 0, 0, 0.06);
  z-index: var(--z-nav);
}
html.dark .mobile-header {
  background: rgba(var(--color-card-rgb), 0.92);
  border-bottom-color: rgba(255, 255, 255, 0.08);
}
.back-btn,
.home-btn {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 44px;
  height: 44px;
  border-radius: 10px;
  cursor: pointer;
  color: var(--color-text-primary, #333);
  -webkit-tap-highlight-color: transparent;
  font-size: 18px;
  transition:
    background 0.18s ease,
    transform 0.18s var(--ease-spring);
}
.back-btn:active,
.home-btn:active {
  background: rgba(0, 0, 0, 0.06);
  transform: scale(0.9);
}
html.dark .back-btn,
html.dark .home-btn {
  color: #e8dcc8;
}
html.dark .back-btn:active,
html.dark .home-btn:active {
  background: rgba(255, 255, 255, 0.08);
}
.header-title {
  flex: 1;
  font-size: 16px;
  font-weight: 600;
  color: var(--color-text-primary, #333);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
html.dark .header-title {
  color: #e8dcc8;
}
.header-right {
  display: flex;
  align-items: center;
  gap: 8px;
}
</style>
