import fs from "node:fs";
import path from "node:path";
import { ROOT, fail, parseCheckArgs, pass, runCommand } from "../lib/core.mjs";
import { changedFiles, resolveChangeBase } from "../lib/change-base.mjs";

const RULE = "web.fast.type-aware";
// 单源: type-aware 两条规则与 ignore 面在 web/eslint.typeaware.js，本检查只管按改动文件挑目标 + 调执行脚本
const SCRIPT = "web/.agents/scripts/check-type-aware.sh";
const WEB_CODE = /^web\/(?:portal\/)?src\/.+\.(?:ts|vue)$/;
const WEB_PREFIX = "web/";

/** 改动文件筛选: 只认 web/src 与 web/portal/src 下的 .ts/.vue，并转成 web/ 相对路径（脚本会 cd 到 web/） */
const fileExists = (rel) => fs.existsSync(path.join(ROOT, "web", rel));

/** 改动文件筛选: 只认 web/src 与 web/portal/src 下的 .ts/.vue 且只留存续文件
 *  （git diff --name-only 带已删除路径，传给 ESLint 9 会因字面路径无匹配 NoFilesFoundError 误红），
 *  并转成 web/ 相对路径（脚本会 cd 到 web/）。exists 可注入便于 --self-test 纯函数测。 */
export function filterWebCodeChanges(files, exists = fileExists) {
  return files
    .filter((file) => WEB_CODE.test(file))
    .map((file) => file.slice(WEB_PREFIX.length))
    .filter((rel) => exists(rel));
}

/** 跳过判定（纯函数, --self-test 钉住）:
 *  base 空或读不到 diff = 不确定 → 无参全量（宁可多跑不放过）；有 base 且无存续的前端源码改动 → 跳过。 */
export function decide({ base, changed, exists = fileExists }) {
  if (!base || !changed?.ok) {
    return { skip: false, targets: null, reason: null };
  }
  const targets = filterWebCodeChanges(changed.files, exists);
  if (targets.length === 0) {
    return { skip: true, targets: [], reason: "无存续的 web 源码改动" };
  }
  return { skip: false, targets, reason: null };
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
  const all = () => true;
  const cases = [
    ["base 空 → 全量", { base: "", changed: null }, false],
    ["读不到 diff → 全量", { base: "b", changed: { ok: false } }, false],
    [
      "只改文档/测试/脚本 → 跳过",
      { base: "b", changed: { ok: true, files: ["docs/x.md", "web/tests/a.test.ts", "web/.agents/scripts/check-type-aware.sh"] }, exists: all },
      true,
    ],
    [
      "改 src/portal 源码 → 跑",
      { base: "b", changed: { ok: true, files: ["web/src/views/a.vue", "web/portal/src/b.ts", "web/package.json"] }, exists: all },
      false,
    ],
    [
      "只删源码文件 → 跳过（不拿不存续路径去喂 eslint）",
      { base: "b", changed: { ok: true, files: ["web/src/views/gone.vue"] }, exists: () => false },
      true,
    ],
  ];
  for (const [name, input, expectSkip] of cases) {
    const result = decide(input);
    if (result.skip !== expectSkip) {
      fail(`${RULE} --self-test: ${name} 期望 skip=${expectSkip} 实际 ${result.skip}`, 1);
    }
  }
  const targets = filterWebCodeChanges(
    ["web/src/views/a.vue", "web/portal/src/b.ts", "web/src/views/a.css"],
    all,
  );
  if (targets.join(",") !== "src/views/a.vue,portal/src/b.ts") {
    fail(`${RULE} --self-test: 改动文件筛选/路径归一错 ${JSON.stringify(targets)}`, 1);
  }
  const mixed = filterWebCodeChanges(
    ["web/src/views/a.vue", "web/src/views/deleted.vue"],
    (rel) => rel !== "src/views/deleted.vue",
  );
  if (mixed.join(",") !== "src/views/a.vue") {
    fail(`${RULE} --self-test: 已删除文件未被滤掉 ${JSON.stringify(mixed)}`, 1);
  }
  pass(`${RULE} --self-test 通过`);
}

const args = parseCheckArgs(process.argv.slice(2));
if (args.help) {
  console.log(`用法: node harness/checks/web-type-aware.mjs | --self-test
按改动文件跑 type-aware ESLint（check-type-aware.sh：有参只查这些文件，无参全量 lint:ta）：
有比较基线且无存续的 web/src、web/portal/src .ts/.vue 改动 = 跳过通过（已删除文件不传给 eslint）；读不到基线 = 无参全量。`);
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
const targets = decision.targets ?? [];
const result = runCommand("bash", [path.join(ROOT, SCRIPT), ...targets], { timeoutMs: 170000 });
if (result.code !== 0) {
  fail(`${RULE}: type-aware ESLint 红（按报错修 no-unnecessary-condition / restrict-template-expressions；不许 @ts-ignore，改了行为要跑定向 vitest）\n${result.stdout}${result.stderr}`, 2);
}
if (result.stdout.trim()) {
  console.log(result.stdout.trimEnd());
}
pass(`${RULE}: type-aware ESLint 绿（${targets.length > 0 ? `${targets.length} 个改动文件` : "全量 lint:ta"}）`);
