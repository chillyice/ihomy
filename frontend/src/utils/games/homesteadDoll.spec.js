import { describe, expect, it } from 'vitest'
import { DOLL_CARRY, DOLL_SLOTS } from './homesteadDoll'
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
