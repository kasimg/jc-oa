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
  runCommandAsync,
} from "./lib/core.mjs";

const RULE_ID = /^(root|server|web|app)\.[a-z0-9-]+(?:\.[a-z0-9-]+)*$/;
const TIERS = new Set(["fast", "full", "push", "hook"]);
const KINDS = new Set(["node", "cmd"]);

function validateRule(rule) {
  const errors = [];
  const push = (message) => errors.push(`${rule.id ?? "<无 id>"}: ${message}`);

  if (typeof rule.id !== "string" || !RULE_ID.test(rule.id)) {
    push("id 不合法（小写点分，前缀 root/server/web/app）");
  }
  if (typeof rule.title !== "string" || !rule.title.trim()) {
    push("缺 title");
  }
  if (!SCOPES.includes(rule.scope)) {
    push("scope 必须是 root/server/web/app");
  }
  if (!KINDS.has(rule.kind)) {
    push("kind 必须是 node/cmd");
  }
  if (!TIERS.has(rule.tier)) {
    push("tier 必须是 fast/full/push/hook");
  }
  if (!rule.id?.startsWith(`${rule.scope}.`)) {
    push(`id 前缀必须与 scope 一致（${rule.scope}.）`);
  }
  if (!Array.isArray(rule.check) || rule.check.length === 0 || !rule.check.every((item) => typeof item === "string")) {
    push("check 必须是非空字符串数组");
  } else if (rule.kind === "node") {
    if (!fs.existsSync(path.join(ROOT, rule.check[0]))) {
      push(`检查脚本不存在: ${rule.check[0]}`);
    }
  } else if (rule.kind === "cmd" && rule.check[0] === "bash" && rule.check[1] && rule.check[1] !== "-c") {
    const baseDir = rule.cwd ? path.resolve(ROOT, rule.cwd) : ROOT;
    if (!fs.existsSync(path.resolve(baseDir, rule.check[1]))) {
      push(`命令脚本不存在: ${rule.check[1]}`);
    }
  }
  if (rule.cwd !== undefined) {
    if (typeof rule.cwd !== "string" || !rule.cwd.trim() || !fs.existsSync(path.resolve(ROOT, rule.cwd))) {
      push(`cwd 目录不存在: ${rule.cwd}`);
    }
  }
  if (typeof rule.message !== "string" || !rule.message.trim()) {
    push("缺 message");
  }
  if (!Number.isFinite(rule.budgetMs) || rule.budgetMs <= 0) {
    push("budgetMs 必须是正数");
  }
  for (const fixture of rule.fixtures ?? []) {
    if (!fixture.file || !fs.existsSync(path.join(ROOT, fixture.file))) {
      push(`fixture 文件不存在: ${fixture.file ?? "<空>"}`);
    }
    if (fixture.expect !== 0 && fixture.expect !== 2) {
      push(`fixture ${fixture.name ?? fixture.file}: expect 只能是 0 或 2`);
    }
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
      push("triggerPaths 必须是非空路径前缀数组（无首尾斜杠）");
    }
  }
  return errors;
}

function fixtureTasks(rules) {
  const tasks = [];
  for (const rule of rules.filter((item) => item.kind === "node")) {
    const checkFile = path.join(ROOT, rule.check[0]);
    if (rule.selfTest === true) {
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

async function runFixtures(rules) {
  const tasks = fixtureTasks(rules);
  const results = new Array(tasks.length);
  let next = 0;
  const worker = async () => {
    while (next < tasks.length) {
      const index = next++;
      const task = tasks[index];
      results[index] = { task, result: await task.run() };
    }
  };
  await Promise.all(Array.from({ length: Math.min(8, tasks.length) }, worker));
  const errors = [];
  for (const { task, result } of results) {
    const { rule, fixture } = task;
    if (rule.selfTest === true) {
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
    "pre-commit": ["root.secrets.gitleaks", "hook --only"],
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
  const known = new Set([...Object.keys(hooks), "post-checkout"]);
  const hooksDir = path.join(ROOT, ".githooks");
  for (const name of fs.readdirSync(hooksDir)) {
    if (!known.has(name)) {
      errors.push(`.githooks/${name}: 未登记的 hook`);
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
      errors.push(`.githooks/post-checkout: 缺 ${needle}`);
    }
  }
  try {
    fs.accessSync(postCheckout, fs.constants.X_OK);
  } catch {
    errors.push(".githooks/post-checkout: 不可执行");
  }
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
  if (!skipFixtures) {
    errors.push(...(await runFixtures(rules)));
    for (const testScript of [
      path.join(HARNESS_DIR, "verify.selftest.mjs"),
      path.join(HARNESS_DIR, "lib", "change-scope.selftest.mjs"),
    ]) {
      const res = await runCommandAsync(process.execPath, [testScript], { timeoutMs: 300000 });
      if (res.code !== 0) {
        errors.push(`自测失败 ${path.basename(testScript)} (exit ${res.code})\n${res.stdout}${res.stderr}`);
      }
    }
  }
  validateOrphans(rules, errors);
  validateHooks(errors);

  if (errors.length > 0) {
    for (const error of errors) {
      console.error(`  ${error}`);
    }
    fail(`meta-check 失败 ${errors.length} 项`, 2);
  }
  pass(`meta-check 通过: ${rules.length} 条机器规则${skipFixtures ? "（自测跳过: harness 未改动）" : ""}`);
}

if (isMainModule(import.meta.url)) {
  if (process.argv.includes("--self-test")) {
    const rules = loadRules();
    const errors = rules.flatMap(validateRule);
    validateOrphans(rules, errors);
    validateHooks(errors);
    if (errors.length > 0) {
      for (const error of errors) console.error(`  ${error}`);
      fail(`meta-check --self-test 失败 ${errors.length} 项`, 2);
    }
    pass(`meta-check --self-test 通过（${rules.length} 条规则 schema/孤儿/hooks 自检）`);
  } else {
    await runMeta();
  }
}
