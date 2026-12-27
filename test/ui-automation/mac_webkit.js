// 在系统 WebKit 中检查桌面操作，主进程提供隔离的回环站点和访客存储。
async function checkMacPage(step, mode) {
  const wait = (ms) => new Promise((resolve) => setTimeout(resolve, ms))
  const find = (selector) => document.querySelector(selector)
  const check = (ok, message) => {
    if (!ok) throw new Error(step + ' ' + message)
  }
  async function until(fn, message, attempts = 200) {
    for (let i = 0; i < attempts; i++) {
      if (fn()) return
      await wait(100)
    }
    check(false, typeof message === 'function' ? message() : message)
  }
  function opaque(selector) {
    const el = find(selector)
    if (!el?.getClientRects().length) return false
    for (let node = el; node; node = node.parentElement) {
      const css = getComputedStyle(node)
      if (css.visibility !== 'visible' || Number(css.opacity) < 0.98) return false
    }
    return true
  }
  function clickable(selector) {
    const el = find(selector)
    if (!el) return false
    const box = el.getBoundingClientRect()
    if (!box.width || !box.height) return false
    const hit = document.elementFromPoint(box.x + box.width / 2, box.y + box.height / 2)
    return hit && el.contains(hit)
  }
  // 用系统 WebKit 区分文档加载和真实图形输出，不写入画布像素或创建账号。
  if (step === 'graphics') {
    check(location.pathname === '/games/embed/space-cadet', 'wrong local page')
    check(window.AudioContext || window.webkitAudioContext, 'Web Audio unavailable')
    // 桌面 WebKit 首次加载 WASM 与图形进程的耗时分开统计，失败时只报告状态和采样计数。
    let pixels = 'not-sampled'
    const current = () => find('.wg-frame')?.contentDocument
    function diagnostics() {
      const doc = current()
      const host = doc?.defaultView
      const canvas = doc?.getElementById('canvas')
      const module = host?.Module
      const state = host?.qaGraphics
      const sizes = (host?.performance.getEntriesByType('resource') || [])
        .filter((r) => /\.(?:js|data|wasm)$/.test(r.name))
        .map((r) => r.name.split('.').pop() + '=' + r.decodedBodySize)
      const status = doc?.getElementById('status')
      return ['not painted', document.visibilityState, !!find('.wg-cover'), !!find('.wg-retry'),
        canvas?.width, canvas?.height, canvas?.offsetWidth, status?.hidden, !!module?.calledRun,
        module?.SDL2?.audioContext?.state, pixels, state?.error || 'no-error', state?.count,
        ...(state?.contexts || []), ...sizes].join('/')
    }
    await until(() => {
      const frame = find('.wg-frame')
      const doc = current()
      if (find('.wg-cover') || !clickable('.wg-frame') || !frame?.offsetHeight ||
          !doc?.defaultView || doc.location.pathname !== '/mini-games/space-cadet/index.html') return false
      const canvas = doc?.getElementById('canvas')
      if (!canvas?.hasAttribute('width') || !canvas.hasAttribute('height') || canvas.offsetWidth <= 40 ||
          !doc.getElementById('status')?.hidden || doc.defaultView?.Module?.calledRun !== true) return false
      const sample = doc.createElement('canvas')
      sample.width = 16
      sample.height = 12
      const ctx = sample.getContext('2d')
      if (!ctx) return false
      ctx.drawImage(canvas, 0, 0, 16, 12)
      const rgba = ctx.getImageData(0, 0, 16, 12).data
      let bright = 0, dark = 0
      for (let i = 0; i < rgba.length; i += 4) {
          const value = Math.max(rgba[i], rgba[i + 1], rgba[i + 2])
          if (value >= 70) bright++
          if (value <= 45) dark++
      }
      pixels = bright + ':' + dark
      return bright >= 4 && dark >= 4
    }, diagnostics, 600)
    return step
  }
  const link = '.login-links a[href="/app"]'
  const toggle = 'details.app-android > summary'
  if (step === 'login') {
    await until(() => clickable(link), 'missing install link')
    check(find(link).innerText.trim() === '获取 App', 'wrong platform')
    check(clickable('.login-card input[type="password"]'), 'password field covered')
  } else if (step === 'app') {
    find(link).click()
    await until(() => clickable(toggle) && clickable('.app-apple button'), 'missing controls')
    const intro = find('.app-apple[data-platform="mac"]')
    check(intro && intro.innerText.includes('添加到程序坞'), 'missing Dock instructions')
    check(!find('.app-android').open, 'unexpected Android installer')
    find(toggle).click()
    await until(() => find('.app-meta')?.getClientRects().length, 'Android metadata not visible')
    find(toggle).click()
    await until(() => !find('.app-android').open && !clickable('.app-meta'), 'disclosure not closed')
  } else if (step === 'commands') {
    const key = (key, metaKey) => document.dispatchEvent(new KeyboardEvent('keydown', { key, metaKey, bubbles: true, cancelable: true }))
    key('k', true)
    await until(() => clickable('.cmd-input') && document.activeElement === find('.cmd-input'), 'command focus')
    key('Escape', false)
    await until(() => !find('.cmd-scrim'), 'Escape failed')
    check(clickable(toggle), 'dismissed panel captures clicks')
  } else if (step === 'games-huarong') {
    await until(() => location.pathname === '/games/huarong' && boardReady(), 'puzzle not ready')
    const steps = () => find('.hr-stats dd')?.innerText.trim()
    find('.hr-piece.free').click()
    await until(() => clickable('.hr-target'), 'no reachable destination')
    find('.hr-target').click()
    await until(() => steps() === '1', 'piece did not move')
    find('.hr-actions button').click()
    await until(() => steps() === '0' && boardReady(), 'piece did not return')
  } else if (step === 'games-2048') {
    await until(() => location.pathname === '/games/2048' && boardReady(), 'tiles not ready')
    const score = () => Number(find('.bf-chip-score b')?.innerText)
    const key = (key, metaKey) => document.dispatchEvent(new KeyboardEvent('keydown', { key, metaKey, bubbles: true, cancelable: true }))
    check(score() === 1600, 'saved game was not restored')
    key('ArrowLeft', false)
    await until(() => score() === 1604, 'keyboard move failed')
    key('z', true)
    await until(() => score() === 1600 && boardReady(), 'command undo failed')
  } else if (step === 'help') {
    await until(() => find('.help-list')?.getClientRects().length && find('.help-health'), 'missing help')
  } else if (step === 'wallpaper') {
    await until(() => clickable('.wp-login-card input[type="password"]'), 'wallpaper login')
    check(!find('.cmd-panel') && !find('.login-card'), 'standalone page covered')
  } else {
    check(false, 'unknown step')
  }
  await document.fonts.ready
  const target = {
    login: '.login-card',
    app: '.app-apple button',
    commands: toggle,
    help: '.help-list',
    wallpaper: '.wp-login-card',
    'games-huarong': '.hr-grid',
    'games-2048': '.bf-playfield',
  }[step]
  await until(() => opaque(target), 'page body did not appear')
  await wait(600)
  check(opaque(target), 'page body disappeared')
  if (step === 'app') check(clickable(target) && clickable(toggle), 'installation controls covered')
  if (step === 'wallpaper') {
    const status = find('.wp-ambient')
    check(status && !/NaN|undefined|null°/.test(status.innerText), 'invalid weather')
  }
  const root = document.documentElement
  check(root.classList.contains('dark') === (mode === 'dusk'), 'wrong theme')
  check(root.scrollWidth <= root.clientWidth + 2, 'horizontal overflow')
  check(!find('.route-unavailable'), 'route unavailable')
  return step
}
