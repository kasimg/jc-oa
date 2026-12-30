import {
  currentBranch,
  fail,
  fixtureText,
  parseCheckArgs,
  pass,
} from "../lib/core.mjs";

const RULE = "root.git.branch-name";
const PATTERN = /^[a-z][a-z0-9-]*\/[A-Za-z0-9._\-\u4e00-\u9fa5]+$/;
const args = parseCheckArgs(process.argv.slice(2));

if (args.help) {
  console.log("用法: node harness/checks/branch-name.mjs | --fixture <分支名>");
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
if (branch === "HEAD" || branch === "main") {
  pass(`${RULE}: ${branch} 不是执行分支，跳过命名检查（main 由 branch-flow 拦）`);
  process.exit(0);
}
if (!PATTERN.test(branch)) {
  fail(
    `${RULE}: 分支名不合规: ${branch}。新分支用 <type>/<名称>，type 小写（feat/fix/harness/docs/chore/refactor/test），例 harness/variance-hardening`,
    2,
  );
}
pass(`${RULE}: 分支名 ${branch} 合规`);
process.exit(0);
