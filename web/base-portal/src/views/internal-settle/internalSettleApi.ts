// 基地门户内部结算 API 层（08 号工单）
// 复用既有 /api/base-operating/internal-settlement/* 读写接口，
// 并对接门户专用审批通过参考产量聚合接口 GET /api/base-portal/internal-settle/approved-yield-ref。
// 严守 fail-closed：强制 baseId 必填，阻断外部开票与对外付款标记。
import { get, post } from '@/api/http'
import { unwrap } from '@/data/helpers'
import type { Envelope } from '@/data/helpers'
import type {
  InternalSettleDetail,
  InternalSettleHeaderRow,
  InternalSettleMountedDetail,
  InternalSettleOptions,
  InternalSettleStatus,
} from '@/data/baseOperatingInternalSettle'
import type {
  ApprovedYieldRefRow,
  InternalSettleGridHeaderRow,
  InternalSettleGridLineRow,
} from './internalSettleModel'

interface ReadShell<T> {
  rows: T[]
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

function normalizeStatus(raw: unknown): InternalSettleStatus {
  const val = text(raw)
  if (val === 'SETTLED' || val === 'SETTLED_ZERO') return val
  return 'UNSETTLED'
}

export function mapHeaderToGridRow(raw: InternalSettleHeaderRow): InternalSettleGridHeaderRow {
  const status = normalizeStatus(raw.status)
  return {
    id: raw.id == null ? null : String(raw.id),
    projectId: text(raw.projectId),
    projectCode: text(raw.projectCode),
    projectName: text(raw.projectName),
    baseId: text(raw.baseId),
    baseName: text(raw.baseName),
    attributionMonth: text(raw.attributionMonth),
    activeLineCount: num(raw.activeLineCount),
    amountTotal: text(raw.amountTotal || '0.00'),
    approvedQtyTotal: 0,
    approvedYieldRefTotal: 0,
    personalOverrunTotal: 0,
    status,
    statusText: text(raw.statusText) || (status === 'SETTLED' ? '已结算' : status === 'SETTLED_ZERO' ? '已结算 0 元' : '未结算'),
    mountedCount: num(raw.mountedCount),
    canEdit: Boolean(raw.canEdit),
    externalInvoice: false,
    externalPayment: false,
  }
}

export function mapDetailLinesToGridRows(detail: InternalSettleDetail): InternalSettleGridLineRow[] {
  const header = detail.header
  return (detail.lines ?? []).map((line) => ({
    id: text(line.id),
    settlementId: text(line.settlementId),
    projectId: text(header.projectId),
    projectCode: text(header.projectCode),
    baseId: text(header.baseId),
    attributionMonth: text(header.attributionMonth),
    pricingDetailId: text(line.pricingDetailId),
    comboText: text(line.comboText) || `${line.stage} · ${line.dataType} · ${line.unit}`,
    unit: text(line.unit),
    approvedYieldRefQty: num(line.refDailyQty),
    refDailyQty: num(line.refDailyQty),
    approvedQty: num(line.approvedQty),
    personalOverrunQty: 0,
    unitPrice: text(line.unitPrice || '0.00'),
    coef: num(line.coef || 100),
    bonus: text(line.bonus || '0.00'),
    lineAmount: text(line.lineAmount || '0.00'),
    remark: text(line.remark),
  }))
}

export async function loadPortalInternalSettleHeaders(params: {
  baseId: string
  ym?: string
  status?: string
  kw?: string
}): Promise<InternalSettleGridHeaderRow[]> {
  const baseId = requireBaseId(params.baseId)
  const qs = new URLSearchParams({ baseId })
  if (params.ym) qs.set('ym', params.ym)
  if (params.status && params.status !== 'all') qs.set('status', params.status)
  if (params.kw?.trim()) qs.set('kw', params.kw.trim())
  const env = await get<Envelope<ReadShell<InternalSettleHeaderRow>>>(
    `/base-operating/internal-settlement/list?${qs.toString()}`,
  )
  const rows = unwrap(env, '查询内部结算月单列表').rows ?? []
  return rows.map(mapHeaderToGridRow)
}

export async function loadApprovedYieldRefs(params: {
  baseId: string
  ym: string
  projectId?: string
}): Promise<ApprovedYieldRefRow[]> {
  const baseId = requireBaseId(params.baseId)
  if (!params.ym.trim()) throw new Error('请先选择结算自然月（yyyy-MM）')
  const qs = new URLSearchParams({ baseId, ym: params.ym.trim() })
  if (params.projectId) qs.set('projectId', params.projectId)
  const env = await get<Envelope<ReadShell<Record<string, unknown>>>>(
    `/base-portal/internal-settle/approved-yield-ref?${qs.toString()}`,
  )
  const rows = unwrap(env, '读取审批通过参考完成量').rows ?? []
  return rows.map((raw) => ({
    projectId: text(raw.projectId),
    pricingDetailId: text(raw.pricingDetailId),
    ym: text(raw.ym),
    approvedYieldQty: num(raw.approvedYieldQty),
    approvedEntryCount: num(raw.approvedEntryCount),
    employeeCount: num(raw.employeeCount),
    personalOverrunExcluded: Boolean(raw.personalOverrunExcluded ?? true),
  }))
}

export async function loadPortalInternalSettleOptions(params: {
  baseId: string
  projectCode?: string
  ym?: string
}): Promise<InternalSettleOptions> {
  const baseId = requireBaseId(params.baseId)
  const qs = new URLSearchParams({ baseId })
  if (params.projectCode) qs.set('projectCode', params.projectCode)
  if (params.ym) qs.set('ym', params.ym)
  const env = await get<Envelope<ReadShell<InternalSettleOptions>>>(
    `/base-operating/internal-settlement/options?${qs.toString()}`,
  )
  const first = unwrap(env, '读取内部结算可选项').rows[0]
  return first ?? { projects: [], bases: [], mountedDetails: [] as InternalSettleMountedDetail[] }
}

export async function loadPortalInternalSettleDetail(params: {
  baseId: string
  settlementId?: string
  projectCode?: string
  ym?: string
}): Promise<InternalSettleDetail> {
  const baseId = requireBaseId(params.baseId)
  const qs = new URLSearchParams({ baseId })
  if (params.settlementId) qs.set('settlementId', params.settlementId)
  if (params.projectCode) qs.set('projectCode', params.projectCode)
  if (params.ym) qs.set('ym', params.ym)
  const env = await get<Envelope<ReadShell<InternalSettleDetail>>>(
    `/base-operating/internal-settlement/detail?${qs.toString()}`,
  )
  const detail = unwrap(env, '读取内部结算月单详情').rows[0]
  if (!detail) throw new Error('内部结算月单不存在')
  return detail
}

export interface PortalSaveInternalSettlePayload {
  lineId?: string
  baseId: string
  projectCode: string
  attributionMonth: string
  pricingDetailId: string
  approvedQty: string
  unitPrice: string
  coef: number
  bonus: string
  remark?: string
  reason?: string
  externalInvoice?: boolean
  externalPayment?: boolean
}

export async function savePortalInternalSettleLine(
  payload: PortalSaveInternalSettlePayload,
): Promise<InternalSettleDetail> {
  const baseId = requireBaseId(payload.baseId)
  if (payload.externalInvoice) {
    throw new Error('内部结算禁止进入外部开票池')
  }
  if (payload.externalPayment) {
    throw new Error('内部结算禁止进入对外付款池')
  }
  const env = await post<Envelope<InternalSettleDetail>>(
    '/base-operating/internal-settlement/line/save',
    {
      lineId: payload.lineId,
      baseId,
      projectCode: payload.projectCode,
      attributionMonth: payload.attributionMonth,
      pricingDetailId: payload.pricingDetailId,
      approvedQty: payload.approvedQty,
      unitPrice: payload.unitPrice,
      coef: payload.coef,
      bonus: payload.bonus,
      remark: payload.remark,
      reason: payload.reason,
    },
  )
  return unwrap(env, '保存内部结算明细')
}

export async function deletePortalInternalSettleLine(payload: {
  baseId: string
  lineId: string
  reason: string
}): Promise<InternalSettleDetail> {
  requireBaseId(payload.baseId)
  if (!payload.reason.trim()) throw new Error('删除内部结算明细须填写原因')
  const env = await post<Envelope<InternalSettleDetail>>(
    '/base-operating/internal-settlement/line/delete',
    {
      lineId: payload.lineId,
      reason: payload.reason.trim(),
    },
  )
  return unwrap(env, '软删除内部结算明细')
}
