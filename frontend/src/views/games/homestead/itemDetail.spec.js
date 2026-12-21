import { describe, expect, it } from 'vitest'
import { inspectionFor, trialSlotsFor } from './itemDetail'
import { gearBonusRows, toolBonusRows } from './toolBonuses'

describe('物品详情入口', () => {
  const first = { code: 'IRON_SWORD', id: 41, enhance: 5 }
  const second = { code: 'IRON_SWORD', id: 42, enhance: 2 }
  it('背包与穿戴位保留选中实例和指定位，按物品码查阅多件同名装备不默认操作第一件', () => {
    expect(inspectionFor({ ...second, slot: 'OFF_HAND' }, [first, second])).toMatchObject({ id: 42, slot: 'OFF_HAND', choose: false })
    expect(inspectionFor('IRON_SWORD', [first, second])).toMatchObject({ id: null, choose: true })
    expect(inspectionFor('IRON_SWORD', [first])).toMatchObject({ id: 41, choose: false })
    expect(inspectionFor(second, [first]).id).toBe(42)
  })
  it('普通物品和行囊的数量、操作归属独立，新打开时回到详情', () => {
    expect(inspectionFor({ code: 'SOUP', bag: 'FOOD' }, [])).toMatchObject({ code: 'SOUP', bag: 'FOOD', links: false })
    expect(inspectionFor('SOUP', [])).toMatchObject({ id: null, bag: undefined, links: false })
  })
  it('试穿遵循手位、双手、左右戒与不可试穿的实例限制', () => {
    const slots = ['WEAPON', 'OFF_HAND', 'RING1', 'RING2'].map((code) => ({ code }))
    const weapon = { family: 'WEAPON' }
    expect(trialSlotsFor(weapon, slots)).toEqual(['WEAPON', 'OFF_HAND'])
    expect(trialSlotsFor({ ...weapon, twoHanded: true }, slots)).toEqual(['WEAPON'])
    expect(trialSlotsFor({ ...weapon, offBlocked: true }, slots)).toEqual(['WEAPON'])
    expect(trialSlotsFor({ ...weapon, twoHanded: true, mainBlocked: true }, slots)).toEqual([])
    expect(trialSlotsFor({ family: 'RING' }, slots)).toEqual(['RING1', 'RING2'])
    for (const key of ['wornSlot', 'pending', 'reservedForMerge', 'bagTiers', 'unique'])
      expect(trialSlotsFor({ ...weapon, [key]: true }, slots)).toEqual([])
  })
})
describe('详情中的加成', () => {
  const speed = { kind: 'SPEED', target: 'WOOD', bp: 150 }
  it('合并当前形态与本体，排除非激活形态、已折入战斗属性的词缀、无效项', () => {
    const spec = {
      stance: 'FAST',
      effects: [speed],
      stances: { FAST: { effects: [speed] }, GUARD: { effects: [{ kind: 'XP', bp: 200 }] } },
    }
    expect(gearBonusRows([speed, { ...speed, target: 'COMBAT' }, { kind: 'SAVE', bp: 0 }], spec, [], 'WOOD')).toEqual([
      { code: 'speedBp', bp: 300 },
    ])
  })
  it('同项不同范围分列，宝石与相同范围的词缀合并，离线时长保留小时单位', () => {
    const shared = { ...speed, target: 'ALL' }
    expect(gearBonusRows([speed, shared, { kind: 'OFFLINE_CAP', hours: 2 }], null, [shared], 'WOOD')).toEqual([
      { code: 'speedBp', target: 'WOOD', bp: 150 },
      { code: 'speedBp', bp: 300 },
      { code: 'capHours', bp: 2 },
    ])
  })
  it('工具加冕只叠加一次，分阶段的辅材和磨损守卫保留各自的效果', () => {
    expect(
      toolBonusRows(
        [speed],
        2,
        11000,
        {
          effects: [
            { ...speed, target: 'BREW_MIX' },
            { kind: 'WEAR_GUARD', bp: 200 },
          ],
        },
        120,
      ),
    ).toEqual([
      { code: 'speedBp', bp: 450 },
      { code: 'speedBp', bp: 150, target: 'MIX' },
      { code: 'wearGuard', bp: 200 },
    ])
  })
})
