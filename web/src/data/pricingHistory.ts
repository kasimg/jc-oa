// 历史计价台账数据层 (operating-accounts ticket 06):
// 读 GET /api/pricingHistory (读键 pricingHistory; 支持 project/customer/supplier/from/to/dataType/unit/
// condition/side/entryKind); 导出 POST /api/pricingHistory/export (写点 pricingHistory.export).
// 服务端已做权限/项目范围裁行与字段脱敏, 壳 {rows, hiddenColumns}; 隐藏字段整键不发.
import { reactive } from 'vue'
import { fetchBlob, get } from '@/api/http'
import {
  BOOT_ERRORS, assertApiOn, bootErrorText, listOf, logHydrate, numOrNull, objOf, str, stringsOf,
  trimText, unwrap, type Envelope,
} from '@/data/helpers'
import { domainOn } from '@/utils/apiDomains'
import { downloadBlob } from '@/utils/csv'
import { nowStr, sessionAccount, sessionName, todayText } from '@/utils/format'
import { reqSeq } from '@/utils/reqSeq'

const PRICING_HISTORY_API_ON: boolean = domainOn('pricingHistory')
const TAG = 'pricingHistory'

interface PricingHistoryCondition {
  name: string
  value: string
}

export interface PricingHistoryQuery {
  project: string
  customer: string
  supplier: string
  base?: string
  from: string
  to: string
  dataType: string
  unit: string
  condition: string
  side: string
  entryKind: string
  customerPricingId: string
  executionDetailId?: string
  id?: string
}

export const EMPTY_PRICING_HISTORY_QUERY: PricingHistoryQuery = {
  project: '', customer: '', supplier: '', base: '', from: '', to: '', dataType: '', unit: '', condition: '',
  side: '', entryKind: '', customerPricingId: '', executionDetailId: '',
}

export interface PricingHistoryRow {
  id: string
  side: string
  sideText: string
  entryKind: string
  entryKindText: string
  bizDate: string
  period: string
  applicableFrom: string
  applicableTo: string
  counterpartyId: string
  counterpartyName: string
  customerId: string
  customerName: string
  supplierId: string
  supplierName: string
  baseId: string
  baseName: string
  projectId: string
  projectCode: string
  projectName: string
  industry: string
  owner: string
  pm: string
  stage: string
  dataType: string
  unit: string
  queue: string
  conditions: PricingHistoryCondition[]
  rawNote: string
  sourceDocKind: string
  sourceDocKindText: string
  sourceDocId: string
  sourceDocCode: string
  sourceLineRef: string
  sourceVersion: number
  customerPricingId: string
  executionDetailId: string
  arPrice: string
  customerAmount: string
  estQty: string
  qty: string
  execRefPrice: string
  execSettlePrice: string
  priceBasis: string
  manualOverride: boolean
  coef: number | null
  bonus: string
  finalAmount: string
  priceField: string
  priceBefore: string
  priceAfter: string
  effectiveAt: string
  operatorName: string
  changeReason: string
  calcBasis: Record<string, unknown> | null
  snapshot: Record<string, unknown> | null
  missing: string[]
}

export const PRICING_HISTORY_ROWS = reactive<PricingHistoryRow[]>([])
export const PRICING_HISTORY_HIDDEN = reactive<{ list: string[] }>({ list: [] })

const querySeq = reqSeq()
let lastQuery: PricingHistoryQuery = { ...EMPTY_PRICING_HISTORY_QUERY }

const FILTER_KEYS = [
  'project', 'customer', 'supplier', 'base', 'from', 'to', 'dataType', 'unit', 'condition', 'side',
  'entryKind', 'customerPricingId', 'executionDetailId',
] as const

export function pricingHistoryQueryString(query: Partial<PricingHistoryQuery> = {}): string {
  const qs = new URLSearchParams()
  for (const key of FILTER_KEYS) {
    const v = trimText(query[key])
    if (v) qs.set(key, v)
  }
  const text = qs.toString()
  return text ? `?${text}` : ''
}

function conditionOf(raw: unknown): PricingHistoryCondition {
  const r = objOf(raw) ?? {}
  return { name: str(r.name), value: str(r.value) }
}

export function pricingHistoryRowOf(raw: Record<string, unknown>): PricingHistoryRow {
  return {
    id: str(raw.id),
    side: str(raw.side),
    sideText: str(raw.sideText),
    entryKind: str(raw.entryKind),
    entryKindText: str(raw.entryKindText),
    bizDate: str(raw.bizDate),
    period: str(raw.period),
    applicableFrom: str(raw.applicableFrom),
    applicableTo: str(raw.applicableTo),
    counterpartyId: str(raw.counterpartyId),
    counterpartyName: str(raw.counterpartyName),
    customerId: str(raw.customerId),
    customerName: str(raw.customerName),
    supplierId: str(raw.supplierId),
    supplierName: str(raw.supplierName),
    baseId: str(raw.baseId),
    baseName: str(raw.baseName),
    projectId: str(raw.projectId),
    projectCode: str(raw.projectCode),
    projectName: str(raw.projectName),
    industry: str(raw.industry),
    owner: str(raw.owner),
    pm: str(raw.pm),
    stage: str(raw.stage),
    dataType: str(raw.dataType),
    unit: str(raw.unit),
    queue: str(raw.queue),
    conditions: listOf<unknown>(raw.conditions).map(conditionOf),
    rawNote: str(raw.rawNote),
    sourceDocKind: str(raw.sourceDocKind),
    sourceDocKindText: str(raw.sourceDocKindText),
    sourceDocId: str(raw.sourceDocId),
    sourceDocCode: str(raw.sourceDocCode),
    sourceLineRef: str(raw.sourceLineRef),
    sourceVersion: numOrNull(raw.sourceVersion) ?? 1,
    customerPricingId: str(raw.customerPricingId),
    executionDetailId: str(raw.executionDetailId),
    arPrice: str(raw.arPrice),
    customerAmount: str(raw.customerAmount),
    estQty: str(raw.estQty),
    qty: str(raw.qty),
    execRefPrice: str(raw.execRefPrice),
    execSettlePrice: str(raw.execSettlePrice),
    priceBasis: str(raw.priceBasis),
    manualOverride: raw.manualOverride === true,
    coef: numOrNull(raw.coef),
    bonus: str(raw.bonus),
    finalAmount: str(raw.finalAmount),
    priceField: str(raw.priceField),
    priceBefore: str(raw.priceBefore),
    priceAfter: str(raw.priceAfter),
    effectiveAt: str(raw.effectiveAt),
    operatorName: str(raw.operatorName),
    changeReason: str(raw.changeReason),
    calcBasis: objOf(raw.calcBasis),
    snapshot: objOf(raw.snapshot),
    missing: stringsOf(raw.missing),
  }
}

export function pricingHistoryConditionsText(row: PricingHistoryRow): string {
  return row.conditions.map((c) => `${c.name}=${c.value}`).join('; ')
}

const MISSING_TEXT: Record<string, string> = {
  project: '项目归属缺失', industry: '行业缺失', owner: '负责人缺失',
  ar_price: '客户侧单价缺失', customer_settle_price: '客户结算单价缺失', qty: '数量缺失',
  customer_pricing_ownership: '客户计价行归属缺失', exec_ref_price: '执行参考价缺失',
  price_source: '取价来源缺失', applicable_period: '适用期间缺失',
  customer_archive: '客户档案缺失', ownership: '归属缺失',
}

export function pricingHistoryMissingText(row: PricingHistoryRow): string {
  return row.missing.map((m) => MISSING_TEXT[m] || m).join('、')
}

/** 调价/报价缺失一律显示「未知」, 禁止用现价回填原价 */
export function pricingHistoryPriceText(
  row: PricingHistoryRow,
  field: 'arPrice' | 'execRefPrice' | 'priceBefore' | 'priceAfter',
): string {
  const raw = row[field]
  if (raw) return raw
  if (field === 'arPrice' && row.missing.includes('ar_price')) return '未知'
  if (field === 'execRefPrice' && row.missing.includes('exec_ref_price')) return '未知'
  if ((field === 'priceBefore' || field === 'priceAfter')
    && (row.missing.includes('ar_price') || row.missing.includes('exec_ref_price'))) return '未知'
  return '—'
}

// —— mock 轨调价台账 (与后端同规则: 客户侧/执行侧可见性, 按客户计价行/侧别/记录类型过滤, 缺失旧价保持未知) ——

export interface MockPriceRow {
  id?: string
  customerPricingId?: string
  customerStageId?: string | null
  customerStageName?: string
  type?: string
  unit?: string
  queue?: string | null
  remark?: string | null
  ar?: number | '' | null
  stages?: Array<{
    stage?: string
    details?: Array<{
      id?: string
      comboId?: string
      customerPricingId?: string
      type?: string
      unit?: string
      queue?: string | null
      remark?: string | null
      ap?: number | '' | null
    }>
  }>
}

export interface MockPriceChangeInput {
  projectId: string
  projectName?: string
  customerId?: string
  customerName?: string
  side: 'customer' | 'execution'
  entryKind?: string
  customerPricingId?: string
  executionDetailId?: string
  baseId?: string
  baseName?: string
  stage?: string
  dataType?: string
  unit?: string
  queue?: string
  priceField: string
  priceBefore?: number | string | null
  priceAfter?: number | string | null
  operatorName?: string
  changeReason?: string
  effectiveAt?: string
  missing?: string[]
}

const CUSTOMER_SIDE_BASES = new Set(['business', 'finance', 'admin', 'bdirector', 'gm', 'pdirector', 'odirector'])

function seedMockPricingHistory(): PricingHistoryRow[] {
  const row = pricingHistoryRowOf({
    id: 'mock-ph-1', side: 'customer', sideText: '客户侧', entryKind: 'price_change',
    entryKindText: '价格变动', bizDate: '2026-08-01', priceField: 'ar_price',
    priceBefore: '', priceAfter: '1.5', missing: ['ar_price'],
    effectiveAt: '2026-08-01 10:00:00', operatorName: '管理员', changeReason: '历史导入',
    projectId: 'PRJ-D101', projectCode: 'PRJ-D101', projectName: '[演示]快手·短视频内容审核三期',
    customerId: 'C101', customerName: '[演示]快手科技(北京)有限公司', customerPricingId: 'cp-1',
    stage: '标注', dataType: '内容审核', unit: '条', queue: '',
  })
  return [row]
}

export const MOCK_PRICING_HISTORY: PricingHistoryRow[] = reactive(seedMockPricingHistory())
let mockPriceSeq = MOCK_PRICING_HISTORY.length

export function resetMockPricingHistory(): void {
  MOCK_PRICING_HISTORY.splice(0, MOCK_PRICING_HISTORY.length, ...seedMockPricingHistory())
  mockPriceSeq = MOCK_PRICING_HISTORY.length
}

function priceTextOf(v: number | string | null | undefined): string {
  if (v == null || v === '') return ''
  return String(v)
}

function numericPrice(v: number | string | null | undefined): number | null {
  if (v == null || v === '') return null
  const n = Number(v)
  return Number.isFinite(n) ? n : null
}

export function recordMockPriceChange(input: MockPriceChangeInput): PricingHistoryRow {
  const before = priceTextOf(input.priceBefore)
  const after = priceTextOf(input.priceAfter)
  const missing = [...(input.missing ?? [])]
  if (!before && (input.side === 'customer' ? input.entryKind === 'price_change' && input.priceField === 'ar_price'
    : input.priceField === 'exec_ref_price') && !missing.includes(
    input.priceField === 'ar_price' ? 'ar_price' : 'exec_ref_price')) {
    missing.push(input.priceField === 'ar_price' ? 'ar_price' : 'exec_ref_price')
  }
  const effectiveAt = input.effectiveAt ?? nowStr()
  const row = pricingHistoryRowOf({
    id: `mock-ph-${++mockPriceSeq}`,
    side: input.side,
    sideText: input.side === 'customer' ? '客户侧' : '执行侧',
    entryKind: input.entryKind ?? 'price_change',
    entryKindText: (input.entryKind ?? 'price_change') === 'price_change' ? '价格变动' : '',
    bizDate: effectiveAt.slice(0, 10),
    effectiveAt,
    priceField: input.priceField,
    priceBefore: before,
    priceAfter: after,
    missing,
    operatorName: input.operatorName ?? sessionName(),
    changeReason: input.changeReason ?? '',
    projectId: input.projectId,
    projectCode: input.projectId,
    projectName: input.projectName ?? '',
    customerId: input.customerId ?? '',
    customerName: input.customerName ?? '',
    customerPricingId: input.customerPricingId ?? '',
    executionDetailId: input.executionDetailId ?? '',
    baseId: input.baseId ?? '',
    baseName: input.baseName ?? '',
    counterpartyId: input.baseId ?? '',
    counterpartyName: input.baseName ?? '',
    stage: input.stage ?? '',
    dataType: input.dataType ?? '',
    unit: input.unit ?? '',
    queue: input.queue ?? '',
  })
  MOCK_PRICING_HISTORY.push(row)
  return row
}

function mockRoleBase(): string {
  const acct = sessionAccount()
  if (!acct) return ''
  if (acct.base) return acct.base
  if (Array.isArray(acct.menus) && acct.menus.includes('*')) return 'admin'
  const role = String(acct.role ?? '')
  if (role === '管理员') return 'admin'
  if (role === '财务') return 'finance'
  if (role.includes('商务')) return 'business'
  if (role.includes('项目经理')) return 'pm'
  if (role.includes('供应商')) return 'supplier'
  return ''
}

function mockCanViewCustomerSide(): boolean {
  const base = mockRoleBase()
  if (!base) return true
  return CUSTOMER_SIDE_BASES.has(base)
}

/** mock 调价台账过滤 (对齐 PricingHistoryQueryService: 侧别可见性/项目/客户计价行/记录类型/日期/维度) */
export function queryMockPricingHistory(query: Partial<PricingHistoryQuery> = {}): PricingHistoryRow[] {
  const customerSide = mockCanViewCustomerSide()
  const side = trimText(query.side)
  const project = trimText(query.project)
  const from = trimText(query.from)
  const to = trimText(query.to)
  const exact = (value: string, filter: string | undefined): boolean => {
    const text = trimText(filter)
    return !text || text === value.trim()
  }
  return MOCK_PRICING_HISTORY.filter((row) => {
    if (!customerSide && row.side !== 'execution') return false
    if (side && row.side !== side) return false
    if (!exact(row.id, query.id)) return false
    if (!exact(row.customerPricingId, query.customerPricingId)) return false
    if (!exact(row.executionDetailId, query.executionDetailId)) return false
    if (!exact(row.entryKind, query.entryKind)) return false
    if (project && row.projectCode !== project && !row.projectName.includes(project)) return false
    const customer = trimText(query.customer)
    if (customer && row.customerId !== customer && !row.customerName.includes(customer)
      && !(row.side === 'customer' && row.counterpartyName.includes(customer))) return false
    const supplier = trimText(query.supplier)
    if (supplier && row.supplierId !== supplier && !row.supplierName.includes(supplier)
      && !(!row.baseId && row.counterpartyName.includes(supplier))) return false
    const base = trimText(query.base)
    if (base && row.baseId !== base && !row.baseName.includes(base)) return false
    if (from || to) {
      if (!row.bizDate) return false
      if (from && row.bizDate < from) return false
      if (to && row.bizDate > to) return false
    }
    if (!exact(row.dataType, query.dataType)) return false
    if (!exact(row.unit, query.unit)) return false
    const condition = trimText(query.condition)
    if (condition && !row.conditions.some((c) => c.name.includes(condition) || c.value.includes(condition))) {
      return false
    }
    return true
  })
}

/** mock 轨项目调价落账: 已有承接单价/执行参考价变化时追加 price_change (首次填入不记调价) */
export function recordMockProjectPriceChanges(
  project: { id: string; name?: string; customer?: string; customerName?: string },
  beforeRows: readonly MockPriceRow[],
  afterRows: readonly MockPriceRow[],
  reason = '',
): void {
  const oldByKey = new Map<string, MockPriceRow>()
  for (const row of beforeRows) {
    oldByKey.set(String(row.customerPricingId ?? row.id ?? ''), row)
  }
  for (const row of afterRows) {
    const cpId = String(row.customerPricingId ?? row.id ?? '')
    const old = oldByKey.get(cpId)
    if (!old) continue
    const oldAr = numericPrice(old.ar)
    const newAr = numericPrice(row.ar)
    if (oldAr !== null && (newAr === null || Math.abs(oldAr - newAr) > 1e-12)) {
      recordMockPriceChange({
        projectId: project.id, projectName: project.name ?? '', customerId: project.customer ?? '',
        customerName: project.customerName ?? project.customer ?? '',
        side: 'customer', customerPricingId: cpId, priceField: 'ar_price',
        priceBefore: oldAr, priceAfter: newAr, changeReason: reason,
        stage: old.customerStageName ?? '', dataType: row.type ?? '', unit: row.unit ?? '',
        queue: String(row.queue ?? ''),
      })
    }
    const oldDetails = (old.stages ?? []).flatMap((s) => s.details ?? [])
    const newDetails = (row.stages ?? []).flatMap((s) => s.details ?? [])
    for (const detail of newDetails) {
      const detailId = String(detail.id ?? detail.comboId ?? '')
      if (!detailId) continue
      const oldDetail = oldDetails.find((d) => String(d.id ?? d.comboId ?? '') === detailId)
      if (!oldDetail) continue
      const oldAp = numericPrice(oldDetail.ap)
      const newAp = numericPrice(detail.ap)
      if (oldAp !== null && (newAp === null || Math.abs(oldAp - newAp) > 1e-12)) {
        recordMockPriceChange({
          projectId: project.id, projectName: project.name ?? '', customerId: project.customer ?? '',
          customerName: project.customerName ?? project.customer ?? '',
          side: 'execution', customerPricingId: cpId, executionDetailId: detailId,
          priceField: 'exec_ref_price', priceBefore: oldAp, priceAfter: newAp, changeReason: reason,
          dataType: detail.type ?? row.type ?? '', unit: detail.unit ?? row.unit ?? '',
          queue: String(detail.queue ?? row.queue ?? ''),
        })
      }
    }
  }
}

/** 客户计价项的客户侧调价记录 (客户结算抽屉调价提示用): 服务端按角色/项目范围/字段权限裁行 */
export async function readCustomerPriceChanges(
  project: string,
  customerPricingId = '',
): Promise<PricingHistoryRow[]> {
  if (!PRICING_HISTORY_API_ON) {
    return queryMockPricingHistory({ project, customerPricingId, side: 'customer', entryKind: 'price_change' })
  }
  const shell = unwrap(await get<Envelope<{ rows?: unknown }>>(
    `/pricingHistory${pricingHistoryQueryString({ project, customerPricingId, side: 'customer', entryKind: 'price_change' })}`,
  ), '读取调价历史')
  return listOf<unknown>(shell.rows).map((r) => pricingHistoryRowOf(objOf(r) ?? {}))
}

/** 项目/执行明细调价历史查询 (项目详情计价页签调价抽屉用) */
export async function readProjectDetailPriceHistory(
  project: string,
  executionDetailId = '',
): Promise<PricingHistoryRow[]> {
  if (!PRICING_HISTORY_API_ON) {
    return queryMockPricingHistory({ project, executionDetailId })
  }
  const shell = unwrap(await get<Envelope<{ rows?: unknown }>>(
    `/pricingHistory${pricingHistoryQueryString({ project, executionDetailId })}`,
  ), '读取调价历史')
  return listOf<unknown>(shell.rows).map((r) => pricingHistoryRowOf(objOf(r) ?? {}))
}

/** 调价记录按客户计价行归组 (无归属行不参与提示) */
export function groupPriceChangesByItem(
  rows: readonly PricingHistoryRow[],
): Record<string, PricingHistoryRow[]> {
  const out: Record<string, PricingHistoryRow[]> = {}
  for (const row of rows) {
    const key = row.customerPricingId.trim()
    if (!key) continue
    const list = out[key]
    if (list) list.push(row)
    else out[key] = [row]
  }
  return out
}

export async function loadPricingHistory(query: Partial<PricingHistoryQuery> = {}): Promise<void> {
  lastQuery = {
    project: trimText(query.project), customer: trimText(query.customer),
    supplier: trimText(query.supplier), from: trimText(query.from), to: trimText(query.to),
    dataType: trimText(query.dataType), unit: trimText(query.unit),
    condition: trimText(query.condition), side: trimText(query.side),
    entryKind: trimText(query.entryKind), customerPricingId: trimText(query.customerPricingId),
  }
  if (!PRICING_HISTORY_API_ON) return
  const seq = querySeq.next()
  try {
    const shell = unwrap(await get<Envelope<{
      rows: unknown
      hiddenColumns?: Record<string, string[]>
    }>>(`/pricingHistory${pricingHistoryQueryString(lastQuery)}`), '读取历史计价台账')
    const rows = listOf<unknown>(shell.rows).map((r) => pricingHistoryRowOf(objOf(r) ?? {}))
    if (!querySeq.isLatest(seq)) return
    PRICING_HISTORY_HIDDEN.list = stringsOf((shell.hiddenColumns ?? {}).pricingHistory)
    PRICING_HISTORY_ROWS.splice(0, PRICING_HISTORY_ROWS.length, ...rows)
    delete BOOT_ERRORS[TAG]
  } catch (e) {
    if (!querySeq.isLatest(seq)) return
    BOOT_ERRORS[TAG] = bootErrorText(e)
    logHydrate(TAG, e)
  }
}

export async function exportPricingHistoryXlsx(
  query: Partial<PricingHistoryQuery> & { colFilters?: string; sortKey?: string; sortDir?: string } = {},
): Promise<string> {
  assertApiOn(PRICING_HISTORY_API_ON, '历史计价台账', '导出当前筛选结果')
  const body: Record<string, string> = {}
  for (const key of FILTER_KEYS) {
    const v = trimText(query[key])
    if (v) body[key] = v
  }
  if (query.colFilters) body.colFilters = query.colFilters
  if (query.sortKey) body.sortKey = query.sortKey
  if (query.sortDir) body.sortDir = query.sortDir
  const name = `历史计价台账_${todayText()}.xlsx`
  downloadBlob(name, await fetchBlob('/pricingHistory/export', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(body),
  }))
  return name
}
