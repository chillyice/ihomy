import assert from 'node:assert/strict'
import { execFileSync } from 'node:child_process'
import { readFileSync } from 'node:fs'
import { test } from 'node:test'
import { fileURLToPath } from 'node:url'

const script = fileURLToPath(new URL('./homestead-pace.mjs', import.meta.url))
const run = (...args) => JSON.parse(execFileSync(process.execPath, [script, '--json', ...args], { encoding: 'utf8', stdio: 'pipe' }))
const skills = JSON.parse(readFileSync(new URL('../backend/src/main/resources/content/homestead/skills.json', import.meta.url), 'utf8'))
const defaultRun = run()
const { typical, comparisons } = defaultRun

test('只计现役生活职业，单队列逐门练满，项目并行且离线补时不增加每日时长', () => {
  const active = skills.skills.filter((s) => !['DAIRY', 'FISHERY', 'MILL', 'CONVERT', 'SALVAGE'].includes(s.code))
  assert.deepEqual(
    typical.skills.map((job) => job.code),
    [...active.map((s) => s.code), 'STARGAZING', 'GEMCUTTING'],
  )
  assert.equal(defaultRun.maxLevel, skills.max_level)
  assert.equal(
    defaultRun.xpPerSkill,
    skills.xp_to_next.reduce((a, b) => a + b),
  )
  assert.deepEqual(defaultRun.offlineHours, [24, 44])
  assert.deepEqual([defaultRun.buildingDays, defaultRun.researchDays, defaultRun.ascendDays], [240, 171, 41])
  assert.equal(
    typical.hours,
    typical.skills.reduce((total, job) => total + job.hours, 0),
  )
  assert.equal(typical.years, typical.hours / (20 * 365))
  assert.ok(typical.years >= 3 && typical.years <= 5)
})

test('当前职业达标才领取，领先职业无追赶，全面轮换与不领周常形成对照', () => {
  assert.ok(typical.skills[0].claims > 0)
  assert.equal(typical.skills[0].catchUp, 0)
  assert.ok(typical.skills[1].catchUp > 0)
  assert.ok(comparisons.find((row) => row.weekly === 'all').hours < typical.hours)
  assert.ok(comparisons.find((row) => row.weekly === 'none').hours > typical.hours)
  assert.ok(comparisons.find((row) => row.dailyHours === 12).years > typical.years)
  assert.ok(comparisons.find((row) => row.dailyHours === 24).years < typical.years)
})

test('不领周常时工时不随每天时长变化，交易按原单件经验和延长后工期计算', () => {
  const { typical, comparisons } = run('--weekly=none', '--hours=18', '--speed=0', '--xp=0', '--efficiency=0')
  assert.ok(typical.skills.every((job) => !job.claims && !job.catchUp))
  for (const row of comparisons.filter((row) => row.dailyHours !== 18)) {
    assert.ok(Math.abs(row.hours - typical.hours) < 1e-6)
  }
  // 独立检查九档议价。后期满阶仍按第九档结算，等级效率不应重复增加单件经验。
  const gates = [1, 13, 25, 37, 50, 62, 75, 88, 100]
  const unitXp = [16, 26, 45, 70, 270, 1056, 3276, 5760, 10516]
  const duration = [8, 10, 14, 21, 30, 44, 60, 78, 102]
  const expected = skills.xp_to_next.reduce((hours, xp, i) => {
    const t = gates.findLastIndex((level) => level <= i + 1)
    return hours + (xp * duration[t]) / unitXp[t] / 3600
  }, 0)
  assert.ok(Math.abs(typical.skills.find((job) => job.code === 'TRADE').hours - expected) < 1e-6)
})

test('拒绝把离线上限当成每日时长，拒绝无效模式或突破引擎上限的加成', () => {
  for (const arg of ['--hours=44', '--hours=0', '--weekly=free', '--efficiency=401', '--xp=301', '--speed=-1']) {
    assert.throws(() => run(arg), { status: 1 })
  }
})
