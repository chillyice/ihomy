import { computed, inject } from 'vue'
import { keyedDraw, materialSeed } from '@/utils/warmMaterials'
import { WARM_HOLIDAY_KEY } from './useWarmHoliday'

// 新贴纸横排四格，圣诞节保留原来的 4 列 × 3 行。
const stickers = ['main', 'second', 'third', 'fourth']
const christmas = ['stocking', 'cane', 'star', 'pine', 'gingerbread', 'green', 'parcel', 'mitten', 'tree', 'red', 'horse', 'cocoa']

// 每个区域单独洗牌，同一轮不重复。长列表每三张随机留一张素纸，第一张始终有装饰。
export function warmOrnaments(rows, group, sparse = false, seed = materialSeed, holiday = 'christmas') {
  const shuffle = (items, area) =>
    items
      .map((name) => ({ name, rank: keyedDraw(seed, `${holiday}:${area}:${name}`) }))
      .sort((a, b) => a.rank - b.rank)
      .map(({ name }) => name)
  // 侧栏四个分组最多用三件，正文先用其余图案，再轮到侧栏的图案。
  const sidebar = shuffle(holiday === 'christmas' ? christmas : stickers, 'sidebar')
  // 主图案已在问候语旁，首张卡片优先放另一件。
  if (sidebar[3] === 'main') [sidebar[2], sidebar[3]] = [sidebar[3], sidebar[2]]
  const order = group === 'sidebar' ? sidebar : [...shuffle(sidebar.slice(3), group), ...sidebar.slice(0, 3)]
  const result = new Map()
  let gap
  for (const [i, row] of rows.entries()) {
    if (sparse && i % 3 === 0) {
      const draw = keyedDraw(seed, `${holiday}:${group}:gap:${i}`)
      gap = i + (i === 0 ? 1 + Math.floor(draw * 2) : Math.floor(draw * 3))
    }
    if (i !== gap) result.set(row, order[result.size % order.length])
  }
  return result
}

// 按筛选、排序前的原始条目分配，视图用同一对象取回，翻页和渲染不消耗随机数。
export function useWarmOrnaments(rows, group, sparse = false) {
  const holiday = inject(WARM_HOLIDAY_KEY, null)
  return computed(() => (holiday?.value ? warmOrnaments(rows.value, group, sparse, materialSeed, holiday.value) : null))
}
