// 经营看板展示口径 (operating-accounts ticket 09): 视图/指标/卡片配置、金额展示、隐藏列判定、
// 环比/同比差额与趋势序列纯规则; 全部纯函数吃服务端已裁行, 不另算业务金额.
import { moneyText } from '@/utils/format'
import { decFixed, decNumber } from '@/biz/decimal'
import { moneySub, moneySum, pctFromAmount } from '@/biz/money'
import type {
  OperatingAnalysisMetrics, OperatingAnalysisRow, OperatingProjectRow, OperatingSummary,
} from '@/data/operating'

interface OperatingTab {
  key: string
  label: string
  view: string
  dimension: string
  metric: string
  analysis: boolean
}

export const OPERATING_TABS: OperatingTab[] = [
  { key: 'overview', label: '项目总览', view: 'overview', dimension: '', metric: 'projectBalance', analysis: false },
  { key: 'projectPnl', label: '项目盈亏', view: 'projectPnl', dimension: 'project', metric: 'projectBalance', analysis: true },
  { key: 'customerContribution', label: '客户贡献', view: 'customerContribution', dimension: 'customer', metric: 'projectReceivable', analysis: true },
  { key: 'supplierSpend', label: '供应商支出', view: 'supplierSpend', dimension: 'supplier', metric: 'supplierPaid', analysis: true },
  { key: 'fundingGap', label: '资金缺口', view: 'fundingGap', dimension: 'project', metric: 'projectUnsettled', analysis: true },
  { key: 'abnormal', label: '异常项目', view: 'abnormal', dimension: 'project', metric: 'projectUnsettled', analysis: true },
  { key: 'costComposition', label: '成本构成', view: 'costComposition', dimension: 'supplier', metric: 'supplierPayable', analysis: true },
]

export function tabOf(key: string): OperatingTab {
  return OPERATING_TABS.find((t) => t.key === key) ?? OPERATING_TABS[0]!
}

interface OperatingMetricOption { key: string; label: string }

export const OPERATING_METRICS: OperatingMetricOption[] = [
  { key: 'projectReceivable', label: '项目应收' },
  { key: 'projectBalance', label: '项目结余' },
  { key: 'supplierPayable', label: '供应商应付' },
  { key: 'supplierPaid', label: '供应商实付(项目口径)' },
  { key: 'supplierPaidCash', label: '供应商逐笔实付' },
  { key: 'supplierActualUnpaid', label: '供应商实际未付余额' },
  { key: 'projectUnsettled', label: '项目未付清结算金额' },
  { key: 'customerReceived', label: '客户回款' },
  { key: 'customerUnreceived', label: '客户未回款' },
  { key: 'expenseCashPaid', label: '费用现金支出' },
  { key: 'internalBaseCost', label: '内部基地成本' },
  { key: 'overdueAmount', label: '逾期金额' },
]

export function metricLabel(key: string): string {
  return OPERATING_METRICS.find((m) => m.key === key)?.label ?? key
}

export const OPERATING_PERIOD_OPTIONS = [
  { v: 'month', t: '按月' },
  { v: 'quarter', t: '按季度' },
  { v: 'year', t: '按年度' },
  { v: 'custom', t: '自定义区间' },
  { v: 'project', t: '项目全周期' },
]

export const OPERATING_STATE_OPTIONS = [
  { v: 'running', t: '执行中' },
  { v: 'pending', t: '待核算完成' },
  { v: 'completed', t: '核算完成' },
]

const ABNORMAL_TEXT: Record<string, string> = {
  loss: '亏损', cost_over: '成本超预期', overdue: '回款逾期', settlement_missing: '结算缺失',
}

export function abnormalText(code: string): string {
  return ABNORMAL_TEXT[code] ?? code
}

/** 金额展示: 字段被隐藏/缺失 → —; 保留分精度千分位 */
export function operatingMoney(value: string | null | undefined): string {
  if (value === null || value === undefined || value === '') return '—'
  return moneyText(value)
}

/** 字段是否被服务端整列隐藏 */
export function isHidden(hidden: string[], field: string): boolean {
  return hidden.includes(field)
}

/** 预计结果/已确认收支/实际收付/待收待付 四段卡片配置 (field 与服务端 hiddenColumns 同词面) */
export interface KpiCardDef { key: string; label: string; field: string }

export const KPI_GROUPS: { title: string; cards: KpiCardDef[] }[] = [
  {
    title: '预计结果（项目全期）',
    cards: [
      { key: 'revenueOriginalAmount', label: '收入原预计', field: 'revenueOriginalAmount' },
      { key: 'revenueConfirmedAmount', label: '收入已确认', field: 'revenueConfirmedAmount' },
      { key: 'revenueLatestAmount', label: '收入最新预计', field: 'revenueLatestAmount' },
      { key: 'revenueDeviationAmount', label: '收入偏差', field: 'revenueDeviationAmount' },
      { key: 'expenseLatestAmount', label: '支出最新预计', field: 'expenseLatestAmount' },
      { key: 'expectedBalanceAmount', label: '预计结余', field: 'expectedBalanceAmount' },
    ],
  },
  {
    title: '已确认收支',
    cards: [
      { key: 'projectReceivable', label: '项目应收', field: 'projectReceivable' },
      { key: 'projectPayable', label: '项目应付', field: 'projectPayable' },
      { key: 'dualDiff', label: '双侧结算差额', field: 'dualDiff' },
      { key: 'projectBalance', label: '项目结余', field: 'projectBalance' },
      { key: 'pendingTotal', label: '待结算金额', field: 'pendingTotal' },
      { key: 'otherPayable', label: '其他应付', field: 'otherPayable' },
      { key: 'internalBaseCost', label: '内部基地成本', field: 'internalBaseCost' },
    ],
  },
  {
    title: '实际收付',
    cards: [
      { key: 'customerReceived', label: '客户回款', field: 'customerReceived' },
      { key: 'supplierPaid', label: '供应商实付(项目口径)', field: 'supplierPaid' },
      { key: 'supplierPaidCash', label: '供应商逐笔实付', field: 'supplierPaidCash' },
      { key: 'expenseCashPaid', label: '费用现金支出', field: 'expenseCashPaid' },
      { key: 'reimCashPaid', label: '报销现金支出', field: 'reimCashPaid' },
    ],
  },
  {
    title: '待收待付（期末）',
    cards: [
      { key: 'customerUnreceived', label: '客户未回款', field: 'customerUnreceived' },
      { key: 'projectUnsettled', label: '项目未付清结算金额', field: 'projectUnsettled' },
      { key: 'supplierActualUnpaid', label: '供应商实际未付余额', field: 'supplierActualUnpaid' },
      { key: 'pendingExpenseAmount', label: '待归属费用', field: 'pendingExpenseAmount' },
      { key: 'publicExpenseAmount', label: '公司公共费用', field: 'publicExpenseAmount' },
    ],
  },
]

/** 从汇总行取卡片字段值 (含 forecast/period 嵌套; 缺失/被隐藏返回空串) */
export function summaryFieldValue(summary: OperatingSummary | null, field: string): string {
  if (!summary) return ''
  const f = summary.forecast as unknown as Record<string, unknown>
  const p = summary.period as unknown as Record<string, unknown>
  const s = summary as unknown as Record<string, unknown>
  for (const v of [s[field], f[field], p[field]]) {
    if (typeof v === 'string' && v !== '') return v
  }
  return ''
}

/** 项目行指标取值 (以服务端 period/forecast 为准) */
export function overviewMetricValue(row: OperatingProjectRow, metric: string): string {
  const p = row.period as unknown as Record<string, unknown>
  const f = row.forecast as unknown as Record<string, unknown>
  const r = row as unknown as Record<string, unknown>
  const v = p[metric] ?? f[metric] ?? r[metric]
  return typeof v === 'string' ? v : ''
}

/** 分析行本期指标取值 */
export function analysisMetricValue(row: OperatingAnalysisRow, metric: string): string {
  const v = (row.current as unknown as Record<string, unknown>)[metric]
  return typeof v === 'string' ? v : ''
}

/** 指标是否被服务端隐藏 (字段名与 hiddenColumns 同词面) */
export function metricHidden(hidden: string[], metric: string): boolean {
  return hidden.includes(metric)
}

/** 当前页签默认指标; 若被隐藏则回退到可见指标 */
export function defaultMetricForTab(tabKey: string, hidden: string[]): string {
  const preferred = tabOf(tabKey).metric
  if (!metricHidden(hidden, preferred)) return preferred
  const fallback = OPERATING_METRICS.find((m) => !metricHidden(hidden, m.key))
  return fallback?.key ?? preferred
}

/** 数值化字符串金额; 空/非法 → null */
export function amountNumber(value: string | null | undefined): number | null {
  if (value === null || value === undefined || value === '') return null
  const n = Number(value)
  return Number.isFinite(n) ? n : null
}

interface OperatingDelta { diff: string; rate: string }

/** 对比差额与增幅 (展示用, 非入账计算); 任一侧缺失出 — */
export function operatingDelta(current: string | null | undefined,
  compare: string | null | undefined): OperatingDelta {
  const c = amountNumber(current)
  const p = amountNumber(compare)
  if (c === null || p === null) return { diff: '—', rate: '—' }
  const cur = current ?? ''
  const prev = compare ?? ''
  const diffText = moneySub(cur, prev)
  const absPrev = prev.trim().startsWith('-') ? prev.trim().slice(1) : prev.trim()
  const rateText = p === 0 ? '' : pctFromAmount(diffText, absPrev)
  const rate = rateText === '' ? '—' : `${decFixed(rateText, 2)}%`
  return { diff: moneyText(diffText), rate }
}

export interface TrendPoint { month: string; value: number; raw: string }

/** 趋势序列: 按月份汇总当前选中指标 (服务端 trend 行逐项目/月), 月份升序 */
export function trendSeries(rows: OperatingAnalysisRow[], metric: string): TrendPoint[] {
  const byMonth = new Map<string, string[]>()
  for (const row of rows) {
    if (!row.month) continue
    const value = analysisMetricValue(row, metric)
    if (amountNumber(value) === null) continue
    const values = byMonth.get(row.month) ?? []
    values.push(value)
    byMonth.set(row.month, values)
  }
  return [...byMonth.entries()].sort(([a], [b]) => a.localeCompare(b))
    .map(([month, values]) => {
      const total = moneySum(values)
      return { month, value: decNumber(total), raw: decFixed(total, 2) }
    })
}

/** 排名序列: 当前页签行按指标降序取前 N (已隐藏/缺失值排后) */
export function rankingRows(rows: OperatingAnalysisRow[], metric: string, limit = 10): OperatingAnalysisRow[] {
  return [...rows].sort((a, b) => {
    const va = amountNumber(analysisMetricValue(a, metric))
    const vb = amountNumber(analysisMetricValue(b, metric))
    if (va === null && vb === null) return a.rank - b.rank
    if (va === null) return 1
    if (vb === null) return -1
    return vb - va
  }).slice(0, limit)
}

/** 对比期指标段 (环比上期 / 同比去年同期) */
export function compareMetrics(row: OperatingAnalysisRow, mode: 'prev' | 'yoy'): OperatingAnalysisMetrics | null {
  return mode === 'prev' ? row.previousPeriod : row.yearAgo
}

/** 排序用数字键 (缺失/隐藏排最后) */
export function sortNumber(value: string): number | null {
  return amountNumber(value)
}

export const OPERATING_COMPARE_OPTIONS = [
  { v: '', t: '不对比' },
  { v: 'prev', t: '环比上期' },
  { v: 'yoy', t: '同比去年同期' },
]
