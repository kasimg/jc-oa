import {
  fail,
  fixtureText,
  gitOutput,
  loadRule,
  parseCheckArgs,
  pass,
} from "../lib/core.mjs";

const RULE = "root.git.private-remote";
const PUBLIC_HOSTS = new Set([
  "github.com",
  "www.github.com",
  "gitlab.com",
  "www.gitlab.com",
  "gitee.com",
  "www.gitee.com",
  "bitbucket.org",
  "codeberg.org",
  "sourceforge.net",
]);
const args = parseCheckArgs(process.argv.slice(2));

if (args.help) {
  console.log("用法: node harness/checks/private-remote.mjs | --fixture <remote -v 文本>");
  process.exit(0);
}

function hostOf(url) {
  if (!url || url.startsWith("file://") || url.startsWith("/") || url.startsWith(".")) {
    return null;
  }
  if (/^[a-z][a-z0-9+.-]*:\/\//i.test(url)) {
    try {
      return new URL(url).hostname.toLowerCase();
    } catch {
      return null;
    }
  }
  const scp = /^(?:[^@/]+@)?([^:/]+):/.exec(url);
  return scp ? scp[1].toLowerCase() : null;
}

function isPrivateHost(host) {
  if (host === "localhost" || host === "::1" || host.endsWith(".local") || host.endsWith(".lan") || host.endsWith(".internal")) {
    return true;
  }
  if (/^127\./.test(host) || /^10\./.test(host) || /^192\.168\./.test(host)) {
    return true;
  }
  const match = /^172\.(\d+)\./.exec(host);
  return Boolean(match) && Number(match[1]) >= 16 && Number(match[1]) <= 31;
}

const rule = loadRule(RULE);
const allowedHosts = new Set(rule.allowedHosts ?? []);
const envHosts = new Set(
  (process.env.HARNESS_PRIVATE_REMOTES ?? "")
    .split(/[,\s]+/)
    .filter(Boolean)
    .map((host) => host.toLowerCase()),
);

let text = fixtureText(args);
if (text === null) {
  text = gitOutput(["remote", "-v"]) ?? "";
}
const urls = [...new Set(
  text
    .split(/\r?\n/)
    .map((line) => line.trim())
    .filter(Boolean)
    .map((line) => {
      const remoteLine = /^\S+\s+(\S+)\s+\((?:fetch|push)\)$/.exec(line);
      return remoteLine ? remoteLine[1] : line.split(/\s+/)[0];
    }),
)];
if (urls.length === 0) {
  pass(`${RULE}: 无 remote，跳过`);
  process.exit(0);
}

if (process.env.ALLOW_PUBLIC_REMOTE === "1") {
  pass(`${RULE}: ALLOW_PUBLIC_REMOTE=1，跳过 remote 主机白名单（仅限脱敏历史后使用）`);
  process.exit(0);
}

const rejected = [];
for (const url of urls) {
  const host = hostOf(url);
  if (!host) {
    continue;
  }
  if (isPrivateHost(host) || allowedHosts.has(host) || envHosts.has(host)) {
    continue;
  }
  rejected.push({ url, host, publicHost: PUBLIC_HOSTS.has(host) });
}

if (rejected.length === 0) {
  pass(`${RULE}: remote 均为私有/白名单主机`);
  process.exit(0);
}
const detail = rejected
  .map(({ url, host, publicHost }) => `${publicHost ? "公开主机" : "未登记主机"} ${host}: ${url}`)
  .join("; ");
fail(
  `${RULE}: ${detail}。换任何非私有 remote 前必须先脱敏历史（AGENTS.md 脱敏门槛）；私有主机加入 rule.allowedHosts 或 HARNESS_PRIVATE_REMOTES，脱敏完成后再设 ALLOW_PUBLIC_REMOTE=1`,
  2,
);
