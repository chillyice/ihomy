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
  // 生成件(G_*)全部由本脚本推导,先清掉旧输出,规则变化时才会真正重算
  for (let i = slots.length - 1; i >= 0; i--) {
    if (String(slots[i].code).startsWith('G_')) slots.splice(i, 1);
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
    // 旧配方/分解/强化档里的材料必须存在且本档可得,否则内容加载/平衡检查会报错
    for (const row of [gear.craft, ...(gear.steps || [])]) {
      if (!row) continue;
      row.materials = (row.materials || []).filter((mat) => reachable(mat, gear.require_level));
      if (row === gear.craft && !row.materials.length) {
        row.materials = [{ item: COMPONENT[gear.craft_skill] || 'WOOD_PLANK', qty: 2 }];
      }
    }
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
  // 4) 词缀池补全战斗属性(装备/词缀/面板同一套 id)
  return { sets: buildSets(), affixes: COMBAT_AFFIXES };
}

export { ARMOR_SLOTS, WEAPONS, SCHOOLS, SCALE as GEAR_SCALE, statValue as gearStatValue };
