import { get, post } from '@/api/http'
import { unwrap, unwrapVoid, type Envelope } from '@/data/helpers'

// 我的工资条数据层（2026-11-05 员工门户并入刀, 自仓根 portal/src/data/selfPayroll.ts 平移）—
// 自助读口 (V121, 身份闸在服务端: 会话反查员工档案, 前端永远不传 id):
//   GET /api/payroll/self/monthly  仅「已确认锁定」计薪单, 每行携带逐列值快照
//   (列表即详情一口带回, 管理端 monthlies/monthly 两口口径在自助面刻意不复制)

/** 类别码 (PayrollItemCategoryEnum; 文案吃服务端单源, 这里只判加/扣分组) */
export const ITEM_CATEGORIES = { gross: 1, deduction: 2 } as const

export interface PayslipColumn {
  itemId: string
  itemName: string
  /** 1 应发 / 2 扣项; 项目已删时服务端折空 → num 收敛 0, 归加项列展示 */
  itemCategory: number
  itemCategoryText: string
  amount: number
}

export interface PayslipRow {
  id: string
  statYear: number
  statMonth: number
  grossAmount: number
  taxAmount: number
  netAmount: number
  columns: PayslipColumn[]
}

/** Long 键全局序列化口径 (后端 Jackson 定): 展示/比较一律吃字符串 (data 层本地样板, 同 numOr 先例) */
function text(v: unknown): string {
  return v === null || v === undefined ? '' : String(v)
}

function num(v: unknown): number {
  const n = Number(v)
  return Number.isFinite(n) ? n : 0
}

function columnOf(v: unknown): PayslipColumn {
  const x = (v ?? {}) as Record<string, unknown>
  return {
    itemId: text(x.itemId),
    itemName: text(x.itemName),
    itemCategory: num(x.itemCategory),
    itemCategoryText: text(x.itemCategoryText),
    amount: num(x.amount),
  }
}

function rowOf(v: unknown): PayslipRow {
  const x = (v ?? {}) as Record<string, unknown>
  const cols = Array.isArray(x.columns) ? x.columns : []
  return {
    id: text(x.id),
    statYear: num(x.statYear),
    statMonth: num(x.statMonth),
    grossAmount: num(x.grossAmount),
    taxAmount: num(x.taxAmount),
    netAmount: num(x.netAmount),
    columns: cols.map(columnOf),
  }
}

/** 我的工资条列表 (仅已确认锁定; 年月倒序由服务端单源, 前端不重排; 空数组 = 尚无已确认工资单) */
export async function fetchMyPayslips(): Promise<PayslipRow[]> {
  const env = await get<Envelope<{ rows?: unknown }>>('/payroll/self/monthly')
  const rows = unwrap(env, '读取我的工资条').rows
  return Array.isArray(rows) ? rows.map(rowOf) : []
}

/** 金额展示: 工资条场景到分两位小数 (服务端 BigDecimal 分位口径) */
export function moneyText(v: number): string {
  return v.toFixed(2)
}

/** 年月词面 (2026, 9 → 2026 年 9 月; 展示拼装不算业务状态机, 留在 data 层单源;
 *   入参取结构子集 — 计薪单行与刀8 发放工资条行共用) */
export function periodText(row: { statYear: number; statMonth: number }): string {
  return `${row.statYear} 年 ${row.statMonth} 月`
}

// ──── 发放工资条 (刀8 V157): 仅「已发送」批的本人行, 支持自助确认/异议 ────

/** 自助确认状态码 (PayrollSlipConfirmStatusEnum; 词面吃服务端 confirmStatusText 单源) */
export const SLIP_CONFIRM = { unconfirmed: 0, confirmed: 1, disputed: 2 } as const

interface SentSlipItem {
  itemId: string
  itemName: string
  amount: number
}

export interface SentSlipRow {
  id: string
  statYear: number
  statMonth: number
  grossAmount: number
  taxAmount: number
  netAmount: number
  items: SentSlipItem[]
  confirmStatus: number
  confirmStatusText: string
  feedbackText: string
}

function itemOf(v: unknown): SentSlipItem {
  const x = (v ?? {}) as Record<string, unknown>
  return { itemId: text(x.itemId), itemName: text(x.itemName), amount: num(x.amount) }
}

function sentRowOf(v: unknown): SentSlipRow {
  const x = (v ?? {}) as Record<string, unknown>
  const items = Array.isArray(x.items) ? x.items : []
  return {
    id: text(x.id),
    statYear: num(x.statYear),
    statMonth: num(x.statMonth),
    grossAmount: num(x.grossAmount),
    taxAmount: num(x.taxAmount),
    netAmount: num(x.netAmount),
    items: items.map(itemOf),
    confirmStatus: num(x.confirmStatus),
    confirmStatusText: text(x.confirmStatusText),
    feedbackText: text(x.feedbackText),
  }
}

/** 我的发放工资条列表 (仅已发送批; 年月倒序由服务端单源; 空 = 还没有发给我的工资条) */
export async function fetchSentSlips(): Promise<SentSlipRow[]> {
  const env = await get<Envelope<{ rows?: unknown }>>('/payroll/self/slips')
  const rows = unwrap(env, '读取发放工资条').rows
  return Array.isArray(rows) ? rows.map(sentRowOf) : []
}

/** 确认工资条 (0 未确认/2 有异议 → 1 已确认; 已确认重复点幂等成功) */
export async function confirmSentSlip(id: string): Promise<void> {
  const env = await post<Envelope<unknown>>('/payroll/self/slip/confirm', { id })
  unwrapVoid(env, '确认工资条')
}

/** 提交异议 (任意确认态 → 2 有异议; 内容空由后端 SAL-1092 拒, 前端先拦一道) */
export async function feedbackSentSlip(id: string, feedbackText: string): Promise<void> {
  if (!feedbackText.trim()) throw new Error('异议内容为必填')
  const env = await post<Envelope<unknown>>('/payroll/self/slip/feedback', { id, feedbackText })
  unwrapVoid(env, '提交异议')
}
