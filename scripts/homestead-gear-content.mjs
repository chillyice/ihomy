// 瓦舍炊烟 9 档战斗装备生成器(唯一口径;equipment.json 只由脚本写)。
//
// 结构:11 个护具家族 × 9 档 × 4 条线(COMMON + 近战/远程/法术)= 396 件
//      11 种攻击方式 × 9 档 = 99 件武器(旧版同档备选保留,额外几件)
//      行囊 2 件、任务装备 3 件(无战斗属性)。
// 旧蓝本一律保留编码(旧实例继续可用),只重定义:清掉 power/set/POWER 效果,补 stats 与 school。
// 每件只给 4–6 项属性,按部位权重 + 流派模板挑选;数值取整数,不写浮点。

export const LEVELS = [1, 13, 25, 37, 50, 62, 75, 88, 100];

const ARMOR_SLOTS = [
  'HEAD', 'BODY', 'SHOULDER', 'HANDS', 'WAIST', 'FEET', 'CLOAK', 'NECK', 'WRIST', 'RING', 'CHARM',
];

const SCHOOLS = ['COMMON', 'MELEE', 'RANGED', 'MAGIC'];

const WEAPONS = [
  { type: 'THRUST', name: '短矛', en: 'Spear', skill: 'SMITH', element: null },
  { type: 'BASH', name: '圆盾', en: 'Shield', skill: 'CRAFT', element: null },
  { type: 'SLASH', name: '长刀', en: 'Sabre', skill: 'SMITH', element: null },
  { type: 'METAL', name: '鸣金铃', en: 'Metal chime', skill: 'SMITH', element: 'METAL' },
  { type: 'WOOD', name: '青枝杖', en: 'Wood staff', skill: 'CRAFT', element: 'WOOD' },
  { type: 'WATER', name: '潮纹珠', en: 'Tide pearl', skill: 'SEWING', element: 'WATER' },
  { type: 'FIRE', name: '引火符', en: 'Ember talisman', skill: 'CRAFT', element: 'FIRE' },
  { type: 'EARTH', name: '镇土印', en: 'Earth seal', skill: 'CRAFT', element: 'EARTH' },
  { type: 'BOW', name: '竹背弓', en: 'Bamboo bow', skill: 'CRAFT', element: null },
  { type: 'CROSSBOW', name: '机弩', en: 'Crossbow', skill: 'CRAFT', element: null },
  { type: 'THROW', name: '飞环', en: 'Throwing ring', skill: 'SMITH', element: null },
];

const TIER_CN = ['', '青', '铜', '铁', '钢', '银', '鎏', '玄', '天'];
const TIER_EN = ['Rough', 'Green', 'Copper', 'Iron', 'Steel', 'Silver', 'Gilded', 'Mystic', 'Heaven'];

const SCHOOL_CN = { COMMON: '', MELEE: '铁卫', RANGED: '羽行', MAGIC: '灵犀' };
const SCHOOL_EN = { COMMON: 'Balanced', MELEE: 'Vanguard', RANGED: 'Ranger', MAGIC: 'Arcane' };

const SLOT_CN = {
  HEAD: ['头巾', '护额', '冠'],
  BODY: ['短褐', '长衣', '战袍'],
  SHOULDER: ['护肩', '披膊'],
  HANDS: ['手套', '护手'],
  WAIST: ['腰带', '束带'],
  FEET: ['软靴', '行靴'],
  CLOAK: ['披风', '斗篷'],
  NECK: ['项链', '颈饰'],
  WRIST: ['护腕', '腕绳'],
  RING: ['指环', '戒指'],
  CHARM: ['挂坠', '护符'],
};

const SLOT_EN = {
  HEAD: 'Headwear', BODY: 'Robe', SHOULDER: 'Pauldrons', HANDS: 'Gloves', WAIST: 'Belt',
  FEET: 'Boots', CLOAK: 'Cloak', NECK: 'Necklace', WRIST: 'Wristbands', RING: 'Ring', CHARM: 'Charm',
};

// 每档基础点数 S:平铺值 = 系数 × S,BP 值同理(基点)
const SCALE = [6, 10, 16, 25, 38, 55, 78, 108, 150];

// 部位默认属性(COMMON 线);流派线在此基础上替换/追加
const SLOT_STATS = {
  HEAD: ['HP', 'DEF', 'ACCURACY', 'MP_REGEN'],
  BODY: ['HP', 'DEF', 'DEF_MELEE', 'TENACITY'],
  SHOULDER: ['DEF', 'HP', 'BLOCK', 'TENACITY'],
  HANDS: ['ATK', 'CRIT', 'ACCURACY', 'ATK_SPEED'],
  WAIST: ['HP', 'HP_REGEN', 'MP', 'TENACITY'],
  FEET: ['DODGE_MELEE', 'ATK_SPEED', 'HP', 'DODGE_RANGED'],
  CLOAK: ['CRIT_RESIST', 'MP', 'DEF_MAGIC', 'RES_FIRE'],
  NECK: ['CRIT', 'CRIT_DMG', 'SKILL_DMG', 'BOSS_DMG'],
  WRIST: ['ACCURACY', 'CAST_SPEED', 'MP_REGEN', 'MP'],
  RING: ['CRIT', 'PIERCE', 'LIFESTEAL', 'ATK_SPEED'],
  CHARM: ['XP_BONUS', 'RARE_BONUS', 'COIN_BONUS', 'CDR'],
};

const SCHOOL_STATS = {
  MELEE: ['ATK_MELEE', 'DEF_MELEE', 'BLOCK', 'TENACITY', 'LIFESTEAL'],
  RANGED: ['ATK_RANGED', 'DEF_RANGED', 'CRIT', 'ACCURACY', 'ATK_SPEED', 'DODGE_RANGED'],
  MAGIC: ['ATK_MAGIC', 'DEF_MAGIC', 'MP', 'CAST_SPEED', 'MP_REGEN'],
};

const ELEMENTS = ['METAL', 'WOOD', 'WATER', 'FIRE', 'EARTH'];

/** 属性 → 数值(平铺与基点两套) */
function statValue(stat, tier) {
  const s = SCALE[tier];
  switch (stat) {
    case 'HP': return 10 * s;
    case 'MP': return 6 * s;
    case 'HP_REGEN': return Math.max(1, Math.round(s / 6));
    case 'MP_REGEN': return Math.max(1, Math.round(s / 8));
    case 'ATK': case 'DEF': return 2 * s;
    case 'ATK_MELEE': case 'ATK_RANGED': case 'ATK_MAGIC': return Math.round(1.2 * s);
    case 'DEF_MELEE': case 'DEF_RANGED': case 'DEF_MAGIC': return Math.round(1.2 * s);
    case 'ATK_METAL': case 'ATK_WOOD': case 'ATK_WATER': case 'ATK_FIRE': case 'ATK_EARTH': return s;
    case 'RES_METAL': case 'RES_WOOD': case 'RES_WATER': case 'RES_FIRE': case 'RES_EARTH': return 12 * s;
    case 'CRIT': return 8 * s;
    case 'CRIT_DMG': return 16 * s;
    case 'PIERCE': return 6 * s;
    case 'ACCURACY': return 8 * s;
    case 'SKILL_DMG': return 6 * s;
    case 'BOSS_DMG': return 5 * s;
    case 'DODGE_MELEE': case 'DODGE_RANGED': case 'DODGE_MAGIC': return 6 * s;
    case 'BLOCK': case 'TENACITY': case 'CRIT_RESIST': return 6 * s;
    case 'LIFESTEAL': case 'REFLECT': return 4 * s;
    case 'ATK_SPEED': case 'CAST_SPEED': return 8 * s;
    case 'CDR': case 'MP_COST': case 'HEAL_BONUS': return 6 * s;
    case 'XP_BONUS': case 'RARE_BONUS': case 'COIN_BONUS': return 6 * s;
    default: return 0;
  }
}

function maxTier(level) {
  let best = 0;
  LEVELS.forEach((value, index) => {
    if (level >= value) best = index;
  });
  return best;
}

function armorStats(slot, school, tier) {
  const stats = new Set(SLOT_STATS[slot]);
  if (school !== 'COMMON') {
    // 流派线:把通用攻防换成对应通道,再补两项招牌属性
    if (stats.has('ATK')) {
      stats.delete('ATK');
      stats.add(`ATK_${school}`);
    }
    if (stats.has('DEF')) {
      stats.delete('DEF');
      stats.add(`DEF_${school}`);
    }
    for (const extra of SCHOOL_STATS[school]) {
      if (stats.size >= 6) break;
      stats.add(extra);
    }
    if (school === 'MAGIC' && stats.size < 6) {
      stats.add(`ATK_${ELEMENTS[ARMOR_SLOTS.indexOf(slot) % ELEMENTS.length]}`);
    }
  }
  return Object.fromEntries([...stats].filter(Boolean).map((stat) => [stat, statValue(stat, tier)]));
}

function weaponStats(type, tier) {
  const entry = WEAPONS.find((row) => row.type === type);
  const group = ['THRUST', 'BASH', 'SLASH'].includes(type) ? 'MELEE'
    : ['BOW', 'CROSSBOW', 'THROW'].includes(type) ? 'RANGED' : 'MAGIC';
  const stats = new Set([`ATK_${group}`, 'ATK']);
  if (group === 'MELEE') stats.add(tier % 2 === 0 ? 'PIERCE' : 'BLOCK');
  if (group === 'RANGED') {
    stats.add('CRIT');
    stats.add('ACCURACY');
    stats.add('ATK_SPEED');
  }
  if (group === 'MAGIC') {
    stats.add('MP');
    stats.add('CAST_SPEED');
    if (entry.element) stats.add(`ATK_${entry.element}`);
  }
  stats.add(tier >= 5 ? 'CRIT_DMG' : 'CRIT');
  return Object.fromEntries([...stats].map((stat) => [stat, statValue(stat, tier)]));
}

/** 组件材料:按手艺取通用部件,战利品由战斗产出里挑一件本档可得的 */
const COMPONENT = { SEWING: 'LINEN_CLOTH', CRAFT: 'WOOD_PLANK', SMITH: 'IRON_INGOT', ALCHEMY: 'STOP_BLEED' };
const BINDING = { SEWING: 'FLAX', CRAFT: 'PINE_TWIG', SMITH: 'PEBBLE', ALCHEMY: 'WILD_BERRY' };

function trophyPool(actions) {
  const rows = [];
  for (const action of actions || []) {
    if (!action.battle || !action.yields?.length) continue;
    for (const drop of action.yields) {
      rows.push({ item: drop.item, level: action.level ?? 1 });
    }
  }
  return rows.sort((left, right) => left.level - right.level || left.item.localeCompare(right.item));
}

function pickTrophy(pool, level, salt) {
  const eligible = pool.filter((row) => row.level <= level);
  if (!eligible.length) return null;
  const tail = eligible.slice(-6);
  return tail[Math.abs(salt) % tail.length].item;
}

/** 第六档工坊货(箭/灯油/符纸/药剂)的用途:按手艺与流派分到装备配方,别让产线断头 */
function signatureFor(craftSkill, school, salt) {
  if (craftSkill === 'ALCHEMY') return 'POTION';
  // 法术线一半用符纸、一半用药剂淬灵(两类都是 62 级工坊货,保证都有去处)
  if (school === 'MAGIC') return Math.abs(salt) % 2 === 0 ? 'POTION' : 'TALISMAN_PAPER';
  if (craftSkill === 'SMITH') return 'ARROW';
  return 'LAMP_OIL';
}

function recipe(craftSkill, level, tier, pool, salt, school = null) {
  const component = COMPONENT[craftSkill] || 'WOOD_PLANK';
  const binding = BINDING[craftSkill] || 'PINE_TWIG';
  const materials = [
    { item: component, qty: 2 + tier * 2 },
    { item: binding, qty: tier === 0 ? 1 : 2 + tier },
  ];
  const trophy = pickTrophy(pool, level, salt);
  if (trophy) materials.push({ item: trophy, qty: 1 + Math.floor(tier / 2) });
  if (tier >= 3) materials.push({ item: 'TIMBER_TRUSS', qty: tier });
  if (tier >= 4) materials.push({ item: 'IRON_BRACKET', qty: tier });
  if (tier === 5) materials.push({ item: signatureFor(craftSkill, school, salt), qty: 2 });
  if (tier >= 6) materials.push({ item: 'AGATE', qty: tier >= 8 ? 2 : 1 });
  if (tier >= 8) materials.push({ item: 'STAR_DUST', qty: 1 });
  // 副本首领碎片要有装备配方这条出路(内容校验要求战利品既有生活也有装备用途)。
  // 1/4/7 档各覆盖三档装备,碎片档位不能高于配方档位。
  const shardTier = tier >= 7 ? 7 : tier >= 4 ? 4 : 1;
  const shardSkill = ['HUNT', 'WARD', 'EXORCISE'][Math.abs(salt) % 3];
  materials.push({ item: `${shardSkill}_SHARD_${shardTier}`, qty: tier >= 7 ? 2 : 1 });
  const coins = Math.round(40 * Math.pow(3.4, tier));
  return { coins, materials };
}

function steps(craftSkill, level, tier, pool, salt, school = null) {
  const component = COMPONENT[craftSkill] || 'WOOD_PLANK';
  const trophy = pickTrophy(pool, level, salt);
  const base = recipe(craftSkill, level, tier, pool, salt, school);
  const out = [];
  for (let i = 0; i < 20; i++) {
    const materials = [{ item: component, qty: 1 + Math.floor(i / 2) + tier }];
    // 强化第 i 步只允许 ≤ i+2 档的材料(内容校验口径):本档战利品要等步数追上档位才进配方
    if (trophy && i % 3 === 2 && tier + 1 <= i + 2) materials.push({ item: trophy, qty: 1 + Math.floor(i / 6) });
    out.push({ coins: Math.round(base.coins * Math.pow(1.55, i + 1)), materials });
  }
  return out;
}

function cleanEffects(effects) {
  // 旧 POWER 效果是三维战力的替代品,新体系由 stats 承担;生活效果保留
  return (effects || []).filter((effect) => effect && effect.kind && effect.kind !== 'POWER');
}

function commonArmor(slots, slot, tier, level, pool) {
  const existing = slots.filter((row) => row.slot === slot && row.school === 'COMMON'
    && row.require_level === level);
  if (existing.length) return;
  const pattern = slots.find((row) => row.slot === slot && row.skill && row.craft) || {};
  const craftSkill = pattern.craft_skill || 'CRAFT';
  const stamp = `${slot}_COMMON_${level}`;
  const salt = level * 31 + slot.length;
  slots.push({
    code: `G_${stamp}`,
    slot,
    skill: pattern.skill || 'CRAFT',
    craft_skill: craftSkill,
    require_level: level,
    source: 'CRAFT',
    school: 'COMMON',
    stats: armorStats(slot, 'COMMON', tier),
    effects: [],
    name: `${TIER_CN[tier]}${SLOT_CN[slot][tier % SLOT_CN[slot].length]}`,
    name_en: `${TIER_EN[tier]} ${SLOT_EN[slot]}`,
    desc: '按九档工坊图纸打造的均衡护具,四项属性可自由搭配。',
    desc_en: 'Balanced armour cut from the nine-tier workshop plans.',
    craft: recipe(craftSkill, level, tier, pool, salt, 'COMMON'),
    dismantle: [{ item: COMPONENT[craftSkill] || 'WOOD_PLANK', qty: 1 }],
    steps: steps(craftSkill, level, tier, pool, salt, 'COMMON'),
  });
}

function schoolArmor(slots, slot, school, tier, level, pool) {
  const code = `G_${slot}_${school}_${level}`;
  if (slots.some((row) => row.code === code)) return;
  const pattern = slots.find((row) => row.slot === slot && row.skill && row.craft) || {};
  const craftSkill = pattern.craft_skill || 'CRAFT';
  const salt = level * 37 + slot.length + school.length;
  slots.push({
    code,
    slot,
    skill: pattern.skill || 'CRAFT',
    craft_skill: craftSkill,
    require_level: level,
    source: 'CRAFT',
    school,
    stats: armorStats(slot, school, tier),
    effects: [],
    name: `${SCHOOL_CN[school]}${TIER_CN[tier]}${SLOT_CN[slot][tier % SLOT_CN[slot].length]}`,
    name_en: `${TIER_EN[tier]} ${SCHOOL_EN[school]} ${SLOT_EN[slot]}`,
    desc: {
      MELEE: '近战流的护具:厚料护住要害,近身时更敢换血。',
      RANGED: '远程流的护具:轻便合身,出手更快、箭不虚发。',
      MAGIC: '法术流的护具:灵纹引气,读条更短、五行更顺。',
    }[school],
    desc_en: {
      MELEE: 'Vanguard armour: heavy padding for close-quarter trades.',
      RANGED: 'Ranger armour: light and quick, made for steady hands.',
      MAGIC: 'Arcane armour: spirit-veined, shortening every cast.',
    }[school],
    craft: recipe(craftSkill, level, tier, pool, salt, school),
    dismantle: [{ item: COMPONENT[craftSkill] || 'WOOD_PLANK', qty: 1 }],
    steps: steps(craftSkill, level, tier, pool, salt, school),
  });
}

function weaponRow(slots, entry, tier, level, pool) {
  const code = `G_${entry.type}_${level}`;
  // 旧版同攻击方式同档的蓝本继续作为备选,不再重复生成
  if (slots.some((row) => row.code === code
    || (row.slot === 'WEAPON' && row.attack_type === entry.type && row.require_level === level))) return;
  const pattern = slots.find((row) => row.attack_type === entry.type && row.craft) || {};
  const craftSkill = entry.skill;
  const salt = level * 41 + entry.type.length;
  const weaponSchool = ['THRUST', 'BASH', 'SLASH'].includes(entry.type) ? 'MELEE'
    : ['BOW', 'CROSSBOW', 'THROW'].includes(entry.type) ? 'RANGED' : 'MAGIC';
  slots.push({
    code,
    slot: 'WEAPON',
    skill: pattern.skill || entry.skill,
    craft_skill: craftSkill,
    require_level: level,
    source: 'CRAFT',
    attack_type: entry.type,
    school: weaponSchool,
    stats: weaponStats(entry.type, tier),
    effects: [],
    name: `${TIER_CN[tier]}${entry.name}`,
    name_en: `${TIER_EN[tier]} ${entry.en}`,
    desc: '按攻击方式与档位打造的武器,附带该流派的核心战斗属性。',
    desc_en: 'A weapon cut for one attack style and tier, carrying its core combat stats.',
    craft: recipe(craftSkill, level, tier, pool, salt, weaponSchool),
    dismantle: [{ item: COMPONENT[craftSkill] || 'WOOD_PLANK', qty: 1 }],
    steps: steps(craftSkill, level, tier, pool, salt, weaponSchool),
  });
}

// ---------------------------------------------------------------- 第四轮工作线(8 条新线 + 3 组补薄)
// 每条线 4 件打造(1/37/75/100)+ 1 件 T9 掉落;效果 target 一律写本技能码。
// 八维口径:采集 T7 用 YIELD,加工/再加工 T7 用 SAVE;换物=效率+卖价、换钱=节约+卖价、
// 强化/拆解=效率+节约(计划 §1.1,P1 起不再照抄模板表的 YIELD)。

const WORK_EFFECT_PLANS = {
  gather: {
    1: [['SPEED', 300]],
    37: [['XP', 400]],
    75: [['YIELD', 400]],
    100: [['RARE', 250], ['XP', 400]],
    drop: [['YIELD', 500], ['XP', 500]],
  },
  process: {
    1: [['SPEED', 300]],
    37: [['XP', 400]],
    75: [['SAVE', 400]],
    100: [['RARE', 250], ['XP', 400]],
    drop: [['SAVE', 500], ['XP', 500]],
  },
  convert: {
    1: [['SPEED', 300]],
    37: [['XP', 400]],
    75: [['EFFICIENCY', 400]],
    100: [['SELL_BONUS', 400], ['EFFICIENCY', 300]],
    drop: [['EFFICIENCY', 500], ['SELL_BONUS', 400]],
  },
  trade: {
    1: [['SPEED', 300]],
    37: [['XP', 400]],
    75: [['SAVE', 400]],
    100: [['SELL_BONUS', 400], ['SAVE', 300]],
    drop: [['SELL_BONUS', 500], ['SAVE', 400]],
  },
  service: {
    1: [['SPEED', 300]],
    37: [['XP', 400]],
    75: [['EFFICIENCY', 400]],
    100: [['EFFICIENCY', 300], ['SAVE', 300]],
    drop: [['EFFICIENCY', 500], ['SAVE', 400]],
  },
};

const WORK_LINES = [
  {
    skill: 'FISHERY', slot: 'FEET', craft: 'SEWING', plan: 'process',
    desc: '鱼作行头:油布防水、鳞片护腿,蹲在案板前也不怕溅水。',
    desc_en: 'Fishmonger gear: oiled cloth and scale legguards for long hours at the cleaning table.',
    codes: [
      ['OILED_RAIN_BOOTS', '桐油雨靴', 'Oiled Rain Boots'],
      ['SCALE_LEGGUARDS', '鱼鳞护腿', 'Scale Legguards'],
      ['DIVING_BOOTS', '水靠长靴', 'Diving Boots'],
      ['MERFOLK_TREADS', '鲛绡踏浪靴', 'Merfolk Silk Treads'],
    ],
    drop: ['TIDAL_WADERS', '潮汐涉水靴', 'Tidal Waders'],
  },
  {
    skill: 'MILL', slot: 'WAIST', craft: 'CRAFT', plan: 'process',
    desc: '磨坊腰装:粗麻与皮带束住腰力,推动石磨时更稳。',
    desc_en: 'Mill gear: hemp and leather that brace the waist against the grindstone.',
    codes: [
      ['HEMP_WAIST_WRAP', '麻绳围腰', 'Hemp Waist Wrap'],
      ['BRAN_APRON', '麸皮围裙', 'Bran Apron'],
      ['MILLSTONE_BELT', '石磨腰带', 'Millstone Belt'],
      ['WINDWHEEL_SASH', '风轮束带', 'Windwheel Sash'],
    ],
    drop: ['THOUSAND_TURN_GIRDLE', '千转腰封', 'Thousand-Turn Girdle'],
  },
  {
    skill: 'SMITH', slot: 'SHOULDER', craft: 'SMITH', plan: 'process',
    desc: '精工肩装:厚垫扛得住锤柄回震,淬火时肩头也不塌。',
    desc_en: 'Smithing pauldrons: padding that absorbs the recoil of every hammer blow.',
    codes: [
      ['TANNER_PAULDRONS', '皮匠垫肩', 'Tanner Pauldrons'],
      ['IRONFILING_PAULDRONS', '铁屑护肩', 'Iron-filing Pauldrons'],
      ['QUENCH_PAULDRONS', '淬火肩甲', 'Quench Pauldrons'],
      ['HUNDRED_FORGE_PAULDRONS', '百炼肩铠', 'Hundred-Fold Pauldrons'],
    ],
    drop: ['FORGEHEARTH_MANTLE', '炉火重肩', 'Forgehearth Mantle'],
  },
  {
    skill: 'ALCHEMY', slot: 'HEAD', craft: 'ALCHEMY', plan: 'process',
    desc: '丹房头饰:药气熏久了也不昏,丹砂与云纹压住鬓角。',
    desc_en: 'Alchemy headwear: warded cloth that keeps the fumes off your brow.',
    codes: [
      ['HERB_CLOTH', '药巾', 'Herb Cloth'],
      ['CINNABAR_HEADSCARF', '丹砂头巾', 'Cinnabar Headscarf'],
      ['CLOUD_PATTERN_CROWN', '云纹道冠', 'Cloud-Pattern Crown'],
      ['NINE_TURN_LOTUS_CROWN', '九转莲冠', 'Nine-Turn Lotus Crown'],
    ],
    drop: ['PURPLE_GOLD_CROWN', '紫金丹冠', 'Purple Gold Crown'],
  },
  {
    skill: 'SALVAGE', slot: 'HANDS', craft: 'SMITH', plan: 'service',
    desc: '拆解手装:十指灵活、掌心耐磨,拆一件是一件。',
    desc_en: 'Salvage gloves: nimble fingers and hard-wearing palms for taking things apart.',
    codes: [
      ['ROUGH_CLOTH_GLOVES', '粗布手套', 'Rough Cloth Gloves'],
      ['COPPER_FINGER_GUARDS', '铜指护手', 'Copper Finger Guards'],
      ['DECONSTRUCT_GAUNTLETS', '解构手甲', 'Deconstruct Gauntlets'],
      ['MYRIAD_SALVAGE_GLOVES', '万象拆解手套', 'Myriad Salvage Gloves'],
    ],
    drop: ['PICKED_RELIC_GAUNTLETS', '拾遗手甲', 'Relic-Picker Gauntlets'],
  },
  {
    skill: 'CONVERT', slot: 'CHARM', craft: 'CRAFT', plan: 'convert',
    desc: '换物挂饰:筹码与玉牌挂在胸前,开口报价更有底气。',
    desc_en: 'Barter charms: chips and jade tokens that lend weight to every offer.',
    codes: [
      ['WOODEN_CHIPS', '木筹码', 'Wooden Chips'],
      ['COPPER_COIN_STRING', '铜钱串', 'Copper Coin String'],
      ['SWAP_JADE_TABLET', '换物玉牌', 'Barter Jade Tablet'],
      ['COSMOS_SWAP_PENDANT', '乾坤换物佩', 'Cosmos Barter Pendant'],
    ],
    drop: ['ALL_THINGS_FLOW_PENDANT', '万物流转佩', 'All-Things-Flow Pendant'],
  },
  {
    skill: 'TRADE', slot: 'RING', craft: 'CRAFT', plan: 'trade',
    desc: '议价指环:算珠与秤星刻在指上,价钱一摸便知。',
    desc_en: 'Haggling rings: abacus beads and scale stars that keep the price at your fingertips.',
    codes: [
      ['COPPER_BEAD_RING', '铜算珠戒', 'Copper Bead Ring'],
      ['SILVER_SCALE_RING', '银秤星戒', 'Silver Scale Ring'],
      ['GOLD_ABACUS_RING', '金算盘戒', 'Gold Abacus Ring'],
      ['TREASURE_RUYI_RING', '聚宝如意戒', 'Treasure Ruyi Ring'],
    ],
    drop: ['MIDAS_RING', '点金指环', 'Midas Ring'],
  },
  {
    skill: 'ENHANCE', slot: 'WRIST', craft: 'SMITH', plan: 'service',
    desc: '强化腕装:护腕束住手腕,锤下不抖、火里不缩。',
    desc_en: 'Enhancement wristwear: bracing bands that keep the hammer steady in the fire.',
    codes: [
      ['LEATHER_BRACER', '皮革护腕', 'Leather Bracer'],
      ['FLAME_PATTERN_BAND', '火纹腕带', 'Flame-Pattern Band'],
      ['QUENCH_BRACERS', '淬火护腕', 'Quench Bracers'],
      ['UNDYING_HEARTH_BRACERS', '不灭炉心腕', 'Undying Hearth Bracers'],
    ],
    drop: ['HEAVEN_CRAFT_ARMGUARD', '天工腕甲', 'Heaven-Craft Armguard'],
  },
];

/** 补薄:缝纫/采撷改 target 见 WORK_TARGET_RETUNE,这里只补新增 6 件 */
const THIN_LINES = [
  { skill: 'WOOD', slot: 'BODY', craft: 'SEWING', level: 37, kind: 'XP', code: 'WOODCUTTER_VEST', name: '樵夫坎肩', nameEn: 'Woodcutter Vest', desc: '肩头加了一层厚布,扛柴不磨皮。', descEn: 'Padded shoulders for hauling timber.' },
  { skill: 'WOOD', slot: 'BODY', craft: 'SEWING', level: 75, kind: 'YIELD', code: 'TRAIL_TUNIC', name: '山行束衣', nameEn: 'Trail Tunic', desc: '束袖收腰,钻林搬柴都不挂枝。', descEn: 'A close-cut tunic that slips through brush.' },
  { skill: 'COOKING', slot: 'HEAD', craft: 'SEWING', level: 37, kind: 'XP', code: 'KITCHEN_CLOTH', name: '灶房布巾', nameEn: 'Kitchen Cloth', desc: '吸汗的粗布头巾,烟火气里也清爽。', descEn: 'A sweat-wicking cloth for long hours at the hearth.' },
  { skill: 'COOKING', slot: 'HEAD', craft: 'SEWING', level: 75, kind: 'SAVE', code: 'CHEF_TOQUE', name: '厨长高帽', nameEn: 'Head Chef Toque', desc: '高帽压得住灶前热气,下料也更准。', descEn: 'A tall toque that keeps the steam out of your eyes.' },
  { skill: 'FARM', slot: 'RING', craft: 'SMITH', level: 37, kind: 'XP', code: 'GRAIN_RING', name: '谷穗戒指', nameEn: 'Grain Ring', desc: '指环上刻着一束谷穗,下田时戴着顺手。', descEn: 'A ring engraved with an ear of grain.' },
  { skill: 'FARM', slot: 'RING', craft: 'SMITH', level: 75, kind: 'YIELD', code: 'HARVEST_RING', name: '丰年指环', nameEn: 'Harvest Ring', desc: '丰年打的老银指环,握锄时格外踏实。', descEn: 'Old silver from a good harvest year.' },
];

/** 5.4 的 target 收窄:老件主效果从 ALL/类别改到本技能,副效果保留。
 *  加工/再加工不能用 YIELD(八维里数量只给采集),原 YIELD 主效果同步改 SAVE。 */
const WORK_TARGET_RETUNE = {
  STRAW_HAT: { target: 'FORAGE' },
  HERB_HAT: { target: 'FORAGE' },
  CLOTH_APRON: { target: 'COOKING' },
  EMBROIDERED_HOOD: { target: 'SEWING' },
  LOTUS_SILK_HOOD: { target: 'SEWING' },
  BROCADE_ROBE: { target: 'SEWING' },
  SILVER_BRACERS: { target: 'SEWING', kind: 'SAVE' },
  STAR_THREAD_GLOVES: { target: 'SEWING', kind: 'SAVE' },
  MERMAID_SILK_COAT: { target: 'SEWING' },
};

function workRow(slots, entry, pool) {
  const { skill, slot, craft, level, name, nameEn, desc, descEn, effects, code, drop } = entry;
  if (slots.some((row) => row.code === code)) return;
  const tier = maxTier(level);
  const salt = skill.length * 53 + level + slot.length + code.length;
  const trophy = pickTrophy(pool, level, salt);
  const rows = effects.map(([kind, bp]) => ({ kind, target: skill, bp }));
  // 炼丹不在这 6 条工坊线里,配方要自己带一件工坊部件(药囊布),否则「打造配方缺少工坊部件」
  const craftRecipe = drop ? null : recipe(craft, level, tier, pool, salt);
  if (craftRecipe && craft === 'ALCHEMY') {
    craftRecipe.materials.push({ item: 'LINEN_CLOTH', qty: 1 + Math.floor(tier / 2) });
  }
  slots.push({
    code,
    slot,
    skill,
    craft_skill: craft,
    require_level: level,
    source: drop ? 'DROP' : 'CRAFT',
    school: 'COMMON',
    line: skill,
    stats: armorStats(slot, 'COMMON', tier),
    effects: rows,
    name,
    name_en: nameEn,
    desc,
    desc_en: descEn,
    craft: craftRecipe,
    dismantle: [{ item: trophy || COMPONENT[craft] || 'WOOD_PLANK', qty: drop ? 3 : 1 }],
    steps: steps(craft, level, tier, pool, salt),
  });
}

/** 第四轮工作线落地:8 条新线 + 补薄 6 件;新线掉落件不进打造配方 */
function buildWorkLines(slots, pool) {
  for (const line of WORK_LINES) {
    const plan = WORK_EFFECT_PLANS[line.plan];
    line.codes.forEach(([code, name, nameEn], index) => {
      const level = [1, 37, 75, 100][index];
      workRow(slots, { ...line, code, name, nameEn, level, effects: plan[level], drop: false }, pool);
    });
    const [code, name, nameEn] = line.drop;
    workRow(slots, { ...line, code, name, nameEn, level: 100, effects: plan.drop, drop: true }, pool);
  }
  for (const thin of THIN_LINES) {
    workRow(slots, { ...thin, effects: [[thin.kind, 400]], drop: false }, pool);
  }
}

/** 五个新套装:三套按流派、两套按槽位(旧家族套下线) */
function buildSets() {
  const setStat = (stat, value) => [stat, value];
  return [
    {
      code: 'VANGUARD', name: '破军套', name_en: 'Vanguard Set', battle: true, match: 'SCHOOL', school: 'MELEE',
      steps: [
        { pieces: 3, effects: [], stats: Object.fromEntries([setStat('ATK_MELEE', 120), setStat('BLOCK', 300)]) },
        { pieces: 6, effects: [], stats: Object.fromEntries([setStat('ATK_MELEE', 260), setStat('TENACITY', 500), setStat('LIFESTEAL', 240)]) },
        { pieces: 9, effects: [], stats: Object.fromEntries([setStat('ATK_MELEE', 520), setStat('BLOCK', 900), setStat('CRIT_DMG', 1600)]) },
      ],
    },
    {
      code: 'MARKSMAN', name: '惊羽套', name_en: 'Marksman Set', battle: true, match: 'SCHOOL', school: 'RANGED',
      steps: [
        { pieces: 3, effects: [], stats: Object.fromEntries([setStat('ATK_RANGED', 120), setStat('ACCURACY', 350)]) },
        { pieces: 6, effects: [], stats: Object.fromEntries([setStat('ATK_RANGED', 260), setStat('CRIT', 500), setStat('ATK_SPEED', 350)]) },
        { pieces: 9, effects: [], stats: Object.fromEntries([setStat('ATK_RANGED', 520), setStat('CRIT_DMG', 1800), setStat('DODGE_RANGED', 700)]) },
      ],
    },
    {
      code: 'ARCANIST', name: '玄机套', name_en: 'Arcanist Set', battle: true, match: 'SCHOOL', school: 'MAGIC',
      steps: [
        { pieces: 3, effects: [], stats: Object.fromEntries([setStat('ATK_MAGIC', 120), setStat('MP', 160), setStat('CAST_SPEED', 300)]) },
        { pieces: 6, effects: [], stats: Object.fromEntries([setStat('ATK_MAGIC', 260), setStat('MP_REGEN', 12), setStat('RES_WATER', 700)]) },
        { pieces: 9, effects: [], stats: Object.fromEntries([setStat('ATK_MAGIC', 520), setStat('SKILL_DMG', 900), setStat('CDR', 800)]) },
      ],
    },
    {
      code: 'BASTION', name: '磐石套', name_en: 'Bastion Set', battle: true, match: 'SLOTS',
      slots: ['HEAD', 'BODY', 'SHOULDER', 'HANDS', 'FEET', 'WAIST', 'CLOAK'],
      steps: [
        { pieces: 3, effects: [], stats: Object.fromEntries([setStat('DEF', 90), setStat('HP', 900)]) },
        { pieces: 6, effects: [], stats: Object.fromEntries([setStat('DEF', 200), setStat('HP', 2200), setStat('TENACITY', 600), setStat('BLOCK', 500)]) },
      ],
    },
    {
      code: 'TREASURE', name: '琳琅套', name_en: 'Treasure Set', battle: true, match: 'SLOTS',
      slots: ['NECK', 'WRIST', 'RING_A', 'RING_B', 'CHARM'],
      steps: [
        { pieces: 3, effects: [], stats: Object.fromEntries([setStat('CRIT', 450), setStat('XP_BONUS', 400), setStat('RARE_BONUS', 350)]) },
        { pieces: 5, effects: [], stats: Object.fromEntries([setStat('CRIT_DMG', 1500), setStat('PIERCE', 500), setStat('COIN_BONUS', 600)]) },
      ],
    },
  ];
}

const COMBAT_AFFIXES = [
  'LIFESTEAL', 'CRIT', 'HIT', 'EVADE', 'PIERCE', 'REFLECT', 'CRIT_DMG', 'SKILL_DMG', 'BOSS_DMG',
  'ATK_SPEED', 'CAST_SPEED', 'CDR', 'MP_COST', 'DODGE_MELEE', 'DODGE_RANGED', 'DODGE_MAGIC',
  'BLOCK', 'TENACITY', 'CRIT_RESIST', 'HP_REGEN', 'MP_REGEN', 'HEAL_BONUS', 'ACCURACY',
  'RES_METAL', 'RES_WOOD', 'RES_WATER', 'RES_FIRE', 'RES_EARTH',
];

/**
 * 主入口:就地重定义旧蓝本并补齐 9 档全量。
 * @param {Array} slots equipment.json 的 slots(会被就地改写)
 * @param {Array} actions actions.json 的动作(取战利品做配方)
 * @param {Array} items   items.json 的物品(只用于存在性自检)
 * @returns 新的套装表
 */
export function rebuildGear(slots, actions, items) {
  const known = new Set((items || []).map((item) => item.code));
  const pool = trophyPool(actions);
  // 生成件(G_* 与工作线 46 件)全部由本脚本推导,先清掉旧输出,规则变化时才会真正重算
  // (否则 workRow 见到同 code 的老行会直接 return,配方修正不会生效)
  const genCodes = new Set(THIN_LINES.map((row) => row.code));
  for (const line of WORK_LINES) {
    for (const [code] of line.codes) genCodes.add(code);
    genCodes.add(line.drop[0]);
  }
  for (let i = slots.length - 1; i >= 0; i--) {
    if (String(slots[i].code).startsWith('G_') || genCodes.has(slots[i].code)) slots.splice(i, 1);
  }
  // 材料首次可得等级:旧配方里超出本档可得范围的条目要在重定义时剔掉
  const reach = new Map();
  for (const action of actions || []) {
    for (const row of [...(action.yields || []), ...(action.rares || [])]) {
      const level = action.level ?? 1;
      reach.set(row.item, Math.min(reach.get(row.item) ?? Infinity, level));
    }
  }
  const reachable = (mat, level) => known.has(mat.item) && (reach.get(mat.item) ?? Infinity) <= level;
  // 1) 旧蓝本重定义:清 power/set/POWER 效果,补 school/stats
  for (const gear of slots) {
    const isWeapon = gear.slot === 'WEAPON';
    const isTask = String(gear.slot).startsWith('TASK_');
    const isCarry = gear.slot === 'BOX' || gear.slot === 'SKIN';
    delete gear.power;
    gear.set = null;
    gear.effects = cleanEffects(gear.effects);
    // 工作装备补显式工作线:同一部位允许并存多条线,装备页据此分组。
    // 只有效果全部指向本技能(或 ALL)的老件才登记,带 PROCESS 这类类别目标的混装件留在槽位组。
    const retune = WORK_TARGET_RETUNE[gear.code];
    if (retune && gear.effects.length) {
      // 只收窄主效果,副效果(多为 ALL 的通用加成)保持不变
      gear.effects = gear.effects.map((effect, index) => (index === 0
        ? { ...effect, target: retune.target, ...(retune.kind ? { kind: retune.kind } : {}) }
        : effect));
    }
    if (!isWeapon && !isTask && !isCarry) {
      const pure = gear.effects.every((effect) => effect.target === gear.skill || effect.target === 'ALL');
      gear.line = gear.skill && pure ? gear.skill : null;
    }
    if (isTask || isCarry) continue;
    const tier = maxTier(gear.require_level);
    if (isWeapon) {
      gear.school = ['THRUST', 'BASH', 'SLASH'].includes(gear.attack_type) ? 'MELEE'
        : ['BOW', 'CROSSBOW', 'THROW'].includes(gear.attack_type) ? 'RANGED' : 'MAGIC';
      gear.stats = weaponStats(gear.attack_type, tier);
    } else {
      gear.school = 'COMMON';
      gear.stats = armorStats(gear.slot, 'COMMON', tier);
    }
    // 旧配方/分解/强化档里的材料必须存在且本档可得,否则内容加载/平衡检查会报错。
    // 打造按装备本档判定;强化第 i 阶按 T(i+2) 判定(后端 HomesteadProductionRules 同口径),
    // 稀有类材料从 37 级才可得,因此低阶强化档里不能继续沿用。
    if (gear.craft) {
      gear.craft.materials = (gear.craft.materials || []).filter((mat) => reachable(mat, gear.require_level));
      if (!gear.craft.materials.length) {
        gear.craft.materials = [{ item: COMPONENT[gear.craft_skill] || 'WOOD_PLANK', qty: 2 }];
      }
    }
    (gear.steps || []).forEach((row, index) => {
      if (!row) return;
      const hadMaterials = (row.materials || []).length > 0;
      const cap = LEVELS[Math.min(LEVELS.length - 1, index + 1)];
      row.materials = (row.materials || []).filter((mat) => reachable(mat, cap));
      if (hadMaterials && !row.materials.length) {
        row.materials = [{ item: BINDING[gear.craft_skill] || 'PINE_TWIG', qty: 2 }];
      }
    });
    gear.dismantle = (gear.dismantle || []).filter((mat) => reachable(mat, gear.require_level));
    if (!gear.dismantle.length) {
      gear.dismantle = [{ item: COMPONENT[gear.craft_skill] || 'WOOD_PLANK', qty: 1 }];
    }
  }
  // 2) 补齐 11 家族 × 9 档 × 4 条线
  for (const slot of ARMOR_SLOTS) {
    LEVELS.forEach((level, tier) => {
      commonArmor(slots, slot, tier, level, pool);
      for (const school of ['MELEE', 'RANGED', 'MAGIC']) {
        schoolArmor(slots, slot, school, tier, level, pool);
      }
    });
  }
  // 3) 补齐 11 种攻击方式 × 9 档
  for (const entry of WEAPONS) {
    LEVELS.forEach((level, tier) => weaponRow(slots, entry, tier, level, pool));
  }
  // 4) 第四轮 8 条工作线 + 补薄 6 件(必须在网格之后:G_ 均衡件已占位,新线是净增)
  buildWorkLines(slots, pool);
  // 5) 词缀池补全战斗属性(装备/词缀/面板同一套 id)
  return { sets: buildSets(), affixes: COMBAT_AFFIXES };
}

export { ARMOR_SLOTS, WEAPONS, SCHOOLS, SCALE as GEAR_SCALE, statValue as gearStatValue };
