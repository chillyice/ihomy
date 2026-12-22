import { describe, expect, it } from 'vitest'
import { DOLL_CARRY, DOLL_SLOTS, groupGearByCategory, inventoryTile, offhandIcon } from './homesteadDoll'
import { slotFamily } from './homestead'

// 与后端 HomesteadConst.GEAR_SLOTS 同口径:后端加格时这里必须一起加,
// 否则纸娃娃会漏格(主手在存储里仍叫 WEAPON,界面按 MAIN_HAND 展示)。
const BACKEND_GEAR_SLOTS = [
  'HEAD',
  'NECK',
  'SHOULDER',
  'BODY',
  'CLOAK',
  'WRIST',
  'HANDS',
  'WAIST',
  'FEET',
  'RING_A',
  'RING_B',
  'CHARM',
  'WEAPON',
  'OFF_HAND',
]

describe('homesteadDoll 纸娃娃布局', () => {
  it('副手工具图标按手艺区分，未知编码回退工具箱', () => {
    expect(offhandIcon('OFF_GATHER')).toBe('🧺')
    expect(offhandIcon('OFF_PROCESS')).toBe('🥣')
    expect(offhandIcon('OFF_SERVICE')).toBe('🛠️')
    expect(offhandIcon('SOMETHING_ELSE')).toBe('🛠️')
  })

  it('库存按大类排成独立的组，跳过空组，保留同类原顺序和未识别家族', () => {
    const rows = ['RING', 'HEAD', 'WEAPON', 'TASK_BADGE', 'CHARM', 'SKIN', 'BOX', 'NEW', 'WRIST', 'TASK_BRACER'].map((family) => ({
      family,
    }))
    expect(groupGearByCategory(rows)).toEqual([
      ['weapon', [rows[2]]],
      ['armor', [rows[1], rows[8]]],
      ['accessory', [rows[0], rows[4]]],
      ['bag', [rows[5], rows[6]]],
      ['quest', [rows[3], rows[9]]],
      ['other', [rows[7]]],
    ])
    expect(groupGearByCategory([])).toEqual([])
  })

  it('筛选后同类的不同部位、不同工作线不再拆组', () => {
    const rows = [
      { family: 'HEAD', line: 'COOKING' },
      { family: 'HEAD' },
      { family: 'HEAD', line: 'ALCHEMY' },
      { family: 'BODY', line: 'SEWING' },
    ]
    expect(groupGearByCategory(rows)).toEqual([['armor', rows]])
  })

  it('物品栏与装备页保留同名实例、强化值、穿戴状态及工具和行囊的正确阶位', () => {
    const sword = { code: 'IRON_SWORD', name: '铁剑', tier: 5 }
    expect(inventoryTile({ ...sword, id: 1, enhance: 3, wornSlot: 'WEAPON' })).toMatchObject({
      key: 'GEAR:1',
      id: 1,
      name: '铁剑',
      enhance: 3,
      tier: 5,
      badge: null,
      wornSlot: 'WEAPON',
    })
    expect(inventoryTile({ ...sword, id: 2, enhance: 0 })).toMatchObject({
      key: 'GEAR:2',
      id: 2,
      name: '铁剑',
      enhance: 0,
      tier: 5,
      badge: null,
    })
    expect(inventoryTile({ code: 'OFF_GATHER', rank: 2, qty: 3 })).toMatchObject({
      key: 'TOOL:OFF_GATHER',
      tier: 2,
      badge: '3',
      enhance: 0,
    })
    expect(inventoryTile({ code: 'LUNCHBOX', id: 10, tier: 1, carryTier: 4, enhance: 2 })).toMatchObject({
      tier: 4,
      badge: null,
      enhance: 2,
    })
    expect(inventoryTile({ code: 'T_WOOD', name: '铁伐斧', tier: 4, enhance: 5 })).toMatchObject({
      key: 'TOOL:T_WOOD',
      name: '铁伐斧',
      enhance: 5,
      tier: 4,
      badge: null,
    })
  })

  it('14 格与后端 GEAR_SLOTS 一一对应且不重复', () => {
    const codes = DOLL_SLOTS.map((slot) => slot.code)
    expect(new Set(codes).size).toBe(codes.length)
    expect([...codes].sort()).toEqual([...BACKEND_GEAR_SLOTS].sort())
  })

  it('人体部位、手位和右侧饰品各占一个固定方格', () => {
    const board = Array.from({ length: 4 }, () => Array(4).fill(null))
    for (const { row, col, code } of DOLL_SLOTS) {
      expect(board[row - 1][col - 1]).toBeNull()
      board[row - 1][col - 1] = code
    }
    expect(board).toEqual([
      ['CLOAK', 'HEAD', 'SHOULDER', 'NECK'],
      ['WEAPON', 'BODY', 'OFF_HAND', 'RING_A'],
      ['HANDS', 'WAIST', 'WRIST', 'RING_B'],
      [null, 'FEET', null, 'CHARM'],
    ])
  })

  it('每格都能落到一个蓝本家族:戒指两格同族、主手副手同族', () => {
    const families = DOLL_SLOTS.map((slot) => slotFamily(slot.code))
    expect(families.filter((family) => family === 'RING')).toHaveLength(2)
    expect(families.filter((family) => family === 'WEAPON')).toHaveLength(2)
    expect(new Set(families).size).toBe(12)
  })

  it('随身行囊两槽与穿戴格不重叠', () => {
    expect(DOLL_CARRY.map(({ bag }) => bag)).toEqual(['FOOD', 'DRINK'])
    const positions = [...DOLL_SLOTS, ...DOLL_CARRY].map(({ row, col }) => row + '/' + col)
    expect(new Set(positions).size).toBe(16)
  })
})
