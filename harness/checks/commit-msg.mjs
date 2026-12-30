import fs from "node:fs";
import path from "node:path";
import { ROOT, fail, fixtureText, parseCheckArgs, pass } from "../lib/core.mjs";

const RULE = "root.git.commit-msg";
const args = parseCheckArgs(process.argv.slice(2));

if (args.help) {
  console.log("用法: node harness/checks/commit-msg.mjs --arg <COMMIT_EDITMSG> | --fixture <文本文件>");
  process.exit(0);
}

let text = fixtureText(args);
if (text === null && args.arg) {
  const file = path.resolve(ROOT, args.arg);
  if (!fs.existsSync(file)) {
    fail(`${RULE}: commit-msg 文件不存在: ${file}`, 1);
  }
  text = fs.readFileSync(file, "utf8");
}
if (text === null) {
  text = process.stdin.isTTY ? "" : fs.readFileSync(0, "utf8");
}

const subject = text
  .split(/\r?\n/)
  .filter((line) => !line.startsWith("#"))
  .map((line) => line.trim())
  .find(Boolean) ?? "";

if (!subject) {
  fail(`${RULE}: 提交信息为空`, 2);
}
if (/^(fixup!|squash!)/i.test(subject)) {
  fail(`${RULE}: 禁止 fixup!/squash! 提交 — 先 squash 成完整提交再进历史`, 2);
}
if (subject.length > 2000) {
  fail(`${RULE}: 提交主题 ${subject.length} 字符，超过 2000 上限`, 2);
}
const toolingSubject = /^(Merge |Revert )/.test(subject);
if (!toolingSubject && !/[\u4e00-\u9fff]/.test(subject)) {
  fail(`${RULE}: 提交主题须中文（Merge/Revert 自动消息例外）`, 2);
}
pass(`${RULE}: 提交信息合规`);
