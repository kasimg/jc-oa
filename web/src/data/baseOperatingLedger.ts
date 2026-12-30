// 基地经营微调层与原始台账数据层 (V473 ticket 12):
//   GET  /api/base-operating/ledger           -> 分列汇总与可追溯原始台账（严禁含逐人工资）
//   POST /api/base-operating/ledger/export    -> 服务端同筛选导出 CSV（含 BOM，严禁含逐人工资）
//   GET  /api/base-operating/adjustment/list  -> append-only 经营微调记录列表
//   POST /api/base-operating/adjustment/create -> 追加正负微调与必填原因
// 严守真轨 fail-closed：不回落 mock 种子，写后 data 层自闭环刷新。
import { reactive } from 'vue'
import { get, post } from '@/api/http'
import { moneyDiff } from '@/biz/money'
import { BOOT_ERRORS, assertApiOn, bootErrorText, unwrap } from '@/data/helpers'
import type { Envelope } from '@/data/helpers'
import { domainOn } from '@/utils/apiDomains'
import { downloadBlob } from '@/utils/csv'
import { reqSeq } from '@/utils/reqSeq'

const BASE_OPERATING_API_ON: boolean = domainOn('baseOperating')
export const BASE_OPERATING_LEDGER_BOOT_TAG = 'baseOperatingLedger'

export type LedgerRecordType =
  | 'INTERNAL_SETTLE'
  | 'PAYROLL_SEALED'
  | 'PAYROLL_PAY_BATCH'
  | 'EXPENSE_PAYABLE'
  | 'EXPENSE_FILING'
  | 'ADJUSTMENT'

export const LEDGER_RECORD_TYPE_OPTIONS: readonly { v: LedgerRecordType; t: string }[] = [
  { v: 'INTERNAL_SETTLE', t: '内部结算' },
  { v: 'PAYROLL_SEALED', t: '薪酬封账' },
  { v: 'PAYROLL_PAY_BATCH', t: '工资发放批' },
  { v: 'EXPENSE_PAYABLE', t: '需付款支出' },
  { v: 'EXPENSE_FILING', t: '仅备案支出' },
  { v: 'ADJUSTMENT', t: '经营微调' },
]

export const LEDGER_STATUS_OPTIONS: readonly { v: string; t: string }[] = [
  { v: '已结算', t: '内部结算：已结算' },
  { v: '已结算 0 元', t: '内部结算：已结算 0 元' },
  { v: '已封账', t: '薪酬：已封账' },
  { v: '待发放', t: '发放批：待发放' },
  { v: '已发放', t: '发放批：已发放' },
  { v: '待付款', t: '支出：待付款' },
  { v: '少付', t: '支出：少付' },
  { v: '多付', t: '支出：多付' },
  { v: '已对平', t: '支出：已对平' },
  { v: '仅备案', t: '支出：仅备案' },
  { v: '已入账', t: '经营微调：已入账' },
  { v: '已作废', t: '支出：已作废' },
]

export interface BaseOperatingAdjustmentRow {
  id: string
  baseId: string
  baseName: string
  attributionMonth: string
  categoryId: string
  categoryName: string
  amount: string
  reason: string
  operatorId: string
  operatorName: string
  createdAt: string
}

export interface BaseOperatingLedgerRecord {
  recordKey: string
  recordType: LedgerRecordType
  recordTypeText: string
  sourceId: string
  baseId: string
  baseName: string
  attributionMonth: string
  categoryId: string
  categoryName: string
  code: string
  title: string
  amount: string
  netPaid: string
  diffAmount: string
  status: string
  statusText: string
  headcount: number | null
  grossTotal: string
  taxTotal: string
  sealVersion: number | null
  payDate: string
  projectCode: string
  needPayment: boolean | null
  voided: boolean
  followUpStopped: boolean | null
  operatorName: string
  occurredAt: string
  remark: string
}

export interface BaseOperatingLedgerSummary {
  internalSettlementTotal: string
  payrollSealedTotal: string
  payrollPaidBatchTotal: string
  payableApprovedTotal: string
  netPaidTotal: string
  filingTotal: string
  adjustmentTotal: string
  recordCount: number
}

export interface BaseOperatingLedgerQuery {
  baseId?: string
  month?: string
  categoryId?: string
  status?: string
  hasDiff?: string
  recordType?: string
  kw?: string
}

export interface BaseOperatingAdjustmentQuery {
  baseId?: string
  month?: string
  categoryId?: string
  kw?: string
}

export const LEDGER_RECORDS = reactive<BaseOperatingLedgerRecord[]>([])
export const LEDGER_SUMMARY = reactive<BaseOperatingLedgerSummary>({
  internalSettlementTotal: '0.00',
  payrollSealedTotal: '0.00',
  payrollPaidBatchTotal: '0.00',
  payableApprovedTotal: '0.00',
  netPaidTotal: '0.00',
  filingTotal: '0.00',
  adjustmentTotal: '0.00',
  recordCount: 0,
})
export const OPERATING_ADJUSTMENTS = reactive<BaseOperatingAdjustmentRow[]>([])
export const OPERATING_ADJUSTMENT_TOTAL = reactive({ total: '0.00' })

let lastLedgerQuery: BaseOperatingLedgerQuery = {}
let lastAdjQuery: BaseOperatingAdjustmentQuery = {}
const ledgerSeq = reqSeq()
const adjSeq = reqSeq()

const text = (v: unknown): string => (v == null ? '' : String(v))
const num = (v: unknown): number => {
  const n = Number(v)
  return Number.isFinite(n) ? n : 0
}
const nullableNum = (v: unknown): number | null => (v == null || v === '' ? null : num(v))
const optMoney = (v: unknown): string => (v == null || v === '' ? '' : moneyDiff(text(v), 0))

function toAdjustmentRow(raw: Record<string, unknown>): BaseOperatingAdjustmentRow {
  return {
    id: text(raw.id),
    baseId: text(raw.baseId),
    baseName: text(raw.baseName),
    attributionMonth: text(raw.attributionMonth),
    categoryId: text(raw.categoryId),
    categoryName: text(raw.categoryName),
    amount: moneyDiff(text(raw.amount) || '0', 0),
    reason: text(raw.reason),
    operatorId: text(raw.operatorId),
    operatorName: text(raw.operatorName),
    createdAt: text(raw.createdAt),
  }
}

function toLedgerRecord(raw: Record<string, unknown>): BaseOperatingLedgerRecord {
  return {
    recordKey: text(raw.recordKey),
    recordType: text(raw.recordType) as LedgerRecordType,
    recordTypeText: text(raw.recordTypeText),
    sourceId: text(raw.sourceId),
    baseId: text(raw.baseId),
    baseName: text(raw.baseName),
    attributionMonth: text(raw.attributionMonth),
    categoryId: text(raw.categoryId),
    categoryName: text(raw.categoryName),
    code: text(raw.code),
    title: text(raw.title),
    amount: moneyDiff(text(raw.amount) || '0', 0),
    netPaid: optMoney(raw.netPaid),
    diffAmount: optMoney(raw.diffAmount),
    status: text(raw.status),
    statusText: text(raw.statusText),
    headcount: nullableNum(raw.headcount),
    grossTotal: optMoney(raw.grossTotal),
    taxTotal: optMoney(raw.taxTotal),
    sealVersion: nullableNum(raw.sealVersion),
    payDate: text(raw.payDate),
    projectCode: text(raw.projectCode),
    needPayment: raw.needPayment == null ? null : raw.needPayment === true,
    voided: raw.voided === true,
    followUpStopped: raw.followUpStopped == null ? null : raw.followUpStopped === true,
    operatorName: text(raw.operatorName),
    occurredAt: text(raw.occurredAt),
    remark: text(raw.remark),
  }
}

function resetSummary(): void {
  LEDGER_SUMMARY.internalSettlementTotal = '0.00'
  LEDGER_SUMMARY.payrollSealedTotal = '0.00'
  LEDGER_SUMMARY.payrollPaidBatchTotal = '0.00'
  LEDGER_SUMMARY.payableApprovedTotal = '0.00'
  LEDGER_SUMMARY.netPaidTotal = '0.00'
  LEDGER_SUMMARY.filingTotal = '0.00'
  LEDGER_SUMMARY.adjustmentTotal = '0.00'
  LEDGER_SUMMARY.recordCount = 0
}

function buildLedgerQs(query: BaseOperatingLedgerQuery): string {
  const qs = new URLSearchParams()
  if (query.baseId?.trim()) qs.set('baseId', query.baseId.trim())
  if (query.month?.trim()) qs.set('month', query.month.trim())
  if (query.categoryId?.trim()) qs.set('categoryId', query.categoryId.trim())
  if (query.status?.trim()) qs.set('status', query.status.trim())
  if (query.hasDiff === 'true' || query.hasDiff === 'false') qs.set('hasDiff', query.hasDiff)
  if (query.recordType?.trim()) qs.set('recordType', query.recordType.trim())
  if (query.kw?.trim()) qs.set('kw', query.kw.trim())
  return qs.toString()
}

interface LedgerReadShell {
  rows: Record<string, unknown>[]
  summary?: Record<string, unknown>
}

interface AdjustmentReadShell {
  rows: Record<string, unknown>[]
  adjustmentTotal?: string
}

export async function loadOperatingLedger(query: BaseOperatingLedgerQuery = {}): Promise<void> {
  assertApiOn(BASE_OPERATING_API_ON, '基地经营', '加载经营台账')
  lastLedgerQuery = { ...query }
  const seq = ledgerSeq.next()
  try {
    const qs = buildLedgerQs(query)
    const env = await get<Envelope<LedgerReadShell>>(`/base-operating/ledger${qs ? `?${qs}` : ''}`)
    if (!ledgerSeq.isLatest(seq)) return
    const data = unwrap(env, '加载经营台账')
    const rows = Array.isArray(data.rows) ? data.rows.map(toLedgerRecord) : []
    LEDGER_RECORDS.splice(0, LEDGER_RECORDS.length, ...rows)
    const s = data.summary ?? {}
    LEDGER_SUMMARY.internalSettlementTotal = moneyDiff(text(s.internalSettlementTotal) || '0', 0)
    LEDGER_SUMMARY.payrollSealedTotal = moneyDiff(text(s.payrollSealedTotal) || '0', 0)
    LEDGER_SUMMARY.payrollPaidBatchTotal = moneyDiff(text(s.payrollPaidBatchTotal) || '0', 0)
    LEDGER_SUMMARY.payableApprovedTotal = moneyDiff(text(s.payableApprovedTotal) || '0', 0)
    LEDGER_SUMMARY.netPaidTotal = moneyDiff(text(s.netPaidTotal) || '0', 0)
    LEDGER_SUMMARY.filingTotal = moneyDiff(text(s.filingTotal) || '0', 0)
    LEDGER_SUMMARY.adjustmentTotal = moneyDiff(text(s.adjustmentTotal) || '0', 0)
    LEDGER_SUMMARY.recordCount = num(s.recordCount)
    delete BOOT_ERRORS[BASE_OPERATING_LEDGER_BOOT_TAG]
  } catch (err) {
    if (!ledgerSeq.isLatest(seq)) return
    LEDGER_RECORDS.splice(0, LEDGER_RECORDS.length)
    resetSummary()
    BOOT_ERRORS[BASE_OPERATING_LEDGER_BOOT_TAG] = bootErrorText(err)
    throw err
  }
}

export async function exportOperatingLedger(query: BaseOperatingLedgerQuery = {}): Promise<number> {
  assertApiOn(BASE_OPERATING_API_ON, '基地经营', '导出经营台账')
  const payload = {
    baseId: query.baseId?.trim() ? Number(query.baseId.trim()) : null,
    month: query.month?.trim() || null,
    categoryId: query.categoryId?.trim() ? Number(query.categoryId.trim()) : null,
    status: query.status?.trim() || null,
    hasDiff: query.hasDiff === 'true' ? true : query.hasDiff === 'false' ? false : null,
    recordType: query.recordType?.trim() || null,
    kw: query.kw?.trim() || null,
  }
  const res = unwrap(
    await post<Envelope<Record<string, unknown>>>('/base-operating/ledger/export', payload),
    '导出经营台账',
  )
  const csvText = text(res.csvText)
  if (!csvText) throw new Error('经营台账导出内容为空')
  downloadBlob('基地经营台账.csv', new Blob([csvText], { type: 'text/csv;charset=utf-8' }))
  return num(res.rowCount)
}

export async function loadOperatingAdjustments(query: BaseOperatingAdjustmentQuery = {}): Promise<void> {
  assertApiOn(BASE_OPERATING_API_ON, '基地经营', '加载经营微调记录')
  lastAdjQuery = { ...query }
  const seq = adjSeq.next()
  try {
    const qs = new URLSearchParams()
    if (query.baseId?.trim()) qs.set('baseId', query.baseId.trim())
    if (query.month?.trim()) qs.set('month', query.month.trim())
    if (query.categoryId?.trim()) qs.set('categoryId', query.categoryId.trim())
    if (query.kw?.trim()) qs.set('kw', query.kw.trim())
    const suffix = qs.toString() ? `?${qs.toString()}` : ''
    const env = await get<Envelope<AdjustmentReadShell>>(`/base-operating/adjustment/list${suffix}`)
    if (!adjSeq.isLatest(seq)) return
    const data = unwrap(env, '加载经营微调记录')
    const rows = Array.isArray(data.rows) ? data.rows.map(toAdjustmentRow) : []
    OPERATING_ADJUSTMENTS.splice(0, OPERATING_ADJUSTMENTS.length, ...rows)
    OPERATING_ADJUSTMENT_TOTAL.total = moneyDiff(text(data.adjustmentTotal) || '0', 0)
    delete BOOT_ERRORS[BASE_OPERATING_LEDGER_BOOT_TAG]
  } catch (err) {
    if (!adjSeq.isLatest(seq)) return
    OPERATING_ADJUSTMENTS.splice(0, OPERATING_ADJUSTMENTS.length)
    OPERATING_ADJUSTMENT_TOTAL.total = '0.00'
    BOOT_ERRORS[BASE_OPERATING_LEDGER_BOOT_TAG] = bootErrorText(err)
    throw err
  }
}

export async function createOperatingAdjustment(payload: {
  baseId: string
  attributionMonth: string
  categoryId: string
  amount: string
  reason: string
}): Promise<BaseOperatingAdjustmentRow> {
  assertApiOn(BASE_OPERATING_API_ON, '基地经营', '追加经营微调')
  const env = await post<Envelope<Record<string, unknown>>>('/base-operating/adjustment/create', {
    baseId: Number(payload.baseId),
    attributionMonth: payload.attributionMonth.trim(),
    categoryId: Number(payload.categoryId),
    amount: payload.amount.trim(),
    reason: payload.reason.trim(),
  })
  const created = toAdjustmentRow(unwrap(env, '追加经营微调'))
  await Promise.all([
    loadOperatingAdjustments(lastAdjQuery).catch(() => {}),
    loadOperatingLedger(lastLedgerQuery).catch(() => {}),
  ])
  return created
}

export function ledgerRecordTone(row: BaseOperatingLedgerRecord): 'up' | 'warn' | 'down' | 'mute' {
  if (row.voided) return 'down'
  if (row.recordType === 'INTERNAL_SETTLE') {
    return row.status === 'UNSETTLED' ? 'mute' : 'up'
  }
  if (row.recordType === 'PAYROLL_SEALED') return 'up'
  if (row.recordType === 'PAYROLL_PAY_BATCH') {
    return row.status === '3' ? 'up' : row.status === '4' ? 'down' : 'warn'
  }
  if (row.recordType === 'EXPENSE_PAYABLE') {
    return row.statusText === '已对平' ? 'up' : 'warn'
  }
  return 'mute'
}
