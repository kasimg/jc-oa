// 数据安全与发版边界集成测试闸 (server.full.safety):
// 默认只跑带 @Tag("data-safety") 或 @Tag("release-boundary") 的后端测试（精准发版防线）；
// 当 HARNESS_FULL_ALL=1（verify.mjs full --all）时跑全量非 ArchUnit 后端测试兜底；
// 当 HARNESS_FULL_MERGED=1（verify.mjs full 同时选中 safety + diff-biz）时，取安全/边界类与 diff 业务流类并集，
// 合并为单次 Maven 启动与多 fork 统一调度，消除二次编译与二次冷启动。
import fs from "node:fs";
import path from "node:path";
import {
  ROOT,
  fail,
  parseCheckArgs,
  pass,
  runCommand,
} from "../lib/core.mjs";
import { changedFiles, resolveChangeBase } from "../lib/change-base.mjs";
import {
  collectSafetyTaggedTests,
  indexTestClasses,
  selectBizTests,
} from "./server-full-diff-biz.mjs";

const RULE = "server.full.safety";
const SCRIPT = path.join(ROOT, "server/.agents/scripts/check-integration.sh");
const GROUPS = "data-safety|release-boundary";

const args = parseCheckArgs(process.argv.slice(2));

if (args.help) {
  console.log("用法: node harness/checks/server-full-safety.mjs [--self-test]\n运行带 @Tag(\"data-safety\") / @Tag(\"release-boundary\") 的集成测试（HARNESS_FULL_ALL=1 跑全量；HARNESS_FULL_MERGED=1 与 diff-biz 合并单次跑）。");
  process.exit(0);
}

if (args.selfTest) {
  if (!fs.existsSync(SCRIPT)) {
    fail(`${RULE}: 缺 ${SCRIPT}`);
  }
  const scriptText = fs.readFileSync(SCRIPT, "utf8");
  if (!scriptText.includes("OA_TEST_GROUPS")) {
    fail(`${RULE}: check-integration.sh 缺 OA_TEST_GROUPS 支持`);
  }
  const idx = indexTestClasses();
  const tagged = collectSafetyTaggedTests(idx);
  if (tagged.length === 0) {
    fail(`${RULE}: 未扫描到任何 @Tag(data-safety|release-boundary) 测试类`);
  }
  pass(`${RULE} self-test: 接线在位（扫描到 ${tagged.length} 个安全/边界测试类）`);
  process.exit(0);
}

const runAll = process.env.HARNESS_FULL_ALL === "1";
const runMerged = !runAll && process.env.HARNESS_FULL_MERGED === "1";
const mergedStateFile = process.env.HARNESS_FULL_MERGED_FILE;

let env;
let bizCount = 0;
let totalCount = 0;

if (runAll) {
  env = {};
  console.log(`  ${RULE}: --all 模式，跑全量后端集成测试`);
} else if (runMerged) {
  const baseRef = process.env.HARNESS_BASE || "origin/main";
  const resolved = resolveChangeBase(baseRef);
  if (!resolved.ok) {
    fail(`${RULE}: 无法解析比较基线 ${baseRef}（${resolved.error}）`, 2);
  }
  const diff = changedFiles(resolved.commit);
  if (!diff.ok) {
    fail(`${RULE}: ${diff.error}`, 2);
  }
  const testIndex = indexTestClasses();
  const safetyTests = collectSafetyTaggedTests(testIndex);
  const bizTests = selectBizTests(diff.files, testIndex);
  const union = [...new Set([...safetyTests, ...bizTests])].sort();
  bizCount = bizTests.length;
  totalCount = union.length;
  env = { OA_TEST_PATTERN: union.join(",") };
  console.log(`  ${RULE}: 合并单次 Maven 执行 — 安全/边界 ${safetyTests.length} 类 ∪ diff 业务流 ${bizTests.length} 类 = 共 ${union.length} 类`);
} else {
  env = { OA_TEST_GROUPS: GROUPS };
  console.log(`  ${RULE}: 跑数据安全与发版边界测试 (-Dgroups=${GROUPS})`);
}

const result = runCommand("bash", [SCRIPT], {
  cwd: ROOT,
  env,
  timeoutMs: 3600000,
});

if (runMerged && mergedStateFile) {
  try {
    fs.writeFileSync(mergedStateFile, JSON.stringify({
      ok: result.code === 0,
      code: result.code,
      bizCount,
      totalCount,
    }));
  } catch (err) {
    console.error(`⚠ 写合并状态失败: ${err.message}`);
  }
}

if (result.stdout.trim()) {
  process.stdout.write(result.stdout);
}
if (result.stderr.trim()) {
  process.stderr.write(result.stderr);
}
if (result.code !== 0) {
  fail(`${RULE}: 失败 (exit ${result.code})`, result.code);
}
pass(`${RULE}: 通过`);
