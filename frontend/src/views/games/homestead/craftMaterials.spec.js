import { describe, expect, it } from 'vitest'
import { craftLines, onlyMaterial, selectedMaterial } from './craftMaterials'

describe('辅材单选', () => {
  const wood = { item: 'PINE_TWIG', line: 'A', tier: 1 }
  const mulberry = { item: 'MULBERRY_BRANCH', line: 'B', tier: 1 }
  const elm = { item: 'ELM', line: 'A', tier: 4 }
  it('首斧的两条线在同一工位，每次提交仅包含一种辅材', () => {
    const lines = craftLines({ structure: [wood, mulberry], process: [] }, wood.item)
    expect(lines.map((line) => line.active)).toEqual([true, false])
    expect(onlyMaterial(lines[1].picked)).toEqual({ structure: 'MULBERRY_BRANCH' })
  })
  it('跨工位单选，同线高低阶可替换，已选低阶保持不变', () => {
    const options = { structure: [wood, elm], process: [mulberry] }
    const [a, b] = craftLines(options, selectedMaterial({ selections: { structure: wood.item } }))
    expect(a.picked.item).toBe(wood.item)
    expect(a.materials.map((row) => row.tier)).toEqual([4, 1])
    expect(onlyMaterial(b.picked)).toEqual({ process: mulberry.item })
    expect(craftLines(options, mulberry.item)[0].picked.item).toBe(elm.item)
    expect(options.structure).toEqual([wood, elm])
  })
  it('不开放辅材的专属图样不添加选项，不推测旧存档的配方', () => {
    expect(craftLines({})).toEqual([])
    expect(selectedMaterial(null)).toBe('')
    expect(selectedMaterial({ selections: { process: wood.item } })).toBe(wood.item)
  })
})
