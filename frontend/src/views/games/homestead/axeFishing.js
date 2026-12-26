// 只维护手势和器具的本地状态。产物、体力和用时仍由实际开工接口处理。
export const clamp = (x, low = 0, high = 1) => Math.min(high, Math.max(low, x))
export function outdoorRound(skill, tier = 1, round = 0, gentle = false) {
  const wood = skill === 'WOOD'
  return {
    wood,
    tier,
    round,
    gentle,
    phase: wood ? 'ready' : 'cast',
    age: 0,
    held: false,
    hits: 0,
    cuts: tier >= 6 ? 4 : 3,
    power: 0,
    attempts: 0,
    feedback: '',
    tension: 0,
    progress: 0,
    wait: 0,
  }
}

function enter(game, phase) {
  game.phase = phase
  game.age = 0
}

export function chopBand(game) {
  const aim = [0.62, 0.79, 0.54, 0.71][(game.tier + game.round + game.hits - 1) % 4]
  const margin = game.gentle ? 0.24 : 0.168 - game.tier * 0.004
  return { low: aim - margin, high: aim + margin }
}

export function chopPower(age, gentle) {
  const step = age / (gentle ? 1900 : 1390)
  return 1 - Math.abs(1 - (step % 2))
}

function lost(game, reason) {
  game.feedback = reason
  game.held = false
  enter(game, 'miss')
}

export function outdoorPress(game, random = Math.random) {
  switch (game.phase) {
    case 'ready':
      game.held = true
      game.feedback = ''
      game.power = 0
      enter(game, 'lift')
      break
    case 'cast':
      game.feedback = ''
      game.attempts++
      game.wait = 1750 + Math.floor(random() * 1450)
      game.progress = game.tension = 0
      enter(game, 'flight')
      break
    case 'drift':
      lost(game, 'early')
      break
    case 'bite':
      game.held = true
      game.tension = 0.21
      enter(game, 'hooked')
      break
    case 'hooked':
      game.held = true
      break
  }
}

export function outdoorRelease(game, cancelled = false) {
  game.held = false
  if (game.phase === 'lift') {
    if (cancelled) {
      game.power = 0
      enter(game, 'ready')
    } else enter(game, 'swing')
  }
}

// 限制单个模拟步长，页面休眠、窗口失焦都不让玩家意外错过时机。
export function advanceOutdoor(game, elapsed) {
  const dt = clamp(elapsed, 0, 80)
  game.age += dt
  switch (game.phase) {
    case 'lift':
      game.power = chopPower(game.age, game.gentle)
      break
    case 'swing':
      if (game.age >= (game.gentle ? 70 : 180)) {
        const { low, high } = chopBand(game)
        game.feedback = game.power < low ? 'weak' : game.power > high ? 'over' : 'hit'
        if (game.feedback === 'hit') game.hits++
        enter(game, game.hits === game.cuts ? 'fall' : 'impact')
      }
      break
    case 'impact':
      if (game.age >= 440) enter(game, 'ready')
      break
    case 'flight':
      if (game.age >= (game.gentle ? 250 : 780)) enter(game, 'drift')
      break
    case 'drift':
      if (game.age >= game.wait) enter(game, 'bite')
      break
    case 'bite':
      if (game.age >= (game.gentle ? 3600 : 1970 - game.tier * 45)) lost(game, 'late')
      break
    case 'hooked': {
      // 鱼挣扎时竿梢承力加大，放线卸力；一味攥紧会断线。
      const pull = (1 + Math.sin(game.age / 360 + game.tier)) / 2
      const strain = (0.32 + game.tier * 0.017 + pull * 0.24) * (game.gentle ? 0.74 : 1)
      game.tension = clamp(game.tension + (dt / 1000) * (game.held ? strain : -0.75))
      game.progress = clamp(game.progress + dt * (game.held ? 1 / (3200 + 74 * game.tier) : game.tension === 0 ? -0.000035 : 0))
      if (game.tension >= 1) lost(game, 'snap')
      else if (game.progress >= 1) {
        game.held = false
        enter(game, 'land')
      }
      break
    }
    case 'miss':
      if (game.age >= 850) enter(game, 'cast')
      break
    case 'land':
    case 'fall':
      if (game.age >= (game.gentle ? 560 : 1050)) enter(game, 'done')
      break
  }
}
