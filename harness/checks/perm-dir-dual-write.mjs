import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { ROOT, fail, fixtureText, parseCheckArgs, pass, runCommand } from "../lib/core.mjs";

const RULE = "server.fast.perm-dir-dual-write";
// 单源: 解析/比对逻辑全在仓内对账脚本, 本检查只是门禁壳(直调, 不复制逻辑)
const SCRIPT = "harness/checks/reconcile-perm-dir.sh";

const args = parseCheckArgs(process.argv.slice(2));

if (args.help) {
  console.log(`用法: node ${"harness/checks/perm-dir-dual-write.mjs"} | --fixture <两段式样本文件>
fixture 文件格式: 「==== seed ====」与「==== migrations ====」两段, 各为一段 SQL 文本`);
  process.exit(0);
}

function runStatic(seedFile, migDir) {
  // 240s: 该脚本是 bash + find/grep 全量扫迁移目录, Windows 上明显慢于 Linux (实测 ~126s,
  // 且并行泳道 CPU 争抢再放大), 120s 超时会被误报成「双写漂移」—— 上限翻倍, 内容判据不变
  // (2026-12-17 固资数据权限刀: 修 Windows 假红, 与 docs 步 180s 同族环境适配)。
  return runCommand("bash", [path.join(ROOT, SCRIPT), "--seed", seedFile, "--migrations", migDir], {
    timeoutMs: 240000,
  });
}

const fixture = fixtureText(args);
if (fixture !== null) {
  const seedMark = fixture.indexOf("==== seed ====");
  const migMark = fixture.indexOf("==== migrations ====");
  if (seedMark < 0 || migMark < 0 || migMark < seedMark) {
    fail(`${RULE}: fixture 缺「==== seed ====」/「==== migrations ====」两段标记`, 1);
  }
  const seedText = fixture.slice(seedMark + "==== seed ====".length, migMark).replace(/^\n/, "");
  const migText = fixture.slice(migMark + "==== migrations ====".length).replace(/^\n/, "");
  const tmp = fs.mkdtempSync(path.join(os.tmpdir(), "perm-dir-fixture-"));
  try {
    fs.writeFileSync(path.join(tmp, "auth.sql"), seedText);
    fs.mkdirSync(path.join(tmp, "migrations"));
    fs.writeFileSync(path.join(tmp, "migrations", "V900__fixture.sql"), migText);
    const result = runStatic(path.join(tmp, "auth.sql"), path.join(tmp, "migrations"));
    if (result.code !== 0) {
      fail(`${RULE}: fixture 双写对账红\n${result.stdout}${result.stderr}`, 2);
    }
    pass(`${RULE}: fixture 双写一致`);
  } finally {
    fs.rmSync(tmp, { recursive: true, force: true });
  }
  process.exit(0);
}

// 常规: 对当前仓跑静态模式 (seed §3 ↔ 迁移终态)
const result = runStatic(path.join(ROOT, "server/db/seed/auth.sql"), path.join(ROOT, "server/src/main/resources/db/migration"));
if (result.code !== 0) {
  fail(`${RULE}: 权限目录双写漂移\n${result.stdout}${result.stderr}`, 2);
}
console.log(result.stdout.trimEnd());
pass(`${RULE}: ${path.join(ROOT, SCRIPT)} 静态对账绿`);
