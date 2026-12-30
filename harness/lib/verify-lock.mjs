// verify 同 worktree 互斥锁：同一个仓目录同时只跑一个 fast/full/push verify（防并发写 target / vite 临时文件）。
// 锁文件在 STATE_DIR，按 worktree 路径哈希区分；持锁 pid 已死可接管；等待超时报错。
// 自测：node harness/lib/verify-lock.selftest.mjs
import crypto from "node:crypto";
import fs from "node:fs";
import path from "node:path";

export function lockPathFor(root, stateDir) {
  const hash = crypto.createHash("sha1").update(root).digest("hex").slice(0, 12);
  return path.join(stateDir, `verify-${hash}.lock`);
}

function pidAlive(pid) {
  if (!Number.isInteger(pid) || pid <= 0) {
    return false;
  }
  try {
    process.kill(pid, 0);
    return true;
  } catch (error) {
    return error.code === "EPERM";
  }
}

export async function acquireVerifyLock({
  root,
  stateDir,
  pid = process.pid,
  timeoutMs = 120000,
  waitMs = 250,
  log = console.error,
}) {
  fs.mkdirSync(stateDir, { recursive: true });
  const file = lockPathFor(root, stateDir);
  const deadline = Date.now() + timeoutMs;
  let told = false;
  for (;;) {
    try {
      const fd = fs.openSync(file, "wx");
      fs.writeSync(fd, JSON.stringify({ pid, root, startedAt: new Date().toISOString() }));
      fs.closeSync(fd);
      return () => {
        try {
          const cur = JSON.parse(fs.readFileSync(file, "utf8"));
          if (cur.pid === pid) {
            fs.unlinkSync(file);
          }
        } catch {
          /* 已被删或损坏：不强删别人的锁 */
        }
      };
    } catch (error) {
      if (error.code !== "EEXIST") {
        throw error;
      }
      let holder = null;
      try {
        holder = JSON.parse(fs.readFileSync(file, "utf8"));
      } catch {
        // 空/半写锁：刚创建还没写完就等等；超过 10 秒视为坏锁清掉
        try {
          if (Date.now() - fs.statSync(file).mtimeMs > 10000) {
            fs.unlinkSync(file);
            continue;
          }
        } catch {
          /* 锁刚被别的进程删了，重试 */
        }
      }
      if (holder?.pid && !pidAlive(holder.pid)) {
        try {
          fs.unlinkSync(file);
        } catch {
          /* 别人先删了 */
        }
        continue;
      }
      if (Date.now() > deadline) {
        throw new Error(
          `另一个 verify 进程（pid ${holder?.pid ?? "未知"}）仍在跑本 worktree 门禁；等了 ${Math.round(timeoutMs / 1000)}s，放弃`,
        );
      }
      if (!told) {
        log(`⏳ 另一个 verify 进程（pid ${holder?.pid ?? "未知"}）正在本 worktree 跑，等待它结束…`);
        told = true;
      }
      await new Promise((resolve) => setTimeout(resolve, waitMs));
    }
  }
}