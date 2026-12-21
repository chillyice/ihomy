import { watch } from 'vue'
import { useCallStore } from '@/stores/call'
import { useUserStore } from '@/stores/user'
import { syncCallActivity } from './call'

// 只传显示所需的状态。系统自行计时，锁屏不暴露成员、家庭和通话标识。
export function installCallActivity() {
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
      pending = pending.then(() => syncCallActivity(state ?? { startedAt: 0 })).catch(() => {})
    },
    { immediate: true },
  )
}
