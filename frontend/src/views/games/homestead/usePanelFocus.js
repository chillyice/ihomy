import { nextTick, ref, watch } from 'vue'

// 地图快捷栏和当前面板共用一个焦点范围。物品详情等上层对话框由各自的弹窗组件管理。
export function usePanelFocus(panelKey) {
  const panelRoot = ref(null)
  let trigger
  watch(panelKey, async (key, previous) => {
    if (key && !previous) trigger = document.activeElement
    await nextTick()
    const root = panelRoot.value
    if (!root || key !== panelKey.value) return
    const focused = document.activeElement
    if (focused !== document.body && !root.contains(focused)) return
    if (key) {
      if (key === 'settings' || (previous === 'settings' && key === 'more')) return
      root.querySelector('[data-panel-close]')?.focus({ preventScroll: true })
    } else if (previous) {
      const target =
        trigger?.isConnected && !trigger.closest('[inert]') && trigger.getClientRects().length ? trigger : root.querySelector('.atlas')
      target?.focus({ preventScroll: true })
      trigger = null
    }
  })
  function cyclePanelFocus(event) {
    if (!panelKey.value || event.defaultPrevented) return
    const root = panelRoot.value
    const candidates = [...root.querySelectorAll('button,a[href],input,select,textarea,summary,[tabindex],[contenteditable=true]')]
    const visible = (el) =>
      el.tabIndex >= 0 &&
      !el.matches(':disabled') &&
      !el.closest('[inert]') &&
      el.getClientRects().length &&
      getComputedStyle(el).visibility !== 'hidden'
    const first = candidates.find(visible)
    const last = candidates.reverse().find(visible)
    if (!first || !last) return
    if (event.target === root || event.target === (event.shiftKey ? first : last)) {
      event.preventDefault()
      const target = event.shiftKey ? last : first
      target.focus()
    }
  }
  return { panelRoot, cyclePanelFocus }
}
