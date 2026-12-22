import routes from '@/assets/games/homestead/combat-routes.svg'
import vigor from '@/assets/games/homestead/stats-vigor.webp'
import elements from '@/assets/games/homestead/stats-elements.webp'
import technique from '@/assets/games/homestead/stats-technique.webp'
import craft from '@/assets/games/homestead/stats-craft.webp'
import plane from '@/assets/games/homestead/craft.webp'

// 每张图集按从左到右、从上到下的顺序排列。战斗属性沿用 CombatStat，工作加成沿用 bonus 字段。
// prettier-ignore
const sheets = [
  [vigor, [
    'HP', 'MP', 'HP_REGEN', 'MP_REGEN',
    'ATK', 'DEF', 'CRIT', 'CRIT_DMG',
    'ATK_MELEE', 'ATK_RANGED', 'ATK_MAGIC', 'PIERCE',
    'DEF_MELEE', 'DEF_RANGED', 'DEF_MAGIC', 'ACCURACY',
  ]],
  [elements, [
    'ATK_METAL', 'ATK_WOOD', 'ATK_WATER', 'ATK_FIRE',
    'RES_METAL', 'RES_WOOD', 'RES_WATER', 'RES_FIRE',
    'ATK_EARTH', 'RES_EARTH', 'SKILL_DMG', 'BOSS_DMG',
    'DODGE_MELEE', 'DODGE_RANGED', 'DODGE_MAGIC', 'evadeBp',
  ]],
  [technique, [
    'BLOCK', 'TENACITY', 'CRIT_RESIST', 'LIFESTEAL',
    'REFLECT', 'ATK_SPEED', 'CAST_SPEED', 'CDR',
    'MP_COST', 'HEAL_BONUS', 'XP_BONUS', 'RARE_BONUS',
    'COIN_BONUS', 'physicalResistBp', 'magicResistBp', 'armor',
  ]],
  [craft, [
    'speedBp', 'xpBp', 'yieldBp', 'rareBp',
    'essenceBp', 'efficiencyBp', 'saveBp', 'sellBonusBp',
    'powerBp', 'capHours', 'taskWorkSpeedBp', 'taskDamageBp',
    'elementResist', 'intervalMs', 'hasteBp', 'controlResistBp',
  ]],
]

export const statArt = Object.create(null)
// 顺手加工沿用手艺栏的木刨；任务工作经验沿用经验的图标。
statArt.gatherProcessBp = { backgroundImage: `url('${plane}')`, backgroundSize: 'contain', backgroundPosition: 'center' }
for (const [src, codes] of sheets) {
  codes.forEach((code, index) => {
    const x = ((index % 4) * 100) / 3
    const y = (Math.floor(index / 4) * 100) / 3
    statArt[code] = { backgroundImage: `url('${src}')`, backgroundPosition: `${x}% ${y}%` }
  })
}

statArt.taskWorkXpBp = statArt.xpBp

// 技能图集的第四行保留给对应的新属性。
const routeStats = ['BUFF_DURATION', 'SINGLE_DMG', 'AREA_DMG']
routeStats.forEach((code, index) => {
  statArt[code] = { backgroundImage: `url('${routes}')`, backgroundPosition: `${(index * 100) / 3}% 100%` }
})
