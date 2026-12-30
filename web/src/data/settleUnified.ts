// 项目应收/应付统一统计口径 (ADR 0003 / ticket 06): API 轨吃 GET /api/reconcileLedger 项目月度对账台账单源
// (未结算 null / 零元 "0.00" 与台账逐字段一致); mock 轨从客户结算快照 + 供应商申请台账派生; 项目概览/收支看板共用。
import { reactive } from 'vue'
import { get } from '@/api/http'
import { cents, centsAdd, centsSub, centsSum } from '@/biz/money'
import { BOOT_ERRORS, bootErrorText, logHydrate, unwrap, type Envelope } from '@/data/helpers'
import { RECONCILE_API_ON, reconcileRowOf, type ReconcileRow } from '@/data/reconcile'
import { applyLinesAmount, isExcludedApplyState, isPendingApplyState, isSettledApplyState, settlePayable } from '@/biz/settleStats'
import { mockCustomerTotals } from '@/data/settleCustomerMemory'
import { SETTLE_APPLIES } from '@/data/settleStore'
import { reqSeq } from '@/utils/reqSeq'
import { REIMBURSEMENTS } from '@/data/reimbursements'
import { REIM_STATES } from '@/biz/state-texts.gen'
import type { SettleApply } from '@/data/settles'

interface ProjUnifiedStats {
  receivable: number | null
  customerEntered: boolean
  supplierPayable: number
  pendingTotal: number
  otherPayable: number
  payable: number
  internalBaseCost: number
  dualDiff: number | null
  balance: number | null
}

function monthAllowed(m: string, month = '', fromMonth = '', toMonth = ''): boolean {
  if (month && m !== month) return false
  if (fromMonth && m < fromMonth) return false
  if (toMonth && m > toMonth) return false
  return true
}

/** 项目月度对账台账行缓存 (GET /api/reconcileLedger; 项目概览与收支看板共用单源) */
export const SETTLE_UNIFIED_ROWS = reactive<ReconcileRow[]>([])
const unifiedSeq = reqSeq()
let unifiedInflight: Promise<void> | null = null

async function fetchSettleUnified(): Promise<void> {
  if (!RECONCILE_API_ON) return
  const seq = unifiedSeq.next()
  const p = get<Envelope<{ rows?: Record<string, unknown>[] | null }>>('/reconcileLedger')
    .then((env) => {
      const shell = unwrap(env, '读取项目月度对账台账')
      if (!unifiedSeq.isLatest(seq)) return
      delete BOOT_ERRORS.settleUnified
      if (!Array.isArray(shell.rows)) return
      SETTLE_UNIFIED_ROWS.splice(0, SETTLE_UNIFIED_ROWS.length, ...shell.rows.map(reconcileRowOf))
    })
    .catch((e: unknown) => {
      if (unifiedSeq.isLatest(seq)) {
        SETTLE_UNIFIED_ROWS.splice(0)
        BOOT_ERRORS.settleUnified = bootErrorText(e)
      }
      logHydrate('settleUnified', e)
      throw e
    })
    .finally(() => {
      if (unifiedInflight === p) unifiedInflight = null
    })
  unifiedInflight = p
  return p
}

/** 拉项目月度对账台账 (同源在飞单飞去重; 完成后再调即真重拉, 供露面刷新) */
export function ensureSettleUnifiedBoot(): Promise<void> {
  return unifiedInflight ?? fetchSettleUnified()
}

/** 作废在飞槽并清空缓存 (测试/切换会话用) */
export function resetSettleUnifiedBoot(): void {
  unifiedSeq.next()
  unifiedInflight = null
  SETTLE_UNIFIED_ROWS.splice(0)
  delete BOOT_ERRORS.settleUnified
}

function apiStats(project: string, month = '', fromMonth = '', toMonth = ''): ProjUnifiedStats {
  const rows = SETTLE_UNIFIED_ROWS.filter((r) => r.proj === project
    && monthAllowed(r.month, month, fromMonth, toMonth))
  const entered = rows.filter((r) => r.customerSettled)
  const customerEntered = entered.length > 0
  const receivableKnown = entered.some((r) => r.projectReceivable !== null)
  const receivable = customerEntered && receivableKnown
    ? centsSum(entered.map((r) => r.projectReceivable ?? 0)) : null
  const supplierPayable = centsSum(rows.map((r) => r.supplierPayable))
  const pendingTotal = centsSum(rows.map((r) => r.pendingTotal))
  const otherPayable = centsSum(rows.map((r) => r.otherPayable))
  const payable = centsSum(rows.map((r) => r.projectPayable))
  const internalBaseCost = centsSum(rows.map((r) => r.internalBaseCost))
  return {
    receivable, customerEntered, supplierPayable, pendingTotal, otherPayable, payable,
    internalBaseCost,
    dualDiff: receivable === null ? null : centsSub(receivable, supplierPayable),
    balance: receivable === null ? null : centsSub(centsSub(receivable, payable), internalBaseCost),
  }
}

/** 其他应付 = 已终审 (待付款/已付款) 项目报销按费用归属月之和 (V382; attributionMonth 缺省旧档不计) */
function reimOtherPayable(project: string, month = '', fromMonth = '', toMonth = ''): number {
  return centsSum(REIMBURSEMENTS.filter((r) => r.proj === project && !!r.attributionMonth
    && (r.state === REIM_STATES.pay || r.state === REIM_STATES.paid)
    && monthAllowed(r.attributionMonth, month, fromMonth, toMonth))
    .map((r) => r.amount))
}

/** 供应商侧从申请台账现算; withCustomer=false 不带客户侧 (API 轨回落: 客户金额只认月报行) */
function appliesStats(project: string, month = '', fromMonth = '', toMonth = '',
  withCustomer = true): ProjUnifiedStats {
  const records = withCustomer
    ? mockCustomerTotals(project).filter((r) => monthAllowed(r.month, month, fromMonth, toMonth))
    : []
  const customerEntered = records.length > 0
  const receivable = customerEntered ? centsSum(records.map((r) => r.total)) : null
  let supplierPayable = 0
  let pendingTotal = 0
  for (const a of SETTLE_APPLIES as SettleApply[]) {
    if (a.proj !== project || !monthAllowed(a.month, month, fromMonth, toMonth)) continue
    if (isExcludedApplyState(a.state)) continue
    const amount = applyLinesAmount(a.lines)
    if (isSettledApplyState(a.state)) supplierPayable = centsAdd(supplierPayable, amount)
    else if (isPendingApplyState(a.state)) pendingTotal = centsAdd(pendingTotal, amount)
  }
  supplierPayable = cents(supplierPayable)
  pendingTotal = cents(pendingTotal)
  const otherPayable = reimOtherPayable(project, month, fromMonth, toMonth)
  const payable = settlePayable(supplierPayable, otherPayable)
  const internalBaseCost = 0
  return {
    receivable, customerEntered, supplierPayable, pendingTotal, otherPayable, payable,
    internalBaseCost,
    dualDiff: receivable === null ? null : centsSub(receivable, supplierPayable),
    balance: receivable === null ? null : centsSub(centsSub(receivable, payable), internalBaseCost),
  }
}

/** 项目应收/应付统一口径 (可按结算月/月份区间过滤; 不传 = 全月合计) */
export function projectUnifiedStats(project: string, month = '', fromMonth = '', toMonth = ''): ProjUnifiedStats {
  return RECONCILE_API_ON ? apiStats(project, month, fromMonth, toMonth)
    : appliesStats(project, month, fromMonth, toMonth)
}

/** 项目涉及的全部结算月 (月报行/客户结算月份 ∪ 供应商申请月份), 按月统一统计 */
export function projectUnifiedMonths(project: string): Array<{ month: string, stats: ProjUnifiedStats }> {
  const months = new Set<string>()
  if (RECONCILE_API_ON) {
    for (const r of SETTLE_UNIFIED_ROWS) if (r.proj === project) months.add(r.month)
  } else {
    for (const r of mockCustomerTotals(project)) months.add(r.month)
    for (const a of SETTLE_APPLIES as SettleApply[]) if (a.proj === project) months.add(a.month)
    for (const r of REIMBURSEMENTS) {
      if (r.proj === project && r.attributionMonth
        && (r.state === REIM_STATES.pay || r.state === REIM_STATES.paid)) months.add(r.attributionMonth)
    }
  }
  return [...months]
    .sort((a, b) => a.localeCompare(b))
    .map((month) => ({ month, stats: projectUnifiedStats(project, month) }))
}
