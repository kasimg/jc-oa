// 电子合同数据层 — /econtract 台账页单源 (契约照后端实装: server com.jc.oa.hros.contract
//   EcontractReadController / EcontractWriteController + Econtract*/Econtracts* dto 现读现抄)
//   读 GET /api/econtract/contracts (employeeId/contractType/status 过滤 + 分页壳; status 四档展示态,
//     其中 2 即将到期 / 3 已到期由后端读时按到期日现算标注, DB 只存 1 履行中 / 4 已解除);
//   写 POST /api/econtract/contract/save (登记/编辑合一, id 空 = 登记恒履行中)
//     + /terminate (解除终态, 再改/重复解除拒 CON-1011)。
//   HTTP 恒 200, 业务失败走信封 code (CON-1xxx), 本层把 code≠OK 折成 Error(后端原句) ——
//     拒因文案单源在后端 EcontractErrorCode, 不在这层复写 (撞号 CON-1002 / 枚举闸 CON-1003~1004 /
//     日期闸 CON-1006~1009 / 终态拒 CON-1011 一律原句上屏), 前端只做必填薄预检。
// 轨口径照 org/personnel/payroll 裁决 (红线 G): 只认真轨; 写动作抛「未开启真轨」人话。
import { reactive } from 'vue'
import { get, post } from '@/api/http'
import { reqSeq } from '@/utils/reqSeq'
import { assertApiOn, unwrap } from '@/data/helpers'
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
const ECON_API_ON: boolean = domainOn('econtract')

// ──── 枚举与值域常量 (红线 A3: 状态/枚举标签映射只住 data 层; 码值照后端 EcontractTypeEnum /
//      EcontractTermTypeEnum / EcontractStatusEnum) ────

/** 合同类型码 (1 劳动合同 / 2 保密协议 / 3 实习协议) */
export const CONTRACT_TYPES = { labor: 1, nda: 2, internship: 3 } as const

export const CONTRACT_TYPE_OPTIONS: readonly { code: number; label: string }[] = [
  { code: CONTRACT_TYPES.labor, label: '劳动合同' },
  { code: CONTRACT_TYPES.nda, label: '保密协议' },
  { code: CONTRACT_TYPES.internship, label: '实习协议' },
]

/** 期限类型码 (1 固定期限必填到期日 / 2 无固定期限禁带到期日) */
export const TERM_TYPES = { fixed: 1, open: 2 } as const

export const TERM_TYPE_OPTIONS: readonly { code: number; label: string }[] = [
  { code: TERM_TYPES.fixed, label: '固定期限' },
  { code: TERM_TYPES.open, label: '无固定期限' },
]

/** 展示态码 (四档; 2/3 为后端读时现算标注, 不可从写口进入) */
const ECON_STATUSES = { active: 1, expiring: 2, expired: 3, terminated: 4 } as const

export const ECON_STATUS_OPTIONS: readonly { code: number; label: string }[] = [
  { code: ECON_STATUSES.active, label: '履行中' },
  { code: ECON_STATUSES.expiring, label: '即将到期' },
  { code: ECON_STATUSES.expired, label: '已到期' },
  { code: ECON_STATUSES.terminated, label: '已解除' },
]

/** 展示态 → 彩色标签色档 (履行中绿 / 即将到期警示 / 已到期红 / 已解除灰; 脏码退 mute) */
export function econStatusTone(status: number): string {
  if (status === ECON_STATUSES.active) return 'up'
  if (status === ECON_STATUSES.expiring) return 'warn'
  if (status === ECON_STATUSES.expired) return 'down'
  return 'mute'
}

// ──── 行形状 (照 EcontractView 的 camelCase 实键; Long 键序列化成字符串) ────

/** 合同台账行 (status/statusText = 读时现算展示态; endDate 无固定期限 = 空串) */
interface EcontractRow {
  id: string
  employeeId: string
  employeeName: string
  contractNo: string
  contractType: number
  contractTypeText: string
  termType: number
  termTypeText: string
  startDate: string
  endDate: string
  status: number
  statusText: string
  remark: string
}

/** 分页查询参数 (employeeId/contractType/status 传空串 = 未筛选; 页码 1 起) */
export interface EcontractQuery {
  employeeId: string
  contractType: string
  status: string
  keyword?: string
  page: number
  size: number
  colFilters?: ColumnFilterMap
  sort?: TableSortState
}

/** 登记/编辑表单 (照 EcontractSaveRequest 实有键; status 不经本口, 解除只走 /terminate) */
export interface EcontractForm {
  id: string
  employeeId: string
  contractNo: string
  contractType: number
  termType: number
  startDate: string
  endDate: string
  remark: string
}

/** 分页列表容器 */
interface EcontractPage {
  rows: EcontractRow[]
  total: number
  page: number
  size: number
}

// ──── 响应式状态 (真轨初始空, 等换水; 红线 A4) ────

export const ECON_ROWS = reactive<EcontractPage>({ rows: [], total: 0, page: 1, size: 20 })

let lastQuery: EcontractQuery = { employeeId: '', contractType: '', status: '', page: 1, size: 20 }

// ──── 行归一化 (照 payrollMonthly 口径: 后端行按 Record 收, 逐键落形状, 缺键出默认) ────

function text(v: unknown): string {
  return v === null || v === undefined ? '' : String(v)
}
function intOr(v: unknown, fallback: number): number {
  if (v === null || v === undefined || v === '') return fallback
  const n = Number(v)
  return Number.isFinite(n) ? n : fallback
}
function listOf<T>(v: unknown): T[] | null {
  return Array.isArray(v) ? v as T[] : null
}

function toRow(r: Record<string, unknown>): EcontractRow {
  return {
    id: text(r.id),
    employeeId: text(r.employeeId),
    employeeName: text(r.employeeName),
    contractNo: text(r.contractNo),
    contractType: intOr(r.contractType, 0),
    contractTypeText: text(r.contractTypeText),
    termType: intOr(r.termType, 0),
    termTypeText: text(r.termTypeText),
    startDate: text(r.startDate),
    endDate: text(r.endDate),
    status: intOr(r.status, ECON_STATUSES.active),
    statusText: text(r.statusText),
    remark: text(r.remark),
  }
}

// ──── 读端点 (信封 code≠OK 一律折 Error(后端原句); 写反馈走 submitWithToast, 读面失败由视图 toast) ────

/** 拉合同台账分页并落 ECON_ROWS (筛选值非法后端同「未筛选」; 起始日倒序、id 倒序; 记住 query 供写后重拉) */
const econtractsSeq = reqSeq()

export async function loadEcontracts(q: EcontractQuery): Promise<void> {
  lastQuery = { ...q }
  const my = econtractsSeq.next()
  const params = new URLSearchParams({ page: String(q.page), size: String(q.size) })
  if (q.employeeId) params.set('employeeId', q.employeeId)
  if (q.contractType) params.set('contractType', q.contractType)
  if (q.status) params.set('status', q.status)
  if (q.keyword?.trim()) params.set('keyword', q.keyword.trim())
  appendTableFilterParams(params, q.colFilters ?? {}, q.sort)
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>(
    `/econtract/contracts?${params}`), '读取电子合同台账')
  if (!econtractsSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
  const pageShell = shell.rows ?? {}
  ECON_ROWS.rows = (listOf<Record<string, unknown>>(pageShell.rows) ?? []).map(toRow)
  ECON_ROWS.total = intOr(pageShell.total, 0)
  ECON_ROWS.page = intOr(pageShell.page, q.page)
  ECON_ROWS.size = intOr(pageShell.size, q.size)
}

export async function queryEcontractFacets(
  q: { keyword?: string; employeeId?: string; contractType?: string; status?: string },
  colKey: string,
  kw: string,
  activeFilters: ColumnFilterMap,
): Promise<FacetResult> {
  return queryServerFacets('/econtract/contracts/facets', colKey, kw, activeFilters, {
    keyword: q.keyword?.trim() || undefined,
    employeeId: q.employeeId || undefined,
    contractType: q.contractType || undefined,
    status: q.status || undefined,
  }, { actionLabel: '读取电子合同筛选项' })
}

/** 按「最近一次查询」重拉 (写动作成功后回列表用) */
async function reloadEcontracts(): Promise<void> {
  await loadEcontracts(lastQuery)
}

/** 列表行回查 (编辑弹窗打开时取当前行; 翻页后旧行不在当前页 = null, 视图不打开陈旧弹窗) */
export function findEcontract(id: string): EcontractRow | null {
  return ECON_ROWS.rows.find((r) => r.id === id) ?? null
}

// ──── 写动作 (红线 A9: 失败一律 throw Error(后端原句); 视图只经 submitWithToast 收口) ────

/**
 * 登记/编辑合同 (id 空 = 登记, 恒落履行中)。
 * 前端只做必填与期限一致性薄预检; 撞号 CON-1002 / 员工查无 CON-1005 / 枚举闸 CON-1003~1004 /
 * 日期闸 CON-1006~1009 / 已解除终态拒改 CON-1011 以后端原句为准。
 */
export async function saveEcontract(form: EcontractForm): Promise<void> {
  assertApiOn(ECON_API_ON, '电子合同', '登记合同')
  const draft: EcontractForm = { ...form, contractNo: form.contractNo.trim() }
  if (!draft.employeeId) throw new Error('员工为必填')
  if (!draft.contractNo) throw new Error('合同编号为必填')
  if (!draft.startDate) throw new Error('起始日为必填')
  if (draft.termType === TERM_TYPES.fixed && !draft.endDate) throw new Error('固定期限合同须填到期日')
  if (draft.termType === TERM_TYPES.open && draft.endDate) throw new Error('无固定期限合同不能填到期日')
  unwrap(await post<Envelope<Record<string, unknown>>>('/econtract/contract/save', {
    id: draft.id || undefined,
    employeeId: draft.employeeId,
    contractNo: draft.contractNo,
    contractType: draft.contractType,
    termType: draft.termType,
    startDate: draft.startDate,
    endDate: draft.termType === TERM_TYPES.open ? '' : draft.endDate,
    remark: draft.remark,
  }), draft.id ? '编辑合同' : '登记合同')
  await reloadEcontracts()
}

/** 解除合同 (履行中 → 已解除终态; 展示态「即将到期/已到期」是读时标注, 同样可解除; 重复解除/再改 CON-1011 原句上屏) */
export async function terminateEcontract(id: string): Promise<void> {
  assertApiOn(ECON_API_ON, '电子合同', '解除合同')
  if (!id) throw new Error('缺少合同 id')
  unwrap(await post<Envelope<Record<string, unknown>>>('/econtract/contract/terminate', { id }), '解除合同')
  await reloadEcontracts()
}
