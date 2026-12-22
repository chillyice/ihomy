import { gearArtwork } from './gearArt'
import { itemArt } from './productionArt'
import { isTieredTool } from './ToolArt'
import { placeArt } from './placeArt'
import { skillArt } from './skillArt'
import { yardPageArt } from './yardPageArt'

// 同一处引用可能指向物品、工具、地点或工作。优先展示实物，没有图时不留空格。
export function referenceIcon({ code, monster, skill }) {
  if (monster) return { kind: 'monster', code: monster }
  if (typeof code === 'string' && code) {
    if (isTieredTool(code) || gearArtwork(code)) return { kind: 'gear', code }
    if (itemArt(code)) return { kind: 'item', code }
    if (placeArt[code]) return { kind: 'place', code }
    if (code === 'DUNGEON') return { kind: 'stat', code: 'ATK' }
    if (code === 'EXPLORE') return { kind: 'explore' }
  }
  const src = skillArt[code] || yardPageArt[code] || skillArt[skill] || yardPageArt[skill]
  return src ? { kind: 'image', src } : null
}
