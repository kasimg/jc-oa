// 全仓 diff 密钥扫描闸（2026-12-15 harness 精简：原 server check-standards.sh 的 server diff 段
// 与 web check-web.sh 的全仓 diff 段合并为 root 一条，随 root 规则每次 fast 都跑，不再依赖作用域分流）。
// 口径：统一比较起点（基线 ref 与 HEAD 共同祖先）到工作区的新增行，已提交/暂存/未暂存一网打尽；
// 路径按 git 原文（core.quotepath=false）。gitleaks fail-closed（未装即红不跳过）。
// 配置 .gitleaks.toml（allowlist 继承 server 历史豁免路径）。fixture 模式喂单个样本文件给 gitleaks stdin。
import fs from "node:fs";
import path from "node:path";
import { ROOT, fail, fixtureText, parseCheckArgs, pass, runCommand } from "../lib/core.mjs";
import { resolveChangeBase } from "../lib/change-base.mjs";

const RULE = "root.secrets.gitleaks";
const CONFIG = path.join(ROOT, ".gitleaks.toml");
const args = parseCheckArgs(process.argv.slice(2));

if (args.help) {
  console.log(`用法: node harness/checks/gitleaks-diff.mjs | --fixture <文本文件>
无 --fixture: 对工作区 diff（及 HARNESS_BASE 基线的已提交 diff）喂 gitleaks stdin（fail-closed：未装即失败）。
--fixture <文件>: 对单个文件内容扫描（meta-check 正反例用）。`);
  process.exit(0);
}

function findGitleaks() {
  const probe = runCommand("gitleaks", ["version"], { timeoutMs: 15000 });
  if (!probe.error && probe.code === 0) {
    return "gitleaks";
  }
  const localBin = path.join(process.env.HOME ?? "", ".local/bin/gitleaks");
  if (fs.existsSync(localBin)) {
    return localBin;
  }
  return null;
}

const gitleaks = findGitleaks();
if (!gitleaks) {
  fail(`${RULE}: gitleaks 不可用（fail-closed，不跳过；装好后重跑）`);
}

// 与 .gitleaks.toml allowlist 同口径（gitleaks stdin 对 diff 路径不生效，脚本侧先按路径滤段）
const SKIP_PATHS = ["server/db/seed/", "server/docs/", "server/.agents/", "harness/fixtures/"];

function filterDiff(text) {
  return text
    .split(/(?=^diff --git )/m)
    .filter((part) => {
      const match = part.match(/^diff --git a\/(.+?) b\//);
      return !match || !SKIP_PATHS.some((prefix) => match[1].startsWith(prefix));
    })
    .join("");
}

function scan(text) {
  return runCommand(gitleaks, ["stdin", "-c", CONFIG, "--exit-code", "1", "--redact"], {
    input: text,
    timeoutMs: 60000,
  });
}

const fixture = fixtureText(args);
if (fixture !== null) {
  const result = scan(fixture);
  if (result.code === 0) {
    pass(`${RULE}: fixture 无密钥命中`);
    process.exit(0);
  }
  if (result.code === 1) {
    fail(`${RULE}: fixture 检出疑似密钥\n${result.stdout}${result.stderr}`, 2);
  }
  fail(`${RULE}: gitleaks 异常退出 code=${result.code}\n${result.stdout}${result.stderr}`);
}

const baseRef = (process.env.HARNESS_BASE ?? "").trim() || "main";
const base = resolveChangeBase(baseRef, { cwd: ROOT });
if (!base.ok) {
  fail(`${RULE}: ${base.error}`, 2);
}
const diff = runCommand("git", ["-c", "core.quotepath=false", "diff", base.commit, "-U0"], { cwd: ROOT });
if (diff.code !== 0) {
  fail(`${RULE}: git diff 读取失败: ${diff.stderr.trim()}`, 1);
}
const filtered = filterDiff(diff.stdout);
if (!filtered.trim()) {
  pass(`${RULE}: 无改动 diff（基线 ${base.commit.slice(0, 8)}）`);
  process.exit(0);
}
const result = scan(filtered);
if (result.code === 0) {
  pass(`${RULE}: 全仓 diff 无密钥命中`);
  process.exit(0);
}
if (result.code === 1) {
  fail(`${RULE}: gitleaks 命中敏感信息：新内容不许带口令/密钥（历史旧值路径已在 .gitleaks.toml 豁免）\n${result.stdout}${result.stderr}`, 2);
}
fail(`${RULE}: gitleaks 异常退出 code=${result.code}（fail-closed）\n${result.stdout}${result.stderr}`);
