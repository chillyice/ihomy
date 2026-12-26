import { actionState } from '@/utils/games/homestead'

// 原画左侧的器物和右侧的料台随等级变化，门楣的位置不动。坐标均按画布百分比。
const worktops = {
  COOKING: [17, 57, 78, 60, 'floorStove', 'floorLarder'],
  BREWING: [17, 66, 79, 63, 'floorBrew', 'floorMash'],
  SEWING: [16, 59, 80, 58, 'floorLoom', 'floorCloth'],
  CRAFT: [18, 60, 79, 60, 'floorPlane', 'floorTimber'],
  ALCHEMY: [22, 61, 79, 58, 'floorFurnace', 'floorHerbs'],
  SMITH: [21, 64, 82, 61, 'floorAnvil', 'floorOre'],
  TRADE: [21, 57, 80, 62, 'floorSell', 'floorBarter', 'CONVERT'],
  ENHANCE: [16, 60, 81, 60, 'floorQuench', 'floorArmor', 'GEAR'],
  SALVAGE: [18, 61, 80, 59, 'floorScrap', 'floorParts', 'BAG'],
}

export function workshopStops(skill, row, decor) {
  if (!Object.hasOwn(worktops, skill)) return []
  const [x, y, right, table, work, supplies, service] = worktops[skill]
  const stops = [
    { x, y, label: work, target: skill, role: 'work' },
    { x: right, y: table, label: supplies, target: service || 'BAG', role: service ? 'service' : 'prep' },
  ]
  if (row?.code) {
    stops.push({ x: 50, y: 19, label: row.phase ? 'floorProject' : 'floorBuild', target: 'site:' + row.code, role: 'site' })
    if (decor?.code)
      stops.push({ x: 50, y: 19, label: decor.phase ? 'floorFitting' : 'floorDecor', target: 'site:' + decor.code, role: 'decor' })
  }
  return stops
}

// 只预览一轮用料，数量、加成和能否开工仍由工作单及服务端判断。
export function preparationBook(skill, recipes, inventory, level, site) {
  const priority = { READY: 0, MATERIALS: 1, BUILDING: 2, LOCKED: 3 }
  return recipes
    .filter((recipe) => recipe.skill === skill && recipe.code && recipe.inputs?.length)
    .map((recipe) => {
      const buildingLevel = site?.code === recipe.requireBuilding ? site?.level : 0
      return { recipe, state: actionState(recipe, level, inventory, buildingLevel) }
    })
    .sort((a, b) => priority[a.state] - priority[b.state] || a.recipe.level - b.recipe.level)
}

const zh = {
  floorStove: '开灶烹调',
  floorBrew: '开坛酿造',
  floorLoom: '织布缝制',
  floorPlane: '刨木制器',
  floorFurnace: '开炉炼药',
  floorAnvil: '上砧锻造',
  floorSell: '议价出售',
  floorQuench: '淬火强化',
  floorScrap: '拆解回收',
  floorLarder: '备菜',
  floorMash: '配酒料',
  floorCloth: '挑布料',
  floorTimber: '选木料',
  floorHerbs: '称药材',
  floorOre: '拣矿料',
  floorBarter: '以物换物',
  floorArmor: '查看装备',
  floorParts: '清点物品',
  floorBuild: '场地营建',
  floorProject: '查看工地',
  floorDecor: '场地摆件',
  floorFitting: '摆件施工',
  floorHere: '作业中',
  floorPaused: '缺料暂停',
  floorTurn: '移步至{place}',
  floorRecipe: '选择要核料的工序',
  floorCheck: '每次用料 · 点材料查来处',
  floorStock: '持有 / 所需',
  floorSource: '查找{item}的来源',
  floorWork: '查看工作单',
  floorClose: '收起料单',
}
const en = {
  floorStove: 'Cook at the stove',
  floorBrew: 'Brew a batch',
  floorLoom: 'Weave and sew',
  floorPlane: 'Shape wood',
  floorFurnace: 'Brew remedies',
  floorAnvil: 'Forge at the anvil',
  floorSell: 'Negotiate a sale',
  floorQuench: 'Temper gear',
  floorScrap: 'Salvage parts',
  floorLarder: 'Prep food',
  floorMash: 'Mix ingredients',
  floorCloth: 'Pick fabrics',
  floorTimber: 'Select timber',
  floorHerbs: 'Weigh herbs',
  floorOre: 'Sort ore',
  floorBarter: 'Barter goods',
  floorArmor: 'Inspect gear',
  floorParts: 'Check stock',
  floorBuild: 'Workshop',
  floorProject: 'Construction',
  floorDecor: 'Furnishings',
  floorFitting: 'Fitting in progress',
  floorHere: 'Working',
  floorPaused: 'Out of stock',
  floorTurn: 'Move to {place}',
  floorRecipe: 'Select a recipe to check',
  floorCheck: 'Per batch · Tap for sources',
  floorStock: 'Have / Need',
  floorSource: 'Find sources for {item}',
  floorWork: 'View work order',
  floorClose: 'Put away list',
}
export const workshopMessages = { zh, 'zh-CN': zh, en }
