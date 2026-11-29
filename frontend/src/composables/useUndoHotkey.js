// 小游戏「撤销」的键盘入口:Ctrl+Z(Windows/Linux)/ ⌘+Z(macOS)。
// 全局热键(useHotkeys.js)刻意不收这类组合:撤销是「当前这一层」的语义,
// 由各游戏页各自绑。输入框里、有弹窗压着时一律放行,不抢浏览器/输入框自己的撤销。
import { onBeforeUnmount, onMounted } from 'vue'
import { isBlockingOverlayOpen, isEditableTarget } from './useHotkeys'

/** 事件是否算撤销键:Ctrl/⌘+Z,不带 Shift(那是重做)与 Alt,输入法组字中不抢 */
export function isUndoHotkey(e) {
  if (!e) return false
  if (e.isComposing || e.keyCode === 229) return false
  if (e.altKey || e.shiftKey) return false
  if (!e.ctrlKey && !e.metaKey) return false
  // code 兜住非英文键盘布局(俄文等按下 Z 键时 key 不是 z)
  return e.key === 'z' || e.key === 'Z' || e.code === 'KeyZ'
}

/** 当前这层能不能接走这次撤销:焦点不在输入控件、也没有弹窗压着 */
export function acceptUndoHotkey(e) {
  if (!isUndoHotkey(e)) return false
  if (isEditableTarget(e.target)) return false
  return !isBlockingOverlayOpen()
}

/**
 * 把 Ctrl/⌘+Z 绑到本页的撤销动作。
 * @param {() => void} handler 撤销动作(没有可撤销的操作时自己静默返回)
 * @param {{ enabled?: () => boolean }} [options] 额外闸门(结算 / 对战 / 房间等)
 */
export function useUndoHotkey(handler, options = {}) {
  const onKeydown = (event) => {
    if (!acceptUndoHotkey(event)) return
    if (options.enabled && !options.enabled()) return
    event.preventDefault()
    handler()
  }
  onMounted(() => document.addEventListener('keydown', onKeydown))
  onBeforeUnmount(() => document.removeEventListener('keydown', onKeydown))
}
