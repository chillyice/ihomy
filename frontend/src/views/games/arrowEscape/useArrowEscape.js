import { ref, watch, onMounted, onBeforeUnmount } from 'vue'
import { useI18n } from 'vue-i18n'
import { useUserStore } from '@/stores/user'
import { useUndoHotkey } from '@/composables/useUndoHotkey'
import { isBlockingOverlayOpen } from '@/composables/useHotkeys'
import { ElMessage, ElMessageBox } from '@/utils/overlayFeedback'
import { Flat, Volume, flatScene, cubeScene, colors, limit, star } from '@/utils/games/arrowEscape'
import { intensity, dollCount } from '@/utils/games/arrowEscape/rewards'
import { readLevel, readYarn, completeLevel } from '@/utils/games/arrowEscape/progress'
import { createSounds } from './sounds'

// Vue 只更新模式、关数和按钮状态，棋盘与动画留在当前组件的画布里。
export function useArrowEscape() {
  const { t } = useI18n()
  const tr = (key, values) => t('games.arrowEscape.' + key, values)
  const user = useUserStore()
  const boardEl = ref(null),
    effectsEl = ref(null),
    modeName = ref('flat'),
    level = ref(1),
    remaining = ref(0)
  const zoomed = ref(false),
    canUndo = ref(false),
    finished = ref(false),
    victory = ref(false),
    announcement = ref('')
  const combo = ref(0),
    best = ref(0),
    yarn = ref(0),
    gained = ref(0)
  const fx = createSounds()
  let canvas, ctx, fxCanvas, particles, observer, member
  const reduced = window.matchMedia('(prefers-reduced-motion: reduce)')
  const modes = { flat: Flat, cube: Volume }
  let sessions = {}
  let mode = 'flat',
    state,
    scene,
    hintId = null,
    hover = null,
    focus = null,
    drag = null
  let w,
    h,
    raf = 0,
    win = 0,
    winning = false
  const animations = new Map(),
    pointers = new Map()
  let confetti = [],
    view = { x: 0, y: 0, k: 1 },
    hintUntil = 0
  function message(text) {
    announcement.value = text
  }

  function fresh(name, level) {
    const board = modes[name].create(level)
    return {
      level,
      board,
      alive: new Set(board.pieces.map((p) => p.id)),
      history: [],
      best: 0,
      scene: (name === 'flat' ? flatScene : cubeScene)(board, level),
    }
  }
  const blocker = (id) => modes[mode].blocker(state.board, state.alive, id)
  const center = (id) => {
    const [x, y] = scene.center(id)
    return [view.x + view.k * x, view.y + view.k * y]
  }
  const pick = (x, y) => scene.pick((x - view.x) / view.k, (y - view.y) / view.k, state.alive)
  function resetView() {
    view = { x: 0, y: 0, k: 1 }
    zoomed.value = false
  }
  // 缩放和双指平移同时发生时，让两指中点仍指向原来的格子。
  function transformAt(oldX, oldY, x, y, scale) {
    let k = limit(view.k * scale, 1, mode === 'cube' ? 2.8 : 3.2)
    if (k < 1.008) k = 1
    const m = k / view.k
    view = {
      x: limit(x - (oldX - view.x) * m, w * (1 - k), 0),
      y: limit(y - (oldY - view.y) * m, h * (1 - k), 0),
      k,
    }
    zoomed.value = k > 1

    hover = null
    cursor()
    request()
  }
  function ensureVisible(id) {
    if (view.k === 1) return
    const [x, y] = center(id)
    if (x < w * 0.12 || x > w * 0.88 || y < h * 0.12 || y > h * 0.88) transformAt(x, y, w * 0.5, h * 0.5, 1)
  }

  function update() {
    modeName.value = mode
    level.value = state.level
    best.value = state.best
    remaining.value = state.alive.size
    canUndo.value = !!state.history.length && !winning
    finished.value = winning
    message(tr('board', { mode: tr(mode), n: state.level, count: state.alive.size }))
    cursor()
  }
  function cursor() {
    const draggable = mode === 'cube' || view.k > 1
    canvas.style.cursor = draggable && drag?.moved ? 'grabbing' : hover !== null ? 'pointer' : draggable ? 'grab' : 'default'
  }
  function clear() {
    focus = hintId = hover = drag = null
    combo.value = gained.value = 0
    animations.clear()
    pointers.clear()
    resetView()
    win = 0
    winning = false
    victory.value = false
    confetti = []
    particles.clearRect(0, 0, fxCanvas.width, fxCanvas.height)
  }
  function select(name, reason) {
    if (winning) {
      sessions[mode] = fresh(mode, state.level + 1)
    }
    clear()
    mode = name
    state = sessions[mode] ??= fresh(mode, readLevel(member, mode))
    scene = state.scene
    update()
    fit()
    if (reason === 'switch') fx.play('select')
  }
  function fit() {
    const rect = canvas.getBoundingClientRect()
    if (w && h) {
      view.x *= rect.width / w
      view.y *= rect.height / h
    }
    w = rect.width
    h = rect.height
    if (!w || !h) return
    const ratio = limit(window.devicePixelRatio || 1, 1.8, 3)
    canvas.width = Math.round(w * ratio)
    canvas.height = Math.round(h * ratio)
    ctx.setTransform(canvas.width / w, 0, 0, canvas.height / h, 0, 0)
    fxCanvas.width = Math.round(w)
    fxCanvas.height = Math.round(h)
    scene.resize(w, h)
    render(performance.now())
  }
  function request() {
    if (!raf)
      raf = requestAnimationFrame((now) => {
        raf = 0
        render(now)
      })
  }
  function render(now) {
    const motion = new Map(),
      flashes = new Map()
    const turning = scene.tick?.(now)
    for (const [id, a] of animations) {
      const k = limit((now - a.start) / a.duration)
      if (k >= 1) {
        animations.delete(id)
        continue
      }
      let alpha = 1,
        progress,
        flash = 0
      if (a.kind === 'fly') {
        progress = reduced.matches ? 0 : k * (0.39 + 0.61 * k)
        alpha = reduced.matches ? 1 - k : mode === 'cube' ? 1 - limit((k - 0.42) / 0.51) : 1 - limit((k - 0.84) / 0.16)
      } else {
        const t = k < 0.38 ? k / 0.38 : k < 0.49 ? 1 : 1 - (k - 0.49) / 0.51
        progress = reduced.matches ? 0 : Math.pow(t, 1.55)
        flash = limit((k - 0.26) / 0.095) * limit((0.96 - k) / 0.36)
        flashes.set(a.other, flash)
      }
      motion.set(id, { ...a, progress, flash, alpha })
    }
    ctx.clearRect(0, 0, w, h)
    const pulse = reduced.matches || now >= hintUntil ? 0.5 : (1 + Math.cos(now * 0.0067)) * 0.5
    ctx.save()
    ctx.translate(view.x, view.y)
    ctx.scale(view.k, view.k)
    scene.render(ctx, { motion, flashes, alive: state.alive, hover, focus, hint: hintId, pulse })
    ctx.restore()
    particles.clearRect(0, 0, w, h)
    if (!reduced.matches)
      for (const a of motion.values()) {
        if (a.kind === 'fly' && a.combo > 1) drawBurst(a, limit((now - a.start) / a.duration))
      }
    if (winning && now >= win) {
      if (!victory.value) celebrate()
      if (now > win + (dollCount(yarn.value) > dollCount(yarn.value - gained.value) ? 3000 : 1900)) {
        select(mode, 'next')
        return
      }
      drawConfetti(now - win)
    }
    if (motion.size || turning || winning || (hintId !== null && !reduced.matches && now < hintUntil)) request()
  }
  function drawBurst({ origin: [x, y], combo }, t) {
    const power = intensity(combo)
    const radius = Math.min(w, h) * (0.045 + power * 0.12) * (1 - (1 - t) ** 3)
    const count = 5 + Math.round(power * 15)
    particles.save()
    particles.translate(x, y)
    particles.globalAlpha = (1 - t) ** 1.4
    particles.strokeStyle = combo >= 12 ? '#ff9d00' : '#50cafa'
    particles.lineWidth = 1 + power * 4
    particles.beginPath()
    particles.arc(0, 0, radius * 0.72, 0, Math.PI * 2)
    particles.stroke()
    for (let i = 0; i < count; i++) {
      const angle = (i * Math.PI * 2) / count + t * 0.36
      const r = radius * (i % 2 ? 1 : 0.73)
      star(particles, r * Math.cos(angle), r * Math.sin(angle), (3 + power * 8) * (1 - t), i % 3 ? colors[i % colors.length] : '#ffbd12')
    }
    particles.restore()
  }
  function celebrate() {
    victory.value = true
    fx.play('win')
    if (reduced.matches) return
    confetti = Array.from({ length: 65 + Math.round(intensity(state.best) * 105) }, (_, i) => {
      const side = i % 2 ? 1 : -1
      return {
        x: w * (0.5 + 0.32 * side),
        y: h * 0.59,
        vx: w * (-side * 0.29 + (Math.random() - 0.5) * 1.12),
        vy: -h * (0.75 + Math.random() * 1.34),
        hue: colors[i % colors.length],
        r: 3 + Math.random() * 4,
        rate: Math.random() * 12 + 3,
      }
    })
  }
  function drawConfetti(ms) {
    const t = ms / 1000
    particles.clearRect(0, 0, fxCanvas.width, fxCanvas.height)
    for (const p of confetti) {
      particles.save()
      particles.translate(p.x + t * p.vx, p.y + t * (p.vy + t * h * 1.72))
      particles.rotate(t * p.rate)
      particles.scale(Math.sin(t * p.rate + 1), 1)
      particles.globalAlpha = limit((1.32 - t) * 3)
      if (p.rate < 7) star(particles, 0, 0, p.r * 1.7, '#ffcb13')
      else {
        particles.fillStyle = p.hue
        particles.fillRect(-p.r * 0.62, -p.r, p.r * 1.24, p.r * 2)
      }
      particles.restore()
    }
  }
  function act(id) {
    if (id === null || !state.alive.has(id) || winning) return
    const hit = blocker(id),
      now = performance.now()
    hintId = focus = hover = null
    if (hit) {
      combo.value = 0
      animations.set(id, { kind: 'hit', start: now, duration: reduced.matches ? 350 : 490, other: hit.id, distance: hit.distance })
      fx.play('bump')
      message(tr('blocked'))
      cursor()
      request()
      return
    }
    // 点击时立即更新逻辑棋盘，允许上一段飞出动画未播完就操作下一支。
    for (const [other, a] of animations) if (a.kind === 'hit' && a.other === id) animations.delete(other)
    state.alive.delete(id)
    state.history.push(id)
    const duration = reduced.matches ? 115 : mode === 'cube' ? 420 : Math.min(600, 265 + scene.extent(id) * 10)
    combo.value++
    state.best = Math.max(state.best, combo.value)
    animations.set(id, { kind: 'fly', duration, start: now, combo: combo.value, origin: center(id) })
    fx.play('pop', combo.value)
    if (!state.alive.size) {
      winning = true
      win = now + duration
      const reward = completeLevel(member, mode, state.level, state.board.pieces.length)
      gained.value = reward.gained
      yarn.value = reward.saved ? reward.total : yarn.value + reward.gained
      if (!reward.saved) ElMessage.warning(tr('saveError'))
    }
    update()
    render(now)
  }
  function undo() {
    if (winning || !state.history.length) return
    const id = state.history.pop()
    clear()
    state.alive.add(id)
    fx.play('back')
    update()
    render(performance.now())
    if (mode === 'cube' && pick(...center(id)) !== id) {
      scene.reveal(id, reduced.matches)
      request()
    }
  }

  function switchMode(name) {
    if (mode !== name) select(name, 'switch')
  }
  async function restart() {
    if (winning) return
    if (state.history.length) {
      const current = state
      try {
        await ElMessageBox.confirm(t('games.newGameConfirm'), tr('restart'), { type: 'warning', closeOnClickModal: true })
      } catch {
        return
      }
      if (!canvas || state !== current) return
    }
    sessions[mode] = fresh(mode, state.level)
    select(mode, 'restart')
    fx.play('back')
    message(tr('restored'))
  }
  function hint() {
    if (winning) return
    const options = []
    for (const id of state.alive) {
      if (blocker(id)) continue
      let freed = 0
      const after = new Set(state.alive)
      after.delete(id)
      for (const j of after) if (blocker(j)?.id === id && !modes[mode].blocker(state.board, after, j)) freed++
      const [x, y] = center(id)
      const visible = [
        [0, 0],
        [4, 0],
        [0, 4],
        [-4, 0],
        [0, -4],
      ].every(([dx, dy]) => pick(x + dx, y + dy) === id)
      options.push({ id, visible, score: (visible ? 100 : 0) + 10 * freed + state.board.pieces[id].points.length * 0.12 })
    }
    options.sort((a, b) => b.score - a.score)
    const option = options.find((o) => o.id !== hintId) || options[0]
    if (!option) return
    focus = hover = null
    hintId = option.id
    hintUntil = performance.now() + 3600
    ensureVisible(hintId)
    if (!option.visible) {
      resetView()
      scene.reveal?.(hintId, reduced.matches)
    }
    fx.play('tip')
    message(tr('highlighted'))
    request()
  }
  function local(e) {
    const r = canvas.getBoundingClientRect()
    return [e.clientX - r.left, e.clientY - r.top]
  }
  function over(e) {
    const [x, y] = local(e),
      id = e.pointerType === 'touch' || winning ? null : pick(x, y)
    if (id !== hover) {
      hover = id
      cursor()
      request()
    }
  }
  function wheel(e) {
    if (winning || drag) return
    e.preventDefault()
    const [x, y] = local(e),
      delta = e.deltaY * (e.deltaMode === 1 ? 18 : e.deltaMode === 2 ? h : 1)
    transformAt(x, y, x, y, Math.exp(-limit(delta, -180, 180) * (e.ctrlKey ? 0.009 : 0.0026)))
  }
  function pinch() {
    const [[x, y], [a, b]] = pointers.values()
    return [(x + a) * 0.5, (y + b) * 0.5, Math.max(1, Math.hypot(x - a, y - b))]
  }
  function down(e) {
    const pan = e.button === 2 && view.k > 1
    if (winning || (e.button !== 0 && !pan) || pointers.size >= 2) return
    e.preventDefault()
    fx.init()
    focus = hover = null
    const [x, y] = local(e)
    pointers.set(e.pointerId, [x, y])
    drag = pointers.size === 1 ? { id: e.pointerId, x, y, lastX: x, lastY: y, target: pan ? null : pick(x, y), moved: false, pan } : null
    if (e.pointerType === 'mouse') canvas.focus({ preventScroll: true })
    request()
  }
  function move(e) {
    if (pointers.size === 2 && pointers.has(e.pointerId)) {
      const [oldX, oldY, d0] = pinch()
      pointers.set(e.pointerId, local(e))
      const [x, y, d1] = pinch()
      transformAt(oldX, oldY, x, y, d1 / d0)
      return
    }
    if (!drag) {
      over(e)
      return
    }
    if (e.pointerId !== drag.id) return
    const [x, y] = local(e)
    pointers.set(e.pointerId, [x, y])
    if (!drag.moved && Math.hypot(drag.x - x, drag.y - y) > (e.pointerType === 'touch' ? 9 : 5)) {
      drag.moved = true
      canvas.setPointerCapture(e.pointerId)
      cursor()
    }
    if (!drag.moved) return
    if (mode === 'cube' && !drag.pan) {
      hintId = null
      scene.rotate((x - drag.lastX) / view.k, (y - drag.lastY) / view.k)
    } else if (view.k > 1) {
      transformAt(drag.lastX, drag.lastY, x, y, 1)
    }
    drag.lastX = x
    drag.lastY = y
    request()
  }
  function up(e) {
    pointers.delete(e.pointerId)
    if (e.pointerId !== drag?.id) return
    const point = drag
    drag = null
    const [x, y] = local(e)
    if (!point.moved && Math.hypot(point.x - x, point.y - y) <= (e.pointerType === 'touch' ? 11 : 6)) {
      if (point.target !== null) act(point.target)
      else {
        hintId = null
        request()
      }
    }
    cursor()
  }
  function cancel(e) {
    pointers.delete(e.pointerId)
    if (drag?.id === e.pointerId) {
      drag = null
      cursor()
      request()
    }
  }
  function leave(e) {
    hover = null
    if (!canvas.hasPointerCapture(e.pointerId)) cancel(e)
    cursor()
    request()
  }
  function blur() {
    focus = null
    request()
  }
  function keydown(e) {
    if (winning || e.metaKey || e.altKey || e.ctrlKey || e.isComposing || isBlockingOverlayOpen()) return
    const key = e.key.toLowerCase()
    if (key === 'h') {
      hint()
      return
    }
    if (key === 'z') {
      undo()
      return
    }
    if (key === 'escape') {
      hintId = focus = null
      resetView()
      cursor()
      request()
      return
    }

    if (key === ' ' || key === 'enter') {
      e.preventDefault()
      act(focus ?? hintId)
      return
    }
    const direction = { w: [0, -46], a: [-46, 0], s: [0, 46], d: [46, 0] }[key]
    if (direction && mode === 'cube') {
      hintId = focus = null
      scene.rotate(...direction)
      request()
      return
    }
    if (!key.startsWith('arrow')) return
    e.preventDefault()
    const visible = [...state.alive].filter((id) => pick(...center(id)) === id).sort((a, b) => a - b)
    if (!visible.length) return
    const sign = key === 'arrowright' || key === 'arrowdown' ? 1 : -1
    const i = visible.indexOf(focus)
    focus = visible[i < 0 ? (sign < 0 ? visible.length - 1 : 0) : (i + sign + visible.length) % visible.length]
    ensureVisible(focus)
    hintId = hover = null
    message(tr('selected', { n: focus + 1 }) + ' ' + tr(blocker(focus) ? 'blocked' : 'free'))
    request()
  }

  function home() {
    hintId = null
    scene.home(reduced.matches)
    fx.play('select')
    request()
  }
  function overview() {
    resetView()
    fx.play('select')
    cursor()
    request()
  }
  function resetMember(id) {
    if (!canvas) return
    member = id
    yarn.value = readYarn(id)
    sessions = {}
    winning = false
    select('flat', 'init')
  }
  watch(() => user.userInfo?.id, resetMember)
  useUndoHotkey(undo, { enabled: () => canUndo.value })
  onMounted(() => {
    canvas = boardEl.value
    ctx = canvas.getContext('2d')
    fxCanvas = effectsEl.value
    particles = fxCanvas.getContext('2d')
    resetMember(user.userInfo?.id)
    observer = new ResizeObserver(fit)
    observer.observe(canvas)
    window.addEventListener('resize', fit)
  })
  onBeforeUnmount(() => {
    observer?.disconnect()
    window.removeEventListener('resize', fit)
    cancelAnimationFrame(raf)
    pointers.clear()
    fx.close()
    canvas = null
  })
  return {
    tr,
    boardEl,
    effectsEl,
    mode: modeName,
    combo,
    best,
    yarn,
    gained,
    level,
    remaining,
    announcement,
    zoomed,
    canUndo,
    victory,
    winning: finished,
    switchMode,
    undo,
    restart,
    hint,
    overview,
    home,
    wheel,
    down,
    move,
    up,
    cancel,
    leave,
    blur,
    keydown,
  }
}
