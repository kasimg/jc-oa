// 单基地支出数据层 (V469 ticket 10):
//   GET  /api/base-operating/expense/categories -> 基地支出分类字典（预设 8 项不含自营工资）
//   POST /api/base-operating/expense/category/save|toggle|delete -> 维护分类（已引用禁物理删）
//   GET  /api/base-operating/expense/list       -> 单基地支出列表（需付款与仅备案分列汇总）
//   GET  /api/base-operating/expense/detail     -> 支出详情、操作留痕与复制重提快照
//   POST /api/base-operating/expense/filing/create|update|void -> 仅备案直录增/改/软作废
// 严守真轨 fail-closed：不回落 mock 种子，写后 data 层自闭环刷新。
import { reactive } from 'vue'
import { get, post } from '@/api/http'
import type { AttachFile } from '@/biz/attach'
import { moneyDiff } from '@/biz/money'
import { BOOT_ERRORS, assertApiOn, bootErrorText, unwrap, unwrapVoid } from '@/data/helpers'
import type { Envelope } from '@/data/helpers'
import { syncSystemFromApi } from '@/data/system'
import { domainOn } from '@/utils/apiDomains'
import { csvTable, type CsvCol } from '@/utils/csv'
import { moneyText } from '@/utils/format'
import { reqSeq } from '@/utils/reqSeq'

export const BASE_OPERATING_API_ON: boolean = domainOn('baseOperating')
export const BASE_OPERATING_EXPENSE_BOOT_TAG = 'baseOperatingExpense'
export const BASE_OPERATING_EXPENSE_AP_BOOT_TAG = 'baseOperatingExpenseApTodo'
export const BASE_EXPENSE_APPROVAL_FORM_TYPE = 2140

export const BASE_EXPENSE_PAYMENT_STATES = {
  unpaid: '待付款',
  underpaid: '少付',
  overpaid: '多付',
  settled: '已对平',
} as const

export function baseExpensePaymentTone(status: string): 'up' | 'warn' | 'mute' {
  if (status === BASE_EXPENSE_PAYMENT_STATES.settled) return 'up'
  if (
    status === BASE_EXPENSE_PAYMENT_STATES.unpaid
    || status === BASE_EXPENSE_PAYMENT_STATES.underpaid
    || status === BASE_EXPENSE_PAYMENT_STATES.overpaid
  ) {
    return 'warn'
  }
  return 'mute'
}

export interface BaseExpensePaymentRow {
  id: string
  expenseId: string
  baseId: string
  paidOn: string
  amount: string
  payAccount: string
  attachments: AttachFile[]
  remark: string
  serialNo: string
  createdByName: string
  createdAt: string
}

export interface BaseExpenseCategoryRow {
  id: string
  name: string
  sortNum: number
  enabled: boolean
  preset: boolean
  referenced: boolean
}

export interface BaseExpenseLogRow {
  id: string
  action: string
  actionText: string
  operatorName: string
  reason: string
  createdAt: string
  beforeJson: string
  afterJson: string
}

export interface BaseExpenseRow {
  id: string
  code: string
  baseId: string
  baseName: string
  categoryId: string
  categoryName: string
  needPayment: boolean
  modeText: string
  amount: string
  occurredOn: string
  attributionMonth: string
  reason: string
  attachments: AttachFile[]
  approvalFormId: string
  payerEntity: string
  payeeName: string
  payeeBank: string
  payeeAccount: string
  expectedPayDate: string
  applicantName: string
  approvedAt: string
  operatorName: string
  recordedAt: string
  voided: boolean
  voidReason: string
  voidedByName: string
  voidedAt: string
  followUpStopped: boolean
  followUpNote: string
  followUpAt: string
  netPaid: string
  diffAmount: string
  paymentCount: number
  paymentStatus: string
  inTodo: boolean
}

export interface BaseExpenseDetail extends BaseExpenseRow {
  frozen: boolean
  payments: BaseExpensePaymentRow[]
  logs: BaseExpenseLogRow[]
}

export interface BaseExpenseQuery {
  baseId: string
  month?: string
  categoryId?: string
  needPayment?: string
  voided?: string
  hasDiff?: string
  kw?: string
}

export interface BaseExpenseApTodoQuery {
  baseId?: string
  month?: string
  categoryId?: string
  paymentStatus?: string
  hasDiff?: string
  includeStopped?: boolean
  includeSettled?: boolean
  kw?: string
}

export interface BaseExpenseApprovalDraft {
  baseId: string
  baseName: string
  categoryName: string
  amount: string
  occurredOn: string
  attributionMonth: string
  reason: string
  payerEntity: string
  payeeName: string
  payeeBank: string
  payeeAccount: string
  expectedPayDate: string
  attachments: AttachFile[]
}

export const EXPENSE_CATEGORIES = reactive<BaseExpenseCategoryRow[]>([])
export const OPERATING_EXPENSES = reactive<BaseExpenseRow[]>([])
export const OPERATING_EXPENSE_TOTALS = reactive({
  payableTotal: '0.00',
  filingTotal: '0.00',
  netPaidTotal: '0.00',
})
export const BASE_EXPENSE_AP_TODOS = reactive<BaseExpenseRow[]>([])
export const BASE_EXPENSE_AP_TOTALS = reactive({
  approvedTotal: '0.00',
  netPaidTotal: '0.00',
  diffTotal: '0.00',
  activeTodoCount: 0,
})

let lastQuery: BaseExpenseQuery = { baseId: '' }
let lastApQuery: BaseExpenseApTodoQuery = {}
const categorySeq = reqSeq()
const expenseSeq = reqSeq()
const apTodoSeq = reqSeq()

const text = (v: unknown): string => (v == null ? '' : String(v))
const num = (v: unknown): number => {
  const n = Number(v)
  return Number.isFinite(n) ? n : 0
}

function toAttachList(raw: unknown): AttachFile[] {
  if (!Array.isArray(raw)) return []
  return raw.map((item, idx) => {
    const m = (item ?? {}) as Record<string, unknown>
    return {
      id: text(m.id) || `att-${idx}`,
      name: text(m.name),
      size: num(m.size),
      type: text(m.type),
      at: text(m.at),
      by: text(m.by),
      path: text(m.path),
    }
  })
}

function toCategoryRow(raw: Record<string, unknown>): BaseExpenseCategoryRow {
  return {
    id: text(raw.id),
    name: text(raw.name),
    sortNum: num(raw.sortNum),
    enabled: raw.enabled !== false,
    preset: raw.preset === true,
    referenced: raw.referenced === true,
  }
}

function toExpenseRow(raw: Record<string, unknown>): BaseExpenseRow {
  return {
    id: text(raw.id),
    code: text(raw.code),
    baseId: text(raw.baseId),
    baseName: text(raw.baseName),
    categoryId: text(raw.categoryId),
    categoryName: text(raw.categoryName),
    needPayment: raw.needPayment === true,
    modeText: text(raw.modeText),
    amount: moneyDiff(text(raw.amount) || '0', 0),
    occurredOn: text(raw.occurredOn),
    attributionMonth: text(raw.attributionMonth),
    reason: text(raw.reason),
    attachments: toAttachList(raw.attachments),
    approvalFormId: text(raw.approvalFormId),
    payerEntity: text(raw.payerEntity),
    payeeName: text(raw.payeeName),
    payeeBank: text(raw.payeeBank),
    payeeAccount: text(raw.payeeAccount),
    expectedPayDate: text(raw.expectedPayDate),
    applicantName: text(raw.applicantName),
    approvedAt: text(raw.approvedAt),
    operatorName: text(raw.operatorName),
    recordedAt: text(raw.recordedAt),
    voided: raw.voided === true,
    voidReason: text(raw.voidReason),
    voidedByName: text(raw.voidedByName),
    voidedAt: text(raw.voidedAt),
    followUpStopped: raw.followUpStopped === true,
    followUpNote: text(raw.followUpNote),
    followUpAt: text(raw.followUpAt),
    netPaid: moneyDiff(text(raw.netPaid) || '0', 0),
    diffAmount: moneyDiff(text(raw.diffAmount) || '0', 0),
    paymentCount: num(raw.paymentCount),
    paymentStatus: text(raw.paymentStatus),
    inTodo: raw.inTodo === true,
  }
}

function toPaymentRow(raw: Record<string, unknown>): BaseExpensePaymentRow {
  return {
    id: text(raw.id),
    expenseId: text(raw.expenseId),
    baseId: text(raw.baseId),
    paidOn: text(raw.paidOn),
    amount: moneyDiff(text(raw.amount) || '0', 0),
    payAccount: text(raw.payAccount),
    attachments: toAttachList(raw.attachments),
    remark: text(raw.remark),
    serialNo: text(raw.serialNo),
    createdByName: text(raw.createdByName),
    createdAt: text(raw.createdAt),
  }
}

function toExpenseDetail(raw: Record<string, unknown>): BaseExpenseDetail {
  const paymentsRaw = Array.isArray(raw.payments) ? raw.payments : []
  const logsRaw = Array.isArray(raw.logs) ? raw.logs : []
  return {
    ...toExpenseRow(raw),
    frozen: raw.frozen === true,
    payments: paymentsRaw.map((p) => toPaymentRow((p ?? {}) as Record<string, unknown>)),
    logs: logsRaw.map((l) => {
      const m = (l ?? {}) as Record<string, unknown>
      return {
        id: text(m.id),
        action: text(m.action),
        actionText: text(m.actionText),
        operatorName: text(m.operatorName),
        reason: text(m.reason),
        createdAt: text(m.createdAt),
        beforeJson: text(m.beforeJson),
        afterJson: text(m.afterJson),
      }
    }),
  }
}

interface ReadShell {
  rows: Record<string, unknown>[]
  payableTotal?: string
  filingTotal?: string
  netPaidTotal?: string
  approvedTotal?: string
  diffTotal?: string
  activeTodoCount?: number
}

export async function loadExpenseCategories(includeDisabled = true): Promise<void> {
  assertApiOn(BASE_OPERATING_API_ON, '基地经营', '加载支出分类')
  const seq = categorySeq.next()
  try {
    const env = await get<Envelope<ReadShell>>(
      `/base-operating/expense/categories?includeDisabled=${includeDisabled ? 'true' : 'false'}`,
    )
    if (!categorySeq.isLatest(seq)) return
    const data = unwrap(env, '加载支出分类')
    const rows = Array.isArray(data.rows) ? data.rows.map(toCategoryRow) : []
    EXPENSE_CATEGORIES.splice(0, EXPENSE_CATEGORIES.length, ...rows)
    delete BOOT_ERRORS[BASE_OPERATING_EXPENSE_BOOT_TAG]
  } catch (err) {
    if (!categorySeq.isLatest(seq)) return
    EXPENSE_CATEGORIES.splice(0, EXPENSE_CATEGORIES.length)
    BOOT_ERRORS[BASE_OPERATING_EXPENSE_BOOT_TAG] = bootErrorText(err)
    throw err
  }
}

async function refreshCategoriesAndSystem(): Promise<void> {
  await loadExpenseCategories(true)
  void syncSystemFromApi().catch(() => {})
}

export async function saveExpenseCategory(payload: {
  id?: string
  name: string
  sortNum?: number
}): Promise<BaseExpenseCategoryRow> {
  assertApiOn(BASE_OPERATING_API_ON, '基地经营', '保存支出分类')
  const env = await post<Envelope<Record<string, unknown>>>('/base-operating/expense/category/save', {
    id: payload.id ? Number(payload.id) : null,
    name: payload.name.trim(),
    sortNum: payload.sortNum ?? 90,
  })
  const saved = toCategoryRow(unwrap(env, '保存支出分类'))
  await refreshCategoriesAndSystem()
  return saved
}

export async function toggleExpenseCategory(id: string, enabled: boolean): Promise<BaseExpenseCategoryRow> {
  assertApiOn(BASE_OPERATING_API_ON, '基地经营', '启停支出分类')
  const env = await post<Envelope<Record<string, unknown>>>('/base-operating/expense/category/toggle', {
    id: Number(id),
    enabled,
  })
  const saved = toCategoryRow(unwrap(env, '启停支出分类'))
  await refreshCategoriesAndSystem()
  return saved
}

export async function deleteExpenseCategory(id: string): Promise<void> {
  assertApiOn(BASE_OPERATING_API_ON, '基地经营', '删除支出分类')
  unwrapVoid(await post<Envelope<unknown>>('/base-operating/expense/category/delete', {
    id: Number(id),
  }), '删除支出分类')
  await refreshCategoriesAndSystem()
}

export async function loadOperatingExpenses(query: BaseExpenseQuery): Promise<void> {
  if (!query.baseId) {
    OPERATING_EXPENSES.splice(0, OPERATING_EXPENSES.length)
    OPERATING_EXPENSE_TOTALS.payableTotal = '0.00'
    OPERATING_EXPENSE_TOTALS.filingTotal = '0.00'
    OPERATING_EXPENSE_TOTALS.netPaidTotal = '0.00'
    throw new Error('请先选择基地')
  }
  assertApiOn(BASE_OPERATING_API_ON, '基地经营', '加载基地支出')
  lastQuery = { ...query }
  const seq = expenseSeq.next()
  try {
    const qs = new URLSearchParams({ baseId: query.baseId })
    if (query.month?.trim()) qs.set('month', query.month.trim())
    if (query.categoryId?.trim()) qs.set('categoryId', query.categoryId.trim())
    if (query.needPayment === 'true' || query.needPayment === 'false') qs.set('needPayment', query.needPayment)
    if (query.voided === 'true' || query.voided === 'false') qs.set('voided', query.voided)
    if (query.hasDiff === 'true' || query.hasDiff === 'false') qs.set('hasDiff', query.hasDiff)
    if (query.kw?.trim()) qs.set('kw', query.kw.trim())
    const env = await get<Envelope<ReadShell>>(`/base-operating/expense/list?${qs.toString()}`)
    if (!expenseSeq.isLatest(seq)) return
    const data = unwrap(env, '加载基地支出')
    const rows = Array.isArray(data.rows) ? data.rows.map(toExpenseRow) : []
    OPERATING_EXPENSES.splice(0, OPERATING_EXPENSES.length, ...rows)
    OPERATING_EXPENSE_TOTALS.payableTotal = moneyDiff(text(data.payableTotal) || '0', 0)
    OPERATING_EXPENSE_TOTALS.filingTotal = moneyDiff(text(data.filingTotal) || '0', 0)
    OPERATING_EXPENSE_TOTALS.netPaidTotal = moneyDiff(text(data.netPaidTotal) || '0', 0)
    delete BOOT_ERRORS[BASE_OPERATING_EXPENSE_BOOT_TAG]
  } catch (err) {
    if (!expenseSeq.isLatest(seq)) return
    OPERATING_EXPENSES.splice(0, OPERATING_EXPENSES.length)
    OPERATING_EXPENSE_TOTALS.payableTotal = '0.00'
    OPERATING_EXPENSE_TOTALS.filingTotal = '0.00'
    OPERATING_EXPENSE_TOTALS.netPaidTotal = '0.00'
    BOOT_ERRORS[BASE_OPERATING_EXPENSE_BOOT_TAG] = bootErrorText(err)
    throw err
  }
}

export async function loadBaseExpenseApTodo(query: BaseExpenseApTodoQuery = {}): Promise<void> {
  assertApiOn(BASE_OPERATING_API_ON, '基地经营', '加载基地支出付款待办')
  lastApQuery = { ...query }
  const seq = apTodoSeq.next()
  try {
    const qs = new URLSearchParams()
    if (query.baseId?.trim()) qs.set('baseId', query.baseId.trim())
    if (query.month?.trim()) qs.set('month', query.month.trim())
    if (query.categoryId?.trim()) qs.set('categoryId', query.categoryId.trim())
    if (query.paymentStatus?.trim()) qs.set('paymentStatus', query.paymentStatus.trim())
    if (query.hasDiff === 'true' || query.hasDiff === 'false') qs.set('hasDiff', query.hasDiff)
    if (query.includeStopped) qs.set('includeStopped', 'true')
    if (query.includeSettled) qs.set('includeSettled', 'true')
    if (query.kw?.trim()) qs.set('kw', query.kw.trim())
    const suffix = qs.toString() ? `?${qs.toString()}` : ''
    const env = await get<Envelope<ReadShell>>(`/base-operating/expense/ap-todo${suffix}`)
    if (!apTodoSeq.isLatest(seq)) return
    const data = unwrap(env, '加载基地支出付款待办')
    const rows = Array.isArray(data.rows) ? data.rows.map(toExpenseRow) : []
    BASE_EXPENSE_AP_TODOS.splice(0, BASE_EXPENSE_AP_TODOS.length, ...rows)
    BASE_EXPENSE_AP_TOTALS.approvedTotal = moneyDiff(text(data.approvedTotal) || '0', 0)
    BASE_EXPENSE_AP_TOTALS.netPaidTotal = moneyDiff(text(data.netPaidTotal) || '0', 0)
    BASE_EXPENSE_AP_TOTALS.diffTotal = moneyDiff(text(data.diffTotal) || '0', 0)
    BASE_EXPENSE_AP_TOTALS.activeTodoCount = num(data.activeTodoCount)
    delete BOOT_ERRORS[BASE_OPERATING_EXPENSE_AP_BOOT_TAG]
  } catch (err) {
    if (!apTodoSeq.isLatest(seq)) return
    BASE_EXPENSE_AP_TODOS.splice(0, BASE_EXPENSE_AP_TODOS.length)
    BASE_EXPENSE_AP_TOTALS.approvedTotal = '0.00'
    BASE_EXPENSE_AP_TOTALS.netPaidTotal = '0.00'
    BASE_EXPENSE_AP_TOTALS.diffTotal = '0.00'
    BASE_EXPENSE_AP_TOTALS.activeTodoCount = 0
    BOOT_ERRORS[BASE_OPERATING_EXPENSE_AP_BOOT_TAG] = bootErrorText(err)
    throw err
  }
}

async function fetchExpenseDetailByQuery(qs: string): Promise<BaseExpenseDetail> {
  assertApiOn(BASE_OPERATING_API_ON, '基地经营', '读取支出详情')
  const env = await get<Envelope<ReadShell>>(`/base-operating/expense/detail?${qs}`)
  const data = unwrap(env, '读取支出详情')
  const first = Array.isArray(data.rows) ? data.rows[0] : undefined
  if (!first) throw new Error('基地支出记录不存在')
  return toExpenseDetail(first)
}

export async function fetchOperatingExpenseDetail(id: string): Promise<BaseExpenseDetail> {
  return fetchExpenseDetailByQuery(`id=${encodeURIComponent(id)}`)
}

export async function fetchOperatingExpenseDetailByApprovalFormId(
  approvalFormId: string,
): Promise<BaseExpenseDetail> {
  return fetchExpenseDetailByQuery(`approvalFormId=${encodeURIComponent(approvalFormId)}`)
}

async function reloadLastExpenses(): Promise<void> {
  if (lastQuery.baseId) {
    await loadOperatingExpenses(lastQuery).catch(() => {})
  }
}

async function reloadLastApTodo(): Promise<void> {
  if (BASE_OPERATING_API_ON) {
    await loadBaseExpenseApTodo(lastApQuery).catch(() => {})
  }
}

export async function createFilingExpense(payload: {
  baseId: string
  categoryId: string
  amount: string
  occurredOn: string
  attributionMonth?: string
  reason: string
  attachments: AttachFile[]
}): Promise<BaseExpenseDetail> {
  assertApiOn(BASE_OPERATING_API_ON, '基地经营', '登记仅备案支出')
  const env = await post<Envelope<Record<string, unknown>>>('/base-operating/expense/filing/create', {
    baseId: Number(payload.baseId),
    categoryId: Number(payload.categoryId),
    amount: payload.amount.trim(),
    occurredOn: payload.occurredOn,
    attributionMonth: payload.attributionMonth?.trim() || '',
    reason: payload.reason.trim(),
    attachments: payload.attachments.map((a) => ({
      id: a.id, name: a.name, size: a.size, type: a.type, path: a.path,
    })),
  })
  const detail = toExpenseDetail(unwrap(env, '登记仅备案支出'))
  await reloadLastExpenses()
  return detail
}

export async function updateFilingExpense(payload: {
  id: string
  categoryId: string
  amount: string
  occurredOn: string
  attributionMonth?: string
  reason: string
  editReason?: string
  attachments: AttachFile[]
}): Promise<BaseExpenseDetail> {
  assertApiOn(BASE_OPERATING_API_ON, '基地经营', '修改仅备案支出')
  const env = await post<Envelope<Record<string, unknown>>>('/base-operating/expense/filing/update', {
    id: Number(payload.id),
    categoryId: Number(payload.categoryId),
    amount: payload.amount.trim(),
    occurredOn: payload.occurredOn,
    attributionMonth: payload.attributionMonth?.trim() || '',
    reason: payload.reason.trim(),
    editReason: payload.editReason?.trim() || '',
    attachments: payload.attachments.map((a) => ({
      id: a.id, name: a.name, size: a.size, type: a.type, path: a.path,
    })),
  })
  const detail = toExpenseDetail(unwrap(env, '修改仅备案支出'))
  await reloadLastExpenses()
  return detail
}

export async function voidFilingExpense(id: string, reason: string): Promise<BaseExpenseDetail> {
  assertApiOn(BASE_OPERATING_API_ON, '基地经营', '作废仅备案支出')
  const env = await post<Envelope<Record<string, unknown>>>('/base-operating/expense/filing/void', {
    id: Number(id),
    reason: reason.trim(),
  })
  const detail = toExpenseDetail(unwrap(env, '作废仅备案支出'))
  await reloadLastExpenses()
  return detail
}

export async function addBaseExpensePayment(payload: {
  expenseId: string
  paidOn: string
  amount: string
  payAccount: string
  serialNo: string
  remark?: string
  attachments: AttachFile[]
}): Promise<BaseExpenseDetail> {
  assertApiOn(BASE_OPERATING_API_ON, '基地经营', '登记基地支出收付流水')
  const env = await post<Envelope<Record<string, unknown>>>('/base-operating/expense/payment/add', {
    expenseId: Number(payload.expenseId),
    paidOn: payload.paidOn,
    amount: payload.amount.trim(),
    payAccount: payload.payAccount.trim(),
    serialNo: payload.serialNo.trim(),
    remark: payload.remark?.trim() || '',
    attachments: payload.attachments.map((a) => ({
      id: a.id, name: a.name, size: a.size, type: a.type, path: a.path,
    })),
  })
  const detail = toExpenseDetail(unwrap(env, '登记基地支出收付流水'))
  await Promise.all([reloadLastExpenses(), reloadLastApTodo()])
  return detail
}

export async function setBaseExpenseFollowUp(
  expenseId: string,
  stopped: boolean,
  note = '',
): Promise<BaseExpenseDetail> {
  assertApiOn(BASE_OPERATING_API_ON, '基地经营', stopped ? '停止跟进' : '恢复跟进')
  const env = await post<Envelope<Record<string, unknown>>>('/base-operating/expense/follow-up', {
    expenseId: Number(expenseId),
    stopped,
    note: note.trim(),
  })
  const detail = toExpenseDetail(unwrap(env, stopped ? '停止跟进' : '恢复跟进'))
  await Promise.all([reloadLastExpenses(), reloadLastApTodo()])
  return detail
}

export async function voidPayableExpense(id: string, reason: string): Promise<BaseExpenseDetail> {
  assertApiOn(BASE_OPERATING_API_ON, '基地经营', '财务软作废基地支出')
  const env = await post<Envelope<Record<string, unknown>>>('/base-operating/expense/payable/void', {
    id: Number(id),
    reason: reason.trim(),
  })
  const detail = toExpenseDetail(unwrap(env, '财务软作废基地支出'))
  await Promise.all([reloadLastExpenses(), reloadLastApTodo()])
  return detail
}

const BASE_EXPENSE_LEDGER_COLS: CsvCol<BaseExpenseRow>[] = [
  { head: '单号', cell: (r) => r.code },
  { head: '基地', cell: (r) => r.baseName },
  { head: '类型', cell: (r) => r.modeText },
  { head: '支出分类', cell: (r) => r.categoryName },
  { head: '审批/登记金额（元）', cell: (r) => moneyText(r.amount), acl: (r) => r.amount },
  { head: '累计净实付（元）', cell: (r) => (r.needPayment ? moneyText(r.netPaid) : '—'), acl: (r) => r.netPaid },
  { head: '差额（元）', cell: (r) => (r.needPayment ? moneyText(r.diffAmount) : '—'), acl: (r) => r.diffAmount },
  { head: '付款状态', cell: (r) => (r.needPayment ? (r.paymentStatus || '—') : '—') },
  { head: '跟进状态', cell: (r) => (r.needPayment && !r.voided ? (r.followUpStopped ? '已停止跟进' : '跟进中') : '—') },
  { head: '发生日期', cell: (r) => r.occurredOn },
  { head: '归属月', cell: (r) => r.attributionMonth },
  { head: '收款方', cell: (r) => r.payeeName || '—' },
  { head: '事由', cell: (r) => r.reason },
  { head: '单据状态', cell: (r) => (r.voided ? '已作废' : '有效') },
]

export function baseExpenseLedgerCsv(rows: BaseExpenseRow[]): string {
  return csvTable(BASE_EXPENSE_LEDGER_COLS, rows)
}

/** 构造 2140「基地支出申请表」审批 ext 快照载荷 */
export function buildBaseExpenseApprovalExt(input: BaseExpenseApprovalDraft): string {
  const ctrls: { k: string; v: string }[] = [
    { k: 'base', v: JSON.stringify({ id: input.baseId, name: input.baseName }) },
    { k: 'dictPick', v: input.categoryName },
    { k: 'date', v: input.occurredOn },
  ]
  if (input.attributionMonth.trim()) {
    ctrls.push({ k: 'text', v: input.attributionMonth.trim() })
  }
  ctrls.push(
    { k: 'textarea', v: input.reason.trim() },
    { k: 'text#2', v: input.payerEntity.trim() },
    { k: 'text#3', v: input.payeeName.trim() },
    { k: 'text#4', v: input.payeeBank.trim() },
    { k: 'text#5', v: input.payeeAccount.trim() },
  )
  if (input.expectedPayDate.trim()) {
    ctrls.push({ k: 'date#2', v: input.expectedPayDate.trim() })
  }
  return JSON.stringify({ ctrls })
}

/** 从已有支出行生成「复制原单」预填草稿 */
export function copyDraftFromExpense(row: BaseExpenseRow): BaseExpenseApprovalDraft {
  return {
    baseId: row.baseId,
    baseName: row.baseName,
    categoryName: row.categoryName,
    amount: row.amount,
    occurredOn: row.occurredOn,
    attributionMonth: row.attributionMonth,
    reason: row.reason,
    payerEntity: row.payerEntity,
    payeeName: row.payeeName,
    payeeBank: row.payeeBank,
    payeeAccount: row.payeeAccount,
    expectedPayDate: row.expectedPayDate,
    attachments: row.attachments.map((a) => ({ ...a })),
  }
}
