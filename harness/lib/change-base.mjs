// 统一比较起点：基线 ref 解析成 commit 后取与 HEAD 的共同祖先（不可变），
// 检查一律比较 <baseCommit>..工作区（含已提交、暂存、未暂存与未跟踪文件），路径保持 git 原文。
import { ROOT, runCommand } from "./core.mjs";

export function resolveChangeBase(ref = "main", { cwd = ROOT } = {}) {
  const target = String(ref || "").trim();
  if (!target) {
    return { ok: false, error: "比较基线为空" };
  }
  const rev = runCommand("git", ["rev-parse", "--verify", `${target}^{commit}`], { cwd });
  if (rev.code !== 0 || !rev.stdout.trim()) {
    return { ok: false, error: `无法解析比较基线 ${target}: ${(rev.stderr || "").trim()}` };
  }
  const mergeBase = runCommand("git", ["merge-base", rev.stdout.trim(), "HEAD"], { cwd });
  if (mergeBase.code !== 0 || !mergeBase.stdout.trim()) {
    return { ok: false, error: `无法计算 ${target} 与 HEAD 的共同祖先: ${(mergeBase.stderr || "").trim()}` };
  }
  return { ok: true, ref: target, commit: mergeBase.stdout.trim() };
}

export function changedFiles(baseCommit, { cwd = ROOT } = {}) {
  const diff = runCommand(
    "git",
    ["-c", "core.quotepath=false", "diff", "-M", "-z", "--name-only", baseCommit, "--"],
    { cwd },
  );
  if (diff.code !== 0) {
    return { ok: false, error: `无法读取 git diff ${baseCommit}: ${(diff.stderr || "").trim()}` };
  }
  const untracked = runCommand(
    "git",
    ["-c", "core.quotepath=false", "ls-files", "-z", "--others", "--exclude-standard"],
    { cwd },
  );
  if (untracked.code !== 0) {
    return { ok: false, error: `无法读取未跟踪文件: ${(untracked.stderr || "").trim()}` };
  }
  const split = (text) => text.split("\0").filter(Boolean);
  const files = [...new Set([...split(diff.stdout), ...split(untracked.stdout)])].sort();
  return { ok: true, files };
}

