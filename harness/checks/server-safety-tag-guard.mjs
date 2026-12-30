// 数据安全测试标签守卫 (server.fast.safety-tag-guard):
// 确保所有命名表明属于数据安全/权限隔离/越权拒绝/脱敏/门户隔离/事务原子/DB守卫的后端测试类
// （排除 13 个已在 fast 运行的 ArchUnit/纪律单测）都显式标注 @Tag("data-safety") 或 @Tag("release-boundary")，
// 防止新写的安全防线测试漏进 full 门禁。
import fs from "node:fs";
import path from "node:path";
import {
  ROOT,
  fail,
  fixtureText,
  parseCheckArgs,
  pass,
  relPath,
} from "../lib/core.mjs";

const RULE = "server.fast.safety-tag-guard";
const TEST_ROOT = path.join(ROOT, "server/src/test/java");

// 与 check-integration.sh / server-full-diff-biz.mjs 共用单源：这 13 个类归 fast（check-java.sh），不进 full
const FAST_ARCH_TESTS = new Set(
  JSON.parse(fs.readFileSync(path.join(ROOT, "harness/lib/fast-arch-tests.json"), "utf8")).map(
    (name) => `${name}.java`,
  ),
);

const SAFETY_NAME = /(Perm|Auth|Deny|Scope|Boundary|Security|Atomic|Writeback|Session|Principal|Tenant|Portal|SelfWrite|Isolation|Privacy|Mask|Sensitive|Encrypt|FileReadGate|FileStore|FilePreview|MasterDataDelete|MasterDeleteSupport|DbRuleGuard|DupKeyGuard|SysUniqueIndexGuard|OrgBoundaryGuard|PermissionMatrixGuards|BootstrapGoldenFace|WriteGate)/i;
const SAFETY_TAG = /@Tag\(\s*"(data-safety|release-boundary)"\s*\)/;

const args = parseCheckArgs(process.argv.slice(2));

if (args.help) {
  console.log("用法: node harness/checks/server-safety-tag-guard.mjs | --fixture <java 文件>");
  process.exit(0);
}

function walkJava(dir, out = []) {
  if (!fs.existsSync(dir)) {
    return out;
  }
  for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
    const full = path.join(dir, entry.name);
    if (entry.isDirectory()) {
      walkJava(full, out);
    } else if (entry.name.endsWith("Test.java")) {
      out.push(full);
    }
  }
  return out;
}

export function checkJavaSource(fileLabel, source) {
  if (SAFETY_TAG.test(source)) {
    return null;
  }
  // 抽象基类（如 ScopeRulesBaseTest）不直接运行，跳过
  if (/\babstract\s+class\b/.test(source)) {
    return null;
  }
  return `${fileLabel}: 命中安全/边界测试命名规范，但缺少 @Tag("data-safety") 或 @Tag("release-boundary")`;
}

const fixture = fixtureText(args);
if (fixture !== null) {
  const err = checkJavaSource(args.fixture, fixture);
  if (err) {
    fail(`${RULE}: ${err}`, 2);
  }
  pass(`${RULE}: fixture 标签合规`);
  process.exit(0);
}

const files = walkJava(TEST_ROOT);
const hits = [];
let checked = 0;

for (const file of files) {
  const base = path.basename(file);
  if (FAST_ARCH_TESTS.has(base) || !SAFETY_NAME.test(base)) {
    continue;
  }
  checked += 1;
  const source = fs.readFileSync(file, "utf8");
  const err = checkJavaSource(relPath(file), source);
  if (err) {
    hits.push(err);
  }
}

if (hits.length > 0) {
  for (const hit of hits) {
    console.error(`  ${hit}`);
  }
  fail(`${RULE}: ${hits.length} 个安全/边界测试缺 @Tag("data-safety") 或 @Tag("release-boundary")`, 2);
}

pass(`${RULE}: 检查 ${checked} 个安全/边界测试类，标签齐全`);
