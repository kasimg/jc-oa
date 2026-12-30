#!/usr/bin/env node
// 发版企微群机器人通知（旁路，fail-open）。
// 只有两个时间点：发版预告（阶段二授权后发，带本次更新）、发版结束通知（阶段二成功后发）。
// 文案面向普通用户（卡片体）：不展示 commit、退出码、环节名、日志路径、PR/分支等研发信息。
// key 只经 env 或 dev 机 ~/.gatrondata-oa/wecom.env 读取，不落命令行、不落日志；dry-run 输出不含 key。
import { readFileSync } from "node:fs";
import os from "node:os";
import path from "node:path";

const WEBHOOK_URL = "https://qyapi.weixin.qq.com/cgi-bin/webhook/send";
const FETCH_TIMEOUT_MS = 10000;
const MAX_NOTES_CHARS = 800;
const DEFAULT_NOTES = "体验优化与问题修复";
const EVENTS = new Set(["preview", "release_ok"]);

function usage() {
  console.log(`用法：
  node scripts/wecom-notify.mjs --event <事件> [选项]

事件：
  preview      发版预告（阶段二授权后；带本次更新与约 N 分钟后开始维护）
  release_ok   发版结束通知（阶段二成功后；报完成时刻与用时）

选项：
  --detail <s>         发版预告的本次更新（每行一条；- 表示从 stdin 读；release_ok 忽略）
  --delay-minutes <n>  发版预告的倒计时分钟数（默认取 OA_RELEASE_DELAY_MINUTES，缺省 10）
  --duration-ms <n>    release_ok 的流程总耗时（毫秒）
  --at-all             默认开启：以 text 消息发送并 @所有人（mentioned_list=["@all"]）
  --no-at-all          关闭 @所有人，改用 markdown 发送
  --dry-run            只打印将发送的 payload，不发请求、不要求 key
  --help               打印本用法

凭据：env WECOM_WEBHOOK_KEY 优先，dev 机 ~/.gatrondata-oa/wecom.env 兜底（一行 WECOM_WEBHOOK_KEY=<key 或完整 webhook URL>）。
退出码：0 成功/dry-run；1 参数或发送失败；2 缺少 webhook key。`);
}

function fail(message, code = 1) {
  console.error(message);
  process.exit(code);
}

function parseArgs(argv) {
  const opts = {
    event: "",
    detail: "",
    delayMinutes: "",
    durationMs: "",
    atAll: true,
    dryRun: false,
    help: false,
  };
  const valueFlags = {
    "--event": "event",
    "--detail": "detail",
    "--delay-minutes": "delayMinutes",
    "--duration-ms": "durationMs",
  };
  for (let index = 0; index < argv.length; index += 1) {
    const raw = argv[index];
    const eq = raw.indexOf("=");
    const flag = eq > 0 ? raw.slice(0, eq) : raw;
    if (flag === "--help" || flag === "-h") {
      opts.help = true;
      continue;
    }
    if (flag === "--at-all") {
      opts.atAll = true;
      continue;
    }
    if (flag === "--no-at-all") {
      opts.atAll = false;
      continue;
    }
    if (flag === "--dry-run") {
      opts.dryRun = true;
      continue;
    }
    const field = valueFlags[flag];
    if (!field) {
      fail(`未知参数：${raw}`);
    }
    const value = eq > 0 ? raw.slice(eq + 1) : argv[++index];
    if (value === undefined) {
      fail(`${flag} 缺参数`);
    }
    opts[field] = value;
  }
  return opts;
}

function validate(opts) {
  if (!opts.event) {
    fail("缺少 --event（preview|release_ok）");
  }
  if (!EVENTS.has(opts.event)) {
    fail(`未知事件：${opts.event}（preview|release_ok）`);
  }
  if (opts.durationMs && opts.event !== "release_ok") {
    fail("--duration-ms 只能配 --event release_ok");
  }
  if (opts.durationMs && !/^[0-9]+$/.test(opts.durationMs)) {
    fail("--duration-ms 必须是非负整数（毫秒）");
  }
  if (opts.delayMinutes && !/^[1-9][0-9]*$/.test(opts.delayMinutes)) {
    fail("--delay-minutes 必须是正整数");
  }
  const envDelay = (process.env.OA_RELEASE_DELAY_MINUTES || "").trim();
  if (!opts.delayMinutes && envDelay && !/^[1-9][0-9]*$/.test(envDelay)) {
    fail("OA_RELEASE_DELAY_MINUTES 必须是正整数");
  }
}

function delayMinutes(raw) {
  const value = raw || (process.env.OA_RELEASE_DELAY_MINUTES || "").trim();
  if (!value) return 10;
  const parsed = Number(value);
  return Number.isInteger(parsed) && parsed > 0 ? parsed : 10;
}

function envFileKey() {
  const file = process.env.OA_WECOM_ENV_FILE || path.join(os.homedir(), ".gatrondata-oa", "wecom.env");
  let text = "";
  try {
    text = readFileSync(file, "utf8");
  } catch {
    return "";
  }
  for (const line of text.split(/\r?\n/)) {
    const match = /^\s*(?:export\s+)?WECOM_WEBHOOK_KEY\s*=\s*(.*)$/.exec(line);
    if (match) {
      return match[1].trim().replace(/^["']|["']$/g, "");
    }
  }
  return "";
}

function normalizeKey(raw) {
  const value = (raw || "").trim().replace(/^["']|["']$/g, "");
  if (!value) return "";
  if (/^https?:\/\//i.test(value)) {
    try {
      return new URL(value).searchParams.get("key") || "";
    } catch {
      return "";
    }
  }
  return value;
}

function resolveKey() {
  return normalizeKey(process.env.WECOM_WEBHOOK_KEY) || normalizeKey(envFileKey());
}

function nowClock() {
  const now = new Date();
  return `${String(now.getHours()).padStart(2, "0")}:${String(now.getMinutes()).padStart(2, "0")}`;
}

function formatDuration(ms) {
  if (!Number.isFinite(ms) || ms < 60000) return "用时不到 1 分钟";
  return `用时约 ${Math.ceil(ms / 60000)} 分钟`;
}

function noteLines(raw) {
  const cleaned = (raw || "")
    .trim()
    .slice(0, MAX_NOTES_CHARS)
    .split(/\r?\n/)
    .map((line) => line.replace(/^\s*(?:[-*•·]\s*)/, "").trim())
    .filter(Boolean);
  return cleaned.length ? cleaned : [DEFAULT_NOTES];
}

function buildContent(opts) {
  const clock = nowClock();
  if (opts.event === "preview") {
    const minutes = delayMinutes(opts.delayMinutes);
    const lines = noteLines(opts.detail);
    return [
      "📢 平台更新预告",
      `🕒 约 ${minutes} 分钟后开始短时维护 · 预计 2–3 分钟`,
      "✨ 本次更新：",
      ...lines.map((line) => `· ${line}`),
      "💡 维护期间请提前保存填写内容",
    ].join("\n");
  }
  const duration = formatDuration(Number(opts.durationMs));
  return [
    "✅ 平台更新完成",
    `🕓 ${clock}${duration ? ` · ${duration}` : ""}`,
  ].join("\n");
}

function truncateUtf8(text, maxBytes) {
  if (Buffer.byteLength(text, "utf8") <= maxBytes) return text;
  let truncated = "";
  for (const char of text) {
    if (Buffer.byteLength(truncated + char, "utf8") > maxBytes) break;
    truncated += char;
  }
  return truncated;
}

async function send(key, payload) {
  const response = await fetch(`${WEBHOOK_URL}?key=${encodeURIComponent(key)}`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(payload),
    signal: AbortSignal.timeout(FETCH_TIMEOUT_MS),
  });
  const text = await response.text();
  let result;
  try {
    result = JSON.parse(text);
  } catch {
    throw new Error(`企微返回非 JSON（HTTP ${response.status}）：${text.slice(0, 200)}`);
  }
  if (!response.ok || result.errcode !== 0) {
    throw new Error(`HTTP ${response.status} 企微返回 errcode=${result.errcode} errmsg=${result.errmsg || ""}`);
  }
  return result;
}

async function main() {
  const opts = parseArgs(process.argv.slice(2));
  if (opts.help) {
    usage();
    return 0;
  }
  validate(opts);
  if (opts.detail === "-") {
    opts.detail = readFileSync(0, "utf8");
  }
  const content = buildContent(opts);
  const payload = opts.atAll
    ? { msgtype: "text", text: { content: truncateUtf8(content, 2048), mentioned_list: ["@all"] } }
    : { msgtype: "markdown", markdown: { content } };

  if (opts.dryRun) {
    console.log(`DRY_RUN event=${opts.event}`);
    console.log(JSON.stringify(payload, null, 2));
    return 0;
  }
  const key = resolveKey();
  if (!key) {
    fail(
      "缺少企微 webhook key：设置 WECOM_WEBHOOK_KEY，或把 WECOM_WEBHOOK_KEY=<key> 写入 ~/.gatrondata-oa/wecom.env（600）。",
      2,
    );
  }
  await send(key, payload);
  console.log(`SENT event=${opts.event}`);
  return 0;
}

try {
  const code = await main();
  process.exitCode = code;
} catch (error) {
  console.error(`发送失败：${error?.message || error}`);
  process.exitCode = 1;
}
