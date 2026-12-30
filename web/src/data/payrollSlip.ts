// 电子工资条数据层 — /payslip 三页签 + 门户我的工资条单源 (刀8 V157; 契约照后端实装:
//   server com.jc.oa.hros.payroll 的 PayrollSlipReadController / PayrollSlipController +
//   PayrollSlipSelfController + PayrollSlip*PageView/ReadResult 现读现抄)
//   读 GET /api/payroll/slip-batches (分页)、/slip-batch (批详情)、/slip-feedbacks (台账)、
//     /slip-stats (年度逐月统计)。
//   写 POST /api/payroll/slip-batch/create|send|delete、/slip-feedback/handle。
//   HTTP 恒 200, 业务失败走信封 code (SAL-1086~1092), 本层把 code≠OK 折成 Error(后端原句)。
import { reactive } from 'vue'
import { get, post } from '@/api/http'
import { appendTableFilterParams, type ColumnFilterMap, type FacetResult, type TableSortState } from '@/biz/tableFilter'
import { queryServerFacets } from '@/data/tableFilterApi'
import { reqSeq } from '@/utils/reqSeq'
import { assertApiOn, unwrap, unwrapVoid } from '@/data/helpers'
import type { Envelope } from '@/data/helpers'
import { PAYROLL_API_ON } from '@/data/payroll'

// ──── 枚举与值域常量 (红线 A3; 码值照后端 PayrollSlipBatchStatusEnum/PayrollSlipConfirmStatusEnum) ────

/** 批状态码 (1 未发送 / 2 已发送) */
export const SLIP_BATCH_STATUSES = { draft: 1, sent: 2 } as const

/** 批状态下拉选项 (筛选用; 列表展示吃后端 statusText 单源) */
export const SLIP_BATCH_STATUS_OPTIONS: readonly { code: number; label: string }[] = [
  { code: SLIP_BATCH_STATUSES.draft, label: '未发送' },
  { code: SLIP_BATCH_STATUSES.sent, label: '已发送' },
]

// ──── 行形状 (照后端视图 record 的 camelCase 实键; Long 键序列化成字符串) ────

/** 工资条批行 (分页; 确认/异议计数批级现聚) */
export interface PayrollSlipBatchRow {
  id: string
  name: string
  statYear: number
  statMonth: number
  status: number
  statusText: string
  sentAt: string
  slipCount: number
  confirmedCount: number
  disputedCount: number
  remark: string
}

/** 批行明细 (员工 + 三金额 + 确认状态) */
interface PayrollSlipDetailRow {
  id: string
  employeeId: string
  employeeName: string
  grossAmount: number
  taxAmount: number
  netAmount: number
  confirmStatus: number
  confirmStatusText: string
  feedbackText: string
}

/** 批详情统计 */
interface PayrollSlipStats {
  confirmedCount: number
  disputedCount: number
  unconfirmedCount: number
  netTotal: number
}

/** 批详情 (批头 + 批行 + 统计) */
export interface PayrollSlipBatchDetail {
  id: string
  name: string
  statYear: number
  statMonth: number
  status: number
  statusText: string
  sentAt: string
  remark: string
  slips: PayrollSlipDetailRow[]
  statistics: PayrollSlipStats
}

/** 反馈台账行 (跨批投影) */
export interface PayrollSlipFeedbackRow {
  id: string
  batchId: string
  batchName: string
  statYear: number
  statMonth: number
  employeeId: string
  employeeName: string
  netAmount: number
  feedbackText: string
  feedbackAt: string
  feedbackHandled: boolean
  handledAt: string
}

/** 月统计行 (发放/确认/异议/未确认计数) */
export interface PayrollSlipMonthStatRow {
  statYear: number
  statMonth: number
  batchCount: number
  slipCount: number
  confirmedCount: number
  disputedCount: number
  unconfirmedCount: number
}

// ──── 响应式状态 (真轨初始空, 等换水; 红线 A4) ────

export const SAL_SLIP_BATCHES = reactive<{ rows: PayrollSlipBatchRow[]; total: number; page: number; size: number }>({
  rows: [], total: 0, page: 1, size: 20,
})
export const SAL_SLIP_FEEDBACKS = reactive<PayrollSlipFeedbackRow[]>([])
export const SAL_SLIP_STATS = reactive<PayrollSlipMonthStatRow[]>([])

// ──── 行归一化 (照 payroll.ts 先例: 后端行按 unknown 收, 逐键落形状) ────

function text(v: unknown): string {
  return v === null || v === undefined ? '' : String(v)
}
function intOr(v: unknown, fallback: number): number {
  if (v === null || v === undefined || v === '') return fallback
  const n = Number(v)
  return Number.isFinite(n) ? n : fallback
}
function boolOr(v: unknown): boolean {
  return v === true
}
function listOf<T>(v: unknown): T[] | null {
  return Array.isArray(v) ? v as T[] : null
}

function toBatchRow(r: Record<string, unknown>): PayrollSlipBatchRow {
  return {
    id: text(r.id),
    name: text(r.name),
    statYear: intOr(r.statYear, 0),
    statMonth: intOr(r.statMonth, 0),
    status: intOr(r.status, 0),
    statusText: text(r.statusText),
    sentAt: text(r.sentAt),
    slipCount: intOr(r.slipCount, 0),
    confirmedCount: intOr(r.confirmedCount, 0),
    disputedCount: intOr(r.disputedCount, 0),
    remark: text(r.remark),
  }
}

function toFeedbackRow(r: Record<string, unknown>): PayrollSlipFeedbackRow {
  return {
    id: text(r.id),
    batchId: text(r.batchId),
    batchName: text(r.batchName),
    statYear: intOr(r.statYear, 0),
    statMonth: intOr(r.statMonth, 0),
    employeeId: text(r.employeeId),
    employeeName: text(r.employeeName),
    netAmount: intOr(r.netAmount, 0),
    feedbackText: text(r.feedbackText),
    feedbackAt: text(r.feedbackAt),
    feedbackHandled: boolOr(r.feedbackHandled),
    handledAt: text(r.handledAt),
  }
}

function toStatRow(r: Record<string, unknown>): PayrollSlipMonthStatRow {
  return {
    statYear: intOr(r.statYear, 0),
    statMonth: intOr(r.statMonth, 0),
    batchCount: intOr(r.batchCount, 0),
    slipCount: intOr(r.slipCount, 0),
    confirmedCount: intOr(r.confirmedCount, 0),
    disputedCount: intOr(r.disputedCount, 0),
    unconfirmedCount: intOr(r.unconfirmedCount, 0),
  }
}

// ──── 读 ────

/** 拉批分页 (year/month/status 过滤, '' = 全部) */
const slipBatchesSeq = reqSeq()

export async function loadPayrollSlipBatches(
  q: { year?: string; month?: string; status?: string; keyword?: string; page: number; size: number; colFilters?: ColumnFilterMap; sort?: TableSortState },
): Promise<void> {
  const my = slipBatchesSeq.next()
  const params = new URLSearchParams({ page: String(q.page), size: String(q.size) })
  if (q.year) params.set('year', q.year)
  if (q.month) params.set('month', q.month)
  if (q.status) params.set('status', q.status)
  if (q.keyword?.trim()) params.set('keyword', q.keyword.trim())
  appendTableFilterParams(params, q.colFilters ?? {}, q.sort)
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>(
    `/payroll/slip-batches?${params}`), '读取工资条批')
  if (!slipBatchesSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
  const pageShell = shell.rows ?? {}
  SAL_SLIP_BATCHES.rows = (listOf<Record<string, unknown>>(pageShell.rows) ?? []).map(toBatchRow)
  SAL_SLIP_BATCHES.total = intOr(pageShell.total, 0)
  SAL_SLIP_BATCHES.page = intOr(pageShell.page, q.page)
  SAL_SLIP_BATCHES.size = intOr(pageShell.size, q.size)
}

/** 查询电子工资条批列交叉分面 */
export function queryPayrollSlipBatchesFacets(
  colKey: string, keyword: string, activeFilters: ColumnFilterMap, topKeyword = '',
): Promise<FacetResult> {
  return queryServerFacets('/payroll/slip-batches/facets', colKey, keyword, activeFilters,
    { keyword: topKeyword.trim() || undefined }, { actionLabel: '读取工资条批筛选候选项' })
}

/** 拉批详情 (回实体而非 reactive, 详情抽屉一次性消费) */
export async function fetchPayrollSlipBatch(id: string): Promise<PayrollSlipBatchDetail> {
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>(
    `/payroll/slip-batch?id=${encodeURIComponent(id)}`), '读取工资条批详情')
  const view = shell.rows ?? {}
  const slips = listOf<Record<string, unknown>>(view.slips) ?? []
  const stat = (view.statistics ?? {}) as Record<string, unknown>
  return {
    id: text(view.id),
    name: text(view.name),
    statYear: intOr(view.statYear, 0),
    statMonth: intOr(view.statMonth, 0),
    status: intOr(view.status, 0),
    statusText: text(view.statusText),
    sentAt: text(view.sentAt),
    remark: text(view.remark),
    slips: slips.map((s) => ({
      id: text(s.id),
      employeeId: text(s.employeeId),
      employeeName: text(s.employeeName),
      grossAmount: intOr(s.grossAmount, 0),
      taxAmount: intOr(s.taxAmount, 0),
      netAmount: intOr(s.netAmount, 0),
      confirmStatus: intOr(s.confirmStatus, 0),
      confirmStatusText: text(s.confirmStatusText),
      feedbackText: text(s.feedbackText),
    })),
    statistics: {
      confirmedCount: intOr(stat.confirmedCount, 0),
      disputedCount: intOr(stat.disputedCount, 0),
      unconfirmedCount: intOr(stat.unconfirmedCount, 0),
      netTotal: intOr(stat.netTotal, 0),
    },
  }
}

/** 拉反馈台账 (year/employeeId/handled 过滤, '' = 全部; handled: '' 全部 / '1' 已处理 / '0' 未处理) */
const slipFeedbacksSeq = reqSeq()

export async function loadPayrollSlipFeedbacks(
  year = '', employeeId = '', handled = ''): Promise<void> {
  const my = slipFeedbacksSeq.next()
  const params = new URLSearchParams()
  if (year) params.set('year', year)
  if (employeeId) params.set('employeeId', employeeId)
  if (handled) params.set('handled', handled)
  const qs = params.toString()
  const shell = unwrap(await get<Envelope<{ rows?: unknown }>>(
    `/payroll/slip-feedbacks${qs ? `?${qs}` : ''}`), '读取反馈台账')
  if (!slipFeedbacksSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
  SAL_SLIP_FEEDBACKS.splice(0, SAL_SLIP_FEEDBACKS.length,
    ...(listOf<Record<string, unknown>>(shell.rows) ?? []).map(toFeedbackRow))
}

/** 拉发放统计 (year; 空串 = 全部有批年份逐月) */
const slipStatsSeq = reqSeq()

export async function loadPayrollSlipStats(year = ''): Promise<void> {
  const my = slipStatsSeq.next()
  const qs = year ? `?year=${encodeURIComponent(year)}` : ''
  const shell = unwrap(await get<Envelope<{ rows?: unknown }>>(
    `/payroll/slip-stats${qs}`), '读取发放统计')
  if (!slipStatsSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
  SAL_SLIP_STATS.splice(0, SAL_SLIP_STATS.length,
    ...(listOf<Record<string, unknown>>(shell.rows) ?? []).map(toStatRow))
}

// ──── 写动作 (红线 A9: 失败一律 throw Error(后端原句)) ────

/** 建工资条批 (从该月全部已确认月度单; 无确认单/重名由后端 SAL-1087/1088 拒) */
export async function createPayrollSlipBatch(year: number, month: number, remark: string): Promise<string> {
  assertApiOn(PAYROLL_API_ON, '电子工资条', '创建工资条批')
  if (!(year >= 1970 && year <= 2100)) throw new Error('统计年为必填')
  if (!(month >= 1 && month <= 12)) throw new Error('统计月为必填')
  const id = unwrap(await post<Envelope<string | number>>('/payroll/slip-batch/create',
    { statYear: year, statMonth: month, remark }), '创建工资条批')
  return String(id)
}

/** 发送工资条 (1 未发送 → 2 已发送 + 站内信; 回实际送达数) */
export async function sendPayrollSlipBatch(id: string): Promise<number> {
  assertApiOn(PAYROLL_API_ON, '电子工资条', '发送工资条')
  if (!id) throw new Error('缺少批次 id')
  const delivered = unwrap(await post<Envelope<number | string>>('/payroll/slip-batch/send', { id }),
    '发送工资条')
  return Number(delivered)
}

export async function deletePayrollSlipBatch(id: string): Promise<void> {
  assertApiOn(PAYROLL_API_ON, '电子工资条', '删除工资条批')
  if (!id) throw new Error('缺少批次 id')
  unwrapVoid(await post<Envelope<unknown>>('/payroll/slip-batch/delete', { id }), '删除工资条批')
}

export async function handlePayrollSlipFeedback(id: string): Promise<void> {
  assertApiOn(PAYROLL_API_ON, '电子工资条', '标记已处理')
  if (!id) throw new Error('缺少记录 id')
  unwrapVoid(await post<Envelope<unknown>>('/payroll/slip-feedback/handle', { id }), '标记已处理')
}
