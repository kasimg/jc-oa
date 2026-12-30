// 样式审计扫描器 (任务计划-组件判定与样式审计-2026-11-16 §3.4; 判据语义权威档 =
// docs/归档/任务计划-样式全量审计-2026-11-16.md §二/§五 定案 + §3.1 判据表;
// 2026-11-17 页面模板统一线增 E 簇 table.mjs 四条 + A 簇 btn-in-filter/count-outside-pager):
// 预设规则机械扫描全部宇宙文件, 出逐文件 × 逐判据计数矩阵; baseline 只减不增
// (tests/style-audit.baseline.json), hard 规则零基线。
// CLI: node web/tools/style-audit.mjs [--json] [--rule=<id>] [--md] [--ledger] [--freeze]
//   --json    JSON 输出; 退出码 = 无超基线且宇宙互校咬合 ? 0 : 1
//   --rule=…  只跑指定规则
//   --md      markdown 矩阵 (规则 × 文件)
//   --ledger  机生成样式存量台账 (markdown → stdout, 域刀按此只减不增)
//   --freeze  全量首扫落盘 baseline (generatedFrom = 当前 HEAD 短哈希)
import { execSync } from 'node:child_process'
import { existsSync, readFileSync, writeFileSync } from 'node:fs'
import { dirname, join, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'
import { buildUniverse, crossCheck, printSummary } from './style-audit/universe.mjs'
import { rules as skeletonRules } from './style-audit/rules/skeleton.mjs'
import { rules as cardRules } from './style-audit/rules/card.mjs'
import { rules as controlRules } from './style-audit/rules/control.mjs'
import { rules as dataRules } from './style-audit/rules/data.mjs'
import { rules as tableRules } from './style-audit/rules/table.mjs'

// 转出口供测试 import (universe 单源在 universe.mjs; 测试只开本文件一个口)
export { buildUniverse, crossCheck }

const WEB = resolve(dirname(fileURLToPath(import.meta.url)), '..')
const BASELINE_PATH = join(WEB, 'tests/style-audit.baseline.json')
const IGNORE_PATH = join(WEB, 'tools/style-audit/ignore.json')

/** 规则注册表: {id, tier, pick, detect, bite, lines?} — 判据表 1:1 (现役 42 条; 退役 header-has-action / toolrow-levels) */
export const RULES = [...skeletonRules, ...cardRules, ...controlRules, ...dataRules, ...tableRules]

/**
 * line 级 ignore 白名单 (只减不增): { ruleId: { 文件相对路径: [行号…] } }。
 * 误报 (机械初筛咬不到语义边界的合法形态) 与「判据晚于代码的真违约存量」两类豁免都记这里;
 * 对应命中清零后条目即删, 测试⑤防僵尸条目。
 */
function loadIgnore() {
  if (!existsSync(IGNORE_PATH)) return {}
  return JSON.parse(readFileSync(IGNORE_PATH, 'utf8'))
}

/** 全量扫描 (供测试 import 与 CLI 共用): 只收 count>0 的 Finding;
 *  有 lines 的规则按 ignore 白名单过滤行命中后计数, 其余走 detect 原始计数 */
export function scanAll(only) {
  const u = buildUniverse()
  const ignore = loadIgnore()
  const findings = []
  for (const rule of RULES) {
    if (only && !only.includes(rule.id)) continue
    for (const rel of rule.pick(u)) {
      const text = readFileSync(join(WEB, rel), 'utf8')
      const count = rule.lines
        ? rule.lines(text).filter((ln) => !(ignore[rule.id]?.[rel] ?? []).includes(ln)).length
        : rule.detect(text)
      if (count > 0) findings.push({ ruleId: rule.id, file: rel, count })
    }
  }
  return findings
}

/** 超基线明细: hard 规则任何命中即超; base 规则计数 > baseline 冻结值即超 */
function overBaseline(findings, baseline) {
  const tiers = new Map(RULES.map((r) => [r.id, r.tier]))
  const over = []
  for (const f of findings) {
    if (tiers.get(f.ruleId) === 'hard') {
      over.push(`${f.ruleId} ${f.file}: ${f.count} 处 (hard 规则零基线, 任何命中即超)`)
      continue
    }
    const frozen = baseline.rules?.[f.ruleId]?.[f.file] ?? 0
    if (f.count > frozen) over.push(`${f.ruleId} ${f.file}: ${f.count} > 基线 ${frozen}`)
  }
  return over
}

function loadBaseline() {
  return JSON.parse(readFileSync(BASELINE_PATH, 'utf8'))
}

function toMatrix(findings, head = '# 样式审计矩阵 (规则 × 文件)\n\n') {
  let out = head
  for (const rule of RULES) {
    const rows = findings.filter((f) => f.ruleId === rule.id)
    const total = rows.reduce((n, f) => n + f.count, 0)
    out += `\n## ${rule.id} (${rule.tier}) — ${rows.length} 文件 / ${total} 处\n\n`
    out += rows.length ? `| 文件 | 计数 |\n| --- | --- |\n${rows.map((f) => `| ${f.file} | ${f.count} |`).join('\n')}\n` : '(无命中)\n'
  }
  return out
}

/** 台账头注: 机生成禁手改 + 重生成命令 (域刀对账按分节命中文件数只减不增) */
const LEDGER_HEAD =
  '# 样式存量台账 · 机生成\n\n' +
  '> 机生成禁手改, 重生成：`node web/tools/style-audit.mjs --ledger > docs/样式存量台账-1117.md`\n' +
  '> 用法: 域刀收官按各规则「N 文件」对账, 只减不增 (base 档基线由 `--freeze` 冻结到 `web/tests/style-audit.baseline.json`)。\n'

/* ── CLI (直接 node 跑才执行; 被测试 import 时只导出不算, 照 gen-map.mjs 先例) ── */
function main() {
  const argv = process.argv.slice(2)
  const only = argv.filter((a) => a.startsWith('--rule=')).map((a) => a.slice(7))
  const findings = scanAll(only.length ? only : undefined)
  const universe = buildUniverse()
  const universeProblems = crossCheck(universe)

  if (argv.includes('--freeze')) {
    const rules = {}
    for (const f of scanAll()) (rules[f.ruleId] ||= {})[f.file] = f.count
    const short = execSync('git rev-parse --short HEAD', { cwd: WEB }).toString().trim()
    const baseline = { generatedFrom: short, universe: universe.counts, rules }
    writeFileSync(BASELINE_PATH, `${JSON.stringify(baseline, null, 2)}\n`)
    printSummary(universe)
    console.log(`baseline 落盘: tests/style-audit.baseline.json (generatedFrom ${short})`)
    process.exit(0)
  }

  if (argv.includes('--ledger')) {
    console.log(toMatrix(scanAll(), LEDGER_HEAD))
    process.exit(0)
  }

  const over = overBaseline(findings, loadBaseline())
  const exitCode = over.length || universeProblems.length ? 1 : 0

  if (argv.includes('--json')) {
    console.log(JSON.stringify({ universe: universe.counts, findings, over, universeProblems }, null, 2))
  } else if (argv.includes('--md')) {
    console.log(toMatrix(findings))
    if (over.length) console.error(`超基线 ${over.length} 条:\n${over.join('\n')}`)
  } else {
    printSummary(universe)
    for (const rule of RULES) {
      const rows = findings.filter((f) => f.ruleId === rule.id)
      const total = rows.reduce((n, f) => n + f.count, 0)
      console.log(`${rule.id} (${rule.tier}): ${rows.length} 文件 / ${total} 处`)
    }
    if (universeProblems.length) console.error(`宇宙互校破:\n${universeProblems.join('\n')}`)
    if (over.length) console.error(`超基线 ${over.length} 条:\n${over.join('\n')}`)
    if (!over.length && !universeProblems.length) console.log('无超基线, 宇宙互校咬合')
  }
  process.exit(exitCode)
}

if (process.argv[1] && process.argv[1].endsWith('style-audit.mjs')) main()

