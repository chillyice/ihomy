#!/usr/bin/env node
/**
 * 瓦舍炊烟全游戏数值重算(一次性迁移脚本)。
 * 仅处理旧工作表，未读取 production-v2.json。对现行内容执行 --force --apply 会重复放大用料。
 * 现行采集直售、建筑铜钱与工期请用 node scripts/homestead-balance.mjs --gathering 检查。
 *
 * 用法(仓库根目录):
 *   node scripts/homestead-rebalance.mjs            # 只出报表,不写文件
 *   node scripts/homestead-rebalance.mjs --apply    # 写回 content/homestead/*.json
 *
 * 口径(需求 §4.13.2 / 扩展计划 §1 §4 §5):
 *   [1] 等级曲线  T(L)=430/(1+e^-((L-88)/11)) - 0.128 小时/级(无装备/场地/料理),
 *                  λ 归一使 16 门计时技能到 70 合计 13,470h;
 *                  xp_to_next[L] = round(λ·T(L)·该级 16 门技能 xp/小时的中位数)。
 *                  装备最优(+50% 速度 / +50% 经验 = 2.25×)再除以 2.25。
 *   [2] 采集产量  「技能×阶」三件物品按卖价排 充裕/中间/稀缺 三档区间,再乘技能系数;
 *                  单采动作写 qty/qty_max,地区动作与候选池继承同一区间。
 *   [3] 卖价      P(t) = P_old(t) × 1.7^(t-1)(叠加原有阶内差,实测 ≈2.6 倍/阶)。
 *   [4] 配方输入  ×该项物品所在阶的平均产量;输出按旧「产出/投入」金币比反解,
 *                  保持 [3] 的 1.6–2.2 / 30–90% 比值带。
 *   [5] 升级成本  金币 ×1.7^(t-1)×平均产量;素材 ×物品阶平均产量×5;装备制造只 ×平均产量。
 *
 * 写回的文件带 "_rebalance": 1,再次 --apply 会被拒绝(除非 --force)。
 */
import { readFileSync, writeFileSync } from "node:fs";
import { dirname, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";

const ROOT = resolve(dirname(fileURLToPath(import.meta.url)), "..");
const CONTENT = join(
  ROOT,
  "backend",
  "src",
  "main",
  "resources",
  "content",
  "homestead",
);

const APPLY = process.argv.includes("--apply");
const FORCE = process.argv.includes("--force");
const DEBUG = process.argv.includes("--debug");

// ---------------- 常量 ----------------
/** 卖价与金币的阶间系数(叠加原有阶内差后约 2.6 倍/阶) */
const CV = 1.7;
/** 每阶平均产量(与 RANGE 三档的中位一致),成本折算用 */
const MEAN = [0, 2, 2.5, 3.5, 4, 5, 5.5, 7, 8, 9.5];
/** 每阶三档区间:充裕 / 中间 / 稀缺 */
const RANGE = [
  null,
  [[1, 3], [1, 2], [1, 2]],
  [[1, 4], [1, 3], [1, 3]],
  [[2, 5], [2, 4], [1, 4]],
  [[2, 6], [2, 5], [2, 5]],
  [[3, 7], [3, 6], [2, 6]],
  [[3, 8], [3, 7], [3, 7]],
  [[4, 10], [4, 9], [3, 8]],
  [[5, 11], [4, 10], [4, 9]],
  [[6, 13], [5, 11], [5, 10]],
];
/** 技能产量系数(1.0 的省略) */
const SKILL_QTY = { FISHING: 1.15, RANCH: 1.1, FORAGE: 1.05, STONE: 0.9 };
/** 升级素材在「按时间折算」之上再乘的重量(拍板值 5) */
const MAT_MULT = 5;
/** 等级曲线:T(L)=TOP/(1+e^-((L-MID)/WIDTH)) - FLOOR */
const CURVE = { TOP: 430, MID: 88, WIDTH: 11, FLOOR: 0.128 };
/** 16 门计时技能裸挂到 70 的目标工时 */
const TARGET_TO_70 = 13470;
/** 装备最优倍率(速度 +50% / 经验 +50%) */
const OPTIMAL = 2.25;
const TIER_LEVELS = [1, 13, 25, 37, 50, 62, 75, 88, 100, 120, 140];
const FILES = [
  "skills",
  "actions",
  "items",
  "tools",
  "equipment",
  "buildings",
  "enhance",
  "zones",
  "quests",
  "expeditions",
];

const raw = {};
const doc = {};
for (const name of FILES) {
  raw[name] = readFileSync(join(CONTENT, `${name}.json`), "utf8");
  doc[name] = JSON.parse(raw[name]);
}
if (!FORCE && FILES.some((name) => doc[name]._rebalance)) {
  console.error(
    "内容里已有 _rebalance 标记,已重算过;确需再算一次请加 --force(会二次叠加)。",
  );
  process.exit(2);
}

function tierOf(level) {
  let tier = 1;
  for (let i = 0; i < TIER_LEVELS.length; i += 1) {
    if (level >= TIER_LEVELS[i]) tier = i + 1;
  }
  return Math.min(tier, 9);
}
function tierOfTop(level) {
  let tier = 1;
  for (let i = 0; i < TIER_LEVELS.length; i += 1) {
    if (level >= TIER_LEVELS[i]) tier = i + 1;
  }
  return tier;
}
const priceFactor = (tier) => CV ** (tier - 1);
const costFactor = (tier) => CV ** (tier - 1) * MEAN[tier];
const round = (value) => Math.round(value);
const asList = (value) =>
  value == null ? [] : Array.isArray(value) ? value : [value];

const skillKind = new Map(doc.skills.skills.map((s) => [s.code, s.kind]));
const gatherSkills = doc.skills.skills
  .filter((s) => s.kind === "GATHER")
  .map((s) => s.code);

// 物品表(items.json + zones.json 的特产)
const itemMap = new Map();
for (const item of doc.items.items) itemMap.set(item.code, item);
for (const item of doc.zones.items) itemMap.set(item.code, item);
const price0 = new Map();
for (const [code, item] of itemMap) price0.set(code, Number(item.sell_price) || 0);

// 动作表(actions.json + zones 的 gather_actions / processing)
const actions = doc.actions.actions;
const zoneActions = [...doc.zones.gather_actions, ...doc.zones.processing];
const monsters = JSON.parse(readFileSync(join(CONTENT, "monsters.json"), "utf8")).monsters;
const allActions = [...actions, ...zoneActions];

// 物品首次产出阶(决定卖价阶梯与配方倍率)
const prodTier = new Map();
function noteProduced(code, level) {
  if (!code || !itemMap.has(code)) return;
  const tier = tierOf(level);
  if (!prodTier.has(code) || tier < prodTier.get(code)) prodTier.set(code, tier);
}
for (const action of allActions) {
  for (const yieldItem of asList(action.yields)) noteProduced(yieldItem.item, action.level);
  for (const side of asList(action.byproduct)) noteProduced(side.item, action.level);
  for (const rare of asList(action.rares)) noteProduced(rare.item, action.level);
}
for (const monster of monsters) {
  for (const yieldItem of asList(monster.yields)) noteProduced(yieldItem.item, monster.level);
  for (const rare of asList(monster.rares)) noteProduced(rare.item, monster.level);
}
/** 物品阶:首次产出阶 → 服务阶 → min_level → null */
function itemTier(code) {
  if (prodTier.has(code)) return prodTier.get(code);
  const item = itemMap.get(code);
  if (!item) return null;
  if (item.service_tier) return item.service_tier;
  if (item.min_level) return tierOf(item.min_level);
  return null;
}

const red = [];
const yellow = [];

// ---------------- [1] 等级曲线 ----------------
function usableBySkill(code) {
  const list = allActions
    .filter(
      (action) =>
        action.skill === code &&
        !(action.require_building && action.require_building_level > 0),
    )
    .sort((a, b) => a.level - b.level);
  return list;
}
const usable = new Map();
for (const skill of doc.skills.skills) usable.set(skill.code, usableBySkill(skill.code));
const timed = doc.skills.skills
  .filter((skill) => (usable.get(skill.code) || []).length > 0)
  .map((skill) => skill.code);

/** 单次耗时(ms),与 HomesteadEngine.msPerItem 同口径:只吃速度加成,等级走效率 */
function perMs(action, _level, bonusBp = 0) {
  const speed = 10000 + Math.max(0, bonusBp);
  return Math.max(1, Math.ceil((action.seconds * 1000 * 10000) / speed));
}
/** 生活技能等级效率期望完成遍数 */
function throughput(action, level) {
  if (action.battle) return 1;
  const efficiency = 100 * Math.max(0, level - 1) + 100 * Math.min(Math.max(0, level - action.level), 100);
  return 1 + Math.min(40000, efficiency) / 10000;
}
function pickAction(code, level) {
  const list = usable.get(code);
  let picked = null;
  for (const action of list) if (action.level <= level) picked = action;
  return picked || list[0];
}
function xpPerHour(code, level) {
  const action = pickAction(code, level);
  return (action.xp * throughput(action, level) * 3600000) / perMs(action, level);
}
function median(values) {
  const sorted = [...values].sort((a, b) => a - b);
  const mid = sorted.length >> 1;
  return sorted.length % 2 ? sorted[mid] : (sorted[mid - 1] + sorted[mid]) / 2;
}

const curveHours = (level) =>
  CURVE.TOP / (1 + Math.exp(-(level - CURVE.MID) / CURVE.WIDTH)) - CURVE.FLOOR;
const medianRate = {};
for (let level = 1; level <= 150; level += 1) {
  medianRate[level] = median(timed.map((code) => xpPerHour(code, level)));
}

/** 给定 xp 表,某门技能到 targetLevel 的小时数(与 homestead-balance [2] 同模型) */
function hoursTo(xpTable, code, targetLevel) {
  const list = usable.get(code);
  let level = 1;
  let carry = 0;
  let ms = 0;
  while (level < targetLevel) {
    const action = pickAction(code, level);
    const need = xpTable[level - 1] - carry;
    const times = Math.ceil(need / action.xp);
    ms += (times * perMs(action, level)) / throughput(action, level);
    carry = carry + times * action.xp - xpTable[level - 1];
    level += 1;
  }
  return ms / 3600000;
}

// 先按 λ=1 求总工时,再归一
const unitXp = [];
for (let level = 1; level <= 149; level += 1) {
  unitXp.push(curveHours(level) * medianRate[level]);
}
const unitTo70 = timed.reduce((acc, code) => acc + hoursTo(unitXp, code, 70), 0);
const lambda = TARGET_TO_70 / unitTo70;
const xpToNext = unitXp.map((value) => Math.max(1, round(value * lambda)));

for (let i = 1; i < xpToNext.length; i += 1) {
  if (xpToNext[i] <= xpToNext[i - 1]) {
    red.push(`xp_to_next 第 ${i + 1} 项 ${xpToNext[i]} 不大于第 ${i} 项 ${xpToNext[i - 1]}`);
  }
}
if (xpToNext.some((value) => value > 2147483647)) red.push("xp_to_next 超过 int32 上限");
// skills.json 的曲线是顶层共享表(19 门技能共用)
doc.skills.xp_to_next = xpToNext;

function summaryHours(from, to) {
  const rows = timed.map((code) => hoursTo(xpToNext, code, to + 1) - hoursTo(xpToNext, code, from));
  return { median: median(rows), max: Math.max(...rows), sum: rows.reduce((a, b) => a + b, 0) };
}
const mTo70 = summaryHours(1, 69); // 1 → 70
const mTo100 = { median: median(timed.map((c) => hoursTo(xpToNext, c, 101) - hoursTo(xpToNext, c, 70))) };
const mTo150 = { median: median(timed.map((c) => hoursTo(xpToNext, c, 150) - hoursTo(xpToNext, c, 101))) };

console.log("[1] 等级曲线 T(L)=430/(1+e^-((L-88)/11))-0.128,λ =" + lambda.toFixed(4));
console.log(
  "  T 小时/级:" +
    [1, 10, 30, 50, 70, 88, 100, 120, 150]
      .map((level) => ` L${level}=${curveHours(level).toFixed(2)}`)
      .join(""),
);
console.log(
  "  xp_to_next:" +
    [1, 2, 13, 25, 50, 70, 88, 100, 120, 149]
      .map((level) => ` L${level}=${xpToNext[level - 1]}`)
      .join(""),
);
console.log(
  `  峰值 ${Math.max(...xpToNext)}(int32 安全),累计 ${xpToNext.reduce((a, b) => a + b, 0)}`,
);
const to70Opt = mTo70.sum / OPTIMAL;
const to100Opt = (mTo70.sum + mTo100.median * 1) / OPTIMAL;
console.log(
  `  16 门 →70:${round(mTo70.sum)}h 最优 ${round(to70Opt)}h ≈ ${(to70Opt / 24).toFixed(0)} 天` +
    `(单门 ${round(mTo70.median)}h,最快 ${round(Math.min(...timed.map((c) => hoursTo(xpToNext, c, 70))))}h)`,
);
console.log(
  `  专精门 70→100:${round(mTo100.median)}h 最优 ${round(mTo100.median / OPTIMAL)}h ≈ ${(mTo100.median / OPTIMAL / 24).toFixed(0)} 天;` +
    `累计到 T9 ≈ ${(to100Opt / 24).toFixed(0)} 天`,
);
console.log(
  `  专精门 100→150:${round(mTo150.median)}h 最优 ${round(mTo150.median / OPTIMAL)}h ≈ ${(mTo150.median / OPTIMAL / 24).toFixed(0)} 天`,
);
if (Math.abs(mTo70.sum - TARGET_TO_70) / TARGET_TO_70 > 0.01) red.push("到 70 总工时归一失败");
const ratioTarget = [1, mTo100.median / mTo70.sum, mTo150.median / mTo70.sum];
console.log(`  三段比例 ${ratioTarget.map((v) => v.toFixed(2)).join(" : ")}(目标 ≈ 1 : 0.42 : 1.45)`);

// ---------------- [2] 采集产量区间 ----------------
const gatherActions = allActions.filter(
  (action) =>
    gatherSkills.includes(action.skill) &&
    !asList(action.inputs).length &&
    !action.battle,
);
const groups = new Map();
for (const action of gatherActions) {
  const key = `${action.skill}:${tierOf(action.level)}`;
  if (!groups.has(key)) groups.set(key, new Set());
  for (const yieldItem of asList(action.yields)) groups.get(key).add(yieldItem.item);
}
const rangeOf = new Map();
for (const [key, codes] of groups) {
  const [skill, tierText] = key.split(":");
  const tier = Number(tierText);
  const sorted = [...codes].sort((a, b) => (price0.get(a) || 0) - (price0.get(b) || 0));
  const slots = RANGE[tier];
  sorted.forEach((code, index) => {
    if (rangeOf.has(code)) return; // 多阶出现的物品按第一次出现的阶定格
    const slot = sorted.length === 1 ? 1 : round((index * 2) / (sorted.length - 1));
    const factor = SKILL_QTY[skill] || 1;
    const low = Math.max(1, round(slots[slot][0] * factor));
    const high = Math.max(low, round(slots[slot][1] * factor));
    rangeOf.set(code, [low, high]);
  });
}
let rangeRows = 0;
for (const action of gatherActions) {
  for (const yieldItem of asList(action.yields)) {
    const range = rangeOf.get(yieldItem.item);
    if (!range) {
      red.push(`采集动作 ${action.code} 的产出 ${yieldItem.item} 没有区间`);
      continue;
    }
    yieldItem.qty = range[0];
    if (range[1] > range[0]) yieldItem.qty_max = range[1];
    else delete yieldItem.qty_max;
    rangeRows += 1;
  }
}
console.log(`\n[2] 采集产量区间:${rangeRows} 条产出、${rangeOf.size} 件物品`);
for (const skill of gatherSkills) {
  const line = [];
  for (let tier = 1; tier <= 9; tier += 1) {
    const codes = [...(groups.get(`${skill}:${tier}`) || [])];
    if (!codes.length) continue;
    line.push(
      codes
        .sort((a, b) => (price0.get(a) || 0) - (price0.get(b) || 0))
        .map((code) => {
          const range = rangeOf.get(code);
          return `${code}:${range[0]}–${range[1]}`;
        })
        .join(" "),
    );
  }
  console.log(`  ${skill.padEnd(8)} ${line.join(" | ")}`);
}

// ---------------- [3] 卖价 ----------------
const newPrice = new Map();
let priceRows = 0;
const untouched = [];
for (const [code, item] of itemMap) {
  const old = Number(item.sell_price) || 0;
  if (old <= 0) {
    newPrice.set(code, old);
    continue;
  }
  const tier = itemTier(code);
  if (!tier) {
    newPrice.set(code, old);
    untouched.push(code);
    continue;
  }
  const next = Math.max(1, round(old * priceFactor(tier)));
  item.sell_price = next;
  newPrice.set(code, next);
  priceRows += 1;
}
console.log(`\n[3] 卖价:${priceRows} 件按阶阶梯,${untouched.length} 件无来源保持原值`);
if (untouched.length) console.log(`  无来源:${untouched.slice(0, 12).join(", ")}…`);
const priceLine = (codes) =>
  codes.map((code) => `${code} ${price0.get(code)}→${newPrice.get(code)}`).join(", ");
console.log(
  "  木材线:" +
    priceLine(["PINE_TWIG", "DRY_WOOD", "PINE_LOG", "CAMPHOR_WOOD", "REDWOOD", "SUNKEN_WOOD", "AGARWOOD", "BLACK_EBONY", "IRON_BIRCH"]),
);
console.log(
  "  稀有:" +
    priceLine(["PINE_RESIN", "DRAGON_AMBER", "MILLENNIUM_EBONY"]),
);
const tierSpread = [];
for (let tier = 1; tier <= 9; tier += 1) {
  const prices = [...itemMap.values()]
    .filter((item) => item.sell_price > 0 && itemTier(item.code) === tier)
    .map((item) => newPrice.get(item.code));
  tierSpread.push(`${tier}:${Math.min(...prices)}–${Math.max(...prices)}`);
}
console.log(`  各阶价位 ${tierSpread.join(" ")}`);

// ---------------- [4] 配方 ----------------
/**
 * 配方数量规则(为什么不是「输出原样、输入 ×均值」):
 * 价格阶梯按「物品首次产出阶」陡增,而配方图跨阶(如 T9 酒由 T6 酒换出)。
 * 只改输入会让同阶配方的金币比除以均值、跨阶配方被阶梯放大/压扁,两头都破坏
 * 「加工只赚一点」的经济不变量。正确做法:输入 ×该阶均值产量(一次配方吃一份
 * 采集量),再把产出批量解到旧金币比,让批量吸收跨阶价差。
 */
const RATIO_CONF = {
  PROCESS: { band: [1.6, 2.2], target: 1.9 },
  SALVAGE: { band: [0.3, 0.9], target: 0.6 },
};
const recipes = allActions.filter(
  (action) => asList(action.inputs).length && !action.battle,
);
const oldValue = (list) => list.reduce((acc, one) => acc + (price0.get(one.item) || 0) * one.qty, 0);
const newValue = (list) => list.reduce((acc, one) => acc + (newPrice.get(one.item) || 0) * one.qty, 0);
const recipeKind = (action) =>
  action.skill === "SALVAGE" ? "SALVAGE" : skillKind.get(action.skill) === "PROCESS" ? "PROCESS" : null;
const unsolved = [];
const repaired = new Map();
const batches = [];
for (const action of recipes) {
  const inputs = asList(action.inputs);
  const yields = asList(action.yields);
  const oldIn = oldValue(inputs);
  const oldOut = oldValue(yields);
  for (const one of inputs) {
    const tier = itemTier(one.item) || tierOf(action.level);
    one.qty = Math.max(1, round(one.qty * MEAN[tier]));
  }
  // 碎片回收(RECYCLE_*)的产出没有卖价,整体跳过;平衡脚本同样按往返件数另查
  if (oldIn <= 0 || oldOut <= 0 || yields.some((one) => !(newPrice.get(one.item) > 0))) {
    unsolved.push(action.code);
    continue;
  }
  const conf = RATIO_CONF[recipeKind(action)];
  const oldRatio = oldOut / oldIn;
  const target = conf
    ? Math.min(conf.band[1] - 0.1, Math.max(conf.band[0] + 0.1, oldRatio))
    : oldRatio;
  const shares = yields.map((one) => ((price0.get(one.item) || 0) * one.qty) / oldOut);
  // 产出向上取整:目标比已夹在带内偏中,取整只会把比抬到 target 以上,不会跌破下限
  yields.forEach((one, index) => {
    one.qty = Math.max(1, Math.ceil((target * newValue(inputs) * shares[index]) / newPrice.get(one.item)));
  });
  if (conf) {
    const [low, high] = conf.band;
    let ratio = newValue(yields) / newValue(inputs);
    let touched = false;
    // 缺口很大时先按比例抬输入(素材更重,正合「大幅提高素材」)
    if (ratio > high * 1.5) {
      const factor = ratio / conf.target;
      for (const one of inputs) one.qty = Math.max(one.qty + 1, Math.ceil(one.qty * factor));
      ratio = newValue(yields) / newValue(inputs);
      touched = true;
    }
    // 再用「最便宜的一件 +1」细调,避免小批量下逐件翻倍式的过冲
    let guard = 0;
    while (ratio > high && guard < 10000) {
      const pick = inputs
        .filter((one) => (newPrice.get(one.item) || 0) > 0)
        .sort((a, b) => (newPrice.get(a.item) || 0) - (newPrice.get(b.item) || 0))[0];
      if (!pick) break;
      pick.qty += 1;
      ratio = newValue(yields) / newValue(inputs);
      guard += 1;
      touched = true;
    }
    // 比例抬过头会跌到下限以下:从最贵的一件往回退
    guard = 0;
    while (ratio < low && guard < 10000) {
      const pick = inputs
        .filter((one) => one.qty > 1 && (newPrice.get(one.item) || 0) > 0)
        .sort((a, b) => (newPrice.get(b.item) || 0) - (newPrice.get(a.item) || 0))[0];
      if (!pick) break;
      pick.qty -= 1;
      ratio = newValue(yields) / newValue(inputs);
      guard += 1;
      touched = true;
    }
    if (touched) repaired.set(recipeKind(action), (repaired.get(recipeKind(action)) || 0) + 1);
  }
  const ratio = newValue(yields) / newValue(inputs);
  batches.push({
    code: action.code,
    kind: recipeKind(action) || action.skill,
    ratio,
    out: Math.max(...yields.map((one) => one.qty)),
    input: Math.max(...inputs.map((one) => one.qty)),
  });
}
console.log(
  `\n[4] 配方 ${recipes.length} 条:输入 ×阶均值产量,产出批量按旧金币比解,溢出抬输入;` +
    `无价跳过 ${unsolved.length} 条(RECYCLE 碎片)`,
);
console.log(
  `  抬过输入:PROCESS ${repaired.get("PROCESS") || 0} 条,SALVAGE ${repaired.get("SALVAGE") || 0} 条;` +
    `最大产出批量 ${Math.max(...batches.map((row) => row.out))},最大输入批量 ${Math.max(...batches.map((row) => row.input))}`,
);
if (DEBUG) {
  batches
    .slice()
    .sort((a, b) => b.out - a.out)
    .slice(0, 8)
    .forEach((row) => console.log(`  ${row.code}(${row.kind}) 比 ${row.ratio.toFixed(2)} 产出批量 ${row.out} 输入批量 ${row.input}`));
}
function bandReport() {
  // 与 homestead-balance.mjs [3] 同口径:工坊 SALVAGE 不查比,碎片回收查往返件数
  const shard = asList(doc.quests.exchange).find((offer) => offer.kind === "SYNTH");
  const rows = new Map([
    ["PROCESS", []],
    ["SALVAGE", []],
  ]);
  /** 整数件数能否把比值调进带内:单件价值步长过大时(1→2 就翻倍)根本做不到 */
  const reachable = (action, [low, high]) => {
    const inputs = asList(action.inputs);
    const out = newValue(asList(action.yields));
    const inNow = newValue(inputs);
    const unit = Math.min(...inputs.map((one) => newPrice.get(one.item) || Infinity));
    if (!Number.isFinite(unit) || unit <= 0) return true;
    const k = Math.ceil((out / high - inNow) / unit);
    return inNow + Math.max(0, k) * unit <= out / low;
  };
  const granular = [];
  for (const action of recipes) {
    const key = recipeKind(action);
    if (!key) continue;
    if (key === "SALVAGE") {
      if (action.require_building) continue;
      if (shard && asList(action.yields).every((row) => row.item === shard.item)) {
        const shards = asList(action.yields).reduce((sum, row) => sum + row.qty, 0);
        if (shards * shard.materials >= shard.qty) red.push(`${action.code} 可无损循环合成稀有物`);
        continue;
      }
    }
    const input = newValue(asList(action.inputs));
    if (input > 0) rows.get(key).push([action.code, newValue(asList(action.yields)) / input, action]);
  }
  for (const key of ["PROCESS", "SALVAGE"]) {
    const band = RATIO_CONF[key].band;
    const [low, high] = band;
    const list = rows.get(key);
    const bad = list.filter(([, ratio]) => ratio < low || ratio > high);
    const hard = bad.filter(([, , action]) => reachable(action, band));
    for (const [code, ratio] of bad) if (!hard.some(([c]) => c === code)) granular.push(`${code} ${ratio.toFixed(2)}`);
    console.log(
      `  ${key} 投入产出 ${low}–${high}:${list.length} 条,越界 ${bad.length}` +
        (bad.length ? `(${bad.slice(0, 6).map(([c, r]) => `${c} ${r.toFixed(2)}`).join(",")})` : "") +
        `,区间 ${Math.min(...list.map(([, r]) => r)).toFixed(2)}–${Math.max(...list.map(([, r]) => r)).toFixed(2)}`,
    );
    if (hard.length) yellow.push(`${key} 投入产出越界 ${hard.length} 条`);
  }
  if (granular.length)
    console.log(`  整数件数够不到带内(1→2 就翻倍,非数值问题):${granular.join(",")}`);
}
bandReport();

// ---------------- [5] 成本阶梯 ----------------
/**
 * 成本条目:{coins?, materials:[{item,qty}]}。
 *
 * 金币不再沿用旧表:旧表在 T7 以上已不可达(单步 4.6e9 金币 ≈ 30 万小时),且与
 * 「素材 ×5」叠加后单笔会越过 MAX_COINS。改为按本条素材的金币价值乘系数推导,
 * 使金币成本恒等于「素材工时 × k」,既随阶自然上涨又不会失控。
 */
const COIN_K = { craft: 2, steps: 0.6, tool: 0.6, building: 0.6, enhance: 0.4 };
function scaleCost(entry, nominalTier, materialMult, k) {
  const mats = asList(entry.materials);
  const nominal = Math.max(1, Math.min(9, nominalTier || 1));
  for (const one of mats) {
    const own = itemTier(one.item) || nominal;
    one.qty = Math.max(1, round(one.qty * MEAN[own] * materialMult));
  }
  const value = mats.reduce((acc, one) => acc + (newPrice.get(one.item) || 0) * one.qty, 0);
  entry.coins = Math.max(1, round(value * k));
}
function costValue(coins, mats) {
  return (coins || 0) + mats.reduce((acc, one) => acc + (newPrice.get(one.item) || 0) * one.qty, 0);
}

for (const tool of doc.tools.tools) {
  tool.steps.forEach((step, index) => scaleCost(step, Math.min(9, index + 1), MAT_MULT, COIN_K.tool));
}
for (const slot of doc.equipment.slots) {
  const tier = tierOfTop(slot.require_level);
  if (slot.craft) scaleCost(slot.craft, tier, 1, COIN_K.craft);
  asList(slot.steps).forEach((step) => scaleCost(step, tier, MAT_MULT, COIN_K.steps));
  // dismantle 是产出,保持原数量(价格本身随阶梯)
}
for (const building of doc.buildings.buildings) {
  asList(building.steps).forEach((step, index) => scaleCost(step, Math.min(9, index + 1), MAT_MULT, COIN_K.building));
}
asList(doc.enhance.levels).forEach((level, index) => {
  const tier = Math.min(9, Math.max(1, Math.ceil(((index + 1) * 9) / 20)));
  scaleCost(level, tier, MAT_MULT, COIN_K.enhance);
  // repair_cost 是修具石枚数,单价不随阶梯(该物品不出售),保持原值
});
for (const template of asList(doc.quests.templates)) {
  for (const one of asList(template.materials)) {
    const tier = itemTier(one.item) || tierOf(template.min_level || 1);
    one.qty = Math.max(1, round(one.qty * MEAN[tier]));
  }
}
for (const region of asList(doc.expeditions.regions)) {
  const tier = Math.max(1, Math.min(9, tierOfTop(region.require_level || 1)));
  if (region.fee_coins != null) region.fee_coins = Math.max(1, round(region.fee_coins * costFactor(tier)));
  for (const one of asList(region.supplies)) {
    const own = itemTier(one.item) || tier;
    one.qty = Math.max(1, round(one.qty * MEAN[own]));
  }
}

/** 采集金币/小时(该技能该阶第一个动作,按区间均值) */
function rateOf(action) {
  let value = 0;
  let items = 0;
  for (const one of asList(action.yields)) {
    const mean = (one.qty + (one.qty_max || one.qty)) / 2;
    items += mean;
    value += mean * (newPrice.get(one.item) || 0);
  }
  return { coins: (value / action.seconds) * 3600, items: (items / action.seconds) * 3600 };
}
const fallbackRate = new Map();
function gatherRate(skill, tier) {
  const action = gatherActions.find((a) => a.skill === skill && tierOf(a.level) === tier);
  if (action) return rateOf(action);
  // 加工/精炼/服务工具没有采集动作:按同阶六门采集的中位速率折算
  if (!fallbackRate.has(tier)) {
    const rates = gatherSkills
      .map((code) => gatherActions.find((a) => a.skill === code && tierOf(a.level) === tier))
      .filter(Boolean)
      .map(rateOf);
    fallbackRate.set(tier, {
      coins: rates.length ? median(rates.map((row) => row.coins)) : 0,
      items: rates.length ? median(rates.map((row) => row.items)) : 0,
    });
  }
  return fallbackRate.get(tier);
}
const gatherCoinsPerHour = (skill, tier) => gatherRate(skill, tier).coins;
/**
 * 一条成本阶梯要多少小时。金币成本按「本阶梯素材的平均单价 × k」推导,
 * 折成素材件数再加回去(coins 高是因为素材贵,不是更难攒);这样不同技能的
 * 阶梯可比,不会被素材单价差异带偏。
 */
function ladderHours(steps, skill, tier) {
  const rate = gatherRate(skill, tier);
  let coins = 0;
  let items = 0;
  let value = 0;
  for (const step of steps) {
    coins += step.coins || 0;
    for (const one of asList(step.materials)) {
      items += one.qty;
      value += (newPrice.get(one.item) || 0) * one.qty;
    }
  }
  const perItem = items > 0 ? value / items : 0;
  const coinItems = perItem > 0 ? coins / perItem : 0;
  return {
    coins,
    items,
    hours: rate.items ? (items + coinItems) / rate.items : 0,
  };
}
console.log("\n[5] 成本阶梯(金币按素材价值 ×k 推导;小时 = 素材件数÷该阶件数/小时 + 金币÷该阶金币/小时)");
const toolRows = [];
for (const tool of doc.tools.tools) {
  const ladder = ladderHours(tool.steps, tool.skill, Math.min(9, tool.steps.length));
  const first = ladderHours(tool.steps.slice(0, 1), tool.skill, 1);
  toolRows.push({ code: tool.code, ...ladder });
  if (["T_WOOD", "T_FISHING"].includes(tool.code)) {
    console.log(
      `  ${tool.code} 满阶:金币 ${ladder.coins},素材 ${ladder.items} 件,≈ ${ladder.hours.toFixed(1)}h(首阶 ${first.hours.toFixed(2)}h)`,
    );
  }
}
console.log(
  `  工具满阶小时:中位 ${median(toolRows.map((r) => r.hours)).toFixed(1)}h,` +
    `区间 ${Math.min(...toolRows.map((r) => r.hours)).toFixed(1)}–${Math.max(...toolRows.map((r) => r.hours)).toFixed(1)}h`,
);
if (DEBUG) {
  toolRows
    .slice()
    .sort((a, b) => b.hours - a.hours)
    .forEach((row) => console.log(`    ${row.code} 币${row.coins} 材${row.items} ≈${row.hours.toFixed(1)}h`));
}
const yard = doc.buildings.buildings.find((b) => b.code === "LUMBER_YARD");
const yardLadder = ladderHours(yard.steps, yard.skill, 9);
console.log(
  `  木料场 10 级:金币 ${yard.steps.map((step) => step.coins).join("/")}(合计 ${yardLadder.coins}),素材 ${yardLadder.items} 件 ≈ ${yardLadder.hours.toFixed(1)}h(T9 计)`,
);
const buildingRows = doc.buildings.buildings
  .filter((b) => b.skill && gatherSkills.includes(b.skill))
  .map((b) => ladderHours(b.steps, b.skill, 9));
console.log(
  `  工坊满级小时(T9 计):中位 ${median(buildingRows.map((r) => r.hours)).toFixed(1)}h`,
);
console.log(
  `  强化 +20 金币:${asList(doc.enhance.levels)
    .map((level) => level.coins)
    .join("/")}`,
);
const gearByTier = new Map();
for (const slot of doc.equipment.slots) {
  if (!slot.craft) continue;
  const tier = Math.max(1, Math.min(9, tierOfTop(slot.require_level)));
  if (!gearByTier.has(tier)) gearByTier.set(tier, []);
  const craftValue = costValue(slot.craft.coins, asList(slot.craft.materials));
  const stepsValue = costValue(
    asList(slot.steps).reduce((acc, step) => acc + step.coins, 0),
    asList(slot.steps).flatMap((step) => asList(step.materials)),
  );
  gearByTier.get(tier).push({ craftValue, stepsValue });
}
const gearSuggest = [];
for (const tier of [...gearByTier.keys()].sort((a, b) => a - b)) {
  const rows = gearByTier.get(tier);
  const craft = median(rows.map((row) => row.craftValue));
  const steps = median(rows.map((row) => row.stepsValue));
  gearSuggest.push(round(craft * 0.6));
  console.log(
    `  装备 T${tier}:制造中位 ${round(craft)} 金币,升满中位 ${round(steps)} 金币(建议 BASE_COINS=${round(craft * 0.6)})`,
  );
}
console.log(`  建议 HomesteadGearValue.BASE_COINS = [${gearSuggest.join(", ")}]`);

// ---------------- [6] 结构校验 ----------------
const usedItems = new Set();
for (const action of allActions) {
  for (const one of [...asList(action.inputs), ...asList(action.yields), ...asList(action.byproduct)])
    usedItems.add(one.item);
}
const missing = [...usedItems].filter((code) => !itemMap.has(code));
if (missing.length) red.push(`动作引用未知物品 ${missing.slice(0, 5).join(",")}`);
const badRange = [...rangeOf].filter(([, [low, high]]) => low < 1 || high < low);
if (badRange.length) red.push(`区间非法 ${badRange.slice(0, 3).map(([c]) => c).join(",")}`);
const maxCoin = Math.max(
  ...doc.tools.tools.flatMap((tool) => tool.steps.map((s) => s.coins || 0)),
  ...doc.buildings.buildings.flatMap((b) => b.steps.map((s) => s.coins || 0)),
  ...doc.equipment.slots.flatMap((slot) => [
    slot.craft?.coins || 0,
    ...asList(slot.steps).map((s) => s.coins || 0),
  ]),
  ...asList(doc.enhance.levels).map((l) => l.coins || 0),
);
if (maxCoin > 1e12) red.push(`单笔金币 ${maxCoin} 超过 MAX_COINS`);

// ---------------- 写回 ----------------
if (APPLY) {
  const write = (name, text) => writeFileSync(join(CONTENT, `${name}.json`), text);
  for (const name of FILES) {
    if (name === "zones") continue;
    const next = { ...doc[name], _rebalance: 1 };
    const text = JSON.stringify(next, null, 2) + "\n";
    const crlf = raw[name].includes("\r\n");
    write(name, crlf ? text.replace(/\n/g, "\r\n") : text);
  }
  // zones.json 是手写排版(一行一个对象、每 9 行空行),用同款序列化器写回
  const zoneText = serializeZones(doc.zones);
  write("zones", zoneText.replace(/\n/g, raw.zones.includes("\r\n") ? "\r\n" : "\n"));
  console.log(`\n[写回] ${FILES.length} 个文件已更新`);
}

/** zones.json 手写排版:一行一个对象、嵌套数组也用空格内联、每 9 条空一行 */
function serializeZones(zoneDoc, withMarker = true) {
  const inline = (value) => {
    if (Array.isArray(value)) return `[ ${value.map(inline).join(", ")} ]`;
    if (value && typeof value === "object") {
      return `{ ${Object.entries(value)
        .map(([key, val]) => `"${key}": ${inline(val)}`)
        .join(", ")} }`;
    }
    return JSON.stringify(value);
  };
  const block = (list) =>
    list.map((row, index) => `    ${inline(row)}${index === list.length - 1 ? "" : ","}${(index + 1) % 9 === 0 && index !== list.length - 1 ? "\n" : ""}`).join("\n");
  const lines = ["{"];
  lines.push(`  "_comment": ${JSON.stringify(zoneDoc._comment)},`);
  if (withMarker) lines.push(`  "_rebalance": 1,`);
  for (const [key, list] of [
    ["items", zoneDoc.items],
    ["gather_actions", zoneDoc.gather_actions],
    ["processing", zoneDoc.processing],
    ["zones", zoneDoc.zones],
  ]) {
    lines.push(`  "${key}": [`);
    lines.push(block(list));
    lines.push(key === "zones" ? "  ]" : "  ],");
  }
  lines.push("}");
  return lines.join("\n") + "\n";
}

// 手写排版的序列化器必须与既有文件逐字节一致,否则写回会整文件重排
if (!doc.zones._rebalance) {
  const pristine = JSON.parse(raw.zones);
  if (raw.zones.replace(/\r\n/g, "\n") !== serializeZones(pristine, false)) {
    red.push("zones.json 手写排版序列化与原文不一致,拒绝写回");
  }
}

console.log("\n[结论]");
for (const line of red) console.log(`  红线 ${line}`);
for (const line of yellow) console.log(`  黄线 ${line}`);
if (!red.length && !yellow.length) console.log("  全部通过");
if (red.length) process.exit(1);
