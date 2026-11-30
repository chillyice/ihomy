// The two regular work slots are authored as harvesting pairs and workshop chains.
// Existing codes in these tables refer to established items, including those held by older saves.
const levels = [1, 13, 25, 37, 50, 62, 75, 88, 100];
const harvests = {
  WOOD: [
    "PINE_TWIG SMALL_TIMBER",
    "DRY_WOOD WILLOW",
    "PINE_LOG BAMBOO",
    "CAMPHOR_WOOD RATTAN",
    "REDWOOD ELM",
    "SUNKEN_WOOD FIR",
    "AGARWOOD BOXWOOD",
    "BLACK_EBONY LACQUER_WOOD",
    "IRON_BIRCH ROSEWOOD",
  ],
  FORAGE: [
    "WILD_BERRY FLAX",
    "MINT COTTON",
    "MUSHROOM SILK_LEAF",
    "WILD_HONEY RAMIE",
    "GINSENG DRAGON_GRASS",
    "DENDROBIUM KUDZU",
    "LINGZHI WILD_COCOON",
    "SNOW_LOTUS KAPOK",
    "CLOUDBERRY LOTUS_FIBER",
  ],
  FISHING: [
    "STREAM_FISH POND_SNAIL",
    "RIVER_SHRIMP RIVER_CLAM",
    "ROCK_FISH CRAYFISH",
    "SILVER_FISH RIVER_CRAB",
    "STURGEON LAKE_PRAWN",
    "KOI WHITEBAIT",
    "EEL MUSSEL",
    "SHARK SQUID",
    "DRAGON_FISH CORAL_CRAB",
  ],
  STONE: [
    "IRON_ORE PEBBLE",
    "WHETSTONE COAL",
    "INKSTONE BLUESTONE",
    "JADE_ORE CLAY",
    "QUARTZ COPPER_ORE",
    "INK_JADE TIN_ORE",
    "METEOR_IRON EMERY",
    "STAR_CORE_STONE MICA",
    "TUNGSTEN_ORE CRYSTAL_SAND",
  ],
  RANCH: [
    "MILK EGG",
    "CREAM WOOL",
    "EWE_MILK GOOSE_EGG",
    "BUFFALO_MILK DUCK_EGG",
    "YAK_MILK CASHMERE",
    "CAMEL_MILK CAMEL_WOOL",
    "DEER_MILK MUSK",
    "MARE_MILK FERRET_DOWN",
    "QILIN_MILK QILIN_HORN",
  ],
  FARM: [
    "BEAN SCALLION",
    "WHEAT HOPS",
    "MILLET GINGER",
    "BARLEY PLUM",
    "BUCKWHEAT PERILLA",
    "RICE RED_BEAN",
    "SESAME LOTUS_SEED",
    "BLACK_SESAME RED_DATE",
    "COLD_RICE IMMORTAL_PEACH",
  ],
};
const newRaws = {
  WILLOW: "柳条",
  BAMBOO: "青竹",
  RATTAN: "藤条",
  ELM: "榆木",
  FIR: "杉木",
  BOXWOOD: "黄杨木",
  LACQUER_WOOD: "漆木",
  ROSEWOOD: "花梨木",
  RAMIE: "苎麻",
  KUDZU: "葛藤",
  WILD_COCOON: "山蚕茧",
  KAPOK: "木棉絮",
  LOTUS_FIBER: "藕丝",
  POND_SNAIL: "田螺",
  RIVER_CLAM: "河蚬",
  CRAYFISH: "溪螯虾",
  RIVER_CRAB: "河蟹",
  LAKE_PRAWN: "湖虾",
  WHITEBAIT: "冰鱼",
  MUSSEL: "贻贝",
  SQUID: "乌贼",
  CORAL_CRAB: "珊瑚蟹",
  CLAY: "陶土",
  COPPER_ORE: "铜矿",
  TIN_ORE: "锡矿",
  EMERY: "金刚砂",
  MICA: "云母",
  CRYSTAL_SAND: "水晶砂",
  GOOSE_EGG: "鹅蛋",
  BUFFALO_MILK: "水牛乳",
  YAK_MILK: "牦牛乳",
  CAMEL_MILK: "驼乳",
  DEER_MILK: "鹿乳",
  MARE_MILK: "马乳",
  QILIN_MILK: "麟乳",
  SCALLION: "香葱",
  HOPS: "酒花",
  GINGER: "生姜",
  PLUM: "青梅",
  PERILLA: "紫苏",
  RED_BEAN: "赤豆",
  LOTUS_SEED: "莲子",
  RED_DATE: "红枣",
  COLD_RICE: "寒地稻",
};
const woods = [
  "WOOD_PLANK",
  "WILLOW_STRIP",
  "BAMBOO_ROD",
  "CAMPHOR_BEAM",
  "REDWOOD_VENEER",
  "FIR_PANEL",
  "BOXWOOD_DOWEL",
  "LACQUER_BOARD",
  "ROSEWOOD_BLOCK",
];
const woodNames = [
  "木板",
  "柳木条",
  "竹杆",
  "樟木方",
  "红杉薄片",
  "杉木拼板",
  "黄杨木榫",
  "漆木板",
  "花梨木坯",
];
const woodFinish = [
  "WOODEN_BUCKET",
  "WOODEN_STOOL",
  "STONE_MILL",
  "TIMBER_TRUSS",
  "REDWOOD_CABINET",
  "CARVED_SHELF",
  "SANDALWOOD_SCREEN",
  "MECHANISM_BOX",
  "LU_BAN_LOCK",
];
const cloth = [
  "LINEN_CLOTH",
  "COTTON_CLOTH",
  "SILK_BOLT",
  "RAMIE_CLOTH",
  "BROCADE",
  "SHU_BROCADE",
  "MERMAID_SILK",
  "DRAGON_SATIN",
  "LOTUS_SILK",
];
const clothNames = [
  "亚麻布",
  "棉布",
  "绢帛",
  "夏布",
  "锦缎",
  "蜀锦",
  "鲛绡",
  "龙纹缎",
  "藕丝绸",
];
const sewingFinish = [
  "FIELD_WRAP",
  "WOOL_SASH",
  "SILK_POUCH",
  "PADDED_COAT",
  "HUNTER_HOOD",
  "TALISMAN_PAPER",
  "TRAVEL_CAPE",
  "SADDLE_BAG",
  "SILKWORM_ROBE",
];
const sewNames = [
  "护腕绑带",
  "束腰带",
  "绢香囊",
  "棉袄",
  "猎人兜帽",
  "符纸",
  "行旅披肩",
  "驮袋",
  "蚕衣",
];
const metal = [
  "ROUGH_GRIND",
  "IRON_SAND",
  "QUENCH_OIL",
  "BLADE_PASTE",
  "STAR_STEEL",
  "DARK_IRON",
  "COLD_IRON",
  "METEOR_CORE",
  "HEAVEN_STONE",
];
const metalFinish = [
  "IRON_INGOT",
  "STEEL_INGOT",
  "LATCH",
  "IRON_BRACKET",
  "WOOD_GOUGE",
  "QUENCH_STONE",
  "COLD_CHISEL",
  "LAMP_STAND",
  "STAR_BEARING",
];
const metalNames = [
  "铁锭",
  "钢锭",
  "门闩",
  "铁连接件",
  "凿刃",
  "淬石",
  "寒铁錾",
  "灯座",
  "星钢轴承",
];
const milkBase = [
  "FRESH_CHEESE",
  "BUTTER",
  "EWE_CURD",
  "BUFFALO_CURD",
  "CASHMERE_CHEESE",
  "GHEE",
  "DEER_CURD",
  "MILK_SKIN",
  "JADE_MILK",
];
const milkNames = [
  "鲜酪",
  "黄油",
  "羊乳凝块",
  "水牛乳凝块",
  "雪酪",
  "酥油",
  "鹿乳酪",
  "奶皮",
  "玉乳",
];
const milkFinish = [
  "EGG_CUSTARD",
  "BUTTER_TEA",
  "AGED_CHEESE",
  "CREAM_CAKE",
  "YAK_YOGURT",
  "GHEE_CANDY",
  "MILK_TEA",
  "MARE_CHEESE",
  "JADE_PUDDING",
];
const milkFoods = [
  "乳蒸蛋",
  "酥油茶",
  "陈酪",
  "奶油蛋糕",
  "牦牛酸酪",
  "酥糖",
  "奶茶",
  "马乳奶糕",
  "玉乳冻",
];
const cooked = [
  "SCALLION_CAKE",
  "CLAM_SOUP",
  "GINGER_FISH",
  "PLUM_STEW",
  "PERILLA_PRAWNS",
  "RED_BEAN_RATION",
  "LOTUS_PORRIDGE",
  "DATE_STEW",
  "PEACH_DESSERT",
];
const dishes = [
  "葱香豆饼",
  "河蚬汤",
  "姜汁鱼羹",
  "青梅焖蟹",
  "紫苏湖虾",
  "赤豆干粮",
  "莲子粥",
  "红枣炖盅",
  "仙桃酥",
];
const brewed = [
  "BERRY_MASH",
  "HOP_ALE",
  "GINGER_ALE",
  "PLUM_WINE",
  "HERB_ALE",
  "BRAVE_WINE",
  "LOTUS_WINE",
  "DATE_LIQUEUR",
  "PEACH_SPIRIT",
];
const drinks = [
  "果浆",
  "酒花麦酒",
  "姜酿",
  "青梅酿",
  "紫苏酿",
  "壮行酒",
  "莲子醴",
  "枣露",
  "仙桃醴",
];
const herbal = [
  "HERB_OIL",
  "MINT_PASTE",
  "MUSHROOM_EXTRACT",
  "HONEY_BALM",
  "GINSENG_EXTRACT",
  "POTION",
  "LINGZHI_EXTRACT",
  "LOTUS_BALM",
  "CLOUDBERRY_OIL",
];
const herbs = [
  "百草油",
  "薄荷膏",
  "菌菇浸膏",
  "野蜜膏",
  "参露",
  "药剂",
  "灵芝露",
  "雪莲膏",
  "云莓精油",
];
const kinds = {
  WOOD: "gather",
  FORAGE: "gather",
  FISHING: "gather",
  STONE: "gather",
  RANCH: "gather",
  FARM: "gather",
  CRAFT: "process",
  SEWING: "process",
  DAIRY: "process",
  COOKING: "process",
  BREWING: "process",
  ALCHEMY: "refine",
  SMITH: "refine",
  HUNT: "combat",
  WARD: "combat",
  EXORCISE: "combat",
};
const amt = (item, qty = 1) => ({ item, qty });
const english = (code) => code.toLowerCase().replaceAll("_", " ");
const bosses = {
  HUNT: [
    ["刺藤豪猪", "Briar boar", "BASH WATER", "THRUST BOW", "RANGED", "THRUST"],
    ["雷纹猞猁", "Storm lynx", "THROW METAL", "SLASH WOOD", "MELEE", "SLASH"],
    [
      "玄甲犀",
      "Obsidian rhino",
      "EARTH CROSSBOW",
      "BASH FIRE",
      "MAGIC",
      "BASH",
    ],
  ],
  WARD: [
    ["纸灯狐", "Lantern fox", "FIRE SLASH", "EARTH THROW", "MELEE", "WOOD"],
    [
      "铁面巡灵",
      "Ironmask warden",
      "BASH WOOD",
      "THRUST METAL",
      "MAGIC",
      "THROW",
    ],
    [
      "金铃夜鸦",
      "Golden-bell crow",
      "BOW WATER",
      "FIRE BASH",
      "RANGED",
      "METAL",
    ],
  ],
  EXORCISE: [
    ["缠丝傀", "Silken puppet", "SLASH FIRE", "THROW EARTH", "MAGIC", "WOOD"],
    [
      "赤砂蜃",
      "Red-sand mirage",
      "WATER THRUST",
      "CROSSBOW FIRE",
      "RANGED",
      "EARTH",
    ],
    [
      "照骨妖镜",
      "Boneglass mirror",
      "BASH CROSSBOW",
      "METAL THRUST",
      "MELEE",
      "FIRE",
    ],
  ],
};

export function buildWorkGrid(items, actions, buildings, bands) {
  // Only regular rows can supply a default name and code for a reconstructed recipe.
  const originals = new Map(
    actions
      .filter((a) => !a.require_building && a.level <= 100 && a.level !== 70)
      .map((a) => [a.skill + ":" + a.yields[0].item, a]),
  );
  const byItem = new Map(items.map((i) => [i.code, i]));
  const out = actions.filter(
    (a) =>
      a.skill === "SALVAGE" ||
      ["FISHERY", "MILL"].includes(a.skill) ||
      a.level > 100,
  );
  const rareOf = new Map(
    actions.filter((a) => a.level === 1).map((a) => [a.skill, a.rares]),
  );
  function ensure(code, name, i, category = "MATERIAL", target) {
    if (byItem.has(code)) return;
    const item = {
      code,
      name,
      name_en: english(code),
      category,
      sell_price: Math.max(2, 2 * (i + 1) ** 2),
    };
    if (target)
      Object.assign(item, {
        carry: category === "FOOD" || category === "DRINK",
        buff: { kind: "SPEED", target, bp: 300 + 60 * i, minutes: 20 },
      });
    items.push(item);
    byItem.set(code, item);
  }
  function work(skill, i, output, inputs = [], override = {}) {
    const existing = originals.get(skill + ":" + output);
    const [seconds, xp] = bands[i][kinds[skill]];
    const name = byItem.get(output).name;
    const action = {
      ...existing,
      code: existing?.code ?? "MAKE_" + output,
      skill,
      name: existing?.name ?? "制" + name,
      name_en: existing?.name_en ?? "Prepare " + english(output),
      level: levels[i],
      seconds,
      xp,
      inputs: inputs.map((item) => amt(item)),
      yields: [amt(output)],
      rares: existing?.rares ?? rareOf.get(skill),
      ...override,
    };
    out.push(action);
    return action;
  }
  for (const [skill, tiers] of Object.entries(harvests)) {
    for (const [i, pair] of tiers.entries()) {
      for (const code of pair.split(" ")) {
        ensure(code, newRaws[code], i);
        const existing = originals.get(skill + ":" + code);
        work(
          skill,
          i,
          code,
          [],
          existing
            ? {}
            : {
                code: "GATHER_" + code,
                name: "采集" + newRaws[code],
                name_en: "Gather " + english(code),
              },
        );
      }
    }
  }
  function manufactured(skill, i, code, name, inputs, category, target) {
    ensure(code, name, i, category, target);
    return work(skill, i, code, inputs);
  }
  function bonusYield(a, code, qty = 1) {
    a.yields.push(amt(code, qty));
  }
  const monsterMaterials = Object.fromEntries(
    Object.keys(bosses).map((skill) => [
      skill,
      levels.map(
        (level) =>
          actions.find((a) => a.skill === skill && a.level === level).yields[0]
            .item,
      ),
    ]),
  );
  for (let i = 0; i < 9; i++) {
    const raws = Object.fromEntries(
      Object.entries(harvests).map(([key, pairs]) => [
        key,
        pairs[i].split(" "),
      ]),
    );
    const baseWood = manufactured(
      "CRAFT",
      i,
      woods[i],
      woodNames[i],
      i === 0 ? ["SMALL_TIMBER"] : raws.WOOD,
    );
    const furniture = work("CRAFT", i, woodFinish[i], [woods[i]]);
    if (i === 0) bonusYield(furniture, "WOODEN_BASIN"); // original cooper's basin and bucket remain obtainable
    if (i === 2) furniture.inputs.push(amt("ROUGH_GRIND"), amt("BLUESTONE"));
    if (i === 3) bonusYield(furniture, "WOODEN_BOX");
    if (i === 5) bonusYield(baseWood, "ARROW", 8);

    const fabricInput = [
      "FLAX",
      "COTTON",
      "SILK_LEAF",
      "RAMIE",
      "DRAGON_GRASS",
      "KUDZU",
      "WILD_COCOON",
      "KAPOK",
      "LOTUS_FIBER",
    ][i];
    manufactured("SEWING", i, cloth[i], clothNames[i], [fabricInput]);
    const sewn = manufactured(
      "SEWING",
      i,
      sewingFinish[i],
      sewNames[i],
      [cloth[i], monsterMaterials.HUNT[i]],
      "PRODUCT",
      "GATHER",
    );
    if (i === 1) {
      sewn.inputs.push(amt("WOOL"));
      bonusYield(sewn, "WOOL_CLOTH");
    }

    work("SMITH", i, metal[i], raws.STONE);
    const fitting = manufactured(
      "SMITH",
      i,
      metalFinish[i],
      metalNames[i],
      [metal[i], i === 0 ? "IRON_ORE" : monsterMaterials.WARD[i]],
      "PRODUCT",
      "PROCESS",
    );
    if (i === 3) fitting.inputs.push(amt("IRON_INGOT", 2));
    if (i === 5) bonusYield(fitting, "FORGE_CHARM");

    manufactured(
      "DAIRY",
      i,
      milkBase[i],
      milkNames[i],
      [raws.RANCH[0]],
      "FOOD",
      "RANCH",
    );
    manufactured(
      "DAIRY",
      i,
      milkFinish[i],
      milkFoods[i],
      [
        milkBase[i],
        i === 0
          ? "EGG"
          : i === 2
            ? "GOOSE_EGG"
            : i === 3
              ? "DUCK_EGG"
              : raws.FARM[1],
      ],
      "FOOD",
      "RANCH",
    );

    // The first slots of fish processing and milling retain the established ingredients.
    for (const [skill, rawSkill] of [
      ["FISHERY", "FISHING"],
      ["MILL", "FARM"],
    ]) {
      const [base, finish] = out.filter(
        (a) => a.skill === skill && a.level === levels[i],
      );
      base.inputs = [amt(raws[rawSkill][0], 2)];
      finish.inputs = [amt(base.yields[0].item), amt(raws[rawSkill][1])];
    }

    const meal = actions.find(
      (a) => a.skill === "COOKING" && a.level === levels[i],
    );
    const wine = actions.find(
      (a) => a.skill === "BREWING" && a.level === levels[i],
    );
    const pill = actions.find(
      (a) => a.skill === "ALCHEMY" && a.level === levels[i],
    );
    out.push(meal, wine, pill);
    if (i === 0) wine.inputs = [amt("WILD_BERRY"), amt("BEAN_MEAL")];
    const flour = out.find((a) => a.skill === "MILL" && a.level === levels[i])
      .yields[0].item;
    const fish = out.find((a) => a.skill === "FISHERY" && a.level === levels[i])
      .yields[0].item;
    const savory = [0, 1, 2, 3, 4, 6].includes(i);
    const dish = manufactured(
      "COOKING",
      i,
      cooked[i],
      dishes[i],
      [flour, raws.FARM[1], savory ? fish : milkBase[i]],
      "FOOD",
      "PROCESS",
    );
    if ([1, 3, 4].includes(i)) dish.inputs.push(amt(raws.FISHING[1]));
    if (i === 5) {
      bonusYield(dish, "FIELD_RATION");
      bonusYield(dish, "HERBAL_MEAL");
    }
    const drink = manufactured(
      "BREWING",
      i,
      brewed[i],
      drinks[i],
      i === 0 ? ["WILD_BERRY"] : [flour, raws.FARM[1]],
      "DRINK",
      "GATHER",
    );
    if (i === 5) {
      bonusYield(drink, "FIRE_BREW");
      bonusYield(drink, "LAMP_OIL", 4);
    }
    const salve = manufactured(
      "ALCHEMY",
      i,
      herbal[i],
      herbs[i],
      [raws.FORAGE[0], milkBase[i], monsterMaterials.EXORCISE[i]],
      "BOOSTER",
      "PROCESS",
    );
    if (i > 0) pill.inputs.push(amt(flour));
    // Late workshop specialties give a second use to every dungeon boss fragment.
    if (i >= 6) {
      const shardTier = [1, 4, 7][i - 6];
      sewn.inputs.push(amt("HUNT_SHARD_" + shardTier));
      fitting.inputs.push(amt("WARD_SHARD_" + shardTier));
      salve.inputs.push(amt("EXORCISE_SHARD_" + shardTier));
    }
  }
  // Nine new bosses and fifteen side hunts reuse the same monsters and drops as the bestiary.
  const combatSkills = Object.keys(bosses);
  for (const [si, skill] of combatSkills.entries()) {
    const neighbor = combatSkills[(si + 1) % 3];
    for (const [i, level] of levels.entries()) {
      const primary = actions.find(
        (a) => a.skill === skill && a.level === level,
      );
      out.push(primary);
      if (i === 7) {
        const prior = actions.find((a) => a.skill === skill && a.level === 70);
        out.push({
          ...prior,
          level,
          seconds: primary.seconds,
          xp: primary.xp,
          require_building: null,
          require_building_level: 0,
          battle: {
            ...prior.battle,
            power: Math.ceil(primary.battle.power * 1.08),
          },
        });
      } else if (i % 3 === 0) {
        const [name, name_en, weak, tough, dodge, move] = bosses[skill][i / 3];
        const battle = {
          ...primary.battle,
          name,
          name_en,
          weak: weak.split(" "),
          tough: tough.split(" "),
          dodge,
          move,
          kind: "BOSS",
          power: Math.ceil(primary.battle.power * 1.12),
        };
        const shard = skill + "_SHARD_" + (i + 1);
        const shardName = { HUNT: "牙片", WARD: "符片", EXORCISE: "灵片" }[
          skill
        ];
        byItem.set(shard, {
          code: shard,
          name: name + shardName,
          name_en: name_en + " fragment",
          category: "RARE",
          rarity: "RARE",
          sell_price: 0,
          buff: {
            kind: "POWER",
            target: "COMBAT",
            bp: 400 + 100 * i,
            minutes: 20,
          },
        });
        items.push(byItem.get(shard));
        out.push({
          ...primary,
          code: skill + "_BOSS_" + (i + 1),
          name: "讨伐" + name,
          name_en: "Challenge " + name_en,
          battle,
          rares: [...primary.rares, { item: shard, qty: 1, chancePpm: 2500 }],
        });
      } else {
        const other = actions.find(
          (a) => a.skill === neighbor && a.level === level,
        );
        out.push({
          ...other,
          skill,
          code: skill + "_PATROL_" + (i + 1),
          name: "追踪" + other.battle.name,
          name_en: "Track " + other.battle.name_en,
        });
      }
    }
  }
  priceWork(items, out, bands);
  const seen = new Set();
  for (const a of out) {
    if (seen.has(a.code)) throw Error("Duplicate work " + a.code);
    seen.add(a.code);
  }
  actions.splice(
    0,
    actions.length,
    ...out.sort((a, b) => a.skill.localeCompare(b.skill) || a.level - b.level),
  );
  for (const site of buildings) {
    if (!site.unlock_action || site.skill === "SALVAGE") continue;
    delete site.unlock_action;
    // The removed exchange recipe no longer describes the completed workshop.
    site.desc = site.name + "提升本门工作的效率。";
    site.desc_en = site.name_en + " improves this skill’s work.";
  }
}

// Raw hourly income rises gradually. Finished goods use their cheapest regular recipe.
function priceWork(items, actions, bands) {
  const byItem = new Map(items.map((item) => [item.code, item]));
  for (const pairs of Object.values(harvests)) {
    const first = pairs[0]
      .split(" ")
      .map((code) => byItem.get(code).sell_price);
    for (const [i, pair] of pairs.entries()) {
      for (const [side, code] of pair.split(" ").entries()) {
        byItem.get(code).sell_price = Math.max(
          1,
          Math.round(
            ((first[side] * bands[i].gather[0]) / bands[0].gather[0]) *
              (1 + i * 0.27),
          ),
        );
      }
    }
  }
  const jobs = actions.filter(
    (a) =>
      a.inputs?.length &&
      !a.code.startsWith("RECYCLE_") &&
      !a.require_building &&
      !a.battle,
  );
  const recipes = new Map();
  for (const a of jobs) {
    for (const m of a.yields) {
      if (!recipes.has(m.item) || a.level < recipes.get(m.item).level)
        recipes.set(m.item, a);
    }
  }
  const valued = new Set();
  function value(code, visiting) {
    const item = byItem.get(code),
      job = recipes.get(code);
    if (!job || valued.has(code) || !item.sell_price) return item.sell_price;
    if (visiting.has(code)) throw Error("Recipe price cycle " + code);
    visiting.add(code);
    const cost = job.inputs.reduce(
      (sum, m) => sum + m.qty * value(m.item, visiting),
      0,
    );
    const salable = job.yields.filter((m) => byItem.get(m.item).sell_price > 0);
    const own = salable.filter((m) => recipes.get(m.item) === job);
    const fixedValue = salable
      .filter((m) => recipes.get(m.item) !== job)
      .reduce((sum, m) => sum + m.qty * value(m.item, visiting), 0);
    const multiplier = job.skill === "SALVAGE" ? 0.65 : 1.8;
    const share =
      (cost * multiplier - fixedValue) / own.reduce((sum, m) => sum + m.qty, 0);
    for (const m of own) {
      byItem.get(m.item).sell_price = Math.max(1, Math.round(share));
      valued.add(m.item);
    }
    visiting.delete(code);
    return item.sell_price;
  }
  for (const code of recipes.keys()) value(code, new Set());
  // Mastery repeats an existing product in batches. Budget the batch against today's inputs.
  for (const job of jobs.filter(
    (a) =>
      a.level > 100 &&
      a.yields.length === 1 &&
      recipes.get(a.yields[0].item) !== a,
  )) {
    const cost = job.inputs.reduce(
      (sum, m) => sum + m.qty * byItem.get(m.item).sell_price,
      0,
    );
    const output = job.yields[0],
      unit = byItem.get(output.item).sell_price;
    if (!unit || !cost) continue;
    const target = job.skill === "SALVAGE" ? 0.65 : 1.8;
    if (job.skill === "SALVAGE" || output.qty * unit < cost * 1.6)
      output.qty = Math.max(1, Math.round((cost * target) / unit));
    const missing = (output.qty * unit) / target - cost;
    if (missing > 0) {
      const ingredient = job.inputs
        .filter((m) => byItem.get(m.item).sell_price > 0)
        .sort(
          (x, y) =>
            byItem.get(x.item).sell_price - byItem.get(y.item).sell_price,
        )[0];
      ingredient.qty += Math.round(
        missing / byItem.get(ingredient.item).sell_price,
      );
    }
  }
}

// Complete the four craftable bands and retain an alternative drop in each ordinary family.
const missingArmor = [
  ["HEAD", 100, "LOTUS_SILK_HOOD", "莲丝冠", "Lotus-silk hood", "LOTUS_SILK"],
  [
    "BODY",
    75,
    "MERMAID_SILK_COAT",
    "鲛绡短褂",
    "Sea-silk work coat",
    "MERMAID_SILK",
  ],
  [
    "HANDS",
    100,
    "STAR_THREAD_GLOVES",
    "星线护手",
    "Star-thread gloves",
    "LOTUS_SILK",
  ],
  [
    "FEET",
    100,
    "DRAGONSCALE_BOOTS",
    "龙鳞履",
    "Dragonscale boots",
    "DRAGON_SATIN",
  ],
  ["CHARM", 75, "BOXWOOD_TOKEN", "黄杨佩", "Boxwood token", "BOXWOOD_DOWEL"],
  [
    "NECK",
    100,
    "ASTRAL_PENDANT",
    "天工璎珞",
    "Star-forged necklace",
    "HEAVEN_STONE",
  ],
  [
    "SHOULDER",
    75,
    "COLD_IRON_GUARDS",
    "寒铁护肩",
    "Cold-iron pauldrons",
    "COLD_IRON",
  ],
  [
    "CLOAK",
    100,
    "LOTUS_WEAVE_MANTLE",
    "莲织大氅",
    "Lotusweave mantle",
    "LOTUS_SILK",
  ],
  [
    "WRIST",
    100,
    "ROSEWOOD_CUFF",
    "紫檀护腕",
    "Rosewood cuff",
    "ROSEWOOD_BLOCK",
  ],
  [
    "WAIST",
    100,
    "BROCADE_SASH",
    "锦鳞束带",
    "Scale-brocade sash",
    "DRAGON_SATIN",
  ],
  [
    "RING",
    100,
    "CELESTIAL_SIGNET",
    "天工指环",
    "Heavenstone signet",
    "HEAVEN_STONE",
  ],
];

function completeArmor(slots) {
  for (const [slot, level, code, name, nameEn, signature] of missingArmor) {
    const family = slots.filter(
      (g) => g.slot === slot && g.craft && g.code !== code,
    );
    const pattern = family.reduce((left, right) =>
      left.require_level > right.require_level ? left : right,
    );
    const gear = structuredClone(pattern);
    const top = level === 100;
    Object.assign(gear, {
      code,
      name,
      name_en: nameEn,
      require_level: level,
      power: top ? 30 : 18,
      desc: top
        ? "以星尘为引，合多道工序制成的传家器物。"
        : "用不同工坊的部件合制，适合长日劳作。",
      desc_en: top
        ? "An heirloom assembled with star dust and fittings from several workshops."
        : "Workshop fittings assembled for long days of work.",
      effects: pattern.effects.map((effect) =>
        effect.bp
          ? { ...effect, bp: Math.round(effect.bp * (top ? 1.2 : 0.8)) }
          : effect,
      ),
      craft: {
        coins: top ? 810000 : 270000,
        materials: [
          amt(signature, top ? 64 : 24),
          amt("TIMBER_TRUSS", top ? 12 : 7),
          amt("IRON_BRACKET", top ? 12 : 7),
          amt("AGATE", top ? 2 : 1),
          ...(top ? [amt("STAR_DUST"), amt("DRAGON_SCALE", 6)] : []),
        ],
      },
      dismantle: [amt(signature, 3), amt("IRON_BRACKET", 2)],
    });
    const index = slots.findIndex((g) => g.code === code);
    if (index >= 0) slots.splice(index, 1);
    slots.push(gear);
  }
}

export function alignGearBands(slots, actions, items) {
  const tiers = new Map();
  for (const a of actions) {
    for (const row of [...a.yields, ...(a.rares || [])]) {
      tiers.set(row.item, Math.min(tiers.get(row.item) ?? Infinity, a.level));
    }
  }
  for (const gear of slots) {
    if (!gear.skill) continue;
    if (gear.slot === "WEAPON") {
      if (gear.code === "IRON_SWORD") gear.require_level = 13;
      continue;
    }
    const top = slots.find(
      (g) => g.slot === gear.slot && g.craft && g.require_level >= 75,
    );
    if (!top) continue;
    gear.require_level = !gear.craft
      ? top.require_level >= 100
        ? 75
        : 100
      : gear.require_level >= 100
        ? 100
        : gear.require_level >= 75
          ? 75
          : gear.require_level >= 37
            ? 37
            : 1;
    if (!gear.craft) continue;
    const level = gear.require_level;
    const component = {
      SEWING: "LINEN_CLOTH",
      CRAFT: "WOOD_PLANK",
      SMITH: "IRON_INGOT",
      ALCHEMY: "STOP_BLEED",
    }[gear.craft_skill];
    const mats = gear.craft.materials.filter(
      (m) => (tiers.get(m.item) ?? Infinity) <= level,
    );
    if (!mats.some((m) => m.item === component))
      mats.push(amt(component, level === 1 ? 1 : 4));
    if (
      level === 1 &&
      !mats.some((m) =>
        ["PINE_TWIG", "FLAX", "PEBBLE", "RABBIT_FUR"].includes(m.item),
      )
    )
      mats.push(amt("RABBIT_FUR", 2));
    if (level >= 75 && !mats.some((m) => m.item === "AGATE"))
      mats.push(amt("AGATE", level === 100 ? 2 : 1));
    if (level === 100 && !mats.some((m) => m.item === "STAR_DUST"))
      mats.push(amt("STAR_DUST"));
    gear.craft.materials = mats;
  }
  completeArmor(slots);
  const specialty = {
    HERB_HAT: "GHOST_ORCHID",
    EMBROIDERED_HOOD: "BEAR_GALL",
    CLOUD_SHOES: "DEMON_SEAL",
    SILVER_BRACERS: "PURE_LOTUS",
    BROCADE_ROBE: "MOONSTONE",
    PINE_CHARM: "NIGHT_DEW",
    PEARL_NECKLACE: "LAMP_FLOWER",
    DEEPSEA_PENDANT: "CINNABAR",
    STAR_BELL: "ETERNAL_WICK",
    CAMPHOR_WRISTRAP: "SOUL_NAIL",
    JADE_PAULDRON: "QILIN_LAMP",
    MASTER_THRUST: "HUNT_SHARD_1",
    MASTER_BASH: "HUNT_SHARD_4",
    HEIRLOOM_BOW: "HUNT_SHARD_7",
    MASTER_WOOD: "WARD_SHARD_1",
    MASTER_METAL: "WARD_SHARD_4",
    HEIRLOOM_METAL: "WARD_SHARD_7",
    MASTER_WATER: "EXORCISE_SHARD_1",
    MASTER_FIRE: "EXORCISE_SHARD_4",
    HEIRLOOM_EARTH: "EXORCISE_SHARD_7",
  };
  const formed = new Set(
    actions
      .filter((a) => a.inputs?.length && !a.battle && a.skill !== "SALVAGE")
      .flatMap((a) => a.yields.map((m) => m.item)),
  );
  for (const gear of slots.filter((g) => g.skill)) {
    const trophy = specialty[gear.code];
    const component =
      {
        SEWING: "LINEN_CLOTH",
        CRAFT: "WOOD_PLANK",
        SMITH: "IRON_INGOT",
        ALCHEMY: "ROUGH_GRIND",
      }[gear.craft_skill] ?? "WOOD_PLANK";
    if (gear.craft) {
      if (trophy && !gear.craft.materials.some((m) => m.item === trophy))
        gear.craft.materials.push(amt(trophy));
      if (
        gear.require_level === 100 &&
        !gear.craft.materials.some((m) =>
          ["DRAGON_SCALE", "ETERNAL_WICK", "NINE_NETHER_PEARL"].includes(
            m.item,
          ),
        )
      )
        gear.craft.materials.push(amt("DRAGON_SCALE", 4));
      if (!gear.craft.materials.some((m) => formed.has(m.item)))
        gear.craft.materials.push(amt(component));
    }
    for (const [i, step] of gear.steps.entries()) {
      const max = levels[Math.min(i + 1, 8)];
      const merged = new Map();
      for (const mat of step.materials) {
        const code =
          (tiers.get(mat.item) ?? Infinity) > max ? component : mat.item;
        merged.set(code, (merged.get(code) ?? 0) + mat.qty);
      }
      step.materials = [...merged].map(([item, qty]) => amt(item, qty));
    }
  }
  const crafted = new Set(
    slots
      .filter((g) => g.craft)
      .flatMap((g) => g.craft.materials.map((m) => m.item)),
  );
  for (const item of items.filter(
    (x) => x.expected_hours && !x.buff && !crafted.has(x.code),
  )) {
    const origin =
      actions.find(
        (a) =>
          a.skill !== "SALVAGE" && a.rares?.some((r) => r.item === item.code),
      )?.skill ?? "SALVAGE";
    const bp = { RARE: 700, EPIC: 1200, LEGEND: 2000 }[item.rarity];
    item.buff = { kind: "XP", target: origin, bp, minutes: 30 };
  }
}
