// 客户结算数据层 (ticket 03 客户结算期与归属月 + ticket 05 每月一张; 契约 docs/api-contracts/settles.md §6):
// 读 GET /api/settleCustomer?project=&month= / 读月份列表 GET /api/settleCustomerMonths?project= /
// 写 POST /api/settle/customer-save (项目×归属月仅一张: 空月可新建, 已有记录只允许带 recordId+version 更正) /
// 写 POST /api/settle/customer-cycle-save (项目级默认结算周期)。
// mock 轨 (SETTLE_API_ON=false): 内存 Map<periodId, 期> 保留升级前同月多笔存量, 汇总按归属月; 执行侧由 SETTLE_APPLIES 派生。
// 失败一律 throw (A9); 判码走 helpers unwrap (E11)。
import { get, post } from '@/api/http'
import { unwrap, type Envelope } from '@/data/helpers'
import {
  customerInputError,
  customerLineFinal,
  cycleDaysOf,
  cycleInputError,
  cycleLabelOf,
  grossInputError,
  moveMonthInputError,
  round2,
} from '@/biz/settleCustomer'
import { SETTLE_API_ON } from '@/data/settleStore'
import { resetMockCustomerStore } from '@/data/settleCustomerMemory'
import {
  buildMockView,
  mockMonthsOf,
  mockMoveMonth,
  mockSave,
  mockSaveCycle,
} from '@/data/settleCustomerMock'
import type { SettleApply } from '@/data/settles'

export type SettleCycleType = 'monthly' | 'custom' | 'manual'
/** 客户结算录入模式: detail 按客户计价行明细 / gross 直接登记含税总额 */
export type SettleEntryMode = 'detail' | 'gross'

export interface SettleCustomerCycle {
  projectId?: string
  projectName?: string
  type: SettleCycleType
  label: string
  startDay: number | null
  endDay: number | null
}

export interface SettleCustomerSnapshot {
  customerId?: string
  customerName?: string
  customerShort?: string
  projectCode?: string
  projectName?: string
  industry?: string
  tags: string[]
  owner?: string
  owners: string[]
  pm?: string
  snapshotAt?: string
}

export interface SettleCustomerDetail {
  detailId?: string
  comboId?: string
  customerPricingId?: string
  stage?: string
  type?: string
  unit?: string
  queue?: string
  pricingRemark?: string
  supplierTotal?: number
  supplierLines?: SettleCustomerSupplierLine[]
}

export interface SettleCustomerLine {
  /** 已存明细行身份 (settle_customer_line.id; 模板/新增行缺省) */
  id?: string
  /** 前端表格行唯一键 (不提交后端; 区分同计价项多行) */
  rowKey?: string
  customerPricingId?: string
  pricingKey: string
  customerStageId: string
  customerStageName: string
  stage: string
  type: string
  unit: string
  queue: string
  pricingRemark: string
  ar: number | ''
  qty: number
  amount: number
  /** 系数 % (0~100 整数, 缺省 100; 多期不同系数聚合为 null) */
  coef?: number | '' | null
  /** 奖惩金额 (奖+/罚-, 缺省 0) */
  bonus?: number | ''
  /** 最终入账金额 = 行金额×系数/100 取分 + 奖惩 */
  finalAmount?: number
  remark: string
  supplierTotal?: number
  diff?: number | null
  details?: SettleCustomerDetail[]
  /** 金额计算依据 (服务端下发; 输入/规则版本/舍入前后/最终金额) */
  calc?: Record<string, unknown>
}

export interface SettleCustomerPeriodLine {
  /** 已存明细行身份 (settle_customer_line.id) */
  id?: string
  customerPricingId?: string
  pricingKey: string
  customerStageId: string
  customerStageName: string
  stage: string
  type: string
  unit: string
  queue: string
  pricingRemark: string
  ar: number | ''
  qty: number
  amount: number
  coef?: number | '' | null
  bonus?: number | ''
  finalAmount?: number
  remark: string
  calc?: Record<string, unknown>
}

export interface SettleCustomerHistoryChange {
  field: string
  label: string
  before: unknown
  after: unknown
}

export interface SettleCustomerHistoryEntry {
  id: string
  action: string
  actionText: string
  version?: number
  actorName: string
  operatedAt: string
  occurredOn: string
  reason: string
  changes: SettleCustomerHistoryChange[]
}

export interface SettleCustomerPeriod {
  id: string
  attributionMonth: string
  startOn: string
  endOn: string
  /** 录入模式 (缺省/存量 = detail) */
  mode?: SettleEntryMode
  amount: number
  lineCount: number
  legacy: boolean
  needsVerify: boolean
  pendingVerify: string[]
  snapshot: SettleCustomerSnapshot
  lines: SettleCustomerPeriodLine[]
  version: number
  createdAt: string
  updatedAt: string
  /** 选填结算说明 (更正保留) */
  remark?: string
  /** 创建人显示名快照 (保留原创建人) */
  createdByName?: string
  /** 历次更正历史 (原因/操作人/时间/前后值) */
  history?: SettleCustomerHistoryEntry[]
}

export interface SettleCustomerApply {
  key: string
  state: string
  supplierCount: number
  rows: SettleApply[]
}

export interface SettleCustomerSupplierLine {
  pricingKey: string
  customerPricingId?: string
  detailId?: string
  customerStageId: string
  stage: string
  sup: string
  supplierName: string
  applyCode: string
  type: string
  unit: string
  queue: string
  pricingRemark: string
  qty: number
  price: number | ''
  /** 结算系数 % (申请行快照; 缺省 100) */
  coef?: number | '' | null
  /** 奖惩金额 (申请行快照; 缺省 0) */
  bonus?: number
  amount: number
}

/** 「添加计价项」候选 (含停用项; 新录入默认只展示启用项, 更正可显式查看停用项补录) */
export interface SettleCustomerPricingOption {
  customerPricingId: string
  pricingKey: string
  customerStageId: string
  customerStageName: string
  stage: string
  type: string
  unit: string
  queue: string
  pricingRemark: string
  ar: number | ''
  disabled: boolean
  available: boolean
}

export interface SettleCustomerView {
  project: string
  projectName: string
  month: string
  exists: boolean
  entered?: boolean
  total: number
  lines: SettleCustomerLine[]
  apply: SettleCustomerApply | null
  supplierTotal: number
  supplierLines: SettleCustomerSupplierLine[]
  pendingTotal?: number
  customerCycle?: SettleCustomerCycle
  periods?: SettleCustomerPeriod[]
  needsVerify?: boolean
  pricingOptions?: SettleCustomerPricingOption[]
}

export interface SettleCustomerMonthRow {
  month: string
  exists: boolean
  entered?: boolean
  total: number
  updatedAt: string
  /** 供应商申请状态词: null=无/仅草稿; ""=批内不一致; 其余=APPLY_STATES 词 */
  applyState: string | null
  periodCount?: number
  needsVerify?: boolean
  /** 期间: 已存月取实际起止 (存量缺失空串); 未存月按项目周期预览 (手动指定空串) */
  startOn?: string
  endOn?: string
  /** 当月供应商应付 (已结算申请含系数与奖惩) */
  supplierPayable?: number
  /** 当月待供应商确认/审批中金额 (单列, 不计应付) */
  pendingTotal?: number
  /** 当月双侧结算差额 = 客户结算 − 供应商应付; 未录入月 null (不以零元推算) */
  diff?: number | null
}

export interface SettleCustomerMonthsView {
  project: string
  projectName: string
  /** 项目累计客户结算 / 供应商应付 / 待结算 / 双侧结算差额 */
  customerTotal?: number
  supplierPayable?: number
  pendingTotal?: number
  diff?: number
  customerCycle?: SettleCustomerCycle
  months: SettleCustomerMonthRow[]
}

export interface SaveCustomerLineInput {
  /** 已存明细行身份; 缺省 = 新增行 (旧客户端同计价项单行仍匹配原行) */
  id?: string
  customerPricingId?: string
  pricingKey: string
  ar: number | null
  qty: number
  /** 系数 % (缺省 100) */
  coef?: number | null
  /** 奖惩金额 (奖+/罚-, 缺省 0) */
  bonus?: number | null
  remark: string
}

export interface SaveCustomerInput {
  project: string
  month: string
  startOn: string
  endOn: string
  lines: SaveCustomerLineInput[]
  /** 缺省/存量 = detail; gross 时只认 grossTotal, lines 一律忽略 */
  mode?: SettleEntryMode
  grossTotal?: number | string | null
  recordId?: string
  /** 更正原记录时的乐观锁版本 (更正必带, 与服务端 STL-0071 同判据) */
  version?: number
  reason?: string
  /** 选填结算说明 (缺省保留原说明, 空串清除) */
  remark?: string
}

export interface MoveCustomerMonthInput {
  project: string
  recordId: string
  month: string
  reason: string
  version: number
}

export interface SaveCustomerCycleInput {
  project: string
  type: SettleCycleType
  startDay?: number | null
  endDay?: number | null
}


/** 测试/切换 mock 场景时重置结算期与客户周期内存 */
export function resetMockSettleCustomers(): void {
  resetMockCustomerStore()
}

function normalizeLine(raw: Partial<SettleCustomerLine> | null | undefined): SettleCustomerLine {
  const arRaw = raw?.ar as number | '' | null | undefined
  const line: SettleCustomerLine = {
    id: raw?.id == null || raw.id === '' ? undefined : String(raw.id),
    customerPricingId: raw?.customerPricingId == null ? undefined : String(raw.customerPricingId),
    pricingKey: String(raw?.pricingKey ?? ''),
    customerStageId: String(raw?.customerStageId ?? ''),
    customerStageName: String(raw?.customerStageName ?? ''),
    stage: String(raw?.stage ?? ''),
    type: String(raw?.type ?? ''),
    unit: String(raw?.unit ?? ''),
    queue: String(raw?.queue ?? ''),
    pricingRemark: String(raw?.pricingRemark ?? ''),
    ar: arRaw === '' || arRaw === null || arRaw === undefined ? '' : Number(arRaw),
    qty: Number(raw?.qty) || 0,
    amount: round2(Number(raw?.amount) || 0),
    coef: raw?.coef === null ? null : (raw?.coef === undefined || raw.coef === '' ? 100 : Number(raw.coef)),
    bonus: round2(Number(raw?.bonus) || 0),
    remark: String(raw?.remark ?? ''),
    supplierTotal: raw?.supplierTotal == null ? undefined : round2(Number(raw.supplierTotal) || 0),
    diff: raw?.diff == null ? null : round2(Number(raw.diff) || 0),
    calc: raw?.calc,
    details: (Array.isArray(raw?.details) ? raw.details : undefined)?.map((d) => ({
      ...d,
      supplierTotal: d.supplierTotal == null ? undefined : round2(Number(d.supplierTotal) || 0),
      supplierLines: (Array.isArray(d.supplierLines) ? d.supplierLines : []).map((x) => normalizeSupplierLine(x as Partial<SettleCustomerSupplierLine>)),
    })),
  }
  line.finalAmount = raw?.finalAmount == null
    ? customerLineFinal(line)
    : round2(Number(raw.finalAmount) || 0)
  return line
}

function normalizePeriodLine(raw: Partial<SettleCustomerPeriodLine> | null | undefined): SettleCustomerPeriodLine {
  const arRaw = raw?.ar as number | '' | null | undefined
  const line: SettleCustomerPeriodLine = {
    id: raw?.id == null || raw.id === '' ? undefined : String(raw.id),
    customerPricingId: raw?.customerPricingId == null ? undefined : String(raw.customerPricingId),
    pricingKey: String(raw?.pricingKey ?? raw?.customerStageId ?? ''),
    customerStageId: String(raw?.customerStageId ?? ''),
    customerStageName: String(raw?.customerStageName ?? ''),
    stage: String(raw?.stage ?? ''),
    type: String(raw?.type ?? ''),
    unit: String(raw?.unit ?? ''),
    queue: String(raw?.queue ?? ''),
    pricingRemark: String(raw?.pricingRemark ?? ''),
    ar: arRaw === '' || arRaw === null || arRaw === undefined ? '' : Number(arRaw),
    qty: Number(raw?.qty) || 0,
    amount: round2(Number(raw?.amount) || 0),
    coef: raw?.coef === null ? null : (raw?.coef === undefined || raw.coef === '' ? 100 : Number(raw.coef)),
    bonus: round2(Number(raw?.bonus) || 0),
    remark: String(raw?.remark ?? ''),
    calc: raw?.calc,
  }
  line.finalAmount = raw?.finalAmount == null
    ? customerLineFinal(line)
    : round2(Number(raw.finalAmount) || 0)
  return line
}

function normalizeSnapshot(raw: Partial<SettleCustomerSnapshot> | null | undefined): SettleCustomerSnapshot {
  return {
    customerId: raw?.customerId == null ? '' : String(raw.customerId),
    customerName: String(raw?.customerName ?? ''),
    customerShort: String(raw?.customerShort ?? ''),
    projectCode: String(raw?.projectCode ?? ''),
    projectName: String(raw?.projectName ?? ''),
    industry: String(raw?.industry ?? ''),
    tags: Array.isArray(raw?.tags) ? raw.tags.map((x) => String(x)) : [],
    owner: String(raw?.owner ?? ''),
    owners: Array.isArray(raw?.owners) ? raw.owners.map((x) => String(x)) : [],
    pm: String(raw?.pm ?? ''),
    snapshotAt: String(raw?.snapshotAt ?? ''),
  }
}

function normalizeHistoryChange(raw: Partial<SettleCustomerHistoryChange> | null | undefined): SettleCustomerHistoryChange {
  return {
    field: String(raw?.field ?? ''),
    label: String(raw?.label ?? ''),
    before: raw?.before ?? '',
    after: raw?.after ?? '',
  }
}

function normalizeHistoryEntry(raw: Partial<SettleCustomerHistoryEntry> | null | undefined): SettleCustomerHistoryEntry {
  const changes = (Array.isArray(raw?.changes) ? raw.changes : [])
    .map((c) => normalizeHistoryChange(c as Partial<SettleCustomerHistoryChange>))
  return {
    id: String(raw?.id ?? ''),
    action: String(raw?.action ?? ''),
    actionText: String(raw?.actionText ?? ''),
    version: raw?.version == null ? undefined : Number(raw.version),
    actorName: String(raw?.actorName ?? ''),
    operatedAt: String(raw?.operatedAt ?? ''),
    occurredOn: String(raw?.occurredOn ?? ''),
    reason: String(raw?.reason ?? ''),
    changes,
  }
}

function normalizePeriod(raw: Partial<SettleCustomerPeriod> | null | undefined): SettleCustomerPeriod {
  const lines = (Array.isArray(raw?.lines) ? raw.lines : []).map(normalizePeriodLine)
  const pending = Array.isArray(raw?.pendingVerify) ? raw.pendingVerify.map((x) => String(x)) : []
  return {
    id: String(raw?.id ?? ''),
    attributionMonth: String(raw?.attributionMonth ?? ''),
    startOn: String(raw?.startOn ?? ''),
    endOn: String(raw?.endOn ?? ''),
    mode: raw?.mode === 'gross' ? 'gross' : 'detail',
    amount: round2(Number(raw?.amount) || 0),
    lineCount: Number(raw?.lineCount) || lines.length,
    legacy: raw?.legacy === true,
    needsVerify: raw?.needsVerify === true || pending.length > 0,
    pendingVerify: pending,
    snapshot: normalizeSnapshot(raw?.snapshot),
    lines,
    version: Number(raw?.version) || 1,
    createdAt: String(raw?.createdAt ?? ''),
    updatedAt: String(raw?.updatedAt ?? ''),
    remark: String(raw?.remark ?? ''),
    createdByName: String(raw?.createdByName ?? ''),
    history: (Array.isArray(raw?.history) ? raw.history : []).map(normalizeHistoryEntry),
  }
}

function normalizeCycle(raw: Partial<SettleCustomerCycle> | null | undefined): SettleCustomerCycle {
  const type = (raw?.type === 'custom' || raw?.type === 'manual' ? raw.type : 'monthly') as SettleCycleType
  const days = cycleDaysOf(type, raw?.startDay == null ? null : Number(raw.startDay),
    raw?.endDay == null ? null : Number(raw.endDay))
  return {
    projectId: raw?.projectId == null ? '' : String(raw.projectId),
    projectName: String(raw?.projectName ?? ''),
    type,
    label: String(raw?.label ?? '') || cycleLabelOf(type, days.startDay, days.endDay),
    startDay: days.startDay,
    endDay: days.endDay,
  }
}

function normalizeSupplierLine(raw: Partial<SettleCustomerSupplierLine> | null | undefined): SettleCustomerSupplierLine {
  const priceRaw = raw?.price as number | '' | null | undefined
  const coefRaw = raw?.coef
  return {
    pricingKey: String(raw?.pricingKey ?? ''),
    customerPricingId: raw?.customerPricingId == null ? undefined : String(raw.customerPricingId),
    detailId: raw?.detailId == null ? undefined : String(raw.detailId),
    customerStageId: String(raw?.customerStageId ?? ''),
    stage: String(raw?.stage ?? ''),
    sup: String(raw?.sup ?? ''),
    supplierName: String(raw?.supplierName ?? ''),
    applyCode: String(raw?.applyCode ?? ''),
    type: String(raw?.type ?? ''),
    unit: String(raw?.unit ?? ''),
    queue: String(raw?.queue ?? ''),
    pricingRemark: String(raw?.pricingRemark ?? ''),
    qty: Number(raw?.qty) || 0,
    price: priceRaw === '' || priceRaw === null || priceRaw === undefined ? '' : Number(priceRaw),
    coef: coefRaw === null || coefRaw === undefined || coefRaw === '' ? 100 : Number(coefRaw),
    bonus: round2(Number(raw?.bonus) || 0),
    amount: round2(Number(raw?.amount) || 0),
  }
}

function normalizeApply(raw: Partial<SettleCustomerApply> | null | undefined): SettleCustomerApply | null {
  if (!raw || typeof raw !== 'object') return null
  return {
    key: String(raw.key ?? ''),
    state: String(raw.state ?? ''),
    supplierCount: Number(raw.supplierCount) || 0,
    rows: Array.isArray(raw.rows) ? raw.rows : [],
  }
}

function normalizePricingOption(raw: Partial<SettleCustomerPricingOption> | null | undefined): SettleCustomerPricingOption {
  const arRaw = raw?.ar as number | '' | null | undefined
  const disabled = raw?.disabled === true
  return {
    customerPricingId: raw?.customerPricingId == null ? '' : String(raw.customerPricingId),
    pricingKey: String(raw?.pricingKey ?? ''),
    customerStageId: String(raw?.customerStageId ?? ''),
    customerStageName: String(raw?.customerStageName ?? ''),
    stage: String(raw?.stage ?? ''),
    type: String(raw?.type ?? ''),
    unit: String(raw?.unit ?? ''),
    queue: String(raw?.queue ?? ''),
    pricingRemark: String(raw?.pricingRemark ?? ''),
    ar: arRaw === '' || arRaw === null || arRaw === undefined ? '' : Number(arRaw),
    disabled,
    available: raw?.available == null ? !disabled : raw.available === true,
  }
}

function normalizeView(raw: Partial<SettleCustomerView> | null | undefined, project: string, month: string): SettleCustomerView {
  const lines = (Array.isArray(raw?.lines) ? raw.lines : []) as Array<Partial<SettleCustomerLine>>
  const exists = raw?.exists === true
  return {
    project: String(raw?.project ?? project),
    projectName: String(raw?.projectName ?? ''),
    month: String(raw?.month ?? month),
    exists,
    entered: raw?.entered === true || exists,
    total: round2(Number(raw?.total) || 0),
    lines: lines.map(normalizeLine),
    apply: normalizeApply(raw?.apply),
    supplierTotal: round2(Number(raw?.supplierTotal) || 0),
    supplierLines: (Array.isArray(raw?.supplierLines) ? raw.supplierLines : []).map(normalizeSupplierLine),
    pendingTotal: round2(Number(raw?.pendingTotal) || 0),
    customerCycle: raw?.customerCycle ? normalizeCycle(raw.customerCycle) : undefined,
    periods: (Array.isArray(raw?.periods) ? raw.periods : []).map(normalizePeriod),
    needsVerify: raw?.needsVerify === true,
    pricingOptions: (Array.isArray(raw?.pricingOptions) ? raw.pricingOptions : []).map(normalizePricingOption),
  }
}

function normalizeMonthRow(raw: Partial<SettleCustomerMonthRow> | null | undefined): SettleCustomerMonthRow {
  const applyRaw = raw?.applyState
  const exists = raw?.exists === true
  return {
    month: String(raw?.month ?? ''),
    exists,
    entered: raw?.entered === true || exists,
    total: round2(Number(raw?.total) || 0),
    updatedAt: String(raw?.updatedAt ?? ''),
    applyState: applyRaw === null || applyRaw === undefined ? null : String(applyRaw),
    periodCount: Number(raw?.periodCount) || 0,
    needsVerify: raw?.needsVerify === true,
    startOn: String(raw?.startOn ?? ''),
    endOn: String(raw?.endOn ?? ''),
    supplierPayable: round2(Number(raw?.supplierPayable) || 0),
    pendingTotal: round2(Number(raw?.pendingTotal) || 0),
    diff: raw?.diff == null ? null : round2(Number(raw.diff) || 0),
  }
}

function normalizeMonthsView(raw: Partial<SettleCustomerMonthsView> | null | undefined, project: string): SettleCustomerMonthsView {
  const customerTotal = round2(Number(raw?.customerTotal) || 0)
  const supplierPayable = round2(Number(raw?.supplierPayable) || 0)
  return {
    project: String(raw?.project ?? project),
    projectName: String(raw?.projectName ?? ''),
    customerTotal,
    supplierPayable,
    pendingTotal: round2(Number(raw?.pendingTotal) || 0),
    diff: raw?.diff == null ? round2(customerTotal - supplierPayable) : round2(Number(raw.diff) || 0),
    customerCycle: raw?.customerCycle ? normalizeCycle(raw.customerCycle) : undefined,
    months: (Array.isArray(raw?.months) ? raw.months : []).map(normalizeMonthRow),
  }
}

/** 读客户结算 (项目 × 归属月): 已存返回各期汇总与逐期明细, 未存返回按当前配置铺的模板 */
export async function readSettleCustomer(project: string, month: string): Promise<SettleCustomerView> {
  if (!SETTLE_API_ON) return buildMockView(project, month)
  const env = await get<Envelope<{ rows?: Partial<SettleCustomerView> | null }>>(
    `/settleCustomer?project=${encodeURIComponent(project)}&month=${encodeURIComponent(month)}`,
  )
  const shell = unwrap(env, '读取客户结算')
  if (!shell.rows) throw new Error('读取客户结算失败')
  return normalizeView(shell.rows, project, month)
}

/** 读客户结算月份列表 (项目): 倒序当月置顶, 未录月份也可点入 */
export async function readSettleCustomerMonths(project: string): Promise<SettleCustomerMonthsView> {
  if (!SETTLE_API_ON) return mockMonthsOf(project)
  const env = await get<Envelope<{ rows?: Partial<SettleCustomerMonthsView> | null }>>(
    `/settleCustomerMonths?project=${encodeURIComponent(project)}`,
  )
  const shell = unwrap(env, '读取客户结算月份')
  if (!shell.rows) throw new Error('读取客户结算月份失败')
  return normalizeMonthsView(shell.rows, project)
}

/** 保存客户结算期 (空月新建或带 recordId+version 更正; 同月已占用时服务端拒绝并指向原记录) */
export async function saveSettleCustomer(input: SaveCustomerInput): Promise<SettleCustomerView> {
  if (input.mode === 'gross') {
    const grossErr = grossInputError(input.grossTotal)
    if (grossErr) throw new Error(grossErr)
  } else {
    const err = customerInputError(input.lines)
    if (err) throw new Error(err)
  }
  if (!SETTLE_API_ON) return mockSave(input)
  const env = await post<Envelope<Partial<SettleCustomerView> | null>>('/settle/customer-save', input)
  const view = unwrap(env, '保存客户结算')
  return normalizeView(view, input.project, input.month)
}

/** 独立「调整归属月」: 只迁至未录入月, 保留原实际期间/明细/说明/创建信息与发票关系 (目标已有记录服务端 STL-0063) */
export async function moveSettleCustomerMonth(input: MoveCustomerMonthInput): Promise<SettleCustomerView> {
  const err = moveMonthInputError({ fromMonth: '', month: input.month, reason: input.reason })
  if (err) throw new Error(err)
  if (!SETTLE_API_ON) return mockMoveMonth(input)
  const month = input.month.trim()
  const env = await post<Envelope<Partial<SettleCustomerView> | null>>('/settle/customer-move-month', {
    project: input.project,
    recordId: input.recordId,
    month,
    reason: input.reason.trim(),
    version: input.version,
  })
  const view = unwrap(env, '调整归属月')
  return normalizeView(view, input.project, month)
}

/** 保存项目结算周期 (仅影响该项目, 不改写历史期间) */
export async function saveSettleCustomerCycle(input: SaveCustomerCycleInput): Promise<SettleCustomerCycle> {
  const err = cycleInputError(input.type, input.startDay, input.endDay)
  if (err) throw new Error(err)
  if (!SETTLE_API_ON) return mockSaveCycle(input)
  const env = await post<Envelope<Partial<SettleCustomerCycle> | null>>('/settle/customer-cycle-save', input)
  const cycle = unwrap(env, '保存客户结算周期')
  return normalizeCycle(cycle)
}
