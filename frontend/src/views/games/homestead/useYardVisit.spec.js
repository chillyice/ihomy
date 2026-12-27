import { readFileSync } from 'node:fs'
import { nextTick, reactive } from 'vue'
import { describe, expect, it } from 'vitest'
import { districts } from './yardMap'
import { useYardVisit } from './useYardVisit'

const file = new URL('../../../../../backend/src/main/resources/content/homestead/buildings.json', import.meta.url)
const { buildings } = JSON.parse(readFileSync(file, 'utf8'))
function setup(initialCode) {
  const props = reactive({
    initialCode,
    buildingRows: buildings.map(({ code, skill, group, max_level }) => ({
      code,
      skill,
      group: group || 'YARD',
      maxLevel: max_level,
      level: 0,
    })),
  })
  const row = (code) => props.buildingRows.find((r) => r.code === code)
  return { props, row, ...useYardVisit(props) }
}

describe('营建场地', () => {
  it('所有摆件都走进所属场地，各区前后移动不会串区', () => {
    const { props, pick, move, nearby, site, entry, partner } = setup()
    for (const row of props.buildingRows) {
      pick(row.code)
      const house = row.group === 'DECOR' ? partner.value : row
      expect(house.group).toBe('YARD')
      expect(site.value.row).toBe(house)
      expect(entry.value).toBe('place:' + house.code)
    }
    for (const district of districts) {
      pick(district.codes[0])
      expect(nearby.value.map((row) => row.code)).toEqual(district.codes)
      move(-1)
      expect(site.value.code).toBe(district.codes.at(-1))
      move(1)
      expect(site.value.code).toBe(district.codes[0])
    }
  })
  it('从材料追踪返回时定位目标，试看的等级不影响实际建筑', async () => {
    const { props, site, preview, selected, level, isDecor, partner } = setup('WORKSHOP')
    preview.value = 9
    expect(level.value).toBe(9)
    expect(site.value.row.level).toBe(0)
    props.initialCode = partner.value.code
    await nextTick()
    expect(isDecor.value).toBe(true)
    expect(level.value).toBe(0)
    expect(site.value.code).toBe('WORKSHOP')
    props.initialCode = 'ATTACK'
    await nextTick()
    expect(selected.value.code).toBe('ATTACK')
    preview.value = 8
    selected.value.level = 1
    await nextTick()
    expect(level.value).toBe(1)
  })
  it('可营建包括替代材料和摆件，开建或完工不跳到别处', async () => {
    const { row, partner, selected, filter, visible, applyFilter, move, pick } = setup('WORKSHOP')
    const decor = partner.value
    decor.alternate = { ok: true }
    row('DYE_WORKS').ok = true
    row('WELL').phase = 'planning'
    applyFilter('ready')
    expect([...visible.value].sort()).toEqual([decor.code, 'DYE_WORKS'].sort())
    expect(selected.value).toBe(decor)
    move(1)
    expect(selected.value.code).toBe('DYE_WORKS')
    row('DYE_WORKS').ok = false
    row('DYE_WORKS').phase = 'constructing'
    await nextTick()
    expect(filter.value).toBe('all')
    expect(selected.value.code).toBe('DYE_WORKS')
    applyFilter('working')
    expect(visible.value.size).toBe(2)
    row('DYE_WORKS').phase = undefined
    await nextTick()
    expect(selected.value.code).toBe('DYE_WORKS')
    expect(filter.value).toBe('all')
    applyFilter('working')
    expect(selected.value.code).toBe('WELL')
    pick('GRANARY')
    expect(filter.value).toBe('all')
    expect(selected.value.code).toBe('GRANARY')
  })
})
