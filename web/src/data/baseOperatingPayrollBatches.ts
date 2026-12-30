// 基地薪酬·电子工资条批与工资发放批数据层 (V467 ticket 09):
// 全部端点走 /api/base-operating/payroll/**，强制携带 baseId（空 baseId 显式拒查/拒写），
// 严格遵循数据刷新三定律，绝不回落 mock 种子或本部数据。
import { reactive } from 'vue'
import { get, post } from '@/api/http'
import { appendTableFilterParams, type ColumnFilterMap, type FacetResult, type TableSortState } from '@/biz/tableFilter'
import { assertApiOn, unwrap, unwrapVoid, type Envelope } from '@/data/helpers'
import { queryServerFacets } from '@/data/tableFilterApi'
import { domainOn } from '@/utils/apiDomains'
import { downloadCsv } from '@/utils/csv'
import { reqSeq } from '@/utils/reqSeq'

const API_ON = domainOn('baseOperating')
const PREFIX = '/base-operating/payroll'

export interface BasePayrollBatchCandidate {
  monthlyId: string
  employeeId: string
  empNo: string
  employeeName: string
  groupId: string
  groupName: string
  sealVersion: number
  grossAmount: number
  taxAmount: number
  netAmount: number
  eligible: boolean
  ineligibleReason: string
  existingBatchId: string
  existingBatchName: string
}

export interface BaseSlipBatchRow {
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

export interface BaseSlipBatchDetail {
  id: string
  name: string
  statYear: number
  statMonth: number
  status: number
  statusText: string
  sentAt: string
  remark: string
  slips: {
    id: string
    employeeId: string
    employeeName: string
    grossAmount: number
    taxAmount: number
    netAmount: number
    confirmStatus: number
    confirmStatusText: string
    feedbackText: string
  }[]
  statistics: {
    confirmedCount: number
    disputedCount: number
    unconfirmedCount: number
    netTotal: number
  }
}

export interface BasePayBatchRow {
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

export interface BasePayBatchDetail {
  id: string
  name: string
  statYear: number
  statMonth: number
  status: number
  statusText: string
  payDate: string
  remark: string
  slips: {
    id: string
    employeeId: string
    employeeName: string
    wageCardNo: string
    bankName: string
    grossAmount: number
    taxAmount: number
    netPay: number
  }[]
  statistics: {
    batchNet: number
    remainingNet: number
    confirmedTotal: number
  }
}

export const BASE_SLIP_BATCHES = reactive<{ rows: BaseSlipBatchRow[]; total: number }>({ rows: [], total: 0 })
export const BASE_SLIP_CANDIDATES = reactive<BasePayrollBatchCandidate[]>([])
export const BASE_PAY_BATCHES = reactive<{ rows: BasePayBatchRow[]; total: number }>({ rows: [], total: 0 })
export const BASE_PAY_CANDIDATES = reactive<BasePayrollBatchCandidate[]>([])

const slipBatchesSeq = reqSeq()
const payBatchesSeq = reqSeq()
const slipCandSeq = reqSeq()
const payCandSeq = reqSeq()

let lastSlipQuery = { year: '', month: '', status: '', page: 1, size: 20 }
let lastPayQuery = { year: '', month: '', status: '', page: 1, size: 20 }

const text = (v: unknown): string => (v == null ? '' : String(v))
const num = (v: unknown, fb = 0): number => {
  if (v == null || v === '') return fb
  const n = Number(v)
  return Number.isFinite(n) ? n : fb
}
const bool = (v: unknown, fb = false): boolean => (typeof v === 'boolean' ? v : fb)
const arr = <T>(v: unknown): T[] => (Array.isArray(v) ? (v as T[]) : [])

function requireBaseId(baseId: string): string {
  if (!baseId) throw new Error('请先选择基地')
  return baseId
}

function toCandidate(r: Record<string, unknown>): BasePayrollBatchCandidate {
  return {
    monthlyId: text(r.monthlyId),
    employeeId: text(r.employeeId),
    empNo: text(r.empNo),
    employeeName: text(r.employeeName),
    groupId: text(r.groupId),
    groupName: text(r.groupName),
    sealVersion: num(r.sealVersion, 0),
    grossAmount: num(r.grossAmount),
    taxAmount: num(r.taxAmount),
    netAmount: num(r.netAmount),
    eligible: bool(r.eligible),
    ineligibleReason: text(r.ineligibleReason),
    existingBatchId: text(r.existingBatchId),
    existingBatchName: text(r.existingBatchName),
  }
}

export async function loadBaseSlipBatches(
  baseId: string,
  q: { year?: string; month?: string; status?: string; keyword?: string; page?: number; size?: number; colFilters?: ColumnFilterMap; sort?: TableSortState } = {},
): Promise<void> {
  const bid = requireBaseId(baseId)
  lastSlipQuery = {
    year: q.year ?? '',
    month: q.month ?? '',
    status: q.status ?? '',
    page: q.page ?? 1,
    size: q.size ?? 20,
  }
  const seq = slipBatchesSeq.next()
  const qs = new URLSearchParams({ baseId: bid, page: String(lastSlipQuery.page), size: String(lastSlipQuery.size) })
  if (lastSlipQuery.year) qs.set('year', lastSlipQuery.year)
  if (lastSlipQuery.month) qs.set('month', lastSlipQuery.month)
  if (lastSlipQuery.status) qs.set('status', lastSlipQuery.status)
  if (q.keyword?.trim()) qs.set('keyword', q.keyword.trim())
  appendTableFilterParams(qs, q.colFilters ?? {}, q.sort)
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>(
    `${PREFIX}/slip-batches?${qs}`), '读取电子工资条批')
  if (!slipBatchesSeq.isLatest(seq)) return
  const p = shell.rows ?? {}
  BASE_SLIP_BATCHES.rows = arr<Record<string, unknown>>(p.rows).map((r) => ({
    id: text(r.id),
    name: text(r.name),
    statYear: num(r.statYear),
    statMonth: num(r.statMonth),
    status: num(r.status, 1),
    statusText: text(r.statusText),
    sentAt: text(r.sentAt),
    slipCount: num(r.slipCount),
    confirmedCount: num(r.confirmedCount),
    disputedCount: num(r.disputedCount),
    remark: text(r.remark),
  }))
  BASE_SLIP_BATCHES.total = num(p.total)
}

export function queryBaseSlipBatchesFacets(
  baseId: string, colKey: string, keyword: string, activeFilters: ColumnFilterMap, topKeyword = '',
): Promise<FacetResult> {
  return queryServerFacets(`${PREFIX}/slip-batches/facets`, colKey, keyword, activeFilters,
    { baseId: requireBaseId(baseId), keyword: topKeyword.trim() || undefined },
    { actionLabel: '读取工资条批筛选候选项' })
}

export async function fetchBaseSlipBatchDetail(baseId: string, id: string): Promise<BaseSlipBatchDetail> {
  const bid = requireBaseId(baseId)
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>(
    `${PREFIX}/slip-batch/detail?baseId=${encodeURIComponent(bid)}&id=${encodeURIComponent(id)}`),
  '读取工资条批详情')
  const d = shell.rows ?? {}
  const st = (d.statistics ?? {}) as Record<string, unknown>
  return {
    id: text(d.id),
    name: text(d.name),
    statYear: num(d.statYear),
    statMonth: num(d.statMonth),
    status: num(d.status, 1),
    statusText: text(d.statusText),
    sentAt: text(d.sentAt),
    remark: text(d.remark),
    slips: arr<Record<string, unknown>>(d.slips).map((s) => ({
      id: text(s.id),
      employeeId: text(s.employeeId),
      employeeName: text(s.employeeName),
      grossAmount: num(s.grossAmount),
      taxAmount: num(s.taxAmount),
      netAmount: num(s.netAmount),
      confirmStatus: num(s.confirmStatus, 0),
      confirmStatusText: text(s.confirmStatusText),
      feedbackText: text(s.feedbackText),
    })),
    statistics: {
      confirmedCount: num(st.confirmedCount),
      disputedCount: num(st.disputedCount),
      unconfirmedCount: num(st.unconfirmedCount),
      netTotal: num(st.netTotal),
    },
  }
}

export async function loadBaseSlipCandidates(
  baseId: string, year: number, month: number, groupId?: string,
): Promise<void> {
  const bid = requireBaseId(baseId)
  const seq = slipCandSeq.next()
  const qs = new URLSearchParams({ baseId: bid, year: String(year), month: String(month) })
  if (groupId) qs.set('groupId', groupId)
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown>[] }>>(
    `${PREFIX}/slip-batch/candidates?${qs}`), '读取工资条可选人员')
  if (!slipCandSeq.isLatest(seq)) return
  BASE_SLIP_CANDIDATES.splice(0, BASE_SLIP_CANDIDATES.length,
    ...arr<Record<string, unknown>>(shell.rows).map(toCandidate))
}

export async function createBaseSlipBatch(
  baseId: string,
  payload: { statYear: number; statMonth: number; name?: string; employeeIds: string[]; remark?: string },
): Promise<string> {
  assertApiOn(API_ON, '基地薪酬', '创建电子工资条批')
  const bid = requireBaseId(baseId)
  const id = unwrap(await post<Envelope<string | number>>(
    `${PREFIX}/slip-batch/create?baseId=${encodeURIComponent(bid)}`,
    { baseId: bid, ...payload }), '创建电子工资条批')
  await loadBaseSlipBatches(bid, lastSlipQuery)
  return text(id)
}

export async function sendBaseSlipBatch(baseId: string, id: string): Promise<number> {
  assertApiOn(API_ON, '基地薪酬', '发送电子工资条批')
  const bid = requireBaseId(baseId)
  const delivered = unwrap(await post<Envelope<number | string>>(
    `${PREFIX}/slip-batch/send?baseId=${encodeURIComponent(bid)}`,
    { baseId: bid, id }), '发送电子工资条批')
  await loadBaseSlipBatches(bid, lastSlipQuery)
  return num(delivered)
}

export async function deleteBaseSlipBatch(baseId: string, id: string): Promise<void> {
  assertApiOn(API_ON, '基地薪酬', '删除电子工资条批')
  const bid = requireBaseId(baseId)
  unwrapVoid(await post<Envelope<unknown>>(
    `${PREFIX}/slip-batch/delete?baseId=${encodeURIComponent(bid)}`,
    { baseId: bid, id }), '删除电子工资条批')
  await loadBaseSlipBatches(bid, lastSlipQuery)
}

export async function handleBaseSlipFeedback(baseId: string, id: string): Promise<void> {
  assertApiOn(API_ON, '基地薪酬', '标记异议已处理')
  const bid = requireBaseId(baseId)
  unwrapVoid(await post<Envelope<unknown>>(
    `${PREFIX}/slip-feedback/handle?baseId=${encodeURIComponent(bid)}`,
    { baseId: bid, id }), '标记异议已处理')
}

export async function loadBasePayBatches(
  baseId: string,
  q: { year?: string; month?: string; status?: string; keyword?: string; page?: number; size?: number; colFilters?: ColumnFilterMap; sort?: TableSortState } = {},
): Promise<void> {
  const bid = requireBaseId(baseId)
  lastPayQuery = {
    year: q.year ?? '',
    month: q.month ?? '',
    status: q.status ?? '',
    page: q.page ?? 1,
    size: q.size ?? 20,
  }
  const seq = payBatchesSeq.next()
  const qs = new URLSearchParams({ baseId: bid, page: String(lastPayQuery.page), size: String(lastPayQuery.size) })
  if (lastPayQuery.year) qs.set('year', lastPayQuery.year)
  if (lastPayQuery.month) qs.set('month', lastPayQuery.month)
  if (lastPayQuery.status) qs.set('status', lastPayQuery.status)
  if (q.keyword?.trim()) qs.set('keyword', q.keyword.trim())
  appendTableFilterParams(qs, q.colFilters ?? {}, q.sort)
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>(
    `${PREFIX}/pay-batches?${qs}`), '读取工资发放批')
  if (!payBatchesSeq.isLatest(seq)) return
  const p = shell.rows ?? {}
  BASE_PAY_BATCHES.rows = arr<Record<string, unknown>>(p.rows).map((r) => ({
    id: text(r.id),
    name: text(r.name),
    statYear: num(r.statYear),
    statMonth: num(r.statMonth),
    status: num(r.status, 1),
    statusText: text(r.statusText),
    employeeCount: num(r.employeeCount),
    totalNet: num(r.totalNet),
    payDate: text(r.payDate),
    createdAt: text(r.createdAt),
  }))
  BASE_PAY_BATCHES.total = num(p.total)
}

export function queryBasePayBatchesFacets(
  baseId: string, colKey: string, keyword: string, activeFilters: ColumnFilterMap, topKeyword = '',
): Promise<FacetResult> {
  return queryServerFacets(`${PREFIX}/pay-batches/facets`, colKey, keyword, activeFilters,
    { baseId: requireBaseId(baseId), keyword: topKeyword.trim() || undefined },
    { actionLabel: '读取工资发放批筛选候选项' })
}

export async function fetchBasePayBatchDetail(baseId: string, id: string): Promise<BasePayBatchDetail> {
  const bid = requireBaseId(baseId)
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>(
    `${PREFIX}/pay-batch/detail?baseId=${encodeURIComponent(bid)}&id=${encodeURIComponent(id)}`),
  '读取工资发放批详情')
  const d = shell.rows ?? {}
  const st = (d.statistics ?? {}) as Record<string, unknown>
  return {
    id: text(d.id),
    name: text(d.name),
    statYear: num(d.statYear),
    statMonth: num(d.statMonth),
    status: num(d.status, 1),
    statusText: text(d.statusText),
    payDate: text(d.payDate),
    remark: text(d.remark),
    slips: arr<Record<string, unknown>>(d.slips).map((s) => ({
      id: text(s.id),
      employeeId: text(s.employeeId),
      employeeName: text(s.employeeName),
      wageCardNo: text(s.wageCardNo),
      bankName: text(s.bankName),
      grossAmount: num(s.grossAmount),
      taxAmount: num(s.taxAmount),
      netPay: num(s.netPay),
    })),
    statistics: {
      batchNet: num(st.batchNet),
      remainingNet: num(st.remainingNet),
      confirmedTotal: num(st.confirmedTotal),
    },
  }
}

export async function loadBasePayCandidates(
  baseId: string, year: number, month: number, groupId?: string,
): Promise<void> {
  const bid = requireBaseId(baseId)
  const seq = payCandSeq.next()
  const qs = new URLSearchParams({ baseId: bid, year: String(year), month: String(month) })
  if (groupId) qs.set('groupId', groupId)
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown>[] }>>(
    `${PREFIX}/pay-batch/candidates?${qs}`), '读取发薪可选人员')
  if (!payCandSeq.isLatest(seq)) return
  BASE_PAY_CANDIDATES.splice(0, BASE_PAY_CANDIDATES.length,
    ...arr<Record<string, unknown>>(shell.rows).map(toCandidate))
}

export async function createBasePayBatch(
  baseId: string,
  payload: { statYear: number; statMonth: number; name?: string; employeeIds: string[]; remark?: string },
): Promise<string> {
  assertApiOn(API_ON, '基地薪酬', '创建工资发放批')
  const bid = requireBaseId(baseId)
  const id = unwrap(await post<Envelope<string | number>>(
    `${PREFIX}/pay-batch/create?baseId=${encodeURIComponent(bid)}`,
    { baseId: bid, ...payload }), '创建工资发放批')
  await loadBasePayBatches(bid, lastPayQuery)
  return text(id)
}

export async function deleteBasePayBatch(baseId: string, id: string): Promise<void> {
  assertApiOn(API_ON, '基地薪酬', '删除工资发放批')
  const bid = requireBaseId(baseId)
  unwrapVoid(await post<Envelope<unknown>>(
    `${PREFIX}/pay-batch/delete?baseId=${encodeURIComponent(bid)}`,
    { baseId: bid, id }), '删除工资发放批')
  await loadBasePayBatches(bid, lastPayQuery)
}

export async function exportBasePayBatchBankCsv(
  baseId: string, id: string, batchName = '',
): Promise<{ totalCount: number; missingCardCount: number }> {
  assertApiOn(API_ON, '基地薪酬', '导出打款清单 CSV')
  const bid = requireBaseId(baseId)
  const res = unwrap(await post<Envelope<Record<string, unknown>>>(
    `${PREFIX}/pay-batch/export-bank?baseId=${encodeURIComponent(bid)}`,
    { baseId: bid, id }), '导出打款清单 CSV')
  const csvText = text(res.csvText)
  if (!csvText) throw new Error('打款清单导出为空')
  const fileName = `${batchName || '基地工资发放打款清单'}.csv`
  downloadCsv(fileName, csvText)
  return {
    totalCount: num(res.totalCount),
    missingCardCount: num(res.missingCardCount),
  }
}

export async function confirmBasePayBatch(
  baseId: string, id: string, payDate: string,
): Promise<void> {
  assertApiOn(API_ON, '基地薪酬', '确认实际发放')
  const bid = requireBaseId(baseId)
  unwrapVoid(await post<Envelope<unknown>>(
    `${PREFIX}/pay-batch/confirm-pay?baseId=${encodeURIComponent(bid)}`,
    { baseId: bid, id, payDate }), '确认实际发放')
  await loadBasePayBatches(bid, lastPayQuery)
}
