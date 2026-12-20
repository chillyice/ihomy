#!/usr/bin/env node
// 只读测算，仓库根执行 node scripts/homestead-pace.mjs --help。无需数据库、登录或构建。
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { LEVELS } from './homestead-gear-content.mjs'
import { workSeconds } from './homestead-pace-rules.mjs'

const read = (file) => readFileSync(resolve(import.meta.dirname, '../backend/src/main', file), 'utf8')
const content = (name) => JSON.parse(read('resources/content/homestead/' + name + '.json'))
const java = (name) => read('java/com/ihomy/' + name + '.java')
const sum = (list) => list.reduce((a, b) => a + b, 0)
function extract(text, pattern) {
  const match = pattern.exec(text)
  if (!match) throw new Error('请同步后端规则 ' + pattern)
  return match[1]
}
const integers = (text, name) =>
  extract(text, new RegExp(name + '\\s*(?:=|,)\\s*List\\.of\\(([\\d,\\s]+)\\)'))
    .split(',')
    .map(Number)

const { skills, max_level: maxLevel, xp_to_next: thresholds } = content('skills')
const gates = integers(java('homestead/core/HomesteadTier'), 'LEVELS')
const tier = (level) => gates.findLastIndex((gate) => level >= gate)
const service = java('service/HomesteadService')
const weeklyBonus = Number(extract(service, /WEEKLY_XP_BONUS\s*=\s*(\d+)/))
const catchUpStart = Number(extract(service, /int gap = highest < (\d+) \?/))
const catchUpCap = Number(extract(service, /Math\.clamp\(highest - level, 0, (\d+)\)/))
const catchUpDivisor = Number(extract(service, /xpForNextLevel\(level\) \* gap \/ (\d+)L/))
const compareLevel = (a, b) => a.level - b.level
if (thresholds.length !== maxLevel - 1 || thresholds.some((xp) => !(xp > 0)) || gates.join() !== LEVELS.join())
  throw new Error('升级门槛或工期档数有变，请核对后端')

// HomesteadContent.computeTimedPace 用原始秒数取各技能最后一个够级动作的时薪中位数。
function medianRates(actions) {
  const timed = skills.filter((s) => !['COMBAT', 'SERVICE'].includes(s.kind))
  const sorted = actions.filter((a) => a.seconds > 0 && a.xp > 0).sort(compareLevel)
  return gates.map((gate) => {
    const rates = timed
      .map((s) => sorted.findLast((a) => a.skill === s.code && a.level <= gate))
      .filter(Boolean)
      .map((a) => (3600 * a.xp) / a.seconds)
      .sort((a, b) => a - b)
    if (!rates.length) throw new Error('该档无计时动作 ' + gate)
    return Math.round((rates[Math.floor((rates.length - 1) / 2)] + rates[Math.floor(rates.length / 2)]) / 2)
  })
}

function jobs() {
  const stars = java('homestead/content/HomesteadStarRoutes')
  const retired = extract(java('homestead/content/HomesteadContent'), /RETIRED_SKILLS\s*=\s*Set\.of\(([^)]+)\)/).match(/\w+/g)
  const active = skills.filter((s) => !retired.includes(s.code) && s.kind !== 'COMBAT')
  const renamed = new Map([...stars.matchAll(/case "(\w+)" -> renamed\(skill, "([^"]+)"/g)].map(([, code, name]) => [code, name]))
  const weekly = content('quests').weekly.skills
  for (const [key, code, name] of [
    ['SKILL', 'STARGAZING', '观星'],
    ['GEM_SKILL', 'GEMCUTTING', '琢石'],
  ]) {
    const target = new RegExp('WeeklyTarget\\(' + key + ',\\s*(\\d+),\\s*(\\d+),').exec(stars)
    if (!target) throw new Error('请同步周常 ' + code)
    active.push({ code, name })
    weekly.push({ skill: code, target: Number(target[1]), xp: Number(target[2]) })
  }

  const production = content('production-v2')
  const old = content('actions').actions
  const zones = content('zones')
  const oldRates = medianRates(old)
  const rates = medianRates(production.actions)
  const aligned = [...old, ...zones.gather_actions, ...zones.processing]
    .filter((a) => !a.battle && !['COOKING', 'BREWING'].includes(a.skill) && !production.legacyGather[a.code])
    .map((a) => {
      const t = tier(a.level)
      return a.inputs?.length && rates[t] > oldRates[t] ? { ...a, xp: Math.round((a.xp * rates[t]) / oldRates[t]) } : a
    })
  const scaledXp = (a) => ({ ...a, xp: Math.max(1, Math.round((a.seconds * rates[tier(a.level)]) / 3600)) })
  const originalStars = [...stars.matchAll(/new Sky\("(\w+)",[^\n]+?,\s*(\d+),\s*(\d+),\s*(\d+)\)/g)].map(
    ([, code, level, seconds, xp]) => ({ skill: 'STARGAZING', code, level: +level, seconds: +seconds, xp: +xp }),
  )
  const all = [...aligned, ...originalStars, ...content('practice').actions.map(scaledXp), ...production.actions]
  const times = java('homestead/core/HomesteadServiceTime')
  return active.map(({ code, name, kind }) => {
    const actions =
      kind === 'SERVICE'
        ? integers(times, code).map((seconds, i) => scaledXp({ seconds, level: gates[i], service: true }))
        : all.filter((a) => a.skill === code && a.xp > 0 && a.seconds > 0).sort(compareLevel)
    const quest = weekly.find((q) => q.skill === code)
    if (actions[0]?.level !== 1 || !quest?.target) throw new Error('缺少起步动作或周常 ' + code)
    return { code, name: renamed.get(code) ?? name, actions, quest }
  })
}

function parallelProjects() {
  const { schedule, buildings } = content('buildings')
  const base = Number(extract(java('homestead/HomesteadConst'), /OFFLINE_CAP_HOURS\s*=\s*(\d+)/))
  const extension = sum(buildings.flatMap((b) => b.effects.filter((e) => e.kind === 'OFFLINE_CAP').map((e) => e.hours * b.max_level)))
  const research = [...service.matchAll(/case \d+ -> new WorkCost\(\d+,\s*(\d+),/g)].map((m) => Number(m[1]))
  if (!research.length) throw new Error('请核对研习工期')
  return {
    offlineHours: [base, base + extension],
    buildingDays: sum(schedule.map((s) => s.planningDays + s.buildingDays)),
    researchDays: sum(research),
    ascendDays: sum(integers(service, 'ASCEND_DAYS')),
  }
}

// 工期按动作门槛加长，经验仍用原单件值。普通动作按长期平均效率，服务按同档全成功。
function ratesAt({ actions, quest }, level, bonus) {
  const eligible = actions.filter((a) => a.level <= level)
  const last = eligible.at(-1)
  const rates = (last.service ? [last] : eligible).map((a) => {
    const seconds = workSeconds(a.seconds, a.level)
    const rounds = 3600000 / Math.ceil((seconds * 100000) / (100 + bonus.speed))
    const efficiency = bonus.efficiency + level - 1 + Math.min(level - a.level, 100)
    const reps = a.service ? 1 : 1 + Math.min(400, efficiency) / 100
    return {
      xp: rounds * reps * a.xp * (1 + bonus.xp / 100),
      orders: rounds * (a.inputs?.length ? reps : 1),
    }
  })
  const best = rates.reduce((a, b) => (a.xp >= b.xp ? a : b))
  return { ...best, reward: Math.max(quest.xp, last.xp * quest.target * weeklyBonus) }
}

const careers = jobs()
function train(bonus) {
  return careers.map((job) => ({
    code: job.code,
    name: job.name,
    target: job.quest.target,
    rates: thresholds.map((_, i) => ratesAt(job, i + 1, bonus)),
  }))
}

function gain(job, amount) {
  job.xp += amount
  while (job.level < maxLevel && job.xp >= thresholds[job.level - 1] - 1e-6) {
    job.xp = Math.max(0, job.xp - thresholds[job.level - 1])
    job.level++
  }
}

// 单队列，按职业表顺序冲满一门再换。全领模式先为每门凑周常，实际扣除所需工时。
// 每周最后一次性领，最高等级取发奖前快照。连续期望值忽略跨级尾单和零头。
function simulate(table, dailyHours, weekly) {
  const team = table.map((job) => ({ ...job, hours: 0, level: 1, xp: 0, claims: 0, catchUp: 0 }))
  let weeks = 0
  while (team.some((job) => job.level < maxLevel)) {
    if (++weeks > 100000) throw new Error('工期异常，请核对输入')
    let available = 7 * dailyHours
    for (const job of team) job.orders = 0
    function work(job, goal) {
      while (available > 1e-9 && job.level < maxLevel && job.orders < goal - 1e-8) {
        const rate = job.rates[job.level - 1]
        const hours = Math.min(available, (thresholds[job.level - 1] - job.xp) / rate.xp, (goal - job.orders) / rate.orders)
        available -= hours
        job.hours += hours
        job.orders += hours * rate.orders
        gain(job, hours * rate.xp)
      }
    }
    if (weekly === 'all') for (const job of team) work(job, job.target)
    for (const job of team) work(job, Infinity)
    if (weekly === 'none') continue
    const highest = Math.max(...team.map((job) => job.level))
    for (const job of team) {
      if (job.level === maxLevel || job.orders < job.target - 1e-8) continue
      const gap = highest < catchUpStart ? 0 : Math.min(catchUpCap, highest - job.level)
      const extra = Math.floor((thresholds[job.level - 1] * gap) / catchUpDivisor)
      job.catchUp += extra
      job.claims++
      gain(job, job.rates[job.level - 1].reward + extra)
    }
  }
  const hours = sum(team.map((job) => job.hours))
  return {
    dailyHours,
    weekly,
    hours,
    years: hours / (365 * dailyHours),
    skills: team.map(({ code, name, hours, claims, catchUp }) => ({ code, name, hours, claims, catchUp })),
  }
}

const defaults = { hours: 20, speed: 35, xp: 30, efficiency: 10, weekly: 'focus' }
const assumptions = [
  '每天为有效挂机小时，已扣除漏登和材料空档。按 365 天一年，单队列逐门练满。',
  '各等级取够级动作的最高期望经验时薪。默认增益模拟中阶工具、场地和少量附加效果，另计等级效率。',
  '交易和整备按同档议价和强化全成功计算，观星和琢石按普通工作计算。',
  '周常按每周末领取。focus 领当前达标职业，all 先花工时做完各门周常，none 不领。追赶按领取前等级差。',
  '假设材料、配方、场地和资金就绪。未计额外备料、市场等待、失败、战斗、其他任务经验和跨级零头。',
  '建设、研习、升品单列各跑完一条线的天数，可与练级并行。离线上限只约束普通工作。已开工的服务单按冻结工期和订单量结算。',
]

function report({ hours, weekly, ...bonus }) {
  const table = train(bonus)
  const typical = simulate(table, hours, weekly)
  const variants = [
    ['无加成', { speed: 0, xp: 0, efficiency: 0 }],
    ['高加成', { speed: 80, xp: 65, efficiency: 30 }],
  ]
  const summary = ({ skills, ...total }) => total
  return {
    maxLevel,
    xpPerSkill: sum(thresholds),
    ...parallelProjects(),
    assumptions,
    bonus,
    typical,
    comparisons: [
      ...[12, 24].filter((h) => h !== hours).map((h) => ({ label: '时长对照', bonus, ...summary(simulate(table, h, weekly)) })),
      ...['none', 'focus', 'all']
        .filter((q) => q !== weekly)
        .map((q) => ({ label: '周常对照', bonus, ...summary(simulate(table, hours, q)) })),
      ...variants.map(([label, b]) => ({ label, bonus: b, ...summary(simulate(train(b), hours, weekly)) })),
    ],
  }
}

function print(result) {
  const { maxLevel, xpPerSkill, offlineHours, buildingDays, researchDays, ascendDays, typical, comparisons } = result
  console.log(typical.skills.length + ' 门生活技能  1 → ' + maxLevel + '  每门 ' + xpPerSkill + ' 经验')
  console.log(
    '离线 ' +
      offlineHours.join('–') +
      ' 小时  单场地 ' +
      buildingDays +
      ' 天  研习 ' +
      researchDays +
      ' 天  单件升品 ' +
      ascendDays +
      ' 天',
  )
  console.table(
    [{ label: '本次', ...typical, bonus: result.bonus }, ...comparisons].map((row) => ({
      方案: row.label,
      每天: row.dailyHours,
      周常: row.weekly,
      '速度/经验/效率 %': [row.bonus.speed, row.bonus.xp, row.bonus.efficiency].join('/'),
      工时: Math.round(row.hours),
      年: row.years.toFixed(2),
    })),
  )
  console.table(
    typical.skills.map((job) => ({
      职业: job.name,
      工时: Math.round(job.hours),
      周常次数: job.claims,
      追赶经验: job.catchUp,
    })),
  )
  for (const note of assumptions) console.log(note)
}

function main(args) {
  if (args.includes('--help')) {
    console.log('node scripts/homestead-pace.mjs [--hours=20] [--speed=35] [--xp=30] [--efficiency=10] [--weekly=none|focus|all] [--json]')
    console.log('增益均填百分数。默认值模拟中阶工具、场地及少量附加效果，并非实测玩家分布。')
    return
  }
  const options = { ...defaults }
  for (const arg of args) {
    if (arg === '--json') continue
    const match = /^--(hours|speed|xp|efficiency|weekly)=(.+)$/.exec(arg)
    if (!match) throw new Error('无效选项 ' + arg)
    const [, name, value] = match
    if (name === 'weekly') {
      if (!['none', 'focus', 'all'].includes(value)) throw new Error('周常可选 none、focus、all')
      options.weekly = value
    } else {
      const min = name === 'hours' ? 1 : 0
      const max = name === 'hours' ? 24 : name === 'efficiency' ? 400 : 300
      if (!/^\d+(\.\d{1,2})?$/.test(value) || +value < min || +value > max)
        throw new Error(name + ' 范围 ' + min + '–' + max + '，最多两位小数')
      options[name] = +value
    }
  }
  const result = report(options)
  if (args.includes('--json')) console.log(JSON.stringify(result, null, 2))
  else print(result)
}

main(process.argv.slice(2))
