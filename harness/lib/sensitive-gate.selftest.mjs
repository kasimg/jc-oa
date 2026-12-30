#!/usr/bin/env node
// 收工真 PG 集成闸自测：敏感路径映射 / 后端改动自动并入 safety ∪ diff-biz / 本机回环判据 / 远端 check-integration.sh 脚本
import assert from "node:assert/strict";
import path from "node:path";
import { spawnSync } from "node:child_process";
import { fileURLToPath } from "node:url";
import {
  mapFiles,
  decide,
  isLocalHost,
  touchesServerGate,
  resolveGatePlan,
  buildRemoteScript,
  buildRemoteCommand,
} from "./sensitive-gate.mjs";

const REPO = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "../..");
const cases = [];
const test = (name, fn) => cases.push({ name, fn });

const MIGRATION = "server/src/main/resources/db/migration/V999__demo.sql";
const SEED = "server/db/seed/auth.sql";
const PERM = "server/src/main/java/com/jc/oa/common/permission/PermCodes.java";
const PORTAL = "server/src/main/java/com/jc/oa/settle/service/SettleViewAssembler.java";
const SETTLE_BIZ = "server/src/main/java/com/jc/oa/settle/service/SettleBillService.java";

test("命中：改迁移映射到 3 个敏感定向测试类", () => {
  const r = mapFiles([MIGRATION]);
  assert.deepEqual(r.labels, ["迁移"]);
  assert.deepEqual(r.classes, ["DbRuleGuardTest", "DataScopeTabPointsSeedTest", "ReportSettleFlowTest"]);
});

test("未命中：改前端文档跳过（也不触发后端集成）", async () => {
  assert.deepEqual(mapFiles(["web/docs/guide.md"]), { classes: [], labels: [] });
  assert.equal(touchesServerGate(["web/docs/guide.md", "web/src/App.vue"]), false);
  const plan = await resolveGatePlan(["web/docs/guide.md", "web/src/App.vue"], REPO);
  assert.equal(plan.classes.length, 0);
  assert.equal(decide({ files: ["web/docs/guide.md"], classes: plan.classes, pgReachable: false, remoteSsh: "" }).action, "skip");
});

test("空 diff：无改动跳过", () => {
  assert.deepEqual(mapFiles([]), { classes: [], labels: [] });
  assert.equal(decide({ files: [], pgReachable: false, remoteSsh: "" }).action, "skip");
});

test("后端业务改动：自动并入 full safety ∪ diff-biz 且去重", async () => {
  assert.equal(touchesServerGate([SETTLE_BIZ]), true);
  const plan = await resolveGatePlan([SETTLE_BIZ], REPO);
  assert.ok(plan.safetyCount > 50, `应拉入全站安全/边界类，实际 ${plan.safetyCount}`);
  assert.ok(plan.bizCount > 0, `应拉入 settle 业务流类，实际 ${plan.bizCount}`);
  assert.equal(new Set(plan.classes).size, plan.classes.length, "合并类列表应去重");
  assert.ok(plan.classes.includes("DbRuleGuardTest"));
  assert.ok(plan.classes.some((c) => c.startsWith("Settle")));
});

test("多命中：迁移+seed+权限目录+门户投影合并去重", () => {
  const r = mapFiles([MIGRATION, SEED, PERM, PORTAL]);
  assert.deepEqual(r.labels, ["迁移", "seed", "权限目录", "门户投影"]);
  assert.equal(r.classes.length, 3 + 2 + 5 + 5);
  assert.equal(new Set(r.classes).size, r.classes.length);
  assert.ok(r.classes.includes("DataScopeTabPointsSeedTest"));
  assert.ok(r.classes.includes("BootstrapGoldenFace*Test"));
  assert.ok(r.classes.includes("SupplierPortalTest"));
});

test("映射边界：同名单文件不误命中", () => {
  assert.deepEqual(mapFiles(["web/docs/server/db/seed/x.md"]).classes, []);
  assert.equal(touchesServerGate(["web/docs/server/src/a.java"]), false);
  assert.equal(touchesServerGate(["server/docs/readme.md"]), false);
});

test("本机回环判据：127.0.0.1/localhost/::1 为本机，EasyTier/隧道 IP 不误判本地", () => {
  assert.equal(isLocalHost("127.0.0.1"), true);
  assert.equal(isLocalHost("localhost"), true);
  assert.equal(isLocalHost("::1"), true);
  assert.equal(isLocalHost("10.0.0.2"), false);
  assert.equal(isLocalHost("198.51.100.10"), false);
});

test("无 PG 无 SSH：命中但只告警不阻断", () => {
  const d = decide({ files: [MIGRATION], pgReachable: false, remoteSsh: "" });
  assert.equal(d.action, "warn");
  assert.equal(d.classes.length, 3);
});

test("本机 PG 可达：本地跑", () => {
  const d = decide({ files: [MIGRATION], pgReachable: true, remoteSsh: "" });
  assert.equal(d.action, "local");
});

test("本机 PG 不可达但配了远端：ssh 远端跑", () => {
  const d = decide({ files: [MIGRATION], pgReachable: false, remoteSsh: "dev-box" });
  assert.equal(d.action, "remote");
});

test("远端路径：HEAD 同步进临时目录、软链 dev-env.local、走 check-integration.sh、结束清理", () => {
  const remoteDir = "/srv/jc-oa";
  const classes = "DbRuleGuardTest,DataScopeTabPointsSeedTest,ReportSettleFlowTest";
  const script = buildRemoteScript({ remoteDir, classes });
  assert.match(script, /TMP=\/tmp\/sensitive-gate-\$\$/);
  assert.match(script, /trap cleanup EXIT/);
  assert.match(script, /rm -rf "\$TMP"/);
  assert.match(script, /tar -x -C "\$TMP"/);
  assert.match(script, /ln -s '\/srv\/jc-oa\/server\/dev-env\.local' "\$TMP\/server\/dev-env\.local"/);
  assert.match(script, /cd "\$TMP"/);
  assert.match(script, /OA_TEST_PATTERN='DbRuleGuardTest,DataScopeTabPointsSeedTest,ReportSettleFlowTest' bash server\/\.agents\/scripts\/check-integration\.sh/);
  assert.equal(spawnSync("bash", ["-n"], { input: script }).status, 0);
  // 不得直接在远端仓根/server 陈旧树里跑
  assert.ok(!script.includes(`cd '${remoteDir}/server'`));
  assert.ok(!script.includes(`cd ${remoteDir}/server`));
});

test("远端命令：ssh 可 mock 为打印命令，管道送 git archive HEAD", () => {
  const cmd = buildRemoteCommand({
    root: "/repo",
    remoteSsh: "dev-box",
    remoteDir: "/srv/jc-oa",
    classes: "DbRuleGuardTest",
    sshBin: "echo",
  });
  assert.match(cmd, /^'git' -C '\/repo' archive HEAD \| 'echo' -o BatchMode=yes -o ConnectTimeout=8/);
  assert.match(cmd, /dev-box/);
  assert.match(cmd, /TMP=\/tmp\/sensitive-gate-\$\$/);
  assert.match(cmd, /tar -x -C "\$TMP"/);
  assert.match(cmd, /rm -rf "\$TMP"/);
  assert.match(cmd, /OA_TEST_PATTERN=.*DbRuleGuardTest.*check-integration\.sh/);
});

let failed = 0;
for (const c of cases) {
  try {
    await c.fn();
    console.log(`✔ ${c.name}`);
  } catch (err) {
    failed++;
    console.error(`✘ ${c.name}: ${err.message}`);
  }
}
if (failed > 0) {
  console.error(`收工集成闸自测失败 ${failed}/${cases.length}`);
  process.exit(1);
}
console.log(`收工集成闸自测全绿 ${cases.length}/${cases.length}`);
