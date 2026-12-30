// 人事流程散页数据层 — 转正管理 / 离职管理 / 人事动态 三页共用
// 契约照后端实装 (server com.jc.oa.hros.personnel, 实拿报文核对):
//   试用期员工 / 已离职 → GET /api/personnel/employees (workStatus=1 / 4 单状态筛选,
//     keyword 模糊姓名/工号/手机, 服务端分页; 行形状与花名册同一套 PersonnelRow);
//   待离职 → GET /api/personnel/leave/on-leave-list (状态 3 员工 + 待确认离职单, 离职日/类型/原因/司龄);
//   试用到期提醒 → GET /api/personnel/employee/probations (应转正日 <= 30 天, 按到期日升序);
//   人事动态 → GET /api/personnel/employee/hr-history (时间倒序, 可按员工过滤, 服务端分页)。
// 写动作不在这里: 转正/确认离职复用 data/personnel 的既有写函数 (状态机单源), 页面写后自行重拉本层列表。
import { reactive } from 'vue'
import { get } from '@/api/http'
import { reqSeq } from '@/utils/reqSeq'
import { makeBoot, unwrap } from '@/data/helpers'
import type { Envelope } from '@/data/helpers'
import { domainOn } from '@/utils/apiDomains'
import { queryServerFacets } from '@/data/tableFilterApi'
import {
  appendTableFilterParams,
  type ColumnFilterMap,
  type FacetResult,
  type TableSortState,
} from '@/biz/tableFilter'
import {
  fetchPersonnelPage, queryEmployeesFacets, type PersonnelPageResult,
} from '@/data/personnel'

/** 域开关 (三页读都是人事域) */
const PERSONNEL_FLOW_API_ON: boolean = domainOn('personnel')

// ──── 行形状 (照后端视图 record 的 camelCase 实键; Long 键序列化成字符串) ────

/** 试用到期提醒行的状态文案 (该端点只回试用档员工, 与 WorkStatusEnum 文案同口径) */
export const PROBATION_STATUS_TEXT = '试用'

/** 试用到期提醒行 (ProbationRowView) */
export interface ProbationReminder {
  employeeId: string
  empName: string
  empNo: string
  depName: string
  positionName: string
  hireDate: string
  probationMonths: number | null
  dueDate: string
  daysLeft: number
  /** 待确认转正单关联审批单状态码 (1审批中/2已通过/3已驳回/4已撤销; 无在途审批 = null) */
  pendingApprovalStatus: number | null
}

/** 待离职行 (OnLeaveRowView; 离职单字段来自最新待确认单) */
export interface OnLeaveRow {
  id: string
  empName: string
  empNo: string
  depId: string
  depName: string
  positionName: string
  hireDate: string
  workAge: string
  leaveDate: string
  leaveApplyDate: string
  leaveType: number | null
  leaveTypeText: string
  leaveReason: number | null
  leaveReasonText: string
  leaveReasonDesc: string
  leaveSlipId: string
  remark: string
  /** 离职单关联审批单状态码 (1审批中/2已通过/3已驳回/4已撤销; 未提交审批 = null) */
  approvalStatus: number | null
}

/** 人事动态行 (HistoryRowView) */
export interface HistoryRow {
  addDt: string
  content: string
  empDetailUrl: string
  remark: string
}

export interface FlowListQuery {
  keyword: string
  page: number
  size: number
  colFilters?: ColumnFilterMap
  sort?: TableSortState
}

export interface HistoryQuery {
  employeeId: string
  keyword?: string
  page: number
  size: number
  colFilters?: ColumnFilterMap
  sort?: TableSortState
}

// ──── 响应式状态 (真轨初始空, 等换水; 红线 A4: 状态只生在 data 层) ────

/** 试用期员工 (workStatus=1) */
export const PROBATION_LIST = reactive<PersonnelPageResult>({ rows: [], total: 0, page: 1, size: 20 })
/** 已离职员工 (workStatus=4) */
export const LEFT_LIST = reactive<PersonnelPageResult>({ rows: [], total: 0, page: 1, size: 20 })
/** 试用到期提醒 (非分页, 至多 200 行) */
export const PROBATIONS = reactive<ProbationReminder[]>([])
/** 待离职员工 + 离职单 */
export const ON_LEAVE_LIST = reactive<{ rows: OnLeaveRow[]; total: number; page: number; size: number }>({
  rows: [], total: 0, page: 1, size: 20,
})
/** 人事动态 */
export const HR_HISTORY = reactive<{ rows: HistoryRow[]; total: number; page: number; size: number }>({
  rows: [], total: 0, page: 1, size: 20,
})
/** 转正四计数卡 (全部待转正/超期未转正/今日待转正/30日内待转正) */
export const PROBATION_STATS = reactive<{ total: number; overdue: number; dueToday: number; within30: number }>({
  total: 0, overdue: 0, dueToday: 0, within30: 0,
})
/** 离职五计数卡 (全部待离职/超期未离职/今日待离职/30日内待离职/已离职) */
export const DEPARTURE_STATS = reactive<{ pending: number; overdue: number; dueToday: number; within30: number; left: number }>({
  pending: 0, overdue: 0, dueToday: 0, within30: 0, left: 0,
})

// 各页最近一次查询 (写后重拉/换水回灌用)
let lastProbationQuery: FlowListQuery = { keyword: '', page: 1, size: 20 }
let lastLeftQuery: FlowListQuery = { keyword: '', page: 1, size: 20 }
let lastOnLeaveQuery: FlowListQuery = { keyword: '', page: 1, size: 20 }
let lastHistoryQuery: HistoryQuery = { employeeId: '', page: 1, size: 20 }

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

function toProbation(r: Record<string, unknown>): ProbationReminder {
  return {
    employeeId: text(r.employeeId),
    empName: text(r.empName),
    empNo: text(r.empNo),
    depName: text(r.depName),
    positionName: text(r.positionName),
    hireDate: text(r.hireDate),
    probationMonths: num(r.probationMonths),
    dueDate: text(r.dueDate),
    daysLeft: intOr(r.daysLeft, 0),
    pendingApprovalStatus: num(r.pendingApprovalStatus),
  }
}

function toOnLeave(r: Record<string, unknown>): OnLeaveRow {
  return {
    id: text(r.id),
    empName: text(r.empName),
    empNo: text(r.empNo),
    depId: text(r.depId),
    depName: text(r.depName),
    positionName: text(r.positionName),
    hireDate: text(r.hireDate),
    workAge: text(r.workAge),
    leaveDate: text(r.leaveDate),
    leaveApplyDate: text(r.leaveApplyDate),
    leaveType: num(r.leaveType),
    leaveTypeText: text(r.leaveTypeText),
    leaveReason: num(r.leaveReason),
    leaveReasonText: text(r.leaveReasonText),
    leaveReasonDesc: text(r.leaveReasonDesc),
    leaveSlipId: text(r.leaveSlipId),
    remark: text(r.remark),
    approvalStatus: num(r.approvalStatus),
  }
}

function toHistory(r: Record<string, unknown>): HistoryRow {
  return {
    addDt: text(r.addDt),
    content: text(r.content),
    empDetailUrl: text(r.empDetailUrl),
    remark: text(r.remark),
  }
}

// ──── 读端点 (信封 code≠OK 一律折 Error(后端原句); 视图经 readWithToast 收口) ────

/** 试用期员工分页 (workStatus=1) */
const probationPageSeq = reqSeq()

export async function loadProbationPage(q: FlowListQuery): Promise<void> {
  lastProbationQuery = { ...q }
  const my = probationPageSeq.next()
  const result = await fetchPersonnelPage({
    keyword: q.keyword,
    departmentId: '',
    workStatus: '1',
    workType: '',
    page: q.page,
    size: q.size,
    colFilters: q.colFilters,
    sort: q.sort,
  })
  if (!probationPageSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
  PROBATION_LIST.rows = result.rows
  PROBATION_LIST.total = result.total
  PROBATION_LIST.page = result.page
  PROBATION_LIST.size = result.size
}

/** 已离职员工分页 (workStatus=4; 行带最近离职单的离职日/类型) */
const leftPageSeq = reqSeq()

export async function loadLeftPage(q: FlowListQuery): Promise<void> {
  lastLeftQuery = { ...q }
  const my = leftPageSeq.next()
  const result = await fetchPersonnelPage({
    keyword: q.keyword,
    departmentId: '',
    workStatus: '4',
    workType: '',
    page: q.page,
    size: q.size,
    colFilters: q.colFilters,
    sort: q.sort,
  })
  if (!leftPageSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
  LEFT_LIST.rows = result.rows
  LEFT_LIST.total = result.total
  LEFT_LIST.page = result.page
  LEFT_LIST.size = result.size
}

/** 试用到期提醒 (应转正日 <= 30 天; 0 行 = 暂无临期) */
const probationsSeq = reqSeq()

export async function loadProbations(): Promise<void> {
  const my = probationsSeq.next()
  const shell = unwrap(await get<Envelope<{ rows?: unknown }>>('/personnel/employee/probations'), '读取试用到期提醒')
  const rows = listOf<Record<string, unknown>>(shell.rows) ?? []
  if (!probationsSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
  PROBATIONS.splice(0, PROBATIONS.length, ...rows.map(toProbation))
}

/** 待离职列表 (状态 3 + 待确认离职单) */
const onLeavePageSeq = reqSeq()

export async function loadOnLeavePage(q: FlowListQuery): Promise<void> {
  lastOnLeaveQuery = { ...q }
  const my = onLeavePageSeq.next()
  const params = new URLSearchParams({ page: String(q.page), size: String(q.size) })
  if (q.keyword.trim()) params.set('keyword', q.keyword.trim())
  appendTableFilterParams(params, q.colFilters ?? {}, q.sort)
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>(
    `/personnel/leave/on-leave-list?${params}`), '读取待离职列表')
  if (!onLeavePageSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
  const pageShell = shell.rows ?? {}
  ON_LEAVE_LIST.rows = (listOf<Record<string, unknown>>(pageShell.rows) ?? []).map(toOnLeave)
  ON_LEAVE_LIST.total = intOr(pageShell.total, 0)
  ON_LEAVE_LIST.page = intOr(pageShell.page, q.page)
  ON_LEAVE_LIST.size = intOr(pageShell.size, q.size)
}

/** 人事动态分页 (employeeId 空串 = 全员; 时间倒序) */
const historyPageSeq = reqSeq()

export async function loadHistoryPage(q: HistoryQuery): Promise<void> {
  lastHistoryQuery = { ...q }
  const my = historyPageSeq.next()
  const params = new URLSearchParams({ page: String(q.page), size: String(q.size) })
  if (q.employeeId) params.set('employeeId', q.employeeId)
  if (q.keyword?.trim()) params.set('keyword', q.keyword.trim())
  appendTableFilterParams(params, q.colFilters ?? {}, q.sort)
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>(
    `/personnel/employee/hr-history?${params}`), '读取人事动态')
  if (!historyPageSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
  const pageShell = shell.rows ?? {}
  HR_HISTORY.rows = (listOf<Record<string, unknown>>(pageShell.rows) ?? []).map(toHistory)
  HR_HISTORY.total = intOr(pageShell.total, 0)
  HR_HISTORY.page = intOr(pageShell.page, q.page)
  HR_HISTORY.size = intOr(pageShell.size, q.size)
}

export async function queryProbationEmployeeFacets(
  q: { keyword?: string },
  colKey: string,
  kw: string,
  activeFilters: ColumnFilterMap,
): Promise<FacetResult> {
  return queryEmployeesFacets({ keyword: q.keyword, workStatus: '1' }, colKey, kw, activeFilters)
}

export async function queryLeftEmployeeFacets(
  q: { keyword?: string },
  colKey: string,
  kw: string,
  activeFilters: ColumnFilterMap,
): Promise<FacetResult> {
  return queryEmployeesFacets({ keyword: q.keyword, workStatus: '4' }, colKey, kw, activeFilters)
}

export async function queryOnLeaveFacets(
  q: { keyword?: string },
  colKey: string,
  kw: string,
  activeFilters: ColumnFilterMap,
): Promise<FacetResult> {
  return queryServerFacets('/personnel/leave/on-leave-list/facets', colKey, kw, activeFilters, {
    keyword: q.keyword?.trim() || undefined,
  }, { actionLabel: '读取待离职筛选项' })
}

export async function queryHistoryFacets(
  q: { employeeId?: string; keyword?: string },
  colKey: string,
  kw: string,
  activeFilters: ColumnFilterMap,
): Promise<FacetResult> {
  return queryServerFacets('/personnel/employee/hr-history/facets', colKey, kw, activeFilters, {
    employeeId: q.employeeId || undefined,
    keyword: q.keyword?.trim() || undefined,
  }, { actionLabel: '读取人事动态筛选项' })
}

/** 转正四计数卡 */
const probationStatsSeq = reqSeq()

export async function loadProbationStats(): Promise<void> {
  const my = probationStatsSeq.next()
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>(
    '/personnel/employee/probation-stats'), '读取转正统计')
  if (!probationStatsSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
  const v = shell.rows ?? {}
  PROBATION_STATS.total = intOr(v.total, 0)
  PROBATION_STATS.overdue = intOr(v.overdue, 0)
  PROBATION_STATS.dueToday = intOr(v.dueToday, 0)
  PROBATION_STATS.within30 = intOr(v.within30, 0)
}

/** 离职五计数卡 */
const departureStatsSeq = reqSeq()

export async function loadDepartureStats(): Promise<void> {
  const my = departureStatsSeq.next()
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>(
    '/personnel/leave/departure-stats'), '读取离职统计')
  if (!departureStatsSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
  const v = shell.rows ?? {}
  DEPARTURE_STATS.pending = intOr(v.pending, 0)
  DEPARTURE_STATS.overdue = intOr(v.overdue, 0)
  DEPARTURE_STATS.dueToday = intOr(v.dueToday, 0)
  DEPARTURE_STATS.within30 = intOr(v.within30, 0)
  DEPARTURE_STATS.left = intOr(v.left, 0)
}

// ──── 换水单飞 (每页一份槽位, 失败挂 BOOT_ERRORS 由 DataLoadBanner 显式警示) ────

const probationBoot = makeBoot(PERSONNEL_FLOW_API_ON, async () => {
  await Promise.all([loadProbationPage(lastProbationQuery), loadProbations(), loadProbationStats()])
}, 'personnelProbation')
export const ensureProbationBoot = probationBoot.boot

const departureBoot = makeBoot(PERSONNEL_FLOW_API_ON, async () => {
  await Promise.all([loadOnLeavePage(lastOnLeaveQuery), loadLeftPage(lastLeftQuery), loadDepartureStats()])
}, 'personnelDeparture')
export const ensureDepartureBoot = departureBoot.boot

const dynamicBoot = makeBoot(PERSONNEL_FLOW_API_ON, async () => {
  await loadHistoryPage(lastHistoryQuery)
}, 'personnelDynamic')
export const ensureDynamicBoot = dynamicBoot.boot
