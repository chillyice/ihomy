import { watch } from 'vue'
import { useCallStore } from '@/stores/call'
import { useUserStore } from '@/stores/user'

// 只传显示所需的状态。系统自行计时，锁屏不暴露成员、家庭和通话标识。
export function watchCallDisplay(send) {
  const call = useCallStore()
  const user = useUserStore()
  let pending = Promise.resolve()
  return watch(
    () =>
      user.isLoggedIn && call.status === 'active' && call.startedAt > 0
        ? { startedAt: call.startedAt, video: call.isVideo, muted: call.muted }
        : null,
    (state) => {
      // 串行等待原生更新，避免挂断后被先前的静音事件重新创建。冷启动也清理残留。
      pending = pending.then(() => send(state ?? { startedAt: 0 })).catch(() => {})
    },
    { immediate: true },
  )
}

// 只有日常 iOS 通话容器会接收。换页、旧宿主或关闭活动都不影响音视频本身。
export function installHostedCallDisplay(page) {
  const apple = page?.webkit?.messageHandlers?.ihomyHost
  if (page !== page?.top || page?.location?.pathname !== '/chat' || typeof apple?.postMessage !== 'function') return
  const stop = watchCallDisplay((state) => {
    if (page.location.pathname !== '/chat') return
    return apple.postMessage({ action: 'callDisplay', ...state })
  })
  page.addEventListener('pagehide', () => stop(), { once: true })
  return stop
}
