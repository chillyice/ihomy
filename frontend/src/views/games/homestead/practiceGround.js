// 练武峰只记录这一轮的招式。器具等级与加成始终来自场地快照。
const drills = {
  RANGED: { actor: 'duel', marks: [50, 50, 50], beat: 1800 },
  VITALITY: { actor: 'greeting', marks: [60, 75, 90], beat: 2300 },
  QI: { actor: 'spell', marks: [85, 15, 85, 15], beat: 3100 },
  ATTACK: { actor: 'melee', keys: ['high', 'mid', 'low'], steps: 5 },
  MELEE: { actor: 'melee', keys: ['left', 'guard', 'right'], steps: 4 },
  SPIRIT: { actor: 'spell', keys: ['moon', 'pine', 'snow'], steps: 4 },
  MAGIC: { actor: 'spell', keys: ['wood', 'fire', 'earth', 'metal', 'water'], steps: 5 },
}

export function startDrill(code, random = Math.random) {
  const drill = drills[code]
  if (drill.marks) return { ...drill, moves: drill.marks }
  const moves = []
  const n = drill.keys.length
  for (let i = 0; i < drill.steps; i++) {
    // 五行按相生顺序衔接，其他训练避免连续两次出同一招。
    if (!i) moves.push(Math.floor(random() * n))
    else if (code === 'MAGIC') moves.push((moves[i - 1] + 1) % n)
    else moves.push((moves[i - 1] + 1 + Math.floor(random() * (n - 1))) % n)
  }
  return { ...drill, moves }
}

export function correctMove(code, target, input) {
  if (drills[code].marks) return Math.abs(target - input) <= 10
  // 来招与玩家相对，左来右挡，中路直挡。
  return input === (code === 'MELEE' ? 2 - target : target)
}
