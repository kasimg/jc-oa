import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { ROOT, fail, fixtureText, parseCheckArgs, pass, runCommand } from "../lib/core.mjs";

const RULE = "server.fast.event-consistency";
// 单源: 扫描逻辑全在 server 侧脚本, 本检查只是门禁壳(直调, 不复制逻辑)
const SCRIPT = "server/.agents/scripts/check-event-consistency.sh";

const args = parseCheckArgs(process.argv.slice(2));

if (args.help) {
  console.log(`用法: node ${"harness/checks/event-consistency.mjs"} | --fixture <java 样本文件>
fixture: 一段 java 源码, 按 AFTER_COMMIT 全禁 + 事务监听器唯一 + 业务事件禁用(@EventListener 仅限生命周期) + 事件发布器唯一(ApprovalWriteService)规则扫; 0 命中 exit 0, 有命中 exit 2`);
  process.exit(0);
}

const fixture = fixtureText(args);
if (fixture !== null) {
  const tmp = fs.mkdtempSync(path.join(os.tmpdir(), "event-consistency-fixture-"));
  try {
    const file = path.join(tmp, "SampleComponent.java");
    fs.writeFileSync(file, fixture);
    const result = runCommand("bash", [path.join(ROOT, SCRIPT), "--check", file], {
      timeoutMs: 60000,
    });
    if (result.code !== 0) {
      fail(`${RULE}: fixture 命中事件一致性违规\n${result.stdout}${result.stderr}`, 2);
    }
    pass(`${RULE}: fixture 事件形态通过`);
  } finally {
    fs.rmSync(tmp, { recursive: true, force: true });
  }
  process.exit(0);
}

// 常规: 全仓扫 src/main, 零基线全量直拦
const result = runCommand("bash", [path.join(ROOT, SCRIPT)], {
  timeoutMs: 60000,
});
if (result.code !== 0) {
  fail(`${RULE}: 事件一致性闸红\n${result.stdout}${result.stderr}`, 2);
}
console.log(result.stdout.trimEnd());
pass(`${RULE}: check-event-consistency 全仓绿`);
