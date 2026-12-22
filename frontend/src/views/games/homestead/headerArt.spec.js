import { describe, expect, it } from 'vitest'
import { journeys, yardPages } from '@/utils/games/homesteadNavigation.js'
import { headerArt } from './headerArt'
import { skillArt } from './skillArt'

describe('独立页头', () => {
  it('各主页面、手艺和服务都有自己的画稿', () => {
    const panes = ['VILLAGE', ...Object.keys(yardPages), ...Object.keys(journeys), 'DUNGEON', 'EXPLORE']
    const work = Object.keys(skillArt).filter((key) => !['TRADE', 'CONVERT', 'ENHANCE', 'SALVAGE'].includes(key))
    const images = [
      ...panes.map((key) => headerArt(key)),
      ...work.map((key) => headerArt('WORK', key)),
      ...['TRADE', 'CONVERT'].map((mode) => headerArt('TRADE', 'WOOD', mode)),
      ...['enhance', 'salvage'].map((mode) => headerArt('ENHANCE', 'WOOD', 'TRADE', mode)),
    ]
    for (const image of images) expect(image).toMatch(/\.webp|^data:image\/webp/)
    expect(new Set(images).size).toBe(images.length)
    expect(headerArt('WORK', 'constructor')).toBeUndefined()
  })
})
