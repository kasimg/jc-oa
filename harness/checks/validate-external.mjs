import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { ROOT, fail, fixtureText, parseCheckArgs, pass, runCommand } from "../lib/core.mjs";

const RULE = "server.fast.validate-external";
// 单源: 扫描逻辑全在 server 侧脚本, 本检查只是门禁壳(直调, 不复制逻辑)
const SCRIPT = "server/.agents/scripts/check-validate-external.sh";

const args = parseCheckArgs(process.argv.slice(2));

if (args.help) {
  console.log(`用法: node ${"harness/checks/validate-external.mjs"} | --fixture <java 样本文件>
fixture: 一段 java 源码, 按 *Service.java 规则扫 if 块内规则校验 (throw ErrorCode / 裸值 require 自抛); 0 命中 exit 0, 有命中 exit 2`);
  process.exit(0);
}

const fixture = fixtureText(args);
if (fixture !== null) {
  const tmp = fs.mkdtempSync(path.join(os.tmpdir(), "validate-external-fixture-"));
  try {
    const file = path.join(tmp, "SampleWriteService.java");
    fs.writeFileSync(file, fixture);
    const result = runCommand("bash", [path.join(ROOT, SCRIPT), "--check", file], {
      timeoutMs: 20000,
    });
    if (result.code !== 0) {
      fail(`${RULE}: fixture 命中 service 校验堆积\n${result.stdout}${result.stderr}`, 2);
    }
    pass(`${RULE}: fixture 校验外置形态通过`);
  } finally {
    fs.rmSync(tmp, { recursive: true, force: true });
  }
  process.exit(0);
}

// 常规: 全仓扫 *Service.java, 对基线 config/validate-external-baseline.txt 只减不增
const result = runCommand("bash", [path.join(ROOT, SCRIPT)], {
  timeoutMs: 30000,
});
if (result.code !== 0) {
  fail(`${RULE}: service 校验外置门禁红\n${result.stdout}${result.stderr}`, 2);
}
console.log(result.stdout.trimEnd());
pass(`${RULE}: check-validate-external 全仓绿`);
