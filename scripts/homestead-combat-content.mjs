// Work code, monster, English name, two vulnerabilities, two resistances, preferred dodge and attack.
const opponents = [
  ['HUNT_RABBIT','草窠野兔','Meadow hare','BOW THROW','BASH EARTH','MELEE','THROW'],
  ['SHOOT_PHEASANT','锦尾山雉','Brocade pheasant','CROSSBOW METAL','THRUST WOOD','MELEE','THRUST'],
  ['TRACK_DEER','青角鹿','Green-antler deer','WOOD THRUST','THROW WATER','RANGED','THRUST'],
  ['FIGHT_WOLF','灰鬃狼','Grey-maned wolf','BASH FIRE','BOW SLASH','RANGED','SLASH'],
  ['HUNT_BEAR','岩背熊','Cragback bear','THRUST EARTH','SLASH THROW','MAGIC','BASH'],
  ['AMBUSH_TIGER','赤纹虎','Redstripe tiger','WATER CROSSBOW','FIRE BOW','MELEE','SLASH'],
  ['PIERCE_CLOUD','穿云翼蛟','Cloudwing drake','BOW METAL','EARTH BASH','MAGIC','BOW'],
  ['CHASE_LEOPARD','影斑豹','Shadow leopard','THROW WOOD','THRUST CROSSBOW','RANGED','THRUST'],
  ['BIND_JIAO','碧潭蛟','Deep-pool drake','EARTH SLASH','WATER CROSSBOW','MAGIC','WATER'],
  ['SLAY_DRAGON','铁鳞龙','Ironscale dragon','BASH FIRE','METAL SLASH','MELEE','FIRE'],
  ['BEAST_KING','霜鬃兽王','Frostmane king','FIRE THRUST','WATER BOW','RANGED','EARTH'],
  ['HUNT_RITE','山泽兽灵','Wildland guardian','METAL CROSSBOW','WOOD THROW','MAGIC','WOOD'],
  ['NIGHT_PATROL','檐影蝠','Eaves bat','THROW FIRE','BASH THRUST','MELEE','THRUST'],
  ['GUARD_GRANARY','窃粟鼠王','Granary rat king','EARTH SLASH','METAL CROSSBOW','RANGED','SLASH'],
  ['FIGHT_MOUNTAIN_SPIRIT','石皮山魈','Stonehide mandrill','BASH WOOD','THRUST BOW','MAGIC','THROW'],
  ['CALM_NIGHT_CRY','夜啼鸮','Wailing owl','BOW METAL','EARTH SLASH','MELEE','BOW'],
  ['GUARD_VILLAGE_GATE','铜面獒','Bronze-mask hound','FIRE THRUST','METAL THROW','RANGED','BASH'],
  ['GUARD_ANCESTRAL_HALL','梁上木魅','Rafter dryad','SLASH METAL','WOOD BASH','MAGIC','WOOD'],
  ['ETERNAL_LAMP','吞灯蛾','Lamp-eater moth','WATER THROW','FIRE THRUST','MELEE','FIRE'],
  ['FIGHT_YAKSHA','锈甲夜叉','Rust-armoured yaksha','BASH CROSSBOW','SLASH EARTH','RANGED','THRUST'],
  ['WARD_HOUSE','井底寒魄','Cold well wraith','EARTH BOW','WATER THRUST','MAGIC','WATER'],
  ['ETERNAL_LIGHT','噬火鸦','Flame-eater crow','WATER CROSSBOW','FIRE BASH','MELEE','THROW'],
  ['WARD_RITE','巡城石兽','Stone sentinel','WOOD BASH','EARTH METAL','RANGED','EARTH'],
  ['TEN_THOUSAND_LIGHTS','长夜魇','Long-night mare','FIRE SLASH','WOOD THROW','MAGIC','METAL'],
  ['CLEAN_HOUSE','灶灰灵','Hearth ash sprite','WATER BASH','FIRE BOW','RANGED','FIRE'],
  ['DRIVE_FRIGHT','纸面惊鬼','Paper-mask ghost','SLASH FIRE','EARTH THROW','MAGIC','THROW'],
  ['BREAK_CURSE','缚咒藤','Curse vine','METAL SLASH','WOOD THRUST','RANGED','WOOD'],
  ['CAPTURE_DEMON','雾灯妖','Mist lantern','THROW EARTH','WATER BASH','MELEE','WATER'],
  ['CALM_SOUL','断弦魂','Broken-string spirit','WOOD CROSSBOW','METAL THRUST','MAGIC','BOW'],
  ['FERRY_GHOST','渡口水鬼','Ferry revenant','EARTH BOW','WATER SLASH','RANGED','WATER'],
  ['SEAL_NINE_NETHER','冥门骨使','Bone gatekeeper','BASH METAL','CROSSBOW FIRE','MAGIC','CROSSBOW'],
  ['SLAY_PHANTOM','镜中魅','Mirror shade','BASH THROW','METAL BOW','MELEE','METAL'],
  ['SEAL_DEMON','赤锁魔','Crimson-chain demon','WATER THRUST','FIRE SLASH','MAGIC','SLASH'],
  ['PURGE_EVIL','黑莲煞','Black lotus fiend','FIRE CROSSBOW','WOOD EARTH','RANGED','WOOD'],
  ['TAIYI_CLEANSE','五色瘴灵','Five-colour miasma','BOW WOOD','EARTH BASH','MELEE','EARTH'],
  ['LUOTIAN_RITE','九幽玄魄','Nether sovereign','THRUST METAL','WATER THROW','MAGIC','THRUST'],
]

// 依游戏地图顺序列出四只普通对手和压轴首领。等级只管材料与经验，同档地图不共用战力。
export const mapPowers = {
  HUNT_1: { HUNT_RABBIT: 4, SHOOT_PHEASANT: 32, TRACK_DEER: 62, FIGHT_WOLF: 90, HUNT_BOSS_1: 122 },
  WARD_1: { NIGHT_PATROL: 32, GUARD_GRANARY: 66, FIGHT_MOUNTAIN_SPIRIT: 100, CALM_NIGHT_CRY: 134, WARD_BOSS_1: 172 },
  EXORCISE_1: { CLEAN_HOUSE: 78, DRIVE_FRIGHT: 116, BREAK_CURSE: 156, CAPTURE_DEMON: 196, EXORCISE_BOSS_1: 240 },
  HUNT_4: { HUNT_BEAR: 148, AMBUSH_TIGER: 196, PIERCE_CLOUD: 244, CHASE_LEOPARD: 292, HUNT_BOSS_4: 344 },
  WARD_4: { GUARD_VILLAGE_GATE: 232, GUARD_ANCESTRAL_HALL: 288, ETERNAL_LAMP: 344, FIGHT_YAKSHA: 400, WARD_BOSS_4: 460 },
  EXORCISE_4: { CALM_SOUL: 330, FERRY_GHOST: 394, SEAL_NINE_NETHER: 458, SLAY_PHANTOM: 522, EXORCISE_BOSS_4: 592 },
  HUNT_7: { BIND_JIAO: 444, SLAY_DRAGON: 516, BEAST_KING: 588, HUNT_RITE: 660, HUNT_BOSS_7: 740 },
  WARD_7: { WARD_HOUSE: 572, ETERNAL_LIGHT: 652, WARD_RITE: 732, TEN_THOUSAND_LIGHTS: 812, WARD_BOSS_7: 900 },
  EXORCISE_7: { SEAL_DEMON: 714, PURGE_EVIL: 802, TAIYI_CLEANSE: 890, LUOTIAN_RITE: 978, EXORCISE_BOSS_7: 1076 },
}

const powers = new Map(Object.values(mapPowers).flatMap(row => Object.entries(row)))

export function monsterPower(code) {
  const value = powers.get(code)
  if (!value) throw new Error('Missing battle power for ' + code)
  return value
}

export function populateCombat(actions) {
  for (const [code, name, nameEn, weak, tough, dodge, move] of opponents) {
    const { battle } = actions.find(action => action.code === code)
    Object.assign(battle, { name, name_en: nameEn, weak: weak.split(' '), tough: tough.split(' '), dodge, move })
  }
}
