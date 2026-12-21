import assert from 'node:assert/strict'
import { readFileSync, writeFileSync } from 'node:fs'

const content = new URL('../backend/src/main/resources/content/homestead/', import.meta.url)
const read = (file) => JSON.parse(readFileSync(new URL(file, content), 'utf8'))
const { actions: oldActions } = read('actions.json')
const zones = read('zones.json')
const oldJobs = [...oldActions, ...zones.gather_actions, ...zones.processing]
const oldItems = new Map([...read('items.json').items, ...zones.items].map((item) => [item.code, item]))
const essenceHours = read('essence.json').base_hours
const levels = [1, 13, 25, 37, 50, 62, 75, 88, 100]
const productionXpByTier = [1, 1, 1, 1, 3, 8, 18, 24, 32]
const lines = { WOOD: ['A', 'B'], STONE: ['C', 'D'], RANCH: ['E', 'G'], FORAGE: ['F', 'H'], FISHING: ['I', 'J'], FARM: ['K', 'L'] }

// Every row is main material, first auxiliary material, and second auxiliary material.
// Slots keep the inventory code used in existing recipes, quests and player saves.
const inventoryCodes = {
  WOOD: [
    'SMALL_TIMBER PINE_TWIG MULBERRY_BRANCH', 'DRY_WOOD WILLOW JUJUBE_WOOD',
    'BAMBOO PINE_LOG CYPRESS_WOOD', 'CAMPHOR_WOOD RATTAN NANMU_WOOD', 'REDWOOD GINKGO_WOOD ELM',
    'FIR BASSWOOD SUNKEN_WOOD', 'AGARWOOD SANDALWOOD BOXWOOD', 'BLACK_EBONY GOLDEN_NANMU LACQUER_WOOD',
    'IRON_BIRCH ROSEWOOD PURPLE_SANDAL',
  ],
  STONE: [
    'IRON_ORE FLINT PEBBLE', 'COAL WHETSTONE GRAPHITE', 'INKSTONE BLUESTONE DOLOMITE', 'CLAY JADE_ORE OPAL',
    'COPPER_ORE QUARTZ FLUORITE', 'TIN_ORE TOURMALINE INK_JADE', 'METEOR_IRON OBSIDIAN EMERY',
    'MICA STAR_CORE_STONE FROST_JADE', 'TUNGSTEN_ORE CRYSTAL_SAND PRIMORDIAL_STONE',
  ],
  RANCH: [
    'MILK EGG DONKEY_MILK', 'CREAM WOOL SHEEP_TAIL_FAT', 'EWE_MILK GOOSE_EGG ROE_MILK',
    'BUFFALO_MILK REINDEER_MILK DUCK_EGG', 'YAK_MILK CASHMERE ALPACA_MILK', 'CAMEL_MILK CAMEL_WOOL CAMEL_FAT',
    'DEER_MILK MUSK DEER_MARROW', 'MARE_MILK FERRET_DOWN MINK_MILK', 'QILIN_MILK QILIN_HORN PHOENIX_MARROW',
  ],
  FORAGE: [
    'WILD_BERRY FLAX NETTLE', 'MINT JUTE COTTON', 'MUSHROOM KOZO_BARK SILK_LEAF', 'WILD_HONEY RAMIE SISAL',
    'GINSENG DRAGON_BEARD DRAGON_GRASS', 'DENDROBIUM KUDZU QINGMA', 'LINGZHI WILD_COCOON SPIDER_SILK',
    'SNOW_LOTUS KAPOK ICE_SILK', 'CLOUDBERRY LOTUS_FIBER NINE_HEAVEN_SILK',
  ],
  FISHING: [
    'STREAM_FISH POND_SNAIL LOACH', 'RIVER_SHRIMP RIVER_CLAM CRUCIAN', 'ROCK_FISH CRAYFISH MANDARIN_FISH',
    'SILVER_FISH RIVER_CRAB BLACK_CARP', 'STURGEON LAKE_PRAWN COD', 'SEA_BASS KOI WHITEBAIT',
    'EEL MUSSEL TUNA', 'SAILFISH SQUID SHARK', 'DRAGON_FISH CORAL_CRAB SPIRIT_EEL',
  ],
  FARM: [
    'BEAN PEA SCALLION', 'WHEAT OAT HOPS', 'MILLET SORGHUM GINGER', 'BARLEY JOB_EARS PLUM',
    'BUCKWHEAT GORGON_NUT PERILLA', 'RICE RED_BEAN GLUTINOUS_RICE', 'PROSO_MILLET SESAME LOTUS_SEED',
    'BLOOD_RICE BLACK_SESAME RED_DATE', 'COLD_RICE SPIRIT_RICE IMMORTAL_PEACH',
  ],
}

// Non-equivalent historical goods keep their original definitions for old inventory and recipes.
const replacedInventory = new Set([
  'DRY_WOOD', 'PINE_LOG', 'RATTAN', 'SUNKEN_WOOD', 'AGARWOOD', 'SANDALWOOD',
  'COAL', 'GRAPHITE', 'INKSTONE', 'CLAY', 'JADE_ORE', 'EMERY', 'MICA',
  'EGG', 'DONKEY_MILK', 'CREAM', 'SHEEP_TAIL_FAT', 'GOOSE_EGG', 'ROE_MILK', 'REINDEER_MILK', 'DUCK_EGG',
  'CASHMERE', 'ALPACA_MILK', 'CAMEL_FAT', 'MUSK', 'DEER_MARROW', 'FERRET_DOWN', 'MINK_MILK', 'QILIN_HORN', 'PHOENIX_MARROW',
  'NETTLE', 'MINT', 'COTTON', 'MUSHROOM', 'SILK_LEAF', 'SISAL', 'DRAGON_GRASS', 'QINGMA', 'WILD_COCOON',
  'SPIDER_SILK', 'ICE_SILK', 'NINE_HEAVEN_SILK', 'COD', 'KOI', 'TUNA', 'SQUID', 'SHARK',
  'SCALLION', 'GINGER', 'PERILLA', 'LOTUS_SEED', 'RED_DATE',
])

function rawCode(skill, tier, position) {
  const legacy = inventoryCodes[skill][tier - 1].split(' ')[position]
  const line = position === 0 ? 'MAIN' : lines[skill][position - 1]
  return replacedInventory.has(legacy) ? `M2_${skill}_T${tier}_${line}` : legacy
}

const materialNames = {
  WOOD: [
    '小径原木/松枝/桑枝|Small Timber/Pine Twig/Mulberry Branch', '杨木/柳条/枣木|Poplar Wood/Willow Withe/Jujube Wood',
    '竹材/细杉木/柏木|Bamboo Timber/Fine Fir/Cypress Wood', '香樟木/白蜡木/楠木|Camphor Wood/White Ash/Nanmu Wood',
    '红杉木/银杏木/榆木|Redwood/Ginkgo Wood/Elm Wood', '杉木/山椴木/山榉木|Fir Wood/Mountain Basswood/Mountain Beech',
    '阴沉木/高山杉/黄杨木|Sunken Wood/Alpine Fir/Boxwood', '乌木/金丝楠/漆木|Ebony/Golden Nanmu/Lacquer Wood',
    '铁桦木/花梨木/紫檀|Iron Birch/Rosewood/Purple Sandalwood',
  ],
  STONE: [
    '铁矿石/燧石/卵石|Iron Ore/Flint/Pebble', '黄铜矿/天然砥石/板岩|Yellow Copper Ore/Natural Whetstone/Slate',
    '褐铁矿/青砂石/白云石|Brown Iron Ore/Blue Gritstone/Dolomite', '锰矿/玉砂/蛋白石|Manganese Ore/Jade Grit/Opal',
    '赤铜矿/石英/萤石|Red Copper Ore/Quartz/Fluorite', '锡矿/碧玺砂/墨玉|Tin Ore/Tourmaline Grit/Ink Jade',
    '陨铁/黑曜石/黑纹玉|Meteoric Iron/Obsidian/Black Vein Jade', '星铁矿/星髓石/寒玉|Star Iron Ore/Star Core Stone/Frost Jade',
    '钨矿/水晶砂/太初玉|Tungsten Ore/Crystal Sand/Primordial Jade',
  ],
  RANCH: [
    '鲜奶/兔绒/鲜乳脂|Fresh Milk/Rabbit Down/Fresh Milk Fat', '山羊乳/羊毛/羊乳脂|Goat Milk/Sheep Wool/Sheep Milk Fat',
    '绵羊奶/鹅绒/羊乳皮|Ewe Milk/Goose Down/Sheep Milk Skin', '水牛乳/驯鹿绒/水牛乳脂|Buffalo Milk/Reindeer Down/Buffalo Milk Fat',
    '牦牛乳/羊驼绒/牦牛乳脂|Yak Milk/Alpaca Down/Yak Milk Fat', '驼乳/驼绒/驼乳脂|Camel Milk/Camel Wool/Camel Milk Fat',
    '鹿乳/春鹿绒/鹿乳脂|Deer Milk/Spring Deer Down/Deer Milk Fat', '马乳/雪狐绒/马乳脂|Mare Milk/Snow Fox Down/Mare Milk Fat',
    '麟乳/麟绒/麟乳脂|Qilin Milk/Qilin Down/Qilin Milk Fat',
  ],
  FORAGE: [
    '野莓/亚麻/野薄荷|Wild Berry/Flax/Wild Mint', '桑葚/黄麻/野茴香|Mulberry/Jute/Wild Fennel',
    '山李/构皮纤维/草果|Wild Plum/Kozo Fiber/Black Cardamom', '野蜜/苎麻/香蒲穗|Wild Honey/Ramie/Cattail Head',
    '山参/龙须草/紫苏叶|Mountain Ginseng/Dragon Beard/Perilla Leaf', '石斛/葛纤/麝香草|Dendrobium/Kudzu Fiber/Thyme',
    '灵芝/青葛丝/岩香花|Lingzhi/Green Kudzu/Rock Fragrance Flower', '雪莲/木棉絮/雪地艾|Snow Lotus/Kapok/Snowland Mugwort',
    '云莓/藕丝/云见草|Cloudberry/Lotus Fiber/Cloudwatch Herb',
  ],
  FISHING: [
    '溪鱼/田螺/泥鳅|Stream Fish/Pond Snail/Loach', '河虾/河蚬/鲫鱼|River Shrimp/River Clam/Crucian Carp',
    '石斑鱼/溪螯虾/鳜鱼|Rockfish/Stream Crayfish/Mandarin Fish', '银鳞鱼/河蟹/青鱼|Silver Fish/River Crab/Black Carp',
    '鲟鱼/湖虾/油鲭|Sturgeon/Lake Prawn/Oily Mackerel', '鲈鱼/霜蚌/冰鱼|Sea Bass/Frost Mussel/Icefish',
    '鳗鲡/贻贝/金鳍鱼|Eel/Mussel/Goldfin Fish', '旗鱼/旋壳螺/深湖油鱼|Sailfish/Whorl Snail/Lake Oilfish',
    '龙鱼/珊瑚蟹/灵鳝|Dragon Fish/Coral Crab/Spirit Eel',
  ],
  FARM: [
    '豆子/豌豆/甜菜|Beans/Pea/Sugar Beet', '小麦/燕麦/酒花|Wheat/Oat/Hops', '小米/高粱/胭脂米|Millet/Sorghum/Red Rice',
    '大麦/薏米/青梅|Barley/Job’s Tears/Green Plum', '荞麦/芡实/山葡萄|Buckwheat/Gorgon Seed/Wild Grape',
    '稻米/赤豆/糯米|Rice/Red Beans/Sticky Rice', '黍米/芝麻/蜜枣|Broomcorn Millet/Sesame/Honey Jujube',
    '血糯米/黑芝麻/雪梨|Blood Sticky Rice/Black Sesame/Snow Pear', '寒地稻/灵稻/仙桃|Frost Rice/Spirit Rice/Immortal Peach',
  ],
}

const gatherNames = {
  WOOD: ['取主木', 'Gather timber', '选采辅木', 'Select auxiliary wood'],
  STONE: ['开采主矿', 'Mine ore', '选采辅石', 'Select auxiliary stone'],
  RANCH: ['收乳', 'Collect milk', '选收纤维乳脂', 'Select byproducts'],
  FORAGE: ['采山野主料', 'Gather wild ingredients', '选采纤维香草', 'Select fiber or herb'],
  FISHING: ['捕主水产', 'Catch fish', '选捕壳鲜油鱼', 'Select auxiliary catch'],
  FARM: ['收主粮', 'Harvest grain', '选收辅粮酿料', 'Select auxiliary crop'],
}

const foodNames = [
  '豆面饼/溪鲜面饼/野莓饮/野莓清酿|Bean Griddle Cake/Stream Fish Cake/Wild Berry Drink/Clear Berry Brew',
  '燕麦虾饼/麦香鲜虾盒/桑葚麦汁/山桑清酿|Oat Shrimp Cake/Wheat Shrimp Bento/Mulberry Malt Drink/Clear Mulberry Brew',
  '粟香鱼饼/高粱鳜鱼饭/山李米饮/山李清酿|Millet Fish Cake/Sorghum Fish Bento/Plum Rice Drink/Clear Wild Plum Brew',
  '银鳞鱼便当/风干鱼包/青梅麦酿/清谷饮|Silver Fish Bento/Dried Fish Pack/Green Plum Ale/Clear Grain Drink',
  '芡实鲟鱼饭/油鲭荞面/山葡萄酿/紫苏谷饮|Gorgon Sturgeon Rice/Mackerel Buckwheat/Wild Grape Brew/Perilla Grain Drink',
  '鲈鱼米糕/霜蚌赤豆盅/糯米清酒/石斛米浆|Sea Bass Rice Cake/Frost Mussel Bean Pot/Sticky Rice Sake/Dendrobium Rice Drink',
  '芝麻鳗脯/烟熏鱼饭/岩香熟酿/岩香浓饮|Sesame Eel Jerky/Smoked Fish Rice/Rockflower Aged Brew/Rockflower Tonic',
  '黑芝麻旗鱼饭/窖封油鱼脯/雪梨米酿/雪莲浓饮|Sesame Sailfish Rice/Cured Oilfish Jerky/Snow Pear Rice Brew/Snow Lotus Tonic',
  '龙鱼灵稻饭/封坛灵鳝脯/仙桃陈酿/云莓浓饮|Dragon Fish Spirit Rice/Sealed Spirit Eel Jerky/Immortal Peach Brew/Cloudberry Tonic',
]

const materials = []
const gatheringJobs = []
const items = []
const actions = []
const foodChains = []
const legacyFood = []
const legacyGather = {}
const usages = []
const discoveries = {}

const amount = (item, qty) => ({ item, qty })
const toolCare = [
  ['护木楔包', 'Wood Bracing Pack', 'CRAFT'], ['开凿磨石', 'Excavation Whetstone', 'SMITH'],
  ['柔韧补缀绳', 'Flexible Mending Braid', 'SEWING'], ['藤纤修具索', 'Fiber Repair Cord', 'SEWING'],
  ['水产护具油', 'Fish Conditioning Oil', 'ALCHEMY'], ['油籽护理膏', 'Seed Conditioning Paste', 'ALCHEMY'],
]
const fieldSupplies = [
  ['引火炊具包', 'Camp Kindling Kit', 'CRAFT', 'POWER'], ['营地护石包', 'Camp Stone Ward', 'SMITH', 'POWER'],
  ['保温护腰', 'Thermal Wrap', 'SEWING', 'HEAL'], ['清明香药', 'Clear Mind Incense', 'ALCHEMY', 'HEAL'],
  ['水产护创膏', 'Fish Lipid Salve', 'ALCHEMY', 'HEAL'], ['谷油暖膏', 'Warming Grain Salve', 'ALCHEMY', 'HEAL'],
]
const shopSupplies = [
  ['木作引火束', 'Woodcraft Kindling Bundle', 'CRAFT', 'SPEED', 'CRAFT'],
  ['定向研磨砂', 'Directed Grinding Grit', 'SMITH', 'SPEED', 'SMITH'],
  ['润线乳脂膏', 'Milk Fat Thread Balm', 'SEWING', 'SAVE', 'SEWING'],
  ['香草束带', 'Herbal Binding Strap', 'SEWING', 'SPEED', 'FORAGE'],
  ['去腥调和剂', 'Fish Brine Clarifier', 'ALCHEMY', 'SAVE', 'COOKING'],
  ['发酵浸提媒介', 'Fermentation Extract', 'BREWING', 'SPEED', 'BREWING'],
]

function namePair(value) {
  return value.split('|').map((part) => part.split('/'))
}

// 低档补回整秒取整与熟练度造成的时薪倒挂，按工序的基础秒数计单件经验。
function productionXp(skill, level, seconds, standard) {
  if (lines[skill]) return ({ 25: 30, 37: 51, 120: 16400, 140: 23800 })[level] ?? standard
  if (skill === 'COOKING' || skill === 'BREWING') {
    const budgets = { 13: { 4: 9, 6: 14 }, 25: { 5: 16, 8: 27 }, 37: { 7: 30, 9: 37, 10: 42, 11: 45 } }
    return budgets[level]?.[seconds] ?? standard
  }
  if (level === 25 && seconds === 8) return 25
  if (level === 37) return ({ 10: 40, 20: 118 })[seconds] ?? standard
  return standard
}

function recipe(code, skill, name, nameEn, tier, inputs, output, qty, speed = 1) {
  const level = levels[tier - 1]
  const reference = oldJobs.find((job) => job.skill === skill && job.level === level)
  const seconds = Math.max(2, Math.round(reference.seconds * speed))
  const standard = Math.max(1, Math.round(reference.xp * speed)) * productionXpByTier[tier - 1]
  const entry = {
    code, skill, name, name_en: nameEn, level, seconds,
    xp: productionXp(skill, level, seconds, standard),
    inputs, yields: [inputs.length ? amount(output, qty) : harvestAmount(output, skill, level, code.endsWith('_MAIN'))],
  }
  actions.push(entry)
  return code
}

function product(code, name, nameEn, tier, category = 'PRODUCT', buff) {
  // Salvage/market can read the items, but staged crafts cannot mint money by vendoring a batch.
  items.push({ code, name, name_en: nameEn, category, sell_price: 0, min_level: levels[tier - 1],
    ...(buff ? { buff } : {}), ...(['FOOD', 'DRINK'].includes(category) ? { carry: true } : {}) })
}

// 同采和定向沿用同一产量。四阶起补足主材，牧场绒脂因单价较高而少收一些。
// 精修要抵消单次耗时增加，以及同等级角色在低阶工作上的熟练加成。
function harvestAmount(item, skill, level, main) {
  const ranch = skill === 'RANCH'
  let qty
  if (level === 140) qty = ranch ? 15 : 20
  else if (level === 120) qty = ranch ? 10 : 13
  else if (level < 37) qty = main ? 4 : 8
  else if (ranch) qty = main ? 4 : 6
  else qty = main ? 6 : 8
  return { item, qty, qty_max: qty * 2 }
}

function buildGathering(skill, tier) {
  const level = levels[tier - 1]
  const ids = inventoryCodes[skill][tier - 1].split(' ')
  const [names, namesEn] = namePair(materialNames[skill][tier - 1])
  const prior = oldJobs.filter((job) => job.skill === skill && job.level === level && !(job.inputs?.length))
  assert.deepEqual(new Set(ids), new Set(prior.flatMap((job) => job.yields.map((out) => out.item))))
  // 同阶三种素材同价，三张开工用品配方(2/1/1、1/2/1、1/1/2)成本才对等；取原三价的中间价
  const materialPrice = ids.map((legacyItem) => oldItems.get(legacyItem).sell_price).sort((a, b) => a - b)[1]
  const prefix = `G2_${skill}_T${tier}`
  const [mainName, mainEn, auxName, auxEn] = gatherNames[skill]
  const group = ids.map((legacyItem, index) => {
    const item = rawCode(skill, tier, index)
    const previous = oldItems.get(legacyItem)
    assert.equal(previous?.category, 'MATERIAL')
    const line = index === 0 ? 'MAIN' : lines[skill][index - 1]
    const action = `${prefix}_${line}`
    materials.push({ item, legacyItem, skill, tier, line, name: names[index], nameEn: namesEn[index] })
    if (item !== legacyItem) {
      items.push({ code: item, name: names[index], name_en: namesEn[index], category: 'MATERIAL',
        sell_price: materialPrice, min_level: level })
    } else {
      assert.equal(previous.sell_price, materialPrice, `${skill} T${tier} ${item} 素材价格应与同阶一致`)
    }
    recipe(action, skill, names[index], namesEn[index], tier, [], item)
    const rareRewards = new Map()
    for (const job of prior) {
      for (const rare of [...(job.rares ?? []), ...(job.rare ? [job.rare] : [])]) {
        const hours = rare.expectedHours ?? oldItems.get(rare.item)?.expected_hours
        if (hours > 0) {
          const seconds = actions.at(-1).seconds
          rareRewards.set(rare.item, { item: rare.item, points: Math.ceil(hours * 3600 / seconds) * 10000, qty: rare.qty })
        }
      }
    }
    const essence = `ESSENCE_${skill}`
    rareRewards.set(essence, { item: essence, points: Math.ceil(essenceHours[tier - 1] * 3600 / actions.at(-1).seconds) * 10000, qty: 1 })
    discoveries[action] = [...rareRewards.values()]
    for (const job of prior.filter((candidate) => candidate.yields.some((out) => out.item === legacyItem))) legacyGather[job.code] = action
    return { item, action }
  })
  gatheringJobs.push(
    { code: group[0].action, skill, tier, level, name: mainName, nameEn: mainEn, targets: group.slice(0, 1) },
    { code: `${prefix}_AUX`, skill, tier, level, name: auxName, nameEn: auxEn, targets: group.slice(1) },
  )
  const zone = zones.zones.find((site) => site.skill === skill && site.tier === tier)
  const together = prefix + '_ALL'
  const main = actions.find((entry) => entry.code === group[0].action)
  actions.push({ ...main, code: together, name: zone.name, name_en: zone.name_en,
    yields: group.map(({ item }, index) => harvestAmount(item, skill, level, index === 0)) })
  discoveries[together] = discoveries[main.code]
  legacyGather[zone.code] = together
}

function buildGatheringMastery(skill) {
  const tier = levels.length
  const mainItem = rawCode(skill, tier, 0)
  const essence = `ESSENCE_${skill}`
  for (const prior of oldJobs.filter((job) => job.skill === skill && job.level > levels.at(-1))) {
    const code = `G2_${skill}_M${prior.level}`
    const seconds = prior.seconds
    actions.push({ code, skill, name: prior.name, name_en: prior.name_en, level: prior.level,
      seconds, xp: productionXp(skill, prior.level, seconds, prior.xp * productionXpByTier[tier - 1]), yields: [harvestAmount(mainItem, skill, prior.level, true)] })
    legacyGather[prior.code] = code
    // 精修沿用旧动作自己的 300 小时稀有与精华，不能照抄九阶表
    const rareRewards = new Map()
    for (const rare of [...(prior.rares ?? []), ...(prior.rare ? [prior.rare] : [])]) {
      const hours = rare.expectedHours ?? oldItems.get(rare.item)?.expected_hours
      if (hours > 0) {
        rareRewards.set(rare.item, { item: rare.item, points: Math.ceil(hours * 3600 / seconds) * 10000, qty: rare.qty })
      }
    }
    rareRewards.set(essence, { item: essence, points: Math.ceil(essenceHours[tier - 1] * 3600 / seconds) * 10000, qty: 1 })
    discoveries[code] = [...rareRewards.values()]
  }
}

// Codes stay stable for stored half-finished goods. Each intermediate name identifies
// its ingredient, so two recipes in the bag never look like the same fish or mash.
const kitchenPrep = [
  ['豆粉', 'Bean Meal'], ['河虾仁', 'Peeled River Shrimp'], ['石斑鱼柳', 'Rockfish Fillets'],
  ['银鳞鱼段', 'Silver Fish Cuts'], ['鲟鱼片', 'Sturgeon Slices'], ['鲈鱼块', 'Sea Bass Chunks'],
  ['鳗鲡肉条', 'Eel Strips'], ['旗鱼排', 'Sailfish Steaks'], ['龙鱼厚切', 'Thick Dragon Fish Cuts'],
]

// The two finishes share the same batch. Their garnishes use the matching
// harvest tier, including ingredients named in the dish (e.g. spirit eel).
function finishingIngredients(tier, slot) {
  const farm = (n) => rawCode('FARM', tier, n)
  const fish = (n) => rawCode('FISHING', tier, n)
  const wild = (n) => rawCode('FORAGE', tier, n)
  const fat = rawCode('RANCH', tier, 2)
  const menus = [
    [[farm(1)], [fish(0)], [farm(2)], [farm(2), wild(2)]],
    [[farm(1)], [farm(0), fat], [farm(0)], [farm(2), wild(2)]],
    [[farm(0)], [farm(1), fish(2)], [farm(2)], [wild(2)]],
    [[], [fat], [], [fat]],
    [[], [farm(0), fish(2)], [], [wild(2)]],
    [[farm(0)], [fish(1)], [], [wild(0)]],
    [[], [farm(0)], [], [fat]],
    [[farm(0)], [fish(2)], [], [wild(0)]],
    [[], [fish(2)], [], [wild(0)]],
  ]
  return menus[tier - 1][slot].map((item) => amount(item, 1))
}

function foodStageName(tier, drinks, step) {
  const material = (skill, position) => namePair(materialNames[skill][tier - 1]).map((names) => names[position])
  if (drinks) {
    const [base, baseEn] = material(tier <= 3 ? 'FORAGE' : 'FARM', 0)
    if (step === 1) return tier <= 3 ? [base + '果浆', baseEn + ' Pulp'] : [base + '糖化浆', baseEn + ' Mash']
    const [added, addedEn] = material(step === 2 && tier >= 7 ? 'FORAGE' : 'FARM', 2)
    return step === 2 ? [added + base + '醪', addedEn + ' and ' + baseEn + ' Mash']
      : [added + base + '原酿', 'Aged ' + addedEn + ' and ' + baseEn + ' Brew']
  }
  if (step === 1) return kitchenPrep[tier - 1]
  const [cut, cutEn] = kitchenPrep[tier - 1]
  const [added, addedEn] = material(step === 2 ? 'FARM' : 'WOOD', 1)
  return step === 2 ? [added + '腌' + cut, cutEn + ' Marinated with ' + addedEn]
    : [added + '熏' + cut, addedEn + '-Smoked ' + cutEn]
}

function buildFood(tier, slot) {
  const [names, namesEn] = namePair(foodNames[tier - 1])
  const drinks = slot >= 2
  const skill = drinks ? 'BREWING' : 'COOKING'
  const family = drinks ? 'DRINK' : 'FOOD'
  const core = (tier === 1 && !drinks) || (tier >= 4 && drinks) ? 'FARM' : drinks ? 'FORAGE' : 'FISHING'
  const part = slot % 2 + 1
  const steps = tier <= 3 ? 2 : tier <= 6 ? 3 : 4
  const prefix = `P2_${family}_T${tier}`
  const raw = (gatherSkill, position) => rawCode(gatherSkill, tier, position)
  const base = `${prefix}_BASE`
  const baseNames = foodStageName(tier, drinks, 1)
  const baseAction = `${prefix}_PREP`
  if (part === 1) {
    product(base, ...baseNames, tier)
    // Each tier prepares one more two-portion pan from the same raw count.
    recipe(baseAction, skill, ...baseNames, tier, [amount(raw(core, 0), 2)], base, 2 * (tier + 1), 0.45)
  }
  const chain = [baseAction]
  let input = base
  for (let step = 2; step <= steps; step += 1) {
    const final = step === steps
    // Both final recipes consume the same prepared stock. The branch is chosen when finishing a batch.
    const branch = final ? `_${part}` : ''
    const stepCode = final ? 'FINISH' : step === 2 ? 'MIX' : 'MATURE'
    const output = final ? `${prefix}_${part}` : `${prefix}_${stepCode}_BASE`
    const code = `${prefix}_${stepCode}${branch}`
    if (final || part === 1) {
      const label = final ? [names[slot], namesEn[slot]] : foodStageName(tier, drinks, step)
      const buff = { kind: drinks ? part === 1 ? 'SPEED' : 'XP' : part === 1 && tier < 4 ? 'SPEED' : 'HEAL',
        target: drinks || (part === 1 && tier < 4) ? 'ALL' : 'COMBAT',
        bp: (part === 1 ? 300 : 450) + tier * 120, minutes: (part === 1 ? 15 : 10) + tier * 4 }
      product(output, ...label, tier, final ? family : 'PRODUCT', final ? buff : undefined)
      const inputs = [amount(input, 2)]
      if (final) {
        inputs.push(...finishingIngredients(tier, slot))
      } else {
        const mix = drinks ? raw(tier >= 7 ? 'FORAGE' : 'FARM', 2) : raw('FARM', 1)
        const mature = drinks ? raw('FARM', 2) : raw('WOOD', 1)
        inputs.push(amount(step === 2 ? mix : mature, 1))
      }
      // Keep old two-piece stacks usable. No compounding at marination or ageing.
      const portions = final ? 2 + part + Math.floor((tier - 1) / 3) : 2
      recipe(code, skill, ...label, tier, inputs, output, portions, final ? 0.7 : 0.55)
      if (final) foodChains.push({ item: output, skill, tier, actions: [...chain, code] })
    }
    chain.push(code)
    input = output
  }
}

function buildSupplies(skill, tier, index) {
  const main = rawCode(skill, tier, 0)
  const aux1 = rawCode(skill, tier, 1)
  const aux2 = rawCode(skill, tier, 2)
  const [careName, careEn, careSkill] = toolCare[index]
  const [fieldName, fieldEn, fieldSkill, combatKind] = fieldSupplies[index]
  const [shopName, shopEn, shopSkill, shopKind, shopTarget] = shopSupplies[index]
  const rows = [
    ['CARE', 'MAINTENANCE', careName, careEn, careSkill, 'BOOSTER', 'WEAR_GUARD', skill, [2, 1, 1]],
    ['FIELD', 'FIELD_SUPPLY', fieldName, fieldEn, fieldSkill, 'BOOSTER', combatKind, 'COMBAT', [1, 2, 1]],
    ['WORK', 'WORK_PREPARATION', shopName, shopEn, shopSkill, 'BOOSTER', shopKind, shopTarget, [1, 1, 2]],
  ]
  for (const [tag, purpose, name, nameEn, station, category, kind, target, quantities] of rows) {
    const base = `P2_${skill}_T${tier}_${tag}`
    const item = `${base}_ITEM`
    const buff = { kind, target, bp: (kind === 'WEAR_GUARD' ? 1000 : 250) + tier * 140, minutes: 12 + tier * 3 }
    product(item, `${name} · ${tier}阶`, `${nameEn} · Tier ${tier}`, tier, category, buff)
    recipe(base, station, `${name} · ${tier}阶`, `${nameEn} · Tier ${tier}`, tier,
      [amount(main, quantities[0]), amount(aux1, quantities[1]), amount(aux2, quantities[2])], item, 2 + Math.floor((tier - 1) / 3), 0.65)
    usages.push({ action: base, purpose })
  }
}

function mapLegacyFood() {
  const managed = ['FISHERY', 'DAIRY', 'MILL']
  const drinkCodes = new Set([
    'MAKE_BUTTER_TEA', 'BOIL_MILK_TEA', 'SET_JADE_MILK', 'MILK_RITE', 'SNOW_FEAST',
    'MAKE_SHEEP_MILK_TEA', 'MAKE_DEER_MARROW_TEA', 'DAIRY_ALT_T9',
    'MAKE_SOY_MILK', 'MAKE_MALT', 'PREP_BARLEY_GRITS', 'MAKE_BARLEY_TEA', 'PREP_SESAME_PASTE',
    'MAKE_SESAME_SOUP', 'GRIND_SESAME_BATCH', 'MAKE_JOB_EARS_TEA', 'MAKE_BLOOD_RICE_SOUP', 'MILL_ALT_T4', 'MILL_ALT_T8',
  ])
  for (const skill of managed) {
    const prior = oldJobs.filter((job) => job.skill === skill)
    const outputs = new Set(prior.flatMap((job) => job.yields.map((out) => out.item)))
    assert.equal(prior.length, 37, `${skill} legacy jobs`)
    for (const job of prior) {
      const tier = levels.findLastIndex((level) => level <= job.level) + 1
      const final = job.inputs.some((input) => outputs.has(input.item))
      const station = drinkCodes.has(job.code) ? 'BREWING' : 'COOKING'
      const sameStation = foodChains.filter((chain) => chain.tier === tier && chain.skill === station)
      const chain = sameStation[job.code.includes('_ALT_') || zones.processing.includes(job) ? 1 : 0]
      const step = final && job.code !== 'MAKE_MALT' ? chain.actions.length : 1
      legacyFood.push({ legacyAction: job.code, legacySkill: job.skill, station, tier,
        recipe: chain.item, step, action: chain.actions[step - 1], outputs: job.yields.map((value) => value.item) })
    }
  }
  assert.equal(new Set(legacyFood.map((row) => row.legacyAction)).size, 111)
  assert.equal(legacyFood.filter((row) => row.station === 'BREWING').length, drinkCodes.size)
}

for (const tier of levels.keys()) {
  Object.keys(lines).forEach((skill, index) => {
    buildGathering(skill, tier + 1)
    buildSupplies(skill, tier + 1, index)
  })
  for (let variant = 0; variant < 4; variant += 1) buildFood(tier + 1, variant)
}
Object.keys(lines).forEach(buildGatheringMastery)
mapLegacyFood()
const legacyStation = {}
for (const job of oldJobs.filter((action) => ['COOKING', 'BREWING'].includes(action.skill))) {
  const tier = levels.findLastIndex((level) => level <= job.level) + 1
  const chains = foodChains.filter((chain) => chain.tier === tier && chain.skill === job.skill)
  const chain = chains[/^MAKE_/.test(job.code) ? 1 : 0]
  const finished = oldItems.get(job.yields[0].item).category !== 'MATERIAL'
  legacyStation[job.code] = finished ? chain.actions.at(-1) : chain.actions[0]
}
// Append after legacy mapping so existing queues keep their original finish.
for (const chain of foodChains.slice()) {
  if (!chain.item.endsWith('_1')) continue
  const { tier, skill } = chain
  const source = actions.find(row => row.code === chain.actions.at(-1))
  const options = skill === 'COOKING'
    ? [['YIELD', 'GATHER', '丰收', 'Harvest'], ['SAVE', 'ALL', '巧作', 'Thrifty']]
    : [['RARE', 'ALL', '寻珍', 'Prospector']]
  for (const [index, [kind, target, label, english]] of options.entries()) {
    const item = chain.item.slice(0, -1) + (3 + index)
    const code = source.code.slice(0, -1) + (3 + index)
    const names = [label + source.name, english + ' ' + source.name_en]
    product(item, ...names, tier, skill === 'COOKING' ? 'FOOD' : 'DRINK',
      { kind, target, bp: 250 + 75 * tier, minutes: 15 + tier * 3 })
    recipe(code, skill, ...names, tier, source.inputs, item, source.yields[0].qty, 0.7)
    foodChains.push({ item, skill, tier, actions: [...chain.actions.slice(0, -1), code] })
  }
}
// 补给共用原有备料路线，最后一道再按用途加入同档配料。保留旧工序编号和存档映射。
const soup = [
  ['鲜乳豆羹', 'Milk and Bean Soup'], ['羊乳虾羹', 'Goat Milk Shrimp Soup'], ['奶白石斑鱼汤', 'Creamy Rockfish Soup'],
  ['银鳞奶汤', 'Silver Fish Chowder'], ['牦乳鲟鱼羹', 'Yak Milk Sturgeon Chowder'], ['驼乳鲈鱼汤', 'Camel Milk Sea Bass Soup'],
  ['鹿乳鳗羹', 'Deer Milk Eel Soup'], ['马乳旗鱼羹', 'Mare Milk Sailfish Chowder'], ['麟乳龙鱼羹', 'Qilin Milk Dragon Fish Chowder'],
]
const brewBase = ['野莓', '桑葚', '山李', '青梅', '葡萄', '糯米', '蜜枣', '雪梨', '仙桃']
const brewEn = ['Berry', 'Mulberry', 'Plum', 'Green Plum', 'Grape', 'Rice', 'Date', 'Pear', 'Peach']
for (const chain of foodChains.filter(row => row.item.endsWith('_1'))) {
  const { tier, skill } = chain
  const i = tier - 1
  const source = actions.find(row => row.code === chain.actions.at(-1))
  const minutes = 18 + 3 * i
  function finish(id, names, kind, target, bp, ingredient, duration = minutes) {
    const item = chain.item.slice(0, -1) + id
    const code = source.code.slice(0, -1) + id
    const inputs = [source.inputs[0], amount(ingredient, 1)]
    product(item, ...names, tier, skill === 'COOKING' ? 'FOOD' : 'DRINK', { kind, target, bp, minutes: duration })
    recipe(code, skill, ...names, tier, inputs, item, source.yields[0].qty, 0.7)
    foodChains.push({ item, skill, tier, actions: [...chain.actions.slice(0, -1), code] })
  }
  if (skill === 'COOKING') {
    finish(5, soup[i], 'REGEN_HP', 'COMBAT', 12 + i * 2, rawCode('RANCH', tier, 0))
  } else {
    const brew = (zh, en) => [zh + brewBase[i] + '饮', en + ' ' + brewEn[i] + ' Tea']
    finish(4, brew('开料', 'Handy'), 'GATHER_PROCESS', 'GATHER', 400 + i * 100, rawCode('FORAGE', tier, 2))
    finish(5, brew('百工', 'Artisan'), 'EFFICIENCY', 'WORKSHOP', 400 + i * 125, rawCode('FARM', tier, 1))
    finish(6, brew('回灵', 'Mana'), 'RESTORE_MP', 'COMBAT', 12 + i * 2, rawCode('RANCH', tier, 2), 0)
    finish(7, brew('养神', 'Meditation'), 'REGEN_MP', 'COMBAT', 20 + i * 3, rawCode('RANCH', tier, 0))
  }
}
assert.ok(items.every((item) => item.code.length <= 24), 'Inventory codes must fit the save column')
assert.ok([...items, ...actions].every((row) => !/\p{Script=Han}/u.test(row.name_en)), 'English names must be translated')

const output = {
  version: 2, materials, gatheringJobs, items, actions, foodChains, legacyFood, legacyGather, legacyStation, usages, discoveries,
}
const generated = JSON.stringify(output, null, 2) + '\n'
const target = new URL('production-v2.json', content)
if (process.argv.includes('--check')) {
  assert.equal(readFileSync(target, 'utf8').replaceAll('\r\n', '\n'), generated, 'Run node scripts/homestead-production-v2.mjs')
} else {
  writeFileSync(target, generated.replaceAll('\n', '\r\n'), 'utf8')
}
