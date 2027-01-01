// 项目月度对账台账与看板展示口径 (reconcile ticket 08/09): 未结算/金额/待核实文案与状态色档,
// 万元展示换算 (仅展示、精确可逆、不参与计算), 月度趋势/客户汇总/项目合计/供应商合计纯规则;
// 全部纯函数由视图传入服务端行, 不另算业务金额 (发生额累加, 余额取期末值).
import { decAdd, decFixed, decShift, parseDec, type Dec } from '@/biz/decimal'
import { moneyText } from '@/utils/format'
import type {
  ReconcileRow, ReconcileSupplierBalance, ReconcileUnit,
} from '@/data/reconcile'
import {
  RECON_CHECK_STATES,
  RECON_CHECK_STATES_LIST,
  RECON_PROGRESS_STATES,
  RECON_PROGRESS_STATES_LIST,
  RECONCILE_SETTLEMENT_STATES,
  RECONCILE_VERIFY_STATES,
} from '@/biz/state-texts.gen'

interface ReconDiffStatusLike {
  checkStatus: string
  progressStatus: string
  diffAmount: string
  diffSide: string
}

/** 核对状态下拉选项 (服务端 state-texts reconcile.check_state 同源) */
export const RECON_CHECK_OPTIONS = RECON_CHECK_STATES_LIST.map((t) => ({ v: t, t }))
/** 异常处理进度下拉选项 (服务端 state-texts reconcile.progress_state 同源) */
export const RECON_PROGRESS_OPTIONS = RECON_PROGRESS_STATES_LIST.map((t) => ({ v: t, t }))

/** 核对状态色档类 (待关联结算灰 / 一致绿 / 待确认黄 / 已确认蓝) */
export function reconCheckClass(check: string): string {
  if (check === RECON_CHECK_STATES.confirmed) return 'bg-info-soft text-info'
  if (check === RECON_CHECK_STATES.matched) return 'bg-up-soft text-up'
  if (check === RECON_CHECK_STATES.toConfirm) return 'bg-warn-soft text-warn'
  return 'bg-panel-2 text-ink-3'
}

/** 异常处理进度色档类 (待办灰 / 待处理黄 / 处理中蓝 / 已确认绿 / 已解决绿 / 空=无异常灰) */
export function reconProgressClass(progress: string): string {
  if (progress === RECON_PROGRESS_STATES.confirmed || progress === RECON_PROGRESS_STATES.resolved) {
    return 'bg-up-soft text-up'
  }
  if (progress === RECON_PROGRESS_STATES.inProgress) return 'bg-info-soft text-info'
  if (progress === RECON_PROGRESS_STATES.pending) return 'bg-warn-soft text-warn'
  return 'bg-panel-2 text-ink-3'
}

/** 异常处理进度展示文案 (空 = 初次相符不创建差异事项 → —) */
export function reconProgressText(progress: string): string {
  return progress || '—'
}

/** 差额方向展示文案 (未关联为空; 其余用服务端下发方向词) */
export function reconDiffSideText(row: Pick<ReconDiffStatusLike, 'diffSide' | 'diffAmount'>): string {
  if (row.diffAmount === '') return '待关联结算'
  return row.diffSide || '—'
}

/** 差额展示金额 (未关联为空 → —; 否则千分位两位小数) */
export function reconDiffAmountText(row: Pick<ReconDiffStatusLike, 'diffAmount'>): string {
  return row.diffAmount === '' ? '—' : moneyText(row.diffAmount)
}

/** 差额方向色档 (正数结算较高红 / 负数开票较高蓝 / 一致绿 / 未关联灰) */
export function reconDiffSideClass(row: Pick<ReconDiffStatusLike, 'diffAmount'>): string {
  if (row.diffAmount === '') return 'text-ink-3'
  const n = Number(row.diffAmount)
  if (!Number.isFinite(n) || n === 0) return 'text-up'
  return n > 0 ? 'text-warn' : 'text-info'
}

/** 当前是否可填写差异说明 / 财务确认 (仅待确认差异可操作) */
export function reconCanAct(row: Pick<ReconDiffStatusLike, 'checkStatus'>): boolean {
  return row.checkStatus === RECON_CHECK_STATES.toConfirm
}

/** 是否展示确认快照 / 确认结论 */
export function reconHasConfirmed(row: Pick<ReconDiffStatusLike, 'checkStatus'>): boolean {
  return row.checkStatus === RECON_CHECK_STATES.confirmed
}

const PENDING_LABELS: Record<string, string> = {
  startOn: '开始日',
  endOn: '结束日',
  owner: '负责人',
  customer: '客户',
  project: '项目',
  industry: '行业',
  tags: '标签',
  receipt: '回款记录',
}

/** 万元换算: 1 元 = 0.0001 万元; 元两位小数精确对应万元六位以内, 不引入浮点尾差 */
export function wanAmount(v: string | number): string {
  const d = parseDec(v)
  if (!d) return ''
  const fixed = decFixed(decShift(d, -4), 6)
  const trimmed = fixed.includes('.') ? fixed.replace(/0+$/, '').replace(/\.$/, '') : fixed
  return trimmed === '-0' ? '0' : trimmed
}

/** 金额展示: 元出一致两位字符串, 万元仅展示换算; 空值 — */
export function reconcileAmount(v: string | null | undefined, unit: ReconcileUnit = 'yuan'): string {
  if (v === null || v === undefined || v === '') return '—'
  return unit === 'wan' ? wanAmount(v) : v
}

export function reconcileMoney(v: string | null | undefined, unit: ReconcileUnit = 'yuan'): string {
  return reconcileAmount(v, unit)
}

/** 万元展示时的原始入账金额提示 (切回元即还原, 详情始终为原始值) */
export function reconcileMoneyTip(v: string | null | undefined, unit: ReconcileUnit = 'yuan'): string {
  if (unit !== 'wan' || v === null || v === undefined || v === '') return ''
  return `原入账金额：${v} 元`
}

/** 客户侧金额列: 未结算明确出「未结算」, 已保存零元保留 0.00; 字段被 HIDE 时显 — */
export function reconcileCustomerMoney(
  row: { customerSettled?: boolean },
  v: string | null | undefined,
  unit: ReconcileUnit = 'yuan',
): string {
  if (!row.customerSettled) return RECONCILE_SETTLEMENT_STATES.unsettled
  return reconcileAmount(v, unit)
}

/** 对账指标列定义 (看板表头与服务端导出口径一致; settledGated=未结算时显未结算, balance=余额取期末) */
export const RECONCILE_MONEY_COLS = [
  { key: 'projectReceivable', title: '项目应收', settledGated: true, balance: false },
  { key: 'ourInvoiced', title: '我方开票金额', settledGated: false, balance: false },
  { key: 'customerReceived', title: '客户回款', settledGated: false, balance: false },
  { key: 'supplierPayable', title: '供应商应付', settledGated: false, balance: false },
  { key: 'pendingTotal', title: '待结算金额', settledGated: false, balance: false },
  { key: 'supplierPaid', title: '供应商实付(项目口径)', settledGated: false, balance: false },
  { key: 'customerSettleMinusPaid', title: '客户结算减实付', settledGated: true, balance: false },
  { key: 'receivedMinusPaid', title: '回款减实付', settledGated: false, balance: false },
  { key: 'dualDiff', title: '双侧结算差额', settledGated: true, balance: false },
  { key: 'otherPayable', title: '其他应付', settledGated: false, balance: false },
  { key: 'projectPayable', title: '项目应付', settledGated: false, balance: false },
  { key: 'internalBaseCost', title: '内部基地成本', settledGated: false, balance: false },
  { key: 'projectBalance', title: '项目结余', settledGated: true, balance: false },
  { key: 'projectUnsettled', title: '项目未付清结算金额', settledGated: false, balance: true },
] as const

export type ReconcileMoneyKey = typeof RECONCILE_MONEY_COLS[number]['key']
export type ReconcileMoneyFields = Record<ReconcileMoneyKey, string | null>

/** 供应商汇总金额列 (供应商实际未付余额及其三组成只在供应商维度汇总) */
export const RECONCILE_SUPPLIER_COLS = [
  { key: 'settledTotal', title: '已结算申请金额' },
  { key: 'paidInPeriod', title: '本期实际付款' },
  { key: 'billUnpaidBalance', title: '结算单未付余额' },
  { key: 'unbilledSettled', title: '未成单已结算申请' },
  { key: 'formedUnpaid', title: '已成单未打款' },
  { key: 'partialRemaining', title: '部分付款剩余' },
  { key: 'actualUnpaidBalance', title: '供应商实际未付余额' },
] as const

type ReconcileSupplierMoneyKey = typeof RECONCILE_SUPPLIER_COLS[number]['key']
type ReconcileSupplierMoneyFields = Record<ReconcileSupplierMoneyKey, string | null>

export const RECONCILE_SUPPLIER_TEXT_COLS = [
  { key: 'sup', title: '供应商编号' },
  { key: 'supplierName', title: '供应商' },
  { key: 'payer', title: '打款主体' },
] as const

export interface ReconcileTrendRow extends ReconcileMoneyFields {
  month: string
  customerSettled: boolean
}

export interface ReconcileCustomerSummaryRow extends ReconcileMoneyFields {
  key: string
  customer: string
  customerName: string
  customerShort: string
  label: string
  projectCount: number
  customerSettled: boolean
  customerSettlementState: string
  needsVerify: boolean
}

interface LedgerLike extends Partial<Record<ReconcileMoneyKey, string | null>> {
  month?: string
  proj?: string
  customer?: string
  customerName?: string
  customerShort?: string
  customerSettled?: boolean
  needsVerify?: boolean
  projectUnsettled?: string | null
}

function emptyMoney(): ReconcileMoneyFields {
  return {
    projectReceivable: null,
    ourInvoiced: null,
    customerReceived: null,
    supplierPayable: null,
    pendingTotal: null,
    supplierPaid: null,
    customerSettleMinusPaid: null,
    receivedMinusPaid: null,
    dualDiff: null,
    otherPayable: null,
    projectPayable: null,
    internalBaseCost: null,
    projectBalance: null,
    projectUnsettled: null,
  }
}

function emptySupplierMoney(): ReconcileSupplierMoneyFields {
  return {
    settledTotal: null,
    paidInPeriod: null,
    billUnpaidBalance: null,
    unbilledSettled: null,
    formedUnpaid: null,
    partialRemaining: null,
    actualUnpaidBalance: null,
  }
}

function sumKey<K extends string>(rows: Partial<Record<K, string | null | undefined>>[], key: K): string | null {
  let sum: Dec | null = null
  for (const row of rows) {
    const d = parseDec(row[key] ?? null)
    if (!d) continue
    sum = sum ? decAdd(sum, d) : d
  }
  return sum ? decFixed(sum, 2) : null
}

function sumMoneyFields(rows: LedgerLike[]): ReconcileMoneyFields {
  const out = emptyMoney()
  for (const col of RECONCILE_MONEY_COLS) {
    out[col.key] = sumKey(rows, col.key)
  }
  return out
}

/** 截至 month 月末的项目未付清结算金额: 各项目取 ≤month 的最近一期行余额求和 (结转) */
function balanceAtMonth(rows: LedgerLike[], month: string | null): string | null {
  const latest = new Map<string, { month: string; value: string | null }>()
  for (const r of rows) {
    const m = r.month ?? ''
    if (month !== null && m > month) continue
    const proj = r.proj ?? ''
    const prev = latest.get(proj)
    if (!prev || m >= prev.month) latest.set(proj, { month: m, value: r.projectUnsettled ?? null })
  }
  let sum: Dec | null = null
  for (const v of latest.values()) {
    const d = parseDec(v.value)
    if (!d) continue
    sum = sum ? decAdd(sum, d) : d
  }
  return sum ? decFixed(sum, 2) : null
}

/** 月度趋势: 每月发生额按行累加, 月末余额取各项目按月末结转后的合计; 月份升序 */
export function reconcileTrendRows(rows: ReconcileRow[]): ReconcileTrendRow[] {
  const months = [...new Set(rows.map((r) => r.month).filter(Boolean))].sort()
  return months.map((month) => {
    const monthRows = rows.filter((r) => r.month === month)
    return {
      ...sumMoneyFields(monthRows),
      projectUnsettled: balanceAtMonth(rows, month),
      month,
      customerSettled: monthRows.some((r) => r.customerSettled),
    }
  })
}

/** 趋势合计: 发生额跨月累加, 项目未付清余额取期末值 (不是逐月余额相加) */
export function reconcileTrendTotal(rows: ReconcileRow[]): ReconcileMoneyFields {
  return { ...sumMoneyFields(rows), projectUnsettled: balanceAtMonth(rows, null) }
}

/** 客户汇总: 按客户跨月合计发生额, 项目未付清余额取各项目期末值; 无客户侧权限时隐藏列保持 null */
export function reconcileCustomerRows(rows: ReconcileRow[]): ReconcileCustomerSummaryRow[] {
  const groups = new Map<string, ReconcileRow[]>()
  for (const r of rows) {
    const key = r.customer || r.customerShort || r.customerName || ''
    const list = groups.get(key)
    if (list) list.push(r)
    else groups.set(key, [r])
  }
  const out: ReconcileCustomerSummaryRow[] = []
  for (const [key, group] of groups) {
    const first = group[0]
    const label = first?.customerName || first?.customerShort || first?.customer || ''
    const settled = group.some((r) => r.customerSettled)
    out.push({
      ...sumMoneyFields(group),
      projectUnsettled: balanceAtMonth(group, null),
      key,
      customer: first?.customer ?? '',
      customerName: first?.customerName ?? '',
      customerShort: first?.customerShort ?? '',
      label,
      projectCount: new Set(group.map((r) => r.proj)).size,
      customerSettled: settled,
      customerSettlementState: settled ? RECONCILE_SETTLEMENT_STATES.settled : RECONCILE_SETTLEMENT_STATES.unsettled,
      needsVerify: group.some((r) => r.needsVerify),
    })
  }
  return out.sort((a, b) => {
    if (a.label !== b.label) return a.label < b.label ? -1 : 1
    return a.key < b.key ? -1 : a.key > b.key ? 1 : 0
  })
}

/** 客户汇总合计: 发生额累加, 项目未付清余额取期末值 */
export function reconcileCustomerTotal(rows: ReconcileRow[]): ReconcileMoneyFields {
  const customers = reconcileCustomerRows(rows)
  return { ...sumMoneyFields(customers), projectUnsettled: balanceAtMonth(rows, null) }
}

/** 项目明细合计: 发生额累加, 项目未付清余额取各项目期末值 */
export function reconcileProjectTotal(rows: ReconcileRow[]): ReconcileMoneyFields {
  return { ...sumMoneyFields(rows), projectUnsettled: balanceAtMonth(rows, null) }
}

/** 供应商汇总合计: 仅供应商维度金额列求和 (不混入项目口径) */
export function reconcileSupplierTotal(rows: ReconcileSupplierBalance[]): ReconcileSupplierMoneyFields {
  const out = emptySupplierMoney()
  for (const col of RECONCILE_SUPPLIER_COLS) {
    out[col.key] = sumKey(rows, col.key)
  }
  return out
}

export function reconcileSettlementText(settled: boolean, state?: string): string {
  return state || (settled ? RECONCILE_SETTLEMENT_STATES.settled : RECONCILE_SETTLEMENT_STATES.unsettled)
}

export function reconcileStateTone(state: string): string {
  return state === RECONCILE_SETTLEMENT_STATES.settled ? 'teal' : 'mute'
}

export function reconcileVerifyText(row: ReconcileRow | ReconcileCustomerSummaryRow | { needsVerify: boolean }): string {
  if (!row.needsVerify) return RECONCILE_VERIFY_STATES.verified
  const keys = 'pendingVerify' in row ? row.pendingVerify.map((k) => PENDING_LABELS[k] ?? k) : []
  return keys.length
    ? `${RECONCILE_VERIFY_STATES.pending}：${keys.join('、')}`
    : RECONCILE_VERIFY_STATES.pending
}

export function reconcileVerifyTone(row: ReconcileRow | { needsVerify: boolean }): string {
  return row.needsVerify ? 'warn' : 'mute'
}

/** 对象/数组/空值展示文本 (下钻计算依据/快照) */
export function reconcileJsonText(v: unknown): string {
  if (v === null || v === undefined || v === '') return '—'
  if (typeof v === 'string') return v
  if (typeof v === 'number' || typeof v === 'boolean') return String(v)
  try {
    return JSON.stringify(v, null, 2)
  } catch {
    return '—'
  }
}
