/**
 * 复制文本统一入口:navigator.clipboard 在 http(局域网/内嵌壳)下不可用,退回 execCommand。
 * 只负责复制是否成功,提示文案由调用方决定。
 * @param {string} text
 * @returns {Promise<boolean>}
 */
export async function copyText(text) {
  if (!text) return false
  try {
    if (navigator.clipboard && window.isSecureContext) {
      await navigator.clipboard.writeText(text)
      return true
    }
  } catch (e) {
    /* 走 execCommand 兜底 */
  }
  // 内嵌壳 Android WebView / 无焦点页面里 navigator.clipboard.writeText 会以权限拒绝告出,
  // 这里退回临时 textarea + execCommand(iOS 需要 focus + setSelectionRange 才能选中 readonly 元素)
  let ta = null
  try {
    ta = document.createElement('textarea')
    ta.value = text
    ta.setAttribute('readonly', '')
    ta.setAttribute('aria-hidden', 'true')
    ta.tabIndex = -1
    ta.style.position = 'fixed'
    ta.style.top = '0'
    ta.style.left = '0'
    ta.style.width = '1px'
    ta.style.height = '1px'
    ta.style.padding = '0'
    ta.style.border = 'none'
    ta.style.outline = 'none'
    ta.style.boxShadow = 'none'
    ta.style.background = 'transparent'
    ta.style.fontSize = '16px'
    ta.style.opacity = '0'
    document.body.appendChild(ta)
    ta.focus()
    ta.select()
    if (ta.setSelectionRange) ta.setSelectionRange(0, text.length)
    return document.execCommand('copy')
  } catch (e) {
    return false
  } finally {
    if (ta) ta.remove()
  }
}
