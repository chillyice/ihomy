import { readFileSync } from 'node:fs'
import { describe, expect, it } from 'vitest'
import { yardLandmarkSvg } from './yardLandmark'

const file = new URL('../../../../../backend/src/main/resources/content/homestead/buildings.json', import.meta.url)
const { buildings } = JSON.parse(readFileSync(file, 'utf8'))

describe('院落分级图', () => {
  it('每座建筑从空地到满级都有独立构图，换颜料不算新一级', () => {
    const seen = new Map()
    for (const { code, max_level: max } of buildings) {
      for (let level = 0; level <= max; level++) {
        const svg = yardLandmarkSvg(code, level, max)
        expect(svg).toContain('viewBox="0 0 160 120"')
        expect(svg).not.toMatch(/<text|NaN|undefined/)
        const scene = svg.split('</defs>')[1]
        expect(seen.get(scene), `${code} ${level} 台阶重复`).toBeUndefined()
        seen.set(scene, `${code} ${level}`)
      }
    }
  })
  it('等级按上限折算，越界时只显示空地或满级', () => {
    const lumber = (level, max) => yardLandmarkSvg('LUMBER_YARD', level, max)
    expect(lumber(-1)).toEqual(lumber(0))
    expect(lumber(4, 8)).toEqual(lumber(5))
    expect(lumber(120)).toEqual(lumber(10))
  })
  it('未知建筑码不会拼进内联图像', () => {
    expect(yardLandmarkSvg('<script/>', 2)).toEqual(yardLandmarkSvg('LUMBER_YARD', 2))
    expect(yardLandmarkSvg('constructor', 2)).toEqual(yardLandmarkSvg('LUMBER_YARD', 2))
  })
})
