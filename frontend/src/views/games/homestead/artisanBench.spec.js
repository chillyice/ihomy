import { describe, it, expect } from 'vitest'
import { prepareBench, workBench, benchCue, doses } from './artisanBench'
import { artisanMessages } from './artisanMessages'

function expectFinished(game) {
  expect(game.done).toBe(true)
  expect(benchCue(game)).toBe('finish')
  for (const action of ['pick', 'fit', 'sew', 'cool', 'hammer', 'pump', 'quench', 'dose', 'seal', 'undo']) {
    expect(workBench(game, action, 0)).toBe(game)
  }
}

describe('手工场地', () => {
  it('木榫按形状配对，用过的卯口不能重复计数', () => {
    let game = prepareBench('CRAFT')
    expect(benchCue(workBench(game, 'fit', 0))).toBe('pickFirst')
    expect(game.pieces[0]).not.toBe(0)
    game = workBench(game, 'pick', 0)
    game = workBench(game, 'fit', 0)
    expect(benchCue(game)).toBe('wrongJoint')
    expect(game.step).toBe(0)
    for (const [index, slot] of game.pieces.entries()) {
      game = workBench(game, 'pick', index)
      game = workBench(game, 'fit', slot)
      expect(workBench(game, 'fit', slot)).toBe(game)
      expect(workBench(game, 'pick', index)).toBe(game)
      expect(game.step).toBe(index + 1)
    }
    expectFinished(game)
  })

  it('针眼按本轮方向逐个穿过，走错针不前进', () => {
    const first = prepareBench('SEWING', 1, 1)
    let game = prepareBench('SEWING', 1, 2)
    expect(first.holes).not.toEqual(game.holes)
    expect(new Set(game.holes).size).toBe(8)
    for (const [i, n] of game.holes.entries()) {
      game = workBench(game, 'sew', (n + 1) % 8)
      expect(benchCue(game)).toBe('wrongHole')
      expect(game.step).toBe(i)
      game = workBench(game, 'sew', n)
    }
    expectFinished(game)
  })

  it('锻造必须保持炉温并命中锤点，最后才可淬火', () => {
    let game = prepareBench('SMITH')
    expect(workBench(game, 'quench')).toBe(game)
    game = workBench(game, 'pump')
    game = workBench(game, 'cool')
    expect(game.heat).toBe(35)
    game = workBench(game, 'hammer', game.strikes[0])
    expect(benchCue(game)).toBe('tooCold')
    game = workBench(game, 'pump')
    game = workBench(game, 'hammer', (game.strikes[0] + 1) % 3)
    expect(benchCue(game)).toBe('missStrike')
    expect(game.step).toBe(0)
    for (const n of game.strikes) {
      game = workBench(game, 'pump')
      expect(game.heat).toBeLessThanOrEqual(100)
      const heat = game.heat
      game = workBench(game, 'hammer', n)
      expect(game.heat).toBe(heat - 15)
    }
    expect(benchCue(game)).toBe('temper')
    expect(game.done).toBe(false)
    expectFinished(workBench(game, 'quench'))
  })

  it('药材超重时可撤一个剂量，秤平后才能合炉', () => {
    let game = prepareBench('ALCHEMY', 1, 0)
    expect(game.target).toBe(12)
    expect(workBench(game, 'seal')).toBe(game)
    for (let i = 0; i < 3; i++) game = workBench(game, 'dose', 2)
    expect(benchCue(game)).toBe('over')
    expect(workBench(game, 'seal')).toBe(game)
    expect(workBench(game, 'dose', 0)).toBe(game)
    game = workBench(game, 'undo')
    expect(game.weight).toBe(10)
    game = workBench(workBench(game, 'dose', 0), 'dose', 0)
    expect(benchCue(game)).toBe('seal')
    expectFinished(workBench(game, 'seal'))
  })

  it('各档次的剂量目标均可达成', () => {
    for (let tier = 1; tier <= 9; tier++) {
      let game = prepareBench('ALCHEMY', tier, 3)
      for (let i = doses.length - 1; i >= 0; i--) {
        const count = Math.floor((game.target - game.weight) / doses[i])
        for (let n = 0; n < count; n++) game = workBench(game, 'dose', i)
      }
      expectFinished(workBench(game, 'seal'))
    }
  })

  it('中英文操作说明均覆盖所有提示', () => {
    expect(Object.keys(artisanMessages.en).sort()).toEqual(Object.keys(artisanMessages.zh).sort())
  })
})
