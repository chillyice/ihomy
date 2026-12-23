import { it, expect } from 'vitest'
import { readFileSync, existsSync } from 'node:fs'
import { cycles, actorFrames } from './actorMotion'
it('assigns every production skill and legacy recipe an explicit motion', () => {
  for (const name of ['actions', 'production-v2']) {
    const data = JSON.parse(
      readFileSync(new URL('../../../../../backend/src/main/resources/content/homestead/' + name + '.json', import.meta.url), 'utf8'),
    )
    for (const key of new Set(data.actions.map((row) => row.skill))) expect(cycles[key], key).toBeDefined()
  }
})
it('keeps sprite cells inside their source and supplies all artwork', () => {
  for (const key of Object.keys(cycles)) {
    const { sheet, positions, ms } = actorFrames(key)
    expect(existsSync(new URL('../../../assets/games/homestead/atlas/motion-' + sheet + '.webp', import.meta.url))).toBe(true)
    expect(ms).toBeGreaterThan(0)
    expect(positions).toHaveLength(4)
    for (const pos of positions)
      for (const axis of pos.split(' ')) {
        expect(parseFloat(axis)).toBeGreaterThanOrEqual(0)
        expect(parseFloat(axis)).toBeLessThanOrEqual(100)
      }
  }
})
it('lowers the same hand after greeting and stays neutral on unknown jobs', () => {
  expect(actorFrames('greeting').positions).toEqual(['0% 0%', '100% 0%', '0% 100%', '100% 0%'])
  expect(actorFrames('unknown').sheet).toBe('idle')
})
