// 基地内部结算月单、明细与更正留痕数据层 (V459 ticket 05):
//   GET  /base-operating/internal-settlement/list    -> 月单列表（含未结算挂载项）
//   GET  /base-operating/internal-settlement/options -> 可选项目/基地与挂载明细当月日报参考量
//   GET  /base-operating/internal-settlement/detail  -> 月单详情、挂载参考量、生效明细与更正留痕
//   GET  /base-operating/internal-settlement/logs    -> 更正留痕记录
//   POST /base-operating/internal-settlement/line/save|delete
import { reactive } from 'vue'
import { get, post } from '@/api/http'
import { BOOT_ERRORS, assertApiOn, bootErrorText, logHydrate, unwrap } from '@/data/helpers'
import type { Envelope } from '@/data/helpers'
import { domainOn } from '@/utils/apiDomains'
import { reqSeq } from '@/utils/reqSeq'

const API_ON: boolean = domainOn('baseOperating')
export const INTERNAL_SETTLE_BOOT_TAG = 'baseOperatingInternalSettlements'

export type InternalSettleStatus = 'UNSETTLED' | 'SETTLED_ZERO' | 'SETTLED'

export const INTERNAL_SETTLE_STATUS_OPTIONS: readonly { v: InternalSettleStatus; t: string }[] = [
  { v: 'UNSETTLED', t: '未结算' },
  { v: 'SETTLED_ZERO', t: '已结算 0 元' },
  { v: 'SETTLED', t: '已结算' },
]

export interface InternalSettleHeaderRow {
  id: string | null
  projectId: string
  projectCode: string
  projectName: string
  baseId: string
  baseName: string
  attributionMonth: string
  activeLineCount: number
  amountTotal: string
  status: InternalSettleStatus
  statusText: string
  mountedCount: number
  canEdit: boolean
}

export interface InternalSettleMountedDetail {
  detailId: string
  projectId: string
  projectCode: string
  projectName: string
  baseId: string
  baseName: string
  stage: string
  dataType: string
  unit: string
  queue: string
  comboText: string
  baseApPrice: string
  refDailyQty: string
  taskCount: number
  activeLineCount: number
}

export interface InternalSettleLine {
  id: string
  settlementId: string
  pricingDetailId: string
  stage: string
  dataType: string
  unit: string
  queue: string
  comboText: string
  refDailyQty: string
  snapshotRefDailyQty: string
  approvedQty: string
  unitPrice: string
  coef: number
  bonus: string
  rawAmount: string
  lineAmount: string
  ruleVersion: string
  remark: string
  updatedAt: string
}

export interface InternalSettleLog {
  id: string
  settlementId: string
  lineId: string | null
  action: 'CREATE_LINE' | 'UPDATE_LINE' | 'DELETE_LINE'
  actionText: string
  reason: string
  beforeSnapshot: string | null
  afterSnapshot: string | null
  headerTotalBefore: string
  headerTotalAfter: string
  operatorId: string | null
  operatorName: string
  createdAt: string
}

export interface InternalSettleDetail {
  header: InternalSettleHeaderRow
  mountedDetails: InternalSettleMountedDetail[]
  lines: InternalSettleLine[]
  logs: InternalSettleLog[]
  canEdit: boolean
}

export interface InternalSettleOptions {
  projects: { id: string; code: string; name: string }[]
  bases: { id: string; baseName: string; code: string }[]
  mountedDetails: InternalSettleMountedDetail[]
}

export interface InternalSettleQueryFilter {
  baseId?: string
  projectCode?: string
  ym?: string
  status?: string
  kw?: string
}

export const INTERNAL_SETTLE_HEADERS = reactive<InternalSettleHeaderRow[]>([])
let lastFilter: InternalSettleQueryFilter = {}
const listSeq = reqSeq()

export function internalSettleStatusBadge(status: InternalSettleStatus): 'up' | 'warn' | 'mute' {
  if (status === 'SETTLED') return 'up'
  if (status === 'SETTLED_ZERO') return 'warn'
  return 'mute'
}

export function internalSettleActionBadge(action: InternalSettleLog['action']): 'up' | 'warn' | 'down' {
  if (action === 'DELETE_LINE') return 'down'
  if (action === 'UPDATE_LINE') return 'warn'
  return 'up'
}

export async function loadInternalSettlements(
  filter: InternalSettleQueryFilter,
): Promise<InternalSettleHeaderRow[]> {
  lastFilter = { ...filter }
  assertApiOn(API_ON, '基地内部结算', '查询月单列表')
  const my = listSeq.next()
  try {
    const qs = new URLSearchParams()
    if (filter.baseId) qs.set('baseId', filter.baseId)
    if (filter.projectCode) qs.set('projectCode', filter.projectCode)
    if (filter.ym) qs.set('ym', filter.ym)
    if (filter.status) qs.set('status', filter.status)
    if (filter.kw?.trim()) qs.set('kw', filter.kw.trim())
    const suffix = qs.toString() ? `?${qs.toString()}` : ''
    const env = await get<Envelope<{ rows: InternalSettleHeaderRow[] }>>(
      `/base-operating/internal-settlement/list${suffix}`,
    )
    const rows = unwrap(env, '查询基地内部结算月单').rows
    if (!listSeq.isLatest(my)) return rows
    INTERNAL_SETTLE_HEADERS.splice(0, INTERNAL_SETTLE_HEADERS.length, ...rows)
    delete BOOT_ERRORS[INTERNAL_SETTLE_BOOT_TAG]
    logHydrate(INTERNAL_SETTLE_BOOT_TAG, rows.length)
    return rows
  } catch (e) {
    if (listSeq.isLatest(my)) {
      INTERNAL_SETTLE_HEADERS.splice(0, INTERNAL_SETTLE_HEADERS.length)
      BOOT_ERRORS[INTERNAL_SETTLE_BOOT_TAG] = bootErrorText(e)
    }
    throw e
  }
}

export async function fetchInternalSettleOptions(params: {
  baseId?: string
  projectCode?: string
  ym?: string
}): Promise<InternalSettleOptions> {
  assertApiOn(API_ON, '基地内部结算', '读取可选项')
  const qs = new URLSearchParams()
  if (params.baseId) qs.set('baseId', params.baseId)
  if (params.projectCode) qs.set('projectCode', params.projectCode)
  if (params.ym) qs.set('ym', params.ym)
  const suffix = qs.toString() ? `?${qs.toString()}` : ''
  const env = await get<Envelope<{ rows: InternalSettleOptions[] }>>(
    `/base-operating/internal-settlement/options${suffix}`,
  )
  return unwrap(env, '读取内部结算可选项').rows[0] ?? { projects: [], bases: [], mountedDetails: [] }
}

export async function fetchInternalSettleDetail(params: {
  settlementId?: string
  baseId?: string
  projectCode?: string
  ym?: string
}): Promise<InternalSettleDetail> {
  assertApiOn(API_ON, '基地内部结算', '查询月单详情')
  const qs = new URLSearchParams()
  if (params.settlementId) qs.set('settlementId', params.settlementId)
  if (params.baseId) qs.set('baseId', params.baseId)
  if (params.projectCode) qs.set('projectCode', params.projectCode)
  if (params.ym) qs.set('ym', params.ym)
  const env = await get<Envelope<{ rows: InternalSettleDetail[] }>>(
    `/base-operating/internal-settlement/detail?${qs.toString()}`,
  )
  const detail = unwrap(env, '读取内部结算月单详情').rows[0]
  if (!detail) {
    throw new Error('内部结算月单不存在')
  }
  return detail
}

export async function fetchInternalSettleLogs(params: {
  settlementId?: string
  baseId?: string
  projectCode?: string
  ym?: string
}): Promise<InternalSettleLog[]> {
  assertApiOn(API_ON, '基地内部结算', '查询更正留痕')
  const qs = new URLSearchParams()
  if (params.settlementId) qs.set('settlementId', params.settlementId)
  if (params.baseId) qs.set('baseId', params.baseId)
  if (params.projectCode) qs.set('projectCode', params.projectCode)
  if (params.ym) qs.set('ym', params.ym)
  const env = await get<Envelope<{ rows: InternalSettleLog[] }>>(
    `/base-operating/internal-settlement/logs?${qs.toString()}`,
  )
  return unwrap(env, '读取内部结算更正留痕').rows
}

export interface SaveInternalSettleLinePayload {
  lineId?: string
  projectCode: string
  baseId: string
  attributionMonth: string
  pricingDetailId: string
  approvedQty: string
  unitPrice: string
  coef: number
  bonus: string
  remark?: string
  reason?: string
}

export async function saveInternalSettleLine(
  payload: SaveInternalSettleLinePayload,
): Promise<InternalSettleDetail> {
  assertApiOn(API_ON, '基地内部结算', '保存明细')
  const env = await post<Envelope<InternalSettleDetail>>(
    '/base-operating/internal-settlement/line/save',
    payload,
  )
  const detail = unwrap(env, '保存内部结算明细')
  if (lastFilter.baseId || lastFilter.projectCode) {
    void loadInternalSettlements(lastFilter).catch(() => {})
  }
  return detail
}

export async function deleteInternalSettleLine(payload: {
  lineId: string
  reason: string
}): Promise<InternalSettleDetail> {
  assertApiOn(API_ON, '基地内部结算', '删除明细')
  const env = await post<Envelope<InternalSettleDetail>>(
    '/base-operating/internal-settlement/line/delete',
    payload,
  )
  const detail = unwrap(env, '软删除内部结算明细')
  if (lastFilter.baseId || lastFilter.projectCode) {
    void loadInternalSettlements(lastFilter).catch(() => {})
  }
  return detail
}
