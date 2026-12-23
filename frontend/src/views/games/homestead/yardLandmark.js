import { isTraining, practiceDepth } from './trainingPeak'
// 每幅场所图按顺序收纳该行当的物料和四种建筑形态。围栏、工具与货物随级别逐项添置。
const stock = import.meta.glob('../../../assets/games/homestead/growth/*.webp', { eager: true, import: 'default', query: '?url' })
const pictures = Object.fromEntries(Object.entries(stock).map(([path, src]) => [path.split('/').pop().replace('.webp', ''), src]))
const decor = [
  'WOOD',
  'FORAGE',
  'FISHING',
  'STONE',
  'RANCH',
  'FARM',
  'COOKING',
  'BREWING',
  'DAIRY',
  'FISHERY',
  'MILL',
  'SEWING',
  'CRAFT',
  'ALCHEMY',
  'SMITH',
  'SALVAGE',
  'CONVERT',
  'TRADE',
  'ENHANCE',
]
export const hasArt = (code) => Object.hasOwn(pictures, code)
export function sprite(code, index, columns = 5, rows = 1) {
  const x = ((index % columns) * 100) / (columns - 1)
  const y = rows === 1 ? 0 : (Math.floor(index / columns) * 100) / (rows - 1)
  return {
    backgroundImage: 'url("' + pictures[code] + '")',
    backgroundSize: columns * 100 + '% ' + rows * 100 + '%',
    backgroundPosition: x + '% ' + y + '%',
    backgroundRepeat: 'no-repeat',
  }
}

export function yardLayers(code, level) {
  if (code.startsWith('DECOR_')) {
    const i = decor.indexOf(code.slice(6))
    return i < 0 ? [] : [{ position: level ? 'placed' : 'planned', style: sprite('DECOR', i, 5, 5) }]
  }
  if (!hasArt(code)) return []
  // 练武器具各有十幅独立画稿。尚未置办时，淡显第一幅作为预告。
  if (isTraining(code))
    return [
      {
        position: level ? 'practice' : 'practice planned',
        style: { ...sprite(code, Math.max(0, level - 1), 5, 2), transform: 'scaleY(' + practiceDepth(code, level) + ')' },
      },
    ]
  const academy = code === 'ACADEMY'
  const stage = academy ? Math.min(4, Math.ceil(level / 2)) : Math.ceil(level / 3)
  const supplies = academy ? sprite(code, 4, 4, 4) : sprite(code, 0)
  const layers = []
  function add(position, style) {
    layers.push({ position, style })
  }
  if (level === 0) {
    add('lot', sprite('EXTRAS', 4, 4, 2))
    add('supply', supplies)
    return layers
  }
  add('building size-' + stage, academy ? sprite(code, stage - 1, 4, 4) : sprite(code, stage))
  if (academy ? level % 2 === 0 : level >= 2) add('stock', supplies)
  if (level >= 3) add('rail', sprite('EXTRAS', level >= 9 ? 7 : level >= 6 ? 6 : 4, 4, 2))
  if (level >= 5) add('side', sprite('DECOR', level >= 8 ? 23 : 20, 5, 5))
  if (level >= 8) add('cart', sprite('EXTRAS', 1, 4, 2))
  return layers
}
