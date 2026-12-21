import { gearArtwork } from './gearArt'
import { itemArt } from './productionArt'
import { isTieredTool } from './ToolArt'
import { placeArt } from './placeArt'
import { skillArt } from './skillArt'
import { yardPageArt } from './yardPageArt'

// 两处商店共用三档箱匣插图，不把箱子可能开出的东西当作奖品预告。
const boxes = {
  CHEST_WOOD: 'WOODEN_BOX',
  CHEST_IRON: 'MECHANISM_BOX',
  CHEST_SECRET: 'MASTER_WORK_BOX',
  QEX_COMMON_PACK: 'WOODEN_BOX',
  QEX_FINE_PACK: 'MECHANISM_BOX',
  QEX_PACK: 'MASTER_WORK_BOX',
}

// 同一处引用可能指向物品、工具、地点或工作。优先展示实物，没有图时不留空格。
export function referenceIcon({ code, monster, skill }) {
  if (monster) return { kind: 'monster', code: monster }
  if (typeof code === 'string' && code) {
    if (isTieredTool(code) || gearArtwork(code)) return { kind: 'gear', code }
    const material = boxes[code] || code
    if (itemArt(material)) return { kind: 'item', code: material }
    if (placeArt[code]) return { kind: 'place', code }
    if (code === 'DUNGEON') return { kind: 'stat', code: 'ATK' }
    if (code === 'EXPLORE') return { kind: 'explore' }
  }
  const src = skillArt[code] || yardPageArt[code] || skillArt[skill] || yardPageArt[skill]
  return src ? { kind: 'image', src } : null
}
