import { ROOMS, SHARDS } from './levels.js'

export { ROOMS }
export const STEP = 1 / 60
const RUN = 340
const JUMP = 858
const GRAVITY = 2020
const DASH = 0.16
const SWING = 0.28
const ALL_ITEMS = ROOMS.flatMap((room) => room.items)

const clamp = (n, min, max) => Math.min(max, Math.max(min, n))
const tick = (n) => Math.max(0, n - STEP)
const towards = (a, b) => (a.x < b.x ? 1 : -1)
const near = (a, b, rx, ry) => Math.abs(a.x - b.x) <= rx && Math.abs(a.y - b.y) <= ry

// Only persist permanent discoveries. Position, health and combat restart at a lamp.
export function serialize({ checkpoint, collected, visited, won }) {
  return { version: 1, checkpoint, collected: [...collected], visited: [...visited], won }
}

function valid(save) {
  return (
    save?.version === 1 &&
    Number.isInteger(save.checkpoint) &&
    ROOMS[save.checkpoint]?.lamp &&
    Array.isArray(save.visited) &&
    save.visited.includes(save.checkpoint) &&
    save.visited.every((n) => Number.isInteger(n) && ROOMS[n]) &&
    Array.isArray(save.collected) &&
    save.collected.every((id) => ALL_ITEMS.some((item) => item.id === id)) &&
    typeof save.won === 'boolean'
  )
}

function syncAbilities(w) {
  w.wing = w.collected.includes('wing')
  w.dash = w.collected.includes('dash')
  w.heart = w.collected.includes('heart')
  w.shards = SHARDS.filter((item) => w.collected.includes(item.id)).length
  w.hero.maxHp = 5 + Number(w.heart) + Number(w.shards === SHARDS.length)
}

export function createWorld(save) {
  const w = {
    ...(valid(save) ? serialize(save) : { checkpoint: 0, collected: [], visited: [], won: false }),
    hero: {},
    keys: {},
    events: [],
    freeze: 0,
  }
  syncAbilities(w)
  respawn(w, !w.visited.length)
  return w
}

function respawn(w, first = false) {
  const lamp = ROOMS[w.checkpoint].lamp
  w.hero = {
    hp: w.hero.maxHp,
    maxHp: w.hero.maxHp,
    hurt: 0,
    invincible: 0,
    stun: 0,
    combo: 0,
    swing: 0,
    struck: new Set(),
    wingTime: 0,
    dashCooldown: 0,
    jumpBuffer: 0,
    dashTime: 0,
  }
  enter(w, w.checkpoint, first ? 300 : lamp.x, lamp.y, 1)
}

function enemy(spec) {
  const { kind, x, y } = spec
  const boss = kind === 'boss'
  const flying = kind === 'moth'
  const hp = boss ? 20 : 2
  return {
    ...spec,
    hp,
    maxHp: hp,
    height: boss ? 150 : flying ? 52 : 48,
    radius: boss ? 52 : 28,
    homeX: x,
    homeY: y,
    grounded: !flying,
    face: -1,
    vx: 0,
    vy: 0,
    hurt: 0,
    move: flying ? 'shot' : 'rush',
    phase: 1,
    turns: 0,
    awake: false,
    action: 'idle',
    duration: 0,
    time: 0,
    age: 0,
  }
}

function enter(w, id, x, y, face) {
  const room = ROOMS[id]
  w.room = id
  if (!w.visited.includes(id)) w.visited.push(id)
  w.enemies = w.won ? [] : room.enemies.map(enemy)
  w.shots = []
  w.items = room.items.filter((item) => !w.collected.includes(item.id))
  w.safe = { x, y }
  Object.assign(w.hero, {
    x,
    y,
    face,
    vx: 0,
    vy: 0,
    grounded: true,
    coyote: 0.1,
    double: false,
    airDash: false,
    swing: 0,
    dashTime: 0,
    wingTime: 0,
    action: 'idle',
    time: 0,
  })
  if (id === 5) {
    w.checkpoint = id
    w.hero.hp = w.hero.maxHp
  }
  w.prompt = nearby(w)?.prompt || ''
}

function emit(w, type, pos, extra) {
  w.events.push({ type, x: pos.x, y: pos.y, ...extra })
}

function nearby(w) {
  const { lamp, doors } = ROOMS[w.room]
  const h = w.hero
  if (!h.grounded) return
  if (lamp && near(h, lamp, 74, 8)) return { prompt: 'save' }
  const door = doors.find((d) => near(d, h, 72, 8))
  if (door) return { prompt: door.need && !w[door.need] ? door.need : 'enter', to: door.to }
}

function interact(w, pressed) {
  const h = w.hero
  const room = ROOMS[w.room]
  if ((h.x <= 0 && room.left !== null) || (h.x >= 1280 && room.right !== null)) {
    const right = h.x >= 1280
    enter(w, right ? room.right : room.left, right ? 42 : 1238, 580, right ? 1 : -1)
    emit(w, 'room', h)
    return
  }
  const target = nearby(w)
  w.prompt = target?.prompt || ''
  if (!pressed || !target) return
  if (target.prompt === 'save') {
    w.checkpoint = w.room
    h.hp = h.maxHp
    emit(w, 'save', room.lamp)
  } else if (target.prompt === 'enter') {
    const door = ROOMS[target.to].doors.find((d) => d.to === w.room)
    enter(w, target.to, door.x, door.y, door.x < 640 ? 1 : -1)
    emit(w, 'room', h)
  }
}

function collect(w) {
  const h = w.hero
  for (const item of w.items) {
    if (Math.abs(h.x - item.x) > 46 || item.y > h.y + 24 || item.y < h.y - 94) continue
    w.collected.push(item.id)
    w.items = w.items.filter((i) => i !== item)
    const oldMax = h.maxHp
    syncAbilities(w)
    if (oldMax !== h.maxHp || item.kind !== 'shard') h.hp = h.maxHp
    emit(w, 'pickup', item, { kind: item.kind })
  }
}

function damage(w, source, fall = false) {
  const h = w.hero
  if (h.hp <= 0 || (!fall && h.invincible > 0)) return
  h.hp--
  h.invincible = 1.15
  h.hurt = 0.18
  h.stun = fall ? 0 : 0.15
  h.swing = h.dashTime = 0
  h.vx = fall ? 0 : towards(source, h) * 384
  h.vy = fall ? 0 : -328
  h.grounded = fall
  emit(w, fall ? 'fall' : 'hurt', h)
  if (!h.hp) {
    h.action = 'dead'
    h.time = 0
    w.prompt = ''
    emit(w, 'death', h)
  }
}

function animate(a, action, duration = 0) {
  if (a.action !== action) {
    a.action = action
    a.duration = duration
    a.time = 0
  }
}

function move(w, keys) {
  const h = w.hero
  const dir = Number(!!keys.right) - Number(!!keys.left)
  h.stun = tick(h.stun)
  h.invincible = tick(h.invincible)
  h.hurt = tick(h.hurt)
  h.dashCooldown = tick(h.dashCooldown)
  h.wingTime = tick(h.wingTime)
  h.swing = tick(h.swing)
  h.dashTime = tick(h.dashTime)
  h.jumpBuffer = keys.jump && !w.keys.jump ? 0.13 : tick(h.jumpBuffer)
  h.coyote = h.grounded ? 0.1 : tick(h.coyote)
  if (!h.stun && !h.dashTime) {
    if (dir && !h.swing) h.face = dir
    if (keys.dash && !w.keys.dash && w.dash && !h.dashCooldown && !h.airDash) {
      h.dashTime = DASH
      h.dashCooldown = 0.56
      h.airDash = !h.grounded
      h.invincible = Math.max(0.24, h.invincible)
      h.swing = 0
      h.vx = (dir || h.face) * 1120
      h.face = Math.sign(h.vx)
      h.vy = 0
      emit(w, 'dash', h)
    } else {
      if (h.jumpBuffer && (h.coyote || (w.wing && !h.double))) {
        h.double = !h.coyote
        h.wingTime = h.double ? 0.3 : 0
        h.coyote = h.jumpBuffer = 0
        h.grounded = false
        h.vy = -JUMP
        emit(w, h.double ? 'double' : 'jump', h)
      }
      if (keys.attack && !h.swing) {
        h.struck.clear()
        h.combo = h.action === 'attack' ? 1 - h.combo : 0
        h.swing = SWING
        h.time = 0
        emit(w, 'slash', h)
      }
      h.vx = clamp(h.vx, -RUN, RUN)
      h.vx += clamp(dir * RUN - h.vx, -76, 76)
    }
  }
  const room = ROOMS[w.room]
  h.x = clamp(h.x + h.vx * STEP, room.left === null ? 16 : 0, room.right === null ? 1264 : 1280)
  // Releasing jump cuts the ascent while leaving the descent predictable.
  const gravity = h.vy < 0 && !keys.jump && !h.stun ? GRAVITY * 1.4 : GRAVITY
  if (!h.dashTime) h.vy = Math.min(1010, h.vy + gravity * STEP)
  const previous = h.y
  h.y += h.vy * STEP
  if (h.y < 76) {
    h.y = 76
    h.vy = 0
  }
  h.grounded = false
  // Swept feet against the top surface. Keep the highest crossed ledge, even
  // when a fast fall spans it in one step. Last safe position must be inland.
  for (const p of room.platforms) {
    if (h.x < p.x - 10 || h.x > p.x + p.w + 10 || previous > p.y || h.y < p.y) continue
    h.y = p.y
    h.vy = 0
    h.grounded = true
    h.double = h.airDash = false
    if (h.x > p.x + 44 && h.x < p.x + p.w - 44 && !h.stun) {
      w.safe.x = h.x
      w.safe.y = p.y
    }
  }
  if (h.y > 728) {
    Object.assign(h, w.safe, { double: false, airDash: false })
    damage(w, null, true)
    if (!h.hp) return
  }
  if (h.dashTime) animate(h, 'dash', DASH)
  else if (h.swing) animate(h, 'attack', SWING)
  else if (h.grounded) animate(h, Math.abs(h.vx) > 30 ? 'run' : 'idle')
  else animate(h, h.vy < 0 ? 'jump' : 'fall')
}

function volley(w, a) {
  const { x, move: kind, phase } = a
  const y = a.y - a.height / 2
  const angle = Math.atan2(w.hero.y - 36 - y, w.hero.x - x)
  const count = kind === 'shot' ? 0 : phase === 2 ? 3 : 2
  const speed = count ? 380 : 230
  for (let i = -count; i <= count; i++) {
    const theta = angle + i * 0.31
    w.shots.push({ x, y, kind, r: count ? 13 : 10, vx: speed * Math.cos(theta), vy: speed * Math.sin(theta) })
  }
  emit(w, 'shot', { x, y })
}

function enemyStep(w, a) {
  const h = w.hero
  const boss = a.kind === 'boss'
  const flying = a.kind === 'moth'
  a.time += STEP
  a.age += STEP
  a.hurt = tick(a.hurt)
  a.vx = 0
  if (boss && !a.awake && h.x <= 348) return
  a.awake = true
  if (boss && a.hp <= a.maxHp / 2) a.phase = 2
  const enraged = a.phase === 2
  if (flying) {
    a.x = a.homeX + 68 * Math.sin(a.age * 1.4)
    a.y = a.homeY + 42 * Math.sin(a.age * 2.1)
  }
  if (a.action === 'idle' || a.action === 'run') {
    if (boss || (flying ? near(h, a, 288, 340) : near(h, a, 246, 93))) {
      a.face = towards(a, h)
      if (boss) a.move = a.turns++ % 2 ? 'nova' : 'rush'
      animate(a, 'windup', boss ? (enraged ? 0.55 : 0.84) : 0.68)
      emit(w, 'windup', a)
    } else if (flying) {
      a.face = towards(a, h)
    } else {
      animate(a, 'run')
      if (a.x <= a.min || a.x >= a.max) a.face = a.x <= a.min ? 1 : -1
      a.vx = a.face * 48
    }
  } else if (a.action === 'windup' && a.time >= a.duration) {
    const rush = a.move === 'rush'
    animate(a, 'attack', rush ? (boss ? 0.83 : 0.45) : 0.24)
    if (rush) emit(w, 'rush', a)
    else volley(w, a)
  } else if (a.action === 'attack') {
    if (a.time >= a.duration) {
      animate(a, 'recover', flying ? 2 : enraged ? 0.74 : 1.08)
    } else if (a.move === 'rush') {
      a.vx = a.face * (boss ? (enraged ? 1040 : 810) : 440)
    }
  } else if (a.action === 'recover' && a.time >= a.duration) {
    animate(a, 'idle')
  }
  if (a.vx) a.x = clamp(a.x + a.vx * STEP, a.min ?? 92, a.max ?? 1188)
  const strike = a.move === 'rush' && a.action === 'attack'
  const reach = boss && strike ? 140 : a.radius + 12
  const dx = (h.x - a.x) * a.face
  if (strike && dx >= -a.radius - 12 && dx <= reach && h.y > a.y - (boss ? 82 : a.height) && h.y - 58 < a.y) damage(w, a)
}

function inSwing(h, x, top, bottom, radius) {
  const dx = (x - h.x) * h.face
  return h.swing > 0.06 && h.swing < 0.24 && dx > -16 - radius && dx < 116 + radius && top < h.y + 8 && bottom > h.y - 92
}

function combat(w) {
  const h = w.hero
  for (const a of w.enemies) {
    if (!h.struck.has(a) && inSwing(h, a.x, a.y - a.height, a.y, a.radius)) {
      h.struck.add(a)
      a.hp--
      a.hurt = 0.18
      w.freeze = 0.046
      emit(w, a.hp ? 'hit' : 'kill', { x: a.x, y: a.y - a.height / 2 })
      if (!a.hp) {
        w.enemies = w.enemies.filter((enemy) => enemy !== a)
        if (a.kind === 'boss') {
          w.won = true
          w.shots = []
          emit(w, 'win', a)
          return
        }
        continue
      }
    }
    enemyStep(w, a)
    if (!h.hp) return
  }
  for (let i = w.shots.length - 1; i >= 0; i--) {
    const s = w.shots[i]
    s.x += s.vx * STEP
    s.y += s.vy * STEP
    if (inSwing(h, s.x, s.y - s.r, s.y + s.r, s.r)) {
      emit(w, 'hit', s)
    } else if (Math.abs(h.x - s.x) < 14 + s.r && Math.abs(h.y - 32 - s.y) < 30 + s.r) {
      damage(w, s)
    } else if (s.x > -20 && s.x < 1300 && s.y > -20 && s.y < 670) continue
    w.shots.splice(i, 1)
  }
}

// Keys are held states. Edges are detected here, shared by keyboard and touch.
export function step(w, keys = {}) {
  w.events = []
  if (w.won) return w.events
  if (w.freeze > 0) {
    w.freeze = tick(w.freeze)
    return w.events
  }
  const h = w.hero
  h.time += STEP
  if (h.action === 'dead') {
    if (h.time >= 1.05) {
      respawn(w)
      emit(w, 'respawn', w.hero)
    }
  } else {
    move(w, keys)
    if (h.hp) {
      collect(w)
      interact(w, keys.interact && !w.keys.interact)
      combat(w)
    }
  }
  w.keys = { jump: keys.jump, dash: keys.dash, interact: keys.interact }
  return w.events
}
