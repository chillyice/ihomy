import { createWorld, serialize, STEP, step } from './world.js'
import { createScene } from './scene.js'
import { createSound } from './sound.js'

const bindings = {
  ArrowLeft: 'left',
  KeyA: 'left',
  ArrowRight: 'right',
  KeyD: 'right',
  ArrowUp: 'jump',
  KeyW: 'jump',
  Space: 'jump',
  KeyK: 'jump',
  KeyJ: 'attack',
  KeyX: 'attack',
  Enter: 'attack',
  ShiftLeft: 'dash',
  ShiftRight: 'dash',
  KeyL: 'dash',
  KeyR: 'dash',
  KeyE: 'interact',
  ArrowDown: 'interact',
  KeyS: 'interact',
  KeyM: 'map',
  Escape: 'pause',
  KeyP: 'pause',
}

// Simulation and particles stay outside Vue. Push only changed HUD values to the view.
export function runGame(canvas, storageKey, ui) {
  let saved
  try {
    saved = JSON.parse(localStorage.getItem(storageKey))
  } catch {
    /* Optional storage */
  }
  let world = createWorld(saved)
  const scene = createScene(canvas, window.matchMedia('(prefers-reduced-motion: reduce)').matches)
  const sound = createSound()
  const held = new Map()
  const pressed = new Set()
  let previous = 0,
    time = 0,
    frame,
    acc = 0,
    mode = '',
    noticeTime = 0,
    endDelay = 0
  let snapshot = ''
  let rulesOpen = false
  function refresh() {
    const boss = world.enemies.find((a) => a.kind === 'boss' && a.awake)
    const stamp = [
      world.room,
      world.prompt,
      boss?.hp,
      world.shards,
      world.dash,
      world.wing,
      world.checkpoint,
      world.visited.length,
      world.won,
    ].join(':')
    if (stamp === snapshot) return
    snapshot = stamp
    ui.hud({
      room: world.room,
      hint: world.prompt,
      boss: boss ? boss.hp / boss.maxHp : 0,
      visited: [...world.visited],
      checkpoint: world.checkpoint,
      shards: world.shards,
      wing: world.wing,
      dash: world.dash,
      won: world.won,
    })
  }
  function notice(text) {
    noticeTime = 2.2
    ui.notice(text)
  }
  function save() {
    try {
      localStorage.setItem(storageKey, JSON.stringify(serialize(world)))
    } catch {
      notice('failed')
    }
  }
  function clear() {
    held.clear()
    pressed.clear()
  }
  function setMode(next) {
    clear()
    acc = 0
    mode = next
    sound.pause(!!mode || rulesOpen)
    ui.mode(next)
    previous = 0
    if (!next) canvas.focus({ preventScroll: true })
  }
  function toggle(key) {
    if (world.won || endDelay) return
    if (mode === 'reset') setMode('pause')
    else if (mode === 'wing' || mode === 'dash' || mode === key || (key === 'pause' && mode)) setMode('')
    else setMode(key)
  }
  function restart() {
    snapshot = ''
    world = createWorld()
    endDelay = 0
    scene.event({ type: 'respawn' })
    ui.notice('')
    save()
    refresh()
    setMode('')
  }
  function handle(event) {
    scene.event(event)
    sound.play(event)
    const { type, kind } = event
    if (type === 'pickup') {
      if (kind === 'dash' || kind === 'wing') setMode(kind)
      else notice(kind === 'shard' && world.shards === 6 ? 'all' : kind)
    } else if (type === 'save') notice('saved')
    else if (type === 'respawn') notice('lost')
    else if (type === 'win') endDelay = 1.35
    if (['room', 'save', 'pickup', 'win', 'respawn'].includes(type)) save()
  }
  function tick(now) {
    const elapsed = previous ? Math.min(0.1, (now - previous) / 1000) : 0
    previous = now
    if (!mode && !rulesOpen) {
      acc += elapsed
      time += elapsed
      if (endDelay > 0 && (endDelay -= elapsed) <= 0) setMode('victory')
      if (noticeTime > 0 && (noticeTime -= elapsed) <= 0) ui.notice('')
      while (acc >= STEP && !mode) {
        const keys = {}
        for (const v of held.values()) keys[v] = true
        for (const v of pressed) keys[v] = true
        pressed.clear()
        acc -= STEP
        for (const event of step(world, keys)) handle(event)
      }
      refresh()
      scene.draw(world, time, elapsed)
    }
    frame = requestAnimationFrame(tick)
  }
  function press(id, key) {
    sound.unlock()
    if (key === 'map' || key === 'pause') {
      toggle(key)
      return
    }
    if (mode) return
    held.set(id, key)
    pressed.add(key)
  }
  function keydown(e) {
    if (rulesOpen) return
    if (e.ctrlKey || e.altKey || e.metaKey || e.target?.closest?.('input,textarea,select,[contenteditable=true],.el-overlay')) return
    const key = bindings[e.code]
    if (!key) return
    if ((e.code === 'Enter' || e.code === 'Space') && e.target?.closest?.('button')) return
    if (mode && key !== 'map' && key !== 'pause') {
      if (!e.repeat && ['wing', 'dash', 'pause', 'map'].includes(mode) && (e.code === 'Space' || e.code === 'Enter')) {
        e.preventDefault()
        setMode('')
      }
      return
    }
    e.preventDefault()
    if (e.repeat) return
    press(e.code, key)
  }
  function keyup(e) {
    held.delete(e.code)
  }
  function suspend() {
    clear()
    if (!mode && !world.won) setMode('pause')
  }
  function visibility() {
    if (document.hidden) suspend()
  }
  function redraw() {
    scene.resize()
    scene.draw(world, time, 0)
  }
  const watcher = new ResizeObserver(redraw)
  watcher.observe(canvas)
  window.addEventListener('keydown', keydown)
  window.addEventListener('keyup', keyup)
  window.addEventListener('blur', suspend)
  document.addEventListener('visibilitychange', visibility)
  scene.first.addEventListener('load', redraw)
  refresh()
  if (world.won) setMode('victory')
  frame = requestAnimationFrame(tick)
  return {
    toggle,
    setMode,
    press,
    release: (id) => held.delete(id),
    restart,
    suspendForRules(open) {
      rulesOpen = open
      clear()
      previous = 0
      sound.pause(open || !!mode)
    },
    unlock: sound.unlock,
    mute: sound.mute,
    destroy() {
      cancelAnimationFrame(frame)
      watcher.disconnect()
      sound.destroy()
      scene.first.removeEventListener('load', redraw)
      window.removeEventListener('keydown', keydown)
      window.removeEventListener('keyup', keyup)
      window.removeEventListener('blur', suspend)
      document.removeEventListener('visibilitychange', visibility)
    },
  }
}
