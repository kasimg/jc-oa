// 权限点对账闸 (K2 刀 2026-11-09; 模板钦定刀「权限点字面量 94 处」的机器半边)。
// 三钉:
//   ① web/src 的 hasPoint('x') / hasAnyPoint(['x']) / holds('x') 内联字面量零存在 —— 实参一律
//      引 permPoints.ts 的 PT 词表 (键 = 值, 引错键编译期红);
//   ② PT 词表每个值必须能在 server 词面里找到 (Constants 类 / permission-policy.json / db 迁移与
//      种子的 act: 词, 归一剥 act: 前缀) —— web 点位 server 无定义 = 断链, 提交即红;
//   ③ PT 键 = 值 (键值对不一致 = 手滑, 红)。
// 本闸只钉词面不动权限面: server 侧点位的授权/金矩阵基线不在本闸射程。
import fs from "node:fs";
import path from "node:path";
import { ROOT, fail, fixtureText, parseCheckArgs, pass } from "../lib/core.mjs";

const RULE = "web.fast.perm-points";
const args = parseCheckArgs(process.argv.slice(2));
const fixture = fixtureText(args);
if (fixture !== null) {
  // fixture 形态 (逐行): PT <键> <值> <server有|server缺> / INLINE <示意行>
  let bad = [];
  let ptCount = 0;
  for (const line of fixture.split("\n")) {
    const t = line.trim();
    if (!t || t.startsWith("#")) continue;
    const cols = t.split(/\s+/);
    if (cols[0] === "PT") {
      ptCount++;
      const [, key, value, hit] = cols;
      if (key !== value) bad.push(`PT 键值不一致: ${key} ≠ ${value}`);
      if (hit === "server缺") bad.push(`PT 值 server 词面缺失: ${value}`);
    } else if (cols[0] === "INLINE") {
      bad.push(`hasPoint 内联字面量: ${t}`);
    }
  }
  if (ptCount === 0) bad.push("fixture 无 PT 行");
  if (bad.length) {
    for (const b of bad) console.error(`  ${b}`);
    fail(`${RULE}: fixture 反例命中 ${bad.length} 处`, 2);
  }
  pass(`${RULE}: fixture 通过 (PT ${ptCount} 行对齐, 无内联字面量)`);
}

const rel = (p) => path.relative(ROOT, p).replaceAll("\\", "/");
const read = (p) => fs.readFileSync(p, "utf8");
const walk = (dir, out = []) => {
  if (!fs.existsSync(dir)) return out;
  for (const e of fs.readdirSync(dir, { withFileTypes: true })) {
    const p = path.join(dir, e.name);
    if (e.isDirectory()) walk(p, out);
    else out.push(p);
  }
  return out;
};

// ① web/src 内联字面量零存在 (PT 词表文件自身除外 —— 它只有键值对, 不含调用)
const webFiles = walk(path.join(ROOT, "web/src")).filter((f) => /\.(ts|vue)$/.test(f) && !f.endsWith("permPoints.ts"));
const inlineHits = [];
for (const f of webFiles) {
  const src = read(f);
  for (const m of src.matchAll(/hasPoint\('[a-z0-9.]+'|hasAnyPoint\(\['[a-z0-9.]+'|holds(?:\?\.)?\('[a-z0-9.]+'/g)) {
    inlineHits.push(`${rel(f)}: ${m[0]}`);
  }
}

// ② PT 词表 (键=值 对) 与 ③ server 词面对账
const ptSrc = read(path.join(ROOT, "web/src/permPoints.ts"));
const ptPairs = [...ptSrc.matchAll(/'([a-z0-9]+(?:\.[A-Za-z0-9]+)*)': '([a-z0-9]+(?:\.[A-Za-z0-9]+)*)',/g)];
if (!ptPairs.length) {
  fail(`${RULE}: permPoints.ts 未解析到 PT 键值对`);
  process.exit(2);
}

const serverFiles = [
  ...walk(path.join(ROOT, "server/src/main/java")).filter((f) => f.endsWith(".java")),
  ...walk(path.join(ROOT, "server/src/main/resources")),
  ...walk(path.join(ROOT, "server/db")),
];
const serverTokens = new Set();
for (const f of serverFiles) {
  if (!/\.(java|json|sql)$/.test(f)) continue;
  const src = read(f);
  for (const m of src.matchAll(/"(act:[a-z0-9.]+|[a-z0-9]+(?:\.[A-Za-z0-9]+)+)"/g)) {
    const t = m[1];
    serverTokens.add(t.startsWith("act:") ? t.slice(4) : t);
  }
}

const keyMismatch = ptPairs.filter(([, k, v]) => k !== v).map((m) => `PT 键值不一致: '${m[1]}' ≠ '${m[2]}'`);
const missing = ptPairs.filter(([, , v]) => !serverTokens.has(v)).map((m) => `PT 值 server 词面缺失: '${m[2]}'`);

const problems = [...keyMismatch, ...missing, ...inlineHits.map((h) => `hasPoint 内联字面量: ${h}`)];
if (problems.length) {
  for (const p of problems) console.error(`  ${p}`);
  fail(`${RULE}: ${problems.length} 处命中 (只看词面; server 词面集 ${serverTokens.size} 词)`, 2);
}
pass(`${RULE}: PT ${ptPairs.length} 点全对齐 server 词面 (${serverTokens.size} 词), web/src 无内联字面量`);
