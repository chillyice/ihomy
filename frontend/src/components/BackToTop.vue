<!-- 回到顶部按钮:滚动超过阈值时显示,点击平滑滚回页首 -->
<template>
  <transition name="pop">
    <button
      v-if="visible && (inline || !actionPage)"
      type="button"
      :class="inline ? 'header-top' : 'back-to-top'"
      @click="scrollTop"
      :aria-label="$t('common.backToTop')"
    >
      ↑
    </button>
  </transition>
</template>

<script setup>
import { ref, onMounted, onBeforeUnmount, computed } from 'vue'
import { useRoute } from 'vue-router'

// 表单和标签页底部有常用操作，悬浮按钮不能盖住保存或计时。
const route = useRoute()
const actionPage = computed(() => ['RecipeNew', 'RecipeEdit', 'KitchenMeal', 'Touch', 'TouchOpen'].includes(route.name))

defineProps({ inline: Boolean })
const visible = ref(false)
// 暖居主题主区内部滚动(.gc-main),光尘走 window 滚动
const scroller = () => document.querySelector('.gc-main')
const onScroll = () => {
  const el = scroller()
  if (el && el.scrollHeight > el.clientHeight + 10) visible.value = el.scrollTop > 400
  else visible.value = window.scrollY > 400
}
const scrollTop = () => {
  const el = scroller()
  const target = el && el.scrollHeight > el.clientHeight + 10 ? el : window
  const behavior = window.matchMedia('(prefers-reduced-motion: reduce)').matches ? 'auto' : 'smooth'
  target.scrollTo({ top: 0, behavior })
}

onMounted(() => {
  onScroll()
  window.addEventListener('scroll', onScroll, { capture: true, passive: true })
})
onBeforeUnmount(() => window.removeEventListener('scroll', onScroll, { capture: true }))
</script>

<style scoped>
.header-top {
  display: grid;
  place-items: center;
  width: 44px;
  height: 44px;
  padding: 0;
  border: none;
  border-radius: 10px;
  color: var(--color-text);
  background: transparent;
  cursor: pointer;
  font-size: 20px;
}
.header-top:is(:active, :hover) {
  background: var(--leaf-wash);
}
.back-to-top {
  position: fixed;
  right: 24px;
  bottom: 28px;
  width: 46px;
  height: 46px;
  border: none;
  border-radius: 50%;
  background: var(--color-brand);
  color: var(--color-brand-text);
  font-size: 20px;
  cursor: pointer;
  box-shadow: var(--shadow);
  z-index: var(--z-action);
  transition:
    transform 0.15s,
    background 0.15s;
}
.back-to-top:hover {
  background: var(--color-brand-hover);
  transform: translateY(-2px);
}
.pop-enter-active,
.pop-leave-active {
  transition:
    opacity 0.2s,
    transform 0.2s;
}
.pop-enter-from,
.pop-leave-to {
  opacity: 0;
  transform: translateY(8px);
}
.header-top.pop-enter-from,
.header-top.pop-leave-to {
  transform: none;
}
</style>
