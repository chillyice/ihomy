import { onBeforeUnmount } from 'vue'
import { useRouter } from 'vue-router'
import { useAppStore } from '@/stores/app'

// 外壳跨 768px 重建时沿用同一次路由的筛选与选中项。仅传入简单值，不保留数据行和临时文件链接。
// 作为弱键的路由对象在真正导航后会更换，历史回访、换账号或家庭都不能复用。
const positions = new WeakMap()

export function useLayoutState(fields, { followQuery = false } = {}) {
  const router = useRouter()
  const app = useAppStore()
  const location = router.currentRoute.value
  const generation = app.generation
  const saved = positions.get(location)
  positions.delete(location)
  const restored = !!saved && saved.generation === generation
  if (restored) {
    for (const [name, field] of Object.entries(fields)) field.value = saved.values[name]
  }
  onBeforeUnmount(() => {
    // 日历选日会原位替换 query。仅在该页面主动选择跟随后，用这次卸载的路由对象交接。
    const current = router.currentRoute.value
    if (generation !== app.generation || (current !== location && !(followQuery && current.path === location.path))) return
    const values = Object.fromEntries(Object.entries(fields).map(([name, field]) => [name, field.value]))
    positions.set(current, { generation, values })
  })
  return restored
}
