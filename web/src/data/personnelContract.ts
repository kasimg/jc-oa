// 合同管理数据层 — /personnelcontract 页单源
// 契约照后端实装 (server com.jc.oa.hros.contract, 实拿报文核对):
//   读 GET /api/personnel/contract/types|companies|signed|records|not-signed|need-terminate|stats
//     (data.rows = 字典数组 / {total,page,size,rows[]} 分页壳 / 五计数对象;
//      Long 键经全局 Jackson 序列化成字符串, 本层统一 Number 收敛);
//   写 POST /sign|renew|finalize|batch-finalize|remove|batch-remove|terminate|batch-terminate|change-type;
//     HTTP 恒 200, 业务失败走信封 code (CTR-1xxx), 本层把 code≠OK 折 Error(后端原句)。
// 批量口径 (续签/办结/解除/终止): 后端逐条容错回 {successCount,errorCount,errorList,tips};
// 有失败行时本层先刷列表再抛一句汇总错误, 全成功才安静返回, 由视图弹成功回执。
// 展示态 (已到期) 与「30 天内到期」均读时现算: status 是展示态, statusRaw 是库内原值;
// 动作可用性按库内原值判 (contractActions, 单源本文件), 后端仍是最终闸。
// 轨口径照 org/personnel 裁决 (红线 G): 只认真轨; 写动作抛「未开启真实接口轨」人话。
import { reactive } from 'vue'
import { get, post } from '@/api/http'
import { reqSeq, type ReqSeq } from '@/utils/reqSeq'
import { assertApiOn, makeBoot, unwrap } from '@/data/helpers'
import type { Envelope } from '@/data/helpers'
import { queryServerFacets } from '@/data/tableFilterApi'
import {
  appendTableFilterParams,
  type ColumnFilterMap,
  type FacetResult,
  type TableSortState,
} from '@/biz/tableFilter'
import { domainOn } from '@/utils/apiDomains'

/** 域开关 (缺省未设置 VITE_API_DOMAINS = 真 API, 与全仓 C7 口径一致) */
const PERSONNEL_CONTRACT_API_ON: boolean = domainOn('personnel')

// ──── 枚举与值域常量 (红线 A3: 状态/枚举标签映射只住 data 层) ────

/** 合同状态码 (EmpContractStatusEnum; 2 已到期由读时现算, 库内不落) */
const CONTRACT_STATES = {
  active: 0,
  removed: 1,
  expired: 2,
  notStarted: 3,
  terminated: 4,
} as const

/** 状态筛选项 (签订记录全 5 档) */
export const CONTRACT_STATUS_OPTIONS: readonly { code: number; label: string }[] = [
  { code: 0, label: '执行中' },
  { code: 1, label: '已解除' },
  { code: 2, label: '已到期' },
  { code: 3, label: '未执行' },
  { code: 4, label: '已终止' },
]

/** 已签台账只含未结束合同 (库内 0/3, 含读时到期), 筛选项收 3 档 */
export const CONTRACT_SIGNED_STATUS_OPTIONS: readonly { code: number; label: string }[] = [
  { code: 0, label: '执行中' },
  { code: 2, label: '已到期' },
  { code: 3, label: '未执行' },
]

/** 无固定期限类型码 (结束日禁带) 与任务期限类型码 (结束日可空) —— 与后端 ContractConstants 同值 */
const OPEN_ENDED_TYPE = 4
const TASK_BASED_TYPE = 7

/** 结束日口径: forbidden = 禁带 (无固定期限) / optional = 可空 (任务期限) / required = 必填 */
type EndRequirement = 'forbidden' | 'optional' | 'required'

export function contractEndRequirement(typeNumber: number | null): EndRequirement {
  if (typeNumber === OPEN_ENDED_TYPE) return 'forbidden'
  if (typeNumber === TASK_BASED_TYPE) return 'optional'
  return 'required'
}

/** 状态徽标色档 (内嵌 badge 可用 *-soft, 红线 E4 只禁浮层) */
export function contractStatusBadge(status: number): string {
  if (status === CONTRACT_STATES.removed || status === CONTRACT_STATES.terminated) return 'mute'
  if (status === CONTRACT_STATES.expired) return 'down'
  if (status === CONTRACT_STATES.notStarted) return 'warn'
  return 'up'
}

// ──── 行形状 (照后端视图 record 实键; Long 键序列化成字符串) ────

interface ContractTypeOption {
  id: string
  typeNumber: number | null
  title: string
  workTypes: number[]
  isSystem: boolean
  isUsed: boolean
  order: number
  remark: string
}

interface ContractCompanyOption {
  id: string
  name: string
  shortName: string
  legalPerson: string
  address: string
  contactName: string
}

/** 合同台账行 (已签/签订记录共用) */
export interface ContractRow {
  id: string
  employeeId: string
  empName: string
  empNo: string
  departmentName: string
  positionName: string
  contractNo: string
  contractTypeId: string
  contractTypeNumber: number | null
  contractTypeTitle: string
  contractCompanyId: string
  contractCompanyName: string
  startDate: string
  endDate: string
  termYear: number | null
  signNum: number | null
  status: number
  statusRaw: number
  statusText: string
  expiring: boolean
  signDate: string
  finalizeDate: string
  endDateActual: string
  endReason: string
  remark: string
}

/** 未签员工行 (在职/试用且无有效合同) */
interface ContractNotSignedRow {
  employeeId: string
  empName: string
  empNo: string
  departmentName: string
  positionName: string
  hireDate: string
  workStatus: number
  workStatusText: string
  workTypeText: string
  lastContractEndDate: string
}

/** 待解除员工行 (已办离职但合同仍执行中) */
interface ContractNeedTerminateRow {
  employeeId: string
  empName: string
  empNo: string
  leaveDate: string
  contractCount: number
  minContractEndDate: string
  maxContractEndDate: string
}

/** 合同概况五计数 (原站 general_stat 口径) */
interface ContractStats {
  expireCount: number
  unsignCount: number
  unrenewCount: number
  abnormalCount: number
  signCount: number
}

/** 台账分页查询 (已签/签订记录共用; expiring = 收 30 天到期窗) */
export interface ContractQuery {
  keyword: string
  typeId: string
  companyId: string
  status: string
  expiring: boolean
  employeeId: string
  page: number
  size: number
  colFilters?: ColumnFilterMap
  sort?: TableSortState
}

/** 未签员工查询 */
export interface ContractNotSignedQuery {
  keyword: string
  page: number
  size: number
  colFilters?: ColumnFilterMap
  sort?: TableSortState
}

/** 签订表单 (照 ContractSignRequest 实有键) */
export interface ContractSignForm {
  employeeId: string
  contractTypeId: string
  contractCompanyId: string
  contractNo: string
  startDate: string
  endDate: string
  termYear: number | null
  signDate: string
  remark: string
}

/** 批量动作回执 (后端 ContractBatchResultView 消费侧投影) */
interface ContractBatchOutcome {
  successCount: number
  errorCount: number
  errorList: string[]
  tips: string
}

interface ContractPageState {
  rows: ContractRow[]
  total: number
  page: number
  size: number
}

interface ContractNotSignedState {
  rows: ContractNotSignedRow[]
  total: number
  page: number
  size: number
}

interface ContractNeedTerminateState {
  rows: ContractNeedTerminateRow[]
  total: number
  page: number
  size: number
}

// ──── 响应式状态 (真轨初始空, 等换水; 红线 A4: 状态只生在 data 层) ────

export const CONTRACT_TYPES = reactive<ContractTypeOption[]>([])
export const CONTRACT_COMPANIES = reactive<ContractCompanyOption[]>([])
const CONTRACT_STATS = reactive<ContractStats>({
  expireCount: 0, unsignCount: 0, unrenewCount: 0, abnormalCount: 0, signCount: 0,
})
export const CONTRACT_SIGNED = reactive<ContractPageState>({ rows: [], total: 0, page: 1, size: 20 })
export const CONTRACT_RECORDS = reactive<ContractPageState>({ rows: [], total: 0, page: 1, size: 20 })
export const CONTRACT_NOT_SIGNED = reactive<ContractNotSignedState>({ rows: [], total: 0, page: 1, size: 20 })
export const CONTRACT_NEED_TERMINATE = reactive<ContractNeedTerminateState>({ rows: [], total: 0, page: 1, size: 20 })

function emptyQuery(): ContractQuery {
  return { keyword: '', typeId: '', companyId: '', status: '', expiring: false, employeeId: '', page: 1, size: 20 }
}

let lastSignedQuery: ContractQuery = emptyQuery()
let lastRecordsQuery: ContractQuery = emptyQuery()
let lastNotSignedQuery: ContractNotSignedQuery = { keyword: '', page: 1, size: 20 }
let lastNeedTerminateQuery: ContractNotSignedQuery = { keyword: '', page: 1, size: 20 }

// ──── 行归一化 (照 org/personnel 先例: 后端行按 unknown 收, 逐键落形状) ────

function text(v: unknown): string {
  return v === null || v === undefined ? '' : String(v)
}
function num(v: unknown): number | null {
  if (v === null || v === undefined || v === '') return null
  const n = Number(v)
  return Number.isFinite(n) ? n : null
}
function intOr(v: unknown, fallback: number): number {
  return num(v) ?? fallback
}
function listOf<T>(v: unknown): T[] | null {
  return Array.isArray(v) ? v as T[] : null
}

function toType(r: Record<string, unknown>): ContractTypeOption {
  return {
    id: text(r.id),
    typeNumber: num(r.typeNumber),
    title: text(r.title),
    workTypes: (listOf<unknown>(r.workTypes) ?? []).map((n) => intOr(n, 0)),
    isSystem: r.isSystem === true,
    isUsed: r.isUsed === true,
    order: intOr(r.order, 0),
    remark: text(r.remark),
  }
}

function toCompany(r: Record<string, unknown>): ContractCompanyOption {
  return {
    id: text(r.id),
    name: text(r.name),
    shortName: text(r.shortName),
    legalPerson: text(r.legalPerson),
    address: text(r.address),
    contactName: text(r.contactName),
  }
}

function toContractRow(r: Record<string, unknown>): ContractRow {
  return {
    id: text(r.id),
    employeeId: text(r.employeeId),
    empName: text(r.empName),
    empNo: text(r.empNo),
    departmentName: text(r.departmentName),
    positionName: text(r.positionName),
    contractNo: text(r.contractNo),
    contractTypeId: text(r.contractTypeId),
    contractTypeNumber: num(r.contractTypeNumber),
    contractTypeTitle: text(r.contractTypeTitle),
    contractCompanyId: text(r.contractCompanyId),
    contractCompanyName: text(r.contractCompanyName),
    startDate: text(r.startDate),
    endDate: text(r.endDate),
    termYear: num(r.termYear),
    signNum: num(r.signNum),
    status: intOr(r.status, CONTRACT_STATES.active),
    statusRaw: intOr(r.statusRaw, CONTRACT_STATES.active),
    statusText: text(r.statusText),
    expiring: r.expiring === true,
    signDate: text(r.signDate),
    finalizeDate: text(r.finalizeDate),
    endDateActual: text(r.endDateActual),
    endReason: text(r.endReason),
    remark: text(r.remark),
  }
}

function toNotSignedRow(r: Record<string, unknown>): ContractNotSignedRow {
  return {
    employeeId: text(r.employeeId),
    empName: text(r.empName),
    empNo: text(r.empNo),
    departmentName: text(r.departmentName),
    positionName: text(r.positionName),
    hireDate: text(r.hireDate),
    workStatus: intOr(r.workStatus, 0),
    workStatusText: text(r.workStatusText),
    workTypeText: text(r.workTypeText),
    lastContractEndDate: text(r.lastContractEndDate),
  }
}

function toNeedTerminateRow(r: Record<string, unknown>): ContractNeedTerminateRow {
  return {
    employeeId: text(r.employeeId),
    empName: text(r.empName),
    empNo: text(r.empNo),
    leaveDate: text(r.leaveDate),
    contractCount: intOr(r.contractCount, 0),
    minContractEndDate: text(r.minContractEndDate),
    maxContractEndDate: text(r.maxContractEndDate),
  }
}

// ──── 读端点 (信封 code≠OK 一律折 Error(后端原句)) ────

function queryParams(q: ContractQuery): string {
  const params = new URLSearchParams({ page: String(q.page), size: String(q.size) })
  if (q.keyword.trim()) params.set('keyword', q.keyword.trim())
  if (q.typeId) params.set('typeId', q.typeId)
  if (q.companyId) params.set('companyId', q.companyId)
  if (q.status) params.set('status', q.status)
  if (q.expiring) params.set('expiring', '1')
  if (q.employeeId) params.set('employeeId', q.employeeId)
  appendTableFilterParams(params, q.colFilters ?? {}, q.sort)
  return params.toString()
}

async function loadContractPage(path: string, q: ContractQuery, state: ContractPageState, action: string, seq?: ReqSeq): Promise<void> {
  const my = seq?.next()
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>(`${path}?${queryParams(q)}`), action)
  if (seq && my !== undefined && !seq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
  const pageShell = shell.rows ?? {}
  state.rows = (listOf<Record<string, unknown>>(pageShell.rows) ?? []).map(toContractRow)
  state.total = intOr(pageShell.total, 0)
  state.page = intOr(pageShell.page, q.page)
  state.size = intOr(pageShell.size, q.size)
}

/** 合同类型字典 (usedOnly = 只回启用项; 签订弹窗与筛选共用) */
async function loadContractTypes(): Promise<void> {
  const shell = unwrap(await get<Envelope<{ rows?: unknown }>>('/personnel/contract/types?usedOnly=1'), '读取合同类型')
  const rows = listOf<Record<string, unknown>>(shell.rows) ?? []
  CONTRACT_TYPES.splice(0, CONTRACT_TYPES.length, ...rows.map(toType))
}

/** 签约主体列表 */
async function loadContractCompanies(): Promise<void> {
  const shell = unwrap(await get<Envelope<{ rows?: unknown }>>('/personnel/contract/companies'), '读取签约主体')
  const rows = listOf<Record<string, unknown>>(shell.rows) ?? []
  CONTRACT_COMPANIES.splice(0, CONTRACT_COMPANIES.length, ...rows.map(toCompany))
}

/** 已签台账 (库内 0/3/2; keyword/类型/主体/状态/临期/员工筛选) */
const signedSeq = reqSeq()

export async function loadSigned(q: ContractQuery): Promise<void> {
  lastSignedQuery = { ...q }
  await loadContractPage('/personnel/contract/signed', q, CONTRACT_SIGNED, '读取已签合同', signedSeq)
}

/** 签订记录 (全状态历史, 含已解除/已终止) */
const recordsSeq = reqSeq()

export async function loadRecords(q: ContractQuery): Promise<void> {
  lastRecordsQuery = { ...q }
  await loadContractPage('/personnel/contract/records', q, CONTRACT_RECORDS, '读取签订记录', recordsSeq)
}

/** 未签员工 (在职/试用且无有效合同) */
const notSignedSeq = reqSeq()

export async function loadNotSigned(q: ContractNotSignedQuery): Promise<void> {
  lastNotSignedQuery = { ...q }
  const my = notSignedSeq.next()
  const params = new URLSearchParams({ page: String(q.page), size: String(q.size) })
  if (q.keyword.trim()) params.set('keyword', q.keyword.trim())
  appendTableFilterParams(params, q.colFilters ?? {}, q.sort)
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>(
    `/personnel/contract/not-signed?${params}`), '读取未签员工')
  if (!notSignedSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
  const pageShell = shell.rows ?? {}
  CONTRACT_NOT_SIGNED.rows = (listOf<Record<string, unknown>>(pageShell.rows) ?? []).map(toNotSignedRow)
  CONTRACT_NOT_SIGNED.total = intOr(pageShell.total, 0)
  CONTRACT_NOT_SIGNED.page = intOr(pageShell.page, q.page)
  CONTRACT_NOT_SIGNED.size = intOr(pageShell.size, q.size)
}

/** 待解除员工 (离职流程联动入口) */
const needTerminateSeq = reqSeq()

export async function loadNeedTerminate(q: ContractNotSignedQuery): Promise<void> {
  lastNeedTerminateQuery = { ...q }
  const my = needTerminateSeq.next()
  const params = new URLSearchParams({ page: String(q.page), size: String(q.size) })
  if (q.keyword.trim()) params.set('keyword', q.keyword.trim())
  appendTableFilterParams(params, q.colFilters ?? {}, q.sort)
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>(
    `/personnel/contract/need-terminate?${params}`), '读取待解除员工')
  if (!needTerminateSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
  const pageShell = shell.rows ?? {}
  CONTRACT_NEED_TERMINATE.rows = (listOf<Record<string, unknown>>(pageShell.rows) ?? []).map(toNeedTerminateRow)
  CONTRACT_NEED_TERMINATE.total = intOr(pageShell.total, 0)
  CONTRACT_NEED_TERMINATE.page = intOr(pageShell.page, q.page)
  CONTRACT_NEED_TERMINATE.size = intOr(pageShell.size, q.size)
}

function contractFacetExtras(q: {
  keyword?: string
  typeId?: string
  companyId?: string
  status?: string
  expiring?: boolean
  employeeId?: string
}): Record<string, string | undefined> {
  return {
    keyword: q.keyword?.trim() || undefined,
    typeId: q.typeId || undefined,
    companyId: q.companyId || undefined,
    status: q.status || undefined,
    expiring: q.expiring ? '1' : undefined,
    employeeId: q.employeeId || undefined,
  }
}

export async function querySignedFacets(
  q: { keyword?: string; expiring?: boolean; typeId?: string; companyId?: string; status?: string; employeeId?: string },
  colKey: string,
  kw: string,
  activeFilters: ColumnFilterMap,
): Promise<FacetResult> {
  return queryServerFacets('/personnel/contract/signed/facets', colKey, kw, activeFilters,
    contractFacetExtras(q), { actionLabel: '读取已签合同筛选项' })
}

export async function queryRecordFacets(
  q: { keyword?: string; expiring?: boolean; typeId?: string; companyId?: string; status?: string; employeeId?: string },
  colKey: string,
  kw: string,
  activeFilters: ColumnFilterMap,
): Promise<FacetResult> {
  return queryServerFacets('/personnel/contract/records/facets', colKey, kw, activeFilters,
    contractFacetExtras(q), { actionLabel: '读取签订记录筛选项' })
}

export async function queryNotSignedFacets(
  q: { keyword?: string },
  colKey: string,
  kw: string,
  activeFilters: ColumnFilterMap,
): Promise<FacetResult> {
  return queryServerFacets('/personnel/contract/not-signed/facets', colKey, kw, activeFilters, {
    keyword: q.keyword?.trim() || undefined,
  }, { actionLabel: '读取未签员工筛选项' })
}

export async function queryNeedTerminateFacets(
  q: { keyword?: string },
  colKey: string,
  kw: string,
  activeFilters: ColumnFilterMap,
): Promise<FacetResult> {
  return queryServerFacets('/personnel/contract/need-terminate/facets', colKey, kw, activeFilters, {
    keyword: q.keyword?.trim() || undefined,
  }, { actionLabel: '读取待解除员工筛选项' })
}

/** 30 天内到期合同 (不写共享台账态; 关怀通知页的合同到期名单) */
export async function fetchExpiringContracts(): Promise<ContractRow[]> {
  const params = new URLSearchParams({ expiring: '1', page: '1', size: '200' })
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>(
    `/personnel/contract/signed?${params}`), '读取到期合同')
  const pageShell = shell.rows ?? {}
  return (listOf<Record<string, unknown>>(pageShell.rows) ?? []).map(toContractRow)
}

/** 合同概况五计数 */
const contractStatsSeq = reqSeq()

export async function loadContractStats(): Promise<void> {
  const my = contractStatsSeq.next()
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>('/personnel/contract/stats'), '读取合同概况')
  if (!contractStatsSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
  const r = shell.rows ?? {}
  CONTRACT_STATS.expireCount = intOr(r.expireCount, 0)
  CONTRACT_STATS.unsignCount = intOr(r.unsignCount, 0)
  CONTRACT_STATS.unrenewCount = intOr(r.unrenewCount, 0)
  CONTRACT_STATS.abnormalCount = intOr(r.abnormalCount, 0)
  CONTRACT_STATS.signCount = intOr(r.signCount, 0)
}

/** 换水单飞: 字典 + 概况 + 已签首页一起灌 (其余页签按需拉) */
const contractBoot = makeBoot(PERSONNEL_CONTRACT_API_ON, async () => {
  await Promise.all([
    loadContractTypes(),
    loadContractCompanies(),
    loadContractStats(),
    loadSigned(lastSignedQuery),
  ])
}, 'personnelContract')
export const ensureContractBoot = contractBoot.boot

/** 写后统一重拉: 概况 + 四本列表 (合同动作会同时改变台账/记录/未签/待解除) */
async function refreshAfterWrite(): Promise<void> {
  await Promise.all([
    loadContractStats(),
    loadSigned(lastSignedQuery),
    loadRecords(lastRecordsQuery),
    loadNotSigned(lastNotSignedQuery),
    loadNeedTerminate(lastNeedTerminateQuery),
  ])
}

// ──── 动作可用性 (库内原值口径单源; 后端仍是最终闸, 这里只决定行内按钮显不显示) ────

interface ContractActions {
  renew: boolean
  finalize: boolean
  remove: boolean
  terminate: boolean
  changeType: boolean
}

export function contractActions(row: ContractRow): ContractActions {
  const open = row.statusRaw === CONTRACT_STATES.active || row.statusRaw === CONTRACT_STATES.notStarted
  return {
    // 续签: 已解除/已终止不可续 (后端 assertRenewable); 已到期但未处理仍可续
    renew: row.statusRaw !== CONTRACT_STATES.removed && row.statusRaw !== CONTRACT_STATES.terminated,
    finalize: open,
    remove: open,
    terminate: open,
    changeType: open,
  }
}

// ──── 写动作 (红线 A9: 失败一律 throw Error(人话/后端原句); 视图只经 submitWithToast 收口) ────

function batchOutcome(raw: Record<string, unknown>): ContractBatchOutcome {
  return {
    successCount: intOr(raw.successCount, 0),
    errorCount: intOr(raw.errorCount, 0),
    errorList: (listOf<unknown>(raw.errorList) ?? []).map((e) => text(e)),
    tips: text(raw.tips),
  }
}

/** 批量口收口: 有失败行抛汇总错误 (列表已刷), 全成功安静返回 */
async function runBatch(path: string, body: Record<string, unknown>, action: string): Promise<void> {
  assertApiOn(PERSONNEL_CONTRACT_API_ON, '合同管理', action)
  const raw = unwrap(await post<Envelope<Record<string, unknown>>>(path, body), action)
  const outcome = batchOutcome(raw)
  await refreshAfterWrite()
  if (outcome.errorCount > 0) {
    const detail = outcome.errorList.join('；')
    throw new Error(`${action}有 ${outcome.errorCount} 条未成功：${detail}`)
  }
}

/** 签订合同 (同员工 + 同类型重签时签署序号 +1; 合同编号唯一) */
export async function signContract(form: ContractSignForm): Promise<void> {
  assertApiOn(PERSONNEL_CONTRACT_API_ON, '合同管理', '签订合同')
  if (!form.employeeId) throw new Error('员工为必填')
  if (!form.contractTypeId) throw new Error('合同类型为必填')
  if (!form.contractCompanyId) throw new Error('签约主体为必填')
  if (!form.contractNo.trim()) throw new Error('合同编号为必填')
  if (!form.startDate) throw new Error('合同开始日期为必填')
  const body: Record<string, unknown> = {
    employeeId: form.employeeId,
    contractTypeId: form.contractTypeId,
    contractCompanyId: form.contractCompanyId,
    contractNo: form.contractNo.trim(),
    startDate: form.startDate,
    endDate: form.endDate || undefined,
    // v-model.number 清空输入框时会给空串, 这里统一折成 null 再省略
    termYear: num(form.termYear) ?? undefined,
    signDate: form.signDate || undefined,
    remark: form.remark.trim(),
  }
  unwrap(await post<Envelope<unknown>>('/personnel/contract/sign', body), '签订合同')
  await refreshAfterWrite()
}

/** 批量续签 (keepContinue = 新合同起期接旧合同结束日次日, 否则用签署日) */
export async function renewContracts(ids: string[], endDate: string, signDate: string,
  keepContinue: boolean): Promise<void> {
  if (!ids.length) throw new Error('请选择至少一份合同')
  if (!endDate) throw new Error('续签结束日期为必填')
  await runBatch('/personnel/contract/renew', {
    contractIds: ids,
    endDate,
    signDate: signDate || undefined,
    keepContinue,
  }, '续签')
}

/** 办结 (单份走 /finalize, 多份走 /batch-finalize; 只记办结日期, 不改状态) */
export async function finalizeContracts(ids: string[], finalizeDate: string): Promise<void> {
  if (!ids.length) throw new Error('请选择至少一份合同')
  if (!finalizeDate) throw new Error('办结日期为必填')
  if (ids.length === 1) {
    assertApiOn(PERSONNEL_CONTRACT_API_ON, '合同管理', '办结')
    unwrap(await post<Envelope<unknown>>('/personnel/contract/finalize', {
      id: ids[0], finalizeDate,
    }), '办结')
    await refreshAfterWrite()
    return
  }
  await runBatch('/personnel/contract/batch-finalize', { ids, finalizeDate }, '批量办结')
}

/** 解除合同 (日期须落在合同期内; 状态 → 已解除) */
export async function removeContracts(ids: string[], date: string, remark: string): Promise<void> {
  await endContracts('remove', ids, date, remark)
}

/** 终止合同 (日期须落在合同期内; 状态 → 已终止) */
export async function terminateContracts(ids: string[], date: string, remark: string): Promise<void> {
  await endContracts('terminate', ids, date, remark)
}

async function endContracts(mode: 'remove' | 'terminate', ids: string[], date: string,
  remark: string): Promise<void> {
  const action = mode === 'remove' ? '解除' : '终止'
  if (!ids.length) throw new Error('请选择至少一份合同')
  if (!date) throw new Error(`请选择${action}日期`)
  if (ids.length === 1) {
    assertApiOn(PERSONNEL_CONTRACT_API_ON, '合同管理', action)
    unwrap(await post<Envelope<unknown>>(`/personnel/contract/${mode}`, {
      id: ids[0], date, remark: remark.trim(),
    }), action)
    await refreshAfterWrite()
    return
  }
  await runBatch(`/personnel/contract/batch-${mode}`, { ids, date, remark: remark.trim() }, `批量${action}`)
}

/** 调整合同类型 (只换类型与编号, 起止日期不动; 新类型须启用且适配员工用工类型) */
export async function changeContractType(id: string, contractTypeId: string): Promise<void> {
  assertApiOn(PERSONNEL_CONTRACT_API_ON, '合同管理', '调整合同类型')
  if (!id) throw new Error('合同为必填')
  if (!contractTypeId) throw new Error('合同类型为必填')
  unwrap(await post<Envelope<unknown>>('/personnel/contract/change-type', { id, contractTypeId }), '调整合同类型')
  await refreshAfterWrite()
}
