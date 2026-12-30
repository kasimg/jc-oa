import type { ApplyBatchRow } from '@/biz/settleBatch'
import { SETTLE_FLOW, SETTLE_RETURNED } from '@/biz/settle'
import { APPLY_STATES } from '@/biz/state-texts.gen'

export const SETTLE_SEARCH_PLACEHOLDER = '搜索项目、供应商、发起人、单号等'

/** 状态选项固定序: 链上审批各态 + 已回退 + 草稿 (SETTLE_FLOW 单源派生) */
const SETTLE_RECORD_STATES = [...SETTLE_FLOW, SETTLE_RETURNED].filter((s) => s !== APPLY_STATES.draft)

export function settleSearchQuery(input: string): string {
  return input.trim().toLowerCase()
}

export function matchesSettleSearch(query: string, ...fields: (string | undefined)[]): boolean {
  return fields.some((field) => field?.toLowerCase().includes(query))
}

export function searchSettleRecords(rows: ApplyBatchRow[], input: string, projects: readonly { id: string, name: string }[]): ApplyBatchRow[] {
  const query = settleSearchQuery(input)
  if (!query) return rows
  const projectNames = new Map(projects.map((p) => [p.id, p.name]))
  return rows.filter((batch) => matchesSettleSearch(query, batch.key, batch.pm, ...batch.sups)
    || batch.rows.some((a) => matchesSettleSearch(query, a.id, a.pm, a.sup, a.batch, projectNames.get(a.proj))))
}

/** 结算申请状态多选候选 (计数按当前桶记录数现算) */
export function settleStateFilterOpts(batches: readonly ApplyBatchRow[]): { v: string, t: string }[] {
  const cnt = (s: string): number => batches.filter((b) => b.state === s).length
  return [...SETTLE_RECORD_STATES, APPLY_STATES.draft].map((s) => ({ v: s, t: `${s} · ${cnt(s)}` }))
}

/** 结算申请月份列筛选候选 (去重降序, 与表格「结算周期」/「付款月份」列同源) */
export function settleMonthFilterOpts(batches: readonly ApplyBatchRow[], field: 'months' | 'payMonths'): { v: string, t: string }[] {
  return [...new Set(batches.flatMap((b) => b[field]))].sort((x, y) => y.localeCompare(x)).map((m) => ({ v: m, t: m }))
}

export interface SettleRecordFilterCriteria {
  keyword: string
  states: readonly string[]
  period: string
  payMonth: string
  /** 项目详情入口空状态保持「已申请」口径 (隐草稿/已回退) */
  projectDefault?: boolean
}

/** 结算申请列表组合筛选: 状态多选 (OR) × 关键词 × 结算周期 × 付款月份 (AND) */
export function filterSettleRecords(
  batches: ApplyBatchRow[],
  criteria: SettleRecordFilterCriteria,
  projects: readonly { id: string, name: string }[],
): ApplyBatchRow[] {
  let rows = batches
  if (criteria.states.length) rows = rows.filter((b) => criteria.states.includes(b.state))
  else if (criteria.projectDefault) rows = rows.filter((b) => b.rows.some((a) => a.state !== APPLY_STATES.draft && a.state !== SETTLE_RETURNED))
  rows = searchSettleRecords(rows, criteria.keyword, projects)
  if (criteria.period) rows = rows.filter((b) => b.months.includes(criteria.period))
  if (criteria.payMonth) rows = rows.filter((b) => b.payMonths.includes(criteria.payMonth))
  return rows
}

/** 联动候选（除自身外其余已选条件过滤后的行集）：状态计数/结算周期/付款月份三者实时互相收窄 */
export function settleFilterOptions(
  batches: ApplyBatchRow[],
  criteria: SettleRecordFilterCriteria,
  projects: readonly { id: string, name: string }[],
): {
  states: { v: string, t: string }[]
  periods: { v: string, t: string }[]
  payMonths: { v: string, t: string }[]
} {
  return {
    states: settleStateFilterOpts(
      filterSettleRecords(batches, { ...criteria, states: [], projectDefault: false }, projects),
    ),
    periods: settleMonthFilterOpts(
      filterSettleRecords(batches, { ...criteria, period: '' }, projects),
      'months',
    ),
    payMonths: settleMonthFilterOpts(
      filterSettleRecords(batches, { ...criteria, payMonth: '' }, projects),
      'payMonths',
    ),
  }
}

/** 上游筛选项变更后清理已失效的联动月份值（改 period 校 payMonth / 改 payMonth 校 period / 改 state 依次校两者） */
export function pruneSettleMonthFilters(
  batches: ApplyBatchRow[],
  criteria: SettleRecordFilterCriteria,
  projects: readonly { id: string, name: string }[],
  changed: 'state' | 'period' | 'payMonth',
): { period: string, payMonth: string } {
  let { period, payMonth } = criteria
  const hasMonth = (list: ApplyBatchRow[], field: 'months' | 'payMonths', val: string): boolean =>
    list.some((b) => b[field].includes(val))
  if (changed === 'state') {
    if (period && !hasMonth(filterSettleRecords(batches, { ...criteria, period: '', payMonth: '' }, projects), 'months', period)) {
      period = ''
    }
    if (payMonth && !hasMonth(filterSettleRecords(batches, { ...criteria, period, payMonth: '' }, projects), 'payMonths', payMonth)) {
      payMonth = ''
    }
  } else if (changed === 'period') {
    if (payMonth && !hasMonth(filterSettleRecords(batches, { ...criteria, payMonth: '' }, projects), 'payMonths', payMonth)) {
      payMonth = ''
    }
  } else if (period && !hasMonth(filterSettleRecords(batches, { ...criteria, period: '' }, projects), 'months', period)) {
    period = ''
  }
  return { period, payMonth }
}
