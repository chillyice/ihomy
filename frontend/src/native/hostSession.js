// 独立 Compose / SwiftUI 容器使用主框架消息通道。浏览器与 Capacitor 继续使用各自的会话。
const page = typeof window !== 'undefined' && window === window.top ? window : null
// 标记只表示需要等宿主，不提供身份。即使桥接稍晚才出现，也不能先按游客初始化路由。
const requiresHost = /(?:^|\s)IhomyHost\/1(?:\s|$)/.test(page?.navigator?.userAgent || '')
const appleChannel = () => page?.webkit?.messageHandlers?.ihomyHost
const androidChannel = () => page?.ihomyHost
const hasChannel = () => typeof (appleChannel() || androidChannel())?.postMessage === 'function'
export const isHostedPage = requiresHost || hasChannel()

let sequence = 0
const waiting = new Map()
function receiveReply({ data }) {
  let reply
  try {
    reply = JSON.parse(data)
  } catch {
    return
  }
  waiting.get(reply?.id)?.(reply)
}

export async function allowHostedRoute(to, from) {
  if (['Login', 'ResetPassword', 'Settings'].includes(to.name)) return false
  // 旧版宿主不支持游戏返回时，仍允许回到同一会话中的网页目录。
  if (from.path.startsWith('/games/') && to.path === '/games' && to.query.manage !== '1') {
    return !(await hostSession('back').catch(() => false))
  }
  return true
}

export async function hostSession(action, sentToken = '', office = null, plan = '') {
  if (!isHostedPage) return null
  if (action === 'open' && requiresHost) {
    for (let attempt = 0; !hasChannel() && attempt < 20; attempt++) {
      await new Promise((resolve) => setTimeout(resolve, 50))
    }
  }
  if (!hasChannel()) throw new Error('Host session unavailable')
  const apple = appleChannel()
  const android = androidChannel()
  const request = { id: ++sequence, action, sentToken }
  if (action === 'mealAlerts') request.plan = plan
  if (action.startsWith('touch')) {
    request.code = plan?.code || ''
    request.overwrite = plan?.overwrite === true
    if (action === 'touchCook') request.recipeId = plan?.recipeId
  }
  if (action === 'officeDraft') request.text = office.text
  if (action === 'officeExport') {
    request.ext = office.ext
    request.data = office.data
  }
  let timeout
  try {
    const response = apple
      ? apple.postMessage(request)
      : new Promise((resolve) => {
          android.onmessage = receiveReply
          waiting.set(request.id, resolve)
          android.postMessage(JSON.stringify(request))
        })
    const reply = await Promise.race([
      response,
      new Promise((_, reject) => {
        timeout = setTimeout(() => reject(new Error('Host session timed out')), action.startsWith('touch') ? 70000 : 20000)
      }),
    ])
    if (action === 'mealDevice' || action === 'mealAlerts' || action.startsWith('touch')) return reply
    if (action === 'logout') return null
    if (['back', 'officeDraft', 'officeExport'].includes(action)) return reply?.handled === true
    if (!reply?.accessToken || !reply.user?.id) throw new Error('Host session unavailable')
    return reply
  } finally {
    clearTimeout(timeout)
    waiting.delete(request.id)
  }
}
