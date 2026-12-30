#!/usr/bin/env node
// wecom-notify 自测：只走 dry-run 与缺 key 路径，不发真实群消息。
import assert from "node:assert/strict";
import { spawnSync } from "node:child_process";
import path from "node:path";
import { fileURLToPath } from "node:url";

const SCRIPT = path.join(path.dirname(fileURLToPath(import.meta.url)), "wecom-notify.mjs");

function run(args, env = {}, input) {
  const baseEnv = { ...process.env };
  delete baseEnv.WECOM_WEBHOOK_KEY;
  delete baseEnv.OA_RELEASE_DELAY_MINUTES;
  delete baseEnv.OA_WECOM_ENV_FILE;
  return spawnSync(process.execPath, [SCRIPT, ...args], {
    encoding: "utf8",
    env: { ...baseEnv, ...env },
    input,
  });
}

// 1) preview：多行条目逐行 `· `，带倒计时与维护提示，默认 @all text
const preview = run([
  "--event",
  "preview",
  "--detail",
  "- 审批流加签体验优化\n· 工资条页面加载提速\n\n",
  "--delay-minutes",
  "10",
  "--dry-run",
]);
assert.equal(preview.status, 0, preview.stderr);
const previewPayload = JSON.parse(preview.stdout.slice(preview.stdout.indexOf("{")));
assert.equal(previewPayload.msgtype, "text");
assert.deepEqual(previewPayload.text.mentioned_list, ["@all"]);
assert.match(previewPayload.text.content, /📢 平台更新预告/);
assert.match(previewPayload.text.content, /约 10 分钟后开始短时维护/);
assert.match(previewPayload.text.content, /✨ 本次更新：\n· 审批流加签体验优化\n· 工资条页面加载提速/);
assert.match(previewPayload.text.content, /维护期间请提前保存填写内容/);
assert.ok(!previewPayload.text.content.includes("commit"));

// 2) release_ok：只报完成时刻与用时，不重复更新内容；--no-at-all 走 markdown
const done = run([
  "--event",
  "release_ok",
  "--duration-ms",
  "125000",
  "--no-at-all",
  "--dry-run",
]);
assert.equal(done.status, 0, done.stderr);
const donePayload = JSON.parse(done.stdout.slice(done.stdout.indexOf("{")));
assert.equal(donePayload.msgtype, "markdown");
assert.match(donePayload.markdown.content, /✅ 平台更新完成/);
assert.match(donePayload.markdown.content, /用时约 3 分钟/);
assert.ok(!donePayload.markdown.content.includes("本次更新"));

// 2b) 缺 duration 仍报用时；detail 从 stdin 读（skill 的 heredoc 调用方式）
const noDuration = run(["--event", "release_ok", "--dry-run"]);
assert.equal(noDuration.status, 0, noDuration.stderr);
assert.match(JSON.parse(noDuration.stdout.slice(noDuration.stdout.indexOf("{"))).text.content, /用时不到 1 分钟/);
const fromStdin = run(["--event", "preview", "--detail", "-", "--dry-run"], {}, "- 审批流加签优化\n- 工资条提速\n");
assert.equal(fromStdin.status, 0, fromStdin.stderr);
assert.match(
  JSON.parse(fromStdin.stdout.slice(fromStdin.stdout.indexOf("{"))).text.content,
  /· 审批流加签优化\n· 工资条提速/,
);

// 3) 校验：duration 只配 release_ok；delay 正整数
assert.notEqual(run(["--event", "preview", "--duration-ms", "1", "--dry-run"]).status, 0);
assert.notEqual(run(["--event", "preview", "--delay-minutes", "0", "--dry-run"]).status, 0);
assert.notEqual(run(["--event", "nope", "--dry-run"]).status, 0);
assert.notEqual(run(["--event", "preview", "--dry-run"], { OA_RELEASE_DELAY_MINUTES: "abc" }).status, 0);

// 4) 缺 key：env 与 wecom.env 都没有时退出 2；dry-run 不要求 key
const missingKey = run(["--event", "release_ok"], { OA_WECOM_ENV_FILE: "/nonexistent/wecom.env" });
assert.equal(missingKey.status, 2, missingKey.stderr);
assert.match(missingKey.stderr, /缺少企微 webhook key/);

console.log("wecom-notify selftest OK");
