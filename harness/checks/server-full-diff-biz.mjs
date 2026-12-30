// 业务流按 diff 精准选测闸 (server.full.diff-biz):
// 根据 base..HEAD 改动自动映射到受影响的业务流测试类（排除已在 fast 跑的 13 个 ArchUnit 类，
// 且 Maven 侧排除 data-safety|release-boundary 避免与 server.full.safety 重复）。
// 共享底座 (common/system/base/pom.xml/db/migration) 改动不回退跑全量业务测试，全量只走 --all。
import fs from "node:fs";
import path from "node:path";
import {
  ROOT,
  fail,
  isMainModule,
  parseCheckArgs,
  pass,
  runCommand,
} from "../lib/core.mjs";
import { changedFiles, resolveChangeBase } from "../lib/change-base.mjs";

const RULE = "server.full.diff-biz";
const SCRIPT = path.join(ROOT, "server/.agents/scripts/check-integration.sh");
const TEST_ROOT = path.join(ROOT, "server/src/test/java");
const MAIN_JAVA_PREFIX = "server/src/main/java/com/jc/oa/";
const TEST_JAVA_PREFIX = "server/src/test/java/";

const FAST_ARCH_TESTS = new Set(
  JSON.parse(fs.readFileSync(path.join(ROOT, "harness/lib/fast-arch-tests.json"), "utf8")),
);

// 共享底座不触发全量业务测试回退（由 server.full.safety + migration-ddl 兜底）
const SHARED_CORE_DOMAINS = new Set(["common", "system", "base"]);

// 业务域 -> 根包下测试类名前缀 + *TestSupport 基类映射（涵盖 com.jc.oa 平铺测试）
const DOMAIN_MAPPING = {
  ai: { prefixes: ["Ai"], supports: ["AiTestSupport"] },
  ar: { prefixes: ["Ar"], supports: ["ArTestSupport"] },
  asset: { prefixes: ["Asset"], supports: ["AssetTestSupport"] },
  customer: { prefixes: ["Customer", "Contract"], supports: ["CustomerTestSupport", "SettleCustomerTestSupport"] },
  demand: { prefixes: ["Demand"], supports: ["DemandTestSupport"] },
  fin: { prefixes: ["Fin", "CoAcct"], supports: ["FinTestSupport"] },
  flow: { prefixes: ["Flow"], supports: ["FlowTestSupport"] },
  hros: {
    prefixes: ["Personnel", "Attendance", "Payroll", "Approval", "Checkin", "Org", "PostRole"],
    supports: [
      "PersonnelFlowTestSupport",
      "PersonnelApprovalTestSupport",
      "AttendanceTestSupport",
      "PayrollEngineTestSupport",
    ],
  },
  kbfile: { prefixes: ["KbFile", "KbTree"], supports: ["KbFileTestSupport"] },
  msg: { prefixes: ["Msg"], supports: [] },
  ocr: { prefixes: ["Ocr"], supports: [] },
  project: { prefixes: ["Project", "Pricing"], supports: ["ProjectTestSupport", "ProjectPersonnelFixture"] },
  reim: { prefixes: ["Reim"], supports: ["ReimTestSupport"] },
  report: { prefixes: ["Report"], supports: [] },
  settle: { prefixes: ["Settle"], supports: ["SettleTestSupport", "SettleChainSupport", "SettleCustomerTestSupport"] },
  stats: { prefixes: ["Stats", "DemandStats", "PersonnelStats"], supports: [] },
  supplier: { prefixes: ["Supplier", "Portal"], supports: ["SupplierTestSupport"] },
  task: { prefixes: ["Task"], supports: [] },
  wecom: { prefixes: ["Wecom"], supports: [] },
};

// hros 子包细化：只改某一个 hros 子域时进一步缩小范围
const HROS_SUBDOMAIN_MAPPING = {
  attendance: { prefixes: ["Attendance"], supports: ["AttendanceTestSupport"] },
  approval: { prefixes: ["Approval"], supports: ["PersonnelApprovalTestSupport"] },
  checkin: { prefixes: ["Checkin"], supports: [] },
  payroll: { prefixes: ["Payroll"], supports: ["PayrollEngineTestSupport"] },
  personnel: { prefixes: ["Personnel", "Org", "PostRole"], supports: ["PersonnelFlowTestSupport"] },
};

function walkTestFiles(dir, out = []) {
  if (!fs.existsSync(dir)) {
    return out;
  }
  for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
    const full = path.join(dir, entry.name);
    if (entry.isDirectory()) {
      walkTestFiles(full, out);
    } else if (entry.name.endsWith("Test.java")) {
      out.push(full);
    }
  }
  return out;
}

/** 采集测试类元数据：类名、相对包路径、父类名、是否抽象类、是否带安全/边界标签 */
export function indexTestClasses(testRoot = TEST_ROOT) {
  const index = [];
  for (const full of walkTestFiles(testRoot)) {
    const simpleName = path.basename(full, ".java");
    if (FAST_ARCH_TESTS.has(simpleName)) {
      continue;
    }
    const rel = path.relative(testRoot, full).split(path.sep).join("/");
    const src = fs.readFileSync(full, "utf8");
    if (/\babstract\s+class\b/.test(src)) {
      continue;
    }
    const extMatch = /\bclass\s+\w+\s+extends\s+([A-Za-z0-9_]+)/.exec(src);
    const hasSafetyTag = /@Tag\(\s*"(?:data-safety|release-boundary)"\s*\)/.test(src);
    index.push({
      simpleName,
      rel,
      superClass: extMatch ? extMatch[1] : null,
      hasSafetyTag,
    });
  }
  return index;
}

/** 采集所有带 @Tag("data-safety") 或 @Tag("release-boundary") 的测试类名（有序去重） */
export function collectSafetyTaggedTests(testIndex) {
  return testIndex
    .filter((item) => item.hasSafetyTag)
    .map((item) => item.simpleName)
    .sort();
}

/** 根据 diff 路径列表计算应运行的业务测试类名（有序去重） */
export function selectBizTests(paths, testIndex) {
  const selected = new Set();
  const touchedDomains = new Set();
  const touchedHrosSubs = new Set();
  let touchedHrosRoot = false;

  for (const file of paths) {
    if (file.startsWith(TEST_JAVA_PREFIX) && file.endsWith("Test.java")) {
      const simpleName = path.basename(file, ".java");
      if (!FAST_ARCH_TESTS.has(simpleName) && testIndex.some((t) => t.simpleName === simpleName)) {
        selected.add(simpleName);
      }
      continue;
    }
    if (!file.startsWith(MAIN_JAVA_PREFIX)) {
      continue;
    }
    const sub = file.slice(MAIN_JAVA_PREFIX.length);
    const parts = sub.split("/");
    const domain = parts[0];
    if (!domain || SHARED_CORE_DOMAINS.has(domain) || !DOMAIN_MAPPING[domain]) {
      continue;
    }
    touchedDomains.add(domain);
    if (domain === "hros") {
      if (parts.length >= 2 && HROS_SUBDOMAIN_MAPPING[parts[1]]) {
        touchedHrosSubs.add(parts[1]);
      } else {
        touchedHrosRoot = true;
      }
    }
  }

  for (const domain of touchedDomains) {
    if (domain === "hros" && !touchedHrosRoot && touchedHrosSubs.size > 0) {
      for (const sub of touchedHrosSubs) {
        const spec = HROS_SUBDOMAIN_MAPPING[sub];
        for (const item of testIndex) {
          if (
            item.rel.startsWith(`com/jc/oa/hros/${sub}/`) ||
            (item.superClass && spec.supports.includes(item.superClass)) ||
            spec.prefixes.some((prefix) => item.simpleName.startsWith(prefix))
          ) {
            selected.add(item.simpleName);
          }
        }
      }
      continue;
    }

    const spec = DOMAIN_MAPPING[domain];
    for (const item of testIndex) {
      if (
        item.rel.startsWith(`com/jc/oa/${domain}/`) ||
        (item.superClass && spec.supports.includes(item.superClass)) ||
        spec.prefixes.some((prefix) => item.simpleName.startsWith(prefix))
      ) {
        selected.add(item.simpleName);
      }
    }
  }

  return [...selected].sort();
}

function selfTest() {
  const sampleIndex = [
    { simpleName: "SettleBillFlowTest", rel: "com/jc/oa/SettleBillFlowTest.java", superClass: "SettleTestSupport" },
    { simpleName: "AttendancePunchClockFlowTest", rel: "com/jc/oa/AttendancePunchClockFlowTest.java", superClass: "AttendanceTestSupport" },
    { simpleName: "PayrollV7RulesFlowTest", rel: "com/jc/oa/PayrollV7RulesFlowTest.java", superClass: "PayrollEngineTestSupport" },
    { simpleName: "AssetIssueChainTest", rel: "com/jc/oa/AssetIssueChainTest.java", superClass: "AssetTestSupport" },
  ];
  const r1 = selectBizTests(["server/src/main/java/com/jc/oa/settle/service/Foo.java"], sampleIndex);
  if (JSON.stringify(r1) !== JSON.stringify(["SettleBillFlowTest"])) {
    fail(`${RULE} self-test: settle 域映射错误: ${JSON.stringify(r1)}`);
  }
  const r2 = selectBizTests(["server/src/main/java/com/jc/oa/hros/attendance/service/Bar.java"], sampleIndex);
  if (JSON.stringify(r2) !== JSON.stringify(["AttendancePunchClockFlowTest"])) {
    fail(`${RULE} self-test: hros/attendance 子域映射错误: ${JSON.stringify(r2)}`);
  }
  const r3 = selectBizTests(["server/src/main/java/com/jc/oa/common/util/OaTime.java", "server/pom.xml"], sampleIndex);
  if (r3.length !== 0) {
    fail(`${RULE} self-test: 共享底座不应回退全量业务测试: ${JSON.stringify(r3)}`);
  }
  const r4 = selectBizTests(["server/src/test/java/com/jc/oa/AssetIssueChainTest.java"], sampleIndex);
  if (JSON.stringify(r4) !== JSON.stringify(["AssetIssueChainTest"])) {
    fail(`${RULE} self-test: 直接改动的测试类未命中: ${JSON.stringify(r4)}`);
  }
  pass(`${RULE} self-test: 域映射、hros 子域、底座不回退、直接改动测试 4 场景全通过`);
}

if (isMainModule(import.meta.url)) {
  const args = parseCheckArgs(process.argv.slice(2));
  if (args.help) {
    console.log("用法: node harness/checks/server-full-diff-biz.mjs [--self-test]\n按 base..HEAD diff 自动选择受影响的业务流测试。");
    process.exit(0);
  }
  if (args.selfTest) {
    selfTest();
    process.exit(0);
  }
  if (process.env.HARNESS_FULL_ALL === "1") {
    pass(`${RULE}: --all 模式已由 server.full.safety 覆盖全量，跳过重复跑`);
    process.exit(0);
  }
  if (process.env.HARNESS_FULL_MERGED === "1") {
    const stateFile = process.env.HARNESS_FULL_MERGED_FILE;
    if (stateFile && fs.existsSync(stateFile)) {
      const state = JSON.parse(fs.readFileSync(stateFile, "utf8"));
      if (state.ok) {
        pass(`${RULE}: 已随 server.full.safety 合并单次 Maven 执行通过（diff 命中 ${state.bizCount} 类，合并共 ${state.totalCount} 类）`);
        process.exit(0);
      }
      fail(`${RULE}: 合并执行未通过（详见 server.full.safety 失败输出，diff 命中 ${state.bizCount} 类）`, state.code || 1);
    }
  }

  const baseRef = process.env.HARNESS_BASE || "origin/main";
  const resolved = resolveChangeBase(baseRef);
  if (!resolved.ok) {
    fail(`${RULE}: 无法解析比较基线 ${baseRef}（${resolved.error}）`, 2);
  }
  const diff = changedFiles(resolved.commit);
  if (!diff.ok) {
    fail(`${RULE}: ${diff.error}`, 2);
  }

  const testIndex = indexTestClasses(TEST_ROOT);
  const matched = selectBizTests(diff.files, testIndex);
  if (matched.length === 0) {
    pass(`${RULE}: 相对基线无命中业务流测试，跳过`);
    process.exit(0);
  }

  console.log(`  ${RULE}: 命中 ${matched.length} 个业务流测试类（排除安全标签免重复）`);
  const result = runCommand("bash", [SCRIPT], {
    cwd: ROOT,
    env: {
      OA_TEST_PATTERN: matched.join(","),
      OA_EXCLUDED_GROUPS: "data-safety|release-boundary",
    },
    timeoutMs: 3600000,
  });

  if (result.stdout.trim()) {
    process.stdout.write(result.stdout);
  }
  if (result.stderr.trim()) {
    process.stderr.write(result.stderr);
  }
  if (result.code !== 0) {
    fail(`${RULE}: 失败 (exit ${result.code})`, result.code);
  }
  pass(`${RULE}: 命中 ${matched.length} 个业务流测试通过`);
}
