// 金额精度静态防回潮门禁 (ADR 0005): server/web/app 各扫本域业务模块。
import fs from "node:fs";
import path from "node:path";
import { ROOT, fail, fixtureText, parseCheckArgs, pass, relPath } from "../lib/core.mjs";
import { inferScopeFromPath, isMoneyDomain, isMoneyExempt, scanSource } from "../lib/money-guard.mjs";

const RULE = "money-precision";
const args = parseCheckArgs(process.argv.slice(2));

if (args.help) {
  console.log(`用法: node harness/checks/money-precision.mjs <server|web|app> | --fixture <样本文件>
server: 业务域禁裸 BigDecimal.setScale / doubleValue / Double 金额输出;
web/app: 业务域禁裸 .toFixed() / Math.round(... * 100) / 100; 公共金额模块与人事薪资/社保豁免.
fixture 路径含 server./web./app. 前缀判定作用域 (按业务域文件扫描).`);
  process.exit(0);
}

function walk(dir, exts, out = []) {
  if (!fs.existsSync(dir)) {
    return out;
  }
  for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
    const full = path.join(dir, entry.name);
    if (entry.isDirectory()) {
      if (entry.name !== "node_modules") walk(full, exts, out);
    } else if (exts.some((ext) => entry.name.endsWith(ext))) {
      out.push(full);
    }
  }
  return out;
}

function scanTree(scope) {
  const roots = scope === "server"
    ? ["server/src/main/java"]
    : scope === "web"
      ? ["web/src", "web/portal/src"]
      : ["app/src"];
  const exts = scope === "server" ? [".java"] : [".ts", ".vue"];
  const hits = [];
  let checked = 0;
  for (const root of roots) {
    for (const file of walk(path.join(ROOT, root), exts)) {
      const rel = relPath(file);
      if (isMoneyExempt(rel) || !isMoneyDomain(scope, rel)) continue;
      checked += 1;
      hits.push(...scanSource(scope, rel, fs.readFileSync(file, "utf8")));
    }
  }
  return { hits, checked };
}

const fixture = fixtureText(args);
if (fixture !== null) {
  const scope = inferScopeFromPath(args.fixture);
  if (!scope) {
    fail(`${RULE}: fixture 路径无法识别作用域 (需含 server./web./app.)`, 1);
  }
  const hits = scanSource(scope, args.fixture, fixture, { assumeDomain: true });
  if (hits.length > 0) {
    for (const hit of hits) {
      console.error(`  ${hit}`);
    }
    fail(`${RULE}: fixture 命中金额精度违规`, 2);
  }
  pass(`${RULE}: fixture ${args.fixture} 金额精度合规`);
  process.exit(0);
}

const scope = args.arg;
if (!["server", "web", "app"].includes(scope)) {
  fail(`${RULE}: 用法 node harness/checks/money-precision.mjs <server|web|app> | --fixture <文件>`, 1);
}
const { hits, checked } = scanTree(scope);
if (hits.length > 0) {
  for (const hit of hits) {
    console.error(`  ${hit}`);
  }
  fail(`${RULE}: ${scope} 业务域 ${hits.length} 处金额精度违规`, 2);
}
pass(`${RULE}: ${scope} ${checked} 个业务域文件金额精度合规`);
