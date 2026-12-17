// 命令式弹层(消息提示 / 确认框 / 通知)的全屏兼容封装。
// 元素级全屏(如 GameShell 整页、模拟器舞台)下浏览器只绘制全屏元素内部,
// Element Plus 默认把弹层挂到 body,全屏时看不见。这里按当前全屏元素自动改挂,
// 非全屏或整文档全屏(documentElement 已包含 body)时保持默认行为。
import { ElMessage as BaseMessage, ElMessageBox as BaseMessageBox, ElNotification as BaseNotification } from 'element-plus'
import { isVNode } from 'vue'

/** 当前应挂载的全屏元素;整文档全屏或非全屏返回 undefined(走默认 body) */
export function overlayAppendTo() {
  if (typeof document === 'undefined') return undefined
  const el = document.fullscreenElement
  return el && el !== document.documentElement ? el : undefined
}

const isOptionsObject = (value) => value !== null && typeof value === 'object' && !isVNode(value) && !Array.isArray(value)

// 调用方显式给了 appendTo(如 target 为 document.body)就尊重,否则按全屏状态补
const withAppendTo = (options) => {
  const base = isOptionsObject(options) ? options : {}
  if (base.appendTo) return base
  const appendTo = overlayAppendTo()
  return appendTo ? { ...base, appendTo } : base
}

const messageOptions = (input) => {
  if (isOptionsObject(input)) return withAppendTo(input)
  const appendTo = overlayAppendTo()
  return appendTo ? { message: input, appendTo } : input
}

const message = (input) => BaseMessage(messageOptions(input))
for (const type of ['primary', 'success', 'info', 'warning', 'error']) {
  message[type] = (input) => BaseMessage[type](messageOptions(input))
}
message.closeAll = (...args) => BaseMessage.closeAll?.(...args)
export const ElMessage = message

const box = (options) => BaseMessageBox(withAppendTo(options))
for (const type of ['confirm', 'alert', 'prompt']) {
  // 两种签名:method(message, options?) 与 method(message, title, options?)
  box[type] = (text, title, options) => {
    if (isOptionsObject(title) && options === undefined) return BaseMessageBox[type](text, withAppendTo(title))
    return BaseMessageBox[type](text, title, withAppendTo(options))
  }
}
box.close = (...args) => BaseMessageBox.close?.(...args)
export const ElMessageBox = box

const notificationOptions = (input) => withAppendTo(isOptionsObject(input) ? input : { message: input })
const notification = (input) => BaseNotification(notificationOptions(input))
for (const type of ['success', 'info', 'warning', 'error']) {
  notification[type] = (input) => BaseNotification[type](notificationOptions(input))
}
notification.closeAll = (...args) => BaseNotification.closeAll?.(...args)
export const ElNotification = notification
