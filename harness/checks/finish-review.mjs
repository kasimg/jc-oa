import { ROOT, currentBranch, fail, fixtureText, gitOutput, parseCheckArgs, pass } from "../lib/core.mjs";

// root.finish.review — 收工审查物证闸（finish.sh step 1.6 单点调，不进逐 commit 的 fast）。
// 验 HEAD commit body 必含「收工审查: <一句结论>」与「裁决题: <0~3>」。
const RULE = "root.finish.review";

const args = parseCheckArgs(process.argv.slice(2));
if (args.help) {
  console.log("用法: node harness/checks/finish-review.mjs | --fixture <commit-body文本>");
  process.exit(0);
}

function splitLines(text) {
  return (text ?? "").split("\n").map((line) => line.trim()).filter(Boolean);
}

function validate(commitBody) {
  const bodyLines = splitLines(commitBody);
  const where = " — 先跑 skill finish-review，再 git commit --amend 把审查结论写入 HEAD commit body";
  if (!bodyLines.some((line) => /^收工审查[:：]\s*\S/.test(line))) {
    return `HEAD commit body 缺「收工审查: <一句结论>」行${where}`;
  }
  const decision = bodyLines.map((line) => line.match(/^裁决题[:：]\s*(\d+)\s*$/)).find(Boolean);
  if (!decision || Number(decision[1]) > 3) {
    return `HEAD commit body 缺「裁决题: <0~3>」行或超出 0~3${where}`;
  }
  return null;
}

let branch = process.env.FR_BRANCH ?? "feat/demo-1223";
let commitBody;

if (args.fixture !== null) {
  commitBody = process.env.FR_COMMIT_BODY ?? fixtureText(args);
} else {
  branch = currentBranch();
  if (!branch) fail(`${RULE}: 读不到当前分支 — 在分支工作区跑`, 1);
  if (branch === "main") fail(`${RULE}: main 上没有可收的东西 — 收工审查物证在分支工作区验`, 2);
  commitBody = gitOutput(["log", "-1", "--format=%B"]) ?? "";
}

const error = validate(commitBody);
if (error) fail(`${RULE}: ${error}`, 2);
pass(`${RULE}: 收工审查物证在位（分支 ${branch}，HEAD commit body 含收工审查/裁决题）`);
