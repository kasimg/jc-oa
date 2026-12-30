import { fail, fixtureText, parseCheckArgs, pass, readStdin } from "../lib/core.mjs";

const RULE = "root.git.no-direct-main-push";
const args = parseCheckArgs(process.argv.slice(2));

if (args.help) {
  console.log("用法: git push 的 pre-push stdin | --fixture <refs 文本>");
  process.exit(0);
}

let text = fixtureText(args);
if (text === null) {
  text = readStdin() ?? "";
}
if (!text || !text.trim()) {
  pass(`${RULE}: 无 pre-push refs，跳过`);
  process.exit(0);
}

const refs = text
  .split(/\r?\n/)
  .map((line) => line.trim())
  .filter(Boolean)
  .map((line) => line.split(/\s+/))
  .filter((parts) => parts.length >= 3);

const pushesMain = refs.some((parts) => parts[2] === "refs/heads/main");
if (!pushesMain) {
  pass(`${RULE}: 未推 main`);
  process.exit(0);
}
if (process.env.FINISH_PUSH === "1") {
  pass(`${RULE}: finish 收工链 push（FINISH_PUSH=1）`);
  process.exit(0);
}
fail(
  `${RULE}: 禁止直接 push main。main 只能由用户确认后的 scripts/finish.sh 推送（FINISH_PUSH=1）`,
  2,
);
