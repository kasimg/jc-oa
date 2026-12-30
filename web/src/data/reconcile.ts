// 项目月度对账台账与来源下钻数据层 (reconcile ticket 08):
// 读 GET /api/reconcileLedger (读键 reconcileLedger, 项目×自然月合并), GET /api/reconcileLedgerDetail
// (同读键下钻), GET /api/reconcileEntitySummary (读键 reconcileEntitySummary, 开票/打款主体独立汇总).
// 服务端已过权限点/数据范围/字段脱敏; 壳 {rows, hiddenColumns}; 行字段被 HIDE 时整键不发。
// mock 轨零网络、初始空; 失败挂 BOOT_ERRORS 由页面警示条重试; 并发查询 reqSeq 只认最后一次.
import { reactive } from 'vue'
import { fetchBlob, get } from '@/api/http'
import {
  BOOT_ERRORS, assertApiOn, bootErrorText, listOf, logHydrate, objOf, str, stringsOf,
  unwrap, type Envelope,
} from '@/data/helpers'
import { timelineRowOf, type TimelineRow, type TimelineSourceDoc } from '@/data/bizTimeline'
import { domainOn } from '@/utils/apiDomains'
import { downloadBlob } from '@/utils/csv'
import { todayText } from '@/utils/format'
import { reqSeq } from '@/utils/reqSeq'

export const RECONCILE_API_ON: boolean = domainOn('reconcileLedger')

const BOOT_TAG = 'reconcile'
const DETAIL_TAG = 'reconcileDetail'
const SUMMARY_TAG = 'reconcileSummary'
const SUPPLIER_TAG = 'reconcileSuppliers'

/** 看板展示单位: 元 / 万元 (仅展示换算, 原始入账金额不变) */
export type ReconcileUnit = 'yuan' | 'wan'

/** 供应商×打款主体汇总行 (GET /api/settleSupplierBalances; 实际未付余额及三组成只在供应商维度) */
export interface ReconcileSupplierBalance {
  sup: string
  supplierName: string
  payer: string
  from: string
  to: string
  settledTotal: string | null
  paidInPeriod: string | null
  billUnpaidBalance: string | null
  unbilledSettled: string | null
  formedUnpaid: string | null
  partialRemaining: string | null
  actualUnpaidBalance: string | null
}

export interface ReconcileFilters {
  from: string
  to: string
  month: string
  project: string
  customer: string
  industry: string
  tag: string
  owner: string
  invoicingEntity: string
  payerEntity: string
  /** 经营看板下钻透传筛选 (对账看板页面不设置; 空不落键) */
  supplier?: string
  accountingState?: string
}

export const EMPTY_RECONCILE_FILTERS: ReconcileFilters = {
  from: '',
  to: '',
  month: '',
  project: '',
  customer: '',
  industry: '',
  tag: '',
  owner: '',
  invoicingEntity: '',
  payerEntity: '',
}

export interface ReconcileRow {
  month: string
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
  customerSettled: boolean
  customerSettlementState: string
  projectReceivable: string | null
  ourInvoiced: string | null
  customerReceived: string | null
  supplierPayable: string | null
  pendingTotal: string | null
  supplierPaid: string | null
  customerSettleMinusPaid: string | null
  receivedMinusPaid: string | null
  dualDiff: string | null
  otherPayable: string | null
  projectPayable: string | null
  internalBaseCost: string | null
  projectBalance: string | null
  projectUnsettled: string | null
}

interface SettlementSnapshot {
  customerName?: string
  customerShort?: string
  industry?: string
  owner?: string
  owners?: string[]
  tags?: string[]
  pm?: string
}

interface SettlementLine {
  type?: string
  unit?: string
  stage?: string
  queue?: string
  pricingRemark?: string
  qty?: string
  price?: string
  effectiveAmount?: string
  coef?: number | null
  bonus?: string
  finalAmount?: string
  calc?: Record<string, unknown> | null
  note?: string
}

interface SettlementPeriod {
  id?: string
  attributionMonth?: string
  startOn?: string
  endOn?: string
  amount?: string
  lineCount?: number
  legacy?: boolean
  needsVerify?: boolean
  pendingVerify?: string[]
  snapshot?: SettlementSnapshot | null
  lines?: SettlementLine[]
  version?: number
  createdAt?: string
  updatedAt?: string
}

export interface SettlementView {
  settled?: boolean
  state?: string
  needsVerify?: boolean
  pendingVerify?: string[]
  total?: string
  periods?: SettlementPeriod[]
}

interface InvoiceLinkItem {
  settleId?: string
  attributionMonth?: string
  startOn?: string
  endOn?: string
  linkAmount?: string
  settleAmount?: string
}

export interface InvoiceItem {
  id?: string
  no?: string
  invoiceType?: string
  issuedOn?: string
  amountIncl?: string
  amountExcl?: string
  taxAmount?: string
  taxRate?: string
  payState?: string
  sellerName?: string
  sellerTaxId?: string
  buyerName?: string
  buyerTaxId?: string
  linkStatus?: string
  linkedAmount?: string
  version?: number
  links?: InvoiceLinkItem[]
  receivableId?: string
  receivableCode?: string
  receivableState?: string
  receivableAmount?: string
  receivedOn?: string
  source?: TimelineSourceDoc | null
}

export interface InvoicesView {
  count?: number
  total?: string
  invoicingEntityCount?: string
  items?: InvoiceItem[]
}

export interface ReceivableItem {
  id?: string
  code?: string
  customer?: string
  customerShort?: string
  invoiceNo?: string
  amount?: string
  state?: string
  dueOn?: string
  receivedOn?: string
  remark?: string
}

export interface ReceiptItem {
  id?: string
  receivableId?: string
  receivableCode?: string
  amount?: string
  receivedOn?: string
  receivedMonth?: string
  batchId?: string
  source?: string
  operatorName?: string
  operatedAt?: string
  legacy?: boolean
  verifyStatus?: string
}

export interface ReceivablesView {
  items?: ReceivableItem[]
  receipts?: ReceiptItem[]
  unattributedReceipts?: ReceiptItem[]
}

interface ApplyLineView {
  type?: string
  unit?: string
  stage?: string
  queue?: string
  pricingRemark?: string
  qty?: string
  price?: string
  effectiveAmount?: string
  coef?: number | null
  bonus?: string
  finalAmount?: string
  calc?: Record<string, unknown> | null
  priceEdited?: boolean
  amountEdited?: boolean
  note?: string
}

export interface ApplyView {
  id?: string
  sup?: string
  supplierName?: string
  payer?: string
  period?: string
  state?: string
  amount?: string
  lines?: ApplyLineView[]
}

export interface PaymentView {
  id?: number | null
  date?: string
  amount?: string
  reversed?: boolean
  reversedPaymentId?: number | null
  note?: string
  who?: string
}

export interface PaidDetailView {
  bill?: string
  billState?: string
  sup?: string
  supplierName?: string
  payer?: string
  proj?: string
  apply?: string
  amount?: string
  paidDate?: string
  paidMonth?: string
  paidDateStatus?: string
  payments?: PaymentView[]
}

export interface UnsettledDetailView {
  apply?: string
  sup?: string
  supplierName?: string
  payer?: string
  period?: string
  amount?: string
  bill?: string
  billState?: string
  paidDateStatus?: string
}

export interface BillItem {
  id?: string
  state?: string
  amount?: string
  paidAsOf?: string
  unpaidBalance?: string
  payMonth?: string
  payer?: string
  periods?: string[]
  paidDate?: string
  paidMonth?: string
  paidDateStatus?: string
  payments?: PaymentView[]
}

export interface SupplierView {
  applies?: ApplyView[]
  paidDetails?: PaidDetailView[]
  unsettledDetails?: UnsettledDetailView[]
  bills?: BillItem[]
}

interface InternalBaseItem {
  id: string
  baseId: string
  baseName: string
  month: string
  activeLineCount: number
  amount: string
}

interface ReconcileDetail {
  month: string
  proj: string
  projectName: string
  row: ReconcileRow
  customerVisible: boolean
  settlement: SettlementView | null
  invoices: InvoicesView | null
  receivables: ReceivablesView | null
  supplier: SupplierView
  internalBaseSettlements: InternalBaseItem[]
  timeline: TimelineRow[]
}

interface InvoicingEntitySummary {
  entity: string
  taxId: string
  invoiceCount: number
  invoiceAmount: string
  linkedAmount: string
  receivableAmount: string
  receivedAmount: string
}

interface PayerEntitySummary {
  payer: string
  settledApplyCount: number
  settledApplyAmount: string
  pendingApplyAmount: string
  billCount: number
  billAmount: string
  paidInPeriod: string
  paidOffAmount: string
  billUnpaidBalance: string
}

interface ReconcileSummary {
  from: string
  to: string
  byInvoicingEntity: InvoicingEntitySummary[]
  byPayerEntity: PayerEntitySummary[]
}

export const RECONCILE_ROWS = reactive<ReconcileRow[]>([])
export const RECONCILE_SUPPLIERS = reactive<ReconcileSupplierBalance[]>([])
/** 供应商汇总无权查看标记 (服务端读键整键不发 rows=null) */
export const RECONCILE_SUPPLIERS_STATE = reactive({ denied: false })
interface ReconcileHidden {
  ledger: string[]
  detail: string[]
  summary: string[]
  suppliers: string[]
}

export const RECONCILE_HIDDEN: ReconcileHidden = reactive<ReconcileHidden>({
  ledger: [],
  detail: [],
  summary: [],
  suppliers: [],
})
export const RECONCILE_DETAIL = reactive<{ value: ReconcileDetail | null }>({ value: null })
export const RECONCILE_SUMMARY = reactive<{ value: ReconcileSummary | null }>({ value: null })

const nullableStr = (v: unknown): string | null => {
  if (v === null || v === undefined || v === '') return null
  return str(v)
}

const num = (v: unknown): number => {
  const n = Number(v)
  return Number.isFinite(n) ? n : 0
}

const modelOf = <T,>(v: unknown, fallback: T): T =>
  (objOf(v) ? v as unknown as T : fallback)

function hiddenOf(raw: unknown, key: string): string[] {
  const map = objOf(raw)
  return map ? stringsOf(map[key]) : []
}

/** 后端 ReconcileLedgerRowView → 前端行 (逐键归一; 缺失/隐藏金额保持 null) */
export function reconcileRowOf(raw: Record<string, unknown>): ReconcileRow {
  return {
    month: str(raw.month),
    proj: str(raw.proj),
    projectName: str(raw.projectName),
    customer: str(raw.customer),
    customerName: str(raw.customerName),
    customerShort: str(raw.customerShort),
    industry: str(raw.industry),
    tags: stringsOf(raw.tags),
    owner: str(raw.owner),
    owners: stringsOf(raw.owners),
    pm: str(raw.pm),
    metadataSource: str(raw.metadataSource),
    needsVerify: raw.needsVerify === true,
    pendingVerify: stringsOf(raw.pendingVerify),
    customerSettled: raw.customerSettled === true,
    customerSettlementState: str(raw.customerSettlementState),
    projectReceivable: nullableStr(raw.projectReceivable),
    ourInvoiced: nullableStr(raw.ourInvoiced),
    customerReceived: nullableStr(raw.customerReceived),
    supplierPayable: nullableStr(raw.supplierPayable),
    pendingTotal: nullableStr(raw.pendingTotal),
    supplierPaid: nullableStr(raw.supplierPaid),
    customerSettleMinusPaid: nullableStr(raw.customerSettleMinusPaid),
    receivedMinusPaid: nullableStr(raw.receivedMinusPaid),
    dualDiff: nullableStr(raw.dualDiff),
    otherPayable: nullableStr(raw.otherPayable),
    projectPayable: nullableStr(raw.projectPayable),
    internalBaseCost: nullableStr(raw.internalBaseCost),
    projectBalance: nullableStr(raw.projectBalance),
    projectUnsettled: nullableStr(raw.projectUnsettled),
  }
}

const EMPTY_SUPPLIER: SupplierView = { applies: [], paidDetails: [], unsettledDetails: [], bills: [] }

/** 后端 ReconcileLedgerDetailView → 前端下钻详情 */
export function reconcileDetailOf(raw: Record<string, unknown>): ReconcileDetail {
  return {
    month: str(raw.month),
    proj: str(raw.proj),
    projectName: str(raw.projectName),
    row: reconcileRowOf(objOf(raw.row) ?? {}),
    customerVisible: raw.customerVisible === true,
    settlement: modelOf<SettlementView | null>(raw.settlement, null),
    invoices: modelOf<InvoicesView | null>(raw.invoices, null),
    receivables: modelOf<ReceivablesView | null>(raw.receivables, null),
    supplier: modelOf<SupplierView>(raw.supplier, EMPTY_SUPPLIER),
    internalBaseSettlements: listOf<Record<string, unknown>>(raw.internalBaseSettlements).map((r) => ({
      id: str(r.id),
      baseId: str(r.baseId),
      baseName: str(r.baseName),
      month: str(r.month),
      activeLineCount: num(r.activeLineCount),
      amount: str(r.amount),
    })),
    timeline: listOf<unknown>(raw.timeline).flatMap((item) => {
      const obj = objOf(item)
      return obj ? [timelineRowOf(obj)] : []
    }),
  }
}

/** 后端 ReconcileEntitySummaryView → 前端主体汇总 */
export function reconcileSummaryOf(raw: Record<string, unknown>): ReconcileSummary {
  const invoicing = listOf<Record<string, unknown>>(raw.byInvoicingEntity).map((r) => ({
    entity: str(r.entity),
    taxId: str(r.taxId),
    invoiceCount: num(r.invoiceCount),
    invoiceAmount: str(r.invoiceAmount),
    linkedAmount: str(r.linkedAmount),
    receivableAmount: str(r.receivableAmount),
    receivedAmount: str(r.receivedAmount),
  }))
  const payers = listOf<Record<string, unknown>>(raw.byPayerEntity).map((r) => ({
    payer: str(r.payer),
    settledApplyCount: num(r.settledApplyCount),
    settledApplyAmount: str(r.settledApplyAmount),
    pendingApplyAmount: str(r.pendingApplyAmount),
    billCount: num(r.billCount),
    billAmount: str(r.billAmount),
    paidInPeriod: str(r.paidInPeriod),
    paidOffAmount: str(r.paidOffAmount),
    billUnpaidBalance: str(r.billUnpaidBalance),
  }))
  return { from: str(raw.from), to: str(raw.to), byInvoicingEntity: invoicing, byPayerEntity: payers }
}

const FILTER_KEYS = ['from', 'to', 'month', 'project', 'customer', 'industry', 'tag',
  'owner', 'invoicingEntity', 'payerEntity', 'supplier', 'accountingState'] as const

/** 供应商汇总只吃期间/项目/客户 */
const SUPPLIER_FILTER_KEYS = ['from', 'to', 'month', 'project', 'customer', 'supplier'] as const

/** 筛选条件 → URL 查询串 (空条件不落键; 中文字面量由 URLSearchParams 编码) */
export function reconcileQueryString(filters: Partial<ReconcileFilters> = {}): string {
  const qs = new URLSearchParams()
  for (const key of FILTER_KEYS) {
    const v = (filters[key] ?? '').trim()
    if (v) qs.set(key, v)
  }
  const s = qs.toString()
  return s ? `?${s}` : ''
}

export function supplierQueryString(filters: Partial<ReconcileFilters> = {}): string {
  const qs = new URLSearchParams()
  for (const key of SUPPLIER_FILTER_KEYS) {
    const v = (filters[key] ?? '').trim()
    if (v) qs.set(key, v)
  }
  const s = qs.toString()
  return s ? `?${s}` : ''
}

/** 后端 SettleSupplierBalanceView → 前端供应商汇总行 (缺失/隐藏金额保持 null) */
export function reconcileSupplierOf(raw: Record<string, unknown>): ReconcileSupplierBalance {
  return {
    sup: str(raw.sup),
    supplierName: str(raw.supplierName),
    payer: str(raw.payer),
    from: str(raw.from),
    to: str(raw.to),
    settledTotal: nullableStr(raw.settledTotal),
    paidInPeriod: nullableStr(raw.paidInPeriod),
    billUnpaidBalance: nullableStr(raw.billUnpaidBalance),
    unbilledSettled: nullableStr(raw.unbilledSettled),
    formedUnpaid: nullableStr(raw.formedUnpaid),
    partialRemaining: nullableStr(raw.partialRemaining),
    actualUnpaidBalance: nullableStr(raw.actualUnpaidBalance),
  }
}

interface Shell {
  rows?: Record<string, unknown>[] | Record<string, unknown> | null
  hiddenColumns?: Record<string, string[]>
}

const ledgerSeq = reqSeq()
const detailSeq = reqSeq()
const summarySeq = reqSeq()
const supplierSeq = reqSeq()

/** 按当前筛选拉台账行 (真轨才发请求; 失败挂 BOOT_ERRORS, 不抛; 晚到响应丢弃) */
export async function loadReconcile(filters: Partial<ReconcileFilters> = {}): Promise<void> {
  if (!RECONCILE_API_ON) return
  const seq = ledgerSeq.next()
  try {
    const shell = unwrap(await get<Envelope<Shell>>(
      `/reconcileLedger${reconcileQueryString(filters)}`), '读取项目月度对账台账')
    if (!ledgerSeq.isLatest(seq)) return
    delete BOOT_ERRORS[BOOT_TAG]
    RECONCILE_HIDDEN.ledger = hiddenOf(shell.hiddenColumns, 'reconcileLedger')
    if (!Array.isArray(shell.rows)) return
    RECONCILE_ROWS.splice(0, RECONCILE_ROWS.length,
      ...shell.rows.map((r) => reconcileRowOf(r)))
  } catch (e) {
    if (!ledgerSeq.isLatest(seq)) return
    BOOT_ERRORS[BOOT_TAG] = bootErrorText(e)
    logHydrate(BOOT_TAG, e)
  }
}

/** 拉单行下钻详情; 失败挂 BOOT_ERRORS, 清空详情避免展示旧月 */
export async function loadReconcileDetail(project: string, month: string): Promise<void> {
  if (!RECONCILE_API_ON) return
  const seq = detailSeq.next()
  const qs = new URLSearchParams({ project: project.trim(), month: month.trim() })
  try {
    const shell = unwrap(await get<Envelope<Shell>>(
      `/reconcileLedgerDetail?${qs.toString()}`), '读取项目月度对账下钻')
    if (!detailSeq.isLatest(seq)) return
    delete BOOT_ERRORS[DETAIL_TAG]
    RECONCILE_HIDDEN.detail = hiddenOf(shell.hiddenColumns, 'reconcileLedger')
    const rows = Array.isArray(shell.rows) ? shell.rows : []
    RECONCILE_DETAIL.value = rows.length > 0 ? reconcileDetailOf(rows[0]!) : null
  } catch (e) {
    if (!detailSeq.isLatest(seq)) return
    RECONCILE_DETAIL.value = null
    BOOT_ERRORS[DETAIL_TAG] = bootErrorText(e)
    logHydrate(DETAIL_TAG, e)
  }
}

/** 拉开票主体/打款主体独立汇总 (与台账同筛选条件) */
export async function loadReconcileSummary(filters: Partial<ReconcileFilters> = {}): Promise<void> {
  if (!RECONCILE_API_ON) return
  const seq = summarySeq.next()
  try {
    const shell = unwrap(await get<Envelope<Shell>>(
      `/reconcileEntitySummary${reconcileQueryString(filters)}`), '读取开票打款主体汇总')
    if (!summarySeq.isLatest(seq)) return
    delete BOOT_ERRORS[SUMMARY_TAG]
    RECONCILE_HIDDEN.summary = hiddenOf(shell.hiddenColumns, 'reconcileEntitySummary')
    const raw = objOf(shell.rows)
    if (!raw) return
    RECONCILE_SUMMARY.value = reconcileSummaryOf(raw)
  } catch (e) {
    if (!summarySeq.isLatest(seq)) return
    BOOT_ERRORS[SUMMARY_TAG] = bootErrorText(e)
    logHydrate(SUMMARY_TAG, e)
  }
}

/** 拉供应商×打款主体汇总 (实际未付余额及三组成只在供应商维度; 按期间/项目/客户筛选) */
export async function loadReconcileSuppliers(filters: Partial<ReconcileFilters> = {}): Promise<void> {
  if (!RECONCILE_API_ON) return
  const seq = supplierSeq.next()
  try {
    const shell = unwrap(await get<Envelope<Shell>>(
      `/settleSupplierBalances${supplierQueryString(filters)}`), '读取供应商未付余额汇总')
    if (!supplierSeq.isLatest(seq)) return
    delete BOOT_ERRORS[SUPPLIER_TAG]
    RECONCILE_HIDDEN.suppliers = hiddenOf(shell.hiddenColumns, 'settleSupplierBalances')
    if (shell.rows === null) {
      RECONCILE_SUPPLIERS_STATE.denied = true
      RECONCILE_SUPPLIERS.splice(0, RECONCILE_SUPPLIERS.length)
      return
    }
    RECONCILE_SUPPLIERS_STATE.denied = false
    if (!Array.isArray(shell.rows)) return
    RECONCILE_SUPPLIERS.splice(0, RECONCILE_SUPPLIERS.length,
      ...shell.rows.map((r) => reconcileSupplierOf(r)))
  } catch (e) {
    if (!supplierSeq.isLatest(seq)) return
    BOOT_ERRORS[SUPPLIER_TAG] = bootErrorText(e)
    logHydrate(SUPPLIER_TAG, e)
  }
}

/** 导出当前筛选结果 (同口径 xlsx, 服务端权限/范围/脱敏现裁; 文件名与 Content-Disposition 同名) */
export async function exportReconcileXlsx(
  filters: Partial<ReconcileFilters> & { colFilters?: string; sortKey?: string; sortDir?: string } = {},
): Promise<string> {
  assertApiOn(RECONCILE_API_ON, '对账看板', '导出当前筛选结果')
  const body: Record<string, string> = {}
  for (const key of FILTER_KEYS) {
    const v = (filters[key] ?? '').trim()
    if (v) body[key] = v
  }
  if (filters.colFilters) body.colFilters = filters.colFilters
  if (filters.sortKey) body.sortKey = filters.sortKey
  if (filters.sortDir) body.sortDir = filters.sortDir
  const name = `对账看板_${todayText()}.xlsx`
  downloadBlob(name, await fetchBlob('/reconcile/export', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(body),
  }))
  return name
}
