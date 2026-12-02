import { APP_BACK_EVENT } from '@/composables/useAppBack'
import { useUserStore } from '@/stores/user'
import { parentPathOf } from './navParent'
import { isAndroidApp, isNativeApp } from './platform'

/** 把返回交给最上层的弹窗、抽屉或消息框，让它自己的关闭确认生效。 */
function closeTopOverlay() {
  let top = null
  let topZ = -Infinity
  for (const overlay of document.querySelectorAll('.el-overlay')) {
    if (!overlay.getClientRects().length) continue
    const z = Number.parseInt(getComputedStyle(overlay).zIndex, 10) || 0
    if (z >= topZ) {
      top = overlay
      topZ = z
    }
  }
  // 首次开局的必选弹窗把「返回」定义为退出游戏，继续由页面处理并等待路由完成。
  if (!top || top.querySelector('[data-back-to-parent]')) return false
  const close = top.querySelector('.el-dialog__headerbtn, .el-drawer__close-btn, .el-message-box__headerbtn')
  if (close) close.click()
  else (top.firstElementChild || top).dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', code: 'Escape', bubbles: true }))
  return true
}

/** 页面完成存档、退房等收尾后，直接回到功能树的上一级。 */
export async function returnToParent(router) {
  const root = useUserStore().isPureOps ? '/ops' : '/home'
  const parent = parentPathOf(router.currentRoute.value.fullPath, router.getRoutes(), root)
  if (parent) return router.replace(parent)
  if (isAndroidApp()) {
    const { App } = await import('@capacitor/app')
    return App.minimizeApp()
  }
  if (!isNativeApp()) {
    const history = router.options?.history
    if (history?.leaveRoot) return history.leaveRoot()
    window.history.back()
  }
}

let handling = false

/** 系统手势、手机浮动键和页内返回键共用同一条处理链。 */
export async function navigateBack(router) {
  if (closeTopOverlay() || handling) return
  handling = true
  try {
    const state = window.history.state
    if (state?.windowDirectory || (router.currentRoute.value.path === '/album' && state?.ihomy === 'album-panel')) {
      return router.back()
    }
    const event = new CustomEvent(APP_BACK_EVENT, { cancelable: true, detail: {} })
    if (!window.dispatchEvent(event)) return await event.detail.handled
    return await returnToParent(router)
  } finally {
    handling = false
  }
}
