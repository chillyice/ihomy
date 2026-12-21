// One row per tier: raw harvest, prepared ingredient, then the finished food.
// The three existing milling recipes retain their action codes and sale prices.
const fishery = [
  ['STREAM_FISH', 'SALTED_MINNOW', '腌溪鱼', 'Salted minnow', 'DRIED_MINNOW', '溪鱼干', 'Dried minnow'],
  ['RIVER_SHRIMP', 'SHRIMP_PASTE', '虾酱', 'Shrimp paste', 'SHRIMP_FLOSS', '虾松', 'Shrimp floss'],
  ['ROCK_FISH', 'ROCKFISH_FILLET', '石斑鱼片', 'Rockfish Fillet', 'ROCKFISH_STRIPS', '炙石斑鱼条', 'Roasted Rockfish Strips'],
  ['SILVER_FISH', 'SILVER_FISH_SAUCE', '银鱼露', 'Silverfish sauce', 'SILVER_FISH_CRISPS', '银鱼酥', 'Crisp silverfish'],
  ['STURGEON', 'CURED_STURGEON', '腊鲟肉', 'Cured sturgeon', 'STURGEON_FLOSS', '鲟鱼松', 'Sturgeon floss'],
  ['KOI', 'KOI_BROTH', '鲤鱼浓汤', 'Carp stock', 'KOI_JELLY', '鲤鱼冻', 'Jellied carp'],
  ['EEL', 'BUTTERFLIED_EEL', '开背鳗', 'Butterflied eel', 'SMOKED_EEL', '熏鳗脯', 'Smoked eel'],
  ['SHARK', 'SHARK_FLAKES', '鲛鱼丝', 'Shredded shark', 'SHARK_WAFERS', '鲛鱼薄脆', 'Shark wafers'],
  ['DRAGON_FISH', 'DRAGON_ROE', '龙鱼籽', 'Dragonfish roe', 'CURED_DRAGON_ROE', '盐渍龙鱼籽', 'Cured dragonfish roe'],
];

const mill = [
  ['BEAN', 'BEAN_MEAL', '豆粉', 'Bean flour', 'SOY_MILK', '豆浆', 'Soy milk'],
  ['WHEAT', 'WHEAT_FLOUR', '麦粉', 'Wheat flour', 'MALT', '麦芽', 'Wheat malt'],
  ['MILLET', 'MILLET_FLOUR', '小米面', 'Millet flour', 'MILLET_CRACKER', '小米锅巴', 'Crisp millet cakes'],
  ['BARLEY', 'BARLEY_GRITS', '大麦糁', 'Barley grits', 'BARLEY_TEA', '炒麦茶', 'Roasted barley tea'],
  ['BUCKWHEAT', 'BUCKWHEAT_FLOUR', '荞麦粉', 'Buckwheat flour', 'BUCKWHEAT_CAKE', '荞麦糕', 'Buckwheat cake'],
  ['RICE', 'RICE_FLOUR', '米粉', 'Rice flour', 'RICE_CAKE', '米糕', 'Rice cake'],
  ['SESAME', 'SESAME_OIL', '芝麻油', 'Sesame oil', 'SESAME_CRISPS', '芝麻薄酥', 'Sesame crisps'],
  ['BLACK_SESAME', 'SESAME_PASTE', '黑芝麻酱', 'Black sesame paste', 'SESAME_SOUP', '芝麻糊', 'Black sesame soup'],
  ['RICE', 'FINE_RICE_FLOUR', '水磨米粉', 'Wet-milled rice flour', 'PEACH_RICE_CAKE', '仙桃米糕', 'Peach rice cake'],
];

const workshopSpecs = [
  { skill: 'FISHERY', craft: 'SEWING', tool: ['渔网', 'Fishing net'], rare: ['FISH_MAW', '花胶', 'Fish maw'],
    rows: fishery, rawFrame: ['FLAX', 'PINE_TWIG'], component: 'LINEN_CLOTH',
    epic: ['STURGEON_ROE_CRYSTAL', '鲟籽晶', 'Sturgeon Roe Crystal', 'EPIC', 75, 12, 450],
    legend: ['MERMAID_TEAR', '鲛人泪', "Mermaid's Tear", 'LEGEND', 120, 300, 3300],
    frameStock: ['DRY_WOOD', 'SILK_LEAF', 'PINE_LOG', 'CAMPHOR_WOOD', 'REDWOOD', 'AGARWOOD', 'COTTON', 'IRON_BIRCH'],
    mastery: [['SMOKE_EEL_BATCH', '慢熏整笼鳗脯', 'Smoke a rack of eels', 6], ['CURE_ROE_BATCH', '封坛龙鱼籽', 'Barrel-cure dragonfish roe', 8]] },
  { skill: 'MILL', craft: 'ALCHEMY', tool: ['石碾', 'Stone roller'], rare: ['WHEAT_GERM_OIL', '麦胚精油', 'Wheat germ oil'],
    rows: mill, rawFrame: ['PEBBLE', 'SMALL_TIMBER'], component: 'ROUGH_GRIND',
    epic: ['GOLDEN_WHEAT_EAR', '金麦穗', 'Golden Wheat Ear', 'EPIC', 75, 12, 440],
    legend: ['NINE_TURN_WHEAT', '九转麦精', 'Nine-Turn Wheat Essence', 'LEGEND', 120, 300, 3300],
    frameStock: ['WHETSTONE', 'BLUESTONE', 'JADE_ORE', 'QUARTZ', 'INK_JADE', 'METEOR_IRON', 'STAR_CORE_STONE', 'TUNGSTEN_ORE'],
    mastery: [['GRIND_SESAME_BATCH', '细磨一瓮芝麻糊', 'Stone-grind a crock of sesame soup', 7], ['STEAM_PEACH_BATCH', '蒸整屉仙桃米糕', 'Steam a tray of peach rice cakes', 8]] },
];

const existing = {
  BEAN_MEAL: ['MILL_BEANS', '磨豆粉', 'Mill bean flour', 15],
  WHEAT_FLOUR: ['MILL_FLOUR', '磨麦粉', 'Mill flour', 22],
  MALT: ['MAKE_MALT', '制麦芽', 'Prepare malt', 22],
};
const drinks = new Set(['SOY_MILK', 'BARLEY_TEA', 'SESAME_SOUP']);
const amount = (item, qty = 1) => ({ item, qty });

export function buildFoodWorkshops(items, actions, tools, bands) {
  const byCode = new Map(items.map(item => [item.code, item]));
  const addItem = item => { items.push(item); byCode.set(item.code, item); };
  for (const spec of workshopSpecs) {
    const { skill, rows, rare: [rareCode, rareName, rareEn] } = spec;
    addItem({ code: rareCode, name: rareName, name_en: rareEn, category: 'RARE', sell_price: 80,
      rarity: 'RARE', min_level: 37, expected_hours: 2,
      buff: { kind: 'XP', target: skill, bp: 1500, minutes: 30 } });
    for (const [code, name, name_en, rarity, minLevel, expectedHours, sell] of [spec.epic, spec.legend]) {
      addItem({ code, name, name_en, category: 'RARE', sell_price: sell,
        rarity, min_level: minLevel, expected_hours: expectedHours });
    }
    function addWork(code, name, name_en, band, inputs, output, qty = 1) {
      const { lv: level, process: [seconds, xp] } = bands[band];
      // 界段口径与主表一致:低阶不出,中阶只出普通稀有,高阶加 EPIC,顶阶加 LEGEND
      const rares = [];
      if (level >= 37) rares.push(amount(rareCode));
      if (level >= 75) rares.push(amount(spec.epic[0]));
      if (level >= 120) rares.push(amount(spec.legend[0]));
      actions.push({
        code, skill, name, name_en, level, seconds, xp, inputs, yields: [amount(output, qty)],
        ...(rares.length ? { rares } : {}),
      });
    }
    for (const [index, [raw, base, baseName, baseEn, food, foodName, foodEn]] of rows.entries()) {
      const inputs = [amount(raw, 2)];
      const finishedInputs = [amount(base)];
      if (food === 'MALT') finishedInputs[0] = amount(raw, 2);
      if (food === 'PEACH_RICE_CAKE') finishedInputs.push(amount('IMMORTAL_PEACH'));
      if (food === 'SESAME_CRISPS') finishedInputs.push(amount('WHEAT_FLOUR'));
      const price = materials => Math.round(materials.reduce((sum, m) => sum + byCode.get(m.item).sell_price * m.qty, 0) * 1.8);
      addItem({ code: base, name: baseName, name_en: baseEn, category: 'MATERIAL', sell_price: existing[base]?.[3] ?? price(inputs) });
      if (food === 'MALT') {
        addItem({ code: food, name: foodName, name_en: foodEn, category: 'MATERIAL', sell_price: existing.MALT[3] });
      } else {
        addItem({ code: food, name: foodName, name_en: foodEn,
          category: drinks.has(food) ? 'DRINK' : 'FOOD', sell_price: price(finishedInputs), carry: true,
          buff: { kind: 'SPEED', target: skill === 'MILL' ? 'FARM' : 'FISHING', bp: 350 + 100 * index, minutes: 20 } });
      }
      const baseWork = existing[base] || ['PREP_' + base, '制' + baseName, 'Prepare ' + baseEn];
      const foodWork = existing[food] || ['MAKE_' + food, '制' + foodName, 'Make ' + foodEn];
      addWork(...baseWork.slice(0, 3), index, inputs, base);
      addWork(...foodWork.slice(0, 3), index, finishedInputs, food);
    }
    for (const [index, [code, name, en, row]] of spec.mastery.entries()) {
      const recipe = actions.find(action => action.skill === skill && action.yields[0].item === rows[row][4]);
      const qty = index + 2;
      addWork(code, name, en, 9 + index, recipe.inputs.map(m => amount(m.item, m.qty * qty)), rows[row][4], qty);
    }
    const steps = [450, 1000, 2100, 12000, 24000, 40000, 150000, 300000, 800000].map((coins, index) => {
      const materials = index === 0 ? [amount(spec.rawFrame[0], 2), amount(spec.rawFrame[1])]
        : [amount(spec.frameStock[index - 1], [0, 9, 12, 25, 30, 48, 80, 120, 225][index]), amount(spec.component, index * 3)];
      if (index >= 3) materials.push(amount(skill === 'FISHERY' ? 'TIMBER_TRUSS' : 'IRON_BRACKET', index));
      if (index >= 6) materials.push(amount(rareCode, index === 6 ? 1 : 2));
      if (index === 8) materials.push(amount(spec.epic[0]));
      return { coins, materials };
    });
    tools.push({ code: 'T_' + skill, craft_skill: spec.craft, skill, name: spec.tool[0], name_en: spec.tool[1],
      require_level: 1, steps,
      // 八维口径:鱼作/磨坊是加工,第三条给节约;数量只对采集生效,不能照抄采集工具
      effects: [
        { kind: 'SPEED', bp: 400, min_tier: 1 },
        { kind: 'XP', bp: 150, min_tier: 1 },
        { kind: 'SAVE', bp: 50, min_tier: 5 },
        { kind: 'RARE', bp: 50, min_tier: 7 },
      ] });
  }
}
