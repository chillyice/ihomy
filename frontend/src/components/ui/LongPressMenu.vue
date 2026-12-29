<!-- 长按上下文菜单:Teleport 到 body、fixed 跟随指针,长按与行尾「更多」共用同一份 items。
     键盘可 Tab/Enter,Esc / 点空白关闭;层级走 main.css 的 --z-toast(高于弹窗遮罩)。 -->
<template>
  <Teleport to="body">
    <Transition name="lpm-fade">
      <div
        v-if="visible"
        ref="menuRef"
        class="long-press-menu paper-surface"
        role="menu"
        :style="{ left: pos.x + 'px', top: pos.y + 'px' }"
        @pointerdown.stop
        @focusout="onFocusOut"
        @keydown="moveListFocus($event, '.lpm-item')"
      >
        <button v-for="it in items" :key="it.key" type="button" class="lpm-item" :class="it.type" role="menuitem" @click="pick(it)">
          {{ it.label }}
        </button>
      </div>
    </Transition>
  </Teleport>
</template>

<script setup>
import { nextTick, onBeforeUnmount, ref, watch } from 'vue'

import { moveListFocus } from '@/utils/listNavigation'

const props = defineProps({
  visible: { type: Boolean, default: false },
  x: { type: Number, default: 0 },
  y: { type: Number, default: 0 },
  items: { type: Array, default: () => [] },
})
const emit = defineEmits(['update:visible', 'select'])

const menuRef = ref(null)
const pos = ref({ x: 0, y: 0 })

let trigger, triggerRect
const close = () => emit('update:visible', false)
const onFocusOut = (event) => {
  if (event.relatedTarget && !menuRef.value?.contains(event.relatedTarget)) close()
}

const pick = (it) => {
  trigger?.focus?.({ preventScroll: true })
  close()
  emit('select', it)
}

const place = () => {
  const el = menuRef.value
  if (!el) return
  const w = el.offsetWidth || 180
  const h = el.offsetHeight || 44
  const maxX = Math.max(8, window.innerWidth - w - 8)
  const maxY = Math.max(8, window.innerHeight - h - 8)
  pos.value = { x: Math.max(8, Math.min(props.x, maxX)), y: Math.max(8, Math.min(props.y, maxY)) }
}

const onKeydown = (e) => {
  if (e.key === 'Escape') {
    e.stopPropagation()
    e.preventDefault()
    close()
    trigger?.focus?.({ preventScroll: true })
  }
}

const onDocPointerDown = (e) => {
  if (menuRef.value && menuRef.value.contains(e.target)) return
  close()
}

const onScroll = (event) => {
  if (menuRef.value?.contains(event.target)) return
  // 键盘聚焦会先移动列表，滚动事件有时在菜单打开后才送达。锚点没动就保留菜单。
  if (triggerRect && trigger?.isConnected) {
    const rect = trigger.getBoundingClientRect()
    if (rect.left === triggerRect.left && rect.top === triggerRect.top) return
    if (menuRef.value?.contains(document.activeElement)) trigger.focus({ preventScroll: true })
  }
  close()
}

const bind = () => {
  document.addEventListener('keydown', onKeydown, true)
  document.addEventListener('pointerdown', onDocPointerDown, true)
  window.addEventListener('scroll', onScroll, true)
  window.addEventListener('resize', close)
}

const unbind = () => {
  document.removeEventListener('keydown', onKeydown, true)
  document.removeEventListener('pointerdown', onDocPointerDown, true)
  window.removeEventListener('scroll', onScroll, true)
  window.removeEventListener('resize', close)
}

watch(
  () => props.visible,
  (v) => {
    unbind()
    if (!v) return
    trigger = document.activeElement
    triggerRect = trigger && trigger !== document.body ? trigger.getBoundingClientRect() : null
    // 先按锚点落位,避免第一帧从 (0,0) 闪到指针处;渲染后再按视口边界夹紧
    pos.value = { x: props.x, y: props.y }
    nextTick(() => {
      if (!props.visible || !menuRef.value) return
      place()
      menuRef.value.querySelector('.lpm-item')?.focus({ preventScroll: true })
      bind()
    })
  },
)

onBeforeUnmount(unbind)
</script>

<style scoped>
.long-press-menu {
  position: fixed;
  z-index: var(--z-toast);
  min-width: 168px;
  max-width: min(260px, calc(100vw - 16px));
  max-height: calc(100dvh - 16px);
  overflow-y: auto;
  overscroll-behavior: contain;
  padding: 6px;
  border-radius: 12px;
  background: var(--color-card);
  border: 1px solid var(--color-border);
  box-shadow: 0 10px 30px rgba(0, 0, 0, 0.18);
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.lpm-item {
  display: block;
  width: 100%;
  padding: 9px 12px;
  flex-shrink: 0;
  min-height: 44px;
  border: none;
  border-radius: 8px;
  background: transparent;
  color: var(--color-text);
  font-size: 0.9375rem;
  text-align: left;
  cursor: pointer;
}
.lpm-item:hover,
.lpm-item:focus-visible {
  background: rgba(var(--color-brand-rgb), 0.12);
}
.lpm-item.danger {
  color: var(--color-danger, #b96058);
}
.lpm-item.danger:hover,
.lpm-item.danger:focus-visible {
  background: rgba(185, 96, 88, 0.12);
}
.lpm-fade-enter-active,
.lpm-fade-leave-active {
  /* 淡入时也保留每行完整的 44px 点击区域，避免快速连点时命中相邻操作。 */
  transition: opacity 0.14s ease;
}
.lpm-fade-enter-from,
.lpm-fade-leave-to {
  opacity: 0;
}
</style>
