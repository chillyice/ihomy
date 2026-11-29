#!/usr/bin/env node
/**
 * 小院慢生活平衡回归(内容侧,只读 JSON,不连库)。
 *
 * 用法(仓库根目录):
 *   node scripts/homestead-balance.mjs           # 四段报表 + 校验,违规退出码 1
 *   node scripts/homestead-balance.mjs --table   # 只看第 1 段(内容 vs §5 时间表)
 *
 * 校验与报表(口径见 docs/设计想法/功能/小院慢生活-内容扩展计划.md):
 *   [1] 档位时间表:每门技能每个档的 秒/经验 与 §5 表的偏差 ≤5%
 *   [2] 时间账:从 1 级裸挂到 80 / 150 级的累计小时(含/不含 §4.5 熟练加成)
 *   [3] 净收益:采集 Σ卖价÷耗时、加工 (产出−投入)÷耗时,按档打印,不达标只报黄
 *   [4] 稀有期望时长:按 items.json 的 expected_hours 与动作耗时反算的 ppm,
 *       逐件核对 2h / 12h / 300h(§7.2),偏差 >10% 报红
 *
 * 退出码:0 全绿;1 有红线(档位表偏差 >5% 或稀有期望偏差 >10%);2 读内容失败。
 */
import { readFileSync } from "node:fs";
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

const onlyTable = process.argv.includes("--table");

function read(name) {
  return JSON.parse(readFileSync(join(CONTENT, name), "utf8"));
}

const skillsDoc = read("skills.json");
const actions = read("actions.json").actions;
const items = read("items.json").items;

/** §5 时间表(唯一权威):档 → [采集 秒/经验, 加工 秒/经验] */
const BAND_TABLE = {
  1: [3, 6, 5, 8],
  13: [5, 13, 8, 17],
  25: [8, 27, 12, 33],
  37: [11, 46, 16, 54],
  50: [15, 75, 22, 88],
  62: [19, 114, 28, 134],
  75: [24, 168, 35, 196],
  88: [30, 240, 44, 282],
  100: [36, 338, 54, 406],
  120: [44, 462, 66, 554],
  140: [52, 624, 78, 748],
};
/** W(工坊动作):B7 档时间 + 场地 5 级 */
const BAND_TABLE_W = [20, 150, 30, 180];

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

function checkBandTable() {
  console.log("\n[1] 档位时间表 vs §5(±5%)");
  let rows = 0;
  for (const action of actions) {
    const band = bandOf(action);
    const kind = skillKind.get(action.skill) || "GATHER";
    const idx = kind === "GATHER" ? 0 : 2;
    const expected = band === "W" ? BAND_TABLE_W : BAND_TABLE[band];
    if (!expected) {
      red.push(`动作 ${action.code} 的档位 ${band} 不在 §5 表内`);
      continue;
    }
    rows += 1;
    for (const [label, actual, want] of [
      ["秒", action.seconds, expected[idx]],
      ["经验", action.xp, expected[idx + 1]],
    ]) {
      const dev = Math.abs(actual - want) / want;
      if (dev > 0.05) {
        red.push(
          `动作 ${action.code}(${action.skill} ${band}) ${label} ${actual} ≠ §5 ${want}(偏差 ${(dev * 100).toFixed(1)}%)`,
        );
      }
    }
  }
  console.log(
    `  核对 ${rows} 条动作,${red.length ? red.length + " 条红线" : "全部通过"}`,
  );
}

// ---------------- [2] 时间账 ----------------
/** 单门技能到 targetLevel 的小时数;mastery=true 时叠加 §4.5 熟练加成 */
function timeToLevel(skillCode, targetLevel, mastery) {
  const list = actions
    .filter((action) => action.skill === skillCode)
    .sort((a, b) => a.level - b.level);
  let level = 1;
  let xpNow = 0;
  let ms = 0;
  while (level < targetLevel) {
    const usable =
      list.filter((action) => action.level <= level).pop() || list[0];
    const speed =
      10000 +
      100 * (level - 1) +
      (mastery ? 100 * Math.min(level - usable.level, 100) : 0);
    const perMs = Math.max(
      1,
      Math.ceil((usable.seconds * 1000 * 10000) / speed),
    );
    const need = xpToNext[level - 1] - xpNow;
    const times = Math.ceil(need / usable.xp);
    ms += times * perMs;
    xpNow = xpNow + times * usable.xp - xpToNext[level - 1];
    level += 1;
  }
  return ms / 3600000;
}

function timeAccount() {
  console.log("\n[2] 时间账(裸挂,无装备/场地/buff)");
  const codes = skillsDoc.skills.map((skill) => skill.code);
  const rows = codes.map((code) => ({
    code,
    kind: skillKind.get(code),
    h80: timeToLevel(code, 80, true),
    h80bare: timeToLevel(code, 80, false),
    h150: timeToLevel(code, 150, true),
  }));
  for (const row of rows) {
    console.log(
      `  ${row.code.padEnd(8)} ${String(row.kind).padEnd(7)} 到 80:${row.h80.toFixed(1)}h(不含熟练 ${row.h80bare.toFixed(1)}h)  到 150:${row.h150.toFixed(1)}h`,
    );
  }
  const sum = (key) => rows.reduce((acc, row) => acc + row[key], 0);
  console.log(
    `  合计 ${rows.length} 门:到 80 ${sum("h80").toFixed(1)}h(不含熟练 ${sum("h80bare").toFixed(1)}h),到 150 ${sum("h150").toFixed(1)}h`,
  );
  console.log(
    "  §5 校准参考:采集+加工 11 门到 80 ≈ 550h(P1 完成即此口径);17 门含战斗/精炼 ≈ 712h(P2/P3 之后)",
  );
  const dev = Math.abs(sum("h80") - 550) / 550;
  if (rows.length === 11 && dev > 0.1) {
    yellow.push(
      `11 门到 80 合计 ${sum("h80").toFixed(1)}h,与 §5 的 550h 偏差 ${(dev * 100).toFixed(1)}%(>10%),需回计划确认口径`,
    );
  }
}

// ---------------- [3] 净收益 ----------------
function sellPrice(code) {
  const item = ITEM.get(code);
  return item ? Number(item.sell_price) || 0 : 0;
}

function valueOf(amounts, sign = 1) {
  return (amounts || []).reduce(
    (acc, one) => acc + sign * sellPrice(one.item) * (Number(one.qty) || 0),
    0,
  );
}

function netIncome() {
  console.log("\n[3] 净收益(铜板/小时,白板;目标见 §5.5)");
  for (const skill of skillsDoc.skills) {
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
    if (r9 / r1 < 2.5 || r9 / r1 > 3.6)
      yellow.push(
        `${skill.code} B9/B1 净收益比 ${(r9 / r1).toFixed(2)} 不在 2.5–3.6`,
      );
  }
}

// ---------------- [4] 稀有期望时长 ----------------
/**
 * actions.json 只登记稀有 code(不写百分比),装载器按
 * chancePpm = round(1e6 × actionMs / (3.6e6 × expectedHours)) 反算;
 * 这里用同一公式复算一遍,并核对 expected_hours 与三档目标(2/12/300)一致。
 */
function rareHours() {
  console.log("\n[4] 稀有期望时长(§7.2:2h / 12h / 300h,±10%)");
  const TARGET = { RARE: 2, EPIC: 12, LEGEND: 300 };
  let count = 0;
  for (const action of actions) {
    const ms = action.seconds * 1000;
    for (const rare of action.rares || []) {
      const item = ITEM.get(rare.item);
      if (!item) {
        red.push(`动作 ${action.code} 引用了不存在的稀有 ${rare.item}`);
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

checkBandTable();
if (!onlyTable) {
  timeAccount();
  netIncome();
  rareHours();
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
