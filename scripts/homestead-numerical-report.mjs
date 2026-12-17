#!/usr/bin/env node
/**
 * 瓦舍炊烟后端数值模拟入口(仓库根运行):
 *   node scripts/homestead-numerical-report.mjs
 * 使用正式 Java 内容加载器与真实引擎运行 HomesteadNumericalSimulationTest,
 * 产物写到 docs/设计想法/功能/瓦舍炊烟-数值模拟/。不连库、不改正式参数、不执行旧 --apply。
 */
import { spawnSync } from "node:child_process";
import { dirname, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";

const ROOT = resolve(dirname(fileURLToPath(import.meta.url)), "..");
const OUT = "docs/设计想法/功能/瓦舍炊烟-数值模拟";
const windows = process.platform === "win32";
const result = spawnSync(
  windows ? "cmd.exe" : "./mvnw",
  windows
    ? ["/d", "/c", "mvnw.cmd", "-B", "-q", `-Dhomestead.report.dir=../${OUT}`, "-Dtest=HomesteadNumericalSimulationTest", "test"]
    : ["-B", "-q", `-Dhomestead.report.dir=../${OUT}`, "-Dtest=HomesteadNumericalSimulationTest", "test"],
  { cwd: join(ROOT, "backend"), stdio: "inherit" },
);
if (result.status !== 0) {
  console.error("数值模拟失败:", result.error?.message || result.status);
  process.exit(result.status || 1);
}
console.log("数值模拟已生成:", join(ROOT, OUT));
