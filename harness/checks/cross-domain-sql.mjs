import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { ROOT, fail, fixtureText, parseCheckArgs, pass, runCommand } from "../lib/core.mjs";

const RULE = "server.fast.cross-domain-sql";
// 单源: 扫描逻辑全在 server 侧脚本, 本检查只是门禁壳(直调, 不复制逻辑)
const SCRIPT = "server/.agents/scripts/check-cross-domain-sql.sh";

const args = parseCheckArgs(process.argv.slice(2));

if (args.help) {
  console.log(`用法: node ${"harness/checks/cross-domain-sql.mjs"} | --fixture <java 样本文件>
fixture: 一段 mapper java 源码 (按 public 类型名落盘, *RefMapper 判据吃文件名), 判据同门禁; 0 须登记 exit 0, 有须登记 exit 2`);
  process.exit(0);
}

const fixture = fixtureText(args);
if (fixture !== null) {
  const tmp = fs.mkdtempSync(path.join(os.tmpdir(), "cross-domain-sql-fixture-"));
  try {
    // 钦定投影形态判据吃文件名 (*RefMapper.java): 按样本声明的 public 类型名落盘, 同 javac 文件名约束
    const typeName = /\bpublic\s+(?:interface|class)\s+([A-Z]\w*)/.exec(fixture)?.[1] ?? "SampleMapper";
    const file = path.join(tmp, `${typeName}.java`);
    fs.writeFileSync(file, fixture);
    const result = runCommand("bash", [path.join(ROOT, SCRIPT), "--check", file], {
      timeoutMs: 60000,
    });
    if (result.code !== 0) {
      fail(`${RULE}: fixture 命中跨域 SQL 引用\n${result.stdout}${result.stderr}`, 2);
    }
    pass(`${RULE}: fixture 跨域 SQL 形态通过`);
  } finally {
    fs.rmSync(tmp, { recursive: true, force: true });
  }
  process.exit(0);
}

// 常规: 全仓扫 mapper/*.java, 对基线 config/cross-domain-sql-baseline.txt 只减不增
const result = runCommand("bash", [path.join(ROOT, SCRIPT)], {
  timeoutMs: 60000,
});
if (result.code !== 0) {
  fail(`${RULE}: 跨域 SQL 闸红\n${result.stdout}${result.stderr}`, 2);
}
console.log(result.stdout.trimEnd());
pass(`${RULE}: check-cross-domain-sql 全仓绿`);
