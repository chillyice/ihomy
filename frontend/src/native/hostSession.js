// 独立 Compose / SwiftUI 容器使用主框架消息通道。浏览器与 Capacitor 继续使用各自的会话。
const page = typeof window !== 'undefined' && window === window.top ? window : null
const apple = page?.webkit?.messageHandlers?.ihomyHost
const android = page?.ihomyHost
export const isHostedPage = typeof (apple || android)?.postMessage === 'function'

let sequence = 0
const waiting = new Map()
if (android && isHostedPage) {
  android.onmessage = ({ data }) => {
    let reply
    try {
      reply = JSON.parse(data)
    } catch {
      return
    }
    waiting.get(reply?.id)?.(reply)
  }
}

export async function hostSession(action, sentToken = '', _reserved = null, plan = '') {
  if (!isHostedPage) return null
  const request = { id: ++sequence, action, sentToken }
  if (action === 'mealAlerts') request.plan = plan
  let timeout
  try {
    const response = apple
      ? apple.postMessage(request)
      : new Promise((resolve) => {
          waiting.set(request.id, resolve)
          android.postMessage(JSON.stringify(request))
        })
    const reply = await Promise.race([
      response,
      new Promise((_, reject) => {
        timeout = setTimeout(() => reject(new Error('Host session timed out')), 20000)
      }),
    ])
    if (action === 'mealDevice' || action === 'mealAlerts') return reply
    if (action === 'logout') return null
    if (action === 'back') return reply?.handled === true
    if (!reply?.accessToken || !reply.user?.id) throw new Error('Host session unavailable')
    return reply
  } finally {
    clearTimeout(timeout)
    waiting.delete(request.id)
  }
}
