import { spawnSync } from "node:child_process";
import fs from "node:fs";
import path from "node:path";
import { fail, parseCheckArgs, pass } from "../lib/core.mjs";

const RULE = "app.fast.typecheck";
const SCRIPT = "type-check";
const args = parseCheckArgs(process.argv.slice(2));

if (args.help) {
  console.log("用法: node harness/checks/app-typecheck.mjs [--self-test]\n无参数: 跑 app/ vue-tsc 类型检查。--self-test: 校验接线在位。");
  process.exit(0);
}

const pkgPath = path.resolve(import.meta.dirname, "../../app/package.json");
if (!fs.existsSync(pkgPath)) {
  fail(`${RULE}: app/package.json 不存在（app 工程缺失？）`);
}
const pkg = JSON.parse(fs.readFileSync(pkgPath, "utf8"));

if (args.selfTest) {
  if (pkg.scripts?.[SCRIPT] !== "vue-tsc --noEmit") {
    fail(`${RULE}: app/package.json 的 ${SCRIPT} 脚本不在位`);
  }
  pass(`${RULE} self-test: 接线在位`);
  process.exit(0);
}

// Windows 兼容: pnpm 在 Windows 上是 pnpm.cmd, Node ≥18.20 禁直接 spawn .cmd
// (CVE-2024-27980) → 必须走 shell; 且用 cwd=app/ 让 corepack 按 app 目录选 pnpm 版本
// (corepack 按 cwd 向上找 packageManager, --dir 参数不参与选版)。
const result = spawnSync("pnpm", ["run", SCRIPT], {
  cwd: path.resolve(import.meta.dirname, "../../app"),
  encoding: "utf8",
  maxBuffer: 64 * 1024 * 1024,
  shell: true,
});
if (result.error) {
  fail(`${RULE}: 无法启动 pnpm（${result.error.message}）`);
}
if (result.status !== 0) {
  fail(`${RULE}: vue-tsc 类型错误，按报错修（不许 @ts-ignore/@ts-nocheck）\n${result.stdout ?? ""}${result.stderr ?? ""}`);
}
if (result.stdout?.trim()) {
  console.log(result.stdout.trimEnd());
}
pass(`${RULE} 通过`);
