// 基地门户「基地支出」与「经营台账」API 层（09 号工单）
// 对接 /api/base-portal/expenses 与 /api/base-portal/operating-ledger 接口，
// 严守 fail-closed：强制 baseId 必填，提交审批前在前端同样硬拦截「自营工资支出」。
import { get, post } from '@/api/http'
import { unwrap } from '@/data/helpers'
import type { Envelope } from '@/data/helpers'
import {
  summarizeExpenseDualLine,
  validateAdjustmentDraft,
  validateExpenseApprovalSubmit,
  type AdjustmentDraft,
  type DualLineSummaryResult,
  type ExpenseApprovalSubmitDraft,
  type PortalAdjustmentItem,
  type PortalExpenseItem,
} from './expenseModel'

interface ReadShell {
  rows: Record<string, unknown>[]
}

const text = (v: unknown): string => (v == null ? '' : String(v))
const num = (v: unknown): number => {
  const n = Number(v)
  return Number.isFinite(n) ? n : 0
}

function requireBaseId(baseId: string): string {
  const trimmed = baseId.trim()
  if (!trimmed) throw new Error('请先选择基地')
  return trimmed
}

function toExpenseItem(raw: Record<string, unknown>): PortalExpenseItem {
  const amount = num(raw.amount)
  const adjustmentSum = num(raw.adjustmentSum)
  return {
    id: text(raw.id),
    code: text(raw.code),
    baseId: text(raw.baseId),
    baseName: text(raw.baseName),
    categoryName: text(raw.categoryName),
    needPayment: raw.needPayment !== false,
    modeText: text(raw.modeText) || (raw.needPayment === false ? '仅备案直录' : '需付款审批'),
    amount,
    netPaid: num(raw.netPaid),
    diffAmount: num(raw.diffAmount),
    attributionMonth: text(raw.attributionMonth),
    occurredOn: text(raw.occurredOn),
    reason: text(raw.reason),
    statusText: text(raw.statusText) || (raw.voided === true ? '已作废' : '已入账'),
    voided: raw.voided === true,
    adjustmentSum,
    operatingFinalAmount: raw.operatingFinalAmount == null ? amount + adjustmentSum : num(raw.operatingFinalAmount),
  }
}

function toAdjustmentItem(raw: Record<string, unknown>): PortalAdjustmentItem {
  return {
    id: text(raw.id),
    baseId: text(raw.baseId),
    baseName: text(raw.baseName),
    attributionMonth: text(raw.attributionMonth),
    categoryName: text(raw.categoryName),
    amount: num(raw.amount),
    reason: text(raw.reason),
    operatorName: text(raw.operatorName),
    createdAt: text(raw.createdAt),
  }
}

export interface PortalExpensesSnapshot {
  expenses: PortalExpenseItem[]
  adjustments: PortalAdjustmentItem[]
  payrollAggregatedTotal: number
  summary: DualLineSummaryResult
}

export async function loadPortalExpenses(params: {
  baseId: string
  ym?: string
  categoryName?: string
  kw?: string
}): Promise<PortalExpensesSnapshot> {
  const baseId = requireBaseId(params.baseId)
  const qs = new URLSearchParams({ baseId })
  if (params.ym?.trim()) qs.set('ym', params.ym.trim())
  if (params.categoryName && params.categoryName !== 'all') qs.set('categoryName', params.categoryName)
  if (params.kw?.trim()) qs.set('kw', params.kw.trim())

  const env = await get<Envelope<ReadShell>>(`/base-portal/expenses?${qs.toString()}`)
  const data = unwrap(env, '加载基地支出')
  const first = Array.isArray(data.rows) ? data.rows[0] : undefined
  const rawExpenses = Array.isArray(first?.expenses) ? first.expenses : []
  const rawAdjustments = Array.isArray(first?.adjustments) ? first.adjustments : []
  const payrollAggregatedTotal = num(first?.payrollAggregatedTotal)
  const expenses = rawExpenses.map((r) => toExpenseItem((r ?? {}) as Record<string, unknown>))
  const adjustments = rawAdjustments.map((r) => toAdjustmentItem((r ?? {}) as Record<string, unknown>))

  return {
    expenses,
    adjustments,
    payrollAggregatedTotal,
    summary: summarizeExpenseDualLine(expenses, adjustments, payrollAggregatedTotal),
  }
}

export async function submitPortalExpenseApproval(
  draft: ExpenseApprovalSubmitDraft,
): Promise<PortalExpenseItem> {
  const checked = validateExpenseApprovalSubmit(draft)
  if (!checked.ok) {
    throw new Error(checked.errors[0] ?? '支出审批校验未通过')
  }
  const env = await post<Envelope<Record<string, unknown>>>(
    '/base-portal/expenses/submit-approval',
    {
      baseId: Number(draft.baseId),
      categoryName: draft.categoryName.trim(),
      amount: Number(draft.amount),
      occurredOn: draft.occurredOn.trim(),
      attributionMonth: draft.attributionMonth.trim(),
      reason: draft.reason.trim(),
      payerEntity: draft.payerEntity?.trim() || '',
      payeeName: draft.payeeName?.trim() || '',
      payeeBank: draft.payeeBank?.trim() || '',
      payeeAccount: draft.payeeAccount?.trim() || '',
    },
  )
  return toExpenseItem(unwrap(env, '发起支出审批'))
}

export async function loadPortalOperatingLedger(params: {
  baseId: string
  ym?: string
  categoryName?: string
  kw?: string
}): Promise<PortalExpensesSnapshot> {
  const baseId = requireBaseId(params.baseId)
  const qs = new URLSearchParams({ baseId })
  if (params.ym?.trim()) qs.set('ym', params.ym.trim())
  if (params.categoryName && params.categoryName !== 'all') qs.set('categoryName', params.categoryName)
  if (params.kw?.trim()) qs.set('kw', params.kw.trim())

  const env = await get<Envelope<ReadShell>>(`/base-portal/operating-ledger?${qs.toString()}`)
  const data = unwrap(env, '加载经营台账')
  const first = Array.isArray(data.rows) ? data.rows[0] : undefined
  const rawExpenses = Array.isArray(first?.expenses) ? first.expenses : []
  const rawAdjustments = Array.isArray(first?.adjustments) ? first.adjustments : []
  const payrollAggregatedTotal = num(first?.payrollAggregatedTotal)
  const expenses = rawExpenses.map((r) => toExpenseItem((r ?? {}) as Record<string, unknown>))
  const adjustments = rawAdjustments.map((r) => toAdjustmentItem((r ?? {}) as Record<string, unknown>))

  return {
    expenses,
    adjustments,
    payrollAggregatedTotal,
    summary: summarizeExpenseDualLine(expenses, adjustments, payrollAggregatedTotal),
  }
}

export async function createPortalOperatingAdjustment(
  draft: AdjustmentDraft,
): Promise<PortalAdjustmentItem> {
  const checked = validateAdjustmentDraft(draft)
  if (!checked.ok) {
    throw new Error(checked.errors[0] ?? '第二条线微调校验未通过')
  }
  const env = await post<Envelope<Record<string, unknown>>>(
    '/base-portal/operating-ledger/adjustments',
    {
      baseId: Number(draft.baseId),
      attributionMonth: draft.attributionMonth.trim(),
      categoryName: draft.categoryName.trim(),
      amount: Number(draft.amount),
      reason: draft.reason.trim(),
    },
  )
  return toAdjustmentItem(unwrap(env, '追加第二条线微调'))
}
