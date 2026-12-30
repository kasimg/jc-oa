import fs from "node:fs";
import path from "node:path";
import {
  HARNESS_DIR,
  ROOT,
  SCOPES,
  fail,
  isMainModule,
  loadRules,
  pass,
  runCommand,
  runCommandAsync,
} from "./lib/core.mjs";

const RULE_ID = /^(root|server|web|app)\.[a-z0-9-]+(?:\.[a-z0-9-]+)*$/;
const TIERS = new Set(["fast", "full", "push", "hook", "none"]);
const KINDS = new Set(["node", "legacy"]);
const FIXTURE_POLICIES = new Set(["required", "self", "legacy-debt"]);
const REQUIRED_IDS = [
  "root.harness.meta",
  "root.harness.integrity",
  "root.git.commit-msg",
  "root.git.branch-flow",
  "root.git.branch-name",
  "root.git.private-remote",
  "root.git.no-direct-main-push",
  "server.fast.standards",
  "server.fast.checkstyle-archunit",
  "server.fast.pmd-cpd",
  "server.fast.safety-tag-guard",
  "server.full.migration-ddl",
  "server.full.safety",
  "server.full.diff-biz",
  "web.fast.check-web",
  "web.fast.perm-points",
  "web.fast.eslint",
  "web.fast.vitest",
  "web.fast.vue-tsc",
  "web.fast.vue-tsc-tests",
  "web.fast.type-aware",
];
// fast 预算上限（新闸上调须注明来由；2026-12-15 精简后值：root 删 tpl-candidates/manuals-registry/finish.friction + 加 gitleaks，web 删 style-audit，app 删 endpoints；
// 2026-12-16 棒审计：并发池 4 路常态实测下 web 重规则墙钟翻倍，重定 eslint 60s / vitest 70s / vue-tsc 60s / vue-tsc-tests 60s / docs 5s；
// 2026-12-21 质量前移：server 加 server.fast.pmd-cpd 20s、web 加 web.fast.type-aware 45s（取代原 full 层 type-aware），两域上限各加新规则预算；
// 2026-12-23 并入原 server.fast.pmd-baseline：预算 +1.5s 进 pmd-cpd 21.5s）
const FAST_BUDGET_MS = { root: 51500, server: 125000, web: 311000, app: 92000 };

function validateRule(rule) {
  const errors = [];
  const push = (message) => errors.push(`${rule.id ?? "<无 id>"}: ${message}`);

  if (typeof rule.id !== "string" || !RULE_ID.test(rule.id)) {
    push("id 不合法（小写点分，前缀 root/server/web/judgment）");
  }
  if (typeof rule.title !== "string" || !rule.title.trim()) {
    push("缺 title");
  }
  if (!SCOPES.includes(rule.scope)) {
    push("scope 必须是 root/server/web/app");
  }
  if (!KINDS.has(rule.kind)) {
    push("kind 必须是 node/legacy/judgment");
  }
  if (!TIERS.has(rule.tier)) {
    push("tier 必须是 fast/full/push/hook/none");
  }
  if (!FIXTURE_POLICIES.has(rule.fixturePolicy)) {
    push("fixturePolicy 必须是 required/self/legacy-debt/judgment");
  }

  if (!rule.id?.startsWith(`${rule.scope}.`)) {
    push(`id 前缀必须与 scope 一致（${rule.scope}.）`);
  }
  if (!Array.isArray(rule.check) || rule.check.length === 0 || !rule.check.every((item) => typeof item === "string")) {
    push("check 必须是非空字符串数组");
  } else if (rule.kind === "node") {
    const checkFile = path.join(ROOT, rule.check[0]);
    if (!fs.existsSync(checkFile)) {
      push(`检查脚本不存在: ${rule.check[0]}`);
    }
  } else if (rule.kind === "legacy") {
    if (rule.check[0] !== "bash") {
      push("legacy check 必须以 bash 开头");
    }
    const script = path.join(ROOT, rule.check[1] ?? "");
    if (!rule.check[1] || !fs.existsSync(script)) {
      push(`legacy 脚本不存在: ${rule.check[1] ?? "<空>"}`);
    }
  }
  if (typeof rule.message !== "string" || !rule.message.trim()) {
    push("缺 message");
  }
  if (!Number.isFinite(rule.budgetMs) || rule.budgetMs <= 0) {
    push("budgetMs 必须是正数");
  }
  if (rule.fixturePolicy === "required") {
    if (!Array.isArray(rule.fixtures) || rule.fixtures.length === 0) {
      push("fixturePolicy=required 必须有 fixtures");
    } else {
      const expected = rule.fixtures.map((fixture) => fixture.expect);
      if (!expected.includes(0)) {
        push("fixtures 缺 expect=0 的正例");
      }
      if (!expected.includes(2)) {
        push("fixtures 缺 expect=2 的反例");
      }
      for (const fixture of rule.fixtures) {
        if (!fixture.file || !fs.existsSync(path.join(ROOT, fixture.file))) {
          push(`fixture 文件不存在: ${fixture.file ?? "<空>"}`);
        }
        if (fixture.expect !== 0 && fixture.expect !== 2) {
          push(`fixture ${fixture.name ?? fixture.file}: expect 只能是 0 或 2`);
        }
      }
    }
  }
  if (rule.fixturePolicy === "self" && Array.isArray(rule.fixtures) && rule.fixtures.length > 0) {
    push("fixturePolicy=self 不需要 fixtures");
  }
  if (rule.fixturePolicy === "legacy-debt" && rule.kind !== "legacy") {
    push("legacy-debt 只能用于 kind=legacy");
  }
  if (rule.composite !== undefined && typeof rule.composite !== "boolean") {
    push("composite 必须是布尔值");
  }
  if (rule.composite === true && rule.tier !== "full") {
    push("composite=true 只能用于 full 层复合门禁");
  }
  if (rule.baseline && !fs.existsSync(path.join(ROOT, rule.baseline))) {
    push(`基线文件不存在: ${rule.baseline}`);
  }
  if (rule.triggerPaths !== undefined) {
    if (rule.scope !== "root") {
      push("triggerPaths 只对 scope=root 生效");
    } else if (
      !Array.isArray(rule.triggerPaths) ||
      rule.triggerPaths.length === 0 ||
      !rule.triggerPaths.every(
        (item) => typeof item === "string" && item.trim() && !item.startsWith("/") && !item.endsWith("/"),
      )
    ) {
      push("triggerPaths 必须是非空路径前缀数组（字符串非空、无首尾斜杠）");
    }
  }
  return errors;
}

function canonical(value) {
  if (Array.isArray(value)) {
    return `[${value.map(canonical).join(",")}]`;
  }
  if (value && typeof value === "object") {
    return `{${Object.keys(value).sort().map((key) => `${JSON.stringify(key)}:${canonical(value[key])}`).join(",")}}`;
  }
  return JSON.stringify(value);
}

let originMainChecked = null;
const originMainCache = new Map();

function originMainFile(rel) {
  if (originMainCache.has(rel)) {
    return originMainCache.get(rel);
  }
  let result;
  if (originMainChecked === null) {
    originMainChecked = runCommand("git", ["rev-parse", "--verify", "origin/main"], { cwd: ROOT }).code === 0;
  }
  if (!originMainChecked) {
    result = { error: "无法解析 origin/main（先 git fetch origin）" };
  } else {
    const show = runCommand("git", ["show", `origin/main:${rel}`], { cwd: ROOT });
    if (show.code !== 0) {
      // 路径不存在与读取失败区分：仅失败时补探一次 cat-file
      const exists = runCommand("git", ["cat-file", "-e", `origin/main:${rel}`], { cwd: ROOT });
      result = exists.code !== 0
        ? { missing: true }
        : { error: `读取 origin/main:${rel} 失败: ${show.stderr.trim()}` };
    } else {
      try {
        result = { data: JSON.parse(show.stdout) };
      } catch (error) {
        result = { error: `origin/main:${rel} 不是合法 JSON: ${error.message}` };
      }
    }
  }
  originMainCache.set(rel, result);
  return result;
}

function checkOnlyShrink(errors, rel, currentEntries, originEntries, firstIntroduced) {
  const origin = originMainFile(rel);
  if (origin.error) {
    errors.push(`${rel}: ${origin.error}`);
    return;
  }
  if (origin.missing) {
    if (!firstIntroduced) {
      errors.push(`${rel}: 首次引入基线必须写 firstIntroduced（说明从哪条分支开始）`);
    }
    return;
  }
  const allowed = new Set(originEntries.map(canonical));
  const added = currentEntries.filter((entry) => !allowed.has(canonical(entry)));
  if (added.length > 0) {
    errors.push(`${rel}: 基线只减不增，新增 ${added.length} 条: ${added.map(canonical).join(", ")}`);
  }
}

function validateLegacyBaselines(rules, errors) {
  const byFile = new Map();
  for (const rule of rules.filter((item) => item.fixturePolicy === "legacy-debt")) {
    if (!rule.baseline) {
      errors.push(`${rule.id}: legacy-debt 必须登记 baseline`);
      continue;
    }
    if (!byFile.has(rule.baseline)) {
      byFile.set(rule.baseline, []);
    }
    byFile.get(rule.baseline).push(rule);
  }
  for (const [rel, debtRules] of byFile) {
    if (!fs.existsSync(path.join(ROOT, rel))) {
      errors.push(`缺 ${rel}`);
      continue;
    }
    let data;
    try {
      data = JSON.parse(fs.readFileSync(path.join(ROOT, rel), "utf8"));
    } catch (error) {
      errors.push(`${rel}: 不是合法 JSON: ${error.message}`);
      continue;
    }
    if (!Array.isArray(data.entries)) {
      errors.push(`${rel}: entries 必须是数组`);
      continue;
    }
    const entries = new Map(data.entries.map((entry) => [entry.rule, entry]));
    for (const rule of debtRules) {
      if (!entries.has(rule.id)) {
        errors.push(`${rel}: legacy-debt 规则未登记: ${rule.id}`);
      }
    }
    for (const [id, entry] of entries) {
      const rule = rules.find((item) => item.id === id);
      if (!rule || rule.fixturePolicy !== "legacy-debt" || rule.baseline !== rel) {
        errors.push(`${rel}: 条目指向非本基线 legacy-debt 规则: ${id}`);
      }
      if (!entry.reason || !entry.reason.trim()) {
        errors.push(`${rel}: ${id} 缺 reason`);
      }
    }
    if (!data.ticket || !data.ticket.trim()) {
      errors.push(`${rel}: 缺 ticket`);
    }
    checkOnlyShrink(
      errors,
      rel,
      [...entries.keys()].sort(),
      (originMainFile(rel).data?.entries ?? []).map((entry) => entry.rule).sort(),
      data.firstIntroduced,
    );
  }
}

function fixtureTasks(rules) {
  const tasks = [];
  for (const rule of rules.filter((item) => item.kind !== "judgment")) {
    const checkFile = path.join(ROOT, rule.check[0]);
    if (rule.fixturePolicy === "self") {
      tasks.push({ rule, run: () => runCommandAsync(process.execPath, [checkFile, "--self-test"], { timeoutMs: 60000 }) });
      continue;
    }
    for (const fixture of rule.fixtures ?? []) {
      const fixtureFile = path.join(ROOT, fixture.file);
      tasks.push({
        rule,
        fixture,
        run: () => runCommandAsync(process.execPath, [checkFile, "--fixture", fixtureFile], { env: fixture.env ?? {}, timeoutMs: 30000 }),
      });
    }
  }
  return tasks;
}

// 并行跑 fixtures/self-test（并发 8，避免一次起百来个 node 进程）：冷启占大头，墙钟从 ~50s 压到秒级。
async function runFixtures(rules) {
  const tasks = fixtureTasks(rules);
  const results = new Array(tasks.length);
  let next = 0;
  const worker = async () => {
    while (next < tasks.length) {
      const index = next++;
      const task = tasks[index];
      const result = await task.run();
      results[index] = { task, result };
    }
  };
  await Promise.all(Array.from({ length: Math.min(8, tasks.length) }, worker));
  const errors = [];
  for (const { task, result } of results) {
    const { rule, fixture } = task;
    if (rule.fixturePolicy === "self") {
      if (result.code !== 0) {
        errors.push(`${rule.id}: --self-test 失败 (exit ${result.code})\n${result.stdout}${result.stderr}`);
      }
      continue;
    }
    if (result.code !== fixture.expect) {
      errors.push(
        `${rule.id}: fixture ${fixture.name ?? fixture.file} 期望 exit ${fixture.expect}，实际 ${result.code}\n${result.stdout}${result.stderr}`,
      );
    }
  }
  return errors;
}


function validateOrphans(rules, errors) {
  const checksDir = path.join(HARNESS_DIR, "checks");
  const referenced = new Set(
    rules.filter((rule) => rule.kind === "node").map((rule) => path.basename(rule.check[0])),
  );
  for (const file of fs.readdirSync(checksDir).filter((name) => name.endsWith(".mjs"))) {
    if (!referenced.has(file)) {
      errors.push(`孤儿检查脚本（没有规则引用）: harness/checks/${file}`);
    }
  }
}

function validateHooks(errors) {
  const hooks = {
    "pre-commit": ["fast", "hook --only"],
    "pre-push": ["push"],
    "commit-msg": ["root.git.commit-msg"],
  };
  for (const [name, needles] of Object.entries(hooks)) {
    const rel = `.githooks/${name}`;
    const file = path.join(ROOT, rel);
    if (!fs.existsSync(file)) {
      errors.push(`缺 hook: ${rel}`);
      continue;
    }
    const text = fs.readFileSync(file, "utf8");
    if (!text.includes("harness/verify.mjs")) {
      errors.push(`${rel}: 必须调用 harness/verify.mjs`);
    }
    for (const needle of needles) {
      if (!text.includes(needle)) {
        errors.push(`${rel}: 缺 ${needle}`);
      }
    }
    if (text.includes("harness/checks/")) {
      errors.push(`${rel}: 不许直接调 harness/checks（统一走编排器）`);
    }
    try {
      fs.accessSync(file, fs.constants.X_OK);
    } catch {
      errors.push(`${rel}: 不可执行`);
    }
  }
  // post-checkout 是唯一自带逻辑的钩子（不调编排器）: 钉存在/可执行 + 补拷三件本机配置与刷新过期依赖；
  // 新工作树缺依赖由 verify 按作用域懒装，两边能力缺一即红。
  const known = new Set([...Object.keys(hooks), "post-checkout"]);
  const hooksDir = path.join(ROOT, ".githooks");
  for (const name of fs.readdirSync(hooksDir)) {
    if (!known.has(name)) {
      errors.push(`.githooks/${name}: 未登记的 hook（在 meta-check.validateHooks 里登记并钉住行为）`);
    }
  }
  const postCheckout = path.join(hooksDir, "post-checkout");
  if (!fs.existsSync(postCheckout)) {
    errors.push("缺 hook: .githooks/post-checkout");
    return;
  }
  const text = fs.readFileSync(postCheckout, "utf8");
  for (const needle of ["server/dev-env.local", "app/.env.development.local", "pnpm install"]) {
    if (!text.includes(needle)) {
      errors.push(`.githooks/post-checkout: 缺 ${needle}（新 worktree 自动补本机配置/刷新过期依赖的能力被削）`);
    }
  }
  const verifyText = fs.readFileSync(path.join(ROOT, "harness/verify.mjs"), "utf8");
  for (const needle of ["pnpm install", "node_modules"]) {
    if (!verifyText.includes(needle)) {
      errors.push(`harness/verify.mjs: 缺 ${needle}（按作用域懒装依赖的能力被削）`);
    }
  }
  if (text.includes("harness/checks/")) {
    errors.push(".githooks/post-checkout: 不许直接调 harness/checks");
  }
  try {
    fs.accessSync(postCheckout, fs.constants.X_OK);
  } catch {
    errors.push(".githooks/post-checkout: 不可执行");
  }
}

function checkFastBudget(rules, errors) {
  const totals = {};
  for (const scope of SCOPES) {
    const total = rules
      .filter((rule) => rule.scope === scope && (rule.tier === "fast" || rule.tier === "hook"))
      .reduce((sum, rule) => sum + (rule.budgetMs ?? 0), 0);
    totals[scope] = total;
    if (total > FAST_BUDGET_MS[scope]) {
      errors.push(`fast 预算超限: ${scope} ${total}ms > ${FAST_BUDGET_MS[scope]}ms`);
    }
  }
  console.log(`  fast 预算: root ${totals.root}ms / server ${totals.server}ms / web ${totals.web}ms / app ${totals.app}ms`);
}

async function runMeta() {
  const rules = loadRules();
  const errors = [];
  const skipFixtures = process.env.HARNESS_UNCHANGED === "1";
  const ids = new Set();
  for (const rule of rules) {
    if (ids.has(rule.id)) {
      errors.push(`重复 id: ${rule.id}`);
    }
    ids.add(rule.id);
    errors.push(...validateRule(rule));
  }
  for (const id of REQUIRED_IDS) {
    if (!ids.has(id)) {
      errors.push(`缺必备规则: ${id}`);
    }
  }
  if (!skipFixtures) {
    errors.push(...(await runFixtures(rules)));
    // Windows 本机 (win-native) selftest 实测 2m16s (>120s 旧上限会误杀); 与 root.harness.meta timeoutMs 对齐 300s
    const behavior = await runCommandAsync(process.execPath, [path.join(HARNESS_DIR, "lib", "change-scope.selftest.mjs")], {
      timeoutMs: 300000,
    });
    if (behavior.code !== 0) {
      errors.push(`临时 Git 仓行为自测失败 (exit ${behavior.code})\n${behavior.stdout}${behavior.stderr}`);
    }
  }
  validateLegacyBaselines(rules, errors);
  validateOrphans(rules, errors);
  validateHooks(errors);
  checkFastBudget(rules, errors);

  if (errors.length > 0) {
    for (const error of errors) {
      console.error(`  ${error}`);
    }
    fail(`meta-check 失败 ${errors.length} 项`, 2);
  }
  pass(`meta-check 通过: ${rules.length} 条机器规则${skipFixtures ? "（fixtures 跳过: harness 未改动）" : ""}`);
}

function selfTest() {
  const good = {
    id: "root.demo.rule",
    title: "demo",
    scope: "root",
    kind: "node",
    tier: "fast",
    check: ["harness/checks/branch-name.mjs"],
    fixturePolicy: "self",
    fixtures: [],
    baseline: null,
    budgetMs: 1000,
    message: "demo",
  };
  const bad = { ...good, id: "bad", tier: "nope", check: null };
  if (validateRule(good).length !== 0) {
    fail("meta-check self-test: 正例未通过", 1);
  }
  if (validateRule(bad).length === 0) {
    fail("meta-check self-test: 反例未拦住", 1);
  }
  if (validateRule({ ...good, triggerPaths: ["harness", ".githooks"] }).length !== 0) {
    fail("meta-check self-test: triggerPaths 正例未通过", 1);
  }
  for (const triggerPaths of [[], ["harness/"], ["/harness"], [""]]) {
    if (validateRule({ ...good, triggerPaths }).length === 0) {
      fail(`meta-check self-test: triggerPaths 反例未拦住 ${JSON.stringify(triggerPaths)}`, 1);
    }
  }
  pass("meta-check self-test 通过");
}

if (isMainModule(import.meta.url)) {
  if (process.argv.includes("--self-test")) {
    selfTest();
  } else {
    await runMeta();
  }
}
