// verify-lock 自测：拿锁/释放、互斥等待超时、死 pid 接管、不同 worktree 互不阻塞。全过退出码 0。
import { spawn } from "node:child_process";
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { once } from "node:events";
import { acquireVerifyLock, lockPathFor } from "./verify-lock.mjs";

const out = [];
const ok = (cond, name) => {
  if (!cond) out.push(name);
};
const tmp = fs.mkdtempSync(path.join(os.tmpdir(), "verify-lock-self-"));
const quiet = () => {};
let child = null;

try {
  const stateDir = path.join(tmp, "state");
  const rootA = "/repo/a";
  const rootB = "/repo/b";
  ok(lockPathFor(rootA, stateDir) !== lockPathFor(rootB, stateDir), "不同 worktree 锁路径不同");
  ok(lockPathFor(rootA, stateDir) === lockPathFor(rootA, stateDir), "同 worktree 锁路径稳定");

  // 拿锁 -> 再拿超时 -> 释放后可再拿
  const release = await acquireVerifyLock({ root: rootA, stateDir, timeoutMs: 200, waitMs: 20, log: quiet });
  const lockFile = lockPathFor(rootA, stateDir);
  ok(fs.existsSync(lockFile), "持锁期间锁文件存在");
  let err = "";
  try {
    await acquireVerifyLock({ root: rootA, stateDir, timeoutMs: 120, waitMs: 20, log: quiet });
  } catch (e) {
    err = e.message;
  }
  ok(err.includes("仍在跑"), "同 worktree 已有活锁：等待超时报错");
  release();
  ok(!fs.existsSync(lockFile), "释放后锁文件删除");
  const release2 = await acquireVerifyLock({ root: rootA, stateDir, timeoutMs: 200, waitMs: 20, log: quiet });
  release2();

  // 不同 worktree 不互等
  const ra = await acquireVerifyLock({ root: rootA, stateDir, timeoutMs: 200, waitMs: 20, log: quiet });
  const rb = await acquireVerifyLock({ root: rootB, stateDir, timeoutMs: 200, waitMs: 20, log: quiet });
  ok(fs.existsSync(lockPathFor(rootB, stateDir)), "不同 worktree 可同时持锁");
  rb();
  ra();

  // 死 pid 残留锁：接管
  fs.writeFileSync(lockFile, JSON.stringify({ pid: 99999999, root: rootA }));
  const r3 = await acquireVerifyLock({ root: rootA, stateDir, timeoutMs: 200, waitMs: 20, log: quiet });
  ok(JSON.parse(fs.readFileSync(lockFile, "utf8")).pid === process.pid, "死 pid 残留锁被接管");
  r3();

  // 真实子进程持锁：超时失败；子进程退出后可接管
  child = spawn("sleep", ["5"], { stdio: "ignore" });
  fs.writeFileSync(lockFile, JSON.stringify({ pid: child.pid, root: rootA }));
  let err2 = "";
  try {
    await acquireVerifyLock({ root: rootA, stateDir, timeoutMs: 100, waitMs: 20, log: quiet });
  } catch (e) {
    err2 = e.message;
  }
  ok(err2.includes(`pid ${child.pid}`), "活子进程持锁：超时报错点明持有 pid");
  child.kill("SIGKILL");
  await once(child, "exit");
  child = null;
  const r4 = await acquireVerifyLock({ root: rootA, stateDir, timeoutMs: 500, waitMs: 20, log: quiet });
  r4();
} catch (e) {
  out.push(`异常：${e.stack || e.message}`);
} finally {
  if (child) child.kill("SIGKILL");
  fs.rmSync(tmp, { recursive: true, force: true });
}

if (out.length) {
  console.error(`verify-lock 自测垮：\n- ${out.join("\n- ")}`);
  process.exit(1);
}
console.log("verify-lock 自测过：拿锁/释放/互斥等待超时/死 pid 接管/不同 worktree 互不阻塞");