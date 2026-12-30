#!/usr/bin/env node
// harness/lib/sensitive-gate.mjs — 收工链真 PG 集成闸（Step 1.7）
// 整合原敏感路径定向闸 + full 门禁的两条真 PG 集成规则（server.full.safety ∪ server.full.diff-biz）：
//   - 未触及 server/ 有效代码/配置/迁移/seed（纯前端/App/文档改动）→ 0 秒跳过；
//   - 触及 server/ → 合并敏感路径映射类 ∪ 全站安全/边界类（@Tag data-safety|release-boundary）
//     ∪ 按 diff 选出的受影响业务流测试类，单次调用 check-integration.sh（模板库秒建 + 多 fork 并行）执行；
//   - 仅当 PG 地址是本机回环且可达时本地跑，否则传了 --remote-ssh 自动走 dev 机远端跑（防 Mac 走隧道慢死），
//     两者皆无则告警不阻断。
import fs from "node:fs";
import net from "node:net";
import path from "node:path";
import { spawnSync } from "node:child_process";
import { fileURLToPath, pathToFileURL } from "node:url";

export const SENSITIVE_MAP = [
  {
    label: "迁移",
    prefixes: ["server/src/main/resources/db/migration/"],
    files: [],
    classes: ["DbRuleGuardTest", "DataScopeTabPointsSeedTest", "ReportSettleFlowTest"],
  },
  {
    label: "seed",
    prefixes: ["server/db/seed/"],
    files: [],
    classes: ["DataScopeTabPointsSeedTest", "AdminHrFlowsSeedVocabularyTest", "FinFlowsSeedVocabularyTest"],
  },
  {
    label: "权限目录",
    prefixes: ["server/src/main/java/com/jc/oa/common/permission/"],
    files: [],
    classes: [
      "PermissionGoldenMatrixTest",
      "BootstrapNarrowerTest",
      "RowMaskerTest",
      "MaskParityTest",
      "BootstrapGoldenFace*Test",
    ],
  },
  {
    label: "门户投影",
    prefixes: [],
    files: [
      "server/src/main/java/com/jc/oa/settle/service/SettleViewAssembler.java",
      "server/src/main/java/com/jc/oa/supplier/service/SupplierPortalService.java",
    ],
    classes: [
      "SettleSupplierProjectionTest",
      "SettleBatchAtomicGateTest",
      "SettleBillSupplementTest",
      "SupplierPortalTest",
      "SupplierRowProjectionTest",
    ],
  },
];

const SERVER_GATE_FILE = /^server\/(?:src\/|pom\.xml$|db\/seed\/)/;
const LOCAL_HOSTS = new Set(["127.0.0.1", "localhost", "::1"]);

const hitEntry = (entry, file) =>
  entry.prefixes.some((p) => file.startsWith(p)) || entry.files.includes(file);

export function touchesServerGate(files) {
  return files.some((file) => SERVER_GATE_FILE.test(file));
}

export function isLocalHost(host) {
  return LOCAL_HOSTS.has(String(host || "").trim());
}

// 返回 { classes, labels }：按敏感映射表顺序合并去重（保留纯函数口径）
export function mapFiles(files) {
  const classes = [];
  const labels = [];
  for (const entry of SENSITIVE_MAP) {
    if (!files.some((f) => hitEntry(entry, f))) continue;
    labels.push(entry.label);
    for (const c of entry.classes) if (!classes.includes(c)) classes.push(c);
  }
  return { classes, labels };
}

// 合并原敏感路径类 + full 门禁（safety ∪ diff-biz）测试类；仅当改动触及 server/ 有效文件时触发
export async function resolveGatePlan(files, root) {
  const base = mapFiles(files);
  const classes = [...base.classes];
  const labels = [...base.labels];
  let safetyCount = 0;
  let bizCount = 0;

  if (touchesServerGate(files) && root) {
    const testRoot = path.join(root, "server", "src", "test", "java");
    const diffBizMod = path.join(root, "harness", "checks", "server-full-diff-biz.mjs");
    if (fs.existsSync(testRoot) && fs.existsSync(diffBizMod)) {
      const { indexTestClasses, collectSafetyTaggedTests, selectBizTests } = await import(
        pathToFileURL(path.resolve(diffBizMod)).href
      );
      const testIndex = indexTestClasses(testRoot);
      const safetyTests = collectSafetyTaggedTests(testIndex);
      const bizTests = selectBizTests(files, testIndex);
      safetyCount = safetyTests.length;
      bizCount = bizTests.length;
      if (safetyCount > 0) labels.push(`安全/边界(${safetyCount})`);
      if (bizCount > 0) labels.push(`diff业务流(${bizCount})`);
      for (const c of [...safetyTests, ...bizTests]) {
        if (!classes.includes(c)) classes.push(c);
      }
    }
  }
  return { classes, labels, safetyCount, bizCount };
}

// 纯决策：skip 无命中 / warn 无 PG 无 SSH / local 本机跑 / remote ssh 远端跑
export function decide({ files, classes: explicitClasses, labels: explicitLabels, pgReachable, remoteSsh }) {
  const mapped = explicitClasses ? { classes: explicitClasses, labels: explicitLabels ?? [] } : mapFiles(files);
  const { classes, labels } = mapped;
  if (classes.length === 0) return { action: "skip", classes, labels };
  if (pgReachable) return { action: "local", classes, labels };
  if (remoteSsh) return { action: "remote", classes, labels };
  return { action: "warn", classes, labels };
}

function readEnvFile(file) {
  const values = {};
  if (!fs.existsSync(file)) return values;
  for (const line of fs.readFileSync(file, "utf8").split(/\r?\n/)) {
    const m = line.match(/^\s*([A-Za-z_][A-Za-z0-9_]*)=(.*)$/);
    if (!m) continue;
    values[m[1]] = m[2].trim().replace(/^["']|["']$/g, "");
  }
  return values;
}

export function pgAddress(root) {
  const fromDev = readEnvFile(path.join(root, "server", "dev-env.local"));
  const pick = (key, fallback) => process.env[key] || fromDev[key] || fallback;
  return { host: pick("OA_TEST_PG_HOST", "127.0.0.1"), port: Number(pick("OA_TEST_PG_PORT", "15432")) };
}

export function probePg({ host, port }, timeoutMs = 1500) {
  return new Promise((resolve) => {
    const socket = net.createConnection({ host, port });
    const done = (ok) => {
      socket.destroy();
      resolve(ok);
    };
    socket.setTimeout(timeoutMs, () => done(false));
    socket.once("connect", () => done(true));
    socket.once("error", () => done(false));
  });
}

function runLocal(root, classes) {
  const script = path.join(root, "server", ".agents", "scripts", "check-integration.sh");
  return spawnSync("bash", [script], {
    cwd: root,
    env: { ...process.env, OA_TEST_PATTERN: classes },
    stdio: "inherit",
  });
}

function shQuote(s) {
  return `'${String(s).replace(/'/g, `'\\''`)}'`;
}

// 远端选型①：本地 git archive HEAD 经 ssh 管道解到远端临时目录，不碰可能陈旧的远端仓树
// 临时目录固定为 /tmp/sensitive-gate-$$，EXIT trap 保证结束清理（含失败/中断）
// 执行体复用 check-integration.sh（模板库秒建 + 自适应多 fork 并发 + 512MiB 保险丝）
export function buildRemoteScript({ remoteDir, classes }) {
  const remoteDevEnv = shQuote(`${remoteDir}/server/dev-env.local`);
  return [
    "set -e",
    "TMP=/tmp/sensitive-gate-$$",
    'cleanup() { rm -rf "$TMP"; }',
    "trap cleanup EXIT",
    "trap 'exit 130' HUP INT TERM",
    'mkdir -p "$TMP"',
    'tar -x -C "$TMP"',
    `if [ -f ${remoteDevEnv} ]; then ln -s ${remoteDevEnv} "$TMP/server/dev-env.local"; fi`,
    'cd "$TMP"',
    `OA_TEST_PATTERN=${shQuote(classes)} bash server/.agents/scripts/check-integration.sh`,
  ].join("\n");
}

export function buildRemoteCommand({ root, remoteSsh, remoteDir, classes, sshBin = "ssh" }) {
  const script = buildRemoteScript({ remoteDir, classes });
  return (
    `${shQuote("git")} -C ${shQuote(root)} archive HEAD | ` +
    `${shQuote(sshBin)} -o BatchMode=yes -o ConnectTimeout=8 ${shQuote(remoteSsh)} ${shQuote(script)}`
  );
}

function runRemote(root, remoteSsh, remoteDir, classes) {
  const cmd = buildRemoteCommand({ root, remoteSsh, remoteDir, classes });
  return spawnSync("bash", ["-c", `set -o pipefail; ${cmd}`], { stdio: "inherit" });
}

function parseArgs(argv) {
  const opts = { root: process.cwd(), base: "main", remoteSsh: "", remoteDir: "" };
  for (let i = 0; i < argv.length; i++) {
    const a = argv[i];
    if (a === "--help" || a === "-h") opts.help = true;
    else if (a === "--root") opts.root = argv[++i];
    else if (a === "--base") opts.base = argv[++i];
    else if (a === "--remote-ssh") opts.remoteSsh = argv[++i] ?? "";
    else if (a === "--remote-dir") opts.remoteDir = argv[++i] ?? "";
    else throw new Error(`未知参数: ${a}`);
  }
  return opts;
}

async function main() {
  const opts = parseArgs(process.argv.slice(2));
  if (opts.help) {
    console.log(
      "用法: node harness/lib/sensitive-gate.mjs [--root 仓根] [--base main] [--remote-ssh HOST] [--remote-dir DIR]",
    );
    return 0;
  }
  const root = path.resolve(opts.root);
  const diff = spawnSync("git", ["-C", root, "diff", "--name-only", `${opts.base}...HEAD`], {
    encoding: "utf8",
  });
  if (diff.status !== 0) {
    console.error(`✘ 收工集成闸: 取改动清单失败 (git diff ${opts.base}...HEAD): ${diff.stderr.trim()}`);
    return 1;
  }
  const files = diff.stdout.split(/\r?\n/).filter(Boolean);
  if (files.length === 0) {
    console.log("⏭ 收工集成闸: 空 diff，跳过");
    return 0;
  }
  const plan = await resolveGatePlan(files, root);
  const address = pgAddress(root);
  // 只有本机回环 PG 可达才走本地跑；Mac 指向 EasyTier/隧道地址一律转远端 dev 机跑，避开隧道慢跑与隧道闸
  const pgReachable = isLocalHost(address.host) && (await probePg(address));
  const d = decide({
    files,
    classes: plan.classes,
    labels: plan.labels,
    pgReachable,
    remoteSsh: opts.remoteSsh,
  });
  const classes = d.classes.join(",");
  if (d.action === "skip") {
    console.log("⏭ 收工集成闸: 改动未触及后端/敏感路径，跳过");
    return 0;
  }
  const summary = `命中 [${d.labels.join("、")}] → 共 ${d.classes.length} 个测试类`;
  if (d.action === "warn") {
    console.warn(
      `⚠ 收工集成闸: ${summary}，` +
        `但本机 PG ${address.host}:${address.port} 不可达且未传 --remote-ssh — 跳过真 PG 集成测试（不阻断收工）`,
    );
    return 0;
  }
  if (d.action === "local") {
    console.log(`▶ 收工集成闸: ${summary}（本机 PG 可达，本地 check-integration.sh 多 fork 执行）`);
    const r = runLocal(root, classes);
    if (r.status !== 0) {
      console.error(`✘ 收工集成闸: 集成测试失败 (exit ${r.status ?? "signal"})`);
      return 1;
    }
    console.log(`✔ 收工集成闸通过（本地，${d.classes.length} 类）`);
    return 0;
  }
  if (!opts.remoteDir) {
    console.error("✘ 收工集成闸: 传了 --remote-ssh 但缺 --remote-dir，无法在远端执行");
    return 1;
  }
  console.log(
    `▶ 收工集成闸: ${summary}（本机无直连 PG，ssh ${opts.remoteSsh} 传 HEAD 到 /tmp/sensitive-gate-<pid> 远端 check-integration.sh 多 fork 执行）`,
  );
  const r = runRemote(root, opts.remoteSsh, opts.remoteDir, classes);
  if (r.status !== 0) {
    console.error(`✘ 收工集成闸: 远端集成测试失败 (exit ${r.status ?? "signal"})`);
    return 1;
  }
  console.log(`✔ 收工集成闸通过（远端，${d.classes.length} 类）`);
  return 0;
}

if (process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  main().then(
    (code) => process.exit(code),
    (err) => {
      console.error(`✘ 收工集成闸: ${err.message}`);
      process.exit(1);
    },
  );
}
