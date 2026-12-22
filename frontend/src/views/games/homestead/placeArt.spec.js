import { readFileSync } from 'node:fs'
import { describe, expect, it } from 'vitest'
import { placeArt } from './placeArt'

const load = (file) =>
  JSON.parse(readFileSync(new URL('../../../../../backend/src/main/resources/content/homestead/' + file, import.meta.url), 'utf8'))
const codes = (rows) => rows.map((row) => row.code)
/** 已下线三场地(狩猎小屋/瞭望台/祭坛)的美术位保留,免得以后想复用还要重画 */
const KEPT_ASSETS = ['HUNTING_LODGE', 'WATCHTOWER', 'ALTAR']
/** 第四轮新增场地暂未绘图,场地页退到 emoji 图标;画好后从这里移除并补进 courtyards 表 */
const NO_ART = ['MILL_HOUSE', 'FISHERY_SHED', 'CONVERT_STAND', 'TRADE_OFFICE', 'QUENCH_ROOM', 'ACADEMY']
/** 1 级工坊摆件(group=DECOR)按设计只走 emoji 占位,不占图集 */
const isDecor = (row) => row.group === 'DECOR'

describe('homestead place and combat attribute illustrations', () => {
  it('covers the gathering, expedition, battle, yard and attribute catalogs', () => {
    const regions = load('monsters.json')
      .monsters.filter((row) => row.code.includes('_BOSS_'))
      .map((row) => row.code.replace('_BOSS_', '_'))
    const expected = [
      ...codes(load('zones.json').zones),
      ...codes(load('expeditions.json').regions),
      ...regions,
      ...regions.map((code) => code + '_DEEP'),
      ...load('buildings.json')
        .buildings.filter((row) => !isDecor(row))
        .map((row) => row.code)
        .filter((code) => !NO_ART.includes(code)),
      ...codes(load('professions.json')),
      ...KEPT_ASSETS,
    ]
    // 七维场地与七维职业共用同一组码,去重后按唯一键比对
    expect(Object.keys(placeArt).sort()).toEqual([...new Set(expected)].sort())
  })

  it('gives every entry a distinct cell in a 4 by 4 sheet', () => {
    const cells = new Set()
    const offsets = [0, 100 / 3, 200 / 3, 100].map((n) => n + '%')
    for (const [code, { src, position }] of Object.entries(placeArt)) {
      expect(src, code).toBeTruthy()
      expect(
        position.split(' ').every((offset) => offsets.includes(offset)),
        code,
      ).toBe(true)
      const cell = src + ' ' + position
      expect(cells.has(cell), code).toBe(false)
      cells.add(cell)
    }
  })
})
