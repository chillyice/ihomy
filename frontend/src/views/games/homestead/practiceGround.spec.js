import { describe, expect, it } from 'vitest'
import { correctMove, startDrill } from './practiceGround'
import { practiceMessages } from './practiceMessages'
import { trainingPlots } from './trainingPeak'

describe('practice on the peak', () => {
  it.each(Object.keys(trainingPlots))('gives %s a playable drill at every building level', (code) => {
    const { moves, keys } = startDrill(code)
    expect(moves.length).toBeGreaterThan(2)
    for (const locale of Object.values(practiceMessages)) {
      expect(locale.instruments[code]).toHaveLength(10)
      expect(locale[code]).toBeTruthy()
      for (const key of keys || []) expect(locale[key]).toBeTruthy()
    }
    for (const [i, move] of moves.entries()) {
      if (keys) {
        expect(move).not.toBe(moves[i - 1])
        expect(keys.filter((_, n) => correctMove(code, move, n))).toHaveLength(1)
      } else {
        expect(correctMove(code, move, move)).toBe(true)
        expect(correctMove(code, move, move + 10)).toBe(true)
        expect(correctMove(code, move, move - 11)).toBe(false)
      }
    }
  })
  it('distinguishes a mirror guard from a direct hit', () => {
    expect(correctMove('MELEE', 0, 2)).toBe(true)
    expect(correctMove('MELEE', 1, 1)).toBe(true)
    expect(correctMove('ATTACK', 0, 2)).toBe(false)
    expect(correctMove('ATTACK', 0, 0)).toBe(true)
  })
  it('starts on any element and completes a full creation cycle', () => {
    const { moves, keys } = startDrill('MAGIC', () => 0.9)
    expect(moves.map((n) => keys[n])).toEqual(['water', 'wood', 'fire', 'earth', 'metal'])
  })
})
