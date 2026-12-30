import fs from "node:fs";
import path from "node:path";
import { ROOT, fail, parseCheckArgs, pass, runCommand } from "../lib/core.mjs";
import { changedFiles, resolveChangeBase } from "../lib/change-base.mjs";

const RULE = "server.fast.pmd-cpd";
// 单源: PMD/CPD 配置与阈值在 server/pom.xml 与 server/config/pmd/*，本检查只做「按改动范围决定跑不跑」
// + 基线卫生（陈旧/只减不增，原 server.fast.pmd-baseline 并入）+ 执行壳
const SCRIPT = "server/.agents/scripts/check-quality.sh";
const BASELINE = "server/config/pmd/pmd-baseline.properties";
const SRC_PREFIX = "server/src/main/java";
const MAIN_JAVA = /^server\/src\/main\/java\/.+\.java$/;

/** 改动主代码筛选: 只有 server/src/main/java/**\/*.java 的变化才值得跑 PMD/CPD */
export function filterMainJavaChanges(files) {
  return files.filter((file) => MAIN_JAVA.test(file));
}

/** 跳过判定（纯函数, --self-test 钉住）:
 *  base 空或读不到 diff = 不确定 → 照跑（宁可多跑不放过）；有 base 且无主代码/PMD 基线改动 → 跳过。 */
export function decide({ base, changed }) {
  if (!base || !changed?.ok) {
    return { skip: false, targets: null, reason: null };
  }
  const targets = filterMainJavaChanges(changed.files);
  const baselineChanged = changed.files.includes(BASELINE);
  if (targets.length === 0 && !baselineChanged) {
    return { skip: true, targets: [], reason: "无 server 主代码或 PMD 基线改动" };
  }
  return { skip: false, targets, reason: null };
}

// 基线行 = 全限定类名=规则名。陈旧一级：类文件没了/改名（本检查全时拦，便宜）。
// 2026-12-21 删去「target/pmd.xml 比基线新则逐行对账」段：fast 层 PMD 前移后与新检查并发写同一报告，
// 报告新鲜度 = 竞态源（且 pmd:check 重写的是过滤基线后的空报告）；类内已清超标的陈旧行只能人工核对。
// 只减不增相对 origin/main：新增欠账不收（新超标当场修或拆，不进基线）。
// 注：excludeFromFailureFile 粒度 = 类×规则，基线类内新增超标方法会被连带放走——与
//     AvoidDuplicateLiterals 既有语义一致，清偿以整类超标清零为准，勿在基线类里堆新债。
export function parseBaseline(text, label = BASELINE) {
  const entries = [];
  for (const [index, raw] of text.split(/\r?\n/).entries()) {
    const line = raw.trim();
    if (!line || line.startsWith("#")) {
      continue;
    }
    const eq = line.indexOf("=");
    const fqcn = eq === -1 ? line : line.slice(0, eq).trim();
    const rule = eq === -1 ? "" : line.slice(eq + 1).trim();
    if (!/^[\w.]+$/.test(fqcn) || fqcn.startsWith(".") || fqcn.endsWith(".") || !rule) {
      throw new Error(`${label} 第 ${index + 1} 行格式坏（应为 全限定类名=规则名）: ${raw}`);
    }
    entries.push({ fqcn, rule });
  }
  return entries;
}

export function staleEntries(entries, existsClass) {
  return entries.filter(({ fqcn }) => !existsClass(fqcn));
}

/** 规则级首次引入放行（meta-check firstIntroduced 同款语义）：
 * origin/main 基线里完全没有该规则的行 = 本刀是冻结时刻，要求基线头带 `# first-intro: <分支>` 标记；
 * 落地后 origin/main 即含该规则行，再新增一律红。返回新增行与是否缺 first-intro 标记。 */
export function diffBaseline(entries, originText, currentText) {
  const originEntries = parseBaseline(originText, `origin/main:${BASELINE}`);
  const originKeys = new Set(originEntries.map(({ fqcn, rule }) => `${fqcn}=${rule}`.toLowerCase()));
  const originRules = new Set(originEntries.map(({ rule }) => rule));
  const currentRules = new Set(entries.map(({ rule }) => rule));
  const newRules = [...currentRules].filter((rule) => !originRules.has(rule));
  const missingFirstIntro = newRules.length > 0 && !/^#\s*first-intro:\s*\S+/m.test(currentText);
  const added = entries.filter(
    ({ fqcn, rule }) => originRules.has(rule) && !originKeys.has(`${fqcn}=${rule}`.toLowerCase()),
  );
  return { newRules, missingFirstIntro, added };
}

/** 比较起点: verify.mjs 传 HARNESS_BASE；--only 直跑无该 env 时回落到 main（同 verify fast 缺省基线） */
function currentBase() {
  const env = (process.env.HARNESS_BASE ?? "").trim();
  if (env) {
    return env;
  }
  const resolved = resolveChangeBase("main");
  return resolved.ok ? resolved.commit : "";
}

function selfTest() {
  const cases = [
    ["base 空 → 照跑", { base: "", changed: null }, false],
    ["读不到 diff → 照跑", { base: "b", changed: { ok: false } }, false],
    [
      "只改文档/测试/pom → 跳过",
      { base: "b", changed: { ok: true, files: ["docs/x.md", "server/src/test/java/com/jc/oa/A.java", "server/pom.xml"] } },
      true,
    ],
    [
      "改主代码 → 跑",
      { base: "b", changed: { ok: true, files: ["server/src/main/java/com/jc/oa/A.java"] } },
      false,
    ],
    ["改 PMD 基线 → 跑", { base: "b", changed: { ok: true, files: [BASELINE] } }, false],
  ];
  for (const [name, input, expectSkip] of cases) {
    const result = decide(input);
    if (result.skip !== expectSkip) {
      fail(`${RULE} --self-test: ${name} 期望 skip=${expectSkip} 实际 ${result.skip}`, 1);
    }
  }
  const filtered = filterMainJavaChanges(["server/src/main/java/com/jc/oa/A.java", "server/src/main/resources/x.xml"]);
  if (filtered.length !== 1 || filtered[0] !== "server/src/main/java/com/jc/oa/A.java") {
    fail(`${RULE} --self-test: 主代码筛选错 ${JSON.stringify(filtered)}`, 1);
  }
  const entries = parseBaseline("com.jc.oa.A=CyclomaticComplexity\ncom.jc.oa.Gone=CyclomaticComplexity\n");
  const stale = staleEntries(entries, (fqcn) => fqcn === "com.jc.oa.A");
  if (stale.length !== 1 || stale[0].fqcn !== "com.jc.oa.Gone") {
    fail(`${RULE} --self-test: 陈旧行未判出 ${JSON.stringify(stale)}`, 1);
  }
  const originText = "com.jc.oa.A=CyclomaticComplexity\n";
  const currentText = "com.jc.oa.A=CyclomaticComplexity\ncom.jc.oa.New=CyclomaticComplexity\n";
  const diff = diffBaseline(parseBaseline(currentText), originText, currentText);
  if (diff.added.length !== 1 || diff.added[0].fqcn !== "com.jc.oa.New" || diff.missingFirstIntro) {
    fail(`${RULE} --self-test: 新增行未判出 ${JSON.stringify(diff)}`, 1);
  }
  pass(`${RULE} --self-test 通过`);
}

const args = parseCheckArgs(process.argv.slice(2));
if (args.help) {
  console.log(`用法: node harness/checks/server-quality.mjs | --self-test
按改动范围跑后端 PMD 基线卫生 + PMD/CPD（check-quality.sh → mvn -q pmd:check pmd:cpd-check -DskipTests）：
有比较基线且无 server/src/main/java/**/*.java 与 ${BASELINE} 改动 = 跳过通过；读不到基线 = 照跑。
先查 PMD 基线卫生（陈旧行/只减不增，origin/main 只减不增 + first-intro 标记），再跑 pmd:check + cpd:check。`);
  process.exit(0);
}
if (args.selfTest) {
  selfTest();
  process.exit(0);
}

const base = currentBase();
const decision = decide({ base, changed: base ? changedFiles(base) : null });
if (decision.skip) {
  pass(`${RULE}: 跳过（${decision.reason}）`);
  process.exit(0);
}

const absBaseline = path.join(ROOT, BASELINE);
if (!fs.existsSync(absBaseline)) {
  fail(`${RULE}: 缺 PMD 基线 ${BASELINE}`, 2);
}
const baselineText = fs.readFileSync(absBaseline, "utf8");
let entries;
try {
  entries = parseBaseline(baselineText);
} catch (error) {
  fail(`${RULE}: ${error.message}`, 2);
}
const stale = staleEntries(entries, (fqcn) => fs.existsSync(`${path.join(ROOT, SRC_PREFIX, ...fqcn.split("."))}.java`));
if (stale.length > 0) {
  fail(`${RULE}: PMD 基线陈旧行——类不存在，删行:\n${stale.map(({ fqcn, rule }) => `  ${fqcn}=${rule}`).join("\n")}`, 2);
}
const origin = runCommand("git", ["show", `origin/main:${BASELINE}`], { cwd: ROOT });
if (origin.code === 0) {
  const diff = diffBaseline(entries, origin.stdout, baselineText);
  if (diff.missingFirstIntro) {
    fail(`${RULE}: 首次引入规则基线（${diff.newRules.join(", ")}）必须带头注标记: # first-intro: <分支名>`, 2);
  }
  if (diff.added.length > 0) {
    fail(
      `${RULE}: PMD 基线只减不增，新增 ${diff.added.length} 行（新超标当场修，不进基线）:\n` +
        diff.added.map((item) => `  ${item.fqcn}=${item.rule}`).join("\n"),
      2,
    );
  }
}
pass(`${RULE}: PMD 基线卫生绿（${entries.length} 行）`);

const result = runCommand("bash", [path.join(ROOT, SCRIPT)], { timeoutMs: 115000 });
if (result.code !== 0) {
  fail(`${RULE}: PMD/CPD 红（按 pmd:check / cpd:check 输出修；新超标当场修或拆，不进基线，CPD 阈值 165 只收紧）\n${result.stdout}${result.stderr}`, 2);
}
if (result.stdout.trim()) {
  console.log(result.stdout.trimEnd());
}
pass(`${RULE}: pmd:check + cpd:check 绿`);
