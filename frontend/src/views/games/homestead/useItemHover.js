import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { normalizeItemCode } from './itemHover'

/** 悬停后稍等一拍再出浮卡,避免扫过图标时闪屏 */
export const HOVER_DELAY = 140

/**
 * 全页物品悬停委托:任何带 data-hs-item 的元素都能触发,
 * 用 guideFor(code) 解析可展示的物品;点击详情的弹层里不重复触发。
 */
export function useItemHover(resolveGuide, options = {}) {
  const delay = options.delay ?? HOVER_DELAY
  const hoverCode = ref('')
  const hoverAnchor = ref(null)
  const hoverGuide = computed(() => (hoverCode.value ? resolveGuide(hoverCode.value) : null))
  let timer = 0
  let activeEl = null
  let pending = null

  function clearTimer() {
    if (timer) {
      clearTimeout(timer)
      timer = 0
    }
  }

  function close() {
    clearTimer()
    pending = null
    activeEl = null
    if (hoverCode.value) hoverCode.value = ''
    if (hoverAnchor.value) hoverAnchor.value = null
  }

  function rectOf(el) {
    const rect = el.getBoundingClientRect()
    return { left: rect.left, top: rect.top, right: rect.right, bottom: rect.bottom, width: rect.width, height: rect.height }
  }

  function locate(target) {
    if (!(target instanceof Element)) return null
    if (target.closest('.hs-guide-overlay')) return null
    if (target.closest('[data-hs-no-item-hover]')) return null
    let el = target.closest('[data-hs-item]')
    while (el) {
      if (el.closest('.hs-guide-overlay')) return null
      const code = normalizeItemCode(el.getAttribute('data-hs-item'))
      if (code && resolveGuide(code)) return { el, code }
      el = el.parentElement ? el.parentElement.closest('[data-hs-item]') : null
    }
    return null
  }

  function reveal(target) {
    if (!target.el.isConnected) return
    pending = null
    activeEl = target.el
    hoverAnchor.value = rectOf(target.el)
    hoverCode.value = target.code
  }

  function schedule(target) {
    if (activeEl === target.el && hoverCode.value === target.code) {
      hoverAnchor.value = rectOf(target.el)
      return
    }
    if (pending && pending.el === target.el && pending.code === target.code) return
    clearTimer()
    if (hoverCode.value === target.code) {
      activeEl = target.el
      hoverAnchor.value = rectOf(target.el)
      pending = null
      return
    }
    if (hoverCode.value) {
      hoverCode.value = ''
      hoverAnchor.value = null
    }
    pending = target
    timer = setTimeout(() => {
      timer = 0
      if (pending === target) reveal(target)
    }, delay)
  }

  function onPointerOver(event) {
    if (event.pointerType === 'touch') {
      close()
      return
    }
    const target = locate(event.target)
    if (!target) {
      close()
      return
    }
    schedule(target)
  }

  function onPointerOut(event) {
    if (event.pointerType === 'touch') return
    const related = event.relatedTarget
    if (pending) {
      if (related instanceof Node && pending.el.contains(related)) return
      clearTimer()
      pending = null
      return
    }
    if (activeEl) {
      if (related instanceof Node && activeEl.contains(related)) return
      close()
    }
  }

  function onKeyDown(event) {
    if (event.key === 'Escape') close()
  }

  onMounted(() => {
    document.addEventListener('pointerover', onPointerOver, true)
    document.addEventListener('pointerout', onPointerOut, true)
    document.addEventListener('pointerdown', close, true)
    document.addEventListener('touchstart', close, { capture: true, passive: true })
    document.addEventListener('keydown', onKeyDown)
    window.addEventListener('scroll', close, true)
    window.addEventListener('resize', close)
    window.addEventListener('blur', close)
  })

  onBeforeUnmount(() => {
    close()
    document.removeEventListener('pointerover', onPointerOver, true)
    document.removeEventListener('pointerout', onPointerOut, true)
    document.removeEventListener('pointerdown', close, true)
    document.removeEventListener('touchstart', close, true)
    document.removeEventListener('keydown', onKeyDown)
    window.removeEventListener('scroll', close, true)
    window.removeEventListener('resize', close)
    window.removeEventListener('blur', close)
  })

  return { hoverCode, hoverGuide, hoverAnchor, close }
}
