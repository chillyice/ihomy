import { onBeforeUnmount, onMounted } from 'vue'

// 页内阅读器、游戏或首页子页签可先消费返回。异步退出完成前由统一入口挡住重复操作。
export const APP_BACK_EVENT = 'ihomy:app-back'

export function useAppBack(handleBack) {
  const listener = (event) => {
    if (event.defaultPrevented) return
    const handled = handleBack()
    if (handled) {
      event.preventDefault()
      if (event.detail) event.detail.handled = handled
    }
  }
  onMounted(() => window.addEventListener(APP_BACK_EVENT, listener))
  onBeforeUnmount(() => window.removeEventListener(APP_BACK_EVENT, listener))
}
