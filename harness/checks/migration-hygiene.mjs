// 迁移卫生闸 (2026-11-12 刀 A): 迁移撞号两次穿透入 main (Flyway 部署必炸, docs/TODO.md L139 建议
// 挂了未做) + 红线 server 17「Flyway 只追加」纯人工的机器化。三个不变量:
//   ① 唯一: HEAD 树迁移文件 V<n> 号全局唯一 (并行收工 4.5 并 origin/main 后同名不同文件的
//      V240__a/V240__b 静默并存 = 撞号穿透的根, merge 不冲突、只有部署时炸);
//   ② 追加: diff <基线>..HEAD 迁移文件只许新增 (M/D/R = 改基线已存在的历史迁移, 已应用的库不会重跑);
//   ③ 越序: 新增号必须大于基线树最大号 (旧号晚到 = 槽 1 Flyway out-of-order 拒起)。
// fixture 模式: --fixture 传 diff 文本, 树列表走 env MH_HEAD_TREE / MH_BASE_TREE (换行分隔), 基线名走 MH_BASE。
import {
  fail,
  fixtureText,
  gitOutput,
  parseCheckArgs,
  pass,
} from "../lib/core.mjs";

const RULE = "server.git.migration-hygiene";
const MIGRATION_DIR = "server/src/main/resources/db/migration";
const VERSION = /^V(\d+)__.+\.sql$/;

const args = parseCheckArgs(process.argv.slice(2));

if (args.help) {
  console.log("用法: node harness/checks/migration-hygiene.mjs | --fixture <diff 文本> (env: MH_HEAD_TREE/MH_BASE_TREE)");
  process.exit(0);
}

function versionOf(file) {
  const match = VERSION.exec(file.slice(file.lastIndexOf("/") + 1));
  return match ? Number(match[1]) : null;
}

/** ①②③ 违例扫描, 输入是三条纯文本 (git ls-tree / git diff --name-status 的原始输出) */
function scan(headTreeText, baseTreeText, diffText) {
  const hits = [];
  const headFiles = headTreeText.split("\n").map((line) => line.trim()).filter(Boolean);

  // ① HEAD 树内号唯一
  const byNumber = new Map();
  for (const file of headFiles) {
    const version = versionOf(file);
    if (version === null) {
      continue;
    }
    byNumber.set(version, [...(byNumber.get(version) ?? []), file]);
  }
  for (const [version, files] of byNumber) {
    if (files.length > 1) {
      hits.push(`撞号: V${version} 有 ${files.length} 个文件 (${files.map((f) => f.slice(f.lastIndexOf("/") + 1)).join(", ")}) — 并行收工撞号, 后来者让号改大`);
    }
  }

  // ②③ diff 只许新增, 新增号须大于基线最大号
  const baseMax = Math.max(...baseTreeText.split("\n").map((line) => versionOf(line.trim())).filter((v) => v !== null), 0);
  for (const line of diffText.split("\n")) {
    const [status, ...paths] = line.trim().split(/\t/);
    if (!status) {
      continue;
    }
    const file = paths[paths.length - 1] ?? "";
    if (status.startsWith("A") || status.startsWith("C")) {
      const version = versionOf(file);
      if (version !== null && baseMax > 0 && version < baseMax) {
        hits.push(`越序: 新增 ${file.slice(file.lastIndexOf("/") + 1)} 号 V${version} < 基线最大号 V${baseMax} — Flyway out-of-order 拒起, 让号改大`);
      }
      continue;
    }
    hits.push(`改历史: diff 基线出现 ${status} ${file} — 迁移只追加 (红线 server 17), 改已应用迁移须新开迁移文件`);
  }
  return hits;
}

const fixture = fixtureText(args);
if (fixture !== null) {
  const headTree = process.env.MH_HEAD_TREE ?? "";
  const baseTree = process.env.MH_BASE_TREE ?? "";
  if (!headTree) {
    fail(`${RULE}: fixture 缺 env MH_HEAD_TREE`, 1);
  }
  const hits = scan(headTree, baseTree, fixture);
  if (hits.length > 0) {
    fail(`${RULE}: fixture 违例: ${hits.join("；")}`, 2);
  }
  pass(`${RULE}: fixture 迁移号唯一、只追加、无越序`);
  process.exit(0);
}

const BASE = process.env.MH_BASE ?? "origin/main";
const headTree = gitOutput(["ls-tree", "-r", "--name-only", "HEAD", "--", MIGRATION_DIR]) ?? "";
const baseTree = gitOutput(["ls-tree", "-r", "--name-only", BASE, "--", MIGRATION_DIR]);
const diffText = gitOutput(["diff", "--name-status", BASE, "HEAD", "--", MIGRATION_DIR]) ?? "";
if (baseTree === null) {
  fail(`${RULE}: 取不到基线 ${BASE} 的迁移清单 — 先 git fetch origin (push 前置同步后不该缺)`, 2);
}
const hits = scan(headTree, baseTree, diffText);
if (hits.length > 0) {
  for (const hit of hits) {
    console.error(`  ${hit}`);
  }
  fail(`${RULE}: 迁移卫生违例 ${hits.length} 处 — 修法: 回分支让号/新开迁移文件, 重跑 finish (幂等)`, 2);
}
pass(`${RULE}: 迁移号唯一、只追加、无越序 (基线 ${BASE})`);
