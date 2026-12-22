import { readFileSync } from 'node:fs'
import { describe, expect, it } from 'vitest'
import { createI18n } from 'vue-i18n'
import zh from '@/i18n/zh-CN'
import en from '@/i18n/en'
import { carriedMeal, firstAid, gatheringExtra, matchesMeal, mealDescription } from './homesteadMeals'
import { workSections } from './homesteadWorkList'

it('九档食饮按实际成品分类，中英文均显示有效数值，急用品跳过时长', () => {
  const file = new URL('../../../../backend/src/main/resources/content/homestead/production-v2.json', import.meta.url)
  const { items, actions } = JSON.parse(readFileSync(file, 'utf8'))
  const byCode = new Map(items.map((item) => [item.code, item]))
  const kinds = ['GATHER_PROCESS', 'EFFICIENCY', 'REGEN_HP', 'RESTORE_MP', 'REGEN_MP']
  const rows = actions
    .map((action) => ({ level: action.level, product: byCode.get(action.yields?.[0]?.item) }))
    .filter((row) => kinds.includes(row.product?.buff?.kind))
  const groups = workSections(rows)
  expect(groups.map((group) => group.stage).sort()).toEqual([...kinds].sort())
  for (const group of groups) expect(new Set(group.rows.map((row) => row.level)).size).toBe(9)
  for (const locale of ['zh-CN', 'en']) {
    const { t } = createI18n({ legacy: false, locale, messages: { 'zh-CN': zh, en } }).global
    for (const { product } of rows) {
      const { kind, bp, minutes } = product.buff
      const text = mealDescription(product.buff, t, (key) => t('games.homestead.effectTarget.' + key))
      expect(text).not.toContain('games.homestead')
      if (kind === 'RESTORE_MP') {
        expect(product.carry).toBe(true)
        expect(text).toContain(bp + (locale === 'en' ? ' MP' : ' 点法力'))
        expect(text).not.toContain('0 min')
        expect(text).not.toContain('0 分钟')
      } else {
        expect(text).toContain(bp / 100 + '%')
        expect(text).toContain(minutes + (locale === 'en' ? ' min' : ' 分钟'))
      }
    }
  }
})

describe('食饮说明与生效范围', () => {
  const describeBuff = (kind, target = 'COMBAT', active = false, locale = 'zh-CN') => {
    const { t } = createI18n({ legacy: false, locale, messages: { 'zh-CN': zh, en } }).global
    const bp = kind === 'RESTORE_MP' ? 16 : kind === 'REGEN_MP' ? 26 : 425
    return mealDescription({ kind, target, bp, minutes: 32 }, t, (key) => t('games.homestead.effectTarget.' + key), active)
  }
  it('急救与急饮不显示旧的增益时长，战中持续恢复按每秒显示', () => {
    expect(describeBuff('HEAL')).toContain('立即回复生命上限的 4.25%')
    expect(describeBuff('HEAL')).not.toContain('32 分钟')
    expect(describeBuff('RESTORE_MP')).toContain('装入水囊')
    expect(describeBuff('RESTORE_MP')).toContain('每波最多 2 份')
    expect(describeBuff('RESTORE_MP')).toContain('回复 16 点法力，本次冷却 −10%')
    expect(carriedMeal({ kind: 'RESTORE_MP', bp: 16 }, 1500).bp).toBe(18)
    expect(describeBuff('REGEN_HP')).toContain('战斗 · 每秒回复生命上限的 4.25% · 每份 32 分钟')
    expect(describeBuff('REGEN_MP', 'COMBAT', true)).toBe('战斗 · 每秒回复法力上限的 0.26%，技能前摇 −2.6%（最多 10%）')
  })
  it('制作效率限定加工和精炼，每次额外获得份额且同样耗料', () => {
    const buff = { kind: 'EFFICIENCY', target: 'WORKSHOP' }
    expect(matchesMeal(buff, 'COOK', 'PROCESS')).toBe(true)
    expect(matchesMeal(buff, 'ALCHEMY', 'REFINE')).toBe(true)
    expect(matchesMeal(buff, 'GEAR', 'SERVICE')).toBe(false)
    expect(matchesMeal(buff, 'FISHING', 'GATHER')).toBe(false)
    expect(matchesMeal(buff, 'HUNT', 'COMBAT')).toBe(false)
    expect(matchesMeal({ target: 'COOK' }, 'COOK', 'PROCESS')).toBe(true)
    expect(matchesMeal({ target: 'ALL' }, 'WOOD', 'GATHER')).toBe(true)
    expect(describeBuff('EFFICIENCY', 'WORKSHOP')).toContain('额外份同样耗材')
    expect(describeBuff('SPEED', 'GATHER')).toBe('采集 · 速度 +4.25% · 每份 32 分钟')
  })
  it('中英共用同一组效果，行囊增幅向下取整且不改目录', () => {
    const base = { kind: 'GATHER_PROCESS', target: 'GATHER', bp: 425 }
    expect(carriedMeal(base, 1234).bp).toBe(477)
    expect(base.bp).toBe(425)
    expect(carriedMeal(null, 1234)).toBeNull()
    for (const kind of ['HEAL', 'RESTORE_MP', 'REGEN_HP', 'REGEN_MP', 'GATHER_PROCESS', 'EFFICIENCY']) {
      const target = kind === 'GATHER_PROCESS' ? 'GATHER' : kind === 'EFFICIENCY' ? 'WORKSHOP' : 'COMBAT'
      const amount = kind === 'RESTORE_MP' ? '16 MP' : kind === 'REGEN_MP' ? '0.26%' : '4.25%'
      expect(describeBuff(kind, target, false, 'en')).toContain(amount)
    }
  })
  it('按服务端指定的单次概率展示顺手加工，不乘多收或效率，不臆测无加成的工作', () => {
    const preview = { gatherBonus: { item: 'PLANK', qty: 1, chancePpm: 48200 }, yieldBp: 800, efficiencyBp: 10000 }
    expect(gatheringExtra(preview)).toEqual({ item: 'PLANK', qty: 1, percent: 4.82 })
    expect(gatheringExtra({ gatherBonus: { ...preview.gatherBonus, chancePpm: 0 } })).toBeNull()
    expect(gatheringExtra(null)).toBeNull()
  })
  it('手动急救按服务端时间判断休养和冷却，满血时不能使用', () => {
    const campaign = { hp: 0, maxHp: 120, reviveHp: 48, reviveAt: 2000, healReadyAt: 3000 }
    expect(firstAid(campaign, 1500)).toEqual({ block: 'rest', wait: 500 })
    expect(firstAid(campaign, 2000)).toEqual({ block: 'cooldown', wait: 1000 })
    expect(firstAid(campaign, 3000)).toEqual({ hp: 48, maxHp: 120 })
    expect(firstAid({ hp: 120, maxHp: 120 }, 3000)).toEqual({ block: 'full' })
  })
})

it('不能装入食盒的治疗用品只显示手动急救，不承诺随身触发', () => {
  const { t } = createI18n({ legacy: false, locale: 'zh-CN', messages: { 'zh-CN': zh } }).global
  const buff = { kind: 'HEAL', target: 'COMBAT', bp: 390, minutes: 15 }
  expect(mealDescription(buff, t, () => '战斗', false, false)).toBe('立即回复生命上限的 3.9% · 冷却 5 秒')
})
