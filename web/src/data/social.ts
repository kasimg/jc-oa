// 社保公积金数据层 — /social 台账页单源 (契约照后端实装: server com.jc.oa.hros.social
//   SocialReadController / SocialRecordController + SocialRecord*/SocialRecords* dto 现读现抄)
//   读 GET /api/social/records (employeeId/startYm/endYm/fundKind/status 过滤 + 分页壳;
//     startYm/endYm 收 yyyy-MM 与 yyyyMM 两形词面, 非法同「未筛选」);
//   写 POST /api/social/record/save (登记/编辑合一, id 空 = 登记) + /stop (停缴终态)。
//   HTTP 恒 200, 业务失败走信封 code (SOC-1xxx), 本层把 code≠OK 折成 Error(后端原句) ——
//     拒因文案单源在后端 SocialErrorCode, 不在这层复写 (撞档 SOC-1002 / 险种闸 SOC-1003 /
//     请求状态只收 1/2 SOC-1004 / 金额闸 SOC-1005 / 员工查无 SOC-1006 / 终态拒 SOC-1007 原句上屏)。
//   金额 BigDecimal 后端序列化为字符串, 本层 Number 收敛展示 (money 单源)。
// 轨口径照 org/personnel/payroll/econtract 裁决 (红线 G): 只认真轨; 写动作抛「未开启真轨」人话。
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
const SOC_API_ON: boolean = domainOn('social')

// ──── 枚举与值域常量 (红线 A3: 状态/枚举标签映射只住 data 层; 码值照后端 SocialFundKindEnum /
//      SocialRecordStatusEnum) ────

/** 险种码 (1 社保 / 2 公积金) */
const FUND_KINDS = { social: 1, housing: 2 } as const

export const FUND_KIND_OPTIONS: readonly { code: number; label: string }[] = [
  { code: FUND_KINDS.social, label: '社保' },
  { code: FUND_KINDS.housing, label: '公积金' },
]

/** 状态码 (1 正常 / 2 欠缴 / 3 已停缴; 3 为 /stop 专属终态, 不经 save 写口 SOC-1004) */
const SOC_STATUSES = { normal: 1, arrears: 2, stopped: 3 } as const

/** 筛选用全三档下拉 (列表展示文案吃后端 statusText 单源) */
export const SOC_STATUS_OPTIONS: readonly { code: number; label: string }[] = [
  { code: SOC_STATUSES.normal, label: '正常' },
  { code: SOC_STATUSES.arrears, label: '欠缴' },
  { code: SOC_STATUSES.stopped, label: '已停缴' },
]

/** 表单可用状态两档 (已停缴不进表单 —— 停缴只走列表行「停缴」动作口) */
export const SOC_FORM_STATUS_OPTIONS: readonly { code: number; label: string }[] = [
  { code: SOC_STATUSES.normal, label: '正常' },
  { code: SOC_STATUSES.arrears, label: '欠缴' },
]

/** 状态 → 彩色标签色档 (正常绿 / 欠缴警示 / 已停缴灰; 脏码退 mute) */
export function socStatusTone(status: number): string {
  if (status === SOC_STATUSES.normal) return 'up'
  if (status === SOC_STATUSES.arrears) return 'warn'
  return 'mute'
}

/** 缴纳年值域 (后端闸同口径 1970~2100) */
export const SOC_YEAR_MIN = 1970
export const SOC_YEAR_MAX = 2100

/** 缴纳月 1~12 下拉 */
export const SOC_MONTH_OPTIONS: readonly number[] = Array.from({ length: 12 }, (_, i) => i + 1)

// ──── 行形状 (照 SocialRecordView 的 camelCase 实键; Long 键序列化成字符串, BigDecimal 序列化成字符串) ────

/** 缴纳记录行 (ymText = 后端词面单源「yyyy-MM」, 前端免拼) */
interface SocialRecordRow {
  id: string
  employeeId: string
  employeeName: string
  statYear: number
  statMonth: number
  ymText: string
  fundKind: number
  fundKindText: string
  baseAmount: number
  companyAmount: number
  personalAmount: number
  status: number
  statusText: string
}

/** 分页查询参数 (空串 = 未筛选; startYm/endYm 原样透传, 非法后端同未筛选; 页码 1 起) */
export interface SocialQuery {
  employeeId: string
  startYm: string
  endYm: string
  fundKind: string
  status: string
  keyword?: string
  page: number
  size: number
  colFilters?: ColumnFilterMap
  sort?: TableSortState
}

/** 登记/编辑表单 (照 SocialRecordSaveRequest 实有键; 金额空串 = 未传: 新增落 0 / 编辑保留原值) */
export interface SocialRecordForm {
  id: string
  employeeId: string
  statYear: number | null
  statMonth: number | null
  fundKind: number
  baseAmount: string
  companyAmount: string
  personalAmount: string
  status: number
}

/** 分页列表容器 */
interface SocialPage {
  rows: SocialRecordRow[]
  total: number
  page: number
  size: number
}

// ──── 响应式状态 (真轨初始空, 等换水; 红线 A4) ────

export const SOC_ROWS = reactive<SocialPage>({ rows: [], total: 0, page: 1, size: 20 })

let lastQuery: SocialQuery = { employeeId: '', startYm: '', endYm: '', fundKind: '', status: '', page: 1, size: 20 }

// ──── 行归一化 (照 econtract 口径: 后端行按 Record 收, 逐键落形状, 缺键出默认) ────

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

function toRow(r: Record<string, unknown>): SocialRecordRow {
  return {
    id: text(r.id),
    employeeId: text(r.employeeId),
    employeeName: text(r.employeeName),
    statYear: intOr(r.statYear, 0),
    statMonth: intOr(r.statMonth, 0),
    ymText: text(r.ymText),
    fundKind: intOr(r.fundKind, 0),
    fundKindText: text(r.fundKindText),
    baseAmount: intOr(r.baseAmount, 0),
    companyAmount: intOr(r.companyAmount, 0),
    personalAmount: intOr(r.personalAmount, 0),
    status: intOr(r.status, SOC_STATUSES.normal),
    statusText: text(r.statusText),
  }
}

// ──── 读端点 (信封 code≠OK 一律折 Error(后端原句); 写反馈走 submitWithToast, 读面失败由视图 toast) ────

/** 拉缴纳记录分页并落 SOC_ROWS (年月倒序、id 倒序; 记住 query 供写后重拉) */
const socialRecordsSeq = reqSeq()

export async function loadSocialRecords(q: SocialQuery): Promise<void> {
  lastQuery = { ...q }
  const my = socialRecordsSeq.next()
  const params = new URLSearchParams({ page: String(q.page), size: String(q.size) })
  if (q.employeeId) params.set('employeeId', q.employeeId)
  if (q.startYm.trim()) params.set('startYm', q.startYm.trim())
  if (q.endYm.trim()) params.set('endYm', q.endYm.trim())
  if (q.fundKind) params.set('fundKind', q.fundKind)
  if (q.status) params.set('status', q.status)
  if (q.keyword?.trim()) params.set('keyword', q.keyword.trim())
  appendTableFilterParams(params, q.colFilters ?? {}, q.sort)
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>(
    `/social/records?${params}`), '读取社保公积金台账')
  if (!socialRecordsSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
  const pageShell = shell.rows ?? {}
  SOC_ROWS.rows = (listOf<Record<string, unknown>>(pageShell.rows) ?? []).map(toRow)
  SOC_ROWS.total = intOr(pageShell.total, 0)
  SOC_ROWS.page = intOr(pageShell.page, q.page)
  SOC_ROWS.size = intOr(pageShell.size, q.size)
}

export async function querySocialFacets(
  q: { keyword?: string; employeeId?: string; startYm?: string; endYm?: string; fundKind?: string; status?: string },
  colKey: string,
  kw: string,
  activeFilters: ColumnFilterMap,
): Promise<FacetResult> {
  return queryServerFacets('/social/records/facets', colKey, kw, activeFilters, {
    keyword: q.keyword?.trim() || undefined,
    employeeId: q.employeeId || undefined,
    startYm: q.startYm?.trim() || undefined,
    endYm: q.endYm?.trim() || undefined,
    fundKind: q.fundKind || undefined,
    status: q.status || undefined,
  }, { actionLabel: '读取社保公积金筛选项' })
}

/** 按「最近一次查询」重拉 (写动作成功后回列表用) */
async function reloadSocialRecords(): Promise<void> {
  await loadSocialRecords(lastQuery)
}

/** 列表行回查 (编辑弹窗打开时取当前行; 翻页后旧行不在当前页 = null) */
export function findSocialRecord(id: string): SocialRecordRow | null {
  return SOC_ROWS.rows.find((r) => r.id === id) ?? null
}

// ──── 写动作 (红线 A9: 失败一律 throw Error(后端原句); 视图只经 submitWithToast 收口) ────

/** 金额输入收敛: 空串 = 未传 (新增落 0 / 编辑保留原值); 非数字/负数前端薄预检, 列宽与负额 SOC-1005 后端原句为准 */
function amountOrUndefined(v: string): number | undefined {
  const s = v.trim()
  if (!s) return undefined
  const n = Number(s)
  if (!Number.isFinite(n)) throw new Error('金额须为数字')
  if (n < 0) throw new Error('金额不能为负数')
  return n
}

/**
 * 登记/编辑缴纳记录 (id 空 = 登记)。员工×年月×险种未删行内唯一 (撞档 SOC-1002 文案带人名年月险种);
 * 请求状态只收 1 正常 / 2 欠缴 (SOC-1004); 前端只做必填与金额薄预检, 其余以后端原句为准。
 */
export async function saveSocialRecord(form: SocialRecordForm): Promise<void> {
  assertApiOn(SOC_API_ON, '社保公积金', '登记缴纳记录')
  if (!form.employeeId) throw new Error('员工为必填')
  if (!(form.statYear && form.statYear >= SOC_YEAR_MIN && form.statYear <= SOC_YEAR_MAX)) {
    throw new Error(`缴纳年须在 ${SOC_YEAR_MIN}~${SOC_YEAR_MAX}`)
  }
  if (!(form.statMonth && form.statMonth >= 1 && form.statMonth <= 12)) throw new Error('缴纳月须为 1~12')
  const amounts = {
    baseAmount: amountOrUndefined(form.baseAmount),
    companyAmount: amountOrUndefined(form.companyAmount),
    personalAmount: amountOrUndefined(form.personalAmount),
  }
  unwrap(await post<Envelope<Record<string, unknown>>>('/social/record/save', {
    id: form.id || undefined,
    employeeId: form.employeeId,
    statYear: form.statYear,
    statMonth: form.statMonth,
    fundKind: form.fundKind,
    baseAmount: amounts.baseAmount,
    companyAmount: amounts.companyAmount,
    personalAmount: amounts.personalAmount,
    status: form.status,
  }), form.id ? '编辑缴纳记录' : '登记缴纳记录')
  await reloadSocialRecords()
}

/** 停缴 (正常/欠缴 → 已停缴终态; 重复停缴与停缴后改值双拒 SOC-1007 原句上屏; 台账桩无恢复动作) */
export async function stopSocialRecord(id: string): Promise<void> {
  assertApiOn(SOC_API_ON, '社保公积金', '停缴')
  if (!id) throw new Error('缺少记录 id')
  unwrap(await post<Envelope<Record<string, unknown>>>('/social/record/stop', { id }), '停缴')
  await reloadSocialRecords()
}
