// Values are basis points in attack-style order. Shapes describe how the creature moves
// and what covers its body. Its own vulnerabilities and deflections then specialize the table.
const attacks = [
  'THRUST', 'BASH', 'SLASH', 'METAL', 'WOOD', 'WATER', 'FIRE', 'EARTH', 'BOW', 'CROSSBOW', 'THROW', 'BLUNT',
];
const shapes = {
  QUICK: {
    dodge: [1350, 1600, 950, 720, 810, 620, 1050, 1450, 850, 1000, 1250, 1900],
    resist: [260, 140, 350, 190, 510, 390, 220, 640, 370, 170, 510, 350],
  },
  WING: {
    dodge: [1450, 1750, 1300, 900, 600, 850, 1150, 1500, 450, 750, 520, 1950],
    resist: [310, 560, 170, 600, 750, 250, 120, 1100, 320, 410, 250, 580],
  },
  PLATE: {
    dodge: [240, 320, 550, 690, 760, 450, 610, 270, 390, 180, 720, 280],
    resist: [350, 470, 1500, 910, 490, 680, 1150, 850, 1400, 590, 1520, -1800],
  },
  HIDE: {
    dodge: [550, 630, 710, 590, 800, 880, 910, 750, 690, 820, 930, 620],
    resist: [550, 620, 800, 470, 390, 520, 710, 630, 910, 330, 860, 720],
  },
  SCALES: {
    dodge: [880, 940, 1100, 820, 550, 720, 950, 660, 690, 760, 1060, 440],
    resist: [640, 510, 1200, 870, 470, 1150, 1300, 780, 1100, 410, 1280, -1100],
  },
  SPIRIT: {
    dodge: [1100, 1350, 1250, 480, 590, 680, 770, 890, 950, 1120, 1290, 1000],
    resist: [860, 690, 1050, 150, 460, 650, 310, 410, 1200, 1180, 1060, 5450],
  },
  FIBER: {
    dodge: [630, 900, 740, 520, 440, 680, 790, 870, 620, 650, 940, 700],
    resist: [950, 1100, 230, 340, 1280, 890, 120, 490, 760, 610, 930, 930],
  },
};

const members = {
  QUICK: 'HUNT_RABBIT TRACK_DEER FIGHT_WOLF CHASE_LEOPARD GUARD_GRANARY',
  WING: 'SHOOT_PHEASANT PIERCE_CLOUD NIGHT_PATROL CALM_NIGHT_CRY ETERNAL_LAMP ETERNAL_LIGHT WARD_BOSS_7',
  PLATE: 'HUNT_BEAR FIGHT_MOUNTAIN_SPIRIT GUARD_VILLAGE_GATE FIGHT_YAKSHA WARD_RITE SEAL_NINE_NETHER WARD_BOSS_4 EXORCISE_BOSS_7',
  HIDE: 'AMBUSH_TIGER BEAST_KING HUNT_BOSS_1 HUNT_BOSS_4',
  SCALES: 'BIND_JIAO SLAY_DRAGON HUNT_BOSS_7',
  SPIRIT: 'HUNT_RITE WARD_HOUSE TEN_THOUSAND_LIGHTS CLEAN_HOUSE CAPTURE_DEMON CALM_SOUL FERRY_GHOST SLAY_PHANTOM SEAL_DEMON PURGE_EVIL TAIYI_CLEANSE LUOTIAN_RITE WARD_BOSS_1 EXORCISE_BOSS_4',
  FIBER: 'GUARD_ANCESTRAL_HALL DRIVE_FRIGHT BREAK_CURSE EXORCISE_BOSS_1',
};

export function assignMonsterDefenses(actions) {
  const shapeFor = new Map(Object.entries(members).flatMap(([shape, codes]) =>
    codes.split(' ').map(code => [code, shapes[shape]])));
  const bestiary = new Map();
  for (const action of actions.filter(a => a.battle && shapeFor.has(a.code))) {
    const monster = action.battle;
    const shape = shapeFor.get(action.code);
    const defenses = {};
    for (const [index, type] of attacks.entries()) {
      const group = index < 3 || type === 'BLUNT' ? 'MELEE' : index < 8 ? 'MAGIC' : 'RANGED';
      const weak = monster.weak.indexOf(type), tough = monster.tough.indexOf(type);
      let dodge = shape.dodge[index] + (group === monster.dodge ? 1100 : 0);
      if (weak === 0) dodge -= 150;
      if (tough === 0) dodge += 300;
      const base = shape.resist[index];
      const resist = weak >= 0 ? -(weak === 0 ? 3100 : 2400) - base % 700
        : tough >= 0 ? (tough === 0 ? 5800 : 5100) + base % 700 : base;
      defenses[type] = { dodge_bp: dodge, resist_bp: resist };
    }
    bestiary.set(monster.name_en, defenses);
  }
  if (bestiary.size !== 45) throw Error('The defense catalog must cover all 45 monsters.');
  for (const action of actions.filter(a => a.battle)) {
    action.battle.defenses = bestiary.get(action.battle.name_en);
    if (!action.battle.defenses) throw Error('Missing monster defenses for ' + action.code);
  }
}
