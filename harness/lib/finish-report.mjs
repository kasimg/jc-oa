// 收工 fast 报告复用判定：同分支同树、共同祖先到工作区覆盖完整、预期规则逐项成功、拒绝脏树/缺项/失败报告。
// CLI: node harness/lib/finish-report.mjs <报告文件> <分支> <仓根> [mainRef]
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";
import { loadRules, runCommand } from "./core.mjs";
import { changedFiles, resolveChangeBase } from "./change-base.mjs";
import { dropCompositeCovered, scopeTouched } from "./rule-scope.mjs";

function git(cwd, args) {
  const result = runCommand("git", args, { cwd });
  return result.code === 0 ? result.stdout.trim() : null;
}

export function expectedFastRuleIds(changedPaths) {
  const selected = loadRules().filter((rule) => rule.kind !== "judgment" && rule.tier === "fast");
  return dropCompositeCovered(selected)
    .filter((rule) => scopeTouched(rule, changedPaths))
    .map((rule) => rule.id)
    .sort();
}

export function validateFastReport({ reportFile, branch, root, mainRef = "main" }) {
  let report;
  try {
    report = JSON.parse(fs.readFileSync(reportFile, "utf8"));
  } catch (error) {
    return { ok: false, reason: `报告不可读: ${error.message}` };
  }
  if (!report || typeof report !== "object") {
    return { ok: false, reason: "报告格式无效" };
  }
  if (report.ok !== true || report.mode !== "fast" || report.branch !== branch) {
    return { ok: false, reason: "报告失败或不属于当前分支/模式" };
  }
  if (report.scopes !== null || !Array.isArray(report.only) || report.only.length !== 0) {
    return { ok: false, reason: "报告带 scopes/only 过滤，非完整收工覆盖" };
  }
  if (git(root, ["status", "--porcelain"]) !== "") {
    return { ok: false, reason: "当前工作树不干净" };
  }
  const branchTree = git(root, ["rev-parse", "HEAD^{tree}"]);
  if (!report.indexTree || report.indexTree !== branchTree) {
    return { ok: false, reason: "报告树不是当前干净提交树（脏树或过期报告）" };
  }
  const base = resolveChangeBase(mainRef, { cwd: root });
  if (!base.ok) {
    return { ok: false, reason: base.error };
  }
  if (report.baseCommit !== base.commit) {
    return { ok: false, reason: "报告比较起点不是当前共同祖先" };
  }
  const baseTree = git(root, ["rev-parse", `${base.commit}^{tree}`]);
  if (report.baseTree !== baseTree) {
    return { ok: false, reason: "报告基线树与共同祖先不一致" };
  }
  const actual = changedFiles(base.commit, { cwd: root });
  if (!actual.ok) {
    return { ok: false, reason: actual.error };
  }
  const gotFiles = Array.isArray(report.changedFiles) ? [...new Set(report.changedFiles)].sort() : null;
  if (!gotFiles || gotFiles.length !== actual.files.length || gotFiles.some((item, index) => item !== actual.files[index])) {
    return { ok: false, reason: "报告的改动文件清单缺项或与当前改动不一致" };
  }
  if (!Array.isArray(report.results)) {
    return { ok: false, reason: "报告缺少 results" };
  }
  if (report.results.some((item) => !item || item.ok !== true || item.code !== 0)) {
    return { ok: false, reason: "报告含失败规则" };
  }
  const passed = new Set(report.results.map((item) => item.id));
  const missing = expectedFastRuleIds(actual.files).filter((id) => !passed.has(id));
  if (missing.length > 0) {
    return { ok: false, reason: `报告缺少实际需要的规则通过项: ${missing.join(", ")}` };
  }
  return { ok: true, reason: "fast 报告新鲜且覆盖完整" };
}

const isMain = Boolean(process.argv[1]) && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url);
if (isMain) {
  const [reportFile, branch, root, mainRef = "main"] = process.argv.slice(2);
  if (!reportFile || !branch || !root) {
    console.error("用法: node harness/lib/finish-report.mjs <报告文件> <分支> <仓根> [mainRef]");
    process.exit(2);
  }
  const result = validateFastReport({ reportFile, branch, root, mainRef });
  if (!result.ok) {
    console.error(result.reason);
    process.exit(1);
  }
  console.log(result.reason);
}
