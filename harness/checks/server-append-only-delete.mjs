import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { ROOT, fail, fixtureText, parseCheckArgs, pass, runCommand } from "../lib/core.mjs";

const RULE = "server.fast.append-only-delete";
// 单源: 扫描逻辑全在 server 侧脚本, 本检查只是门禁壳(直调, 不复制逻辑)
const SCRIPT = "server/.agents/scripts/append-only-scan.py";

const args = parseCheckArgs(process.argv.slice(2));

if (args.help) {
  console.log(`用法: node harness/checks/server-append-only-delete.mjs | --fixture <java 样本文件>
fixture: 一段 java 源码 (字段名 → mapper 类型 → BaseMapper 实体 → @TableName 推导), 判据同门禁;
未登记地 delete/update 继承 AppendOnlyEntity 的表 exit 2, 登记合规 exit 0`);
  process.exit(0);
}

const fixture = fixtureText(args);
if (fixture !== null) {
  const tmp = fs.mkdtempSync(path.join(os.tmpdir(), "append-only-fixture-"));
  try {
    const file = path.join(tmp, "SampleFixture.java");
    fs.writeFileSync(file, fixture);
    const result = runCommand("python3", [path.join(ROOT, SCRIPT), "--check", file], {
      timeoutMs: 60000,
    });
    if (result.code !== 0) {
      fail(`${RULE}: fixture 命中 append-only 表删除\n${result.stdout}${result.stderr}`, 2);
    }
    pass(`${RULE}: fixture append-only 形态通过`);
  } finally {
    fs.rmSync(tmp, { recursive: true, force: true });
  }
  process.exit(0);
}

// 常规: 扫 src/main 全部 java, 未登记的 append-only delete/update 即红 (登记制, 陈旧登记也红)
const result = runCommand("bash", ["-c", `git ls-files -- 'server/src/main/*.java' | python3 ${SCRIPT}`], {
  timeoutMs: 60000,
});
if (result.code !== 0) {
  fail(`${RULE}: append-only 删除闸红\n${result.stdout}${result.stderr}`, 2);
}
pass(`${RULE}: append-only-scan 全仓绿`);
