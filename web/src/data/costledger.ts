// 成本台账 — 财务分析·成本管理的唯一出数口（只出数不改数）
// 口径 = 单据侧派生（结算单支付成功 / 报销已付款 / 工资代付成功）+ 无单据补认台账种子 + 存量流水兜底「其他」
// 双轨（D-fin，契约 docs/api-contracts/fin.md §3）：C7 退役后缺省(未设置 VITE_API_DOMAINS)实 API,
// 由 ensureFinBoot 换水进本文件 SUPP_COST_ENTRIES 与 banks 四数组 (B7b 起 fin 域九键全部走
// GET /api/<键> 读端点, bootstrap 轨退出、聚合侧留至 B9 删)；
//   expTree/expMap/costHook 三键转交 exptree.ts 的三个 apply 入口, coAccounts 转交 coaccts.ts
//   (fin 域九键仍只在 ensureFinBoot 这一次读里发)；
// 换水成功前/失败后仍出完整 mock 台账（派生段 + 种子），'mock' 轨行为逐字不变。
import { reactive } from 'vue'
import { seedRows, makeBoot, unwrap, type Envelope } from '@/data/helpers'
import { get } from '@/api/http'
import { REIMBURSEMENTS } from './reimbursements'
import {
  EXP_TREE, applyCostHook, applyExpMap, applyExpTree,
  expName, expNode, expPathText, hookNode,
} from './exptree'
import { PAYROLL_PAYMENTS, payrollPaid, SETTLE_BILLS } from './settles'
import { billPaid } from '../biz/settle'
import {
  BANK_ACCOUNTS, BANK_FLOWS, applyBankBatchRows, applyBankRuleRows,
  type BankAccount, type BankFlow, type ImportBatch, type ParseRule,
} from './banks'
import { applyCoAcctRows, type CoAcct } from './coaccts'
import { csvRow } from '../utils/csv'
import { decFixed, decShift, decText, moneyFixed, parseDec } from '@/biz/decimal'
import { domainOn } from '@/utils/apiDomains'
import { REIM_STATES } from '@/biz/state-texts.gen';
import { SUPP_COST_ENTRIES_SEED } from './costledger.seed'


export type CostSource = '结算' | '报销' | '工资' | '补认'
export interface CostEntry { month: string /* YYYY-MM */, code: string /* 支出分类树 E 编码 */, amount: number, source: CostSource }

/** 无单据补认台账 + 存量流水（银行流水模块建成后由其接管这批补认/校正数据）; API 轨换水后承载后端全量台账快照 */
export const SUPP_COST_ENTRIES = reactive<CostEntry[]>(seedRows('fin', SUPP_COST_ENTRIES_SEED))

/** 全量成本台账：单据侧现算 + 补认种子 */
export function costLedger(): CostEntry[] {
  // API 轨换水成功后: 后端 costs 键即全量台账快照, 不再本地派生（契约 §1）
  if (FIN_API_ON && finHydrated) return SUPP_COST_ENTRIES
  const out: CostEntry[] = []
  for (const b of SETTLE_BILLS) {
    if (billPaid(b) && b.costAt) out.push({ month: b.costAt.slice(0, 7), code: b.costNode || hookNode('settle'), amount: b.amount, source: '结算' })
  }
  for (const r of REIMBURSEMENTS) {
    if (r.state === REIM_STATES.paid && r.payAt) out.push({ month: r.payAt.slice(0, 7), code: r.node || 'E9', amount: r.amount, source: '报销' })
  }
  for (const p of PAYROLL_PAYMENTS) {
    // 工资行已付判据收口 payrollPaid (SRC 工资域原生词「打款成功」); 归月优先打款日快照 costAt,
    // 无快照(历史档)回落工资月份 —— 与结算行 billPaid && costAt 同构
    if (payrollPaid(p.state)) out.push({ month: (p.costAt || p.month).slice(0, 7), code: p.costNode || hookNode('salary'), amount: p.amount, source: '工资' })
  }
  out.push(...SUPP_COST_ENTRIES)
  return out
}

/** 期间粒度键控单源 (Q24 词表批二): 比较引键 (GRANS.month 式); 看板/成本/首屏共用 */
export const GRANS = { month: '月', quarter: '季', year: '年' } as const
export type Gran = (typeof GRANS)[keyof typeof GRANS]
const TOPS = ['E1', 'E2', 'E3', 'E4', 'E5', 'E9']

function treeName(code: string): string {
  return expNode(EXP_TREE, code) ? expPathText(EXP_TREE, code) : code
}
function topOf(code: string): string {
  return code.split('-')[0] ?? ''
}
function leafShort(code: string): string {
  return expName(EXP_TREE, code)
}

/** 台账月份(YYYY-MM) → 期间标签: 2026.8 / 2026Q3 / 2026 */
export function monthPeriod(month: string, gran: Gran): string {
  const y = month.slice(0, 4)
  const m = Number(month.slice(5, 7))
  if (gran === GRANS.month) return `${y}.${m}`
  if (gran === GRANS.quarter) return `${y}Q${Math.ceil(m / 3)}`
  return y
}

/** 有台账数据的期间, 倒序（最新在前） */
export function costPeriods(gran: Gran): string[] {
  const months = [...new Set(costLedger().map((e) => e.month))].sort()
  const seen = new Set<string>()
  const out: string[] = []
  for (const m of months) {
    const p = monthPeriod(m, gran)
    if (!seen.has(p)) { seen.add(p); out.push(p) }
  }
  return out.reverse()
}

export function prevPeriod(gran: Gran, period: string): string | null {
  const list = costPeriods(gran)
  const i = list.indexOf(period)
  const next = i >= 0 ? list[i + 1] : undefined
  return next ?? null
}

function inPeriod(e: CostEntry, gran: Gran, period: string): boolean {
  return monthPeriod(e.month, gran) === period
}

export function costTotal(gran: Gran, period: string): number {
  return costLedger().filter((e) => inPeriod(e, gran, period)).reduce((s, e) => s + e.amount, 0)
}

export interface CostTopRow { code: string, name: string, detail: string, amount: number, pct: number }

/** 第一层 roll-up：树顺序、金额为 0 的节点不出现 */
export function costTopRows(gran: Gran, period: string): CostTopRow[] {
  const es = costLedger().filter((e) => inPeriod(e, gran, period))
  const total = es.reduce((s, e) => s + e.amount, 0)
  const rows: CostTopRow[] = []
  for (const top of TOPS) {
    const mine = es.filter((e) => topOf(e.code) === top)
    const amount = mine.reduce((s, e) => s + e.amount, 0)
    if (amount === 0) continue
    const codes = [...new Set(mine.map((e) => e.code))].sort((a, b) => EXP_TREE.findIndex((n) => n.id === a) - EXP_TREE.findIndex((n) => n.id === b))
    const parts = codes.map((c) => (c === top ? '直接挂账' : leafShort(c)))
    rows.push({ code: top, name: treeName(top), detail: [...new Set(parts)].join('、'), amount, pct: Math.round((amount / total) * 100) })
  }
  return rows
}

export interface CostLeafRow { path: string, amount: number }

/** 细目节点明细：所有金额>0 的节点路径, 按金额降序 */
export function costLeafRows(gran: Gran, period: string): CostLeafRow[] {
  const es = costLedger().filter((e) => inPeriod(e, gran, period))
  const map = new Map<string, number>()
  for (const e of es) map.set(e.code, (map.get(e.code) ?? 0) + e.amount)
  return [...map.entries()]
    .map(([code, amount]): CostLeafRow => ({ path: treeName(code), amount }))
    .sort((a, b) => b.amount - a.amount)
}

interface CostDonutSeg extends CostTopRow { len: number, offset: number, color: string }

/** 成本结构 donut 的 5 色循环 —— 成本页与财务看板共用一份，两处画出来必须同色同序 */
const DONUT_COLORS = ['#0B6FA8', '#0F7B55', '#4C6EDB', '#B26A00', '#C2661C']

/** 与视图里 svg circle r=52 对应 */
export const DONUT_CIRC = 2 * Math.PI * 52

/** 把 roll-up 行切成 svg stroke-dasharray 圆环段（从 12 点顺时针按占比首尾相接） */
export function donutSegs(rows: CostTopRow[], total: number): CostDonutSeg[] {
  const t = total || 1
  let before = 0
  return rows.map((r, i) => {
    const frac = r.amount / t
    const seg = { ...r, len: frac * DONUT_CIRC, offset: -before * DONUT_CIRC, color: DONUT_COLORS[i % DONUT_COLORS.length] ?? '' }
    before += frac
    return seg
  })
}

export interface TrendRow { label: string, value: number }

/** 成本趋势：月=当年 1 月至所选期；季=当年 Q1 至所选；年=全部有数据年份 */
export function costTrend(gran: Gran, period: string): TrendRow[] {
  const ledger = costLedger()
  const rows: TrendRow[] = []
  const sum = (pred: (m: string) => boolean): number => ledger.filter((e) => pred(e.month)).reduce((s, e) => s + e.amount, 0)
  if (gran === GRANS.month) {
    const y = period.split('.')[0] ?? ''
    const mm = Number(period.split('.')[1])
    for (let i = 1; i <= mm; i++) rows.push({ label: `${y}.${i}`, value: sum((m) => m === `${y}-${String(i).padStart(2, '0')}`) })
  } else if (gran === GRANS.quarter) {
    const y = period.slice(0, 4)
    const q = Number(period.slice(5))
    for (let i = 1; i <= q; i++) rows.push({ label: `${y}Q${i}`, value: sum((m) => monthPeriod(m, GRANS.quarter) === `${y}Q${i}`) })
  } else {
    const years = [...new Set(ledger.map((e) => e.month.slice(0, 4)))].sort()
    for (const y of years) {
      if (Number(y) > Number(period)) break
      rows.push({ label: y, value: sum((m) => m.slice(0, 4) === y) })
    }
  }
  return rows
}

export function momPct(cur: number, prev: number): string {
  if (prev === 0) return '—'
  return `${Math.round(((cur - prev) / prev) * 100)}%`
}

/** 万元格式化: 382万 / 82.2 万 两处小数位形态照抄原站 */
export function wan(n: number, spaced = true): string {
  const d = parseDec(n)
  const shifted = d ? decShift(d, -4) : null
  const s = !shifted ? '0' : shifted.scale <= 0 ? decText(shifted) : decFixed(shifted, 1)
  return `${s}${spaced ? ' 万' : '万'}`
}

/** 成本管理导出 CSV: 汇总表 + 空行 + 细目明细段（照抄原站段式） */
export function costCsv(gran: Gran, period: string): string {
  const lines = [csvRow(['第一层节点', '下挂细目', '金额', '占比'])]
  const rows = costTopRows(gran, period)
  const total = costTotal(gran, period)
  for (const r of rows) lines.push(csvRow([r.name, r.detail, moneyFixed(r.amount), `${r.pct}%`]))
  lines.push(csvRow(['合计', '', moneyFixed(total), '100%']))
  lines.push('', csvRow(['细目节点明细']))
  for (const l of costLeafRows(gran, period)) lines.push(csvRow([l.path, '', moneyFixed(l.amount), '']))
  return lines.join('\n')
}

// ════════════════════════════════════════════════════════════════════════════
// 后端双轨接线 (D-fin, 读侧集中换水) —— 契约 docs/api-contracts/fin.md §1/§3
// 三条硬约束: ① 读路径零 await (成本页/财务看板//bank 页仍直接遍历数组, 派生全前端现算);
// ② 开关关闭时行为与纯 mock 完全一致, 换水失败/未完成时 costLedger() 出完整 mock 台账;
// ③ 零共享文件: 预取在模块 import 时自发, 不改 main.ts / 路由守卫 / vite.config / portal。
// costledger → banks 单向依赖 (banks 不反向 import 本文件), 五键换水集中在此处; 写动作在 banks.ts。
// ════════════════════════════════════════════════════════════════════════════

/** 域开关: 统一走 domainOn (缺省实 API / 'mock' 全 mock / 清单只开清单内域) */
export const FIN_API_ON = domainOn('fin')

/** 换水成功标记: 成功前 costLedger() 仍走 mock 派生段+种子, 不出现「缺工资类目」的中间态 */
let finHydrated = false

// envelope 形状收 @/data/helpers 单源 (OPT-19); 「每域自己判 code」的调用形状不变

/**
 * B7b 纯端点换水: fin 域九键全部走读端点 GET /api/<键> (rows=null 保持现值, [] 合法真空态照常
 * 清空), bootstrap 轨退出 (聚合侧留至 B9 删)。costs 落 SUPP_COST_ENTRIES (API 轨承载全量台账) +
 * 支出分类三键转交 exptree.ts + coAccounts 转交 coaccts.ts。fin 域仍只发这一次读 (九 GET),
 * /exptree 页等的是同一个 promise。触发一次换水 (已开启域开关才有意义); 模块 import 时自动跑一次;
 * 视图 onMounted 再兜一次。
 */
export const { boot: ensureFinBoot, reset: resetFinBoot } = makeBoot(FIN_API_ON, async () => {
  const accounts = unwrap(await get<Envelope<{ rows?: BankAccount[] | null }>>('/bankAccounts'), '读取银行账户')
  if (accounts.rows) BANK_ACCOUNTS.splice(0, BANK_ACCOUNTS.length, ...accounts.rows)
  const flows = unwrap(await get<Envelope<{ rows?: BankFlow[] | null }>>('/bankFlows'), '读取银行流水')
  if (flows.rows) BANK_FLOWS.splice(0, BANK_FLOWS.length, ...flows.rows)
  const rules = unwrap(await get<Envelope<{ rows?: Partial<ParseRule>[] | null }>>('/bankRules'), '读取解析规则')
  if (rules.rows) applyBankRuleRows(rules.rows)
  const batches = unwrap(await get<Envelope<{ rows?: Partial<ImportBatch>[] | null }>>('/bankBatches'), '读取导入批次')
  if (batches.rows) applyBankBatchRows(batches.rows)
  const costs = unwrap(await get<Envelope<{ rows?: CostEntry[] | null }>>('/costs'), '读取成本台账')
  if (costs.rows) {
    SUPP_COST_ENTRIES.splice(0, SUPP_COST_ENTRIES.length, ...costs.rows)
    finHydrated = true
  }
  // 三键的形状判别 (rows=null 保持现值, costHook 的 rows 是 {settle,salary,logs} 复合键对象非数组)
  // 收在 exptree.ts 自己的入口里
  const tree = unwrap(await get<Envelope<{ rows?: unknown[] | null }>>('/expTree'), '读取支出分类')
  if (tree.rows) applyExpTree(tree.rows)
  const expmap = unwrap(await get<Envelope<{ rows?: unknown[] | null }>>('/expMap'), '读取备注映射')
  if (expmap.rows) applyExpMap(expmap.rows)
  const hook = unwrap(await get<Envelope<{ rows?: unknown | null }>>('/costHook'), '读取分类挂点')
  if (hook.rows) applyCostHook(hook.rows)
  // L07 公司账户: 整组换水 (V18 co_account 首批消费方, 形状=前端 CoAcct 逐键)
  const coaccts = unwrap(await get<Envelope<{ rows?: Partial<CoAcct>[] | null }>>('/coAccounts'), '读取公司账户')
  if (coaccts.rows) applyCoAcctRows(coaccts.rows)
}, 'fin')

/** 露面真重拉 (进页即拉治理刀 2026-11-11, K1 同 refreshSettles): 作废 boot 备忘再换水, 失败静默走 BOOT_ERRORS */
export async function refreshFin(): Promise<void> {
  resetFinBoot()
  await ensureFinBoot()
}

void ensureFinBoot()
