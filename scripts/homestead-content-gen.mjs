#!/usr/bin/env node
/**
 * 瓦舍炊烟内容生成器。工作网格与生产链在 homestead-work-grid.mjs，
 * 怪物在 homestead-combat-content.mjs，9 档战斗装备在 homestead-gear-content.mjs，
 * 鱼作与磨坊在 homestead-food-workshops.mjs。
 * 生成后以 HomesteadContent 装载校验、内容测试和 homestead-balance.mjs 检查配方与收益。
 */
import { readFileSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { populateCombat } from './homestead-combat-content.mjs';
import { buildWorkGrid } from './homestead-work-grid.mjs';
import { rebuildGear } from './homestead-gear-content.mjs';
import { assignMonsterDefenses } from './homestead-monster-defenses.mjs';
import { buildFoodWorkshops } from './homestead-food-workshops.mjs';

const ROOT = join(dirname(fileURLToPath(import.meta.url)), '..');
const DIR = join(ROOT, 'backend/src/main/resources/content/homestead');

const read = (name) => JSON.parse(readFileSync(join(DIR, name), 'utf8'));
const write = (name, value) => writeFileSync(join(DIR, name), JSON.stringify(value, null, 2) + '\n', 'utf8');

// ---------------------------------------------------------------- 档位时间表(计划 §5)

const BANDS = [
  { key: 'B1', lv: 1, gather: [3, 6], process: [5, 8], combat: [8, 24], refine: [10, 27] },
  { key: 'B2', lv: 13, gather: [5, 13], process: [8, 17], combat: [12, 47], refine: [15, 53] },
  { key: 'B3', lv: 25, gather: [8, 27], process: [12, 33], combat: [18, 92], refine: [22, 101] },
  { key: 'B4', lv: 37, gather: [11, 46], process: [16, 54], combat: [24, 151], refine: [30, 171] },
  { key: 'B5', lv: 50, gather: [15, 75], process: [22, 88], combat: [32, 240], refine: [40, 270] },
  { key: 'B6', lv: 62, gather: [19, 114], process: [28, 134], combat: [40, 360], refine: [52, 421] },
  { key: 'B7', lv: 75, gather: [24, 168], process: [35, 196], combat: [50, 525], refine: [66, 624] },
  { key: 'B8', lv: 88, gather: [30, 240], process: [44, 282], combat: [62, 744], refine: [82, 886] },
  { key: 'B9', lv: 100, gather: [36, 338], process: [54, 406], combat: [76, 1072], refine: [100, 1270] },
  { key: 'M1', lv: 120, gather: [44, 462], process: [66, 554], combat: [92, 1449], refine: [120, 1704] },
  { key: 'M2', lv: 140, gather: [52, 624], process: [78, 748], combat: [108, 1944], refine: [140, 2268] },
];
/** 工坊动作:70 级 + 本技能场地 5 级;采集 20s/150xp、加工 30s/180xp、战斗 60s/700xp、精炼 60s/700xp */
const WORKSHOP = { lv: 70, gather: [20, 150], process: [30, 180], combat: [60, 700], refine: [60, 700] };

// ---------------------------------------------------------------- 物品与动作表

/**
 * tier: 9 档主产物(category / sell / buff / carry)
 * rares: [RARE, EPIC, LEGEND];按界段挂:低阶(1/13/25)不出,中阶(37/50/62)只出普通稀有,高阶(75/88/100)再加 EPIC,顶阶(120/140)再加 LEGEND
 * actions: 12 个动作(code, name, name_en),顺序 B1..B9 / M1 / M2 / W
 * inputs: 加工动作的投入(按档位,数组下标 0..11 对应 12 个动作)
 * workshopInputs / workshopYields: W 动作自己一套(采集是转换,加工是战斗向分支)
 */
const SKILLS = [
  {
    code: 'WOOD', kind: 'GATHER', tier: [
      ['PINE_TWIG', '松枝', 'Pine Twig', 'MATERIAL', 2],
      ['DRY_WOOD', '干柴', 'Dry Firewood', 'MATERIAL', 5],
      ['PINE_LOG', '松木', 'Pine Log', 'MATERIAL', 14],
      ['CAMPHOR_WOOD', '香樟木', 'Camphor Wood', 'MATERIAL', 38],
      ['REDWOOD', '红杉木', 'Redwood', 'MATERIAL', 95],
      ['SUNKEN_WOOD', '阴沉木', 'Sunken Wood', 'MATERIAL', 235],
      ['AGARWOOD', '沉香', 'Agarwood', 'MATERIAL', 580],
      ['BLACK_EBONY', '乌木', 'Ebony', 'MATERIAL', 1450],
      ['IRON_BIRCH', '铁桦木', 'Iron Birch', 'MATERIAL', 3600],
    ],
    rares: [
      ['PINE_RESIN', '松脂', 'Pine Resin', 'RARE', 37, 2, 60],
      ['DRAGON_AMBER', '龙涎香', 'Ambergris', 'EPIC', 75, 12, 420],
      ['MILLENNIUM_EBONY', '阴沉木心', 'Millennium Ebony Heart', 'LEGEND', 120, 300, 3200],
    ],
    actions: [
      ['PICK_TWIG', '捡松枝', 'Pick Pine Twigs'],
      ['GATHER_WOOD', '拾干柴', 'Gather Firewood'],
      ['FELL_PINE', '伐松木', 'Fell Pine'],
      ['FELL_CAMPHOR', '伐香樟', 'Fell Camphor'],
      ['FELL_REDWOOD', '伐红杉', 'Fell Redwood'],
      ['RECOVER_SUNKEN', '捞阴沉木', 'Recover Sunken Wood'],
      ['SEEK_AGARWOOD', '寻沉香', 'Seek Agarwood'],
      ['CARVE_EBONY', '凿乌木', 'Carve Ebony'],
      ['FELL_IRONBIRCH', '伐铁桦', 'Fell Iron Birch'],
      ['ANCIENT_HEART', '千年树心', 'Ancient Heartwood'],
      ['GODWOOD_RITE', '神木祭', 'Godwood Rite'],
      ['SORT_TIMBER', '理木换料', 'Sort Timber'],
    ],
    workshop: {
      inputs: [['CAMPHOR_WOOD', 2]],
      yields: [['PINE_LOG', 3], ['DRY_WOOD', 2]],
    },
  },
  {
    code: 'FORAGE', kind: 'GATHER', tier: [
      ['WILD_BERRY', '野莓', 'Wild Berry', 'MATERIAL', 3],
      ['MINT', '薄荷', 'Mint', 'MATERIAL', 4],
      ['MUSHROOM', '菌子', 'Mushroom', 'MATERIAL', 9],
      ['WILD_HONEY', '野蜜', 'Wild Honey', 'MATERIAL', 30],
      ['GINSENG', '山参', 'Mountain Ginseng', 'MATERIAL', 80],
      ['DENDROBIUM', '石斛', 'Dendrobium', 'MATERIAL', 200],
      ['LINGZHI', '灵芝', 'Lingzhi', 'MATERIAL', 500],
      ['SNOW_LOTUS', '雪莲', 'Snow Lotus', 'MATERIAL', 1250],
      ['DRAGON_GRASS', '龙涎草', 'Dragon Grass', 'MATERIAL', 3100],
    ],
    rares: [
      ['FOUR_LEAF', '四叶草', 'Four-leaf Clover', 'RARE', 37, 2, 70],
      ['JADE_LOTUS', '玉莲', 'Jade Lotus', 'EPIC', 75, 12, 460],
      ['NINE_LEAF_GANODERMA', '九叶灵芝', 'Nine-leaf Ganoderma', 'LEGEND', 120, 300, 3200],
    ],
    actions: [
      ['PICK_BERRY', '摘野莓', 'Pick Berries'],
      ['PICK_MINT', '采薄荷', 'Gather Mint'],
      ['PICK_MUSHROOM', '拔菌子', 'Pick Mushrooms'],
      ['GATHER_HONEY', '取野蜜', 'Collect Honey'],
      ['DIG_GINSENG', '挖山参', 'Dig Mountain Ginseng'],
      ['PICK_DENDROBIUM', '采石斛', 'Pick Dendrobium'],
      ['SEEK_LINGZHI', '寻灵芝', 'Seek Lingzhi'],
      ['CLIMB_SNOWLOTUS', '攀雪莲', 'Climb for Snow Lotus'],
      ['TAKE_DRAGONGRASS', '得龙涎草', 'Take Dragon Grass'],
      ['HERB_GATHERING', '百草集', 'Hundred Herbs'],
      ['IMMORTAL_HERB_FEAST', '仙草宴', 'Immortal Herb Feast'],
      ['DRY_HERBS', '晾草药', 'Dry Herbs'],
    ],
    workshop: {
      inputs: [['GINSENG', 1], ['MINT', 3]],
      yields: [['WILD_HONEY', 1], ['MUSHROOM', 2]],
    },
  },
  {
    code: 'FISHING', kind: 'GATHER', tier: [
      ['STREAM_FISH', '溪鱼', 'Stream Fish', 'MATERIAL', 4],
      ['RIVER_SHRIMP', '河虾', 'River Shrimp', 'MATERIAL', 7],
      ['ROCK_FISH', '石斑鱼', 'Rockfish', 'MATERIAL', 16],
      ['SILVER_FISH', '银鳞鱼', 'Silver Fish', 'MATERIAL', 42],
      ['STURGEON', '鲟鱼', 'Sturgeon', 'MATERIAL', 100],
      ['KOI', '锦鲤', 'Koi', 'MATERIAL', 250],
      ['EEL', '鳗鲡', 'Eel', 'MATERIAL', 620],
      ['SHARK', '鲛鱼', 'Shark', 'MATERIAL', 1550],
      ['DRAGON_FISH', '龙鱼', 'Dragon Fish', 'MATERIAL', 3900],
    ],
    rares: [
      ['PEARL', '珍珠', 'Pearl', 'RARE', 37, 2, 90],
      ['NIGHT_PEARL', '夜明珠', 'Night Pearl', 'EPIC', 75, 12, 500],
      ['DRAGON_SINEW', '蛟龙筋', 'Dragon Sinew', 'LEGEND', 120, 300, 3250],
    ],
    actions: [
      ['CATCH_MINNOW', '钓溪鱼', 'Catch Stream Fish'],
      ['CATCH_SHRIMP', '捞河虾', 'Catch Shrimp'],
      ['CATCH_ROCKFISH', '钓石斑鱼', 'Catch Rockfish'],
      ['CATCH_SILVER', '钓银鳞', 'Catch Silver Fish'],
      ['CATCH_STURGEON', '搏鲟鱼', 'Land a Sturgeon'],
      ['CATCH_KOI', '钓锦鲤', 'Catch a Koi'],
      ['NIGHT_EEL', '夜钓鳗鲡', 'Night Eel Fishing'],
      ['DEEP_SHARK', '深海鲛鱼', 'Deep Sea Shark'],
      ['DRAGON_FISH_LEGEND', '龙鱼传说', 'Legend of the Dragon Fish'],
      ['FISH_KING', '鱼王出水', 'Fish King'],
      ['FISH_GOD_RITE', '渔神祭', 'Fisher God Rite'],
      ['SALT_CATCH', '盐渍鱼获', 'Salt the Catch'],
    ],
    workshop: {
      inputs: [['STURGEON', 1]],
      yields: [['SILVER_FISH', 2], ['RIVER_SHRIMP', 3]],
    },
  },
  {
    code: 'STONE', kind: 'GATHER', tier: [
      ['PEBBLE', '卵石', 'Pebble', 'MATERIAL', 2],
      ['BLUESTONE', '青砂石', 'Blue Gritstone', 'MATERIAL', 6],
      ['WHETSTONE', '天然砥石', 'Natural Whetstone', 'MATERIAL', 18],
      ['INKSTONE', '砚石', 'Inkstone', 'MATERIAL', 45],
      ['JADE_ORE', '玉矿', 'Jade Ore', 'MATERIAL', 115],
      ['QUARTZ', '石英', 'Quartz', 'MATERIAL', 290],
      ['INK_JADE', '墨玉', 'Ink Jade', 'MATERIAL', 720],
      ['METEOR_IRON', '陨铁', 'Meteoric Iron', 'MATERIAL', 1800],
      ['STAR_CORE_STONE', '星髓石', 'Star Core Stone', 'MATERIAL', 4500],
    ],
    rares: [
      ['AGATE', '雨花石', 'Agate', 'RARE', 37, 2, 80],
      ['STAR_DUST', '星屑', 'Star Dust', 'EPIC', 75, 12, 460],
      ['SKY_PATCH_STONE', '补天石', 'Sky-Patching Stone', 'LEGEND', 120, 300, 3300],
    ],
    actions: [
      ['PICK_PEBBLE', '拾卵石', 'Pick Pebbles'],
      ['PICK_BLUESTONE', '捡青砂石', 'Gather Blue Gritstone'],
      ['POLISH_WHETSTONE', '磨天然砥石', 'Polish a Natural Whetstone'],
      ['SEEK_INKSTONE', '采砚石', 'Seek Inkstone'],
      ['MINE_JADE', '凿玉矿', 'Mine Jade'],
      ['DIG_QUARTZ', '掘石英', 'Dig Quartz'],
      ['TAKE_INK_JADE', '取墨玉', 'Take Ink Jade'],
      ['DIG_METEOR', '挖陨铁', 'Dig Meteoric Iron'],
      ['MINE_STARSTONE', '采星髓', 'Mine Star Core'],
      ['JADE_HEART', '玉髓之心', 'Heart of Jade'],
      ['MOUNTAIN_RITE', '山神祭', 'Mountain God Rite'],
      ['CUT_JADE', '切玉', 'Cut Jade'],
    ],
    workshop: {
      inputs: [['JADE_ORE', 1]],
      yields: [['INKSTONE', 2], ['WHETSTONE', 3]],
    },
  },
  {
    code: 'RANCH', kind: 'GATHER', tier: [
      ['MILK', '鲜奶', 'Fresh Milk', 'MATERIAL', 6],
      ['EGG', '禽蛋', 'Egg', 'MATERIAL', 9],
      ['WOOL', '羊毛', 'Sheep Wool', 'MATERIAL', 20],
      ['CREAM', '奶油', 'Cream', 'MATERIAL', 34],
      ['CASHMERE', '绒线', 'Cashmere Yarn', 'MATERIAL', 88],
      ['CAMEL_WOOL', '驼绒', 'Camel Wool', 'MATERIAL', 220],
      ['MUSK', '麝香', 'Musk', 'MATERIAL', 550],
      ['FERRET_DOWN', '雪貂绒', 'Ferret Down', 'MATERIAL', 1380],
      ['QILIN_HORN', '麒麟角', 'Qilin Horn', 'MATERIAL', 3450],
    ],
    rares: [
      ['AMBER', '琥珀', 'Amber', 'RARE', 37, 2, 75],
      ['GOLDEN_EGG', '金蛋', 'Golden Egg', 'EPIC', 75, 12, 480],
      ['QILIN_HORN_HEART', '麒麟角髓', 'Qilin Horn Marrow', 'LEGEND', 120, 300, 3300],
    ],
    actions: [
      ['MILK_GOAT', '挤羊奶', 'Milk the Goat'],
      ['COLLECT_EGG', '捡禽蛋', 'Collect Eggs'],
      ['SHEAR_WOOL', '剪羊毛', 'Shear Sheep Wool'],
      ['CHURN_CREAM', '打奶油', 'Churn Cream'],
      ['COMB_CASHMERE', '梳绒线', 'Comb Cashmere'],
      ['COMB_CAMEL', '剪驼绒', 'Comb Camel Wool'],
      ['TAKE_MUSK', '取麝香', 'Take Musk'],
      ['COLLECT_FERRET', '收雪貂绒', 'Collect Ferret Down'],
      ['QILIN_HORN_ACTION', '得麒麟角', 'Take a Qilin Horn'],
      ['HERD_BLESSING', '牧神祝福', 'Herder Blessing'],
      ['HERD_FEAST', '百畜宴', 'Herd Feast'],
      ['RUN_FODDER', '配饲料', 'Mix Fodder'],
    ],
    workshop: {
      inputs: [['WHEAT', 3]],
      yields: [['MILK', 2], ['EGG', 2]],
    },
  },
  {
    code: 'FARM', kind: 'GATHER', tier: [
      ['BEAN', '豆子', 'Beans', 'MATERIAL', 4],
      ['WHEAT', '小麦', 'Wheat', 'MATERIAL', 6],
      ['MILLET', '小米', 'Millet', 'MATERIAL', 9],
      ['BARLEY', '大麦', 'Barley', 'MATERIAL', 20],
      ['BUCKWHEAT', '荞麦', 'Buckwheat', 'MATERIAL', 68],
      ['RICE', '稻米', 'Rice', 'MATERIAL', 170],
      ['SESAME', '芝麻', 'Sesame', 'MATERIAL', 430],
      ['BLACK_SESAME', '黑芝麻', 'Black Sesame', 'MATERIAL', 1080],
      ['IMMORTAL_PEACH', '仙桃', 'Immortal Peach', 'MATERIAL', 2700],
    ],
    rares: [
      ['OLD_COIN', '古铜钱', 'Old Coin', 'RARE', 37, 2, 65],
      ['FIVE_COLOR_COTTON', '五彩棉', 'Five-color Cotton', 'EPIC', 75, 12, 440],
      ['AUSPICIOUS_GRAIN', '嘉禾穗', 'Auspicious Grain Ear', 'LEGEND', 120, 300, 3200],
    ],
    actions: [
      ['SOW_BEAN', '种豆', 'Sow Beans'],
      ['HARVEST_WHEAT', '收麦', 'Harvest Wheat'],
      ['HARVEST_MILLET', '收谷子', 'Harvest millet'],
      ['REAP_BARLEY', '割大麦', 'Reap Barley'],
      ['HARVEST_BUCKWHEAT', '割荞麦', 'Reap buckwheat'],
      ['HARVEST_RICE', '收稻米', 'Harvest Rice'],
      ['PRESS_SESAME', '榨芝麻', 'Press Sesame'],
      ['HARVEST_BLACK_SESAME', '打黑芝麻', 'Thresh Black Sesame'],
      ['PICK_PEACH', '摘仙桃', 'Pick an Immortal Peach'],
      ['FIVE_GRAIN', '五谷丰', 'Five Grain Harvest'],
      ['EARTH_RITE', '社日祭', 'Earth God Rite'],
      ['THRESH_GRAIN', '脱粒', 'Thresh Grain'],
    ],
    workshop: {
      inputs: [['BARLEY', 2]],
      yields: [['WHEAT', 3], ['BEAN', 2]],
    },
  },

  {
    code: 'COOKING', kind: 'PROCESS', tier: [
      ['RICE_MEAL', '豆面饼', 'Bean flatbread', 'FOOD', 29, ['SPEED', 'ALL', 600, 20]],
      ['FISH_SOUP', '溪鱼汤', 'Fish Soup', 'FOOD', 81, ['SPEED', 'ALL', 800, 20]],
      ['MUSHROOM_STEW', '菌菇煲', 'Mushroom Stew', 'FOOD', 105, ['XP', 'ALL', 1000, 25]],
      ['HONEY_FRUIT', '蜜渍果', 'Honeyed Fruit', 'FOOD', 135, ['XP', 'ALL', 1200, 25]],
      ['HERBAL_FEAST', '百草宴', 'Herbal Feast', 'FOOD', 226, ['SPEED', 'ALL', 1500, 20]],
      ['BUDDHA_JUMP', '佛跳墙', 'Buddha Jumps Over the Wall', 'FOOD', 874, ['XP', 'ALL', 1500, 25]],
      ['EIGHT_TREASURE', '八珍席', 'Eight Treasure Banquet', 'FOOD', 1596, ['SPEED', 'ALL', 1500, 30]],
      ['IMPERIAL_DISH', '御膳', 'Imperial Dish', 'FOOD', 4294, ['XP', 'ALL', 1800, 30]],
      ['IMMORTAL_BANQUET', '仙宴', 'Immortal Banquet', 'FOOD', 11020, ['SPEED', 'ALL', 2000, 30]],
    ],
    combat: [
      ['FIELD_RATION', '行军干粮', 'Field Ration', 'FOOD', 2326, ['HEAL', 'COMBAT', 800, 20]],
      ['HERBAL_MEAL', '药膳', 'Medicinal Meal', 'FOOD', 6262, ['HEAL', 'COMBAT', 1200, 30]],
      ['NINE_TREASURE_STEW', '九珍炖', 'Nine Treasure Stew', 'FOOD', 48431, ['HEAL', 'COMBAT', 1800, 40]],
      ['FEAST_OF_VALOR', '壮行宴', 'Feast of Valor', 'FOOD', 75924, ['HEAL', 'COMBAT', 2500, 45]],
    ],
    rares: [
      ['STAR_SHARD', '星辉碎屑', 'Star Shard', 'RARE', 37, 2, 100],
      ['FLAVOR_CRYSTAL', '百味晶', 'Flavor Crystal', 'EPIC', 75, 12, 470],
      ['CHEF_SCROLL', '食神谱', 'Chef God Scroll', 'LEGEND', 120, 300, 3200],
    ],
    actions: [
      ['COOK_RICE', '烙豆面饼', 'Cook bean flatbread'],
      ['COOK_SOUP', '煮溪鱼汤', 'Cook Fish Soup'],
      ['COOK_STEW', '炖菌菇煲', 'Braise Mushroom Stew'],
      ['COOK_HONEY_FRUIT', '熬蜜渍果', 'Simmer Honeyed Fruit'],
      ['COOK_FEAST', '烹百草宴', 'Cook an Herbal Feast'],
      ['BRAISE_BUDDHA', '煨佛跳墙', 'Braise Buddha Jumps Over the Wall'],
      ['EIGHT_TREASURE_SEAT', '摆八珍席', 'Lay the Eight Treasure Banquet'],
      ['MAKE_IMPERIAL', '制御膳', 'Prepare an Imperial Dish'],
      ['HOLD_IMMORTAL', '办仙宴', 'Hold an Immortal Banquet'],
      ['SEVEN_STAR', '七星宴', 'Seven Star Banquet'],
      ['GRANDMASTER_FEAST', '宗师宴', 'Grandmaster Feast'],
      ['PREP_BANQUET', '备宴', 'Prepare Banquet Supplies'],
    ],
    inputs: [
      [['BEAN', 2]],
      [['SALTED_MINNOW', 1], ['PINE_TWIG', 1]],
      [['MUSHROOM', 2], ['DRY_WOOD', 1]],
      [['WILD_BERRY', 3], ['WILD_HONEY', 1]],
      [['GINSENG', 1], ['MUSHROOM', 3], ['WHEAT', 2]],
      [['CURED_STURGEON', 1], ['WILD_HONEY', 2]],
      [['LINGZHI', 1], ['RICE', 2]],
      [['SNOW_LOTUS', 1], ['CURED_STURGEON', 1], ['RICE', 3]],
      [['DRAGON_GRASS', 1], ['IMMORTAL_PEACH', 1]],
      null, null, null,
    ],
    mastery: [
      { inputs: [['IMMORTAL_BANQUET', 2], ['QILIN_HORN', 1]], yields: [['NINE_TREASURE_STEW', 1]] },
      { inputs: [['IMMORTAL_BANQUET', 3], ['QILIN_HORN', 2]], yields: [['FEAST_OF_VALOR', 1]] },
    ],
    workshop: {
      inputs: [['HERBAL_FEAST', 1], ['BUDDHA_JUMP', 5]],
      yields: [['FIELD_RATION', 1], ['HERBAL_MEAL', 1]],
    },
  },
  {
    code: 'BREWING', kind: 'PROCESS', tier: [
      ['BERRY_WINE', '莓子酿', 'Berry Wine', 'DRINK', 20, ['SPEED', 'ALL', 500, 20]],
      ['MINT_DEW', '薄荷露', 'Mint Dew', 'DRINK', 43, ['XP', 'ALL', 600, 25]],
      ['SPRING_BREW', '清泉酿', 'Spring Brew', 'DRINK', 44, ['SPEED', 'ALL', 700, 20]],
      ['AGED_WINE', '陈年酿', 'Aged Wine', 'DRINK', 170, ['XP', 'ALL', 800, 25]],
      ['GINSENG_BREW', '参茸酒', 'Ginseng Brew', 'DRINK', 380, ['RARE', 'ALL', 800, 25]],
      ['HUA_DIAO', '花雕', 'Hua Diao', 'DRINK', 1299, ['RARE', 'ALL', 1000, 25]],
      ['NU_ER_HONG', '女儿红', "Nu'er Hong", 'DRINK', 2413, ['RARE', 'ALL', 1200, 30]],
      ['DRAGON_BREW', '龙涎酿', 'Dragon Brew', 'DRINK', 7998, ['RARE', 'ALL', 1300, 30]],
      ['IMMORTAL_BREW', '仙醪', 'Immortal Brew', 'DRINK', 9715, ['RARE', 'ALL', 1500, 30]],
    ],
    combat: [
      ['BRAVE_WINE', '壮行酒', 'Wine of Valor', 'DRINK', 280, ['POWER', 'COMBAT', 600, 20]],
      ['FIRE_BREW', '烈火酿', 'Fire Brew', 'DRINK', 1889, ['POWER', 'COMBAT', 1200, 30]],
    ],
    rares: [
      ['WINE_YEAST_CRYSTAL', '酒曲晶', 'Wine Yeast Crystal', 'RARE', 37, 2, 95],
      ['CENTURY_WINE_HEART', '百年酒心', 'Century Wine Heart', 'EPIC', 75, 12, 480],
      ['IMMORTAL_DEW', '醉仙露', 'Immortal Dew', 'LEGEND', 120, 300, 3100],
    ],
    actions: [
      ['BREW_BERRY', '酿莓子酒', 'Brew Berry Wine'],
      ['BREW_MINT', '蒸薄荷露', 'Distill Mint Dew'],
      ['BREW_SPRING', '酿清泉酿', 'Brew Spring Wine'],
      ['BREW_AGED', '窖陈年酿', 'Cellar Aged Wine'],
      ['BREW_GINSENG', '浸参茸酒', 'Steep Ginseng Wine'],
      ['SEAL_HUADIAO', '封花雕', 'Seal Hua Diao'],
      ['BURY_NUERHONG', '埋女儿红', "Bury Nu'er Hong"],
      ['TAKE_DRAGONBREW', '取龙涎酿', 'Draw Dragon Brew'],
      ['MAKE_IMMORTAL_BREW', '成仙醪', 'Finish Immortal Brew'],
      ['CENTURY_CELLAR', '百年窖', 'Century Cellar'],
      ['DRUNK_IMMORTAL', '醉仙酿', 'Drunken Immortal Brew'],
      ['BLEND_WINE', '调酒', 'Blend Wine'],
    ],
    inputs: [
      [['WILD_BERRY', 3]],
      [['MINT', 3]],
      [['MINT', 2], ['DRY_WOOD', 1]],
      [['BERRY_WINE', 2], ['WILD_HONEY', 1]],
      [['GINSENG', 2], ['BARLEY', 2]],
      [['AGED_WINE', 2], ['RICE', 2]],
      [['GINSENG_BREW', 2], ['RICE', 3]],
      [['HUA_DIAO', 1], ['DRAGON_GRASS', 1]],
      [['NU_ER_HONG', 1], ['CLOUDBERRY', 1]],
      null, null, null,
    ],
    mastery: [
      { inputs: [['DRAGON_BREW', 2], ['BARLEY', 2]], yields: [['IMMORTAL_BREW', 3]] },
      { inputs: [['IMMORTAL_BREW', 2], ['SESAME', 2]], yields: [['FIRE_BREW', 20]] },
    ],
    workshop: {
      inputs: [['AGED_WINE', 1], ['HUA_DIAO', 1]],
      yields: [['BRAVE_WINE', 2], ['FIRE_BREW', 1]],
      supply: ['LAMP_OIL', 4],
    },
  },
  {
    code: 'DAIRY', kind: 'PROCESS', tier: [
      ['FRESH_CHEESE', '鲜酪', 'Fresh Cheese', 'FOOD', 34, ['YIELD', 'ALL', 500, 30]],
      ['BUTTER', '黄油', 'Butter', 'FOOD', 129, ['YIELD', 'ALL', 600, 30]],
      ['AGED_CHEESE', '熟成酪', 'Aged Cheese', 'FOOD', 130, ['YIELD', 'ALL', 800, 30]],
      ['CREAM_CAKE', '奶糕', 'Cream Cake', 'FOOD', 302, ['YIELD', 'ALL', 800, 45]],
      ['CASHMERE_CHEESE', '绒酪', 'Cashmere Cheese', 'FOOD', 296, ['YIELD', 'ALL', 1000, 45]],
      ['GHEE', '酥油', 'Ghee', 'FOOD', 514, ['YIELD', 'ALL', 1200, 45]],
      ['MILK_TEA', '奶茶', 'Milk Tea', 'DRINK', 152, ['SPEED', 'ALL', 700, 30]],
      ['MILK_SKIN', '奶皮子', 'Milk Skin', 'FOOD', 999, ['YIELD', 'ALL', 900, 30]],
      ['JADE_MILK', '玉乳饮', 'Jade Milk', 'DRINK', 1539, ['HEAL', 'COMBAT', 1000, 30]],
    ],
    extra: [
      ['BUTTER_TEA', '酥油茶', 'Butter Tea', 'DRINK', 492, ['SPEED', 'ALL', 800, 30]],
    ],
    rares: [
      ['MILK_GOLD', '奶酥金', 'Milk Gold', 'RARE', 37, 2, 85],
      ['SNOW_MILK_CRYSTAL', '雪域乳晶', 'Snow Milk Crystal', 'EPIC', 75, 12, 470],
      ['JADE_MILK_DEW', '玉乳琼浆', 'Jade Milk Dew', 'LEGEND', 120, 300, 3250],
    ],
    actions: [
      ['SET_CHEESE', '点鲜酪', 'Set Fresh Cheese'],
      ['CHURN_BUTTER', '打黄油', 'Churn Butter'],
      ['AGE_CHEESE', '熟成酪', 'Age the Cheese'],
      ['BAKE_CREAM_CAKE', '蒸奶糕', 'Steam Cream Cake'],
      ['MAKE_CASHMERE_CHEESE', '制绒酪', 'Make Cashmere Cheese'],
      ['RENDER_GHEE', '炼酥油', 'Render Ghee'],
      ['BOIL_MILK_TEA', '煮奶茶', 'Boil Milk Tea'],
      ['DRY_BUTTER_TEA', '晾奶皮子', 'Dry Milk Skin'],
      ['SET_JADE_MILK', '凝玉乳饮', 'Set Jade Milk'],
      ['MILK_RITE', '乳神祭', 'Milk God Rite'],
      ['SNOW_FEAST', '雪域奶宴', 'Snowland Milk Feast'],
      ['PRESS_WHEEL', '压轮', 'Press the Wheel'],
    ],
    inputs: [
      [['MILK', 3]],
      [['CREAM', 2]],
      [['FRESH_CHEESE', 1], ['EWE_MILK', 2]],
      [['BUTTER', 1], ['WHEAT_FLOUR', 1], ['DUCK_EGG', 1]],
      [['CASHMERE', 1], ['CREAM', 2]],
      [['BUTTER', 2], ['MILK', 2]],
      [['MILK', 2], ['SILK_LEAF', 1]],
      [['GHEE', 1], ['MILK', 2]],
      [['CASHMERE_CHEESE', 1], ['GHEE', 1]],
      null, null, null,
    ],
    mastery: [
      { inputs: [['GHEE', 2], ['QILIN_HORN', 1]], yields: [['JADE_MILK', 5]] },
      { inputs: [['GHEE', 3], ['BUTTER', 2], ['QILIN_HORN', 1]], yields: [['JADE_MILK', 6]] },
    ],
    workshop: {
      inputs: [['AGED_CHEESE', 1], ['BUTTER', 1]],
      yields: [['BUTTER_TEA', 1]],
    },
  },
  {
    code: 'SEWING', kind: 'PROCESS', tier: [
      ['LINEN_CLOTH', '亚麻布', 'Linen Cloth', 'PRODUCT', 51],
      ['WOOL_CLOTH', '羊毛呢', 'Wool Cloth', 'PRODUCT', 76],
      ['SILK_BOLT', '绢帛', 'Silk Bolt', 'PRODUCT', 388],
      ['PADDED_COAT', '棉袍', 'Padded Coat', 'PRODUCT', 484],
      ['BROCADE', '云锦', 'Brocade', 'PRODUCT', 1640],
      ['SHU_BROCADE', '蜀锦', 'Shu Brocade', 'PRODUCT', 1990],
      ['MERMAID_SILK', '鲛绡', 'Mermaid Silk', 'PRODUCT', 5325],
      ['DRAGON_SATIN', '龙绸', 'Dragon Satin', 'PRODUCT', 10894],
      ['SILKWORM_ROBE', '天蚕衣', 'Silkworm Robe', 'PRODUCT', 21199],
    ],
    rares: [
      ['GOLD_SILK', '金蚕丝', 'Golden Silk', 'RARE', 37, 2, 105],
      ['PEACOCK_THREAD', '孔雀羽线', 'Peacock Feather Thread', 'EPIC', 75, 12, 490],
      ['TENCEL_COCOON', '天蚕茧', 'Tencel Cocoon', 'LEGEND', 120, 300, 3300],
    ],
    actions: [
      ['WEAVE_LINEN', '织亚麻布', 'Weave Linen'],
      ['WEAVE_WOOL', '纺羊毛呢', 'Spin Wool Cloth'],
      ['WEAVE_SILK', '织绢帛', 'Weave Silk'],
      ['SEW_COAT', '缝棉袍', 'Sew a Padded Coat'],
      ['WEAVE_BROCADE', '绣云锦', 'Embroider Brocade'],
      ['WEAVE_SHU', '织蜀锦', 'Weave Shu Brocade'],
      ['CUT_MERMAID_SILK', '裁鲛绡', 'Cut Mermaid Silk'],
      ['EMBROIDER_DRAGON', '绣龙绸', 'Embroider Dragon Satin'],
      ['SEW_SILKWORM_ROBE', '缝天蚕衣', 'Sew a Silkworm Robe'],
      ['PATCHWORK_ROBE', '百衲衣', 'Patchwork Robe'],
      ['WEDDING_DRESS', '嫁衣', 'Wedding Dress'],
      ['DYE_CLOTH', '染布', 'Dye Cloth'],
    ],
    inputs: [
      [['FLAX', 3]],
      [['WOOL', 2]],
      [['SILK_LEAF', 3]],
      [['WOOL_CLOTH', 2], ['LINEN_CLOTH', 2]],
      [['SILK_BOLT', 2], ['CASHMERE', 1]],
      [['SILK_BOLT', 2], ['SILK_LEAF', 4]],
      [['BROCADE', 1], ['SILK_BOLT', 3]],
      [['MERMAID_SILK', 1], ['SILK_LEAF', 6]],
      [['DRAGON_SATIN', 1], ['CASHMERE', 3]],
      null, null, null,
    ],
    mastery: [
      { inputs: [['BROCADE', 7], ['LINEN_CLOTH', 11]], yields: [['SILKWORM_ROBE', 1]] },
      { inputs: [['DRAGON_SATIN', 2], ['SHU_BROCADE', 2]], yields: [['SILKWORM_ROBE', 2]] },
    ],
    workshop: {
      inputs: [['FLAX', 5], ['SILK_LEAF', 4]],
      yields: [['LINEN_CLOTH', 2], ['SILK_BOLT', 1]],
      supply: ['TALISMAN_PAPER', 4],
    },
  },
  {
    code: 'CRAFT', kind: 'PROCESS', tier: [
      ['WOODEN_BUCKET', '木桶', 'Wooden Bucket', 'MATERIAL', 15],
      ['WOODEN_STOOL', '木凳', 'Wooden Stool', 'PRODUCT', 38],
      ['STONE_MILL', '石磨', 'Stone Mill', 'PRODUCT', 61],
      ['WOODEN_BOX', '木匣', 'Wooden Box', 'PRODUCT', 179],
      ['REDWOOD_CABINET', '红木柜', 'Redwood Cabinet', 'PRODUCT', 446],
      ['CARVED_SHELF', '雕花架', 'Carved Shelf', 'PRODUCT', 1112],
      ['SANDALWOOD_SCREEN', '黄杨木屏', 'Boxwood Screen', 'PRODUCT', 1319],
      ['MECHANISM_BOX', '机关匣', 'Mechanism Box', 'PRODUCT', 6612],
      ['LU_BAN_LOCK', '鲁班锁', 'Lu Ban Lock', 'PRODUCT', 8208],
    ],
    rares: [
      ['LU_BAN_RULER', '鲁班尺', 'Lu Ban Ruler', 'RARE', 37, 2, 110],
      ['MASTER_WORK_BOX', '公输机匣', "Master's Mechanism Box", 'EPIC', 75, 12, 470],
      ['HEAVEN_CRAFT_SCROLL', '天工图谱', 'Heaven Craft Scroll', 'LEGEND', 120, 300, 3400],
    ],
    actions: [
      ['CRAFT_BASIN', '箍木桶', 'Hoop a Bucket'],
      ['CRAFT_STOOL', '做木凳', 'Make a Stool'],
      ['CRAFT_MILL', '凿石磨', 'Carve a Stone Mill'],
      ['CRAFT_BOX', '打木匣', 'Build a Wooden Box'],
      ['CRAFT_CABINET', '制红木柜', 'Make a Redwood Cabinet'],
      ['CARVE_SHELF', '雕花架', 'Carve a Shelf'],
      ['BUILD_SCREEN', '装黄杨木屏', 'Assemble a Boxwood Screen'],
      ['BUILD_MECHANISM', '造机关匣', 'Build a Mechanism Box'],
      ['SOLVE_LUBAN_LOCK', '解鲁班锁', 'Solve the Lu Ban Lock'],
      ['LU_BAN_RITE', '鲁班祭', 'Lu Ban Rite'],
      ['HEAVEN_WORKSHOP', '天工坊', 'Heavenly Workshop'],
      ['REPAIR_BENCH', '修工作台', 'Repair the Workbench'],
    ],
    inputs: [
      [['PINE_TWIG', 4]],
      [['DRY_WOOD', 4]],
      [['BLUESTONE', 3], ['PINE_LOG', 1]],
      [['CAMPHOR_WOOD', 2], ['WHETSTONE', 1]],
      [['REDWOOD', 2], ['INKSTONE', 1]],
      [['SUNKEN_WOOD', 2], ['JADE_ORE', 1]],
      [['AGARWOOD', 1], ['CAMPHOR_WOOD', 3]],
      [['BLACK_EBONY', 2], ['QUARTZ', 2]],
      [['IRON_BIRCH', 1], ['INK_JADE', 1]],
      null, null, null,
    ],
    mastery: [
      { inputs: [['BLACK_EBONY', 2], ['JADE_ORE', 3]], yields: [['MECHANISM_BOX', 1]] },
      { inputs: [['IRON_BIRCH', 2], ['QUARTZ', 3]], yields: [['LU_BAN_LOCK', 2]] },
    ],
    workshop: {
      inputs: [['WOODEN_BOX', 1], ['STONE_MILL', 1]],
      yields: [['WOODEN_STOOL', 3], ['WOODEN_BUCKET', 2]],
      supply: ['ARROW', 10],
    },
  },
  // ---- 战斗(计划 §6.3):补给链在 P3 接上,现在动作不耗材;胜负由战力档判定 ----
  {
    code: 'HUNT', kind: 'COMBAT', tier: [
      ['RABBIT_FUR', '兔毛', 'Rabbit Fur', 'MATERIAL', 3],
      ['PHEASANT_FEATHER', '雉羽', 'Pheasant Feather', 'MATERIAL', 6],
      ['DEER_ANTLER', '鹿角', 'Deer Antler', 'MATERIAL', 17],
      ['WOLF_FANG', '狼牙', 'Wolf Fang', 'MATERIAL', 46],
      ['BEAR_GALL', '熊胆', 'Bear Gall', 'MATERIAL', 114],
      ['TIGER_BONE', '虎骨', 'Tiger Bone', 'MATERIAL', 282],
      ['LEOPARD_HIDE', '豹皮', 'Leopard Hide', 'MATERIAL', 696],
      ['JIAO_SINEW', '蛟筋', 'Jiao Sinew', 'MATERIAL', 1740],
      ['DRAGON_SCALE', '龙鳞', 'Dragon Scale', 'MATERIAL', 4320],
    ],
    rares: [
      ['BEAST_KING_TOOTH', '兽王牙', 'Beast King Tooth', 'RARE', 1, 2, 120],
      ['DRAGON_SCALE_SHARD', '龙鳞片', 'Dragon Scale Shard', 'LEGEND', 120, 300, 3300],
    ],
    actions: [
      ['HUNT_RABBIT', '猎野兔', 'Hunt a Rabbit'],
      ['SHOOT_PHEASANT', '射雉鸡', 'Shoot a Pheasant'],
      ['TRACK_DEER', '追鹿', 'Track a Deer'],
      ['FIGHT_WOLF', '斗狼', 'Fight a Wolf'],
      ['HUNT_BEAR', '猎熊', 'Hunt a Bear'],
      ['AMBUSH_TIGER', '伏虎', 'Ambush a Tiger'],
      ['CHASE_LEOPARD', '逐豹', 'Chase a Leopard'],
      ['BIND_JIAO', '缚蛟', 'Bind a Jiao'],
      ['SLAY_DRAGON', '屠龙', 'Slay a Dragon'],
      ['BEAST_KING', '百兽王', 'King of Beasts'],
      ['HUNT_RITE', '猎神祭', 'Hunt Rite'],
      ['PIERCE_CLOUD', '一箭穿云', 'Piercing Arrow'],
    ],
    workshop: { inputs: [], yields: [['DRAGON_SCALE', 3]] },
  },
  {
    code: 'WARD', kind: 'COMBAT', tier: [
      ['NIGHT_DEW', '夜露', 'Night Dew', 'MATERIAL', 3],
      ['LAMP_FLOWER', '灯花', 'Lamp Flower', 'MATERIAL', 6],
      ['WATCH_TALISMAN', '守夜符', 'Watch Talisman', 'MATERIAL', 17],
      ['BRONZE_BELL', '铜铃', 'Bronze Bell', 'MATERIAL', 46],
      ['CINNABAR', '朱砂', 'Cinnabar', 'MATERIAL', 114],
      ['PEACH_NAIL', '桃木钉', 'Peach Wood Nail', 'MATERIAL', 282],
      ['SOUL_NAIL', '镇魂钉', 'Soul Nail', 'MATERIAL', 696],
      ['QILIN_LAMP', '麒麟灯', 'Qilin Lamp', 'MATERIAL', 1740],
      ['ETERNAL_WICK', '不灭灯心', 'Eternal Wick', 'MATERIAL', 4320],
    ],
    rares: [
      ['ETERNAL_WICK_CORE', '长明灯芯', 'Eternal Lamp Core', 'RARE', 1, 2, 130],
      ['HOUSE_GUARD_BELL', '镇宅铃', 'House Guard Bell', 'EPIC', 75, 12, 430],
    ],
    actions: [
      ['NIGHT_PATROL', '巡更', 'Night Patrol'],
      ['GUARD_GRANARY', '守谷仓', 'Guard the Granary'],
      ['FIGHT_MOUNTAIN_SPIRIT', '斗山魈', 'Fight a Mountain Spirit'],
      ['CALM_NIGHT_CRY', '镇夜哭', 'Calm the Night Cry'],
      ['GUARD_VILLAGE_GATE', '护村口', 'Guard the Village Gate'],
      ['GUARD_ANCESTRAL_HALL', '守祠堂', 'Guard the Ancestral Hall'],
      ['FIGHT_YAKSHA', '战夜叉', 'Fight a Yaksha'],
      ['WARD_HOUSE', '镇宅', 'Ward the House'],
      ['ETERNAL_LIGHT', '长明不灭', 'Eternal Light'],
      ['WARD_RITE', '守夜祭', 'Night Watch Rite'],
      ['TEN_THOUSAND_LIGHTS', '万家灯火', 'Ten Thousand Lights'],
      ['ETERNAL_LAMP', '长明灯', 'Eternal Lamp'],
    ],
    workshop: { inputs: [], yields: [['ETERNAL_WICK', 3]] },
  },
  {
    code: 'EXORCISE', kind: 'COMBAT', tier: [
      ['TALISMAN_ASH', '符灰', 'Talisman Ash', 'MATERIAL', 3],
      ['YIN_JADE', '阴玉', 'Yin Jade', 'MATERIAL', 6],
      ['DEMON_CRYSTAL', '妖晶', 'Demon Crystal', 'MATERIAL', 17],
      ['GHOST_ORCHID', '幽兰', 'Ghost Orchid', 'MATERIAL', 46],
      ['SOUL_FIRE', '魂火', 'Soul Fire', 'MATERIAL', 114],
      ['DEMON_SEAL', '镇魔印', 'Demon Seal', 'MATERIAL', 282],
      ['PURE_LOTUS', '净莲', 'Pure Lotus', 'MATERIAL', 696],
      ['MOONSTONE', '太阴石', 'Moonstone', 'MATERIAL', 1740],
      ['NINE_NETHER_PEARL', '九幽珠', 'Nine Nether Pearl', 'MATERIAL', 4320],
    ],
    rares: [
      ['SOUL_CALM_JADE', '镇魂玉', 'Soul Calming Jade', 'RARE', 1, 2, 135],
      ['NINE_NETHER_HEART', '九幽心', 'Nine Nether Heart', 'EPIC', 75, 12, 445],
    ],
    actions: [
      ['CLEAN_HOUSE', '净宅', 'Purify the House'],
      ['DRIVE_FRIGHT', '驱惊', 'Drive Away Fright'],
      ['BREAK_CURSE', '破煞', 'Break the Curse'],
      ['CAPTURE_DEMON', '收妖', 'Capture a Demon'],
      ['CALM_SOUL', '镇魂', 'Calm the Soul'],
      ['FERRY_GHOST', '渡幽', 'Ferry the Ghost'],
      ['SLAY_PHANTOM', '斩魅', 'Slay a Phantom'],
      ['SEAL_DEMON', '封魔', 'Seal the Demon'],
      ['PURGE_EVIL', '诛邪', 'Purge Evil'],
      ['TAIYI_CLEANSE', '太一净世', 'Taiyi Cleansing'],
      ['LUOTIAN_RITE', '罗天大醮', 'Luotian Grand Rite'],
      ['SEAL_NINE_NETHER', '九幽封', 'Seal the Nine Nethers'],
    ],
    workshop: { inputs: [], yields: [['NINE_NETHER_PEARL', 3]] },
  },
  // ---- 精炼(计划 §6.4):3 门,动作耗材;9 档产物只归本门,同时是本门工具升阶材料 ----
  {
    code: 'ALCHEMY', kind: 'REFINE', tier: [
      ['STOP_BLEED', '止血散', 'Bleed-Stopping Powder', 'PRODUCT', 20],
      ['EYE_DEW', '明目露', 'Bright-Eye Dew', 'PRODUCT', 32],
      ['LIGHT_BODY', '轻身散', 'Light-Body Powder', 'PRODUCT', 75],
      ['CALM_OINTMENT', '凝神膏', 'Calming Ointment', 'PRODUCT', 170],
      ['POISON_VENOM', '淬毒液', 'Venom Essence', 'PRODUCT', 400],
      ['REJUVENATE_PILL', '回春丹', 'Rejuvenation Pill', 'PRODUCT', 950],
      ['BARRIER_PILL', '破障丹', 'Barrier-Breaking Pill', 'PRODUCT', 2300],
      ['NINE_TURN_PILL', '九转丹', 'Nine-Turn Pill', 'PRODUCT', 5400],
      ['TAIYI_PILL', '太一丹', 'Taiyi Pill', 'PRODUCT', 12500],
    ],
    rares: [
      ['HERB_ESSENCE', '灵草精华', 'Herb Essence', 'RARE', 37, 2, 140],
      ['NINE_TURN_CINNABAR', '九转丹砂', 'Nine-Turn Cinnabar', 'EPIC', 75, 12, 470],
      ['TAIYI_TRUE_WATER', '太一真水', 'Taiyi True Water', 'LEGEND', 120, 300, 3500],
    ],
    actions: [
      ['GRIND_STOP_BLEED', '研止血散', 'Grind Bleed-Stopping Powder'],
      ['BREW_EYE_DEW', '熬明目露', 'Brew Bright-Eye Dew'],
      ['MIX_LIGHT_BODY', '配轻身散', 'Mix Light-Body Powder'],
      ['REFINE_CALM_OINTMENT', '炼凝神膏', 'Refine Calming Ointment'],
      ['STEEP_VENOM', '淬毒液', 'Steep Venom Essence'],
      ['MAKE_REJUVENATE', '制回春丹', 'Make Rejuvenation Pills'],
      ['MAKE_BARRIER_PILL', '炼破障丹', 'Refine Barrier-Breaking Pills'],
      ['CAST_NINE_TURN', '炼九转丹', 'Refine Nine-Turn Pills'],
      ['CAST_TAIYI', '炼太一丹', 'Refine Taiyi Pills'],
      ['PHILOSOPHER_STONE', '贤者之石', "Philosopher's Stone"],
      ['NINE_TURN_RITE', '丹成九转', 'Nine-Turn Rite'],
      ['TRANSMUTE_GOLD', '点石成金', 'Transmute Gold'],
    ],
    inputs: [
      [['WILD_BERRY', 3], ['RABBIT_FUR', 1]],
      [['MINT', 3], ['NIGHT_DEW', 2]],
      [['MUSHROOM', 2], ['PHEASANT_FEATHER', 2]],
      [['WILD_HONEY', 2], ['DEER_ANTLER', 1]],
      [['GINSENG', 1], ['WOLF_FANG', 2]],
      [['DENDROBIUM', 2], ['BEAR_GALL', 1]],
      [['LINGZHI', 1], ['TIGER_BONE', 1]],
      [['SNOW_LOTUS', 1], ['LEOPARD_HIDE', 1]],
      [['DRAGON_GRASS', 1], ['JIAO_SINEW', 1]],
      null, null, null,
    ],
    // 熟练两段:九转丹砂炼出贤者之酿,再以贤者之酿成就太一金丹
    mastery: [
      { inputs: [['TAIYI_PILL', 2], ['SOUL_FIRE', 2]], yields: [['PHILOSOPHER_ELIXIR', 1]] },
      { inputs: [['PHILOSOPHER_ELIXIR', 1], ['SOUL_FIRE', 4]], yields: [['TAIYI_GOLD', 1]] },
    ],
    // 只有熟练动作才出的两味大丹(与灶台的九珍炖/壮行宴同规格)
    extra: [
      ['PHILOSOPHER_ELIXIR', '贤者之酿', "Philosopher's Elixir", 'PRODUCT', 48000],
      ['TAIYI_GOLD', '太一金丹', 'Taiyi Golden Pill', 'PRODUCT', 92000],
    ],
    // 点石成金:把回春丹点成通用药剂,战斗补给(驱邪精英战)从这里来
    // 点石成金:草药与碎石熬成成批药剂(战斗耗材的自产线)
    workshop: {
      inputs: [['MINT', 2], ['WILD_BERRY', 4]],
      yields: [['POTION', 10]],
    },
  },
  {
    code: 'SMITH', kind: 'REFINE', tier: [
      ['ROUGH_GRIND', '粗砺石', 'Coarse Whetstone', 'MATERIAL', 18],
      ['IRON_SAND', '精铁砂', 'Fine Iron Sand', 'MATERIAL', 110],
      ['QUENCH_OIL', '淬火油', 'Quenching Oil', 'MATERIAL', 200],
      ['BLADE_PASTE', '磨刃膏', 'Blade Paste', 'MATERIAL', 610],
      ['STAR_STEEL', '星纹钢', 'Star-Veined Steel', 'MATERIAL', 1315],
      ['DARK_IRON', '玄铁锭', 'Dark Iron Ingot', 'MATERIAL', 4500],
      ['COLD_IRON', '寒铁', 'Cold Iron', 'MATERIAL', 5850],
      ['METEOR_CORE', '陨星核', 'Meteor Core', 'MATERIAL', 17300],
      ['HEAVEN_STONE', '天工石', 'Heavenwork Stone', 'MATERIAL', 35000],
    ],
    rares: [
      ['STAR_VEIN_IRON', '星纹铁', 'Star-Vein Iron', 'RARE', 37, 2, 150],
      ['METEOR_CRYSTAL', '天外陨晶', 'Meteoric Crystal', 'EPIC', 75, 12, 500],
      ['HEAVEN_ESSENCE', '天工精髓', 'Heavenwork Essence', 'LEGEND', 120, 300, 3700],
    ],
    actions: [
      ['GRIND_ROUGH', '磨粗砺石', 'Grind a Coarse Whetstone'],
      ['SIFT_IRON_SAND', '筛精铁砂', 'Sift Fine Iron Sand'],
      ['MIX_QUENCH_OIL', '调淬火油', 'Mix Quenching Oil'],
      ['MAKE_BLADE_PASTE', '制磨刃膏', 'Make Blade Paste'],
      ['FORGE_STAR_STEEL', '锻星纹钢', 'Forge Star-Veined Steel'],
      ['SMELT_DARK_IRON', '炼玄铁锭', 'Smelt Dark Iron'],
      ['TEMPER_COLD_IRON', '淬寒铁', 'Temper Cold Iron'],
      ['TAKE_METEOR_CORE', '取陨星核', 'Take the Meteor Core'],
      ['CAST_HEAVEN_STONE', '铸天工石', 'Cast Heavenwork Stone'],
      ['DIVINE_WEAPON', '神兵', 'Divine Weapon'],
      ['HUNDRED_FORGINGS', '百炼成钢', 'A Hundred Forgings'],
      ['QUENCH_MASTER', '淬火', 'Master Quenching'],
    ],
    inputs: [
      [['PEBBLE', 4]],
      [['WHETSTONE', 3], ['PINE_TWIG', 2]],
      [['INKSTONE', 2], ['DRY_WOOD', 3]],
      [['JADE_ORE', 2], ['WOLF_FANG', 2]],
      [['QUARTZ', 2], ['REDWOOD', 1], ['DEMON_CRYSTAL', 1]],
      [['INK_JADE', 2], ['SUNKEN_WOOD', 1], ['PEACH_NAIL', 1]],
      [['METEOR_IRON', 1], ['AGARWOOD', 1], ['PURE_LOTUS', 1]],
      [['STAR_CORE_STONE', 1], ['BLACK_EBONY', 2], ['QILIN_LAMP', 1]],
      [['TUNGSTEN_ORE', 1], ['IRON_BIRCH', 2], ['QILIN_HORN', 2], ['NINE_NETHER_PEARL', 1]],
      null, null, null,
    ],
    // 熟练两段:天工石锻神兵刃,再百炼成精钢
    mastery: [
      { inputs: [['HEAVEN_STONE', 1], ['DRAGON_SCALE', 1]], yields: [['DIVINE_EDGE', 1]] },
      { inputs: [['DIVINE_EDGE', 1], ['DRAGON_SCALE', 2]], yields: [['MYRIAD_STEEL', 1]] },
    ],
    extra: [
      ['DIVINE_EDGE', '神兵刃', 'Divine Edge', 'MATERIAL', 75000],
      ['MYRIAD_STEEL', '百炼精钢', 'Myriad-Forged Steel', 'MATERIAL', 160000],
    ],
    // 淬火:一手护符 5 个 + 淬石 2 个(计划 §9.7),强化/洗练的材料出口
    workshop: {
      inputs: [['QUENCH_OIL', 2], ['BLADE_PASTE', 4]],
      yields: [['FORGE_CHARM', 5], ['QUENCH_STONE', 2]],
    },
  },
  {
    code: 'SALVAGE', kind: 'REFINE', tier: [
      ['WOOD_SCRAP', '碎木料', 'Wood Scraps', 'MATERIAL', 8],
      ['OLD_NAIL', '旧铁钉', 'Old Iron Nails', 'MATERIAL', 16],
      ['RAG_SCRAP', '破布片', 'Torn Cloth', 'MATERIAL', 17],
      ['BROKEN_STRING', '断弦', 'Broken String', 'MATERIAL', 28],
      ['COPPER_DROSS', '铜渣', 'Copper Dross', 'MATERIAL', 38],
      ['PARTS_CRATE', '零件箱', 'Parts Crate', 'MATERIAL', 86],
      ['COPPER_INGOT', '铜锭', 'Copper Ingot', 'MATERIAL', 185],
      ['SILVER_INGOT', '银锭', 'Silver Ingot', 'MATERIAL', 430],
      ['MITHRIL_INGOT', '秘银锭', 'Mithril Ingot', 'MATERIAL', 1000],
    ],
    rares: [
      ['MITHRIL_DUST', '秘银屑', 'Mithril Dust', 'RARE', 37, 2, 160],
      ['SPIRIT_IRON_INGOT', '灵铁锭', 'Spirit Iron Ingot', 'EPIC', 75, 12, 520],
      ['ANCIENT_CORE', '古机芯', 'Ancient Mechanism Core', 'LEGEND', 120, 300, 3800],
    ],
    actions: [
      ['SALVAGE_WOOD', '拆木器', 'Break Down Woodwork'],
      ['SALVAGE_IRON', '拆铁件', 'Break Down Ironwork'],
      ['SALVAGE_CLOTH', '拆织物', 'Break Down Cloth'],
      ['SALVAGE_ROPE', '拆绳索', 'Break Down Rope'],
      ['MELT_DROSS', '熔铜渣', 'Melt Copper Dross'],
      ['OPEN_PARTS', '开零件箱', 'Open a Parts Crate'],
      ['SMELT_COPPER', '炼铜锭', 'Smelt Copper Ingots'],
      ['SMELT_SILVER', '提银锭', 'Refine Silver Ingots'],
      ['TEAR_ANCIENT', '拆古机', 'Tear Down an Ancient Machine'],
      ['RESTORE_TREASURE', '还原秘宝', 'Restore a Hidden Treasure'],
      ['ALL_THINGS_FLOW', '万物流转', 'All Things Flow'],
      ['WASTE_NOT', '物尽其用', 'Waste Nothing'],
    ],
    // 拆解吃的是别门的成品;产出值约为投入卖价的 4–6 成,不许出现「拆了更赚」
    inputs: [
      [['WOODEN_BUCKET', 1]],
      [['WOODEN_STOOL', 1]],
      [['LINEN_CLOTH', 1]],
      [['WOOL_CLOTH', 1]],
      [['STONE_MILL', 1]],
      [['WOODEN_BOX', 1]],
      [['REDWOOD_CABINET', 1]],
      [['CARVED_SHELF', 1]],
      [['SANDALWOOD_SCREEN', 1]],
      null, null, null,
    ],
    mastery: [
      { inputs: [['MECHANISM_BOX', 1]], yields: [['MITHRIL_INGOT', 4]] },
      { inputs: [['LU_BAN_LOCK', 1]], yields: [['MITHRIL_INGOT', 7]] },
    ],
    workshop: {
      inputs: [['WOODEN_STOOL', 2], ['LINEN_CLOTH', 1]],
      yields: [['WOOD_SCRAP', 3], ['OLD_NAIL', 2], ['RAG_SCRAP', 2]],
    },
  },
];

// 战斗技能沿用怪物分阶稀有表:B3 挂 RARE,B7 挂 EPIC,M1 挂 LEGEND
function combatRareFor(skill, bandIndex) {
  const [rare, second, third] = skill.rares;
  if (bandIndex === 2) {
    return rare;
  }
  if (bandIndex === 6 && second && second[3] === 'EPIC') {
    return second;
  }
  if (bandIndex === 9) {
    if (third) {
      return third;
    }
    if (second && second[3] === 'LEGEND') {
      return second;
    }
  }
  return null;
}

// 生活技能按界段挂稀有:低阶(1/13/25)不出;中阶(37/50/62)只出普通稀有;
// 高阶(75/88/100)普通稀有 + EPIC;顶阶(120/140)普通稀有 + LEGEND。
function tierRares(skill, level) {
  if (level < 37) {
    return [];
  }
  const epic = skill.rares.find(row => row[3] === 'EPIC');
  const legend = skill.rares.find(row => row[3] === 'LEGEND');
  const rows = [skill.rares[0]];
  if (level >= 75 && epic) {
    rows.push(epic);
  }
  if (level >= 120 && legend) {
    rows.push(legend);
  }
  return rows;
}

const itemDef = (row) => {
  const [code, name, nameEn, category, sell, buff] = row;
  const item = { code, name, name_en: nameEn, category, sell_price: sell };
  if (buff) {
    item.buff = { kind: buff[0], target: buff[1], bp: buff[2], minutes: buff[3] };
  }
  if (category === 'FOOD' || category === 'DRINK') {
    item.carry = true;
  }
  return item;
};

/**
 * 弹药耗材(计划 §7.1):战斗动作的固定消耗,缺了就打不了。
 * 产出挂在木作/酒瓮/缝纫/炼金的工坊动作上(§6.4 的补给链),探险商店另作兜底。
 */
const SUPPLIES = [
  ['TASK_CRYSTAL', '任务水晶', 'Quest Crystal', 'SUPPLY', 0],
  ['ARROW', '箭矢', 'Arrows', 'SUPPLY', 31],
  ['LAMP_OIL', '灯油', 'Lamp Oil', 'SUPPLY', 3],
  ['TALISMAN_PAPER', '符纸', 'Talisman Paper', 'SUPPLY', 28],
  ['POTION', '药剂', 'Elixir', 'SUPPLY', 12],
  // 第四轮 §8 B:服务加急券,一张顶当前在做的 1 件(不是整批)
  ['CONVERT_RUSH', '换物加急签', 'Swap Rush Slip', 'SUPPLY', 0],
  ['TRADE_RUSH', '商号加急帖', 'Guild Rush Notice', 'SUPPLY', 0],
  ['ENHANCE_RUSH', '淬火加急符', 'Quench Rush Talisman', 'SUPPLY', 0],
  ['SALVAGE_RUSH', '拆解加急单', 'Salvage Rush Order', 'SUPPLY', 0],
];

/**
 * 工具保养件(第四轮 §8 A):REPAIR 类,修具时优先于修具石消耗一件,
 * 修掉 1 级磨损并给该工具所属技能 30 分钟「磨损 −50%」(WEAR_GUARD)。
 * 磨刀石对木作/精工通用,配对表在 HomesteadConst.MAINTENANCE_SKILLS。
 */
const MAINTENANCE_ITEMS = [
  ['GRINDSTONE', '磨刀石', 'Grindstone', 'REPAIR', 0, ['WEAR_GUARD', 'PROCESS', 5_000, 30]],
  ['GEAR_OIL', '护具油', 'Gear Oil', 'REPAIR', 0, ['WEAR_GUARD', 'SEWING', 5_000, 30]],
  ['HEARTH_ASH', '炉膛灰', 'Hearth Ash', 'REPAIR', 0, ['WEAR_GUARD', 'ALCHEMY', 5_000, 30]],
];

/** 强化配套(计划 §9.7):淬石洗练、护符保级;只从精工淬火与兑换所来,不上架 */
const FORGE_ITEMS = [
  ['QUENCH_STONE', '淬石', 'Quench Stone', 'PRODUCT', 120],
  ['FORGE_CHARM', '护符', 'Forge Charm', 'PRODUCT', 300],
];

/**
 * 增幅道具(计划 §7/§7.4):29 件 —— 19 门技能各 1 件专属 + 10 件通用/战斗向。
 * 结构 {kind,target,bp,minutes},target 允许 GATHER/PROCESS/COMBAT/REFINE/ALL 或技能码。
 * 八维口径:采集专属多是数量,加工/精炼是节约,服务是效率/卖价。
 * 只从探险商店换(稀有不可作输入,合成通道留给 P5 兑换所)。
 */
const BOOSTERS = [
  ['WOOD_RESIN_INCENSE', '松香熏香', 'Resin Incense', 'BOOSTER', 0, ['SPEED', 'WOOD', 1200, 30]],
  ['FORAGE_HERB_SACHET', '百草香囊', 'Herb Sachet', 'BOOSTER', 0, ['YIELD', 'FORAGE', 600, 30]],
  ['FISHING_BAIT_BOX', '鱼饵香盒', 'Bait Aroma Box', 'BOOSTER', 0, ['YIELD', 'FISHING', 600, 30]],
  ['STONE_SALT_CHARM', '岩盐护符', 'Rock-Salt Charm', 'BOOSTER', 0, ['RARE', 'STONE', 1200, 45]],
  ['RANCH_GRASS_SMOKE', '牧草烟熏', 'Pasture Smoke', 'BOOSTER', 0, ['YIELD', 'RANCH', 800, 30]],
  ['FARM_CHAFF_CAKE', '谷壳香饼', 'Chaff Incense Cake', 'BOOSTER', 0, ['SPEED', 'FARM', 1200, 30]],
  ['COOKING_MUSHROOM_SAUCE', '菌香酱', 'Mushroom Sauce', 'BOOSTER', 0, ['XP', 'COOKING', 1500, 30]],
  ['BREWING_YEAST_SACHET', '酒曲香囊', 'Yeast Sachet', 'BOOSTER', 0, ['SPEED', 'BREWING', 1200, 30]],
  ['DAIRY_MILK_INCENSE', '奶香熏盏', 'Milk Incense', 'BOOSTER', 0, ['XP', 'DAIRY', 1500, 30]],
  ['SEWING_GOLD_NEEDLE', '金线针包', 'Gold-Thread Needle Kit', 'BOOSTER', 0, ['SAVE', 'SEWING', 700, 30]],
  ['CRAFT_LUBAN_SEAL', '鲁班香篆', 'Lu Ban Incense Seal', 'BOOSTER', 0, ['SPEED', 'CRAFT', 1200, 30]],
  // 狩猎/守夜/驱邪已从七维解绑(V16.71),这三件香改为通用加成,效果与线上内容一致
  ['HUNT_WIND_WHISTLE', '猎风哨子', 'Wind Whistle', 'BOOSTER', 0, ['SPEED', 'ALL', 1200, 30]],
  ['WARD_CALM_INCENSE', '守夜安神香', 'Night-Watch Incense', 'BOOSTER', 0, ['RARE', 'ALL', 1200, 45]],
  ['EXORCISE_CINNABAR_SEAL', '朱砂香篆', 'Cinnabar Incense', 'BOOSTER', 0, ['XP', 'ALL', 1500, 30]],
  ['ALCHEMY_SPIRIT_OINTMENT', '灵犀膏', 'Spirit Ointment', 'BOOSTER', 0, ['XP', 'ALCHEMY', 2500, 30]],
  ['SMITH_EDGE_OIL', '磨刃油', 'Edge Oil', 'BOOSTER', 0, ['SPEED', 'SMITH', 1500, 30]],
  ['SALVAGE_DUST_POWDER', '拆解香粉', 'Salvage Dust', 'BOOSTER', 0, ['EFFICIENCY', 'SALVAGE', 1000, 30]],
  // 鱼作/磨坊与三条高阶服务的专属增幅(计划 §7):补上 19 门最后一圈
  ['MILL_WIND_WHISTLE', '风车哨', 'Windmill Whistle', 'BOOSTER', 0, ['SPEED', 'MILL', 1200, 30]],
  ['FISHERY_SALT_JAR', '腌鱼香料', 'Curing Spice Jar', 'BOOSTER', 0, ['SAVE', 'FISHERY', 800, 30]],
  ['CONVERT_TOKEN_DIE', '换物骰', 'Swap Die', 'BOOSTER', 0, ['EFFICIENCY', 'CONVERT', 1000, 30]],
  ['TRADE_ABACUS_RULER', '议价尺', 'Bargain Ruler', 'BOOSTER', 0, ['SELL_BONUS', 'TRADE', 1200, 30]],
  ['ENHANCE_QUENCH_POWDER', '淬火粉', 'Quench Powder', 'BOOSTER', 0, ['EFFICIENCY', 'ENHANCE', 1200, 30]],
  ['BATTLE_BRAVE_WINE', '战意酒', 'War-Spirit Wine', 'BOOSTER', 0, ['POWER', 'COMBAT', 80, 20]],
  ['AWAKEN_INCENSE', '醒神香', 'Waking Incense', 'BOOSTER', 0, ['XP', 'ALL', 1000, 30]],
  ['CALM_INCENSE', '安神香', 'Calming Incense', 'BOOSTER', 0, ['SPEED', 'ALL', 800, 30]],
  ['WEALTH_INCENSE', '聚财香', 'Fortune Incense', 'BOOSTER', 0, ['YIELD', 'ALL', 600, 45]],
  ['LUCK_INCENSE', '鸿运香', 'Lucky Incense', 'BOOSTER', 0, ['RARE', 'ALL', 800, 45]],
  ['IRONWALL_PASTE', '铁壁膏', 'Ironwall Salve', 'BOOSTER', 0, ['HEAL', 'COMBAT', 800, 30]],
  ['GALE_PILL', '疾风丸', 'Gale Pill', 'BOOSTER', 0, ['SPEED', 'ALL', 1200, 20]],
];

/**
 * 稀有引子(第四轮 §8 F):12 件,采集 6 + 加工 6。
 * 10 分钟内该技能的稀有掉落必定出现(RARE_GUARANTEE;八维 RARE 仍是概率乘数,封顶 +50%)。
 * 只从探险商店与技能周常来,不进动作掉落。
 */
const PRIMERS = [
  ['WOOD_RARE_PRIMER', '松烟引子', 'Pine-Smoke Primer', 'BOOSTER', 0, ['RARE_GUARANTEE', 'WOOD', 10_000, 10]],
  ['FORAGE_RARE_PRIMER', '百草引子', 'Herb Primer', 'BOOSTER', 0, ['RARE_GUARANTEE', 'FORAGE', 10_000, 10]],
  ['FISHING_RARE_PRIMER', '鱼汛引子', 'Shoal Primer', 'BOOSTER', 0, ['RARE_GUARANTEE', 'FISHING', 10_000, 10]],
  ['STONE_RARE_PRIMER', '矿脉引子', 'Vein Primer', 'BOOSTER', 0, ['RARE_GUARANTEE', 'STONE', 10_000, 10]],
  ['RANCH_RARE_PRIMER', '牧群引子', 'Herd Primer', 'BOOSTER', 0, ['RARE_GUARANTEE', 'RANCH', 10_000, 10]],
  ['FARM_RARE_PRIMER', '谷雨引子', 'Grain-Rain Primer', 'BOOSTER', 0, ['RARE_GUARANTEE', 'FARM', 10_000, 10]],
  ['COOKING_RARE_PRIMER', '灶火引子', 'Hearth Primer', 'BOOSTER', 0, ['RARE_GUARANTEE', 'COOKING', 10_000, 10]],
  ['BREWING_RARE_PRIMER', '酒曲引子', 'Wort Primer', 'BOOSTER', 0, ['RARE_GUARANTEE', 'BREWING', 10_000, 10]],
  ['DAIRY_RARE_PRIMER', '乳香引子', 'Cream Primer', 'BOOSTER', 0, ['RARE_GUARANTEE', 'DAIRY', 10_000, 10]],
  ['FISHERY_RARE_PRIMER', '盐卤引子', 'Brine Primer', 'BOOSTER', 0, ['RARE_GUARANTEE', 'FISHERY', 10_000, 10]],
  ['MILL_RARE_PRIMER', '麦风引子', 'Mill Primer', 'BOOSTER', 0, ['RARE_GUARANTEE', 'MILL', 10_000, 10]],
  ['SEWING_RARE_PRIMER', '针脚引子', 'Stitch Primer', 'BOOSTER', 0, ['RARE_GUARANTEE', 'SEWING', 10_000, 10]],
];

function buildItems() {
  const items = [];
  for (const skill of SKILLS) {
    for (const row of skill.tier) {
      items.push(itemDef(row));
    }
    if (skill.combat) {
      for (const row of skill.combat) {
        items.push(itemDef(row));
      }
    }
    // extra:只有熟练动作才产出的高阶物(精炼两门)
    if (skill.extra) {
      for (const row of skill.extra) {
        items.push(itemDef(row));
      }
    }
    for (const [code, name, nameEn, rarity, minLevel, expectedHours, sell] of skill.rares) {
      items.push({
        code, name, name_en: nameEn, category: 'RARE', sell_price: sell,
        rarity, min_level: minLevel, expected_hours: expectedHours,
      });
    }
  }
  for (const [, , , , , code, name, nameEn, price] of WORKSHOP_RECIPES) {
    if (items.some((item) => item.code === code)) continue;
    items.push(itemDef([code, name, nameEn, 'MATERIAL', price]));
  }
  for (const [skill, prefix, name, en] of [
    ['CONVERT', 'GOODS_TALLY', '百货签', 'Goods tally'],
    ['TRADE', 'GUILD_VOUCHER', '商号折券', 'Guild voucher'],
    ['ENHANCE', 'QUENCH_CRYSTAL', '淬火结晶', 'Quench crystal'],
    ['SALVAGE', 'INTACT_PART', '完好机件', 'Intact component'],
  ]) {
    for (let tier = 1; tier <= 9; tier++) {
      items.push({code: prefix + '_' + tier, name: name + ' · T' + tier, name_en: en + ' · T' + tier,
        category: 'RARE', sell_price: 0, rarity: 'RARE', service_skill: skill, service_tier: tier});
    }
  }
  items.push({ code: 'RARE_SHARD', name: '稀有碎片', name_en: 'Rare shard', category: 'RARE', sell_price: 0, rarity: 'RARE' });
  // 修具石:只有战斗掉落 / 探险 / 任务兑换产出,不进任何动作配方(装载校验强制)
  items.push({
    code: 'REPAIR_STONE', name: '修具石', name_en: 'Repair Stone',
    category: 'REPAIR', sell_price: 0,
  });
  // 弹药耗材(计划 §7.1):只作战斗动作的 inputs,不卖钱、不能吃
  for (const row of SUPPLIES) {
    items.push(itemDef(row));
  }
  // 工具保养件(第四轮 §8 A):REPAIR 类 + WEAR_GUARD buff,修具时优先消耗
  for (const row of MAINTENANCE_ITEMS) {
    items.push(itemDef(row));
  }
  // 强化配套(计划 §9.7):淬石洗练、护符保级,都不上架商店
  for (const row of FORGE_ITEMS) {
    items.push(itemDef(row));
  }
  // 增幅道具(计划 §7.4):消耗 → 限时加成,只从探险商店换
  for (const row of BOOSTERS) {
    items.push(itemDef(row));
  }
  // 稀有引子(第四轮 §8 F):10 分钟内该技能稀有必出,商店与周常获取
  for (const row of PRIMERS) {
    items.push(itemDef(row));
  }
  return {
    comment: '小院慢生活物品表:MATERIAL 采集原料与战利品 / PRODUCT 加工成品 / FOOD 食物 / DRINK 饮品 / '
      + 'RARE 稀有特产(期望时长反算 ppm,min_level = 来源动作门槛)/ REPAIR 修具石(只由战斗与探险产出)/ '
      + 'SUPPLY 战斗耗材与任务装备水晶/ BOOSTER 增幅道具(探险商店换)。'
      + 'FOOD/DRINK 带 buff 且 carry=true。生成器:scripts/homestead-content-gen.mjs / BOOK 技能书(每门主动战斗技能一本,只从战斗掉落与宝箱开出)。',
    items,
  };
}

// Short production chains supplement the level bands. Existing action and item codes stay valid.
const WORKSHOP_RECIPES = [
  // skill, action, label, English label, level, output, bilingual item name, price, inputs
  ['RANCH', 'MILK_EWE', '挤绵羊奶', 'Milk a Ewe', 25, 'EWE_MILK', '绵羊奶', 'Ewe Milk', 18, []],
  ['RANCH', 'COLLECT_DUCK_EGG', '收鸭蛋', 'Collect duck eggs', 37, 'DUCK_EGG', '鸭蛋', 'Duck egg', 28, []],
  ['STONE', 'MINE_TUNGSTEN', '采钨矿', 'Mine Tungsten Ore', 100, 'TUNGSTEN_ORE', '钨矿', 'Tungsten Ore', 4550, []],
  ['FORAGE', 'PICK_CLOUDBERRY', '摘云莓', 'Pick cloudberries', 100, 'CLOUDBERRY', '云莓', 'Cloudberry', 2850, []],
  ['FORAGE', 'PULL_FLAX', '拔亚麻', 'Pull flax', 1, 'FLAX', '亚麻', 'Flax', 9, []],
  ['FORAGE', 'PICK_SILK_LEAF', '采桑叶', 'Pick mulberry leaves', 25, 'SILK_LEAF', '桑叶', 'Mulberry leaf', 68, []],
  ['FORAGE', 'PICK_COTTON', '摘棉花', 'Pick cotton', 88, 'COTTON', '棉花', 'Cotton', 1080, []],
  ['WOOD', 'CUT_SMALL_LOG', '伐小径木', 'Cut Small Timber', 1, 'SMALL_TIMBER', '小径原木', 'Small Timber', 4, []],
  ['STONE', 'MINE_IRON_ORE', '采铁矿', 'Mine Iron Ore', 1, 'IRON_ORE', '铁矿石', 'Iron Ore', 4, []],
  ['STONE', 'MINE_COAL', '采煤', 'Mine coal', 13, 'COAL', '煤块', 'Coal', 6, []],
  ['SMITH', 'SMELT_IRON', '冶炼铁锭', 'Smelt iron', 1, 'IRON_INGOT', '铁锭', 'Iron ingot', 12, [['IRON_ORE', 2], ['PINE_TWIG', 1]]],
  ['SMITH', 'MAKE_STEEL', '冶炼钢锭', 'Smelt steel', 13, 'STEEL_INGOT', '钢锭', 'Steel ingot', 32, [['IRON_INGOT', 2], ['COAL', 1]]],
  ['CRAFT', 'SAW_PLANK', '锯木板', 'Saw boards', 1, 'WOOD_PLANK', '木板', 'Wooden board', 7, [['SMALL_TIMBER', 1]]],
  ['CRAFT', 'JOIN_TRUSS', '拼梁架', 'Join a timber truss', 37, 'TIMBER_TRUSS', '梁架', 'Timber truss', 98, [['WOOD_PLANK', 4], ['PINE_LOG', 2]]],
  ['SMITH', 'FORGE_BRACKET', '锻铁连接件', 'Forge an iron bracket', 37, 'IRON_BRACKET', '铁连接件', 'Iron bracket', 54, [['IRON_INGOT', 2], ['COAL', 1]]],
  ['CRAFT', 'COOPER_BUCKET', '箍木桶', 'Cooper a Bucket', 1, 'WOODEN_BUCKET', '木桶', 'Wooden Bucket', 40, [['WOOD_PLANK', 3]]],
  ['BREWING', 'PRESS_BERRIES', '压果浆', 'Press berries', 1, 'BERRY_MASH', '果浆', 'Fruit pulp', 11, [['WILD_BERRY', 2]]],
];

// 稀有物品的回收动作:拆一件换稀有碎片,不占正常产出
function recycleAction(rare) {
  return {
    code: 'RECYCLE_' + rare.code, skill: 'SALVAGE', name: '拆解' + rare.name, name_en: 'Salvage ' + rare.name_en,
    level: 1, seconds: BANDS[0].refine[0], xp: BANDS[0].refine[1], inputs: [{ item: rare.code, qty: 1 }], yields: [{ item: 'RARE_SHARD', qty: { RARE: 1, EPIC: 2, LEGEND: 3 }[rare.rarity] }],
  };
}

function workshopActions(items) {
  const recipes = WORKSHOP_RECIPES.map(([skill, code, name, name_en, level, item, , , , inputs]) => {
    const kind = SKILLS.find((row) => row.code === skill).kind.toLowerCase();
    const [seconds, xp] = BANDS.find((band) => band.lv === level)[kind];
    return {
      code, skill, name, name_en, level, seconds, xp,
      inputs: inputs.map(([item, qty]) => ({ item, qty })), yields: [{ item, qty: 1 }],
    };
  });
  // Optional recycling returns exchange shards without gating ordinary progression on a rare roll.
  for (const rare of items.filter((item) => item.expected_hours > 0)) {
    recipes.push(recycleAction(rare));
  }
  return recipes;
}

function buildActions(items) {
  const actions = [];
  for (const skill of SKILLS) {
    const table = skill.kind === 'GATHER' ? 'gather'
      : skill.kind === 'COMBAT' ? 'combat'
        : skill.kind === 'REFINE' ? 'refine' : 'process';
    const [lastTierItem] = skill.tier[skill.tier.length - 1];
    for (let i = 0; i < BANDS.length; i++) {
      const band = BANDS[i];
      const [code, name, nameEn] = skill.actions[i];
      const [seconds, xp] = band[table];
      const action = {
        code, skill: skill.code, name, name_en: nameEn,
        level: band.lv, seconds, xp,
      };
      if (skill.kind === 'PROCESS' || skill.kind === 'REFINE') {
        const inputs = i >= 9 ? skill.mastery[i - 9].inputs : skill.inputs[i];
        action.inputs = inputs.map(([item, qty]) => ({ item, qty }));
        const yields = i >= 9 ? skill.mastery[i - 9].yields : [[skill.tier[i][0], 1]];
        action.yields = yields.map(([item, qty]) => ({ item, qty }));
      } else {
        const yields = i >= 9 ? [[lastTierItem, i === 9 ? 2 : 3]] : [[skill.tier[i][0], 1]];
        action.yields = yields.map(([item, qty]) => ({ item, qty }));
      }
      if (skill.kind === 'COMBAT') {
        // B1..B6 普通、B7..B9 精英、M1/M2 首领(决定修具石掉落)
        action.battle = {
          kind: i >= 9 ? 'BOSS' : i >= 6 ? 'ELITE' : 'NORMAL',
        };
        // 弹药从 B7(75 级)起才扣:补给在 70 级工坊才产出,低档战斗不设门槛
        if (band.lv >= WORKSHOP.lv) {
          action.inputs = COMBAT_SUPPLY[skill.code].map(([item, qty]) => ({ item, qty }));
        }
      }
      // 战斗技能沿用怪物分阶稀有表;B1..B6 普通、B7 精英、M1 首领
      if (skill.kind === 'COMBAT') {
        const rare = combatRareFor(skill, i);
        if (rare) {
          action.rares = [{ item: rare[0], qty: 1 }];
        }
      }
      actions.push(action);
    }
    // W:工坊动作(70 级 + 场地 5 级)
    const [wCode, wName, wNameEn] = skill.actions[11];
    const workshopAction = {
      code: wCode, skill: skill.code, name: wName, name_en: wNameEn,
      level: WORKSHOP.lv,
      seconds: WORKSHOP[table][0],
      xp: WORKSHOP[table][1],
      inputs: skill.workshop.inputs.map(([item, qty]) => ({ item, qty })),
      yields: [
        ...skill.workshop.yields,
        ...(skill.workshop.supply ? [skill.workshop.supply] : []),
      ].map(([item, qty]) => ({ item, qty })),
      require_building: BUILDING_OF[skill.code],
      require_building_level: 5,
    };
    if (skill.kind === 'COMBAT') {
      workshopAction.battle = { kind: 'BOSS' };
      workshopAction.inputs = COMBAT_SUPPLY[skill.code].map(([item, qty]) => ({ item, qty }));
    }
    actions.push(workshopAction);
  }
  actions.push(...workshopActions(items));
  // Meals and drinks use prepared ingredients, including the first recipes at level one.
  for (const action of actions) {
    if (action.skill === 'COOKING' || (action.skill === 'BREWING' && action.code !== 'PRESS_BERRIES')) {
      const meal = action.level < 13 ? 'BEAN_MEAL' : action.level < 50 ? 'FRESH_CHEESE' : 'WHEAT_FLOUR';
      const drink = action.level < 37 ? 'BERRY_MASH' : 'MALT';
      const ingredient = action.skill === 'COOKING' ? meal : drink;
      const raw = action.skill === 'COOKING' ? 'BEAN' : 'WILD_BERRY';
      action.inputs = [...action.inputs.filter((row) => row.item !== raw), { item: ingredient, qty: 1 }];
    }
  }
  // Match raw harvests to the first recipe that needs them.
  const harvestLevels = {
    COLLECT_EGG: 1, CHURN_CREAM: 13, SHEAR_WOOL: 13, TAKE_DRAGONGRASS: 88,
    PICK_BLUESTONE: 25, POLISH_WHETSTONE: 13, SEEK_INKSTONE: 25, MINE_JADE: 37,
    DIG_QUARTZ: 50, TAKE_INK_JADE: 62, DIG_METEOR: 75, MINE_STARSTONE: 88,
  };
  for (const action of actions) {
    const level = harvestLevels[action.code];
    if (!level) continue;
    action.level = level;
    [action.seconds, action.xp] = BANDS.find(band => band.lv === level).gather;
  }
  // 生活技能稀有按界段挂:低阶(1/13/25)不出,中阶(37/50/62)只出普通稀有,
  // 高阶(75/88/100)普通稀有 + EPIC,顶阶(120/140)普通稀有 + LEGEND。
  const lifeSkills = new Map(SKILLS.filter(skill => skill.kind !== 'COMBAT').map(skill => [skill.code, skill]));
  for (const action of actions) {
    const skill = lifeSkills.get(action.skill);
    if (!skill) continue;
    // 生活技能的稀有完全由等级决定,旧动作自带的挂点(如早期手填)一律以界段规则为准
    const rows = tierRares(skill, action.level);
    if (rows.length) {
      action.rares = rows.map(row => ({ item: row[0], qty: 1 }));
    } else {
      delete action.rares;
    }
  }
  actions.sort((a, b) => SKILLS.findIndex((s) => s.code === a.skill) - SKILLS.findIndex((s) => s.code === b.skill)
    || a.level - b.level);
  return {
    comment: '瓦舍炊烟共有 18 门生产与战斗技能，各在 1、13、25、37、50、62、75、88、100 级开放两项工作，'
      + '120 和 140 级各开放一项精修工作。另有 49 项拆解工作。稀有物掉率按显式 ppm 或期望获得时长计算。',
    actions,
  };
}

/** 弹药链(计划 §6.3/§7.1):每门战斗技能吃什么耗材 */
const COMBAT_SUPPLY = {
  HUNT: [['ARROW', 1]],
  WARD: [['LAMP_OIL', 1]],
  EXORCISE: [['TALISMAN_PAPER', 1], ['POTION', 1]],
};

const BUILDING_OF = {
  WOOD: 'LUMBER_YARD', FORAGE: 'HERB_SHED', FISHING: 'FISH_POND', STONE: 'STONE_SHOP',
  RANCH: 'BARN', FARM: 'THRESHING_FLOOR', COOKING: 'STOVE_HOUSE', BREWING: 'WINE_CELLAR',
  DAIRY: 'DAIRY_HOUSE', SEWING: 'DYE_WORKS', CRAFT: 'WORKSHOP',
  HUNT: 'HUNTING_LODGE', WARD: 'WATCHTOWER', EXORCISE: 'ALTAR',
  ALCHEMY: 'ALCHEMY_LAB', SMITH: 'SMITHY', SALVAGE: 'SALVAGE_SHED',
};

const TOOL_NAMES = {
  WOOD: ['拾柴斧', 'Wood Axe'], FORAGE: ['采撷篮', 'Foraging Basket'], FISHING: ['钓竿', 'Fishing Rod'],
  STONE: ['石镐', 'Stone Pick'], RANCH: ['牧杖', "Herder's Crook"], FARM: ['锄头', 'Hoe'],
  COOKING: ['铁锅', 'Iron Wok'], BREWING: ['酒勺', 'Brewing Ladle'], DAIRY: ['奶桶', 'Milk Pail'],
  SEWING: ['织梭', 'Weaving Shuttle'], CRAFT: ['刨刀', 'Carving Plane'],
  HUNT: ['猎弓', 'Hunting Bow'], WARD: ['守夜灯', 'Watch Lantern'], EXORCISE: ['桃木剑', 'Peach Wood Sword'],
  ALCHEMY: ['丹炉', 'Alchemy Cauldron'], SMITH: ['铁砧', 'Anvil'], SALVAGE: ['撬棍', 'Crowbar'],
};

/**
 * 八维口径(计划 §1.1):采集给数量,加工/精炼给节约,拆解给效率。
 * 数量只对采集生效,所以加工/精炼的工具不再写 YIELD。
 */
function toolEffects(skillCode, kind) {
  const third = skillCode === 'SALVAGE' ? 'EFFICIENCY' : kind === 'GATHER' ? 'YIELD' : 'SAVE';
  return [
    { kind: 'SPEED', bp: 400, min_tier: 1 },
    { kind: 'XP', bp: 150, min_tier: 1 },
    { kind: third, bp: skillCode === 'SALVAGE' ? 100 : 50, min_tier: 5 },
    { kind: 'RARE', bp: 50, min_tier: 7 },
  ];
}

/**
 * 高阶服务的助手工具(计划 §4):三条服务各一件,九阶,归口按主材。
 * 服务没有产物档位,材料一律用通用构件,不用本门服务特产,避免回收闭环。
 */
const SERVICE_TOOLS = [
  {
    code: 'CONVERT', craft: 'CRAFT', name: '换物秤', nameEn: 'Swap Scale',
    names: ['换物秤', '铜盘秤', '铁杆秤', '精铁秤', '玉衡秤', '万象秤', '天平衡', '乾坤秤', '无市不换'],
    namesEn: ['Swap Scale', 'Bronze-dish Scale', 'Iron-beam Scale', 'Fine Iron Scale', 'Jade Balance',
      'Myriad Scale', 'Heavenly Balance', 'Cosmos Scale', 'Unerring Scale'],
  },
  {
    code: 'TRADE', craft: 'CRAFT', name: '算盘', nameEn: 'Abacus',
    names: ['算盘', '木珠算盘', '铜梁算盘', '铁框算盘', '精铁算盘', '玉珠算盘', '紫檀算盘', '金丝算盘', '神机算盘'],
    namesEn: ['Abacus', 'Wooden-bead Abacus', 'Bronze-beam Abacus', 'Iron-frame Abacus', 'Fine Iron Abacus',
      'Jade-bead Abacus', 'Rosewood Abacus', 'Goldwire Abacus', 'Divine Abacus'],
  },
  {
    code: 'ENHANCE', craft: 'SMITH', name: '淬火钳', nameEn: 'Quench Tongs',
    names: ['淬火钳', '铁口钳', '铜口钳', '精铁钳', '寒铁钳', '玄铁钳', '百炼钳', '星陨钳', '天工钳'],
    namesEn: ['Quench Tongs', 'Iron-mouth Tongs', 'Bronze-mouth Tongs', 'Fine Iron Tongs', 'Cold Iron Tongs',
      'Blacksteel Tongs', 'Hundredfold Tongs', 'Starfall Tongs', 'Heaven-forged Tongs'],
  },
];

function buildServiceTools() {
  const coins = [200, 1000, 2100, 12000, 24000, 40000, 150000, 300000, 800000];
  return SERVICE_TOOLS.map(({ code, craft, name, nameEn, names, namesEn }) => {
    const main = craft === 'SMITH' ? 'IRON_INGOT' : 'WOOD_PLANK';
    const frame = craft === 'SMITH' ? 'IRON_BRACKET' : 'TIMBER_TRUSS';
    // 七阶起的稀有走本工坊自己的稀有物,九阶再补一枚天外陨晶(星尘)
    const rare = craft === 'SMITH' ? 'STAR_VEIN_IRON' : 'LU_BAN_RULER';
    // 首阶必须纯原料,且只两件(和普通工具同一口径)
    const starter = craft === 'SMITH' ? [{ item: 'PEBBLE', qty: 2 }, { item: 'SMALL_TIMBER', qty: 1 }]
      : [{ item: 'SMALL_TIMBER', qty: 2 }, { item: 'PINE_TWIG', qty: 1 }];
    const steps = coins.map((price, i) => {
      const materials = i === 0
        ? starter.map(row => ({ ...row }))
        : [{ item: main, qty: 2 * i + 3 }];
      // 加工部件是四阶物:只能从 T4 起出现
      if (i >= 3) materials.push({ item: frame, qty: i });
      if (i >= 6) materials.push({ item: rare, qty: i === 6 ? 1 : 2 });
      if (i === 8) materials.push({ item: 'STAR_DUST', qty: 1 });
      return { coins: price, materials };
    });
    return {
      code: `T_${code}`, craft_skill: craft, action: null, skill: code,
      name, names, name_en: nameEn, names_en: namesEn,
      desc: '服务于高阶服务，装在工作主手时生效，不影响干活门槛。',
      desc_en: 'Serves a high-tier service while in your work hand; does not gate ordinary work.',
      require_level: 1,
      effects: [
        { kind: 'SPEED', bp: 400, min_tier: 1 },
        { kind: 'XP', bp: 150, min_tier: 1 },
        { kind: 'EFFICIENCY', bp: 100, min_tier: 5 },
        { kind: 'RARE', bp: 50, min_tier: 7 },
      ],
      steps,
    };
  });
}

function buildTools() {
  // 狩猎/守夜/驱邪已退出生活技能(V16.71),怪物独立成表,不再有对应工具
  const tools = SKILLS.filter((skill) => skill.kind !== 'COMBAT').map((skill) => {
    const [name, nameEn] = TOOL_NAMES[skill.code];
    const workshop = {
      CRAFT: ['WOOD', 'RANCH', 'BREWING', 'DAIRY', 'FISHING', 'WARD'],
      SMITH: ['STONE', 'FARM', 'SMITH', 'SALVAGE', 'COOKING', 'CRAFT'],
      SEWING: ['FORAGE', 'SEWING', 'HUNT'],
      ALCHEMY: ['ALCHEMY', 'EXORCISE'],
    };
    const craftSkill = Object.keys(workshop).find(key => workshop[key].includes(skill.code));
    const starters = { CRAFT: ['SMALL_TIMBER', 'PINE_TWIG'], SMITH: ['PEBBLE', 'SMALL_TIMBER'],
      SEWING: ['FLAX', 'PINE_TWIG'], ALCHEMY: ['PEBBLE', 'PINE_TWIG'] };
    const [main, other] = skill.code === 'HUNT' ? ['RABBIT_FUR', 'PINE_TWIG'] : starters[craftSkill];
    const component = { CRAFT: 'WOOD_PLANK', SMITH: 'IRON_INGOT', SEWING: 'LINEN_CLOTH', ALCHEMY: 'ROUGH_GRIND' }[craftSkill];
    const steps = [200, 1000, 2100, 12000, 24000, 40000, 150000, 300000, 800000].map((coins, i) => {
      const materials = i === 0 ? [{item: main, qty: 2}, {item: other, qty: 1}]
        : [{item: skill.tier[i][0], qty: [0,9,12,25,30,48,80,120,225][i]}];
      const add = (item, qty) => {
        const row = materials.find(mat => mat.item === item);
        if (row) row.qty += qty;
        else materials.push({item, qty});
      };
      if (i === 1 && skill.code === 'STONE') materials[0].item = 'WHETSTONE';
      if (i > 0) add(skill.code === 'DAIRY' ? 'WOODEN_BUCKET' : component, i * 2);
      if (i >= 3) add(craftSkill === 'SMITH' ? 'TIMBER_TRUSS' : 'IRON_BRACKET', i);
      if (i >= 6) add(skill.rares[0][0], i === 6 ? 1 : 2);
      if (i === 8) add('STAR_DUST', 1);
      if (i === 8 && skill.code === 'SALVAGE') add('MYRIAD_STEEL', 1);
      if (i === 8 && skill.code === 'ALCHEMY') add('TAIYI_GOLD', 1);
      return { coins, materials };
    });
    return {
      code: `T_${skill.code}`, craft_skill: craftSkill,
      action: null,
      skill: skill.code,
      name, name_en: nameEn,
      desc: '装在工作主手、从事对应工作时生效，升阶提高工作加成。',
      desc_en: 'Works while it is in your work hand for its skill. Higher tiers improve its bonuses.',
      require_level: 1,
      effects: toolEffects(skill.code, skill.kind),
      steps,
    };
  });
  tools.push(...buildServiceTools());
  return {
    comment: '小院慢生活工具表:一技能一件(T_<SKILL>),1→9 阶;效果按阶累加,min_tier 表示从第几阶开始计。'
      + '9 阶合计 +36% 速度 / +13.5% 经验 / +2.5% 本门第三条 / +1.5% 稀有;采集第三条是多收,加工/精炼是节约,服务是效率。'
      + '生成器:scripts/homestead-content-gen.mjs。',
    tools,
  };
}

/** 强化表:成功率 100/88/76/66/57/49/42/36/30/25%,修复 2..6 枚 */
function buildEnhance() {
  const success = [10000, 4500, 4500, 4000, 4000, 4000, 3500, 3500, 3500, 3500, ...Array(10).fill(3000)];
  // 前十级参考加成每级增量 +0.2 个百分点，后十级每级增量 +0.6，末级累计 100%。
  let referenceBp = 0;
  const coins = [200, 350, 600, 1000, 1800, 3000, 5000, 8000, 12000, 18000];
  const mats = [
    ['PINE_LOG', 5], ['PINE_LOG', 6], ['REDWOOD', 4], ['REDWOOD', 5], ['AGARWOOD', 3],
    ['AGARWOOD', 4], ['BLACK_EBONY', 3], ['BLACK_EBONY', 4], ['IRON_BIRCH', 3], ['IRON_BIRCH', 4],
  ];
  for (let i = 10; i < success.length; i++) {
    coins.push(Math.round(coins[i-1] * 1.25 / 100) * 100);
    mats.push(['IRON_BIRCH', i - 5]);
  }
  return {
    comment: '强化曲线:装备与工具共用 0→+20。失败归零,护符只掉 1 级;material 是单次尝试成本,'
      + 'repair_cost 是磨损掉一级要的修具石枚数。生成器:scripts/homestead-content-gen.mjs。',
    decay_actions: 6000,
    family_multiplier: { CHARM: 5, CLOAK: 5, NECK: 5, RING: 5 },
    levels: success.map((bp, i) => {
      referenceBp += i < 10 ? 200 + i * 20 : 440 + (i - 10) * 60;
      return {
      level: i + 1,
      success_bp: bp,
      bonus_bp: referenceBp * 3,
      coins: coins[i],
      materials: [{ item: mats[i][0], qty: mats[i][1] }],
      repair_cost: 1 + Math.ceil((i + 1) / 2),
      };
    }),
  };
}

/**
 * 旧装备手写档里引用过、但本次物品目录已改名的编码。
 * 只做编码对齐,数值原样保留;新内容不再使用这些老名字。
 */
const LEGACY_ITEM_ALIAS = {
  MUSHROOM_SAUCE: 'MUSHROOM_STEW',
};
const aliasMats = (arr) => (arr || []).map((m) => ({
  item: LEGACY_ITEM_ALIAS[m.item] || m.item, qty: m.qty,
}));

/**
 * 采集没有耗材,省料(EFFICIENCY)对采集动作没有意义(装载器硬拦)。
 * 旧装备里指向采集的省料改写成「额外产出」(YIELD),数值原样保留。
 */
const GATHER_TARGETS = new Set([
  'GATHER', ...SKILLS.filter((s) => s.kind === 'GATHER').map((s) => s.code),
]);
const normEffects = (effects) => (effects || []).map((e) => (
  e.kind === 'EFFICIENCY' && GATHER_TARGETS.has(e.target) ? { ...e, kind: 'YIELD' } : e
));

/** 各蓝本保留原有强化档，续写到 +20（铜板 ×1.6、材料数量 +2）。 */
function extendEquipment(existing) {
  const out = {
    ...existing,
    slots: existing.slots.map((gear) => {
      const steps = gear.steps.map((step) => ({ ...step, materials: aliasMats(step.materials) }));
      if (steps.length < 20) {
        let coins = steps[steps.length - 1].coins;
        let materials = steps[steps.length - 1].materials;
        while (steps.length < 20) {
          coins = Math.round(coins * 1.6);
          materials = materials.map((m) => ({ item: m.item, qty: m.qty + 2 }));
          steps.push({ coins, materials });
        }
      }
      return {
        ...gear,
        effects: normEffects(gear.effects),
        craft: gear.craft ? { ...gear.craft, materials: aliasMats(gear.craft.materials) } : gear.craft,
        dismantle: gear.dismantle ? aliasMats(gear.dismantle) : gear.dismantle,
        steps,
      };
    }),
  };
  const note = ' 强化档至 +20 由 scripts/homestead-content-gen.mjs 续写。';
  const comment = (existing.comment || '').replace(/ *强化档 5→10 由 scripts\/homestead-content-gen\.mjs 续写。/, '');
  out.comment = comment.includes(note.trim()) ? comment : comment + note;
  // 行囊在对应手艺的工坊制作，容量只随品质变化。
  const carry = [
    {
      code: 'LUNCHBOX', slot: 'BOX', name: '食盒', name_en: 'Lunchbox',
      desc: '木板拼成的双层食盒，出门干活时捎上两碗饭。',
      desc_en: 'A two-tier wooden lunchbox for a day in the fields.',
      craftSkill: 'CRAFT', mats: ['WOOD_PLANK', 'PINE_TWIG'],
    },
    {
      code: 'WATER_SKIN', slot: 'SKIN', name: '水囊', name_en: 'Water Skin',
      desc: '鞣得软韧的皮水囊,背在肩上晃着也不漏。',
      desc_en: 'A soft-tanned leather water skin that never leaks.',
      craftSkill: 'SEWING', mats: ['RABBIT_FUR', 'LINEN_CLOTH'],
    },
  ].map((def) => ({
    code: def.code,
    slot: def.slot,
    skill: null,
    craft_skill: def.craftSkill,
    require_level: 1,
    source: 'CRAFT',
    power: 0,
    set: null,
    name: def.name,
    name_en: def.name_en,
    desc: def.desc,
    desc_en: def.desc_en,
    effects: [],
    craft: { coins: 200, materials: [{ item: def.mats[0], qty: 3 }, { item: def.mats[1], qty: 2 }] },
    dismantle: [{ item: def.mats[0], qty: 1 }, { item: def.mats[1], qty: 1 }],
    // T7 起使用通用强化台的费用与材料；蓝本 steps 只保留装备结构所需的档数。
    steps: Array.from({ length: 20 }, () => ({ coins: 0, materials: [] })),
  }));
  for (const gear of carry) {
    const index = out.slots.findIndex((g) => g.code === gear.code);
    if (index >= 0) out.slots[index] = gear;
    else out.slots.push(gear);
  }
  return out;
}

// ---------------------------------------------------------------- 战斗场地(计划 §10)

const COMBAT_BUILDINGS = [
  {
    code: 'HUNTING_LODGE', name: '猎屋', name_en: 'Hunting Lodge', icon: '🏹',
    desc: '挂弓晾皮的猎屋，五级后能拉满弓一箭穿云。',
    desc_en: 'A lodge of bows and drying hides; level 5 unlocks the piercing arrow.',
    skill: 'HUNT', unlock: 'PIERCE_CLOUD',
    tier: ['RABBIT_FUR', 'PHEASANT_FEATHER', 'DEER_ANTLER'],
  },
  {
    code: 'WATCHTOWER', name: '更楼', name_en: 'Watchtower', icon: '🏮',
    desc: '村口的更楼，鼓与灯常年不灭，五级后能点长明灯。',
    desc_en: 'The village watchtower keeps drum and lamp alight; level 5 lights the eternal lamp.',
    skill: 'WARD', unlock: 'ETERNAL_LAMP',
    tier: ['NIGHT_DEW', 'LAMP_FLOWER', 'WATCH_TALISMAN'],
  },
  {
    code: 'ALTAR', name: '法坛', name_en: 'Altar', icon: '🧿',
    desc: '朱砂黄纸的法坛，五级后能起九幽封。',
    desc_en: 'An altar of cinnabar and talisman paper; level 5 can seal the nine nethers.',
    skill: 'EXORCISE', unlock: 'SEAL_NINE_NETHER',
    tier: ['TALISMAN_ASH', 'YIN_JADE', 'DEMON_CRYSTAL'],
  },
];

/** 战斗场地与采集/加工同规格:10 级,材料取本技能前 3 档战利品 */
function combatBuildingSteps(tier) {
  const one = (item, qty) => ({ item, qty });
  return [
    { coins: 350, materials: [one(tier[0], 4)] },
    { coins: 1137, materials: [one(tier[0], 8)] },
    { coins: 2266, materials: [one(tier[0], 12)] },
    { coins: 3695, materials: [one(tier[1], 4), one(tier[0], 2)] },
    { coins: 5399, materials: [one(tier[1], 6), one(tier[0], 3)] },
    { coins: 7361, materials: [one(tier[1], 8), one(tier[0], 4)] },
    { coins: 9566, materials: [one(tier[2], 3), one(tier[1], 5)] },
    { coins: 12004, materials: [one(tier[2], 4), one(tier[1], 6), one(tier[0], 6)] },
    { coins: 14665, materials: [one(tier[2], 5), one(tier[1], 8), one(tier[0], 8)] },
    { coins: 17542, materials: [one(tier[2], 6), one(tier[1], 10), one(tier[0], 10)] },
  ];
}

// ---------------------------------------------------------------- 精炼场地(计划 §10)

const REFINE_BUILDINGS = [
  {
    code: 'ALCHEMY_LAB', name: '炼丹房', name_en: 'Alchemy Lab', icon: '⚗️',
    desc: '炉火三昼夜不停的炼丹房，五级后能点石成金。',
    desc_en: 'A lab whose furnace never cools; level 5 unlocks transmuting gold.',
    skill: 'ALCHEMY', unlock: 'TRANSMUTE_GOLD',
    tier: ['STOP_BLEED', 'EYE_DEW', 'LIGHT_BODY'],
  },
  {
    code: 'SMITHY', name: '精工坊', name_en: 'Smithy', icon: '🔨',
    desc: '一锤一淬的精工坊，五级后能淬火出护符与淬石。',
    desc_en: 'A smithy of hammer and quench; level 5 turns out charms and quench stones.',
    skill: 'SMITH', unlock: 'QUENCH_MASTER',
    tier: ['ROUGH_GRIND', 'IRON_SAND', 'QUENCH_OIL'],
  },
  {
    code: 'SALVAGE_SHED', name: '拆解棚', name_en: 'Salvage Shed', icon: '🪚',
    desc: '旧物堆到梁上的拆解棚，五级后能物尽其用。',
    desc_en: 'A shed of salvaged odds and ends; level 5 wastes nothing.',
    skill: 'SALVAGE', unlock: 'WASTE_NOT',
    tier: ['WOOD_SCRAP', 'OLD_NAIL', 'RAG_SCRAP'],
    efficiency: 200,
  },
];

const SITE_COIN_BASE = [350, 1137, 2266, 3695, 5399, 7361, 9566, 12004, 14665, 17542];
const SITE_COIN_FACTORS = [1, 2, 3, 8, 10, 15, 25, 35, 45, 80];

/**
 * 第四轮补齐的专属场地:鱼作/磨坊两条加工分线 + 换物/换钱/强化三门服务。
 * 主增益 SPEED/XP 与第三条效果都只指本技能;服务场地刻意不用本门服务特产施工,
 * 避免「先有产出才能建场地、场地又加成产出」。
 */
const PRODUCE_SITE_STOCK = [4, 16, 36, 28, 45, 60, 80, 100, 144, 280];
const SERVICE_SITES = [
  {
    code: 'MILL_HOUSE', name: '磨坊', name_en: 'Mill House', icon: '🌾', skill: 'MILL',
    desc: '石碾吱呀转个不停的磨坊，麦豆进来、粉面出去。',
    desc_en: 'A mill whose stone roller never stops, turning grain into flour.',
    effects: [['SPEED', 'MILL', 250], ['XP', 'MILL', 180], ['SAVE', 'MILL', 150]],
    stock: ['BEAN_MEAL', 'WHEAT_FLOUR', 'MILLET_FLOUR', 'BARLEY_GRITS', 'BUCKWHEAT_FLOUR',
      'RICE_FLOUR', 'SESAME_OIL', 'SESAME_PASTE', 'FINE_RICE_FLOUR', 'PEACH_RICE_CAKE'],
  },
  {
    code: 'FISHERY_SHED', name: '鱼作棚', name_en: 'Fishery Shed', icon: '🐟', skill: 'FISHERY',
    desc: '晒架挂满鱼干的鱼作棚，剖洗腌熏一站做完。',
    desc_en: 'A shed lined with drying racks, where fish are cleaned, cured and smoked.',
    effects: [['SPEED', 'FISHERY', 250], ['XP', 'FISHERY', 180], ['SAVE', 'FISHERY', 150]],
    stock: ['SALTED_MINNOW', 'SHRIMP_PASTE', 'ROCKFISH_FILLET', 'SILVER_FISH_SAUCE', 'CURED_STURGEON',
      'KOI_BROTH', 'BUTTERFLIED_EEL', 'SHARK_FLAKES', 'CURED_DRAGON_ROE', 'CURED_DRAGON_ROE'],
  },
  {
    code: 'CONVERT_STAND', name: '换物台', name_en: 'Swap Stand', icon: '⚖️', skill: 'CONVERT',
    desc: '一杆秤、两排货的换物台，同阶之间以物易物。',
    desc_en: 'A scale and two shelves of goods for swapping items of the same tier.',
    effects: [['SPEED', 'CONVERT', 250], ['XP', 'CONVERT', 180], ['EFFICIENCY', 'CONVERT', 150]],
    main: 'WOOD_PLANK',
  },
  {
    code: 'TRADE_OFFICE', name: '商号', name_en: 'Trade Office', icon: '🧾', skill: 'TRADE',
    desc: '算盘声不断的商号，收货议价都在这一间。',
    desc_en: 'An office of clicking abacuses where goods are bought and bargained.',
    effects: [['SPEED', 'TRADE', 250], ['XP', 'TRADE', 180], ['SELL_BONUS', 'TRADE', 100]],
    main: 'WOOD_PLANK',
  },
  {
    code: 'QUENCH_ROOM', name: '淬火间', name_en: 'Quench Room', icon: '🔥', skill: 'ENHANCE',
    desc: '炉火与油槽并排的淬火间，成败就在一瞬。',
    desc_en: 'A room of furnace and oil bath, where an upgrade succeeds or fails in a flash.',
    effects: [['SPEED', 'ENHANCE', 250], ['XP', 'ENHANCE', 180], ['EFFICIENCY', 'ENHANCE', 200]],
    main: 'IRON_INGOT',
  },
];

/**
 * 第四轮 C:19 门技能各一座 1 级工坊摆件(group: DECOR)。
 * 只给本技能 +50bp 速度、不再升级;建造价按该技能主场地 1 级材料的半量。
 */
const DECOR_SITES = [
  ['WOOD', 'DECOR_WOOD', '柴斧木架', 'Axe Rack', '🪓'],
  ['FORAGE', 'DECOR_FORAGE', '竹编药匾', 'Herb Tray', '🌿'],
  ['FISHING', 'DECOR_FISHING', '鱼篓挂架', 'Creel Stand', '🎣'],
  ['STONE', 'DECOR_STONE', '矿石样匣', 'Sample Case', '🪨'],
  ['RANCH', 'DECOR_RANCH', '草料木槽', 'Feed Trough', '🐐'],
  ['FARM', 'DECOR_FARM', '谷种陶罐', 'Seed Jars', '🌱'],
  ['COOKING', 'DECOR_COOKING', '灶君木牌', 'Stove Tablet', '🍲'],
  ['BREWING', 'DECOR_BREWING', '酒曲陶瓮', 'Yeast Crock', '🍶'],
  ['DAIRY', 'DECOR_DAIRY', '奶桶木墩', 'Milk Stool', '🥛'],
  ['FISHERY', 'DECOR_FISHERY', '鱼干晾架', 'Drying Rack', '🐟'],
  ['MILL', 'DECOR_MILL', '石磨风铃', 'Mill Chime', '🌬️'],
  ['SEWING', 'DECOR_SEWING', '织机梭盒', 'Shuttle Box', '🧵'],
  ['CRAFT', 'DECOR_CRAFT', '木工墨斗', 'Ink Line Box', '📏'],
  ['ALCHEMY', 'DECOR_ALCHEMY', '丹炉蒲团', 'Elixir Cushion', '⚗️'],
  ['SMITH', 'DECOR_SMITH', '铁砧垫木', 'Anvil Block', '⚒️'],
  ['SALVAGE', 'DECOR_SALVAGE', '拆件木盘', 'Salvage Tray', '🧰'],
  ['CONVERT', 'DECOR_CONVERT', '易物木牌', 'Barter Sign', '🔁'],
  ['TRADE', 'DECOR_TRADE', '钱串木架', 'Coin Rack', '🪙'],
  ['ENHANCE', 'DECOR_ENHANCE', '淬火水盆', 'Quenching Basin', '🔥'],
];

/** 加工分线场地:每级主料取本门产物,通用建材照旧 */
function produceSiteSteps(stock) {
  return PRODUCE_SITE_STOCK.map((qty, index) => {
    const materials = [{ item: stock[Math.min(index, stock.length - 1)], qty }];
    if (index === 1 || index === 2) materials.push({ item: 'WOOD_PLANK', qty: index * 2 });
    if (SITE_TRUSS[index]) materials.push({ item: 'TIMBER_TRUSS', qty: SITE_TRUSS[index] });
    if (SITE_BRACKET[index]) materials.push({ item: 'IRON_BRACKET', qty: SITE_BRACKET[index] });
    return { coins: SITE_COIN_BASE[index] * SITE_COIN_FACTORS[index], materials };
  });
}

/** 服务场地:木板/铁锭 + 木桁铁件,不用本门特产 */
function serviceSiteSteps(main) {
  return SITE_COIN_BASE.map((base, index) => {
    const materials = [{ item: main, qty: 2 + index * 2 }];
    if (SITE_TRUSS[index]) materials.push({ item: 'TIMBER_TRUSS', qty: SITE_TRUSS[index] });
    if (SITE_BRACKET[index]) materials.push({ item: 'IRON_BRACKET', qty: SITE_BRACKET[index] });
    return { coins: base * SITE_COIN_FACTORS[index], materials };
  });
}
const SITE_TRUSS = [0, 0, 0, 1, 2, 3, 4, 6, 8, 12];
const SITE_BRACKET = [0, 0, 0, 0, 0, 0, 5, 8, 12, 18];

function constructionCosts(steps, code) {
  const coinFactors = SITE_COIN_FACTORS;
  const stockFactors = [1, 2, 3, 4, 5, 6, 8, 10, 12, 20];
  return steps.map((step, index) => {
    const stock = new Map(step.materials.filter(m => m.item !== 'WOODEN_BOX')
      .map(m => [m.item, m.qty * stockFactors[index]]));
    if (code === 'TASK_DESK') stock.set(index < 3 ? 'SMALL_TIMBER' : 'PINE_LOG', (index + 2) * stockFactors[index]);
    if (index === 0 && stock.has('DRY_WOOD')) {
      stock.delete('DRY_WOOD');
      stock.set('SMALL_TIMBER', 4);
    }
    if (index === 1 || index === 2) stock.set('WOOD_PLANK', index * 2);
    if (SITE_TRUSS[index]) stock.set('TIMBER_TRUSS', SITE_TRUSS[index]);
    if (SITE_BRACKET[index]) stock.set('IRON_BRACKET', SITE_BRACKET[index]);
    return { coins: step.coins * coinFactors[index], materials: Array.from(stock, ([item, qty]) => ({ item, qty })) };
  });
}

/** 11 门生活技能的场地:主料取本门产出,按档位递进;木梁铁件这类通用建材照旧 */
const TRADE_SITE_SKILLS = new Set(['WOOD', 'FORAGE', 'FISHING', 'STONE', 'RANCH', 'FARM',
  'COOKING', 'BREWING', 'DAIRY', 'SEWING', 'CRAFT']);

/** 每级主料:[本门第几档产物, 数量];数量沿用旧版施工用料,只换物品 */
const TRADE_SITE_MIX = [
  [[0, 4]],
  [[1, 16]],
  [[1, 36]],
  [[2, 16], [0, 8]],
  [[2, 30], [1, 15]],
  [[2, 48], [1, 24]],
  [[3, 24], [2, 40]],
  [[4, 40], [3, 60]],
  [[5, 60], [4, 84]],
  [[6, 120], [5, 160]],
];

function tradeSiteSteps(skill) {
  const def = SKILLS.find((row) => row.code === skill);
  if (!def) {
    throw new Error(`场地技能没有产物档位:${skill}`);
  }
  return TRADE_SITE_MIX.map((mix, index) => {
    const materials = mix.map(([tier, qty]) => ({ item: def.tier[tier][0], qty }));
    if (index === 1 || index === 2) materials.push({ item: 'WOOD_PLANK', qty: index * 2 });
    if (SITE_TRUSS[index]) materials.push({ item: 'TIMBER_TRUSS', qty: SITE_TRUSS[index] });
    if (SITE_BRACKET[index]) materials.push({ item: 'IRON_BRACKET', qty: SITE_BRACKET[index] });
    return { coins: SITE_COIN_BASE[index] * SITE_COIN_FACTORS[index], materials };
  });
}

/** Preserve authored site recipes when regenerating the other content tables. */
function buildBuildings() {
  const file = read('buildings.json');
  const needsSchedule = !file.schedule;
  if (needsSchedule) {
    file.schedule = [1, 1, 1, 1, 2, 2, 2, 2, 3, 4].map((days) => ({
      planningDays: days > 1 ? 1 : 0, buildingDays: Math.max(1, days - 1),
    }));
    for (const site of file.buildings) site.steps = constructionCosts(site.steps, site.code);
  }
  const known = new Set(file.buildings.map((b) => b.code));
  // 三座战斗场地随狩猎/守夜/驱邪下线(V16.71):旧档里残留的也要清掉
  const retired = new Set(COMBAT_BUILDINGS.map((b) => b.code));
  const before = file.buildings.length;
  file.buildings = file.buildings.filter((b) => !retired.has(b.code));
  const removed = before - file.buildings.length;
  let added = 0;
  for (const def of REFINE_BUILDINGS) {
    if (known.has(def.code)) {
      continue;
    }
    const effects = [
      { kind: 'SPEED', target: def.skill, bp: 250 },
      { kind: 'XP', target: def.skill, bp: 180 },
    ];
    if (def.efficiency) {
      effects.push({ kind: 'EFFICIENCY', target: def.skill, bp: def.efficiency });
    }
    file.buildings.push({
      code: def.code, name: def.name, name_en: def.name_en, icon: def.icon,
      desc: def.desc, desc_en: def.desc_en,
      max_level: 10,
      effects,
      steps: constructionCosts(combatBuildingSteps(def.tier), def.code),
      skill: def.skill,
      unlock_action: def.unlock,
    });
    added++;
  }
  // 第四轮:鱼作/磨坊分线场地 + 换物/换钱/强化服务场地
  for (const site of SERVICE_SITES) {
    if (known.has(site.code)) {
      continue;
    }
    file.buildings.push({
      code: site.code, name: site.name, name_en: site.name_en, icon: site.icon,
      desc: site.desc, desc_en: site.desc_en,
      max_level: 10,
      effects: site.effects.map(([kind, target, bp]) => ({ kind, target, bp })),
      steps: site.main ? serviceSiteSteps(site.main) : produceSiteSteps(site.stock),
      skill: site.skill,
    });
    added++;
  }
  // 生活技能场地一律吃本门产出(V16.75):原先 11 栋全用同一套木石施工料,与本门工作脱节。
  // group 场地(1 级摆件等)只有一条建造步,不能被主场地那 10 档配方覆盖。
  let retuned = 0;
  const siteKinds = new Set(['GATHER', 'PROCESS', 'REFINE', 'SERVICE', 'COMBAT']);
  for (const site of file.buildings) {
    if (!site.skill || site.group) {
      continue;
    }
    // 场地主增益只指本技能：读旧内容时把类别 target 归一到本技能码（2026-12-18 口径）
    for (const effect of site.effects || []) {
      if (siteKinds.has(effect.target)) {
        effect.target = site.skill;
        retuned++;
      }
    }
    // 转入料理或酿造的旧工坊按成品用量计价，保留已经校准的施工清单。
    if (site.production_effects || !TRADE_SITE_SKILLS.has(site.skill)) {
      continue;
    }
    site.steps = tradeSiteSteps(site.skill);
    retuned++;
  }
  // 第四轮的两条加工分线场地也按本门产出重排(它在 TRADE_SITE_SKILLS 之外)
  for (const site of SERVICE_SITES) {
    if (!site.stock) {
      continue;
    }
    const row = file.buildings.find((b) => b.code === site.code);
    if (!row || row.production_effects) {
      continue;
    }
    row.steps = produceSiteSteps(site.stock);
    retuned++;
  }
  // 第四轮 C:1 级工坊摆件(19 门各一座),只给本技能 +50bp 速度,建造价按主场地 1 级材料半量
  for (const [skill, code, name, nameEn, icon] of DECOR_SITES) {
    if (known.has(code)) {
      continue;
    }
    const main = file.buildings.find((site) => site.skill === skill && !site.group && site.max_level > 1);
    const base = main && main.steps?.[0]?.materials?.[0];
    file.buildings.push({
      code, name, name_en: nameEn, icon,
      group: 'DECOR',
      desc: `${name}摆在院里，做本门活计时更顺手。`,
      desc_en: `A small ${nameEn.toLowerCase()} in the yard, smoothing this skill’s work.`,
      max_level: 1,
      effects: [{ kind: 'SPEED', target: skill, bp: 50 }],
      steps: [{ coins: 350, materials: base ? [{ item: base.item, qty: Math.max(1, Math.ceil(base.qty / 2)) }] : [] }],
      skill,
    });
    added++;
  }
  return { file, added, removed, changed: needsSchedule || added > 0 || removed > 0 || retuned > 0 };
}

// ---------------------------------------------------------------- 积分商店扩容(计划 §7.1/§7.4)

/**
 * 增幅道具定价:按效果强弱分档(消耗品,30 分钟一回)。
 * 单技能小步加成最便宜,全技能向与战斗向最贵;探险一趟 10 分钟约 24–40 积分。
 */
function boosterPoints(buff) {
  const [kind, target] = buff;
  const all = target === 'ALL';
  if (kind === 'POWER') {
    return 150;
  }
  if (kind === 'HEAL') {
    return 120;
  }
  if (kind === 'RARE') {
    return all ? 140 : 80;
  }
  if (kind === 'XP') {
    return all ? 120 : 60;
  }
  if (kind === 'YIELD') {
    return all ? 120 : 55;
  }
  return all ? 130 : 50;
}

/** 弹药兜底:工坊产出之外的第二条补给线,便宜量足(计划 §7.1) */
const SHOP_SUPPLIES = [
  ['ITEM_ARROW', 'ARROW', 10, 24, '补一束箭矢，进山打猎不缺弹药。', 'Restock a bundle of arrows.'],
  ['ITEM_LAMP_OIL', 'LAMP_OIL', 10, 30, '灯油只管够，守夜时灯火不熄。', 'Keep the watch-lamp burning.'],
  ['ITEM_TALISMAN_PAPER', 'TALISMAN_PAPER', 10, 36, '黄纸一沓，镇邪用得上。', 'A stack of talisman paper.'],
  ['ITEM_POTION', 'POTION', 3, 30, '现成的药剂，打硬仗前先备着。', 'Ready-made elixirs for a hard fight.'],
];

/** 保养件与加急券也走探险商店兜底(第四轮 §8 A/B) */
const SHOP_MAINTENANCE = [
  ['GRINDSTONE', 45, '修木作/精工工具时优先消耗，修掉一级磨损并护住半小时。',
    'Spent first when repairing woodwork or craft tools: mends one wear level and guards for half an hour.'],
  ['GEAR_OIL', 45, '缝纫工具保养，修一级磨损并护住半小时。',
    'Sewing tool care: mends one wear level and guards for half an hour.'],
  ['HEARTH_ASH', 45, '炼丹工具保养，修一级磨损并护住半小时。',
    'Alchemy tool care: mends one wear level and guards for half an hour.'],
];
const SHOP_RUSH = [
  ['CONVERT_RUSH', 50, '换物加急：立刻完成当前正在换的那一件。',
    'Swap rush: finish the swap in progress at once.'],
  ['TRADE_RUSH', 50, '换钱加急：立刻完成当前正在换钱的那一件。',
    'Trade rush: finish the trade in progress at once.'],
  ['ENHANCE_RUSH', 50, '强化加急：立刻完成当前正在强化的那一件。',
    'Enhance rush: finish the enhancement in progress at once.'],
  ['SALVAGE_RUSH', 50, '拆解加急：立刻完成当前正在拆解的那一件。',
    'Salvage rush: finish the salvage in progress at once.'],
];

/** 稀有引子的商店文案(第四轮 §8 F);价格统一 160 点,比同门增幅贵在「必出」 */
const SHOP_PRIMERS = [
  ['WOOD_RARE_PRIMER', 160, '点燃松烟引子，10 分钟内拾柴的稀有产出必定掉落。',
    'Light a pine-smoke primer: woodcutting rares are guaranteed for 10 minutes.'],
  ['FORAGE_RARE_PRIMER', 160, '百草引子焚起，10 分钟内采撷的稀有产出必定掉落。',
    'Burn a herb primer: foraging rares are guaranteed for 10 minutes.'],
  ['FISHING_RARE_PRIMER', 160, '鱼汛引子入水，10 分钟内垂钓的稀有产出必定掉落。',
    'Cast a shoal primer: fishing rares are guaranteed for 10 minutes.'],
  ['STONE_RARE_PRIMER', 160, '矿脉引子熏过岩壁，10 分钟内挖矿的稀有产出必定掉落。',
    'Smoke a vein primer: mining rares are guaranteed for 10 minutes.'],
  ['RANCH_RARE_PRIMER', 160, '牧群引子引动草场，10 分钟内牧养的稀有产出必定掉落。',
    'Set a herd primer: ranching rares are guaranteed for 10 minutes.'],
  ['FARM_RARE_PRIMER', 160, '谷雨引子撒进田垄，10 分钟内田作的稀有产出必定掉落。',
    'Scatter a grain-rain primer: farming rares are guaranteed for 10 minutes.'],
  ['COOKING_RARE_PRIMER', 160, '灶火引子送进炉膛，10 分钟内灶台的稀有产出必定掉落。',
    'Feed a hearth primer: cooking rares are guaranteed for 10 minutes.'],
  ['BREWING_RARE_PRIMER', 160, '酒曲引子拌入粮醅，10 分钟内酿坊的稀有产出必定掉落。',
    'Stir in a wort primer: brewing rares are guaranteed for 10 minutes.'],
  ['DAIRY_RARE_PRIMER', 160, '乳香引子悬在乳坊，10 分钟内乳坊的稀有产出必定掉落。',
    'Hang a cream primer: dairy rares are guaranteed for 10 minutes.'],
  ['FISHERY_RARE_PRIMER', 160, '盐卤引子下缸，10 分钟内鱼作的稀有产出必定掉落。',
    'Drop a brine primer: fish-curing rares are guaranteed for 10 minutes.'],
  ['MILL_RARE_PRIMER', 160, '麦风引子催动风车，10 分钟内磨坊的稀有产出必定掉落。',
    'Spin a mill primer: milling rares are guaranteed for 10 minutes.'],
  ['SEWING_RARE_PRIMER', 160, '针脚引子穿上线脚，10 分钟内缝纫的稀有产出必定掉落。',
    'Thread a stitch primer: sewing rares are guaranteed for 10 minutes.'],
];

/** 商店是手写档:只补缺失条目,不动已有宝箱与兑换(计划 §7.4 只从探险商店换) */
function buildShops(items) {
  const byCode = new Map(items.items.map((i) => [i.code, i]));
  const file = read('expeditions.json');
  const known = new Set(file.shop.map((s) => s.code));
  let added = 0;
  for (const [code, item, qty, points, desc, descEn] of SHOP_SUPPLIES) {
    if (known.has(code)) {
      continue;
    }
    const def = byCode.get(item);
    file.shop.push({
      code, kind: 'ITEM', name: def.name, name_en: def.name_en, desc, desc_en: descEn,
      points, item, qty,
    });
    known.add(code);
    added++;
  }
  for (const [item, name, nameEn, , , buff] of BOOSTERS) {
    const code = `ITEM_${item}`;
    if (known.has(code)) {
      continue;
    }
    file.shop.push({
      code, kind: 'ITEM', name, name_en: nameEn,
      desc: `${name}，用后 ${buff[3]} 分钟内见效。`,
      desc_en: `${nameEn}; effective for ${buff[3]} minutes after use.`,
      points: boosterPoints(buff), item, qty: 1,
    });
    known.add(code);
    added++;
  }
  for (const [item, points, desc, descEn] of [...SHOP_MAINTENANCE, ...SHOP_RUSH, ...SHOP_PRIMERS]) {
    const code = `ITEM_${item}`;
    if (known.has(code)) {
      continue;
    }
    const def = byCode.get(item);
    file.shop.push({
      code, kind: 'ITEM', name: def.name, name_en: def.name_en, desc, desc_en: descEn,
      points, item, qty: 1,
    });
    known.add(code);
    added++;
  }
  return { file, added };
}

// ---------------------------------------------------------------- 主流程

function main() {
  const items = buildItems();
  const actions = buildActions(items.items);
  const tools = buildTools();
  buildFoodWorkshops(items.items, actions.actions, tools.tools, BANDS);
  // 鱼作/磨坊的稀有在 buildActions 之后才进目录,这里补齐它们的拆解动作
  const recycled = new Set(actions.actions.map(action => action.code));
  for (const rare of items.items) {
    if (rare.expected_hours > 0 && !recycled.has('RECYCLE_' + rare.code)) {
      actions.actions.push(recycleAction(rare));
      recycled.add('RECYCLE_' + rare.code);
    }
  }
  const toolNames = new Map(read('tools.json').tools.map(row => [row.code, row]));
  for (let i = 0; i < tools.tools.length; i++) {
    const tool = tools.tools[i];
    const saved = toolNames.get(tool.code);
    if (!saved?.names && !saved?.names_en) continue;
    // 逐阶名保留在原位置(name 之后),避免整份 tools.json 因键序抖动
    const merged = { code: tool.code, craft_skill: tool.craft_skill, action: tool.action, skill: tool.skill, name: tool.name };
    if (saved.names) merged.names = saved.names;
    merged.name_en = tool.name_en;
    if (saved.names_en) merged.names_en = saved.names_en;
    for (const [key, value] of Object.entries(tool)) if (!(key in merged)) merged[key] = value;
    tools.tools[i] = merged;
  }
  // 生活技能的界段稀有已在 buildActions 里挂好;战斗技能的低阶动作仍补基础稀有
  const firstRare = new Map(SKILLS.filter(skill => skill.kind === 'COMBAT')
    .map(skill => [skill.code, skill.rares[0][0]]));
  for (const action of actions.actions) {
    if (!action.rares?.length && firstRare.has(action.skill)) {
      action.rares = [{ item: firstRare.get(action.skill), qty: 1 }];
    }
  }
  const enhance = buildEnhance();
  const buildings = buildBuildings();
  const equipment = extendEquipment(read('equipment.json'));
  // 动作表要先由 buildWorkGrid 收尾(工坊动作重挂 88 级、九图首领补位),装备配方才能取到正确的战利品档位
  populateCombat(actions.actions);
  buildWorkGrid(items.items, actions.actions, buildings.file.buildings, BANDS);
  assignMonsterDefenses(actions.actions);
  // 怪物属性由内容表维护，巡逻沿用同种怪物。重生成工作与材料时保留人工校准的对抗数据。
  const profiles = new Map(read('monsters.json').monsters.map(({ code, battle }) => [code, battle]))
  for (const action of actions.actions) {
    if (!action.battle) continue
    const saved = profiles.get(action.code)
    if (!saved?.stats) throw new Error('Missing monster stats: ' + action.code)
    Object.assign(action.battle, { stats: saved.stats, defenses: saved.defenses })
  }
  const gearContent = rebuildGear(equipment.slots, actions.actions, items.items);
  equipment.sets = gearContent.sets;
  for (const kind of gearContent.affixes) {
    if (!equipment.affixes.some(row => row.kind === kind && row.target === 'COMBAT')) {
      equipment.affixes.push({ kind, target: 'COMBAT' });
    }
  }

  // V16.71 起战斗怪物独立成表:狩猎/守夜/驱邪的动作写 monsters.json 并去掉 skill,
  // actions.json 只留生活/地区动作(内容校验会拒绝两边编码冲突与带 skill 的怪物)。
  const monsters = { monsters: [] };
  const combatSkills = new Set(['HUNT', 'WARD', 'EXORCISE']);
  actions.actions = actions.actions.filter((action) => {
    if (!combatSkills.has(action.skill) || !action.battle) {
      return true;
    }
    const { skill, ...monster } = action;
    // 战斗场地已下线,工坊动作的场地门槛置空(内容校验要求编码存在)
    if ('require_building' in monster) {
      monster.require_building = null;
      monster.require_building_level = 0;
    }
    monsters.monsters.push(monster);
    return false;
  });

  // 自检:物品不重复、动作引用的物品都存在
  const codes = new Set();
  for (const item of items.items) {
    if (codes.has(item.code)) {
      throw new Error(`物品编码重复:${item.code}`);
    }
    codes.add(item.code);
  }
  const allActions = [...actions.actions, ...monsters.monsters];
  for (const action of allActions) {
    for (const row of [...(action.inputs || []), ...action.yields]) {
      if (!codes.has(row.item)) {
        throw new Error(`动作 ${action.code} 引用未知物品 ${row.item}`);
      }
    }
    for (const rare of action.rares || []) {
      if (!codes.has(rare.item)) {
        throw new Error(`动作 ${action.code} 稀有物品不存在 ${rare.item}`);
      }
    }
  }
  const SERVICE_SKILLS = new Set(['CONVERT', 'TRADE', 'ENHANCE', 'SALVAGE']);
  for (const tool of tools.tools) {
    // 高阶服务没有挂机动作,工具靠服务结算生效
    if (!SERVICE_SKILLS.has(tool.skill) && !allActions.some((a) => a.skill === tool.skill)) {
      throw new Error(`工具 ${tool.code} 的技能没有动作`);
    }
    for (const step of tool.steps) {
      for (const mat of step.materials) {
        if (!codes.has(mat.item)) {
          throw new Error(`工具 ${tool.code} 引用未知物品 ${mat.item}`);
        }
      }
    }
  }

  if (!equipment.workshopRecipes) {
    for (const gear of equipment.slots.filter(row => row.craft && row.require_level >= 37)) {
      if (['STAR_BELL', 'BROCADE_ROBE', 'JADE_PAULDRON'].includes(gear.code)) gear.require_level = 100;
      if (['SILVER_BRACERS', 'CLOUD_SHOES'].includes(gear.code)) gear.require_level = 88;
      const tier = gear.require_level >= 100 ? 9 : gear.require_level >= 88 ? 8 : gear.require_level >= 75 ? 7 : 4;
      gear.craft.coins *= {4: 10, 7: 30, 8: 40, 9: 80}[tier];
      for (const mat of gear.craft.materials) mat.qty *= {4: 4, 7: 8, 8: 10, 9: 16}[tier];
      gear.craft.materials.push({item: 'TIMBER_TRUSS', qty: tier});
      if (tier >= 7) gear.craft.materials.push({item: 'IRON_BRACKET', qty: tier}, {item: 'AGATE', qty: tier === 7 ? 1 : 2});
      if (tier === 9) gear.craft.materials.push({item: 'STAR_DUST', qty: 1});
    }
    equipment.workshopRecipes = 1;
  }
  // 装备档位与配方已由 homestead-gear-content.mjs 的 rebuildGear 全量重建,
  // 旧的 alignGearBands(只认 1/37/75/100 四档)已删除。
  for (const gear of equipment.slots) {
    const mats = [
      ...(gear.craft ? gear.craft.materials : []),
      ...(gear.dismantle || []),
      ...gear.steps.flatMap((step) => step.materials),
    ];
    for (const mat of mats) {
      if (!codes.has(mat.item)) {
        throw new Error(`装备 ${gear.code} 引用未知物品 ${mat.item}`);
      }
    }
  }

  const shops = buildShops(items);
  for (const row of shops.file.shop) {
    if (row.kind === 'ITEM' && !codes.has(row.item)) {
      throw new Error(`商店 ${row.code} 指向未知物品 ${row.item}`);
    }
  }
  // 增幅道具与稀有引子都要能换到,否则内容里就是死物
  for (const [item] of [...BOOSTERS, ...PRIMERS]) {
    if (!shops.file.shop.some((s) => s.item === item)) {
      throw new Error(`增幅道具 ${item} 没有获取途径`);
    }
  }

  // 主动战斗技能的技能书:每门非怪物技能一本,BOOK 分类;只从战斗掉落与宝箱开出(不进任何采集/加工产出)
  const battleSkills = read('battle-skills.json');
  function toMilliseconds(row) {
    for (const [legacy, field] of [['cd_turns', 'cd_ms'], ['cast_turns', 'recover_ms'], ['turns', 'duration_ms']]) {
      if (row[legacy] === undefined) continue;
      row[field] ??= row[legacy] * 1000;
      delete row[legacy];
    }
    for (const effect of row.effects || []) toMilliseconds(effect);
  }
  for (const row of [...battleSkills.skills, ...battleSkills.monster_skills]) toMilliseconds(row);
  write('battle-skills.json', battleSkills);
  for (const skill of battleSkills.skills) {
    items.items.push({
      code: `BOOK_${skill.code}`,
      name: `${skill.name}秘籍`,
      name_en: `${skill.name_en} Manual`,
      category: 'BOOK',
      sell_price: 0,
    });
  }

  const skillBook = read('skills.json');
  const lines = { CRAFT: 'WOOD', SEWING: 'FORAGE', FISHERY: 'FISHING', SMITH: 'STONE', DAIRY: 'RANCH', MILL: 'FARM' };
  for (const skill of skillBook.skills) {
    if (skill.group === 'gather' || lines[skill.code]) skill.line = lines[skill.code] || skill.code;
  }
  write('skills.json', skillBook);
  write('battle_difficulty.json', [
    ['NORMAL', 10000, 10000], ['HARD', 15000, 14000], ['NIGHTMARE', 22000, 18000],
  ].map(([code, strength, reward]) => ({
    code, hp_bp: strength, atk_bp: strength, coin_bp: reward, xp_bp: reward, loot_bp: reward, rare_bp: reward,
  })));
  write('professions.json', [
    { code: 'VITALITY', icon: '🩸' },
    { code: 'QI', icon: '🛡️' },
    { code: 'SPIRIT', icon: '🔷' },
    { code: 'ATTACK', icon: '⚔️' },
    { code: 'MELEE', icon: '🗡️' },
    { code: 'RANGED', icon: '🏹' },
    { code: 'MAGIC', icon: '✨' },
  ]);
  write('items.json', items);
  write('actions.json', actions);
  write('monsters.json', monsters);
  write('tools.json', tools);
  write('enhance.json', enhance);
  write('equipment.json', equipment);
  write('buildings.json', buildings.file);
  if (shops.added > 0) {
    write('expeditions.json', shops.file);
  }
  console.log('[homestead-gen] buildings added=%d total=%d', buildings.added, buildings.file.buildings.length);
  console.log('[homestead-gen] shop added=%d total=%d', shops.added, shops.file.shop.length);

  const byCategory = {};
  for (const item of items.items) {
    byCategory[item.category] = (byCategory[item.category] || 0) + 1;
  }
  const byRarity = {};
  for (const item of items.items.filter((i) => i.rarity)) {
    byRarity[item.rarity] = (byRarity[item.rarity] || 0) + 1;
  }
  console.log('[homestead-gen] items=%d %j', items.items.length, byCategory);
  console.log('[homestead-gen] rares=%j', byRarity);
  console.log('[homestead-gen] actions=%d tools=%d enhance=%d',
    actions.actions.length, tools.tools.length, enhance.levels.length);
}

main();
