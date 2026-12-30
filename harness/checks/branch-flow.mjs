import { currentBranch, fail, fixtureText, parseCheckArgs, pass } from "../lib/core.mjs";

const RULE = "root.git.branch-flow";
const args = parseCheckArgs(process.argv.slice(2));

if (args.help) {
  console.log("用法: node harness/checks/branch-flow.mjs | --fixture <分支名>");
  process.exit(0);
}

let branch = fixtureText(args);
if (branch === null) {
  branch = currentBranch();
}
branch = (branch ?? "").trim();

if (!branch) {
  fail(`${RULE}: 取不到当前分支（不在 git 仓库或 git 不可用）`, 1);
}
if (branch === "HEAD") {
  pass(`${RULE}: detached HEAD（CI/临时检出），跳过分支位检查`);
  process.exit(0);
}
if (branch === "main") {
  fail(
    `${RULE}: main 工作区不承载执行改动。先建 Orca 工作树：orca worktree create --name <名> --branch <分支> --base-branch main --json，再在返回的 path 动手`,
    2,
  );
}
pass(`${RULE}: 当前分支 ${branch} 不是 main`);
