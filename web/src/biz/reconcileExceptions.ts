// 对账异常与待办中心展示口径纯函数 (reconcile ticket 10): 类型/分类筛选选项与文案、
// 金额列按分类取数、账期/约定回款日文案、统一时间线跳转与逐票差异弹窗口径映射。
// 词面单源 state-texts.gen (reconcile.exception_* 族), 行文案以服务端下发为准.
import { moneyText } from '@/utils/format'
import {
  RECON_CHECK_STATES,
  RECON_EXCEPTION_CATEGORIES,
  RECON_EXCEPTION_KINDS,
  RECON_PROGRESS_STATES,
} from '@/biz/state-texts.gen'
import { reconCanAct } from '@/biz/reconcile'
import type { ReconcileException } from '@/data/reconcileExceptions'
import type { ReconDiffEvent, ReconInvoiceDiff } from '@/data/reconDiff'

const EXCEPTION_KIND_CODES = {
  todo: 'TODO',
  exception: 'EXCEPTION',
} as const

export const EXCEPTION_CATEGORY_CODES = {
  invoicePendingLink: 'INVOICE_PENDING_LINK',
  settleUninvoiced: 'SETTLE_UNINVOICED',
  invoiceDiff: 'INVOICE_DIFF',
  receiptDiff: 'RECEIPT_DIFF',
  invoiceUnpaid: 'INVOICE_UNPAID',
  invoiceOverdue: 'INVOICE_OVERDUE',
  applyUnbilled: 'APPLY_UNBILLED',
  billUnpaid: 'BILL_UNPAID',
  cumulativeOverspend: 'CUMULATIVE_OVERSPEND',
} as const

/** 类型筛选选项 (服务端 state-texts reconcile.exception_kind 同源) */
export const EXCEPTION_KIND_OPTIONS = [
  { v: EXCEPTION_KIND_CODES.todo, t: RECON_EXCEPTION_KINDS.todo },
  { v: EXCEPTION_KIND_CODES.exception, t: RECON_EXCEPTION_KINDS.exception },
]

/** 分类筛选选项 (服务端 state-texts reconcile.exception_category 同源) */
export const EXCEPTION_CATEGORY_OPTIONS = [
  { v: EXCEPTION_CATEGORY_CODES.invoicePendingLink, t: RECON_EXCEPTION_CATEGORIES.invoicePendingLink },
  { v: EXCEPTION_CATEGORY_CODES.settleUninvoiced, t: RECON_EXCEPTION_CATEGORIES.settleUninvoiced },
  { v: EXCEPTION_CATEGORY_CODES.invoiceDiff, t: RECON_EXCEPTION_CATEGORIES.invoiceDiff },
  { v: EXCEPTION_CATEGORY_CODES.receiptDiff, t: RECON_EXCEPTION_CATEGORIES.receiptDiff },
  { v: EXCEPTION_CATEGORY_CODES.invoiceUnpaid, t: RECON_EXCEPTION_CATEGORIES.invoiceUnpaid },
  { v: EXCEPTION_CATEGORY_CODES.invoiceOverdue, t: RECON_EXCEPTION_CATEGORIES.invoiceOverdue },
  { v: EXCEPTION_CATEGORY_CODES.applyUnbilled, t: RECON_EXCEPTION_CATEGORIES.applyUnbilled },
  { v: EXCEPTION_CATEGORY_CODES.billUnpaid, t: RECON_EXCEPTION_CATEGORIES.billUnpaid },
  { v: EXCEPTION_CATEGORY_CODES.cumulativeOverspend, t: RECON_EXCEPTION_CATEGORIES.cumulativeOverspend },
]

/** 仅未关闭筛选选项 (空值 = 全部, 走占位与清空钮) */
export const EXCEPTION_OPEN_OPTIONS = [{ v: 'true', t: '仅未关闭' }]

export function exceptionKindText(row: Pick<ReconcileException, 'kind' | 'kindText'>): string {
  if (row.kindText) return row.kindText
  if (row.kind === EXCEPTION_KIND_CODES.exception) return RECON_EXCEPTION_KINDS.exception
  if (row.kind === EXCEPTION_KIND_CODES.todo) return RECON_EXCEPTION_KINDS.todo
  return row.kind || '—'
}

/** 类型色档: 异常红 / 待办蓝 */
export function exceptionKindTone(kind: string): string {
  return kind === EXCEPTION_KIND_CODES.exception ? 'down' : 'info'
}

export function exceptionKindClass(kind: string): string {
  return kind === EXCEPTION_KIND_CODES.exception ? 'bg-down-soft text-down' : 'bg-info-soft text-info'
}

export function exceptionCategoryText(
  row: Pick<ReconcileException, 'category' | 'categoryText'>,
): string {
  if (row.categoryText) return row.categoryText
  return EXCEPTION_CATEGORY_OPTIONS.find((o) => o.v === row.category)?.t || row.category || '—'
}

export function exceptionProjectText(row: Pick<ReconcileException, 'proj' | 'projectCodes'>): string {
  if (row.proj) return row.proj
  return row.projectCodes.join('、') || '—'
}

export function exceptionProjectFullText(
  row: Pick<ReconcileException, 'proj' | 'projectName' | 'projectCodes'>,
): string {
  if (row.projectName && row.proj) return `${row.projectName}（${row.proj}）`
  return row.projectName || exceptionProjectText(row)
}

export function exceptionPartyText(
  row: Pick<ReconcileException, 'customerName' | 'customerShort' | 'supplierName' | 'payerName'>,
): string {
  return row.customerName || row.customerShort || row.supplierName || row.payerName || '—'
}

/** 归属月 / 约定回款日 / 逾期天数合并文案 */
export function exceptionTimeText(
  row: Pick<ReconcileException, 'month' | 'period' | 'dueDate' | 'overdueDays'>,
): string {
  const parts: string[] = []
  if (row.month) parts.push(`业务月 ${row.month}`)
  if (row.period && row.period !== row.month) parts.push(`期间 ${row.period}`)
  if (row.dueDate) parts.push(`约定回款日 ${row.dueDate}`)
  if (row.overdueDays !== null && row.overdueDays > 0) parts.push(`逾期 ${row.overdueDays} 天`)
  return parts.join(' · ') || '—'
}

/** 主金额列标题 (按分类选对应业务字段) */
export function exceptionAmountLabel(row: Pick<ReconcileException, 'category'>): string {
  switch (row.category) {
    case EXCEPTION_CATEGORY_CODES.invoicePendingLink: return '发票价税合计'
    case EXCEPTION_CATEGORY_CODES.settleUninvoiced: return '客户已结算金额'
    case EXCEPTION_CATEGORY_CODES.invoiceDiff: return '结算开票差额'
    case EXCEPTION_CATEGORY_CODES.receiptDiff: return '到账差额'
    case EXCEPTION_CATEGORY_CODES.invoiceUnpaid:
    case EXCEPTION_CATEGORY_CODES.invoiceOverdue: return '未回款金额'
    case EXCEPTION_CATEGORY_CODES.applyUnbilled: return '已结算申请金额'
    case EXCEPTION_CATEGORY_CODES.billUnpaid: return '未付清金额'
    case EXCEPTION_CATEGORY_CODES.cumulativeOverspend: return '累计超支金额'
    default: return '金额'
  }
}

/** 主金额列取值 (字段被 HIDE 时服务端整键不发 → 空串 → 显示 —) */
export function exceptionAmountValue(row: ReconcileException): string {
  switch (row.category) {
    case EXCEPTION_CATEGORY_CODES.invoicePendingLink: return row.invoiceAmount
    case EXCEPTION_CATEGORY_CODES.settleUninvoiced: return row.settleAmount
    case EXCEPTION_CATEGORY_CODES.invoiceDiff: return row.diffAmount
    case EXCEPTION_CATEGORY_CODES.receiptDiff: return row.diffAmount
    case EXCEPTION_CATEGORY_CODES.invoiceUnpaid:
    case EXCEPTION_CATEGORY_CODES.invoiceOverdue: return row.receivableAmount
    case EXCEPTION_CATEGORY_CODES.applyUnbilled: return row.applyAmount
    case EXCEPTION_CATEGORY_CODES.billUnpaid: return row.unpaidAmount
    case EXCEPTION_CATEGORY_CODES.cumulativeOverspend: return row.overAmount
    default: return ''
  }
}

export function exceptionAmountText(row: ReconcileException): string {
  const v = exceptionAmountValue(row)
  return v === '' ? '—' : moneyText(v)
}

interface ExceptionAmountItem {
  key: string
  label: string
  value: string
  misc: string
}

/** 详情金额分项 (仅展示服务端下发的非空金额; 隐藏/无值不造 0) */
export function exceptionAmountItems(row: ReconcileException): ExceptionAmountItem[] {
  const out: ExceptionAmountItem[] = []
  const add = (key: string, label: string, v: string, misc = ''): void => {
    if (v !== '') out.push({ key, label, value: moneyText(v), misc })
  }
  if (row.category === EXCEPTION_CATEGORY_CODES.receiptDiff) {
    add('invoiceAmount', '发票价税合计', row.invoiceAmount)
    add('receivableAmount', '实际到账金额', row.receivableAmount)
    add('diffAmount', '到账差额', row.diffAmount)
    return out
  }
  add('invoiceAmount', '发票价税合计', row.invoiceAmount)
  add('linkedAmount', '关联客户结算含税合计', row.linkedAmount)
  add('diffAmount', '结算开票差额', row.diffAmount, row.diffSide)
  add('confirmedDiff', '确认差额', row.confirmedDiff)
  add('settleAmount', '客户已结算金额', row.settleAmount)
  add('receivableAmount', '未回款金额', row.receivableAmount)
  add('customerSettledAmount', '累计客户结算', row.customerSettledAmount)
  add('supplierPaidAmount', '累计供应商实付', row.supplierPaidAmount)
  add('overAmount', '累计超支金额', row.overAmount)
  add('applyAmount', '已结算申请金额', row.applyAmount)
  add('billAmount', '结算单金额', row.billAmount)
  add('paidAmount', '已付金额', row.paidAmount)
  add('unpaidAmount', '未付清金额', row.unpaidAmount)
  return out
}

/** 列表结果摘要: 已确认人/时间优先, 其次说明, 再其次确认结论 */
export function exceptionResultText(
  row: Pick<ReconcileException, 'confirmedBy' | 'confirmedAt' | 'confirmedConclusion' | 'explanation'>,
): string {
  if (row.confirmedBy || row.confirmedAt) {
    return `确认：${row.confirmedBy || '—'}${row.confirmedAt ? ` ${row.confirmedAt}` : ''}`
  }
  if (row.confirmedConclusion) return `结论：${row.confirmedConclusion}`
  return row.explanation || '—'
}

/** 核对状态 badge 色档 (OaTable tone) */
export function exceptionCheckTone(check: string): string {
  if (check === RECON_CHECK_STATES.confirmed) return 'info'
  if (check === RECON_CHECK_STATES.matched) return 'up'
  if (check === RECON_CHECK_STATES.toConfirm) return 'warn'
  if (check === RECON_CHECK_STATES.pendingLink) return 'mute'
  return ''
}

/** 异常处理进度 badge 色档 (OaTable tone) */
export function exceptionProgressTone(progress: string): string {
  if (progress === RECON_PROGRESS_STATES.confirmed || progress === RECON_PROGRESS_STATES.resolved) {
    return 'up'
  }
  if (progress === RECON_PROGRESS_STATES.inProgress) return 'info'
  if (progress === RECON_PROGRESS_STATES.pending) return 'warn'
  return 'mute'
}

/** 逐票差异事项才可填写说明/财务确认 (其他待办/异常无差异操作) */
export function exceptionCanAct(row: Pick<ReconcileException, 'category' | 'checkStatus'>): boolean {
  return row.category === EXCEPTION_CATEGORY_CODES.invoiceDiff && reconCanAct(row)
}

/** 异常行 → 逐票差异弹窗口径 (复用填写说明/财务确认弹窗, 不改后端写端点) */
export function exceptionAsDiff(row: ReconcileException): ReconInvoiceDiff {
  return {
    id: row.key,
    invoiceId: row.refId || row.docNo,
    invoiceNo: row.docNo,
    invoiceVersion: null,
    issuedOn: '',
    proj: row.proj,
    projectName: row.projectName,
    customer: row.customerShort || row.customerName,
    customerName: row.customerName,
    customerShort: row.customerShort,
    invoiceAmount: row.invoiceAmount,
    linkedAmount: row.linkedAmount,
    diffAmount: row.diffAmount,
    diffSide: row.diffSide,
    checkStatus: row.checkStatus,
    progressStatus: row.progressStatus,
    basisVersion: row.basisVersion,
    linkedSettleIds: [],
    explanation: row.explanation,
    explainedBy: row.explainedBy,
    explainedAt: row.explainedAt,
    confirmedBy: row.confirmedBy,
    confirmedAt: row.confirmedAt,
    confirmedReason: row.confirmedReason,
    confirmedConclusion: row.confirmedConclusion,
    confirmedDiff: row.confirmedDiff,
    snapshots: row.snapshots,
    events: row.events,
  }
}

/** 差异历史事件状态流转文案 (空 = 无流转) */
export function exceptionEventRoute(ev: ReconDiffEvent): string {
  const check = ev.fromCheckStatus === ev.toCheckStatus
    ? '' : `${ev.fromCheckStatus} → ${ev.toCheckStatus}`
  const prog = ev.fromProgressStatus === ev.toProgressStatus
    ? '' : `${ev.fromProgressStatus || '—'} → ${ev.toProgressStatus || '—'}`
  return [check, prog].filter(Boolean).join('；')
}

/** 跳转原发票详情 (发票类异常: 收款管理-销项发票页签 ?doc= 直开详情抽屉) */
export function exceptionInvoiceLink(
  row: Pick<ReconcileException, 'refType' | 'refId' | 'docNo'>,
): string {
  if (row.refType !== 'invoice') return ''
  const id = row.refId || row.docNo
  if (!id) return ''
  const qs = new URLSearchParams({ tab: 'invoices', doc: id })
  return `/ar?${qs.toString()}`
}

/** 跳转统一业务时间线 (带项目与单据筛选; 累计超支按项目看全部留痕) */
export function exceptionTimelineLink(
  row: Pick<ReconcileException, 'proj' | 'projectCodes' | 'docNo' | 'category' | 'refType'>,
): string {
  const qs = new URLSearchParams()
  const proj = row.proj || row.projectCodes[0] || ''
  if (proj) qs.set('project', proj)
  const projectWide = row.category === EXCEPTION_CATEGORY_CODES.cumulativeOverspend
    || row.refType === 'project'
  if (row.docNo && !projectWide) qs.set('doc', row.docNo)
  const s = qs.toString()
  return s ? `/timeline?${s}` : '/timeline'
}
