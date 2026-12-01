// Work code, monster, English name, two vulnerabilities, two resistances, preferred dodge and attack.
const opponents = [
  ['HUNT_RABBIT','草窠野兔','Meadow hare','BOW THROW','BASH EARTH','MELEE','BASH'],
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

const weapons = [
  ['THRUST','短矛','Spear','SMITH','DEER_ANTLER'],
  ['BASH','圆盾','Round shield','CRAFT','TIGER_BONE'],
  ['SLASH','长刀','Sabre','SMITH','WOLF_FANG'],
  ['METAL','鸣金铃','Metal chime','SMITH','BRONZE_BELL'],
  ['WOOD','青枝杖','Greenwood staff','CRAFT','PEACH_NAIL'],
  ['WATER','潮纹珠','Tide pearl','ALCHEMY','YIN_JADE'],
  ['FIRE','引火符','Ember talisman','ALCHEMY','SOUL_FIRE'],
  ['EARTH','镇土印','Earth seal','CRAFT','DEMON_CRYSTAL'],
  ['BOW','竹背弓','Bamboo bow','CRAFT','PHEASANT_FEATHER'],
  ['CROSSBOW','机弩','Crossbow','CRAFT','WATCH_TALISMAN'],
  ['THROW','飞环','Throwing ring','SMITH','LEOPARD_HIDE'],
]

export function populateCombat(actions, slots) {
  for (const [code, name, nameEn, weak, tough, dodge, move] of opponents) {
    const { battle } = actions.find(action => action.code === code)
    Object.assign(battle, { name, name_en: nameEn, weak: weak.split(' '), tough: tough.split(' '), dodge, move })
  }
  const bands = [
    {level: 1, code: 'APPRENTICE_', title: '', en: '', power: 3, coins: 40},
    {level: 37, code: 'HONED_', title: '精制', en: 'Fine ', power: 40, coins: 12000},
    {level: 75, code: 'MASTER_', title: '上品', en: 'Masterwork ', power: 65, coins: 54000},
    {level: 100, code: 'HEIRLOOM_', title: '传世', en: 'Heirloom ', power: 90, coins: 160000},
  ]
  const combatPower = { 37: 250, 75: 400, 100: 600 }
  const starter = slots.find(row => row.code === 'STONE_KNIFE')
  const steel = slots.find(row => row.code === 'STEEL_SWORD')
  const generated = new Set(bands.flatMap(band => weapons.map(([type]) => band.code + type)))
  for (let i = slots.length - 1; i >= 0; i--) {
    if (generated.has(slots[i].code)) slots.splice(i, 1)
  }
  for (const row of slots.filter(row => row.slot === 'WEAPON')) row.attack_type = 'SLASH'
  for (const [type, name, nameEn, skill, trophy] of weapons) {
    const raw = {SMITH:'PEBBLE', CRAFT:'PINE_TWIG', ALCHEMY:'WILD_BERRY'}[skill]
    const binding = {SMITH:'PINE_TWIG', CRAFT:'FLAX', ALCHEMY:'TALISMAN_ASH'}[skill]
    const midTrophy = {SMITH:'WOLF_FANG', CRAFT:'PHEASANT_FEATHER', ALCHEMY:'YIN_JADE'}[skill]
    const finalTrophy = {SMITH:'DRAGON_SCALE', CRAFT:'JIAO_SINEW', ALCHEMY:'NINE_NETHER_PEARL'}[skill]
    const recipes = {
      1: [[raw,4],[binding,1]],
      37: [[midTrophy,8],['WOOD_PLANK',12],['TIMBER_TRUSS',4]],
      75: [[trophy,18],['TIMBER_TRUSS',7],['IRON_BRACKET',7],['AGATE',1]],
      100: [[finalTrophy,48],['TIMBER_TRUSS',16],['IRON_BRACKET',16],['AGATE',2],['STAR_DUST',1]],
    }
    for (const band of bands) {
      if (band.level === 1 && type === 'SLASH') continue
      const code = band.code + type
      const materials = recipes[band.level].map(([item,qty]) => ({item,qty}))
      const gear = {
        ...(band.level === 1 ? starter : steel), code, skill, craft_skill: skill, attack_type: type,
        name: band.title + name, name_en: band.en + nameEn,
        require_level: band.level, power: band.power,
        effects: band.level === 1 ? starter.effects : [{ kind: 'POWER', target: 'COMBAT', bp: combatPower[band.level] }],
        craft: {coins: band.coins, materials},
        dismantle: [{item: materials[0].item, qty: band.level === 1 ? 1 : 2}],
      }
      slots.push(gear)
    }
  }
}
