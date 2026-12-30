// 巨文件闸 (2026-11-09 harness 机制闸刀; web 红线总纲 G 章「src/ 下 >800 行文件只减不增」的机器半边)。
// 零基线硬拦: src/ 下任何文件超 800 行即红 (拆到线内再提交), 无存量名单。
import fs from "node:fs";
import path from "node:path";
import {
  ROOT,
  fail,
  fixtureText,
  loadRule,
  parseCheckArgs,
  pass,
  relPath,
} from "../lib/core.mjs";

const RULE = "web.fast.giant-files";
const LIMIT = 800;
const args = parseCheckArgs(process.argv.slice(2));

if (args.help) {
  console.log(`用法: node harness/checks/web-giant-files.mjs | --fixture <判定样本>
fixture 每行「<路径> <现行数>」(# 开头与空行跳过; 现行数写 - 表示文件已删), 逐行走与真扫同一判定; 任一行超线 exit 2`);
  process.exit(0);
}

function walk(dir, out) {
  if (!fs.existsSync(dir)) {
    return;
  }
  for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
    const full = path.join(dir, entry.name);
    if (entry.isDirectory()) {
      walk(full, out);
    } else if (entry.isFile()) {
      out.push(full);
    }
  }
}

function expand(pattern) {
  const base = pattern.slice(0, pattern.indexOf("*")).replace(/\/+$/, "") || ".";
  const suffix = pattern.slice(pattern.lastIndexOf("*") + 1);
  const files = [];
  walk(path.join(ROOT, base), files);
  return files.map(relPath).filter((file) => file.endsWith(suffix));
}

/** 与 wc -l 同口径: 数换行符 */
function countLines(text) {
  return (text.match(/\n/g) ?? []).length;
}

/** 单文件判定; lines 为 null = 文件不存在 (工作区已删 / fixture 标 -) */
function judge({ file, lines }) {
  return lines !== null && lines > LIMIT
    ? `${file}: ${lines} 行超 ${LIMIT} 行线——拆到线内再提交 (零基线, 无存量豁免)`
    : null;
}

function parseFixture(text) {
  return text
    .split(/\r?\n/)
    .map((line) => line.trim())
    .filter((line) => line && !line.startsWith("#"))
    .map((line) => {
      const [file, rawLines] = line.split(/\s+/);
      const lines = rawLines === "-" ? null : Number(rawLines);
      if (!file || rawLines === undefined || (lines !== null && !Number.isFinite(lines))) {
        fail(`${RULE}: fixture 行格式坏: ${line}`, 1);
      }
      return { file, lines };
    });
}

function report(violations, okMessage) {
  if (violations.length > 0) {
    for (const violation of violations) {
      console.error(`  ${violation}`);
    }
    fail(`${RULE}: ${violations.length} 处巨文件违规 (红线总纲 G 章: src/ 下 >${LIMIT} 行文件只减不增)`, 2);
  }
  pass(okMessage);
}

const fixture = fixtureText(args);
if (fixture !== null) {
  const records = parseFixture(fixture);
  report(records.map(judge).filter(Boolean), `${RULE}: fixture ${records.length} 行判定无违规`);
  process.exit(0);
}

const rule = loadRule(RULE);
const files = [...new Set((rule.paths ?? []).flatMap(expand))].sort();
if (files.length === 0) {
  fail(`${RULE}: 扫描路径为空（检查 rule.paths 配置）`, 1);
}

const records = files.map((file) => ({
  file,
  lines: countLines(fs.readFileSync(path.join(ROOT, file), "utf8")),
}));
report(
  records.map(judge).filter(Boolean),
  `${RULE}: ${files.length} 个文件无超 ${LIMIT} 行巨文件`,
);
