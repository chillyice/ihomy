import { describe, it, expect } from 'vitest'
import { dollCount, nextGoal } from './rewards'
import { completeLevel, readYarn, readLevel, storeLevel } from './progress'
import { buildSaveFile, parseSaveFile, applySaveFile } from '../saveFile'

function memory() {
  const data = new Map()
  return {
    get length() {
      return data.size
    },
    key: (i) => Array.from(data.keys())[i],
    setItem: (key, value) => data.set(key, value),
    getItem: (key) => data.get(key) ?? null,
  }
}
describe('箭头出逃的关数', () => {
  it('旧关号升级、重复结算、跨模式累计与存档迁移', () => {
    const s = memory()
    storeLevel(8, 'flat', 6, s)
    expect(completeLevel(8, 'flat', 6, 25, s)).toEqual({ gained: 25, total: 25, saved: true })
    expect(completeLevel(8, 'flat', 6, 25, s).gained).toBe(0)
    expect(completeLevel(8, 'cube', 1, 110, s).total).toBe(135)
    expect(readYarn(81, s)).toBe(0)
    const b = memory()
    applySaveFile(buildSaveFile({ storage: s, memberId: 8 }).file, b, 8)
    expect(readYarn(8, b)).toBe(135)
    expect(readLevel(8, 'flat', b)).toBe(7)
    expect([24, 25, 124, 125, 425].map(dollCount)).toEqual([0, 1, 1, 2, 5])
    expect(nextGoal(135)).toBe(225)
  })
  it('成员和模式互不影响，另一窗口的旧进度不会倒退关数', () => {
    const s = memory()
    expect(storeLevel(8, 'flat', 6, s)).toBe(true)
    storeLevel(8, 'flat', 3, s)
    storeLevel(8, 'cube', 2, s)
    expect(s.length).toBe(2)
    expect(readLevel(8, 'flat', s)).toBe(6)
    expect(readLevel(8, 'cube', s)).toBe(2)
    expect(readLevel(81, 'flat', s)).toBe(1)
    expect(s.getItem(s.key(0))).toBe('6')
  })
  it('游客、损坏或禁用的存储从第 1 关开始', () => {
    const s = memory()
    expect(storeLevel(null, 'flat', 8, s)).toBe(false)
    expect(storeLevel(1, 'flat', 8, null)).toBe(false)
    expect(readLevel(1, 'flat', null)).toBe(1)
    storeLevel(1, 'flat', 3, s)
    for (const text of ['Infinity', '-5', '1.2', '[4]', '0', '9007199254740992']) {
      s.setItem(s.key(0), text)
      expect(readLevel(1, 'flat', s)).toBe(1)
    }
  })
  it('导入导出只带本人成员的关数，原有单机存档仍可用', () => {
    const a = memory(),
      b = memory()
    storeLevel(8, 'flat', 5, a)
    storeLevel(81, 'cube', 9, a)
    a.setItem('ihomy:games:sudoku:v1', '{}')
    const { file, count } = buildSaveFile({ storage: a, memberId: 8 })
    expect(count).toBe(2)
    const raw = JSON.stringify(file)
    expect(parseSaveFile(raw, 81).count).toBe(1)
    expect(parseSaveFile(raw).count).toBe(1)
    const parsed = parseSaveFile(raw, 8)
    expect(applySaveFile(parsed.file, b, 81)).toBe(1)
    expect(readLevel(8, 'flat', b)).toBe(1)
    expect(applySaveFile(parsed.file, b, 8)).toBe(2)
    expect(readLevel(8, 'flat', b)).toBe(5)
    expect(readLevel(81, 'cube', b)).toBe(1)
  })
})
