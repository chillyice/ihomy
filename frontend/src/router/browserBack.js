import { navigateBack } from '@/utils/appBack'
import { isNativeApp } from '@/utils/platform'
import { isHostedPage } from '@/native/hostSession'

// 同一标签页刷新后沿用入口位置；首页退出时可以一次越过该次访问的站内记录。
const ENTRY = 'ihomyEntryPosition'

export function createBackAwareRouter(makeRouter, win = window) {
  // 宿主已有原生返回栈。插入假的 /home 会让 WebView 误判可后退，退游戏时露出网页首页。
  if (isHostedPage || isNativeApp()) return makeRouter()
  // 同一 Window 上先登记，再创建 Vue Router 的 history，让其 popstate 更新之前仍能读取来源。
  let onPop
  win.addEventListener('popstate', (event) => onPop(event), true)
  const router = makeRouter()
  const history = router.options.history
  const entry = history.state[ENTRY] ?? history.state.position
  const push = history.push
  history.push = (to, data) => push(to, { ...data, [ENTRY]: entry })
  if (history.state[ENTRY] == null) {
    const landing = history.location
    // 深链也有一个站内入口可以接住第一次系统返回。
    history.replace('/home', { [ENTRY]: entry })
    history.push(landing)
  }

  // 更新真实历史指针和 Vue Router 的 history.state/location，不触发第二次路由导航。
  function travel(delta) {
    return new Promise((resolve) => {
      win.addEventListener('popstate', resolve, { once: true })
      history.go(delta, false)
    })
  }

  history.leaveRoot = async () => {
    const root = history.location
    // 相册等临时面板可有重复的 position，抵达真正的入口后再把返回交回浏览器。
    while (history.state.position > entry) await travel(entry - history.state.position)
    history.replace(root)
    win.history.back()
  }

  // Vue Router 在守卫取消时也用 go(n, false) 复原位置，放行这些内部移动。
  const go = history.go
  let silent = false
  history.go = (delta, notify = true) => {
    silent = !notify
    go(delta, notify)
  }

  let resume = null
  let handling = false
  onPop = (event) => {
    if (silent) {
      silent = false
      return
    }
    // 捕获阶段这里仍是离开前的路由状态。Vue Router 和窗口目录可以各自保留原监听器。
    const child = history.state
    const delta = event.state?.position - child.position
    if (resume) {
      event.stopImmediatePropagation()
      if (delta) return win.history.go(-delta)
      const restored = resume
      resume = null
      return restored()
    }
    // 前进以及窗口目录/相册压入的同 URL 面板，照常交给它们自己的监听器。
    if (!(delta < 0) || event.state[ENTRY] !== entry) return
    if ((child.windowDirectory || child.ihomy === 'album-panel') && child.current === event.state.current) return
    event.stopImmediatePropagation()
    const from = history.location
    const atEntry = event.state.position === entry
    resume = async () => {
      if (handling) return
      handling = true
      try {
        await router.isReady()
        await navigateBack(router)
        const parent = history.location
        if (parent === from || history.state.position !== child.position) return
        // 只有页面真正离开后才移动历史指针，子页留在「前进」中。
        // 深链已经用光站内历史时，保留入口供下一次侧滑。返回途中再次 pushState
        // 会被 Chromium 的无交互历史干预机制跳过。
        if (!atEntry) {
          history.replace(from, child)
          await travel(delta)
          if (history.location !== parent || history.state.windowDirectory || history.state.ihomy === 'album-panel')
            history.replace(parent, { windowDirectory: false, ihomy: null })
        }
      } finally {
        handling = false
      }
    }
    win.history.go(-delta)
  }
  return router
}
