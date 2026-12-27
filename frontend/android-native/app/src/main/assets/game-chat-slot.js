// 只量取 GameShell 预留的空位。聊天、未读和语音手势全部留在 Compose。
;(() => {
  const release = 'ihomy-release-game-slot'
  window.dispatchEvent(new Event(release))
  if (window !== window.top || !window.ihomyHost || !document.body || !window.ResizeObserver) return
  const path = location.pathname
  const marker = document.createElement('span')
  marker.setAttribute('aria-hidden', 'true')
  marker.style.cssText = 'flex:none;width:var(--gs-control-h,32px);height:var(--gs-control-h,32px)'
  let frame = 0
  let previous = ''
  let header
  const resize = new ResizeObserver(schedule)
  const mutations = new MutationObserver((changes) => {
    // 落子或分数变化不需要重新测量。只在更换外壳、标题栏变化或弹层进出时检查。
    if (!marker.isConnected || changes.some((change) => change.target === document.body || header?.contains(change.target))) {
      schedule()
    }
  })
  function schedule() {
    if (!frame) frame = requestAnimationFrame(measure)
  }
  function measure() {
    frame = 0
    if (location.pathname !== path) return stop()
    if (!marker.isConnected) {
      const slot = document.querySelector('.gs-head .gs-chat-slot:empty')
      if (!slot) return report({ missing: true })
      slot.append(marker)
      header = slot.closest('.gs-head')
      resize.disconnect()
      for (const item of [marker, header, slot.parentElement]) resize.observe(item)
    }
    const { x, y, width, height } = marker.getBoundingClientRect()
    const hit = document.elementFromPoint(x + width / 2, y + height / 2)
    if (hit !== marker || x < 0 || y < 0 || x + width > innerWidth || y + height > innerHeight) {
      report({ hidden: true })
    } else {
      report({ x, y, width, height, viewport: innerWidth })
    }
  }
  function report(data) {
    const message = JSON.stringify({ action: 'gameChatSlot', path, ...data })
    if (message !== previous) window.ihomyHost.postMessage(message)
    previous = message
  }
  function stop() {
    cancelAnimationFrame(frame)
    resize.disconnect()
    mutations.disconnect()
    marker.remove()
    for (const type of events) window.removeEventListener(type, schedule, true)
    window.removeEventListener(release, stop)
    window.removeEventListener('pagehide', stop)
  }
  const events = ['resize', 'scroll', 'transitionend', 'animationend']
  for (const type of events) window.addEventListener(type, schedule, true)
  window.addEventListener(release, stop)
  window.addEventListener('pagehide', stop)
  mutations.observe(document.body, { childList: true, subtree: true })
  schedule()
})()
