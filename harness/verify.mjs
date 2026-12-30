import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import {
  ROOT,
  SCOPES,
  currentBranch,
  gitOutput,
  isMainModule,
  loadRules,
  readStdin,
  runCommand,
  runCommandAsync,
} from "./lib/core.mjs";
import { acquireVerifyLock } from "./lib/verify-lock.mjs";
import { changedFiles, resolveChangeBase } from "./lib/change-base.mjs";
import { dropCompositeCovered, isNonDoc, scopeTouched } from "./lib/rule-scope.mjs";

const MODES = new Set(["fast", "full", "push", "hook"]);
const STATE_DIR = process.env.HARNESS_STATE_DIR || path.join(os.homedir(), ".local", "state", "jc-oa-dev");
const REPORT_FILE = path.join(STATE_DIR, "harness-last.json");
// fast 绿单独留痕 (hook 模式会覆盖 harness-last.json): finish.sh step 2 同分支同树可复用，免重复跑
const FAST_REPORT_FILE = path.join(STATE_DIR, "harness-fast-last.json");
const DEFAULT_FAST_BASE = "main";
const OUTPUT_LIMIT = 12000;

function usage(message) {
  if (message) {
    console.error(`✘ ${message}`);
  }
  console.error(
    [
      "用法: node harness/verify.mjs <fast|full|push|hook> [选项]",
      "",
      "模式:",
      "  fast   提交前快门禁（root 全跑；server/web/app 按改动路径分流）",
      "  full   数据安全 + 发版界限 + diff 业务流门禁（默认精准范围；加 --all 跑全量集成测试兜底）",
      "  push   pre-push：远端安全规则 + 快门禁（full 只在发版链或手动按需跑）",
      "  hook   钩子点规则（分支位/分支名/提交信息，配合 --only）",
      "",
      "选项:",
      "  --scope root,server,web,app 只跑指定作用域（显式指定时不按改动分流）",
      "  --changed [基线]          按 git diff 分流（fast 缺省基线 main；显式 --changed 无参 = HEAD）",
      "  --all                     full 模式下跑全量非 ArchUnit 集成测试兜底",
      "  --only <规则id>           只跑指定规则，可重复或逗号分隔",
      "  --arg <值>                透传给检查脚本（如 commit-msg 的文件路径）",
      "  --shadow                  只报告不阻断（exit 0）",
      "  --list                    列出全部规则",
      "  --explain <规则id>        输出规则详情",
      "  --help                    本帮助",
    ].join("\n"),
  );
  process.exit(message ? 2 : 0);
}

function parseArgs(argv) {
  const opts = {
    mode: null,
    scopes: null,
    changed: null,
    all: false,
    only: [],
    arg: null,
    shadow: false,
    list: false,
    explain: null,
    help: false,
  };
  const positionals = [];
  for (let i = 0; i < argv.length; i += 1) {
    const token = argv[i];
    const eq = token.indexOf("=");
    const flag = eq > 0 ? token.slice(0, eq) : token;
    const inline = eq > 0 ? token.slice(eq + 1) : null;
    const value = () => {
      if (inline !== null) {
        return inline;
      }
      const next = argv[++i];
      if (next === undefined || next.startsWith("-")) {
        usage(`${flag} 缺参数`);
      }
      return next;
    };
    if (flag === "--scope") {
      opts.scopes = value().split(",").map((item) => item.trim()).filter(Boolean);
    } else if (flag === "--changed") {
      const next = argv[i + 1];
      if (next !== undefined && !next.startsWith("-")) {
        opts.changed = next;
        i += 1;
      } else {
        opts.changed = "HEAD";
      }
    } else if (flag === "--all") {
      opts.all = true;
    } else if (flag === "--only") {
      opts.only.push(...value().split(",").map((item) => item.trim()).filter(Boolean));
    } else if (flag === "--arg") {
      opts.arg = value();
    } else if (flag === "--shadow") {
      opts.shadow = true;
    } else if (flag === "--list") {
      opts.list = true;
    } else if (flag === "--explain") {
      opts.explain = value();
    } else if (flag === "--help" || flag === "-h") {
      opts.help = true;
    } else if (flag.startsWith("-")) {
      usage(`未知选项: ${token}`);
    } else {
      positionals.push(token);
    }
  }
  if (positionals.length > 1) {
    usage(`多余参数: ${positionals.slice(1).join(" ")}`);
  }
  if (positionals.length === 1) {
    if (!MODES.has(positionals[0])) {
      usage(`未知模式: ${positionals[0]}`);
    }
    opts.mode = positionals[0];
  }
  if (opts.scopes) {
    for (const scope of opts.scopes) {
      if (!SCOPES.includes(scope)) {
        usage(`未知作用域: ${scope}`);
      }
    }
  }
  return opts;
}

function tierMatches(rule, mode) {
  if (mode === "hook") {
    return rule.tier === "hook";
  }
  if (mode === "fast") {
    return rule.tier === "fast";
  }
  if (mode === "full") {
    // full 只跑慢层 + 保留 migration-ddl 兜底（migration-ddl 已前移 fast，发版 full 仍同步校验）
    return rule.tier === "full" || rule.id === "server.full.migration-ddl";
  }
  if (mode === "push") {
    if (process.env.FINISH_PUSH === "1") {
      return rule.tier === "push";
    }
    return rule.tier === "push" || rule.tier === "fast";
  }
  return false;
}

function changedPaths(base) {
  // 统一比较起点 = 基线与 HEAD 的共同祖先（不可变 commit），diff 到工作区（含已提交/暂存/未暂存）再补未跟踪文件
  const baseInfo = resolveChangeBase(base);
  if (!baseInfo.ok) {
    console.error(`✘ ${baseInfo.error}（先 git fetch 或检查基线）`);
    process.exit(2);
  }
  const result = changedFiles(baseInfo.commit);
  if (!result.ok) {
    console.error(`✘ ${result.error}（先 git fetch 或检查基线）`);
    process.exit(2);
  }
  return { baseCommit: baseInfo.commit, files: result.files };
}

export { isNonDoc };

// 2026-12-24 full 精准化后放开手动/日常按 diff 跑（保留隧道防误跑闸 OA_ALLOW_TUNNEL）；此导出保持兼容不再拦
export function fullGateError() {
  return null;
}

function selectRules(opts, all) {
  const selected = opts.only.length
    ? all.filter((rule) => opts.only.includes(rule.id))
    : all.filter((rule) => rule.kind !== "judgment" && tierMatches(rule, opts.mode));
  if (opts.only.length) {
    const missing = opts.only.filter((id) => !all.some((rule) => rule.id === id));
    if (missing.length > 0) {
      usage(`未知规则: ${missing.join(", ")}`);
    }
    const judgment = selected.filter((rule) => rule.kind === "judgment");
    if (judgment.length > 0) {
      usage(`判断项不能机器执行（走 harness/generated/checklist.md）: ${judgment.map((rule) => rule.id).join(", ")}`);
    }
  }
  const scoped = opts.scopes ? selected.filter((rule) => opts.scopes.includes(rule.scope)) : selected;
  return opts.only.length ? scoped : dropCompositeCovered(scoped);
}

function truncate(text) {
  if (!text) {
    return "";
  }
  const trimmed = text.trimEnd();
  return trimmed.length > OUTPUT_LIMIT ? `…（截断）\n${trimmed.slice(-OUTPUT_LIMIT)}` : trimmed;
}

function commandLine(rule) {
  if (rule.kind === "legacy") {
    return rule.check.join(" ");
  }
  return `node ${rule.check[0]}`;
}

function writeReport(report, file = REPORT_FILE) {
  try {
    fs.mkdirSync(STATE_DIR, { recursive: true });
    fs.writeFileSync(file, `${JSON.stringify(report, null, 2)}\n`);
    return true;
  } catch (error) {
    console.error(`⚠ 报告写入失败（${file}）: ${error.message}`);
    return false;
  }
}

function listRules(all) {
  console.log("id\t层级\t作用域\t类型\t检查");
  for (const rule of all) {
    console.log([rule.id, rule.tier, rule.scope, rule.kind, rule.kind === "judgment" ? "-" : commandLine(rule)].join("\t"));
  }
}

function explainRule(all, id) {
  const rule = all.find((item) => item.id === id);
  if (!rule) {
    usage(`未知规则: ${id}`);
  }
  console.log(JSON.stringify(rule, null, 2));
  if (rule.doc) {
    console.log(`\n文档: ${rule.doc}`);
  }
}

export function touchesHarness(paths) {
  return paths.some((file) =>
    file.startsWith("harness/") ||
    file === "app/package.json" ||
    file === "scripts/finish.sh" ||
    /^(server|web|app)\/\.agents\/scripts\//.test(file)
  );
}

// 仅当工作区=暂存区且无未跟踪文件时，index 树才是即将提交/已提交的树，可留给 finish 复用 fast 结论
function indexTreeIfClean() {
  if (gitOutput(["diff", "--quiet"]) !== "") {
    return null;
  }
  if ((gitOutput(["ls-files", "--others", "--exclude-standard"]) ?? "").trim() !== "") {
    return null;
  }
  return gitOutput(["write-tree"]);
}

function depsStale(scope) {
  const dir = path.join(ROOT, scope);
  const modules = path.join(dir, "node_modules");
  if (!fs.existsSync(modules)) {
    return true;
  }
  const lock = path.join(dir, "pnpm-lock.yaml");
  return fs.existsSync(lock) && fs.statSync(lock).mtimeMs > fs.statSync(modules).mtimeMs;
}

// 按作用域懒装依赖：只有选中 web/app 规则且 node_modules 缺失/过期时才 pnpm install
function ensureDeps(rules) {
  for (const scope of ["web", "app"]) {
    if (!rules.some((rule) => rule.scope === scope) || !depsStale(scope)) {
      continue;
    }
    const dir = path.join(ROOT, scope);
    console.log(`↻ ${scope}/node_modules 缺失或过期，pnpm install ...`);
    const result = runCommand("pnpm", ["install"], { cwd: dir, timeoutMs: 300000 });
    if (result.code !== 0) {
      console.error(truncate(result.stdout));
      console.error(truncate(result.stderr));
      console.error(`✘ ${scope} 依赖安装失败 — 手动: cd ${scope} && pnpm install`);
      process.exit(1);
    }
    fs.utimesSync(path.join(dir, "node_modules"), new Date(), new Date());
  }
}

async function main() {
  const opts = parseArgs(process.argv.slice(2));
  if (opts.help) {
    usage();
  }
  const all = loadRules();
  if (opts.list) {
    listRules(all);
    return;
  }
  if (opts.explain) {
    explainRule(all, opts.explain);
    return;
  }
  opts.mode = opts.mode ?? "fast";
  const gateError = fullGateError(opts.mode);
  if (gateError) {
    console.error(`✘ ${gateError}`);
    process.exit(2);
  }
  if (process.env.FINISH_PUSH === "1" && opts.mode !== "push") {
    console.error("⚠ FINISH_PUSH=1 只用于 finish 的 push 步骤，当前模式照常执行");
  }
  if (opts.mode === "fast" && opts.changed === null && !opts.scopes && opts.only.length === 0) {
    opts.changed = DEFAULT_FAST_BASE;
  }

  const changedResult = opts.changed ? changedPaths(opts.changed) : null;
  const changed = changedResult ? changedResult.files : null;
  // harness/检查脚本/finish.sh 未改时 meta-check fixtures 结论不变，跳过省重复耗时
  let harnessUnchanged = false;
  if (changed) {
    harnessUnchanged = !touchesHarness(changed);
  } else if (opts.mode === "fast" || opts.mode === "push") {
    if (gitOutput(["rev-parse", "--verify", "origin/main"])) {
      harnessUnchanged = !touchesHarness(changedPaths("origin/main").files);
    }
  }
  let rules = selectRules(opts, all);
  if (changed && !opts.scopes) {
    rules = rules.filter((rule) => scopeTouched(rule, changed));
  }
  if (rules.length === 0) {
    console.log(`===== harness verify [${opts.mode}] 无适用规则 =====`);
    return;
  }
  // 同 worktree 互斥：两根棒/残留进程同时跑会并发写 target 与 vite 临时文件；hook 模式快且不写构建目录，不拿锁
  if (opts.mode !== "hook") {
    let release;
    try {
      release = await acquireVerifyLock({ root: ROOT, stateDir: STATE_DIR });
    } catch (error) {
      console.error(`✘ ${error.message}`);
      process.exit(2);
    }
    process.on("exit", release);
    for (const [sig, code] of [["SIGINT", 130], ["SIGTERM", 143]]) {
      process.on(sig, () => {
        release();
        process.exit(code);
      });
    }
  }
  ensureDeps(rules);

  const metaRunsFixtures = !harnessUnchanged && rules.some((rule) => rule.id === "root.harness.meta");
  const matrixCovered = metaRunsFixtures && rules.some((rule) => rule.id === "root.harness.integrity");
  const mergeFullServer = opts.mode === "full" && !opts.all
    && rules.some((rule) => rule.id === "server.full.safety")
    && rules.some((rule) => rule.id === "server.full.diff-biz");
  const mergedStateFile = mergeFullServer
    ? path.join(os.tmpdir(), `oa-full-merged-${process.pid}-${Date.now()}.json`)
    : "";
  const branch = currentBranch() ?? "HEAD";
  const indexTree = indexTreeIfClean();
  const startedAt = new Date().toISOString();
  const started = performance.now();
  let stdinText;
  const wantStdin = rules.some((rule) => rule.stdin === true);
  const results = new Array(rules.length);
  const slotOf = new Map(rules.map((rule, idx) => [rule.id, idx]));

  console.log(`===== harness verify [${opts.mode}] branch=${branch}${changed ? ` changed=${opts.changed} (${changed.length} 个文件)` : ""} =====`);

  const runOne = async (rule) => {
    const [command, ...args] = rule.check;
    const checkArgs = [...args];
    if (rule.kind !== "legacy" && opts.arg !== null) {
      checkArgs.push("--arg", opts.arg);
    }
    let input;
    if (rule.stdin === true) {
      if (stdinText === undefined) {
        stdinText = readStdin() ?? "";
      }
      input = stdinText;
    }
    const relativeCommand = rule.kind === "legacy" ? command : `node ${command}`;
    console.log(`▶ [${rule.id}] ${relativeCommand} ${checkArgs.filter((arg) => arg !== "--arg").join(" ")}`.trimEnd());
    const result = await runCommandAsync(
      command === "bash" ? "bash" : process.execPath,
      command === "bash" ? checkArgs : [command, ...checkArgs],
      {
        input,
        env: {
          HARNESS_RULE_ID: rule.id,
          HARNESS_MODE: opts.mode,
          HARNESS_UNCHANGED: harnessUnchanged ? "1" : "0",
          HARNESS_MATRIX_COVERED: matrixCovered ? "1" : "0",
          HARNESS_BASE: changedResult?.baseCommit ?? "",
          HARNESS_FULL_ALL: opts.all ? "1" : "0",
          HARNESS_FULL_MERGED: mergeFullServer ? "1" : "0",
          HARNESS_FULL_MERGED_FILE: mergedStateFile,
        },
        timeoutMs: rule.timeoutMs ?? 120000,
      },
    );
    const overBudget = result.durationMs > (rule.budgetMs ?? Infinity);
    const ok = result.code === 0;
    if (ok) {
      console.log(`✔ ${rule.id} 通过 (${result.durationMs}ms${overBudget ? `，超预算 ${rule.budgetMs}ms` : ""})`);
    } else {
      console.error(`✘ ${rule.id} 失败 (exit ${result.code}, ${result.durationMs}ms)`);
      if (result.stdout.trim()) {
        console.error(truncate(result.stdout));
      }
      if (result.stderr.trim()) {
        console.error(truncate(result.stderr));
      }
      console.error(`↳ ${rule.message}`);
    }
    return {
      id: rule.id,
      title: rule.title,
      scope: rule.scope,
      tier: rule.tier,
      code: result.code,
      durationMs: result.durationMs,
      budgetMs: rule.budgetMs ?? null,
      overBudget,
      ok,
      stdout: truncate(result.stdout),
      stderr: truncate(result.stderr),
    };
  };

  if (opts.mode === "hook" || opts.mode === "full" || rules.length === 1) {
    // 钩子/单规则/full 串行（full 含多条 server Maven 规则，串行避免并发写 target 与争抢 CPU/内存）
    try {
      for (const [idx, rule] of rules.entries()) {
        results[idx] = await runOne(rule);
      }
    } finally {
      if (mergedStateFile && fs.existsSync(mergedStateFile)) {
        try {
          fs.unlinkSync(mergedStateFile);
        } catch {
          // 临时状态文件清理失败不影响门禁结论
        }
      }
    }
  } else {
    // 规则并发池：各检查互不写同一构建目录（Maven target / vite dist 各只属一条规则），
    // 并发上限 4 防 CPU 争抢；重规则（budget 大）先入池减少尾部等待，墙钟 = 最慢规则而非串行总和。
    // OA_VERIFY_CONCURRENCY 环境变量可降并发（Windows 满载假红时收工重跑用，如 =2/1 消争抢；
    // 2026-12-17 固资数据权限刀；缺省仍 4 不变）。
    const CONCURRENCY = Number(process.env.OA_VERIFY_CONCURRENCY) > 0
      ? Number(process.env.OA_VERIFY_CONCURRENCY) : 4;
    console.log(`↕ 规则并发（上限 ${CONCURRENCY}）`);
    const queue = [...rules].sort((a, b) => (b.budgetMs ?? 0) - (a.budgetMs ?? 0));
    let next = 0;
    const worker = async () => {
      while (next < queue.length) {
        const rule = queue[next++];
        results[slotOf.get(rule.id)] = await runOne(rule);
      }
    };
    await Promise.all(Array.from({ length: Math.min(CONCURRENCY, queue.length) }, worker));
  }

  const durationMs = Math.round(performance.now() - started);
  const failed = results.filter((item) => !item.ok);
  const over = results.filter((item) => item.overBudget);
  const ok = failed.length === 0;
  const report = {
    schemaVersion: 1,
    mode: opts.mode,
    shadow: opts.shadow,
    branch,
    base: opts.changed,
    baseCommit: changedResult?.baseCommit ?? null,
    // 跑门禁时的分支树哈希: finish 新鲜度闸用它判定「确认前预跑的 full 是否仍覆盖当前树」
    headTree: gitOutput(["rev-parse", "HEAD^{tree}"]),
    baseTree: changedResult ? gitOutput(["rev-parse", `${changedResult.baseCommit}^{tree}`]) : null,
    indexTree,
    changedFiles: changed,
    scopes: opts.scopes,
    only: opts.only,
    startedAt,
    durationMs,
    ok,
    results,
  };
  writeReport(report);
  if (opts.mode === "fast" && ok) {
    writeReport(report, FAST_REPORT_FILE);
  }

  if (!ok) {
    console.error(`===== 门禁未通过: ${failed.length}/${results.length} 项失败 (${durationMs}ms) =====`);
    if (opts.shadow) {
      console.log("shadow 模式：失败不阻断");
      return;
    }
    process.exit(1);
  }
  if (over.length > 0) {
    console.error(`⚠ 超预算 ${over.length} 项: ${over.map((item) => `${item.id} ${item.durationMs}ms>${item.budgetMs}ms`).join(", ")}`);
  }
  console.log(`===== 全绿 [${opts.mode}] ${results.length} 条 (${durationMs}ms) =====`);
}

if (isMainModule(import.meta.url)) {
  await main();
}
