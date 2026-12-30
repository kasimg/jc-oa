// 财务直接费用/待归属/公司公共费用数据层 (operating-accounts ticket 05):
// GET /api/expenses 读行 + POST /api/expense/<action> 写动作; 写后行内回灌 (数据层自闭环),
// 待归属与公司公共费用按 kind 独立列示, 项目专项费用计入对应项目其他应付 (后端派生)。
import { reactive } from 'vue'
import { get, post } from '@/api/http'
import { assertApiOn, makeBoot, unwrap, type Envelope } from '@/data/helpers'
import { domainOn } from '@/utils/apiDomains'

interface ExpenseVoucher {
  id?: string | number | null
  type: string
  typeText?: string
  ref: string
  amount: string
  note?: string
}

interface ExpenseLog {
  id: string | number
  at: string
  action: string
  actionText?: string
  reason: string
  before: Record<string, unknown>
  after: Record<string, unknown>
  operator?: string
}

export interface ExpenseRow {
  id: string
  kind: string
  kindCode: string
  project: string
  projName: string
  attributionMonth: string
  occurredOn: string
  amount: string
  category: string
  payee: string
  remark: string
  paidOn: string
  paidAmount: string
  version: number
  vouchers: ExpenseVoucher[]
  logs: ExpenseLog[]
}

interface ExpenseSaveInput {
  kind: string
  project?: string
  attributionMonth?: string
  occurredOn?: string
  amount: string
  category?: string
  payee?: string
  remark?: string
  paidOn?: string
  paidAmount?: string
  reim?: string
}

interface ExpenseAttributeInput {
  id: string
  kind: string
  project?: string
  attributionMonth?: string
  reason?: string
}

interface ExpenseCorrectInput {
  id: string
  amount?: string
  occurredOn?: string
  category?: string
  payee?: string
  remark?: string
  reason: string
}

interface ExpenseRefundInput { id: string; amount: string; refundDate?: string; reason: string }
interface ExpensePayInput { id: string; paidOn: string; paidAmount?: string; reason?: string }
interface ExpenseLinkInput { id: string; voucherType: string; voucherRef: string; amount?: string; note?: string }

export const EXPENSES_API_ON = domainOn('fin')

/** 费用台账行 (服务端已按有效版本合并, logs 带前后快照) */
export const EXPENSES = reactive<ExpenseRow[]>([])

/** 换水落位 (读端点整键替换; rows=null 不清空, 与其它读键同律) */
function applyExpenseRows(rows?: ExpenseRow[] | null): void {
  if (!rows) return
  EXPENSES.splice(0, EXPENSES.length, ...rows)
}

export const { boot: ensureExpensesBoot, reset: resetExpensesBoot } = makeBoot(EXPENSES_API_ON, async () => {
  const d = unwrap(await get<Envelope<{ rows?: ExpenseRow[] | null }>>('/expenses'), '读取费用台账')
  applyExpenseRows(d.rows)
}, 'expenses')

/** 手动重拉 (写后/露面刷新) */
export async function refreshExpenses(): Promise<void> {
  resetExpensesBoot()
  await ensureExpensesBoot()
}

function putRow(row: ExpenseRow): void {
  const i = EXPENSES.findIndex((r) => r.id === row.id)
  if (i >= 0) EXPENSES.splice(i, 1, row)
  else EXPENSES.unshift(row)
}

async function write(path: string, body: unknown, action: string): Promise<ExpenseRow> {
  assertApiOn(EXPENSES_API_ON, '费用', action)
  const row = unwrap(await post<Envelope<ExpenseRow>>(path, body), action)
  putRow(row)
  return row
}

/** 财务直接登记费用 (项目专项/待归属/公共) */
export async function saveExpense(input: ExpenseSaveInput): Promise<ExpenseRow> {
  return write('/expense/save', input, '登记费用')
}

/** 待归属费用确认承担方 / 归属调整 */
export async function attributeExpense(input: ExpenseAttributeInput): Promise<ExpenseRow> {
  return write('/expense/attribute', input, '归属调整')
}

/** 金额/要素更正 (关联原费用, 原因必填) */
export async function correctExpense(input: ExpenseCorrectInput): Promise<ExpenseRow> {
  return write('/expense/correct', input, '费用更正')
}

/** 费用退款 (关联原费用, 原因必填) */
export async function refundExpense(input: ExpenseRefundInput): Promise<ExpenseRow> {
  return write('/expense/refund', input, '费用退款')
}

/** 实际收付登记 (现金流按真实收付日期) */
export async function payExpense(input: ExpensePayInput): Promise<ExpenseRow> {
  return write('/expense/pay', input, '实际收付登记')
}

/** 关联发票/项目报销单/其他补充凭证 */
export async function linkExpense(input: ExpenseLinkInput): Promise<ExpenseRow> {
  return write('/expense/link', input, '关联凭证')
}

void ensureExpensesBoot()
