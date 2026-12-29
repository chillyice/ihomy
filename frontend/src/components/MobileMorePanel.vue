<template>
  <Teleport to="body">
    <dialog ref="sheet" class="more-panel" :aria-label="$t('mobile.more')" @cancel.prevent="close" @click.self="close">
      <div class="more-sheet" ref="surface">
        <header @pointerdown="startDown" @pointermove="moveDown" @pointerup="endDown" @pointercancel="resetDown">
          <strong>{{ $t('mobile.more') }}</strong>
          <span aria-hidden="true"></span>
          <button type="button" autofocus @click="close">{{ $t('common.close') }}</button>
        </header>
        <div v-if="mounted" class="more-scroll">
          <MobileMoreGrid />
        </div>
      </div>
    </dialog>
  </Teleport>
</template>

<script setup>
import { ref, watch, onBeforeUnmount } from 'vue'
import { useRoute } from 'vue-router'
import { useAppBack } from '@/composables/useAppBack'
import MobileMoreGrid from './MobileMoreGrid.vue'

const sheet = ref(null)
const surface = ref(null)
const mounted = ref(false)
const route = useRoute()
let height = 0
let down = null
let animation
const reduced = () => window.matchMedia('(prefers-reduced-motion: reduce)').matches
const position = (y) => {
  surface.value.style.transform = 'translate3d(0,' + y + 'px,0)'
  sheet.value.style.setProperty('--shade', String(Math.max(0, 1 - y / height)))
}
function pull(up) {
  if (!mounted.value) {
    mounted.value = true
    sheet.value.classList.add('tracking')
    height = surface.value.offsetHeight
  }
  if (!reduced()) position(Math.max(0, height - up))
}
function settle(expand) {
  const panel = surface.value
  const from = getComputedStyle(panel).transform
  animation?.cancel()
  height = panel.offsetHeight
  position(expand ? 0 : height)
  const finish = () => {
    if (!expand) {
      sheet.value.close()
      sheet.value.classList.remove('tracking')
      mounted.value = false
      down = null
    }
  }
  if (reduced()) return finish()
  animation = panel.animate([{ transform: from }, { transform: panel.style.transform }], {
    duration: expand ? 310 : 200,
    easing: expand ? 'cubic-bezier(.2,.82,.22,1)' : 'cubic-bezier(.3,0,.7,1)',
  })
  animation.onfinish = finish
}
function open() {
  if (sheet.value.open) return
  mounted.value = true
  sheet.value.showModal()
  sheet.value.classList.remove('tracking')
  settle(true)
}
function close() {
  if (!mounted.value) return false
  settle(false)
  return true
}
function startDown(e) {
  if (!e.isPrimary || e.target.closest('button')) return
  e.currentTarget.setPointerCapture(e.pointerId)
  down = { id: e.pointerId, y: e.clientY }
  height = surface.value.offsetHeight
}
function moveDown(e) {
  if (down?.id === e.pointerId && !reduced()) position(Math.max(0, e.clientY - down.y))
}
function endDown(e) {
  if (down?.id !== e.pointerId) return
  const dismiss = e.clientY - down.y >= 64
  down = null
  settle(!dismiss)
}
function resetDown() {
  down = null
  settle(true)
}
useAppBack(close)
watch(() => route.fullPath, close)
onBeforeUnmount(() => animation?.cancel())
defineExpose({ pull, open, close })
</script>
<style scoped>
.more-panel {
  --shade: 0;
  background: transparent;
  border: none;
  color: var(--color-text);
  padding: 0;
  margin: 0;
  inset: 0;
  position: fixed;
  width: 100%;
  max-width: none;
  height: 100dvh;
  max-height: none;
  overflow: hidden;
  overscroll-behavior: contain;
  z-index: var(--z-overlay);
}
.more-panel.tracking {
  display: block;
  pointer-events: none;
}
.more-panel::backdrop {
  background: var(--overlay-scrim);
  opacity: var(--shade, 0);
  transition: opacity 0.2s;
}
:global(html:has(.more-panel[open])) {
  overflow: hidden;
}
.more-sheet {
  position: absolute;
  inset: auto 0 0;
  height: min(88dvh, calc(100dvh - var(--safe-area-inset-top, 0px)));
  background: var(--color-bg, var(--color-card));
  border-radius: 22px 22px 0 0;
  overflow: hidden;
  transform: translate3d(0, 100%, 0);
  display: flex;
  flex-direction: column;
}
header {
  touch-action: none;
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0 12px 0 16px;
  min-height: 44px;
}
header span {
  position: absolute;
  left: 50%;
  transform: translateX(-50%);
  width: 36px;
  height: 4px;
  background: currentColor;
  opacity: 0.25;
  border-radius: 4px;
}
button {
  border: none;
  background: none;
  color: var(--color-brand);
  font: inherit;
  font-size: 14px;
  padding: 10px;
}
.more-scroll {
  overflow-y: auto;
  overscroll-behavior: contain;
  padding-bottom: var(--safe-area-inset-bottom, 0px);
}
.more-scroll :deep(.anim-rise) {
  animation: none;
  opacity: 1;
  transform: none;
}
</style>
