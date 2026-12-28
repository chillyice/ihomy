import { recipeRows, recipeStep, asIngredient, hasStep } from '../recipeSteps'

export const slots = ['BREAKFAST', 'LUNCH', 'SNACK', 'DINNER']
export function dayString(date = new Date()) {
  return [date.getFullYear(), String(date.getMonth() + 1).padStart(2, '0'), String(date.getDate()).padStart(2, '0')].join('-')
}
export function shift(day, n) {
  const d = new Date(day + 'T12:00:00')
  d.setDate(d.getDate() + n)
  return dayString(d)
}
export function blank(day, slot) {
  return {
    day,
    slot,
    revision: 0,
    people: 4,
    burners: 2,
    cooks: 1,
    devices: '',
    serving: ['07:30', '12:00', '15:30', '18:30'][slots.indexOf(slot)],
    status: 'PLAN',
    dishes: [],
    alarms: [],
    votes: {},
    checked: [],
    shopping: [],
    used: [],
    note: '',
    started: 0,
    finished: 0,
    primaryDevice: '',
  }
}
export const stepsOf = (dish) => recipeRows(dish.recipe?.steps).map(recipeStep).filter(hasStep)
export const makeDish = (recipe) => ({
  id: recipe.id,
  recipe,
  portions: recipe.portions || 4,
  step: 0,
  done: false,
  timing: {},
  assignee: null,
  note: '',
})
const mass = { 克: 1, g: 1, 公斤: 1000, kg: 1000, 千克: 1000, 斤: 500, 两: 50 }
const volume = { 毫升: 1, ml: 1, 升: 1000, l: 1000 }
function unitInfo(raw) {
  const u = String(raw ?? '')
    .trim()
    .toLowerCase()
  if (Object.hasOwn(mass, u)) return ['克', mass[u]]
  if (Object.hasOwn(volume, u)) return ['毫升', volume[u]]
  return [u, 1]
}
const round = (n) => Math.round(n * 100) / 100
export function scaled(item, scale) {
  const qty = String(item.quantity ?? '').trim()
  const amount = /^\d+(\.\d+)?$/.test(qty) && Number(qty) > 0 ? Number(qty) : null
  return amount === null ? qty : round(amount * scale)
}
export function supplies(meal, stock = [], now = Date.now()) {
  const rows = new Map()
  for (const d of meal.dishes) {
    const ingredients = recipeRows(d.recipe.ingredients).map(asIngredient)
    const source = ingredients.length ? ingredients : stepsOf(d).flatMap((step) => step.ingredients)
    for (const ingredient of source) {
      if (!ingredient.name) continue
      const [unit, factor] = unitInfo(ingredient.unit)
      const amount = scaled(ingredient, (factor * meal.people) / Math.max(0.01, d.portions))
      const numeric = typeof amount === 'number'
      const key = JSON.stringify([ingredient.name, numeric ? unit : ingredient.unit, numeric ? '' : amount])
      const row = rows.get(key) ?? {
        key,
        name: ingredient.name,
        unit: numeric ? unit : ingredient.unit,
        quantity: numeric ? 0 : amount,
        available: 0,
        lots: [],
        sources: [],
      }
      if (numeric) row.quantity = round(row.quantity + amount)
      if (!row.sources.includes(d.recipe.name)) row.sources.push(d.recipe.name)
      rows.set(key, row)
    }
  }
  const result = [...rows.values()]
  for (const row of result) {
    if (typeof row.quantity !== 'number') {
      row.missing = null
      continue
    }
    for (const item of stock) {
      const [unit, factor] = unitInfo(item.unit)
      const expires = expiry(item)
      if (item.name?.trim() !== row.name || row.unit !== unit || !(Number(item.quantity) > 0) || expires <= now) continue
      row.lots.push({ id: item.id, quantity: Number(item.quantity), expires, factor })
      row.available = round(row.available + Number(item.quantity) * factor)
    }
    row.lots.sort((a, b) => a.expires - b.expires || a.id - b.id)
    row.missing = round(Math.max(0, row.quantity - row.available))
  }
  return result
}
export function expiry(i) {
  const p = i.stored_at ?? i.storedAt
  const life = Number(i.shelf_life ?? i.shelfLife)
  if (!p || !(life > 0)) return Infinity
  const d = new Date(String(p).replace(' ', 'T'))
  const unit = i.shelf_life_unit ?? i.shelfLifeUnit
  if (unit === 'MONTH') d.setMonth(d.getMonth() + life)
  else d.setTime(d.getTime() + life * (unit === 'HOUR' ? 3600000 : 86400000))
  return Number.isNaN(+d) ? Infinity : +d
}
export function consumption(rows) {
  const out = []
  for (const row of rows) {
    let need = row.quantity
    for (const lot of row.lots) {
      const amount = Math.min(lot.quantity, Math.floor((need / lot.factor + 1e-8) * 100) / 100)
      if (amount > 0) {
        out.push({ id: lot.id, amount, name: row.name })
        need = round(need - amount * lot.factor)
      }
      if (need <= 0) break
    }
  }
  return out
}
export function rankRecipes(list, meal, stock, { exclude = [], recent = [], like = [], flavor = '', now = Date.now() } = {}) {
  return list
    .filter((r) => !exclude.some((x) => x && (r.name.includes(x) || recipeRows(r.ingredients).some((i) => i.name?.includes(x)))))
    .map((recipe) => {
      const rows = supplies({ ...meal, dishes: [makeDish(recipe)] }, stock, now)
      const known = rows.filter((x) => x.missing !== null)
      const missing = known.filter((x) => x.missing > 0)
      const percent = known.length ? Math.round((1 - missing.length / known.length) * 100) : 0
      const urgent = known.filter((x) => x.lots.some((l) => l.expires - now < 3 * 86400000)).length
      const votes = Object.values(meal.votes).filter((id) => id === recipe.id).length
      const score =
        percent +
        urgent * 9 +
        votes * 15 +
        (like.includes(recipe.id) ? 10 : 0) -
        (recent.includes(recipe.id) ? 20 : 0) +
        (flavor && recipe.flavor === flavor ? 15 : 0)
      return { recipe, percent, missing, score }
    })
    .sort((a, b) => b.score - a.score || a.recipe.id - b.recipe.id)
}

// 保守推断。需要用火的步骤默认占用一位操作者，只有明确标为等待才释放人手。
export function timing(dish, i) {
  const step = stepsOf(dish)[i] ?? {}
  const device =
    step.device ||
    (/烤箱|oven/i.test(step.content)
      ? 'OVEN'
      : /电饭煲/.test(step.content)
        ? 'RICE'
        : /微波炉/.test(step.content)
          ? 'MICRO'
          : /空气炸锅/.test(step.content)
            ? 'AIR'
            : (step.heat && step.heat !== 'OFF') || /[煎炒炸焖蒸炖煮]|fry|boil/i.test(step.content)
              ? 'STOVE'
              : '')
  const passive = step.passive ?? (!device && /腌制|静置|冷藏|marinate|rest for/i.test(step.content))
  return dish.timing?.[i] ?? { seconds: step.duration_seconds || step.timer_seconds || 180, passive, device }
}

// 每道菜顺序执行。倒排时优先让快炒靠近开饭，正排时优先安排耗时长的菜。
export function schedule(meal, now) {
  const target = +new Date(meal.day + 'T' + meal.serving + ':00')
  const fresh = meal.status === 'PLAN'
  const sign = fresh ? -1 : 1
  const origin = fresh ? target : now
  const resources = new Map()
  const lanes = (key, n = 1) => {
    if (!resources.has(key))
      resources.set(
        key,
        Array.from({ length: Math.max(1, Math.min(8, Number(n) || 1)) }, () => 0),
      )
    return resources.get(key)
  }
  const plans = meal.dishes
    .filter((d) => !d.done)
    .map((d) => {
      let tasks = stepsOf(d)
        .map((step, i) => ({ dish: d, i, step, ...timing(d, i) }))
        .slice(d.step)
      if (fresh) tasks.reverse()
      return { tasks, at: 0, remaining: tasks.reduce((a, b) => a + b.seconds, 0) }
    })
  const out = []
  while (plans.some((p) => p.tasks.length)) {
    const choices = plans
      .filter((p) => p.tasks.length)
      .map((p) => {
        const x = p.tasks[0]
        const assigned = x.dish.assignee
        const slots = []
        if (!x.passive) {
          slots.push(lanes('people', meal.cooks))
          if (assigned) slots.push(lanes('user:' + assigned))
        }
        if (x.device) slots.push(lanes('device:' + x.device, x.device === 'STOVE' ? meal.burners : 1))
        const at = Math.max(p.at, ...slots.map((a) => Math.min(...a)))
        const alarm = meal.alarms.find((a) => a.dishId === x.dish.id && a.step === x.i && a.id === 'step-' + x.dish.id + '-' + x.i)
        const seconds = alarm ? (alarm.end ? Math.max(0, Math.ceil((alarm.end - now) / 1000)) : alarm.left) : x.seconds
        return { p, x, slots, at, seconds }
      })
      .sort((a, b) => a.at - b.at || sign * (b.p.remaining - a.p.remaining))
    const { p, x, slots, at, seconds } = choices[0]
    const end = at + seconds
    slots.forEach((a) => {
      a[a.indexOf(Math.min(...a))] = end
    })
    p.tasks.shift()
    p.at = end
    p.remaining -= x.seconds
    const time = origin + sign * at * 1000
    const other = origin + sign * end * 1000
    out.push({ ...x, seconds, start: Math.min(time, other), finish: Math.max(time, other) })
  }
  return out.sort((a, b) => a.start - b.start || a.i - b.i)
}
export function parseOrder(text) {
  const plain = text
    .toLowerCase()
    .replace(/[\s，。！？、,.!?]/g, '')
    .replace(/^(小厨|chef)/, '')
  const num = (s) => Number(s) || { 一: 1, 两: 2, 二: 2, 三: 3, 四: 4, 五: 5, 六: 6, 七: 7, 八: 8, 九: 9, 十: 10 }[s]
  const nav = {
    下一步: 'next',
    上一步: 'back',
    再说一次: 'read',
    下一道做什么: 'agenda',
    现在可以先做什么: 'agenda',
    什么时候能开饭: 'finishTime',
    哪个菜快好了: 'timers',
    有哪些菜在计时: 'timers',
    还要多久: 'timers',
    刚才做到哪里了: 'read',
    我回来了: 'read',
    回到刚才那道菜: 'previous',
    暂停整个做饭计划: 'pause',
    继续做饭: 'resume',
    这道菜做好了: 'done',
    还有什么没准备: 'missing',
    放大一点: 'large',
    打开用料: 'prep',
    关闭语音: 'off',
    撤销: 'undo',
    确认: 'yes',
    取消: 'no',
    播放视频: 'play',
    慢一点播放: 'slow',
    next: 'next',
    previous: 'back',
    repeat: 'read',
    listtimers: 'timers',
    stoplistening: 'off',
  }
  if (Object.hasOwn(nav, plain)) return { action: nav[plain] }
  let m = plain.match(/^(?:切换到|切到|打开|switchto)(.{1,60})$/)
  if (m) return { action: 'switch', name: m[1] }
  m = plain.match(/^(.+?)(?:已经)?(?:准备好了|洗好了|切好了|打好了)$/)
  if (m) return { action: 'check', name: m[1] }
  m = plain.match(/^(?:给)?([^不要别]*?)(?:再)?(计时|增加|加|减少|减)([一二两三四五六七八九十]|\d{1,3})(分(?:钟)?|秒)$/)
  if (m)
    return {
      action: m[2] === '计时' ? 'timer' : 'adjust',
      name: m[1],
      seconds: num(m[3]) * (m[4] === '秒' ? 1 : 60) * (m[2].startsWith('减') ? -1 : 1),
    }
  m = plain.match(/^(暂停|继续|取消)([^不要别]*?)计时$/)
  if (m) return { action: { 暂停: 'stopTimer', 继续: 'resumeTimer', 取消: 'cancelTimer' }[m[1]], name: m[2] }
  m = plain.match(/^([一二两三四五六七八九十]|\d{1,3})(分钟|秒)后提醒我(.+)$/)
  if (m) return { action: 'remind', seconds: num(m[1]) * (m[2] === '秒' ? 1 : 60), label: m[3] }
  m = plain.match(/^(.+?)(?:放多少|需要多少|什么时候放|还要多久)$/)
  if (m) return { action: plain.endsWith('还要多久') ? 'remaining' : plain.endsWith('什么时候放') ? 'when' : 'amount', name: m[1] }
  return null
}
