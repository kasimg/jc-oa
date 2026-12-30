// 工资发放数据层 — /payroll「工资发放」页签单源 (刀6 V155; 契约照后端实装:
//   server com.jc.oa.hros.payroll 的 PayrollPayReadController / PayrollPayController + PayrollPayBatch* dto 现读现抄)
//   读 GET /api/payroll/pay-batches (year/month/status 过滤 + 分页壳)、
//     /pay-batch?id (批行明细 + 发放统计三词面)。
//   写 POST /api/payroll/pay-batch/create (从已确认月度单拷快照) | /pay (直发 1→3) |
//     /delete (1/4 可删) | /export-bank (银行代发 CSV, 前端落盘)。
//   HTTP 恒 200, 业务失败走信封 code (SAL-1080~1083), 本层把 code≠OK 折成 Error(后端原句)。
// 轨口径照薪酬既有裁决 (红线 G): 只认真轨; 写动作抛「未开启真轨」人话。
import { reactive } from 'vue'
import { get, post } from '@/api/http'
import { appendTableFilterParams, type ColumnFilterMap, type FacetResult, type TableSortState } from '@/biz/tableFilter'
import { queryServerFacets } from '@/data/tableFilterApi'
import { downloadCsv } from '@/utils/csv'
import { payrollExportName } from '@/utils/payrollApi'
import { reqSeq } from '@/utils/reqSeq'
import { assertApiOn, unwrap, unwrapVoid } from '@/data/helpers'
import type { Envelope } from '@/data/helpers'
import { PAYROLL_API_ON } from '@/data/payroll'

// ──── 枚举常量 (红线 A3; 码值照后端 PayrollPayBatchStatusEnum) ────

/** 发放批状态码 (1 待发放 / 2 审批中 / 3 已发放 / 4 审批拒绝) */
export const PAY_BATCH_STATUSES = { pending: 1, approving: 2, paid: 3, rejected: 4 } as const

/** 状态下拉选项 (筛选用; 列表展示吃后端 statusText 单源) */
export const PAY_BATCH_STATUS_OPTIONS: readonly { code: number; label: string }[] = [
  { code: PAY_BATCH_STATUSES.pending, label: '待发放' },
  { code: PAY_BATCH_STATUSES.approving, label: '审批中' },
  { code: PAY_BATCH_STATUSES.paid, label: '已发放' },
  { code: PAY_BATCH_STATUSES.rejected, label: '审批拒绝' },
]

/** 状态 → 彩色标签色档 (待发放警示 / 审批中信息 / 已发放完成绿 / 拒绝红; 脏码退 mute) */
export function payBatchStatusTone(status: number): string {
  if (status === PAY_BATCH_STATUSES.pending) return 'warn'
  if (status === PAY_BATCH_STATUSES.approving) return 'info'
  if (status === PAY_BATCH_STATUSES.paid) return 'up'
  if (status === PAY_BATCH_STATUSES.rejected) return 'down'
  return 'mute'
}

// ──── 行形状 (照后端视图 record 的 camelCase 实键) ────

/** 发放批次行 */
export interface PayrollPayBatchRow {
  id: string
  name: string
  statYear: number
  statMonth: number
  status: number
  statusText: string
  employeeCount: number
  totalNet: number
  payDate: string
  createdAt: string
}

/** 批行明细 */
export interface PayrollPaySlipRow {
  id: string
  employeeId: string
  employeeName: string
  wageCardNo: string
  bankName: string
  grossAmount: number
  taxAmount: number
  netPay: number
}

/** 发放统计 (本次发放/剩余待发放/总计薪) */
interface PayrollPayStats {
  batchNet: number
  remainingNet: number
  confirmedTotal: number
}

/** 批详情 */
interface PayrollPayBatchDetail {
  id: string
  name: string
  statYear: number
  statMonth: number
  status: number
  statusText: string
  payDate: string
  remark: string
  slips: PayrollPaySlipRow[]
  statistics: PayrollPayStats
}

/** 查询参数 */
export interface PayrollPayBatchQuery {
  year?: string
  month?: string
  status?: string
  keyword?: string
  page: number
  size: number
  colFilters?: ColumnFilterMap
  sort?: TableSortState
}

// ──── 响应式状态 (真轨初始空, 等换水; 红线 A4) ────

export const SAL_PAY_BATCHES = reactive<{ rows: PayrollPayBatchRow[]; total: number; page: number; size: number }>({
  rows: [], total: 0, page: 1, size: 20,
})
export const SAL_PAY_BATCH = reactive<{ row: PayrollPayBatchDetail | null }>({ row: null })

// 写成功后按「最近一次查询」重拉 (数据链路刷新定律①)
let lastPayQuery: PayrollPayBatchQuery = { year: '', month: '', status: '', page: 1, size: 20 }

// ──── 行归一化 (照 payroll.ts 先例: 后端行按 unknown 收, 逐键落形状) ────

function text(v: unknown): string {
  return v === null || v === undefined ? '' : String(v)
}
function intOr(v: unknown, fallback: number): number {
  if (v === null || v === undefined || v === '') return fallback
  const n = Number(v)
  return Number.isFinite(n) ? n : fallback
}
function listOf<T>(v: unknown): T[] | null {
  return Array.isArray(v) ? v as T[] : null
}

function toBatchRow(r: Record<string, unknown>): PayrollPayBatchRow {
  return {
    id: text(r.id),
    name: text(r.name),
    statYear: intOr(r.statYear, 0),
    statMonth: intOr(r.statMonth, 0),
    status: intOr(r.status, 0),
    statusText: text(r.statusText),
    employeeCount: intOr(r.employeeCount, 0),
    totalNet: intOr(r.totalNet, 0),
    payDate: text(r.payDate),
    createdAt: text(r.createdAt),
  }
}

function toSlipRow(r: Record<string, unknown>): PayrollPaySlipRow {
  return {
    id: text(r.id),
    employeeId: text(r.employeeId),
    employeeName: text(r.employeeName),
    wageCardNo: text(r.wageCardNo),
    bankName: text(r.bankName),
    grossAmount: intOr(r.grossAmount, 0),
    taxAmount: intOr(r.taxAmount, 0),
    netPay: intOr(r.netPay, 0),
  }
}

/** 拉批次分页 (year/month/status 过滤, '' = 未筛选; 记住 query 供写后重拉) */
const payBatchesSeq = reqSeq()

export async function loadPayrollPayBatches(q: PayrollPayBatchQuery): Promise<void> {
  lastPayQuery = { ...q }
  const my = payBatchesSeq.next()
  const params = new URLSearchParams({ page: String(q.page), size: String(q.size) })
  if (q.year) params.set('year', q.year)
  if (q.month) params.set('month', q.month)
  if (q.status) params.set('status', q.status)
  if (q.keyword?.trim()) params.set('keyword', q.keyword.trim())
  appendTableFilterParams(params, q.colFilters ?? {}, q.sort)
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>(
    `/payroll/pay-batches?${params}`), '读取发放批次')
  if (!payBatchesSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
  const pageShell = shell.rows ?? {}
  SAL_PAY_BATCHES.rows = (listOf<Record<string, unknown>>(pageShell.rows) ?? []).map(toBatchRow)
  SAL_PAY_BATCHES.total = intOr(pageShell.total, 0)
  SAL_PAY_BATCHES.page = intOr(pageShell.page, q.page)
  SAL_PAY_BATCHES.size = intOr(pageShell.size, q.size)
}

/** 查询工资发放批列交叉分面 */
export function queryPayrollPayBatchesFacets(
  colKey: string, keyword: string, activeFilters: ColumnFilterMap, topKeyword = '',
): Promise<FacetResult> {
  return queryServerFacets('/payroll/pay-batches/facets', colKey, keyword, activeFilters,
    { keyword: topKeyword.trim() || undefined }, { actionLabel: '读取工资发放批筛选候选项' })
}

/** 拉批详情并落 SAL_PAY_BATCH (id 空清空; 查无 SAL-1081 原句折 Error) */
const payBatchSeq = reqSeq()

export async function fetchPayrollPayBatch(id: string): Promise<void> {
  const my = payBatchSeq.next()
  if (!id) {
    SAL_PAY_BATCH.row = null // 同步清空即当前意图, 晚到的旧详情被 seq 拦截
    return
  }
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>(
    `/payroll/pay-batch?id=${encodeURIComponent(id)}`), '读取发放批详情')
  if (!payBatchSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新选中批次
  const view = shell.rows ?? {}
  SAL_PAY_BATCH.row = {
    id: text(view.id),
    name: text(view.name),
    statYear: intOr(view.statYear, 0),
    statMonth: intOr(view.statMonth, 0),
    status: intOr(view.status, 0),
    statusText: text(view.statusText),
    payDate: text(view.payDate),
    remark: text(view.remark),
    slips: (listOf<Record<string, unknown>>(view.slips) ?? []).map(toSlipRow),
    statistics: {
      batchNet: intOr((view.statistics as Record<string, unknown> | undefined)?.batchNet, 0),
      remainingNet: intOr((view.statistics as Record<string, unknown> | undefined)?.remainingNet, 0),
      confirmedTotal: intOr((view.statistics as Record<string, unknown> | undefined)?.confirmedTotal, 0),
    },
  }
}

// ──── 写动作 (红线 A9: 失败一律 throw Error(后端原句)) ────

/** 建批表单 (employeeIds 空 = 该月全部已确认单) */
interface PayrollPayBatchCreateForm {
  statYear: number
  statMonth: number
  employeeIds: string[]
  remark: string
}

export async function createPayrollPayBatch(form: PayrollPayBatchCreateForm): Promise<string> {
  assertApiOn(PAYROLL_API_ON, '工资发放', '创建发放批')
  if (!(form.statYear >= 1970 && form.statYear <= 2100)) throw new Error('发放年为必填')
  if (!(form.statMonth >= 1 && form.statMonth <= 12)) throw new Error('发放月为必填')
  const id = unwrap(await post<Envelope<string>>('/payroll/pay-batch/create', {
    statYear: form.statYear,
    statMonth: form.statMonth,
    employeeIds: form.employeeIds.filter(Boolean),
    remark: form.remark,
  }), '创建发放批')
  await loadPayrollPayBatches(lastPayQuery)
  return id
}

/** 确认发放 (直发 1→3; 批级徽标即时回显类动作仍给回执, 因为是关键资金动作) */
/** 提交发放审批 (V159: 批 1 待发放 → 2 审批中; 通过置已发放写实发日, 驳回置 4; 回审批单 id) */
export async function submitPayrollBatchApproval(id: string): Promise<string> {
  assertApiOn(PAYROLL_API_ON, '工资发放', '提交发放审批')
  if (!id) throw new Error('缺少批次 id')
  const formId = unwrap(await post<Envelope<string>>('/payroll/pay-batch/submit', { id }),
    '提交发放审批')
  return String(formId)
}

export async function payPayrollBatch(id: string): Promise<void> {
  assertApiOn(PAYROLL_API_ON, '工资发放', '确认发放')
  if (!id) throw new Error('缺少发放批 id')
  unwrapVoid(await post<Envelope<unknown>>('/payroll/pay-batch/pay', { id }), '发放批已发放')
  await loadPayrollPayBatches(lastPayQuery)
}

/** 删除发放批 (1/4 可删) */
export async function deletePayrollPayBatch(id: string): Promise<void> {
  assertApiOn(PAYROLL_API_ON, '工资发放', '删除发放批')
  if (!id) throw new Error('缺少发放批 id')
  unwrapVoid(await post<Envelope<unknown>>('/payroll/pay-batch/delete', { id }), '发放批已删除')
  await loadPayrollPayBatches(lastPayQuery)
}

/** 银行代发 CSV 导出 (服务端拼 BOM 文本, 前端落盘; 返回卡缺失计数供提示) */
export async function exportPayrollBankCsv(id: string): Promise<number> {
  assertApiOn(PAYROLL_API_ON, '工资发放', '导出银行代发文件')
  if (!id) throw new Error('缺少发放批 id')
  const view = unwrap(await post<Envelope<{ csvText?: string; rowCount?: number; missingCardCount?: number }>>(
    '/payroll/pay-batch/export-bank', { id }), '导出银行代发文件')
  const detail = SAL_PAY_BATCH.row
  downloadCsv(payrollExportName(`银行代发_${detail?.name ?? id}.csv`), view.csvText ?? '')
  return intOr(view.missingCardCount, 0)
}
