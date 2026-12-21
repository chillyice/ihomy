#!/usr/bin/env node
/**
 * 小院慢生活平衡回归。内容报表只读 JSON，任务经济与七维报表使用 JDK 21 运行服务端规则。均不连库。
 *
 * 用法(仓库根目录):
 *   node scripts/homestead-balance.mjs           # 四段报表 + 校验,违规退出码 1
 *   node scripts/homestead-balance.mjs --table   # 只看第 1 段(内容 vs §5 时间表)
 *   node scripts/homestead-balance.mjs --quests  # 任务目录与 14 天实际发榜、礼包和宝箱收益
 *   node scripts/homestead-balance.mjs --professions  # 只看七维成长、迁移与九图通关率
 *   node scripts/homestead-balance.mjs --content      # 只跑内容报表,不起 JDK(改数值时最快)
 *   node scripts/homestead-pace.mjs                # 现行生活技能成长与工期
 *   node scripts/homestead-balance.mjs --gathering    # 现行采集直售、满级成本和工期，不起 JDK
 *
 * 校验与报表(口径见 docs/设计想法/功能/小院慢生活-内容扩展计划.md):
 *   [1] 档位时间表:每门技能每个档的 秒/经验 与 §5 表的偏差 ≤5%
 *   [2] 时间账:16 门计时技能到 70、专精一门 70→100(T9)、100→150 的天数(最优玩法 2.25×)
 *   [3] 净收益:采集 Σ(均值产量×卖价)÷耗时、加工 (产出−投入)÷耗时,按档打印,不达标只报黄
 *  [3a] 现行采集取 production-v2.json，1–4、6、7 的工作部分保留 actions.json 历史口径
 *   [4] 稀有期望时长:按 items.json 的 expected_hours 与动作耗时反算的 ppm,
 *       逐件核对 2h / 12h / 300h(§7.2),偏差 >10% 报红
 *   [5] 战斗:敌人强度随地图递增、逐怪弱点与抗性、修具石掉率
 *       与 35% / 50% / 首领必掉 3 一致(偏差 <1%)、探险每趟 2–4 / 5–8 枚
 *   [6] 任务:每档奖励系数(= 净产出百分比,目标 ≤15%)、凭证收支、兑换类型与访客池合法
 *   [7] 生产链:按阶推算素材闭包、工坊混用配方数、全部物品用途和怪物素材双用途
 *   [8] 七维成长、九图三档收益、强化逐级通关与控制/触发器实战对照(JDK 跑服务端规则)
 *   [9] 九档战斗装备:家族齐全、每件 4–6 项属性、取值与生成器口径一致、单件战力随档递增
 *  [10] 保留工具/装备/建筑/强化的旧素材倍率校验，铜钱工时用现行 T9 采集估算，工期按场地表累计
 *
 * 退出码:0 全绿;1 有红线(档位表偏差 >5%、稀有期望偏差 >10%、战斗模拟偏差 >1%);2 读内容失败。
 */
import { spawnSync } from "node:child_process";
import { readFileSync } from "node:fs";
import { dirname, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";
import { mapPowers } from "./homestead-combat-content.mjs";
import { workSeconds } from "./homestead-pace-rules.mjs";
import { LEVELS as GEAR_LEVELS, gearStatValue } from "./homestead-gear-content.mjs";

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

const onlyTable = process.argv.includes("--table");
const onlyProfessions = process.argv.includes("--professions");
const onlyContent = process.argv.includes("--content");

function read(name) {
  return JSON.parse(readFileSync(join(CONTENT, name), "utf8"));
}

const skillsDoc = read("skills.json");
const actions = read("actions.json").actions;
/** 战斗动作自第三轮重规划起独立在 monsters.json(结构同动作,不绑生活技能),战斗/可达性都要带上 */
const monsters = read("monsters.json").monsters;
const items = read("items.json").items;

/** §5 时间表(唯一权威):档 → [采集 秒/经验, 加工 秒/经验, 战斗 秒/经验, 精炼 秒/经验] */
const BAND_TABLE = {
  1: [3, 6, 5, 8, 8, 24, 10, 27],
  13: [5, 13, 8, 17, 12, 47, 15, 53],
  25: [8, 27, 12, 33, 18, 92, 22, 101],
  37: [11, 46, 16, 54, 24, 151, 30, 171],
  50: [15, 75, 22, 88, 32, 240, 40, 270],
  62: [19, 114, 28, 134, 40, 360, 52, 421],
  75: [24, 168, 35, 196, 50, 525, 66, 624],
  88: [30, 240, 44, 282, 62, 744, 82, 886],
  100: [36, 338, 54, 406, 76, 1072, 100, 1270],
  120: [44, 462, 66, 554, 92, 1449, 120, 1704],
  140: [52, 624, 78, 748, 108, 1944, 140, 2268],
};
/** W(工坊动作):B7 档时间 + 场地 5 级 */
const BAND_TABLE_W = [20, 150, 30, 180, 60, 700, 60, 700];
/** 技能类 → §5 表里那一对的起始下标 */
const BAND_COLUMN = { GATHER: 0, PROCESS: 2, COMBAT: 4, REFINE: 6, SERVICE: 6 };

const ITEM = new Map(items.map((item) => [item.code, item]));
const skillKind = new Map(
  skillsDoc.skills.map((skill) => [skill.code, skill.kind]),
);
const xpToNext = skillsDoc.xp_to_next;
const MAX_LEVEL = skillsDoc.max_level;

const red = [];
const yellow = [];

// ---------------- [1] 档位时间表 ----------------
function bandOf(action) {
  return action.require_building || action.requireBuilding ? "W" : action.level;
}

// 在用加工技能的 37 级配方和后期精修单列经验预算，保证延长工期后换档时薪递增。
function baseXp(action, standard) {
  const skill = action.skill;
  if (skill === "ALCHEMY" || skill === "SMITH") {
    if (action.level === 37) return 177;
    if (action.level === 120) return 1912;
    if (action.level === 140) return 2766;
  }
  if (skill === "CRAFT" || skill === "SEWING") {
    if (action.level === 37) return 59;
    if (action.level === 120) return 622;
    if (action.level === 140) return 915;
  }
  return standard;
}

function checkBandTable() {
  console.log("\n[1] 旧工作表档位时间与精修经验基准(±5%)");
  let rows = 0;
  // 怪物没有生活技能,固定按战斗栏核对(第三轮重规划后战斗动作只在 monsters.json)
  for (const action of [...actions, ...monsters]) {
    const band = bandOf(action);
    const kind = action.skill ? skillKind.get(action.skill) || "GATHER" : "COMBAT";
    const idx = BAND_COLUMN[kind];
    if (idx === undefined) {
      red.push(`动作 ${action.code} 的技能类 ${kind} 没有对应的 §5 栏位`);
      continue;
    }
    const expected = band === "W" ? BAND_TABLE_W : BAND_TABLE[band];
    if (!expected) {
      red.push(`动作 ${action.code} 的档位 ${band} 不在 §5 表内`);
      continue;
    }
    rows += 1;
    for (const [label, actual, want] of [
      ["秒", action.seconds, expected[idx]],
      ["经验", action.xp, baseXp(action, expected[idx + 1])],
    ]) {
      const dev = Math.abs(actual - want) / want;
      if (dev > 0.05) {
        red.push(
          `动作 ${action.code}(${action.skill || "MONSTER"} ${band}) ${label} ${actual} ≠ §5 ${want}(偏差 ${(dev * 100).toFixed(1)}%)`,
        );
      }
    }
  }
  console.log(
    `  核对 ${rows} 条动作,${red.length ? red.length + " 条红线" : "全部通过"}`,
  );
}

// ---------------- [2] 时间账 ----------------
/** 最优玩法折算:中期成型装备约 +50% 速 +50% 经验 ≈ 2.25× 等效效率 */
const OPTIMAL = 2.25;
const median = (list) => {
  const sorted = [...list].sort((a, b) => a - b);
  const mid = Math.floor(sorted.length / 2);
  return sorted.length % 2 ? sorted[mid] : (sorted[mid - 1] + sorted[mid]) / 2;
};
// 生活等级增加每次期望完成数，计算方式与 HomesteadEngine.levelEfficiencyBp 一致。
function throughputAt(level, job, mastery = true) {
  if (job.battle) return 1;
  const bonus = mastery ? Math.min(Math.max(0, level - job.level), 100) : 0;
  return 1 + Math.min(400, Math.max(0, level - 1) + bonus) / 100;
}

/** 单门技能到 targetLevel 的小时数;mastery=true 时叠加 §4.5 门槛以上等级效率 */
function timeToLevel(skillCode, targetLevel, mastery) {
  const list = actions
    .filter((action) => action.skill === skillCode && !(action.require_building && action.require_building_level > 0))
    .sort((a, b) => a.level - b.level);
  let level = 1;
  let xpNow = 0;
  let ms = 0;
  while (level < targetLevel) {
    const usable =
      list.filter((action) => action.level <= level).pop() || list[0];
    const throughput = throughputAt(level, usable, mastery);
    const perMs = Math.max(1, usable.seconds * 1000);
    const need = xpToNext[level - 1] - xpNow;
    const times = Math.ceil(need / (usable.xp * throughput));
    ms += times * perMs;
    xpNow = xpNow + times * usable.xp * throughput - xpToNext[level - 1];
    level += 1;
  }
  return ms / 3600000;
}

function timeAccount() {
  console.log("\n[2] 旧工作表时间账(裸挂;最优玩法 = 中期装备 +50% 速/+50% 经验 ≈ 2.25×)");
  // 即时服务(兑换/交易/强化)没有挂机动作,按操作练级,不折成时长
  const withActions = new Set(actions.map((action) => action.skill));
  const timed = skillsDoc.skills.filter((skill) => withActions.has(skill.code));
  const rows = timed.map((skill) => {
    const h70 = timeToLevel(skill.code, 70, false);
    const h100 = timeToLevel(skill.code, 100, false);
    const h150 = timeToLevel(skill.code, 150, false);
    return { code: skill.code, kind: skill.kind, h70, dT9: h100 - h70, dMax: h150 - h100 };
  });
  for (const row of rows) {
    console.log(
      `  ${row.code.padEnd(8)} ${String(row.kind).padEnd(7)} 到 70:${row.h70.toFixed(0)}h  70→100:${row.dT9.toFixed(0)}h  100→150:${row.dMax.toFixed(0)}h`,
    );
  }
  const sum70 = rows.reduce((acc, row) => acc + row.h70, 0);
  const sumT9 = median(rows.map((row) => row.dT9));
  const sumMax = median(rows.map((row) => row.dMax));
  const d70 = sum70 / OPTIMAL / 24;
  const daysT9 = sumT9 / OPTIMAL / 24;
  const daysMax = sumMax / OPTIMAL / 24;
  console.log(
    `  ${rows.length} 门到 70:裸挂 ${sum70.toFixed(0)}h,最优 ${(sum70 / OPTIMAL).toFixed(0)}h ≈ ${d70.toFixed(0)} 天(目标 16 门一年内)`,
  );
  console.log(
    `  专精一门 70→100(T9):裸挂中位 ${sumT9.toFixed(0)}h,最优 ≈ ${daysT9.toFixed(0)} 天(目标约 4 个月);100→150:最优 ≈ ${daysMax.toFixed(0)} 天(目标约 1 年)`,
  );
  if (rows.length !== 16) red.push(`时间账应覆盖 16 门计时技能,当前 ${rows.length} 门`);
  if (d70 < 180 || d70 > 320) red.push(`16 门到 70 最优 ${d70.toFixed(0)} 天不在 180–320 天(目标 ≈249)`);
  if (daysT9 < 75 || daysT9 > 145) red.push(`专精 70→100 最优 ${daysT9.toFixed(0)} 天不在 75–145 天(目标 ≈109)`);
  if (daysMax < 270 || daysMax > 460) red.push(`100→150 最优 ${daysMax.toFixed(0)} 天不在 270–460 天(目标 ≈365)`);
}

// ---------------- [3] 净收益 ----------------
function sellPrice(code) {
  const item = ITEM.get(code);
  return item ? Number(item.sell_price) || 0 : 0;
}

/** 区间产出的估价按均值:(qty + qty_max) / 2 */
function meanQty(amount) {
  const min = Number(amount.qty) || 0;
  const max = Number(amount.qtyMax ?? amount.qty_max) || min;
  return (min + Math.max(min, max)) / 2;
}

function valueOf(amounts, sign = 1) {
  return (amounts || []).reduce(
    (acc, one) => acc + sign * sellPrice(one.item) * meanQty(one),
    0,
  );
}

function netIncome() {
  console.log("\n[3] 旧工作表净收益(铜板/小时,白板;目标见 §5.5)");
  const shardExchange = read("quests.json").exchange.find((offer) => offer.kind === "SYNTH");
  for (const skill of skillsDoc.skills) {
    // 战斗的收益要乘胜率,放 [5] 单算,这里不比
    if (skill.kind === "COMBAT") continue;
    const list = actions
      .filter((action) => action.skill === skill.code)
      .sort((a, b) => a.level - b.level);
    const line = [];
    for (const action of list) {
      const out = valueOf(action.yields);
      const inp = valueOf(action.inputs);
      const net = skill.kind === "GATHER" ? out : out - inp;
      const perHour = Math.round((net / action.seconds) * 3600);
      line.push(`${bandOf(action)}:${perHour}`);
      if (skill.kind === "PROCESS" && inp > 0) {
        const ratio = out / inp;
        if (ratio < 1.6 || ratio > 2.2)
          yellow.push(
            `${action.code} 投入产出比 ${ratio.toFixed(2)} 不在 1.6–2.2`,
          );
      }
      // 拆解必须「拆了不如留着卖」:整件回收率只到 3–9 成(工坊动作是供用品产出,不在此列)
      if (skill.code === "SALVAGE" && inp > 0 && !action.require_building) {
        // Exchange shards have no sale price. Check the round-trip quantity instead.
        if (shardExchange && action.yields.every((row) => row.item === shardExchange.item)) {
          const shards = action.yields.reduce((sum, row) => sum + row.qty, 0);
          if (shards * shardExchange.materials >= shardExchange.qty) red.push(`${action.code} 可无损循环合成稀有物`);
          continue;
        }
        const ratio = out / inp;
        if (ratio < 0.3 || ratio > 0.9)
          yellow.push(
            `${action.code} 拆解回收率 ${(ratio * 100).toFixed(0)}% 不在 30–90%`,
          );
      }
    }
    console.log(`  ${skill.code.padEnd(8)} ${line.join(" ")}`);
  }
  const gather = skillsDoc.skills.filter((skill) => skill.kind === "GATHER");
  for (const skill of gather) {
    const list = actions
      .filter((action) => action.skill === skill.code)
      .sort((a, b) => a.level - b.level);
    const first = list[0];
    const b9 = list.find((action) => action.level === 100);
    if (!first || !b9) continue;
    const r1 = valueOf(first.yields) / first.seconds;
    const r9 = valueOf(b9.yields) / b9.seconds;
    // 卖价阶梯 1.7^(t-1) × 区间均值后,B9/B1 的净收益比应落在千级
    if (r9 / r1 < 800 || r9 / r1 > 2000)
      yellow.push(
        `${skill.code} B9/B1 净收益比 ${(r9 / r1).toFixed(0)} 不在 800–2000`,
      );
  }
}

// ---------------- [3a] 现行采集 ----------------
// 玩家可以留在熟练的旧配方。比较同一个人解锁当天的最佳时薪，避免长工期让新档失去价值。
function productionExperience() {
  const groups = Map.groupBy(read("production-v2.json").actions, (job) => job.skill);
  let checks = 0;
  let smallest = Infinity;
  for (const [skill, list] of groups) {
    const levels = [...new Set(list.map((job) => job.level))].sort((a, b) => a - b);
    for (const level of levels.slice(1)) {
      const rate = (job) => job.xp * throughputAt(level, job) / workSeconds(job.seconds, job.level);
      const old = Math.max(...list.filter((job) => job.level < level).map(rate));
      const next = Math.max(...list.filter((job) => job.level === level).map(rate));
      if (!(next > old && old > 0)) red.push(`${skill} ${level} 级新档经验时薪未超过旧档`);
      smallest = Math.min(smallest, next / old - 1);
      checks++;
    }
  }
  console.log(`\n[3b] 现行采集与加工 ${groups.size} 门，共 ${checks} 次换档，最佳经验时薪最低提升 ${(100 * smallest).toFixed(2)}%`);
}

function gatheringIncome() {
  const production = read("production-v2.json");
  const prices = new Map(
    [...items, ...read("zones.json").items, ...production.items].map(item => [item.code, item.sell_price]),
  );
  const jobs = production.actions.filter(job => job.code.startsWith("G2_"));
  const skillJobs = skillsDoc.skills
    .filter(skill => skill.kind === "GATHER")
    .map(skill => jobs.filter(job => job.skill === skill.code));
  const isAll = job => job.code.endsWith("_ALL");
  const income = (job, level) => {
    const value = job.yields.reduce((sum, output) => {
      const price = prices.get(output.item);
      if (!(price > 0)) throw new Error(`${job.code} 缺少直售价 ${output.item}`);
      return sum + meanQty(output) * price;
    }, 0);
    // HomesteadEngine 对一起采集的每种材料独立掷 1/n，期望相加后等于总价除以 n。
    const expected = isAll(job) ? value / job.yields.length : value;
    return expected * throughputAt(level, job) * 3600 / workSeconds(job.seconds, job.level);
  };
  const range = rates => `${Math.round(Math.min(...rates))}–${Math.round(Math.max(...rates))}`;

  console.log(`\n[3a] 现行采集 ${jobs.length} 项（解锁等级直售铜钱/小时，含分档工期和等级效率，不计装备、增益及稀有）`);
  let t9Rate;
  for (const level of Object.keys(BAND_TABLE).map(Number)) {
    const directed = [];
    const together = [];
    const improvements = [];
    const best = [];
    for (const list of skillJobs) {
      const tier = list.filter(job => job.level === level);
      const single = tier.filter(job => !isAll(job));
      const all = tier.filter(isAll);
      const mastery = level > 100;
      if (single.length !== (mastery ? 1 : 3) || all.length !== (mastery ? 0 : 1)) {
        throw new Error(`${list[0]?.skill} ${level} 级采集工作数量异常`);
      }
      const rates = single.map(job => income(job, level));
      directed.push(...rates);
      best.push(Math.max(...rates));
      together.push(...all.map(job => income(job, level)));
      if (mastery) {
        // 新旧两档均用当前玩家等级重算，避免把升级本身的效率算进精修提升。
        const earlier = list.filter(job => job.level < level);
        const previous = Math.max(...earlier.map(job => income(job, level)));
        improvements.push((rates[0] / previous - 1) * 100);
        if (rates[0] <= previous) red.push(`${single[0].code} 直售时薪未超过同等级下的旧工作`);
      }
    }
    const detail = together.length
      ? `定向 ${range(directed)}（${(Math.max(...directed) / Math.min(...directed)).toFixed(2)} 倍）  一起采集 ${range(together)}`
      : `精修 ${range(directed)}  相对各门此前最优时薪最低提升 ${Math.min(...improvements).toFixed(2)}%`;
    console.log(`  ${String(level).padStart(3)} 级  ${detail}`);
    if (level === 100) t9Rate = median(best);
  }
  if (!(t9Rate > 0)) throw new Error("缺少 T9 采集时薪");
  return t9Rate;
}

// ---------------- [10] 成本阶梯 ----------------
/** 历史迁移表的素材倍率只作对照，不用于现行时薪。 */
function materialsValue(entries) {
  return entries.reduce(
    (acc, one) => acc + sellPrice(one.item) * (Number(one.qty) || 0),
    0,
  );
}

function checkCoinK(label, rows, k) {
  let checked = 0;
  for (const row of rows) {
    const value = materialsValue(row.entry.materials || []);
    if (!value) continue;
    checked += 1;
    const ratio = (Number(row.entry.coins) || 0) / value;
    if (Math.abs(ratio - k) > Math.max(0.01, k * 0.02)) {
      yellow.push(`${label} ${row.name} 金币/素材价值 ${ratio.toFixed(2)} ≠ ${k}`);
    }
  }
  return checked;
}

function checkCostRatios(toolsDoc, buildings, levels) {
  const slots = read("equipment.json").slots;
  const toolRows = toolsDoc.flatMap((tool) =>
    tool.steps.map((entry, index) => ({ entry, name: `${tool.code} +${index + 1}` })),
  );
  const gearRows = slots.flatMap((slot) =>
    slot.steps.map((entry, index) => ({ entry, name: `${slot.code} +${index + 1}` })),
  );
  const buildingRows = buildings.flatMap((site) =>
    site.steps.map((entry, index) => ({ entry, name: `${site.code} ${index + 1} 级` })),
  );
  const enhanceRows = levels.map((entry, index) => ({ entry, name: `+${index + 1}` }));
  for (const [label, rows, k] of [
    ["工具", toolRows, 0.6],
    ["装备升级", gearRows, 0.6],
    ["建筑", buildingRows, 0.6],
    ["强化", enhanceRows, 0.4],
  ]) {
    const checked = checkCoinK(label, rows, k);
    console.log(`  ${label.padEnd(4)} ${rows.length} 步,核对 ${checked} 步金币 = 素材价值 × ${k}`);
  }
  const craftRows = slots.filter((slot) => slot.craft).map((slot) => ({ entry: slot.craft, name: slot.code }));
  checkCoinK("装备制造", craftRows, 2);
}

function costLadder(t9Rate, hoursOnly = false) {
  console.log("\n[10] 成本阶梯（铜钱与工期分算，不含备料时间）");
  const toolsDoc = read("tools.json").tools;
  const { buildings, schedule } = read("buildings.json");
  const levels = read("enhance.json").levels;
  if (!hoursOnly) checkCostRatios(toolsDoc, buildings, levels);

  console.log(`  折算基准 100 级各门 T9 最优定向直售时薪中位 ${Math.round(t9Rate)} 铜钱`);
  const sumCoins = steps => steps.reduce((sum, step) => sum + step.coins, 0);
  const sites = buildings.filter(site => site.max_level === 10);
  const professions = new Set(read("professions.json").map(skill => skill.code));
  const combat = sites.filter(site => professions.has(site.skill));
  for (const [label, coins] of [
    [`升满工具（${toolsDoc[0].steps.length} 步）中位`, median(toolsDoc.map(tool => sumCoins(tool.steps)))],
    [`升满建筑（${sites.length} 座十级场地）中位`, median(sites.map(site => sumCoins(site.steps)))],
    [`战斗场地（${combat.length} 座）升满合计`, sumCoins(combat.flatMap(site => site.steps))],
    ["强化 +0→+20 单件合计", sumCoins(levels)],
  ]) {
    const hours = coins / t9Rate;
    console.log(`  ${label} ${Math.round(coins)} 铜钱 ≈ ${hours.toFixed(2)}h`);
    if (hours > 500) yellow.push(`${label}需要 ${hours.toFixed(0)}h 直售收入，超出 500h`);
  }
  const days = schedule.map(step => step.planningDays + step.buildingDays);
  const cumulative = level => days.slice(0, level).reduce((sum, day) => sum + day, 0);
  console.log(`  单座连续工期 ${days.join("/")} 天，升至 4/8/10 级累计 ${[4, 8, 10].map(cumulative).join("/")} 天`);
}

// ---------------- [4] 稀有期望时长 ----------------
/**
 * actions.json / monsters.json 只登记稀有 code(不写百分比),装载器按
 * chancePpm = round(1e6 × actionMs / (3.6e6 × expectedHours)) 反算;
 * 这里用同一公式复算一遍,并核对 expected_hours 与三档目标(2/12/300)一致。
 */
function rareHours() {
  console.log("\n[4] 旧工作表稀有期望时长(§7.2:2h / 12h / 300h,±10%)");
  const TARGET = { RARE: 2, EPIC: 12, LEGEND: 300 };
  let count = 0;
  // 怪物稀有同样按动作口径反算(碎片走显式 ppm,不走 expected_hours)
  for (const action of [...actions, ...monsters]) {
    const ms = action.seconds * 1000;
    for (const rare of action.rares || []) {
      const item = ITEM.get(rare.item);
      if (!item) {
        red.push(`动作 ${action.code} 引用了不存在的稀有 ${rare.item}`);
        continue;
      }
      if (rare.chancePpm > 0 && !item.expected_hours) {
        if (rare.chancePpm >= 10000) red.push(action.code + " 的专属碎片概率超过 1%");
        continue;
      }
      const want = Number(item.expected_hours) || TARGET[item.rarity] || 0;
      if (!want) {
        red.push(`稀有 ${rare.item} 没有 expected_hours,也没法按 rarity 定档`);
        continue;
      }
      count += 1;
      const target = TARGET[item.rarity];
      const ppm = Math.max(1, Math.round(ms / (3.6 * want)));
      const hours = ms / (3.6 * ppm);
      const dev = Math.abs(hours - want) / want;
      const flags = [];
      if (dev > 0.1) flags.push("红线");
      if (target && Math.abs(want - target) / target > 0.1)
        flags.push(`目标应为 ${target}h`);
      if (Number(action.level) < (Number(item.min_level) || 0))
        flags.push("动作等级低于稀有 min_level");
      if (flags.length) {
        red.push(
          `动作 ${action.code} 的稀有 ${rare.item} 期望 ${hours.toFixed(2)}h ≠ ${want}h(${flags.join(";")})`,
        );
      }
      console.log(
        `  ${action.code.padEnd(16)} ${rare.item.padEnd(16)} ${String(item.rarity).padEnd(6)} ${hours.toFixed(2)}h / 目标 ${want}h${flags.length ? "  ← " + flags.join(";") : ""}`,
      );
    }
  }
  if (!count) yellow.push("没有任何稀有掷点可核对(检查 actions.json 的 rares)");
}

// ---------------- [5] 战斗 ----------------
/** 与 HomesteadEngine 同口径的常量(改引擎这三个必须同步改这里) */
const BP = 10000;
/** 修具石:普通 35%×1、精英 50%×2、首领必掉 3(档位未知按普通算) */
const STONE_RULE = {
  NORMAL: { chanceBp: 3500, qty: 1 },
  ELITE: { chanceBp: 5000, qty: 2 },
  BOSS: { chanceBp: BP, qty: 3 },
};
const DRAWS = 10000;
/** 单轮 1 万次的采样噪声约 0.5%(2σ 就超 1%),所以跑 5 个固定种子取均值判定 */
const SEED_ROUNDS = 5;

/** 5 轮各 1 万次模拟后取均值,同时带回单轮区间 */
function simulateMean(runOnce) {
  const values = [];
  for (let i = 0; i < SEED_ROUNDS; i += 1) {
    values.push(runOnce(0x51ed + i * 0x9e37));
  }
  const mean = values.reduce((acc, one) => acc + one, 0) / values.length;
  return {
    mean: Math.round(mean),
    min: Math.min(...values),
    max: Math.max(...values),
    rounds: values,
  };
}

/** 确定性伪随机(mulberry32):模拟只用它,不用 Math.random,保证脚本可复现 */
function makeRand(seed) {
  let a = seed >>> 0;
  return () => {
    a = (a + 0x6d2b79f5) >>> 0;
    let t = a;
    t = Math.imul(t ^ (t >>> 15), t | 1);
    t ^= t + Math.imul(t ^ (t >>> 7), t | 61);
    return (t ^ (t >>> 14)) >>> 0;
  };
}

function simulateStoneBp(kind, draws, seed) {
  const rule = STONE_RULE[kind] || STONE_RULE.NORMAL;
  const rand = makeRand(seed);
  let drops = 0;
  for (let i = 0; i < draws; i++) {
    const roll = rand() % BP;
    const qty = kind === "BOSS" ? rule.qty : roll < rule.chanceBp ? rule.qty : 0;
    if (qty > 0) drops += 1;
  }
  return Math.round((drops * BP) / draws);
}

function pct(bp) {
  return (bp / 100).toFixed(1) + "%";
}

function battleReport() {
  console.log(`\n[5] 战斗工作对照与修具石掉率`);

  // 5.1 战力按九张地图和同图出场位置递增。生产材料等级仍按旧档位分配。
  const powerByCode = new Map(monsters.map(m => [m.code, m.battle?.power]));
  let previous = [];
  for (const [region, targets] of Object.entries(mapPowers)) {
    const row = Object.keys(targets).map(code => powerByCode.get(code));
    if (!row.every((value, i) => value > (row[i - 1] ?? 0) && value > (previous[i] ?? 0))) {
      red.push(`敌人战力未递增 ${region} ${row.join(",")}`);
    }
    for (const [code, expected] of Object.entries(targets)) {
      if (powerByCode.get(code) !== expected) red.push(`怪物 ${code} 战力应为 ${expected}`);
    }
    console.log(`  ${region} ${row.join(" → ")}`);
    previous = row;
  }
  const badGuards = monsters.filter((monster) => {
    const { weak, tough } = monster.battle || {};
    return !weak?.length || !tough?.length || new Set([...weak, ...tough]).size !== 4;
  });
  console.log(`  怪物 ${monsters.length} 只 · 弱点与抗性异常 ${badGuards.length} 只`);
  for (const monster of badGuards) red.push(monster.code + " 缺少独立的弱点与抗性");

  // 5.3 修具石掉率 vs 模拟
  console.log(
    `  修具石掉率 vs 模拟(${SEED_ROUNDS} × ${DRAWS} 次取均值):`,
  );
  let worstStone = 0;
  for (const kind of ["NORMAL", "ELITE", "BOSS"]) {
    const rule = STONE_RULE[kind];
    const sim = simulateMean((seed) =>
      simulateStoneBp(kind, DRAWS, seed + kind.charCodeAt(0)),
    );
    const diff = Math.abs(sim.mean - rule.chanceBp);
    worstStone = Math.max(worstStone, diff);
    console.log(
      `    ${kind.padEnd(6)} 期望 ${pct(rule.chanceBp).padStart(6)} 模拟 ${pct(sim.mean).padStart(6)}(单轮 ${pct(sim.min)}–${pct(sim.max)}) ×${rule.qty} 枚 · 偏差 ${(diff / 100).toFixed(2)}%`,
    );
    if (diff > 100) {
      red.push(
        `${kind} 修具石掉率模拟 ${pct(sim.mean)} 偏离期望 ${pct(rule.chanceBp)}(偏差 ${(diff / 100).toFixed(2)}% > 1%)`,
      );
    }
  }

  // 5.4 每小时的修具石期望(按满胜计,乘胜率即是实际值;小怪按档取均值)
  console.log("  修具石期望(枚/小时,满胜·按档取小怪均值):");
  const stoneByLevel = new Map();
  for (const monster of monsters.filter((row) => row.battle?.kind !== "BOSS")) {
    const rule = STONE_RULE[monster.battle.kind] || STONE_RULE.NORMAL;
    const perHour = (rule.chanceBp / BP) * rule.qty * (3600 / monster.seconds);
    stoneByLevel.set(monster.level, [...(stoneByLevel.get(monster.level) || []), perHour]);
  }
  const stoneLine = [...stoneByLevel.entries()]
    .sort((a, b) => a[0] - b[0])
    .map(([level, list]) => `L${level}:${(list.reduce((sum, value) => sum + value, 0) / list.length).toFixed(2)}`);
  console.log(`    ${stoneLine.join(" ")}`);

  // 5.5 探险每趟固定修具石(低区 2–4、50 级以上 5–8)
  const regions = read("expeditions.json").regions;
  console.log("  探险每趟修具石:");
  for (const region of regions) {
    const deep = (Number(region.require_level) || 0) >= 50;
    const low = deep ? 5 : 2;
    const high = deep ? 8 : 4;
    console.log(
      `    ${region.code.padEnd(14)} 需 ${String(region.require_level).padStart(3)} 级 · ${low}–${high} 枚${deep ? "" : "  ← 低区"}`,
    );
    if (low < 2 || high > 8) {
      red.push(`探险 ${region.code} 的修具石区间 ${low}–${high} 越出 2–4 / 5–8`);
    }
  }

  if (worstStone > 100) {
    console.log(
      `  ← 修具石最大偏差  ${(worstStone / 100).toFixed(2)}%`,
    );
  }
}

// ---------------- [6] 任务板与经济 ----------------
function questReport() {
  const quests = read("quests.json");
  const board = quests.board;
  console.log("\n[6] 任务板与经济(工作收益按旧工作表估算，奖励系数即「净产出的百分之几」,与动作档位无关)");

  console.log(
    `  板面 ${board.max_tasks} 格 · ${board.spawn_steps.join("/")} 小时发榜 · 并行 ${board.parallel_base}→5 · 屏蔽牌 ${board.block_costs.join("/")} 凭证`,
  );
  const epic = [0, 2, 5, 8, 10].map((lv) => {
    const level = Math.min(10, Math.max(0, lv));
    const bp =
      board.epic_bp_base +
      ((board.epic_bp_max - board.epic_bp_base) * level) / 10;
    return `${lv}级 ${(bp / 100).toFixed(1)}%`;
  });
  console.log(`  EPIC 权重:${epic.join(" / ")}`);

  const KIND_POOL = {
    DELIVER: ["GATHER", "PROCESS"],
    PRACTICE: ["GATHER", "PROCESS"],
    HUNT: ["COMBAT"],
    REFINE: ["REFINE"],
  };
  const netPerHour = (action) =>
    ((valueOf(action.yields) + valueOf(action.inputs, -1)) * 3600) /
    Math.max(1, action.seconds);
  const pickAction = (template) => {
    const kinds = KIND_POOL[template.type] || [];
    // HUNT 模板代表怪在 monsters.json(战斗动作不绑生活技能)
    const pool = template.type === "HUNT"
      ? monsters
      : actions.filter((action) => kinds.includes(skillKind.get(action.skill)));
    const under = pool.filter((action) => action.level <= Math.max(1, template.min_level));
    const list = (under.length ? under : pool).sort((a, b) => a.level - b.level);
    // 与 QuestBoard 同口径:净产出不为正的档不进任务池(拆解类动作要付材料)
    for (let i = list.length - 1; i >= 0; i -= 1) {
      if (netPerHour(list[i]) > 0) return list[i];
    }
    return null;
  };

  let worstRewardBp = 0;
  for (const template of quests.templates) {
    const action = pickAction(template);
    if (!action) {
      red.push(`任务模板 ${template.code} 找不到可代表 ${template.type} 的动作`);
      continue;
    }
    const net = netPerHour(action);
    if (net <= 0) {
      red.push(`任务模板 ${template.code} 的代表动作 ${action.code} 净产出不为正`);
      continue;
    }
    const coinsPerHour = (net * template.reward_bp) / BP;
    const tokensPerHour = (template.tokens * 60) / template.minutes;
    worstRewardBp = Math.max(worstRewardBp, template.reward_bp);
    console.log(
      `  ${template.code.padEnd(18)} ${template.type.padEnd(9)}${template.rarity.padEnd(6)} ${String(template.minutes).padStart(3)} 分 · ` +
        `动作 ${action.code.padEnd(14)} 净 ${net.toFixed(0).padStart(5)}/h 奖励 ${coinsPerHour.toFixed(0).padStart(5)}/h(${(template.reward_bp / 100).toFixed(0)}%) 凭证 ${tokensPerHour.toFixed(1)}/h`,
    );
  }
  // 三格同动作会短时叠加到 3 倍,但板面随机 + 目标量小,周均按单档系数看
  if (worstRewardBp > 1500) {
    red.push(
      `任务奖励系数上限 ${(worstRewardBp / 100).toFixed(1)}% > 15%(周均口径,三格并行会短时叠加)`,
    );
  }

  for (const entry of quests.exchange) {
    if (!["GEAR", "ITEM", "PACK", "SYNTH", "UPGRADE"].includes(entry.kind)) {
      red.push(`兑换项 ${entry.code} 的类型 ${entry.kind} 未开通`);
    }
  }
  const pool = new Set(quests.visitor.pool);
  for (const code of pool) {
    if (!ITEM.has(code)) red.push(`访客赠礼池引用了不存在的物品 ${code}`);
  }
  console.log(
    `  访客:每日 ${quests.visitor.min}–${quests.visitor.max} 件,池 ${pool.size} 种;三件套奖励 +${(board.reward_set_bonus_bp / 100).toFixed(1)}%`,
  );
}

// Earliest production tier, including transitive ingredients and alternative recipes.
function recipeAccess() {
  const reached = new Map();
  const levels = Object.keys(BAND_TABLE).map(Number).filter(level => level <= 100);
  console.log("\n[7] 旧工作表生产链可达性（含工作稀有产出）");
  for (const [index] of levels.entries()) {
    const tier = index + 1;
    const work = actions.filter(action => action.level < (levels[index + 1] ?? Infinity));
    // 怪物同样进素材闭包:本档能打的怪掉落的战利品是装备/生活配方的来源
    const fight = monsters.filter(monster => monster.level < (levels[index + 1] ?? Infinity));
    const hasInputs = action => (action.inputs || []).every(m => reached.has(m.item));
    let previous;
    do {
      previous = reached.size;
      for (const action of [...work, ...fight].filter(hasInputs)) {
        for (const m of [...action.yields, ...(action.rares || [])]) {
          if (!reached.has(m.item)) reached.set(m.item, tier);
        }
      }
    } while (previous !== reached.size);
    for (const action of work.filter(action => action.level >= levels[index])) {
      if (action.skill === "SALVAGE" && action.code.startsWith("RECYCLE_")) continue;
      for (const m of action.inputs || []) {
        if (!reached.has(m.item)) red.push(`T${tier} ${action.code} 缺少可达来源 ${m.item}`);
      }
    }
    for (const monster of fight.filter(monster => monster.level >= levels[index])) {
      for (const m of monster.inputs || []) {
        if (!reached.has(m.item)) red.push(`T${tier} ${monster.code} 缺少可达来源 ${m.item}`);
      }
    }
    const added = [...reached].filter(([, first]) => first === tier).map(([item]) => item);
    console.log(`  T${tier}（${added.length}） ${added.join(" ")}`);
  }
  console.log(`  工作可取得 ${reached.size} 种物品，目录另有 ${items.length - reached.size} 种其他来源物品。`);
  const outputs = rows => new Set(rows.flatMap(action => action.yields.map(row => row.item)));
  const raw = outputs(actions.filter(a => !a.inputs?.length));
  const workshops = new Set(skillsDoc.skills.filter(s => s.group === "process").map(s => s.code));
  const formed = outputs(actions.filter(a => workshops.has(a.skill)));
  for (const skill of ["COOKING", "BREWING", "ALCHEMY"]) {
    const jobs = actions.filter(a => a.skill === skill);
    const mixed = jobs.filter(a => a.inputs.some(m => raw.has(m.item)) && a.inputs.some(m => formed.has(m.item)));
    console.log(`  ${skill} 混用原料和加工品的工作 ${mixed.length}/${jobs.length}`);
    if (mixed.length * 3 < jobs.length) red.push(`${skill} 混用配方低于三分之一`);
  }
  const household = new Set(actions.filter(a => !a.battle && a.skill !== "SALVAGE").flatMap(a => (a.inputs || []).map(m => m.item)));
  const gear = read("equipment.json").slots;
  const gearInputs = new Set(gear.flatMap(g => (g.craft?.materials || []).map(m => m.item)));
  const used = new Set(["REPAIR_STONE", "RARE_SHARD", "WHETSTONE", "QUENCH_STONE", "FORGE_CHARM", "TASK_CRYSTAL", ...gearInputs,
    // 服务加急券由 HomesteadConst.RUSH_CODES 按服务消耗,不进任何配方
    "CONVERT_RUSH", "TRADE_RUSH", "ENHANCE_RUSH", "SALVAGE_RUSH"]);
  for (const skill of read("battle-skills.json").skills) {
    const book = "BOOK_" + skill.code;
    if (ITEM.get(book)?.category === "BOOK") used.add(book);
    else red.push("战斗技能缺少对应秘籍 " + book);
  }
  for (const action of actions) for (const material of action.inputs || []) used.add(material.item);
  for (const monster of monsters) for (const material of monster.inputs || []) used.add(material.item);
  for (const owner of [...gear, ...read("tools.json").tools, ...read("buildings.json").buildings]) {
    for (const step of owner.steps) for (const m of step.materials) used.add(m.item);
  }
  for (const step of read("enhance.json").levels) for (const m of step.materials) used.add(m.item);
  for (const region of read("expeditions.json").regions) for (const m of region.supplies) used.add(m.item);
  const orphan = items.filter(i => !i.buff && !i.service_skill && !used.has(i.code)).map(i => i.code);
  console.log(`  无用途物品 ${orphan.length}`);
  if (orphan.length) red.push("无用途物品 " + orphan.join(" "));
  const trophies = outputs(monsters);
  for (const monster of monsters.filter(row => row.code.includes("_BOSS_"))) {
    for (const drop of (monster.rares || []).filter(r => r.item.includes("_SHARD_"))) trophies.add(drop.item);
  }
  const missingUses = [...trophies].filter(code => !household.has(code) || !gearInputs.has(code));
  console.log(`  同时进入生活和装备配方的怪物素材 ${trophies.size - missingUses.length}/${trophies.size}`);
  if (missingUses.length) red.push("怪物素材缺少生活或装备配方 " + missingUses.join(" "));
}

// ---------------- [9] 九档战斗装备 ----------------
/** 从 CombatStat.java 读战力权重(百万分之一),避免脚本里再抄一份 */
function combatWeights() {
  const source = readFileSync(join(ROOT, "backend", "src", "main", "java", "com", "ihomy", "homestead",
    "content", "CombatStat.java"), "utf8");
  const weights = new Map();
  for (const match of source.matchAll(/^\s{4}([A-Z_]+)\(Unit\.(?:FLAT|BP), Group\.\w+, (\d[\d_]*), ([\d_]+)\)/gm)) {
    weights.set(match[1], Number(match[3].replace(/_/g, "")));
  }
  return weights;
}

const GEAR_ARMOR_SLOTS = ["HEAD", "BODY", "SHOULDER", "HANDS", "WAIST", "FEET", "CLOAK", "NECK", "WRIST", "RING", "CHARM"];
const GEAR_SCHOOLS = ["COMMON", "MELEE", "RANGED", "MAGIC"];

/** 九档装备结构/属性口径检查:生成器改了公式,这里会逐项报出漂移 */
function gearBudgetReport() {
  console.log("\n[9] 九档战斗装备:家族齐全、每件 4–6 项属性、单件战力随档递增");
  const slots = read("equipment.json").slots;
  const weights = combatWeights();
  const tierOf = new Map(GEAR_LEVELS.map((level, tier) => [level, tier]));
  for (const stat of ["HP", "ATK", "CRIT"]) {
    if (!weights.has(stat)) red.push(`CombatStat 权重解析失败,缺少 ${stat}`);
  }

  // 护具 11 槽 × 9 档 × 4 流派,每格至少一件(旧版同档备选可能多于一件)
  for (const slot of GEAR_ARMOR_SLOTS) {
    for (const level of GEAR_LEVELS) {
      for (const school of GEAR_SCHOOLS) {
        const count = slots.filter(row => row.slot === slot && row.school === school
          && row.require_level === level).length;
        if (count === 0) red.push(`护具 ${slot}/${school}/L${level} 缺蓝本`);
      }
    }
  }
  // 武器 11 种攻击方式 × 9 档
  const attacks = [...new Set(slots.filter(row => row.slot === "WEAPON").map(row => row.attack_type))].sort();
  if (attacks.length !== 11) red.push(`武器攻击方式 ${attacks.length} 种,应为 11`);
  for (const type of attacks) {
    for (const level of GEAR_LEVELS) {
      if (!slots.some(row => row.slot === "WEAPON" && row.attack_type === type && row.require_level === level)) {
        red.push(`武器 ${type}/L${level} 缺蓝本`);
      }
    }
  }

  const statGear = slots.filter(row => !String(row.slot).startsWith("TASK_")
    && !["BOX", "SKIN"].includes(row.slot));
  const powerByLine = new Map();
  let minStats = 99;
  let maxStats = 0;
  for (const gear of statGear) {
    const tier = tierOf.get(gear.require_level);
    const stats = gear.stats || {};
    const keys = Object.keys(stats);
    minStats = Math.min(minStats, keys.length);
    maxStats = Math.max(maxStats, keys.length);
    if (tier === undefined) {
      red.push(`${gear.code} 的 require_level ${gear.require_level} 不在九档表内`);
      continue;
    }
    if (keys.length < 4 || keys.length > 6) red.push(`${gear.code} 属性 ${keys.length} 项,应为 4–6`);
    let power = 0;
    for (const [key, value] of Object.entries(stats)) {
      if (!weights.has(key)) red.push(`${gear.code} 属性 ${key} 不在 CombatStat 目录`);
      if (!Number.isInteger(value) || value <= 0) red.push(`${gear.code} 属性 ${key}=${value} 非正整数`);
      const expected = gearStatValue(key, tier);
      if (value !== expected) red.push(`${gear.code} ${key}=${value} 与九档预算口径 ${expected} 不一致`);
      power += Math.floor((value * (weights.get(key) || 0)) / 1_000_000);
    }
    const line = gear.slot === "WEAPON" ? `WEAPON:${gear.attack_type}` : `${gear.slot}:${gear.school}`;
    if (!powerByLine.has(line)) powerByLine.set(line, []);
    powerByLine.get(line).push({ level: gear.require_level, power, code: gear.code });
  }
  for (const gear of slots) {
    const isPlain = String(gear.slot).startsWith("TASK_") || ["BOX", "SKIN"].includes(gear.slot);
    if (isPlain && Object.keys(gear.stats || {}).length) red.push(`${gear.code} 不应该带战斗属性`);
  }
  // 同档可能有旧版备选,取每档最强的一件比较,检查档次之间严格递增
  const lineChain = (line) => {
    const byLevel = new Map();
    for (const row of powerByLine.get(line) || []) {
      byLevel.set(row.level, Math.max(byLevel.get(row.level) || 0, row.power));
    }
    return [...byLevel.entries()].sort((left, right) => left[0] - right[0]);
  };
  for (const line of powerByLine.keys()) {
    const chain = lineChain(line);
    for (let i = 1; i < chain.length; i++) {
      if (chain[i][1] <= chain[i - 1][1]) {
        red.push(`${line} 战力未随档位递增:L${chain[i - 1][0]} ${chain[i - 1][1]} → L${chain[i][0]} ${chain[i][1]}`);
      }
    }
  }

  const chain = (line) => lineChain(line).map(([level, power]) => `L${level} ${power}`).join(" → ");
  console.log(`  护具 ${GEAR_ARMOR_SLOTS.length} 槽 × ${GEAR_LEVELS.length} 档 × ${GEAR_SCHOOLS.length} 流派;`
    + `武器 ${attacks.length} 种 × ${GEAR_LEVELS.length} 档;蓝本合计 ${slots.length} 件`);
  console.log(`  每件属性 ${minStats}–${maxStats} 项,取值与生成器九档口径逐项一致`);
  console.log(`  长刀单件战力:${chain("WEAPON:SLASH")}`);
  console.log(`  躯干 COMMON 单件战力:${chain("BODY:COMMON")}`);
}

// Run the actual duel engine so this report tracks changes to equipment, monsters and profession growth.
function professionReport() {
  console.log("\n[8] 七维成长、九图三档单位时间收益、强化逐级通关、控制与触发器实战对照");
  const filter = "-Dtest=HomesteadDungeonTest#professionMigrationAndTrainingBalance+compareAllElevenEqualTierLoadoutsAcrossNineRoutes+monsterMatchupsAcrossSchools+enhancementAcrossNineDungeons+difficultyAcrossNineRoutesAndDepths,HomesteadCombatClockTest#allFortyFiveMonstersResolveAtEveryDifficultyWithinFiveMinutes+pairedSeedsCompareThresholdsControlImmunityAndWeaponTraits";
  javaBalanceTest(filter, "战斗数值");
}

function javaBalanceTest(filter, name) {
  const windows = process.platform === "win32";
  const result = spawnSync(
    windows ? "cmd.exe" : "./mvnw",
    windows ? ["/d", "/c", "mvnw.cmd", "-B", "-q", filter, "test"] : ["-B", "-q", filter, "test"],
    { cwd: join(ROOT, "backend"), stdio: "inherit" },
  );
  if (result.status !== 0) red.push(name + "回归失败 " + (result.error?.message || result.status));
}

const onlyQuests = process.argv.includes("--quests");
if (process.argv.includes("--gathering")) {
  costLadder(gatheringIncome(), true);
  productionExperience();
} else {
  if (onlyQuests) questReport();
  if (!onlyTable && !onlyProfessions && !onlyContent) javaBalanceTest("-Dtest=HomesteadQuestEconomyTest", "14 天任务与兑换");
  if (!onlyQuests && !onlyProfessions) checkBandTable();
  if (!onlyQuests && !onlyTable && !onlyProfessions) {
    timeAccount();
    netIncome();
    const t9Rate = gatheringIncome();
    productionExperience();
    rareHours();
    battleReport();
    questReport();
    recipeAccess();
    gearBudgetReport();
    costLadder(t9Rate);
  }
  if (!onlyQuests && !onlyTable && !onlyContent) professionReport();
}

if (yellow.length) {
  console.log("\n[黄] 需要人工判断(不阻断):");
  for (const line of yellow) console.log("  - " + line);
}
if (red.length) {
  console.log("\n[红] 必须修:");
  for (const line of red) console.log("  - " + line);
  process.exit(1);
}
console.log("\n全部通过。");
