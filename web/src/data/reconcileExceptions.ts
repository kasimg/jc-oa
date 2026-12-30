// 跨月对账异常与待办中心数据层 (reconcile ticket 10):
// 读 GET /api/reconcileExceptions (读键 reconcileExceptions, 独立于月份筛选) +
// GET /api/reconcileExceptionDetail (同读键, 单行 + 历史事件/确认快照/统一业务时间线).
// 服务端已过权限点/数据范围/字段脱敏; 壳 {rows, hiddenColumns}; 行字段被 HIDE 时整键不发.
// mock 轨零网络、初始空; 失败挂 BOOT_ERRORS 由页面警示条重试; 并发查询 reqSeq 只认最后一次.
import { reactive } from 'vue'
import { get } from '@/api/http'
import { BOOT_ERRORS, bootErrorText, listOf, logHydrate, numOrNull, objOf, str, stringsOf, unwrap, type Envelope } from '@/data/helpers'
import { timelineRowOf, type TimelineRow } from '@/data/bizTimeline'
import { reconDiffOf, type ReconDiffEvent, type ReconSnapshot } from '@/data/reconDiff'
import { domainOn } from '@/utils/apiDomains'
import { reqSeq } from '@/utils/reqSeq'

export const RECONCILE_EXCEPTION_API_ON: boolean = domainOn('reconcileExceptions')

const LIST_TAG = 'reconcileExceptions'
const DETAIL_TAG = 'reconcileExceptionDetail'

export interface ReconcileExceptionFilters {
  kind: string
  category: string
  project: string
  checkStatus: string
  progressStatus: string
  onlyOpen: string
  month: string
  asOf: string
}

export const EMPTY_RECONCILE_EXCEPTION_FILTERS: ReconcileExceptionFilters = {
  kind: '',
  category: '',
  project: '',
  checkStatus: '',
  progressStatus: '',
  onlyOpen: '',
  month: '',
  asOf: '',
}

export interface ReconcileException {
  key: string
  category: string
  categoryText: string
  kind: string
  kindText: string
  proj: string
  projectName: string
  projectCodes: string[]
  customerName: string
  customerShort: string
  refType: string
  refId: string
  docNo: string
  month: string
  period: string
  dueDate: string
  overdueDays: number | null
  checkStatus: string
  progressStatus: string
  basisVersion: number | null
  invoiceAmount: string
  linkedAmount: string
  diffAmount: string
  diffSide: string
  confirmedDiff: string
  explanation: string
  explainedBy: string
  explainedAt: string
  confirmedBy: string
  confirmedAt: string
  confirmedReason: string
  confirmedConclusion: string
  receivableAmount: string
  settleAmount: string
  customerSettledAmount: string
  overAmount: string
  applyAmount: string
  billAmount: string
  paidAmount: string
  unpaidAmount: string
  supplierPaidAmount: string
  supplierName: string
  payerName: string
  open: boolean
  events: ReconDiffEvent[]
  snapshots: ReconSnapshot[]
  timeline: TimelineRow[]
}

export const RECONCILE_EXCEPTION_ROWS = reactive<ReconcileException[]>([])
export const RECONCILE_EXCEPTION_HIDDEN = reactive<{ list: string[], detail: string[] }>({
  list: [],
  detail: [],
})
export const RECONCILE_EXCEPTION_DETAIL = reactive<{ value: ReconcileException | null }>({ value: null })

/** 后端异常/待办行 → 前端行 (逐键归一; 事件/快照走 ticket 07 同源归一, 时间线走 ticket 02 同源归一) */
export function reconcileExceptionOf(raw: Record<string, unknown>): ReconcileException {
  const diff = reconDiffOf(raw)
  return {
    key: str(raw.key),
    category: str(raw.category),
    categoryText: str(raw.categoryText),
    kind: str(raw.kind),
    kindText: str(raw.kindText),
    proj: str(raw.proj),
    projectName: str(raw.projectName),
    projectCodes: stringsOf(raw.projectCodes),
    customerName: str(raw.customerName),
    customerShort: str(raw.customerShort),
    refType: str(raw.refType),
    refId: str(raw.refId),
    docNo: str(raw.docNo),
    month: str(raw.month),
    period: str(raw.period),
    dueDate: str(raw.dueDate),
    overdueDays: numOrNull(raw.overdueDays),
    checkStatus: str(raw.checkStatus),
    progressStatus: str(raw.progressStatus),
    basisVersion: numOrNull(raw.basisVersion),
    invoiceAmount: str(raw.invoiceAmount),
    linkedAmount: str(raw.linkedAmount),
    diffAmount: str(raw.diffAmount),
    diffSide: str(raw.diffSide),
    confirmedDiff: str(raw.confirmedDiff),
    explanation: str(raw.explanation),
    explainedBy: str(raw.explainedBy),
    explainedAt: str(raw.explainedAt),
    confirmedBy: str(raw.confirmedBy),
    confirmedAt: str(raw.confirmedAt),
    confirmedReason: str(raw.confirmedReason),
    confirmedConclusion: str(raw.confirmedConclusion),
    receivableAmount: str(raw.receivableAmount),
    settleAmount: str(raw.settleAmount),
    customerSettledAmount: str(raw.customerSettledAmount),
    overAmount: str(raw.overAmount),
    applyAmount: str(raw.applyAmount),
    billAmount: str(raw.billAmount),
    paidAmount: str(raw.paidAmount),
    unpaidAmount: str(raw.unpaidAmount),
    supplierPaidAmount: str(raw.supplierPaidAmount),
    supplierName: str(raw.supplierName),
    payerName: str(raw.payerName),
    open: raw.open === true,
    events: diff.events,
    snapshots: diff.snapshots,
    timeline: listOf<unknown>(raw.timeline).flatMap((item) => {
      const obj = objOf(item)
      return obj ? [timelineRowOf(obj)] : []
    }),
  }
}

const FILTER_KEYS = ['kind', 'category', 'project', 'checkStatus', 'progressStatus',
  'onlyOpen', 'month', 'asOf'] as const

/** 列表筛选条件 → URL 查询串 (空条件不落键; month 仅作查询月上下文, 服务端不裁历史事项) */
export function exceptionQueryString(filters: Partial<ReconcileExceptionFilters> = {}): string {
  const qs = new URLSearchParams()
  for (const key of FILTER_KEYS) {
    const v = (filters[key] ?? '').trim()
    if (v) qs.set(key, v)
  }
  const s = qs.toString()
  return s ? `?${s}` : ''
}

/** 详情查询串: key + 影响账期评估的 month/asOf (kind/category 等只裁列表) */
export function exceptionDetailQueryString(key: string,
  filters: Partial<ReconcileExceptionFilters> = {}): string {
  const qs = new URLSearchParams()
  qs.set('key', key.trim())
  for (const keyName of ['month', 'asOf'] as const) {
    const v = (filters[keyName] ?? '').trim()
    if (v) qs.set(keyName, v)
  }
  return `?${qs.toString()}`
}

interface Shell {
  rows?: Record<string, unknown>[] | null
  hiddenColumns?: Record<string, string[]>
}

function hiddenOf(raw: unknown, key: string): string[] {
  const map = objOf(raw)
  return map ? stringsOf(map[key]) : []
}

const listSeq = reqSeq()
const detailSeq = reqSeq()

/** 按当前筛选拉异常/待办行 (真轨才发请求; 失败挂 BOOT_ERRORS, 不抛; 晚到响应丢弃) */
export async function loadReconcileExceptions(
  filters: Partial<ReconcileExceptionFilters> = {},
): Promise<void> {
  if (!RECONCILE_EXCEPTION_API_ON) return
  const seq = listSeq.next()
  try {
    const shell = unwrap(await get<Envelope<Shell>>(
      `/reconcileExceptions${exceptionQueryString(filters)}`), '读取对账异常与待办')
    if (!listSeq.isLatest(seq)) return
    delete BOOT_ERRORS[LIST_TAG]
    RECONCILE_EXCEPTION_HIDDEN.list = hiddenOf(shell.hiddenColumns, 'reconcileExceptions')
    if (!Array.isArray(shell.rows)) return
    RECONCILE_EXCEPTION_ROWS.splice(0, RECONCILE_EXCEPTION_ROWS.length,
      ...shell.rows.map(reconcileExceptionOf))
  } catch (e) {
    if (!listSeq.isLatest(seq)) return
    BOOT_ERRORS[LIST_TAG] = bootErrorText(e)
    logHydrate(LIST_TAG, e)
  }
}

/** 拉单行异常详情 (含历史事件/确认快照/统一业务时间线); 失败清空详情并挂 BOOT_ERRORS */
export async function loadReconcileExceptionDetail(key: string,
  filters: Partial<ReconcileExceptionFilters> = {}): Promise<void> {
  if (!RECONCILE_EXCEPTION_API_ON) return
  const seq = detailSeq.next()
  try {
    const shell = unwrap(await get<Envelope<Shell>>(
      `/reconcileExceptionDetail${exceptionDetailQueryString(key, filters)}`),
      '读取对账异常详情')
    if (!detailSeq.isLatest(seq)) return
    delete BOOT_ERRORS[DETAIL_TAG]
    RECONCILE_EXCEPTION_HIDDEN.detail = hiddenOf(shell.hiddenColumns, 'reconcileExceptions')
    const rows = Array.isArray(shell.rows) ? shell.rows : []
    RECONCILE_EXCEPTION_DETAIL.value = rows.length > 0
      ? reconcileExceptionOf(rows[0]!) : null
  } catch (e) {
    if (!detailSeq.isLatest(seq)) return
    RECONCILE_EXCEPTION_DETAIL.value = null
    BOOT_ERRORS[DETAIL_TAG] = bootErrorText(e)
    logHydrate(DETAIL_TAG, e)
  }
}
