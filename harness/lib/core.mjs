import { spawn, spawnSync } from "node:child_process";
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

export const HARNESS_DIR = path.dirname(path.dirname(fileURLToPath(import.meta.url)));
export const ROOT = path.dirname(HARNESS_DIR);
export const RULE_FILES = ["root", "server", "web", "app"];
export const SCOPES = ["root", "server", "web", "app"];

export function loadRules() {
  const rules = [];
  for (const scope of RULE_FILES) {
    const file = path.join(HARNESS_DIR, "rules", `${scope}.json`);
    const data = JSON.parse(fs.readFileSync(file, "utf8"));
    if (data.schemaVersion !== 1) {
      throw new Error(`${file}: schemaVersion 必须为 1`);
    }
    if (data.scope !== scope) {
      throw new Error(`${file}: scope 必须为 ${scope}`);
    }
    for (const rule of data.rules) {
      rules.push({ ...rule, registryFile: `harness/rules/${scope}.json` });
    }
  }
  return rules;
}

export function loadRule(id) {
  const rule = loadRules().find((item) => item.id === id);
  if (!rule) {
    throw new Error(`未知规则: ${id}`);
  }
  return rule;
}

export function ruleMap(rules) {
  return new Map(rules.map((rule) => [rule.id, rule]));
}

export function gitEnv() {
  const env = { ...process.env };
  delete env.GIT_DIR;
  delete env.GIT_WORK_TREE;
  // git 钩子会导出相对 GIT_INDEX_FILE/GIT_PREFIX，子进程在临时仓/本仓跑 git 会被劫持
  delete env.GIT_INDEX_FILE;
  delete env.GIT_PREFIX;
  return env;
}

export function runCommand(command, args, opts = {}) {
  const started = performance.now();
  const result = spawnSync(command, args, {
    cwd: opts.cwd ?? ROOT,
    env: { ...gitEnv(), ...(opts.env ?? {}) },
    input: opts.input,
    encoding: "utf8",
    timeout: opts.timeoutMs ?? 120000,
    maxBuffer: 32 * 1024 * 1024,
  });
  const durationMs = Math.round(performance.now() - started);
  const code = result.error ? 1 : (result.status ?? 1);
  return {
    code,
    stdout: result.stdout ?? "",
    stderr: result.stderr ?? "",
    durationMs,
    error: result.error,
  };
}

/** runCommand 的异步版（规则并发池用）：语义对齐 —— 超时杀进程回 exit 1，输出截到 4MB/流防大日志撑爆内存。 */
export function runCommandAsync(command, args, opts = {}) {
  return new Promise((resolve) => {
    const started = performance.now();
    const child = spawn(command, args, {
      cwd: opts.cwd ?? ROOT,
      env: { ...gitEnv(), ...(opts.env ?? {}) },
      stdio: ["pipe", "pipe", "pipe"],
      shell: opts.shell === true,
    });
    let settled = false;
    const streams = { out: "", err: "" };
    const append = (key) => (chunk) => {
      if (streams[key].length < 4 * 1024 * 1024) streams[key] += chunk;
    };
    child.stdout.on("data", append("out"));
    child.stderr.on("data", append("err"));
    const timer = setTimeout(() => child.kill("SIGTERM"), opts.timeoutMs ?? 120000);
    const finish = (code, error) => {
      if (settled) return;
      settled = true;
      clearTimeout(timer);
      resolve({
        code: code ?? 1,
        stdout: streams.out,
        stderr: streams.err,
        durationMs: Math.round(performance.now() - started),
        error,
      });
    };
    if (opts.input) {
      child.stdin.on("error", () => {}); // 对端先关管道（规则不读 stdin）不算错
      child.stdin.end(opts.input);
    } else {
      child.stdin.end();
    }
    child.on("error", (error) => finish(1, error));
    child.on("close", (code) => finish(code));
  });
}

export function gitOutput(args, cwd = ROOT) {
  const result = runCommand("git", args, { cwd });
  return result.code === 0 ? result.stdout.trimEnd() : null;
}

export function currentBranch(cwd = ROOT) {
  return gitOutput(["rev-parse", "--abbrev-ref", "HEAD"], cwd);
}

export function readStdin() {
  if (process.stdin.isTTY) {
    return null;
  }
  try {
    return fs.readFileSync(0, "utf8");
  } catch {
    return null;
  }
}

export function fail(message, code = 2) {
  console.error(`✘ ${message}`);
  process.exit(code);
}

export function pass(message) {
  console.log(`✔ ${message}`);
}

export function parseCheckArgs(argv) {
  const args = { fixture: null, arg: null, selfTest: false, help: false };
  for (let i = 0; i < argv.length; i += 1) {
    const token = argv[i];
    if (token === "--fixture") {
      args.fixture = argv[++i] ?? null;
    } else if (token === "--arg") {
      args.arg = argv[++i] ?? null;
    } else if (token === "--self-test") {
      args.selfTest = true;
    } else if (token === "--help" || token === "-h") {
      args.help = true;
    } else if (!token.startsWith("-") && args.arg === null) {
      args.arg = token;
    } else {
      fail(`未知参数: ${token}`, 1);
    }
  }
  if (args.fixture && !args.arg) {
    args.arg = args.fixture;
  }
  return args;
}

export function fixtureText(args) {
  if (!args.fixture) {
    return null;
  }
  const file = path.resolve(ROOT, args.fixture);
  if (!fs.existsSync(file)) {
    fail(`fixture 不存在: ${file}`, 1);
  }
  return fs.readFileSync(file, "utf8");
}

export function relPath(file) {
  return path.relative(ROOT, file).split(path.sep).join("/");
}

export function isMainModule(metaUrl) {
  return Boolean(process.argv[1]) && path.resolve(process.argv[1]) === fileURLToPath(metaUrl);
}

export function parseJsonFile(file) {
  return JSON.parse(fs.readFileSync(file, "utf8"));
}
