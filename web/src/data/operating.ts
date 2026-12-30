// 经营看板数据层 (operating-accounts ticket 09):
// GET /api/operatingSummary (四段汇总)、/api/operatingOverview (项目总览行)、/api/operatingAnalysis
// (多维视图/趋势/排名, 同筛选参数); 个人常用视图 GET /api/operatingSavedViews + POST /api/operatingView/*;
// 导出 POST /api/operating/export; 下钻复用 reconcile/expenses/reimbursements 读面 + 本层 payable 读口.
// 服务端完成范围裁行与字段脱敏, hiddenColumns 驱动列隐藏与金额展示; 所有区域共用同一筛选串.
import { reactive, shallowRef } from 'vue'
import { fetchBlob, get, post } from '@/api/http'
import {
  BOOT_ERRORS, assertApiOn, bootErrorText, logHydrate, objOf, str, stringsOf, trimText,
  unwrap, unwrapVoid, type Envelope,
} from '@/data/helpers'
import { domainOn } from '@/utils/apiDomains'
import { downloadBlob } from '@/utils/csv'
import { monthText, todayText } from '@/utils/format'
import { reqSeq } from '@/utils/reqSeq'

export const OPERATING_API_ON: boolean = domainOn('operating')

type OperatingPeriodType = 'month' | 'quarter' | 'year' | 'custom' | 'project'

export interface OperatingFilters {
  periodType: OperatingPeriodType
  month: string
  from: string
  to: string
  project: string
  customer: string
  supplier: string
  industry: string
  owner: string
  accountingState: string
  asOf: string
}

export const EMPTY_OPERATING_FILTERS: OperatingFilters = {
  periodType: 'month', month: '', from: '', to: '', project: '', customer: '', supplier: '',
  industry: '', owner: '', accountingState: '', asOf: '',
}

export function defaultOperatingFilters(): OperatingFilters {
  return { ...EMPTY_OPERATING_FILTERS, month: monthText() }
}

const FILTER_KEYS = [
  'periodType', 'month', 'from', 'to', 'project', 'customer', 'supplier', 'industry', 'owner',
  'accountingState', 'asOf',
] as const

/** 规范化筛选 (未知 periodType 回落 month; 空月补当月; 去首尾空白) */
export function normalizeOperatingFilters(raw: Partial<Record<keyof OperatingFilters, unknown>>): OperatingFilters {
  const periodType = trimText(raw.periodType) as OperatingPeriodType
  const out: OperatingFilters = {
    periodType: (['month', 'quarter', 'year', 'custom', 'project'] as const).includes(periodType)
      ? periodType : 'month',
    month: trimText(raw.month), from: trimText(raw.from), to: trimText(raw.to),
    project: trimText(raw.project), customer: trimText(raw.customer),
    supplier: trimText(raw.supplier), industry: trimText(raw.industry),
    owner: trimText(raw.owner), accountingState: trimText(raw.accountingState),
    asOf: trimText(raw.asOf),
  }
  if (out.periodType === 'custom') {
    if (!out.from) out.from = out.month
    if (!out.to) out.to = out.from
  } else if (out.periodType !== 'project' && !out.month) {
    out.month = monthText()
  }
  return out
}

function valueOf(raw: Record<string, unknown>, key: string): string {
  const v = raw[key]
  return trimText(Array.isArray(v) ? v[0] : v)
}

/** 路由 query / 保存视图 filters → 规范筛选 */
export function operatingFiltersFromQuery(query: Record<string, unknown>): OperatingFilters {
  const raw: Partial<Record<keyof OperatingFilters, unknown>> = {}
  for (const key of FILTER_KEYS) raw[key] = valueOf(query, key)
  return normalizeOperatingFilters(raw)
}

function filterPairs(filters: Partial<OperatingFilters>): [string, string][] {
  const f = normalizeOperatingFilters(filters)
  const pairs: [string, string][] = [['periodType', f.periodType]]
  if (f.periodType === 'custom') {
    if (f.from) pairs.push(['from', f.from])
    if (f.to) pairs.push(['to', f.to])
  } else if (f.periodType !== 'project' && f.month) {
    pairs.push(['month', f.month])
  }
  for (const key of ['project', 'customer', 'supplier', 'industry', 'owner', 'accountingState', 'asOf'] as const) {
    if (f[key]) pairs.push([key, f[key]])
  }
  return pairs
}

/** 筛选对象 → 路由/保存视图 query 对象 (键序稳定) */
export function operatingFiltersToQuery(filters: Partial<OperatingFilters> = {}): Record<string, string> {
  const out: Record<string, string> = {}
  for (const [k, v] of filterPairs(filters)) out[k] = v
  return out
}

/** 经营看板统一查询串 (汇总/总览/分析共用同一筛选, 保证各区域口径一致) */
export function operatingQueryString(filters: Partial<OperatingFilters> = {}): string {
  const qs = new URLSearchParams()
  for (const [k, v] of filterPairs(filters)) qs.set(k, v)
  const text = qs.toString()
  return text ? `?${text}` : ''
}

/** 导出请求体 (与页面筛选/视图/分组/排序/表头筛选同源) */
export function operatingExportBody(
  filters: Partial<OperatingFilters>,
  view: string,
  dimension: string,
  sort: string,
  tableFilter?: { colFilters?: string; sortKey?: string; sortDir?: string },
): Record<string, string> {
  const body: Record<string, string> = {}
  for (const [k, v] of filterPairs(filters)) body[k] = v
  if (view) body.view = view
  if (dimension) body.dimension = dimension
  if (sort) body.sort = sort
  if (tableFilter?.colFilters) body.colFilters = tableFilter.colFilters
  if (tableFilter?.sortKey) body.sortKey = tableFilter.sortKey
  if (tableFilter?.sortDir) body.sortDir = tableFilter.sortDir
  return body
}

interface OperatingForecast {
  scope: string
  label: string
  revenueOriginalKnown: boolean
  revenueOriginalAmount: string
  revenueConfirmedKnown: boolean
  revenueConfirmedAmount: string
  revenueRemainingKnown: boolean
  revenueRemainingAmount: string
  revenueLatestKnown: boolean
  revenueLatestAmount: string
  revenueDeviationKnown: boolean
  revenueDeviationAmount: string
  expenseOriginalKnown: boolean
  expenseOriginalAmount: string
  expenseConfirmedAmount: string
  supplierCostAmount: string
  otherExpenseAmount: string
  internalBaseCostAmount: string
  expenseRemainingKnown: boolean
  expenseRemainingAmount: string
  expenseLatestKnown: boolean
  expenseLatestAmount: string
  expenseDeviationKnown: boolean
  expenseDeviationAmount: string
  expectedBalanceKnown: boolean
  expectedBalanceAmount: string
  accountingState: string
  accountingStateText: string
  workEnded: boolean
  customerSettled: boolean
  settlementMissing: boolean
  missingSettlementMonths: string[]
  resultState: string
  resultStateText: string
}

interface OperatingMetrics {
  customerSettled: boolean
  settlementMissing: boolean
  projectReceivable: string
  ourInvoiced: string
  customerReceived: string
  supplierPayable: string
  pendingTotal: string
  supplierPaid: string
  otherPayable: string
  projectPayable: string
  internalBaseCost: string
  dualDiff: string
  projectBalance: string
  expenseCashPaid: string
  reimCashPaid: string
  customerUnreceived: string
  projectUnsettled: string
  supplierPaidCash: string
  supplierActualUnpaid: string
  overdueAmount: string
  expenseAmount: string
  revenueLatestAmount: string
  revenueDeviationAmount: string
  expenseLatestAmount: string
  expenseDeviationAmount: string
  expectedBalanceAmount: string
}

function forecastOf(raw: unknown): OperatingForecast {
  const r = objOf(raw) ?? {}
  return {
    scope: str(r.scope), label: str(r.label),
    revenueOriginalKnown: Boolean(r.revenueOriginalKnown),
    revenueOriginalAmount: str(r.revenueOriginalAmount),
    revenueConfirmedKnown: Boolean(r.revenueConfirmedKnown),
    revenueConfirmedAmount: str(r.revenueConfirmedAmount),
    revenueRemainingKnown: Boolean(r.revenueRemainingKnown),
    revenueRemainingAmount: str(r.revenueRemainingAmount),
    revenueLatestKnown: Boolean(r.revenueLatestKnown),
    revenueLatestAmount: str(r.revenueLatestAmount),
    revenueDeviationKnown: Boolean(r.revenueDeviationKnown),
    revenueDeviationAmount: str(r.revenueDeviationAmount),
    expenseOriginalKnown: Boolean(r.expenseOriginalKnown),
    expenseOriginalAmount: str(r.expenseOriginalAmount),
    expenseConfirmedAmount: str(r.expenseConfirmedAmount),
    supplierCostAmount: str(r.supplierCostAmount),
    otherExpenseAmount: str(r.otherExpenseAmount),
    internalBaseCostAmount: str(r.internalBaseCostAmount),
    expenseRemainingKnown: Boolean(r.expenseRemainingKnown),
    expenseRemainingAmount: str(r.expenseRemainingAmount),
    expenseLatestKnown: Boolean(r.expenseLatestKnown),
    expenseLatestAmount: str(r.expenseLatestAmount),
    expenseDeviationKnown: Boolean(r.expenseDeviationKnown),
    expenseDeviationAmount: str(r.expenseDeviationAmount),
    expectedBalanceKnown: Boolean(r.expectedBalanceKnown),
    expectedBalanceAmount: str(r.expectedBalanceAmount),
    accountingState: str(r.accountingState),
    accountingStateText: str(r.accountingStateText),
    workEnded: Boolean(r.workEnded),
    customerSettled: Boolean(r.customerSettled),
    settlementMissing: Boolean(r.settlementMissing),
    missingSettlementMonths: stringsOf(r.missingSettlementMonths),
    resultState: str(r.resultState), resultStateText: str(r.resultStateText),
  }
}

function metricsOf(raw: unknown): OperatingMetrics {
  const r = objOf(raw) ?? {}
  return {
    customerSettled: Boolean(r.customerSettled),
    settlementMissing: Boolean(r.settlementMissing),
    projectReceivable: str(r.projectReceivable), ourInvoiced: str(r.ourInvoiced),
    customerReceived: str(r.customerReceived), supplierPayable: str(r.supplierPayable),
    pendingTotal: str(r.pendingTotal), supplierPaid: str(r.supplierPaid),
    otherPayable: str(r.otherPayable), projectPayable: str(r.projectPayable),
    internalBaseCost: str(r.internalBaseCost),
    dualDiff: str(r.dualDiff), projectBalance: str(r.projectBalance),
    expenseCashPaid: str(r.expenseCashPaid), reimCashPaid: str(r.reimCashPaid),
    customerUnreceived: str(r.customerUnreceived), projectUnsettled: str(r.projectUnsettled),
    supplierPaidCash: str(r.supplierPaidCash), supplierActualUnpaid: str(r.supplierActualUnpaid),
    overdueAmount: str(r.overdueAmount), expenseAmount: str(r.expenseAmount),
    revenueLatestAmount: str(r.revenueLatestAmount),
    revenueDeviationAmount: str(r.revenueDeviationAmount),
    expenseLatestAmount: str(r.expenseLatestAmount),
    expenseDeviationAmount: str(r.expenseDeviationAmount),
    expectedBalanceAmount: str(r.expectedBalanceAmount),
  }
}

export interface OperatingSummary {
  periodType: string
  from: string
  to: string
  months: string[]
  fullPeriod: boolean
  asOf: string
  projectCount: number
  forecastScope: string
  forecastLabel: string
  forecast: OperatingForecast
  period: OperatingMetrics
  supplierPaidCash: string
  supplierActualUnpaid: string
  supplierBillUnpaidBalance: string
  supplierUnbilledSettled: string
  supplierFormedUnpaid: string
  supplierPartialRemaining: string
  pendingExpenseAmount: string
  pendingExpenseCount: number
  pendingExpenseCashPaid: string
  publicExpenseAmount: string
  publicExpenseCount: number
  publicExpenseCashPaid: string
  abnormalLossCount: number
  abnormalCostOverCount: number
  abnormalOverdueCount: number
  abnormalSettlementMissingCount: number
  pendingCollectionCount: number
  overdueAmount: string
}

export function operatingSummaryOf(raw: unknown): OperatingSummary {
  const r = objOf(raw) ?? {}
  return {
    periodType: str(r.periodType), from: str(r.from), to: str(r.to), months: stringsOf(r.months),
    fullPeriod: Boolean(r.fullPeriod), asOf: str(r.asOf),
    projectCount: Number(r.projectCount) || 0,
    forecastScope: str(r.forecastScope), forecastLabel: str(r.forecastLabel),
    forecast: forecastOf(r.forecast), period: metricsOf(r.period),
    supplierPaidCash: str(r.supplierPaidCash), supplierActualUnpaid: str(r.supplierActualUnpaid),
    supplierBillUnpaidBalance: str(r.supplierBillUnpaidBalance),
    supplierUnbilledSettled: str(r.supplierUnbilledSettled),
    supplierFormedUnpaid: str(r.supplierFormedUnpaid),
    supplierPartialRemaining: str(r.supplierPartialRemaining),
    pendingExpenseAmount: str(r.pendingExpenseAmount),
    pendingExpenseCount: Number(r.pendingExpenseCount) || 0,
    pendingExpenseCashPaid: str(r.pendingExpenseCashPaid),
    publicExpenseAmount: str(r.publicExpenseAmount),
    publicExpenseCount: Number(r.publicExpenseCount) || 0,
    publicExpenseCashPaid: str(r.publicExpenseCashPaid),
    abnormalLossCount: Number(r.abnormalLossCount) || 0,
    abnormalCostOverCount: Number(r.abnormalCostOverCount) || 0,
    abnormalOverdueCount: Number(r.abnormalOverdueCount) || 0,
    abnormalSettlementMissingCount: Number(r.abnormalSettlementMissingCount) || 0,
    pendingCollectionCount: Number(r.pendingCollectionCount) || 0,
    overdueAmount: str(r.overdueAmount),
  }
}

export interface OperatingProjectRow {
  proj: string
  projectName: string
  customer: string
  customerName: string
  customerShort: string
  industry: string
  tags: string[]
  owner: string
  owners: string[]
  pm: string
  metadataSource: string
  needsVerify: boolean
  pendingVerify: string[]
  businessMonths: string[]
  forecastScope: string
  forecastLabel: string
  forecast: OperatingForecast
  period: OperatingMetrics
  overdueCount: number
  overdueDays: number
  pendingCollectionCount: number
  overdueAmount: string
  abnormalCategories: string[]
}

export function operatingProjectRowOf(raw: unknown): OperatingProjectRow {
  const r = objOf(raw) ?? {}
  return {
    proj: str(r.proj), projectName: str(r.projectName), customer: str(r.customer),
    customerName: str(r.customerName), customerShort: str(r.customerShort),
    industry: str(r.industry), tags: stringsOf(r.tags), owner: str(r.owner),
    owners: stringsOf(r.owners), pm: str(r.pm), metadataSource: str(r.metadataSource),
    needsVerify: Boolean(r.needsVerify), pendingVerify: stringsOf(r.pendingVerify),
    businessMonths: stringsOf(r.businessMonths), forecastScope: str(r.forecastScope),
    forecastLabel: str(r.forecastLabel), forecast: forecastOf(r.forecast),
    period: metricsOf(r.period), overdueCount: Number(r.overdueCount) || 0,
    overdueDays: Number(r.overdueDays) || 0,
    pendingCollectionCount: Number(r.pendingCollectionCount) || 0,
    overdueAmount: str(r.overdueAmount), abnormalCategories: stringsOf(r.abnormalCategories),
  }
}

export interface OperatingAnalysisMetrics extends OperatingMetrics {
  loss: boolean
  costOverForecast: boolean
  overdueCollection: boolean
  overdueCount: number
  overdueDays: number
  pendingCollectionCount: number
}

function analysisMetricsOf(raw: unknown): OperatingAnalysisMetrics {
  const r = objOf(raw) ?? {}
  return {
    ...metricsOf(r),
    loss: Boolean(r.loss), costOverForecast: Boolean(r.costOverForecast),
    overdueCollection: Boolean(r.overdueCollection),
    overdueCount: Number(r.overdueCount) || 0, overdueDays: Number(r.overdueDays) || 0,
    pendingCollectionCount: Number(r.pendingCollectionCount) || 0,
  }
}

export interface OperatingAnalysisRow {
  view: string
  dimension: string
  dimKey: string
  dimLabel: string
  rank: number
  proj: string
  projectName: string
  customer: string
  customerName: string
  customerShort: string
  industry: string
  owner: string
  owners: string[]
  pendingVerify: string[]
  needsVerify: boolean
  metadataSource: string
  month: string
  periodType: string
  from: string
  to: string
  fullPeriod: boolean
  forecastScope: string
  abnormalCategory: string
  abnormalCategoryText: string
  current: OperatingAnalysisMetrics
  previousPeriod: OperatingAnalysisMetrics | null
  yearAgo: OperatingAnalysisMetrics | null
}

export function operatingAnalysisRowOf(raw: unknown): OperatingAnalysisRow {
  const r = objOf(raw) ?? {}
  return {
    view: str(r.view), dimension: str(r.dimension), dimKey: str(r.dimKey),
    dimLabel: str(r.dimLabel), rank: Number(r.rank) || 0, proj: str(r.proj),
    projectName: str(r.projectName), customer: str(r.customer),
    customerName: str(r.customerName), customerShort: str(r.customerShort),
    industry: str(r.industry), owner: str(r.owner), owners: stringsOf(r.owners),
    pendingVerify: stringsOf(r.pendingVerify), needsVerify: Boolean(r.needsVerify),
    metadataSource: str(r.metadataSource), month: str(r.month),
    periodType: str(r.periodType), from: str(r.from), to: str(r.to),
    fullPeriod: Boolean(r.fullPeriod), forecastScope: str(r.forecastScope),
    abnormalCategory: str(r.abnormalCategory),
    abnormalCategoryText: str(r.abnormalCategoryText),
    current: analysisMetricsOf(r.current),
    previousPeriod: objOf(r.previousPeriod) ? analysisMetricsOf(r.previousPeriod) : null,
    yearAgo: objOf(r.yearAgo) ? analysisMetricsOf(r.yearAgo) : null,
  }
}

interface OperatingPayableRow {
  month: string
  proj: string
  projectName: string
  sup: string
  supplierName: string
  settledPayable: string
  pendingTotal: string
  supplierPaid: string
  projectUnsettled: string
}

interface OperatingSavedView {
  id: string
  name: string
  filters: OperatingFilters
  updatedAt: string
}

export const OPERATING_SUMMARY = shallowRef<OperatingSummary | null>(null)
export const OPERATING_ROWS = reactive<OperatingProjectRow[]>([])
export const OPERATING_ANALYSIS_ROWS = reactive<OperatingAnalysisRow[]>([])
export const OPERATING_TREND_ROWS = reactive<OperatingAnalysisRow[]>([])
export const OPERATING_PAYABLE_ROWS = reactive<OperatingPayableRow[]>([])
export const OPERATING_VIEWS = reactive<OperatingSavedView[]>([])
export const OPERATING_HIDDEN = reactive<{ overview: string[]; analysis: string[] }>({
  overview: [], analysis: [],
})

const summarySeq = reqSeq()
const overviewSeq = reqSeq()
const analysisSeq = reqSeq()
const trendSeq = reqSeq()
const viewsSeq = reqSeq()
const payableSeq = reqSeq()

interface Shell {
  rows?: unknown
  hiddenColumns?: Record<string, string[]> | null
}

function hiddenOf(raw: unknown, key: string): string[] {
  const map = objOf(raw)
  if (!map) return []
  const list = map[key]
  return Array.isArray(list) ? list.map((x) => str(x)).filter(Boolean) : []
}

export async function loadOperatingSummary(filters: Partial<OperatingFilters> = {}): Promise<void> {
  if (!OPERATING_API_ON) return
  const seq = summarySeq.next()
  try {
    const shell = unwrap(await get<Envelope<Shell>>(
      `/operatingSummary${operatingQueryString(filters)}`), '读取经营汇总')
    if (!summarySeq.isLatest(seq)) return
    delete BOOT_ERRORS.operatingSummary
    OPERATING_HIDDEN.overview = hiddenOf(shell.hiddenColumns, 'operatingOverview')
    const raw = objOf(shell.rows)
    if (raw) OPERATING_SUMMARY.value = operatingSummaryOf(raw)
  } catch (e) {
    if (!summarySeq.isLatest(seq)) return
    BOOT_ERRORS.operatingSummary = bootErrorText(e)
    logHydrate('operatingSummary', e)
  }
}

export async function loadOperatingOverview(filters: Partial<OperatingFilters> = {}): Promise<void> {
  if (!OPERATING_API_ON) return
  const seq = overviewSeq.next()
  try {
    const shell = unwrap(await get<Envelope<Shell>>(
      `/operatingOverview${operatingQueryString(filters)}`), '读取经营总览')
    if (!overviewSeq.isLatest(seq)) return
    delete BOOT_ERRORS.operatingOverview
    OPERATING_HIDDEN.overview = hiddenOf(shell.hiddenColumns, 'operatingOverview')
    if (!Array.isArray(shell.rows)) return
    OPERATING_ROWS.splice(0, OPERATING_ROWS.length,
      ...shell.rows.map((r) => operatingProjectRowOf(r)))
  } catch (e) {
    if (!overviewSeq.isLatest(seq)) return
    BOOT_ERRORS.operatingOverview = bootErrorText(e)
    logHydrate('operatingOverview', e)
  }
}

function analysisQuery(filters: Partial<OperatingFilters>, view: string, dimension: string,
  sort: string): string {
  const qs = new URLSearchParams(operatingQueryString(filters).slice(1))
  if (view) qs.set('view', view)
  if (dimension) qs.set('dimension', dimension)
  if (sort) qs.set('sort', sort)
  const text = qs.toString()
  return text ? `?${text}` : ''
}

export async function loadOperatingAnalysis(filters: Partial<OperatingFilters> = {},
  view = '', dimension = '', sort = ''): Promise<void> {
  if (!OPERATING_API_ON) return
  const seq = analysisSeq.next()
  try {
    const shell = unwrap(await get<Envelope<Shell>>(
      `/operatingAnalysis${analysisQuery(filters, view, dimension, sort)}`), '读取经营分析')
    if (!analysisSeq.isLatest(seq)) return
    delete BOOT_ERRORS.operatingAnalysis
    OPERATING_HIDDEN.analysis = hiddenOf(shell.hiddenColumns, 'operatingAnalysis')
    if (!Array.isArray(shell.rows)) return
    OPERATING_ANALYSIS_ROWS.splice(0, OPERATING_ANALYSIS_ROWS.length,
      ...shell.rows.map((r) => operatingAnalysisRowOf(r)))
  } catch (e) {
    if (!analysisSeq.isLatest(seq)) return
    BOOT_ERRORS.operatingAnalysis = bootErrorText(e)
    logHydrate('operatingAnalysis', e)
  }
}

export async function loadOperatingTrend(filters: Partial<OperatingFilters> = {},
  dimension = 'project', sort = 'projectReceivable'): Promise<void> {
  if (!OPERATING_API_ON) return
  const seq = trendSeq.next()
  try {
    const shell = unwrap(await get<Envelope<Shell>>(
      `/operatingAnalysis${analysisQuery(filters, 'trend', dimension, sort)}`), '读取经营趋势')
    if (!trendSeq.isLatest(seq)) return
    delete BOOT_ERRORS.operatingTrend
    if (!Array.isArray(shell.rows)) return
    OPERATING_TREND_ROWS.splice(0, OPERATING_TREND_ROWS.length,
      ...shell.rows.map((r) => operatingAnalysisRowOf(r)))
  } catch (e) {
    if (!trendSeq.isLatest(seq)) return
    BOOT_ERRORS.operatingTrend = bootErrorText(e)
    logHydrate('operatingTrend', e)
  }
}

/** 下钻供应商应付/实付明细 (同期间同筛选; 服务端项目范围裁行) */
export async function loadOperatingDrillPayables(filters: Partial<OperatingFilters>,
  period: { from: string; to: string }, projectOverride = ''): Promise<void> {
  if (!OPERATING_API_ON) return
  const seq = payableSeq.next()
  const qs = new URLSearchParams()
  if (period.from && period.to) {
    qs.set('from', period.from)
    qs.set('to', period.to)
  } else if (filters.month) {
    qs.set('from', filters.month)
    qs.set('to', filters.month)
  }
  const project = projectOverride || trimText(filters.project)
  if (project) qs.set('project', project)
  if (trimText(filters.supplier)) qs.set('supplier', trimText(filters.supplier))
  try {
    const shell = unwrap(await get<Envelope<Shell>>(
      `/settlePayableRows?${qs.toString()}`), '读取供应商应付明细')
    if (!payableSeq.isLatest(seq)) return
    delete BOOT_ERRORS.operatingPayables
    if (!Array.isArray(shell.rows)) {
      OPERATING_PAYABLE_ROWS.splice(0, OPERATING_PAYABLE_ROWS.length)
      return
    }
    OPERATING_PAYABLE_ROWS.splice(0, OPERATING_PAYABLE_ROWS.length,
      ...shell.rows.map((raw) => {
        const r = objOf(raw) ?? {}
        return {
          month: str(r.month), proj: str(r.proj), projectName: str(r.projectName),
          sup: str(r.sup), supplierName: str(r.supplierName),
          settledPayable: str(r.settledPayable), pendingTotal: str(r.pendingTotal),
          supplierPaid: str(r.supplierPaid), projectUnsettled: str(r.projectUnsettled),
        }
      }))
  } catch (e) {
    if (!payableSeq.isLatest(seq)) return
    BOOT_ERRORS.operatingPayables = bootErrorText(e)
    logHydrate('operatingPayables', e)
  }
}

function savedViewOf(raw: unknown): OperatingSavedView {
  const r = objOf(raw) ?? {}
  const filters = operatingFiltersFromQuery(objOf(r.filters) ?? {})
  return { id: str(r.id), name: str(r.name), filters, updatedAt: str(r.updatedAt) }
}

export async function loadOperatingViews(): Promise<void> {
  if (!OPERATING_API_ON) return
  const seq = viewsSeq.next()
  try {
    const shell = unwrap(await get<Envelope<Shell>>('/operatingSavedViews'), '读取个人常用视图')
    if (!viewsSeq.isLatest(seq)) return
    delete BOOT_ERRORS.operatingViews
    if (!Array.isArray(shell.rows)) return
    OPERATING_VIEWS.splice(0, OPERATING_VIEWS.length,
      ...shell.rows.map((r) => savedViewOf(r)))
  } catch (e) {
    if (!viewsSeq.isLatest(seq)) return
    BOOT_ERRORS.operatingViews = bootErrorText(e)
    logHydrate('operatingViews', e)
  }
}

function savedFilters(filters: Partial<OperatingFilters>): Record<string, string> {
  return operatingFiltersToQuery(filters)
}

/** 保存或重命名个人视图 (id 非空改名并覆盖筛选); 写后重读列表闭环 */
export async function saveOperatingView(name: string, filters: Partial<OperatingFilters>,
  id = ''): Promise<void> {
  assertApiOn(OPERATING_API_ON, '经营看板', '保存个人视图')
  const trimmed = trimText(name)
  if (!trimmed) throw new Error('请填写视图名称')
  const body: Record<string, unknown> = { name: trimmed, filters: savedFilters(filters) }
  if (id) body.id = id
  unwrap(await post<Envelope<unknown>>('/operatingView/save', body), '保存个人视图')
  await loadOperatingViews()
}

export async function deleteOperatingView(id: string): Promise<void> {
  assertApiOn(OPERATING_API_ON, '经营看板', '删除个人视图')
  unwrapVoid(await post<Envelope<unknown>>('/operatingView/delete', { id }),
    '删除个人视图')
  await loadOperatingViews()
}

/** 导出当前视图 (与页面筛选/金额口径/字段可见范围一致; 服务端权限与脱敏现裁) */
export async function exportOperatingXlsx(
  filters: Partial<OperatingFilters>,
  view: string,
  dimension: string,
  sort: string,
  tableFilter?: { colFilters?: string; sortKey?: string; sortDir?: string },
): Promise<string> {
  assertApiOn(OPERATING_API_ON, '经营看板', '导出当前视图')
  const name = `经营总览_${todayText()}.xlsx`
  downloadBlob(name, await fetchBlob('/operating/export', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(operatingExportBody(filters, view, dimension, sort, tableFilter)),
  }))
  return name
}
