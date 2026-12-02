// 文字模式排版(计划 §12.4):纯函数,输入是页面已备好的数据(状态 + 内容表 + i18n 文案),
// 输出是等宽文本行。汉字/全角按 2 列宽计算,单测直接断言字符串。
// 这里不读任何全局状态、不发请求——图形模式与文字模式共用同一份 state 与同一批接口。

const FULLWIDTH =
  /[\u1100-\u115f\u2e80-\u303e\u3041-\u33ff\u3400-\u4dbf\u4e00-\u9fff\ua000-\ua4cf\uac00-\ud7a3\uf900-\ufaff\ufe10-\ufe19\ufe30-\ufe6b\uff00-\uff60\uffe0-\uffe6]/

/** 一个字占几列:全角/汉字 2 列,其余 1 列 */
export function charWidth(ch) {
  return FULLWIDTH.test(ch) ? 2 : 1
}

/** 字符串的显示宽度(列数) */
export function textWidth(text) {
  let width = 0
  for (const ch of String(text ?? '')) width += charWidth(ch)
  return width
}

/** 右侧补空格到 cols 列(已超宽不截断,交给版面换行) */
export function padWide(text, cols) {
  const value = String(text ?? '')
  return value + ' '.repeat(Math.max(0, Math.floor(Number(cols) || 0) - textWidth(value)))
}

/** 文本进度条:[####----]  53%;宽度与百分比都由数值算,不依赖 CSS 动画 */
export function bar(cur, total, width = 20) {
  const need = Math.max(0, Number(total) || 0)
  const done = Math.max(0, Number(cur) || 0)
  const cols = Math.max(4, Math.floor(Number(width) || 20))
  if (need <= 0) return `[${'-'.repeat(cols)}]   0%`
  const pct = Math.min(100, Math.floor((done * 100) / need))
  const filled = Math.max(0, Math.min(cols, Math.round((done * cols) / need)))
  return `[${'#'.repeat(filled)}${'-'.repeat(cols - filled)}] ${String(pct).padStart(3, ' ')}%`
}

/** 一格一个定宽单元,按 perLine 拼成若干行(背包/随身共用的排版) */
export function gridLines(cells, perLine = 4, width = 16) {
  const list = (cells || []).map((cell) => padWide(cell, width))
  const out = []
  for (let i = 0; i < list.length; i += perLine) {
    out.push(
      '  ' +
        list
          .slice(i, i + perLine)
          .join('')
          .replace(/\s+$/, ''),
    )
  }
  return out
}

/**
 * 技能:分组标题 + 每门一行「名称 LvNN  xp/need  [bar]」
 * groups = [{ title, rows: [{ name, level, xp, need, maxed }] }]
 */
export function skillLines(groups) {
  const out = []
  for (const group of groups || []) {
    if (!group || !(group.rows || []).length) continue
    out.push('  ' + group.title)
    for (const row of group.rows) {
      const level = row.maxed ? 'MAX' : `Lv${String(Math.max(0, Number(row.level) || 1)).padStart(2, '0')}`
      const xp = row.maxed ? '' : `${Number(row.xp) || 0}/${Number(row.need) || 0}`
      out.push('    ' + padWide(row.name, 8) + level + '  ' + padWide(xp, 12) + bar(row.xp, row.need, 20))
    }
  }
  return out
}

/** 当前工作:一行进度 + 一行明细;work = { name, progressText, done, total, detail } */
export function workLines(work) {
  if (!work) return []
  const head = '  ' + padWide(work.name, 16) + (work.progressText || '') + '  ' + bar(work.done, work.total, 20)
  return work.detail ? [head.replace(/\s+$/, ''), '  ' + work.detail] : [head.replace(/\s+$/, '')]
}

/**
 * 动作队列:队头就是「当前工作」那行,这里只列等待中的,单行;
 * rows = queueRows(含队头),labels = { title, slots, endless }
 */
export function queueLines(rows, labels = {}) {
  const list = (rows || []).slice(1)
  if (!list.length) return []
  const parts = list.map((row) => {
    const name = row.name || row.action || ''
    return `${name} ${row.times ? `${Number(row.done) || 0}/${row.times}` : labels.endless || '∞'}`
  })
  const count = labels.slots ? ` ${rows.length}/${labels.slots}` : ''
  return [`  ${(labels.title || 'queue') + count}  ${parts.join(labels.sep || ' · ')}`]
}

/**
 * 可选动作:序号取 1–9,锁住的写「需 N 级」,进行中的标 <- 进行中
 * rows = [{ index, name, timeText, xpText, locked, lockedText, running }]
 */
export function actionLines(rows, labels = {}) {
  const running = labels.running || '<- running'
  const lockPrefix = labels.lockedPrefix || '—— '
  return (rows || []).map((row) => {
    const key = row.locked ? '[ ]' : row.running ? '[#]' : `[${row.index}]`
    const parts = [key, ' ', padWide(row.name, 10)]
    if (row.timeText) parts.push(padWide(row.timeText, 6))
    if (row.xpText) parts.push(padWide(row.xpText, 8))
    if (row.locked) parts.push(lockPrefix + (row.lockedText || ''))
    else if (row.running) parts.push(running)
    return parts.join('').replace(/\s+$/, '')
  })
}

/** 背包:名称 x数量,一行四个 */
export function bagLines(rows, perLine = 4) {
  const cells = (rows || []).map((row) => `${row.name} x${row.qty}`)
  const lines = gridLines(cells, perLine, 16)
  return lines.length ? lines : ['  —']
}

/**
 * 随身:袋口一行 + 每格一格;labels = { empty, bonusText }
 * bags = [{ label, short, cap, slots: [{ slot, name, qty }], bonusText }]
 */
export function carryLines(bags, labels = {}) {
  if (!(bags || []).length) return []
  const head = bags.map((bag) => `${bag.label} ${bag.status || bag.slots.length + '/' + bag.cap}`)
  if (labels.bonusText) head.push(labels.bonusText)
  const out = ['  ' + head.join('   ')]
  const cells = []
  for (const bag of bags) {
    for (const slot of bag.slots) cells.push(`[${bag.short}${slot.slot}] ${slot.name} x${slot.qty}`)
    const free = Math.max(0, bag.cap - bag.slots.length)
    for (let i = 1; i <= free; i++) cells.push(`[${bag.short}${bag.slots.length + i}] ${labels.empty || '-'}`)
  }
  out.push(...gridLines(cells, 2, 22))
  return out
}

/** 日志一行:时间 + 前缀(! 稀有 / * 升级) + 正文 */
export function logLine(entry) {
  if (!entry || !entry.text) return ''
  const mark = entry.tone === 'rare' ? '! ' : entry.tone === 'level' ? '* ' : ''
  return `${entry.time || ''}  ${mark}${entry.text}`
}

/**
 * 任务板:每格一行「[序] 名称 目标 [bar] 状态」;rows = [{ index, name, meta, progress, total, note }]
 * 进度条只在有目标时画(冷却/已领的格子只写状态)
 */
export function questLines(rows) {
  return (rows || []).map((row) => {
    const parts = ['  ' + `[${String(row.index).padStart(2, ' ')}] ` + padWide(row.name, 16)]
    if (row.meta) parts.push(padWide(row.meta, 14))
    if ((Number(row.total) || 0) > 0) parts.push(bar(row.progress, row.total, 12))
    if (row.note) parts.push(row.note)
    return parts.join(' ').replace(/\s+$/, '')
  })
}

function qtyMap(rows) {
  const out = {}
  for (const row of rows || []) out[row.code] = (out[row.code] || 0) + (Number(row.qty) || 0)
  return out
}

/**
 * 两次快照之差 → 一行日志(只记进项:物品、经验、铜板、升级)。
 * ctx = { itemName(code), isRare(code), coinUnit, xpUnit }
 */
export function diffEntry(prev, next, ctx = {}) {
  if (!prev || !next) return null
  const itemName = ctx.itemName || ((code) => code)
  const isRare = ctx.isRare || (() => false)
  const parts = []
  let rare = false
  const before = qtyMap(prev.items)
  const after = qtyMap(next.items)
  for (const code of Object.keys(after)) {
    const delta = after[code] - (before[code] || 0)
    if (delta <= 0) continue
    if (isRare(code)) rare = true
    parts.push(`+${delta} ${itemName(code)}`)
  }
  let xp = 0
  const levelUps = []
  const skillName = ctx.skillName || ((code) => code)
  const prevSkills = {}
  for (const row of prev.skills || []) prevSkills[row.code] = row
  for (const row of next.skills || []) {
    const beforeSkill = prevSkills[row.code]
    if (!beforeSkill) continue
    xp += Math.max(0, (Number(row.xp) || 0) - (Number(beforeSkill.xp) || 0))
    if ((Number(row.level) || 0) > (Number(beforeSkill.level) || 0)) {
      levelUps.push(`${row.name || skillName(row.code)} Lv${row.level}`)
    }
  }
  const coins = (Number(next.player?.coins) || 0) - (Number(prev.player?.coins) || 0)
  const shown = parts.slice(0, 6)
  if (parts.length > shown.length) shown.push('…')
  const out = []
  if (shown.length) out.push(shown.join(' · '))
  if (xp > 0) out.push(`+${xp} ${ctx.xpUnit || 'xp'}`)
  if (coins > 0) out.push(`+${coins} ${ctx.coinUnit || ''}`.replace(/\s+$/, ''))
  if (levelUps.length) out.push(levelUps.join(' · '))
  if (!out.length) return null
  return { text: out.join(' · '), tone: levelUps.length ? 'level' : rare ? 'rare' : '' }
}

const VERBS = [
  { kind: 'BUY', words: ['买', 'buy'] },
  { kind: 'SELL', words: ['卖', 'sell'] },
  { kind: 'USE', words: ['用', '吃', 'use', 'eat'] },
  { kind: 'PACK', words: ['装', 'pack'] },
  { kind: 'UNPACK', words: ['卸', 'unpack'] },
  { kind: 'START', words: ['做', 'start'] },
  { kind: 'STOP', words: ['停', 'stop'] },
]
const FOOD_WORDS = ['食', '食盒', 'food', 'box']
const DRINK_WORDS = ['饮', '水囊', 'drink', 'skin']

/**
 * 提示符命令 → 意图(§12.4/§12.5);空行返回 null。
 * 买/卖/用 <物品> [数量] · 装 <物品> [数量] · 卸 <食|饮> <格号> · 做/停
 */
export function parseCommand(line) {
  const raw = String(line ?? '').trim()
  if (!raw) return null
  const tokens = raw.split(/\s+/)
  const verb = tokens[0].toLowerCase()
  const hit = VERBS.find((item) => item.words.includes(verb))
  if (!hit) return { kind: 'UNKNOWN', raw }
  if (hit.kind === 'STOP') return { kind: 'STOP', raw }
  if (hit.kind === 'UNPACK') {
    const where = (tokens[1] || '').toLowerCase()
    const bag = FOOD_WORDS.includes(where) ? 'FOOD' : DRINK_WORDS.includes(where) ? 'DRINK' : ''
    // 「卸 食 1」或「卸 1」都认:没写袋名时按格号在前、袋名缺省
    const slotRaw = bag ? tokens[2] : tokens[1]
    const slot = Math.floor(Number(slotRaw) || 0)
    return { kind: 'UNPACK', bag, slot, raw }
  }
  const rest = tokens.slice(1)
  let qty = 1
  const last = rest[rest.length - 1] || ''
  if (rest.length > 1 && /^\d+$/.test(last)) {
    qty = Math.max(1, Math.min(9999, Number(last)))
    rest.pop()
  }
  return { kind: hit.kind, name: rest.join(' '), qty, raw }
}
