// 考勤统计数据层 — /attendance 页单源 (配置面与假期字典/方案/余额在同域 attendanceconfig.ts / leave.ts 拆分)
// 契约照后端实装 (server com.jc.oa.hros.attendance, controller + dto 实拿报文核对):
//   读 GET /api/attendance/groups (分页壳; keyword/enabled 筛选)、group (rows = {group, members[]})、
//     punches|dailies (分页壳; employeeId/date/status 可选)、monthlies (分页壳; year/month/groupId/departmentId/hasException 可选)、monthly (rows = {monthly, days[]}; 无月行 ATT-1037 先重算)、leave-balances
//     (全量; 已用/剩余后端派生, 负剩余 = 超休); Long 键经 Jackson 序列化成字符串, 本层统一 Number 收敛。写 POST /api/attendance/group/save|delete、member/bind|unbind (摘人带 confirmUnsettled 待确认闸)、
//     punch/record、daily/recalc、monthly/recalc|recalc-group、leave-balance/save|delete; HTTP 恒 200, 业务失败走信封 code (ATT-1xxx), 本层折 Error(后端原句) —— 拒因文案单源在后端
//     AttendanceErrorCode, 不在本层复写 (换组 ATT-1011 / 有成员删组 ATT-1013 / 值域与年月闸等一律原句上屏)。
// 轨口径照 org/personnel/approval 裁决 (红线 G): 只认真轨 —— mock 种子不做; 写动作抛「未开启真轨」人话。
import { reactive } from 'vue'
import { get, post } from '@/api/http'
import { appendTableFilterParams, type ColumnFilterMap, type TableSortState } from '@/biz/tableFilter'
import { assertApiOn, makeBoot, trimText, unwrap, unwrapVoid } from '@/data/helpers'
import type { Envelope } from '@/data/helpers'
import { LEAVE_CODES } from '@/data/leave'
import { domainOn } from '@/utils/apiDomains'
import { reqSeq } from '@/utils/reqSeq'
import { loadPersonCandidates, PERSON_ARCHIVE } from '@/data/personSource'
import { DAILY_STATES, PUNCH_TYPES, WORKDAY_OPTIONS } from './attendanceVocab'
import { AttendanceDetachUnsettledError, ATTENDANCE_DETACH_UNSETTLED_CODE } from './attendanceDetach'
import {
  patchCardConfigOf, patchCardSaveValues,
  type AttendancePatchCardConfig, type AttendancePatchCardInput,
} from './attendancePatchCard'

/** 域开关 (缺省未设置 VITE_API_DOMAINS = 真 API, 与全仓 C7 口径一致) */
export const ATTENDANCE_API_ON: boolean = domainOn('attendance')
// ──── 枚举与值域常量 (红线 A3: 状态/枚举标签映射只住 data 层; 码值照后端 enums 实装) ────

/** 考勤组行 (AttendanceGroupView, V144 刀1 改版: 组挂接班次, 时刻列由班次带出; 范围圈定 id 列表编辑回传保成员) */
export interface AttendanceGroupRow extends AttendancePatchCardConfig {
  id: string
  name: string
  attendanceType: number
  attendanceTypeText: string
  shiftId: string
  shiftName: string
  /** 班次连写时段词面 (后端 AttendanceStageUtils.spanText) */
  shiftSpan: string
  workdays: number[]
  /** 下周工作日 (双周模式才有值, 非双周后端折 null) */
  workdays2: number[] | null
  biweekly: boolean
  enabled: boolean
  memberCount: number
  /** 圈定部门/员工 id 快照 (编辑时回传 save 的 departmentIds/employeeIds, 差集不洗现成员) */
  scopeDepartmentIds: string[]
  scopeEmployeeIds: string[]
  /** 适用打卡点 id 集 (V298; 空 = 跟随全局全量) */
  cardPointIds: string[]
  selfShiftIds: string[] // V486 可自选班次 id 集 (空=全部工作班, 仅排班制组生效)
  createdAt: string
}
/** 组成员行 (AttendanceMemberView) */
export interface AttendanceMemberRow {
  employeeId: string
  employeeName: string
}

/** 打卡流水行 (AttendancePunchView) */
export interface AttendancePunchRow {
  id: string
  employeeId: string
  employeeName: string
  workDate: string
  punchType: number
  punchTypeText: string
  punchedAt: string
}

/** 日汇总行 (AttendanceDailyView) */
export interface AttendanceDailyRow {
  id: string
  employeeId: string
  employeeName: string
  workDate: string
  groupId: string
  groupName: string
  status: number
  statusText: string
  lateMinutes: number
  earlyMinutes: number
  firstPunchAt: string
  lastPunchAt: string
  /** V199 网格分钟面: 班次全天/请假/入账加班/公差 min + 假种快照 (null = 非请假日) */
  shiftMinutes: number
  leaveMinutes: number
  leaveType: number | null
  overtimeMinutes: number
  tripMinutes: number
  /** 月报日格文案 (√/旷工/缺卡/迟到/早退/迟退/公差/假种两字; 判定单源后端, 与 xlsx 导出同文案) */
  gridMark: string
}

/** 员工下拉候选 (personSource 档案域的消费侧投影, 只留选择要用的键) */
interface AttendanceEmployeeOption {
  id: string
  name: string
  departmentId: string
  departmentName: string
  workStatus: number
}

/** 挂组回执的未挂名单行 (skipBound=true: 已挂他组未动的员工) */
interface AttendanceMemberSkipRow {
  employeeId: string
  employeeName: string
  boundGroupName: string
}

/** 在职值域 (work_status 1试用/2正式/3待离职; 选人口径与后端 ATT-1079 闸同源, -1/4 不出) */
const ON_DUTY_MIN = 1
const ON_DUTY_MAX = 3
export function onDuty(status: number): boolean {
  return status >= ON_DUTY_MIN && status <= ON_DUTY_MAX
}

/** 全假种聚合行 (AttendanceLeaveBreakdownView; days 半天 0.5/整天 1 口径, 与 leaveDays 同源) */
export interface AttendanceLeaveBreakdown { type: number; typeText: string; minutes: number; days: number }

/** 月汇总行 (AttendanceMonthlyView; 九档 = 应出勤/实出勤/迟到次+分/早退次+分/缺卡/旷工/请假天; V117 半天出小数 + 月度确认态) */
export interface AttendanceMonthlyRow {
  id: string
  employeeId: string
  employeeName: string
  statYear: number
  statMonth: number
  shouldDays: number
  attendDays: number
  lateCount: number
  lateMinutes: number
  earlyCount: number
  earlyMinutes: number
  missCardCount: number
  absentDays: number
  /** 请假天数 BigDecimal, 半天起出小数 (0.5); Long/BigDecimal 经 Jackson 序列化成字符串, 本层 Number 收敛 */
  leaveDays: number
  overtimeCount: number
  /** 月度确认态 0 未确认 / 1 已确认 (文案单源 = confirmStatusText) */
  confirmStatus: number
  confirmStatusText: string
  /** V199 契约列 (工资考勤全链刀②): 事假/病假 min 与折天、总请假 min (不含年假)、入账加班 min、封账折钱 min、公差 min */
  personalLeaveMinutes: number
  personalLeaveDays: number
  sickLeaveMinutes: number
  sickLeaveDays: number
  leaveMinutes: number
  overtimeMinutes: number
  overtimePayMinutes: number
  tripMinutes: number
  /** 考勤组×月整组封账态 (V292: 行级 archive_status 列停用, 封账态单源 = hros_att_group_month) */
  sealed: boolean
  sealedAt: string | null
  /** 全假种聚合 (刀 A 下发, 刀 B 消费; 含年假、未出现假种不出键; 空数组 = 该月未重算) */
  leaveBreakdown: AttendanceLeaveBreakdown[]
  /** 当前封账态下可用动作键 (刀 B 后端下发, 与后端行按钮同源; 前端据此裁按钮不再自己推态) */
  nextActions: string[]
  /** 月行异常判据 (后端单源: 迟到/早退/缺卡/旷工任一 >0, 请假不计异常; 旧响应缺键按 false) */
  hasException: boolean
}

/** 月度确认态码 (AttendanceConfirmStatusEnum; 文案吃后端单源, 这里只判徽标色) */
export const CONFIRM_STATES = { unconfirmed: 0, confirmed: 1 } as const

/** 假期余额行 (AttendanceLeaveBalanceView; grantedDays 落表可小数 0.5 半天粒度, used/remaining 读端点按流水派生, 负=超休) */
export interface AttendanceBalanceRow {
  id: string
  employeeId: string
  employeeName: string
  leaveType: number
  leaveTypeText: string
  statYear: number
  grantedDays: number
  usedDays: number
  remainingDays: number
  remark: string
}

/** 单人月明细 (GET /attendance/monthly rows = {monthly, days[], missingDays}) */
export interface AttendanceMonthlyDetail {
  monthly: AttendanceMonthlyRow
  days: AttendanceDailyRow[]
  /** 缺日结天数 (刀 A 读时派生: 日历应出勤 − 日结行数; 0 = 不占位) */
  missingDays: number
}

export interface AttendanceMonthlyQuery {
  year: string; month: string; groupId: string; departmentId: string; hasException: string
  page: number; size: number; colFilters?: ColumnFilterMap; sort?: TableSortState
}
export interface AttendanceBalanceQuery {
  year: string; departmentId?: string; employeeIds?: string[]
  colFilters?: ColumnFilterMap; sort?: TableSortState
}
export interface AttendanceBalanceForm {
  id: string; employeeId: string; leaveType: number | null; year: string; grantedDays: number; remark: string
}
interface AttendanceGroupQuery {
  keyword?: string; enabled?: string; page: number; size: number
  colFilters?: ColumnFilterMap; sort?: TableSortState
}
export interface AttendanceRangeQuery {
  employeeId?: string; status?: string; from: string; to: string; page: number; size: number
  colFilters?: ColumnFilterMap; sort?: TableSortState
}

/** 考勤组新增/编辑表单 (照 AttendanceGroupSaveRequest V144 新形: 时刻真源在班次, 组挂 shiftId) */
export interface AttendanceGroupForm extends AttendancePatchCardInput {
  id: string
  name: string
  shiftId: string
  attendanceType: number
  workdays: number[]
  workdays2: number[]
  biweekly: boolean
  enabled: boolean
  /** 编辑回传现范围 (详情 scope 列表) 供后端差集物化成员, 不带会把细粒度挂上的人洗掉 */
  departmentIds: string[]
  employeeIds: string[]
  /** 同步摘人待确认标志 (D7; true = 已知差集里有人工资单未封账仍继续) */
  confirmDetach?: boolean
  /** 适用打卡点 id 集 (V298; 空 = 跟随全局; 编辑须回传保留, 全量覆盖语义) */
  cardPointIds: string[]
  selfShiftIds: string[] // V486 可自选班次 id 集 (空=全部工作班, 全量覆盖)
}

/** 分页列表容器 */
export interface AttendancePage<T> {
  rows: T[]
  total: number
  page: number
  size: number
}

// ──── 响应式状态 (真轨初始空, 等换水; 红线 A4: 状态只生在 data 层) ────

export const ATT_GROUPS = reactive<AttendancePage<AttendanceGroupRow>>({ rows: [], total: 0, page: 1, size: 20 })
export const ATT_PUNCHES = reactive<AttendancePage<AttendancePunchRow>>({ rows: [], total: 0, page: 1, size: 20 })
export const ATT_DAILIES = reactive<AttendancePage<AttendanceDailyRow>>({ rows: [], total: 0, page: 1, size: 20 })
/** 员工下拉全集 (成员挂组、打卡补录、区间查询三处共用; 借人事 employees 端点) */
export const ATT_EMPLOYEES = reactive<AttendanceEmployeeOption[]>([])
/** 月报表分页 (员工×年月九档; 年/月/部门/仅异常筛选走 GET /monthlies) */
export const ATT_MONTHLIES = reactive<AttendancePage<AttendanceMonthlyRow>>({ rows: [], total: 0, page: 1, size: 20 })
/** 假期余额全量行 (员工×假种×年度; 负剩余 = 超休红色示警; 分页不做〔照后端自研定案〕) */
export const ATT_BALANCES = reactive<AttendanceBalanceRow[]>([])

// 写成功后按「最近一次查询」重拉 —— 模块级记一笔, 视图不必把 query 穿透每个写函数
let lastGroupQuery: AttendanceGroupQuery = { keyword: '', enabled: '', page: 1, size: 20 }
let lastPunchQuery: AttendanceRangeQuery = { employeeId: '', status: '', from: '', to: '', page: 1, size: 20 }
let lastDailyQuery: AttendanceRangeQuery = lastPunchQuery
let lastMonthlyQuery: AttendanceMonthlyQuery = { year: '', month: '', groupId: '', departmentId: '', hasException: '', page: 1, size: 20 }
let lastBalanceQuery: AttendanceBalanceQuery = { year: '', departmentId: '', employeeIds: [] }

// ──── 行归一化 (照 org/personnel 先例: 后端行按 unknown 收, 逐键落形状, 缺键出空串/null) ────

function text(v: unknown): string {
  return v === null || v === undefined ? '' : String(v)
}
function intOr(v: unknown, fallback: number): number {
  if (v === null || v === undefined || v === '') return fallback
  const n = Number(v)
  return Number.isFinite(n) ? n : fallback
}
function boolOr(v: unknown, fallback: boolean): boolean {
  if (typeof v === 'boolean') return v
  if (v === 'true') return true
  if (v === 'false') return false
  return fallback
}
function dayList(v: unknown): number[] {
  return Array.isArray(v) ? v.map((x) => intOr(x, 0)).filter((n) => n >= 1 && n <= 7) : []
}
function listOf<T>(v: unknown): T[] | null {
  return Array.isArray(v) ? v as T[] : null
}

function toGroupRow(r: Record<string, unknown>): AttendanceGroupRow {
  return {
    id: text(r.id),
    name: text(r.name),
    attendanceType: intOr(r.attendanceType, 1),
    attendanceTypeText: text(r.attendanceTypeText),
    shiftId: text(r.shiftId),
    shiftName: text(r.shiftName),
    shiftSpan: text(r.shiftSpan),
    workdays: dayList(r.workdays),
    workdays2: Array.isArray(r.workdays2) ? dayList(r.workdays2) : null,
    biweekly: boolOr(r.biweekly, false),
    enabled: boolOr(r.enabled, true),
    memberCount: intOr(r.memberCount, 0),
    ...patchCardConfigOf(r),
    scopeDepartmentIds: (listOf<string>(r.scopeDepartmentIds) ?? []).map((s) => text(s)).filter(Boolean),
    scopeEmployeeIds: (listOf<string>(r.scopeEmployeeIds) ?? []).map((s) => text(s)).filter(Boolean),
    cardPointIds: (listOf<string>(r.cardPointIds) ?? []).map((s) => text(s)).filter(Boolean),
    selfShiftIds: (listOf<string>(r.selfShiftIds) ?? []).map((s) => text(s)).filter(Boolean),
    createdAt: text(r.createdAt),
  }
}

function toMemberRow(r: Record<string, unknown>): AttendanceMemberRow {
  return { employeeId: text(r.employeeId), employeeName: text(r.employeeName) }
}

function toPunchRow(r: Record<string, unknown>): AttendancePunchRow {
  return {
    id: text(r.id),
    employeeId: text(r.employeeId),
    employeeName: text(r.employeeName),
    workDate: text(r.workDate),
    punchType: intOr(r.punchType, PUNCH_TYPES.on),
    punchTypeText: text(r.punchTypeText),
    punchedAt: text(r.punchedAt),
  }
}

function toDailyRow(r: Record<string, unknown>): AttendanceDailyRow {
  return {
    id: text(r.id),
    employeeId: text(r.employeeId),
    employeeName: text(r.employeeName),
    workDate: text(r.workDate),
    groupId: text(r.groupId),
    groupName: text(r.groupName),
    status: intOr(r.status, DAILY_STATES.normal),
    statusText: text(r.statusText),
    lateMinutes: intOr(r.lateMinutes, 0),
    earlyMinutes: intOr(r.earlyMinutes, 0),
    firstPunchAt: text(r.firstPunchAt),
    lastPunchAt: text(r.lastPunchAt),
    shiftMinutes: intOr(r.shiftMinutes, 0),
    leaveMinutes: intOr(r.leaveMinutes, 0),
    leaveType: r.leaveType === null || r.leaveType === undefined ? null : intOr(r.leaveType, 0),
    overtimeMinutes: intOr(r.overtimeMinutes, 0),
    tripMinutes: intOr(r.tripMinutes, 0),
    gridMark: text(r.gridMark),
  }
}

function toMonthlyRow(r: Record<string, unknown>): AttendanceMonthlyRow {
  return {
    id: text(r.id),
    employeeId: text(r.employeeId),
    employeeName: text(r.employeeName),
    statYear: intOr(r.statYear, 0),
    statMonth: intOr(r.statMonth, 0),
    shouldDays: intOr(r.shouldDays, 0),
    attendDays: intOr(r.attendDays, 0),
    lateCount: intOr(r.lateCount, 0),
    lateMinutes: intOr(r.lateMinutes, 0),
    earlyCount: intOr(r.earlyCount, 0),
    earlyMinutes: intOr(r.earlyMinutes, 0),
    missCardCount: intOr(r.missCardCount, 0),
    absentDays: intOr(r.absentDays, 0),
    leaveDays: intOr(r.leaveDays, 0),
    overtimeCount: intOr(r.overtimeCount, 0),
    confirmStatus: intOr(r.confirmStatus, CONFIRM_STATES.unconfirmed),
    confirmStatusText: text(r.confirmStatusText),
    personalLeaveMinutes: intOr(r.personalLeaveMinutes, 0),
    personalLeaveDays: intOr(r.personalLeaveDays, 0),
    sickLeaveMinutes: intOr(r.sickLeaveMinutes, 0),
    sickLeaveDays: intOr(r.sickLeaveDays, 0),
    leaveMinutes: intOr(r.leaveMinutes, 0),
    overtimeMinutes: intOr(r.overtimeMinutes, 0),
    overtimePayMinutes: intOr(r.overtimePayMinutes, 0),
    tripMinutes: intOr(r.tripMinutes, 0),
    sealed: r.sealed === true, sealedAt: r.sealedAt === null || r.sealedAt === undefined || r.sealedAt === '' ? null : text(r.sealedAt),
    // 刀 B 下发字段: 非数组键折空表 (leaveBreakdown 空表 = 该月未重算, tip 容忍)
    leaveBreakdown: (listOf<Record<string, unknown>>(r.leaveBreakdown) ?? []).map((b) => ({
      type: intOr(b.type, 0), typeText: text(b.typeText),
      minutes: intOr(b.minutes, 0), days: intOr(b.days, 0),
    })),
    nextActions: (listOf<string>(r.nextActions) ?? []).filter(Boolean),
    hasException: boolOr(r.hasException, false),
  }
}

function toBalanceRow(r: Record<string, unknown>): AttendanceBalanceRow {
  return {
    id: text(r.id),
    employeeId: text(r.employeeId),
    employeeName: text(r.employeeName),
    leaveType: intOr(r.leaveType, LEAVE_CODES.annual),
    leaveTypeText: text(r.leaveTypeText),
    statYear: intOr(r.statYear, 0),
    grantedDays: intOr(r.grantedDays, 0),
    usedDays: intOr(r.usedDays, 0),
    remainingDays: intOr(r.remainingDays, 0),
    remark: text(r.remark),
  }
}

// ──── 读端点 (信封 code≠OK 一律折 Error(后端原句); 视图写反馈走 submitWithToast) ────

function fillAttPage<T>(
  target: AttendancePage<T>,
  shell: { rows?: Record<string, unknown> },
  mapper: (r: Record<string, unknown>) => T,
  q: { page: number; size: number },
): void {
  const pageShell = shell.rows ?? {}
  target.rows = (listOf<Record<string, unknown>>(pageShell.rows) ?? []).map(mapper)
  target.total = intOr(pageShell.total, 0)
  target.page = intOr(pageShell.page, q.page)
  target.size = intOr(pageShell.size, q.size)
}

/** 拉组分页并落 ATT_GROUPS (筛选/翻页调用; 记住 query 供写后重拉) */
export async function loadAttendanceGroups(q: AttendanceGroupQuery): Promise<void> {
  lastGroupQuery = { ...q }
  const params = new URLSearchParams({ page: String(q.page), size: String(q.size) })
  const kw = trimText(q.keyword)
  if (kw) params.set('keyword', kw)
  if (q.enabled) params.set('enabled', q.enabled)
  appendTableFilterParams(params, q.colFilters ?? {}, q.sort)
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>(`/attendance/groups?${params}`), '读取考勤组')
  fillAttPage(ATT_GROUPS, shell, toGroupRow, q)
}

/** 考勤组详情 = 组行 + 在册成员 (成员管理抽屉打开时拉; 查无 ATT-1001 原句折 Error) */
export async function fetchAttendanceGroupDetail(id: string): Promise<{ group: AttendanceGroupRow; members: AttendanceMemberRow[] }> {
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>(
    `/attendance/group?id=${encodeURIComponent(id)}`), '读取考勤组详情')
  const view = shell.rows ?? {}
  return {
    group: toGroupRow((view.group ?? {}) as Record<string, unknown>),
    members: (listOf<Record<string, unknown>>(view.members) ?? []).map(toMemberRow),
  }
}

const punchesSeq = reqSeq()
const dailiesSeq = reqSeq()

/** 打卡流水分页 (员工/日期区间筛选; 时刻倒序) */
export async function loadAttendancePunches(q: AttendanceRangeQuery): Promise<void> {
  lastPunchQuery = { ...q }
  const my = punchesSeq.next()
  const params = new URLSearchParams({ page: String(q.page), size: String(q.size) })
  if (q.employeeId) params.set('employeeId', q.employeeId)
  if (q.from) params.set('from', q.from)
  if (q.to) params.set('to', q.to)
  appendTableFilterParams(params, q.colFilters ?? {}, q.sort)
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>(`/attendance/punches?${params}`), '读取打卡流水')
  if (!punchesSeq.isLatest(my)) return
  fillAttPage(ATT_PUNCHES, shell, toPunchRow, q)
}

/** 日汇总分页 (员工/状态/日期区间筛选; 归属日倒序) */
export async function loadAttendanceDailies(q: AttendanceRangeQuery): Promise<void> {
  lastDailyQuery = { ...q }
  const my = dailiesSeq.next()
  const params = new URLSearchParams({ page: String(q.page), size: String(q.size) })
  if (q.employeeId) params.set('employeeId', q.employeeId)
  if (q.status) params.set('status', q.status)
  if (q.from) params.set('from', q.from)
  if (q.to) params.set('to', q.to)
  appendTableFilterParams(params, q.colFilters ?? {}, q.sort)
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>(`/attendance/dailies?${params}`), '读取日汇总')
  if (!dailiesSeq.isLatest(my)) return
  fillAttPage(ATT_DAILIES, shell, toDailyRow, q)
}

/** 员工下拉全集 (2026-11-07 人员入口统一刀改道 personSource: 档案域 = 全量在册,
 * 不再借 /personnel/employees 分页端点; 部门 id/名 V149 按部门圈选挂组的源不变) */
export async function loadAttendanceEmployees(): Promise<void> {
  await loadPersonCandidates()
  ATT_EMPLOYEES.splice(0, ATT_EMPLOYEES.length, ...PERSON_ARCHIVE.map((r) => ({
    id: r.employeeId,
    name: r.empName,
    departmentId: r.departmentId,
    departmentName: r.departmentName,
    workStatus: r.workStatus,
  })))
}

/** 月报表分页 (年/月/部门/仅异常筛选; 非法筛选同未筛选由后端折; 记住 query 供重算后重拉) */
const monthliesSeq = reqSeq()

export async function loadAttendanceMonthlies(q: AttendanceMonthlyQuery): Promise<void> {
  lastMonthlyQuery = { ...q }
  const my = monthliesSeq.next()
  const params = new URLSearchParams({ page: String(q.page), size: String(q.size) })
  const year = trimText(q.year)
  if (year) params.set('year', year)
  if (q.month) params.set('month', q.month)
  if (q.groupId) params.set('groupId', q.groupId)
  if (q.departmentId) params.set('departmentId', q.departmentId)
  if (q.hasException) params.set('hasException', q.hasException)
  appendTableFilterParams(params, q.colFilters ?? {}, q.sort)
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>(`/attendance/monthlies?${params}`), '读取月报表')
  if (!monthliesSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
  fillAttPage(ATT_MONTHLIES, shell, toMonthlyRow, q)
}

/** 写后按最近 query 重拉月报表 (attendanceMonthly 的同域写函数消费, 免穿 query) */
export async function reloadAttendanceMonthlies(): Promise<void> {
  await loadAttendanceMonthlies(lastMonthlyQuery)
}

/** 单人月明细 (月汇总行 + 当月日结行; 查无 ATT-1037 原句折 Error; 年/月读侧严闸 ATT-1035/1036) */
export async function fetchAttendanceMonthly(employeeId: string, year: string, month: string): Promise<AttendanceMonthlyDetail> {
  const params = new URLSearchParams({ employeeId, year, month })
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>(`/attendance/monthly?${params}`), '读取单人月明细')
  const view = shell.rows ?? {}
  return {
    monthly: toMonthlyRow((view.monthly ?? {}) as Record<string, unknown>),
    days: (listOf<Record<string, unknown>>(view.days) ?? []).map(toDailyRow),
    missingDays: intOr(view.missingDays, 0),
  }
}

/** 假期余额全量行 (年/部门/按人多选筛选; 已用/剩余后端派生; 记住 query 供 save/delete 后重拉) */
export async function loadAttendanceBalances(q: AttendanceBalanceQuery = lastBalanceQuery): Promise<void> {
  lastBalanceQuery = { ...q }
  const params = new URLSearchParams()
  const year = trimText(q.year)
  if (year) params.set('year', year)
  if (q.departmentId) params.set('departmentId', q.departmentId)
  const ids = (q.employeeIds ?? []).filter(Boolean)
  if (ids.length) params.set('employeeIds', ids.join(','))
  appendTableFilterParams(params, q.colFilters ?? {}, q.sort)
  const qs = params.toString()
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>(
    `/attendance/leave-balances${qs ? `?${qs}` : ''}`), '读取假期余额')
  const rows = (listOf<Record<string, unknown>>(shell.rows?.rows) ?? []).map(toBalanceRow)
  ATT_BALANCES.splice(0, ATT_BALANCES.length, ...rows)
}

// ──── 换水单飞 (helpers.makeBoot): 组分页 + 员工下拉一起灌; 流水/日汇总按页签查询时才拉 ────

const attendanceBoot = makeBoot(ATTENDANCE_API_ON, async () => {
  await Promise.all([loadAttendanceGroups(lastGroupQuery), loadAttendanceEmployees()])
}, 'attendance')
export const ensureAttendanceBoot = attendanceBoot.boot

/** 写成功后重拉组分页 (成员数随挂摘变) */
async function refreshGroupPage(): Promise<void> {
  await loadAttendanceGroups(lastGroupQuery)
}

// ──── 写动作 (红线 A9: 失败一律 throw Error(后端原句); 视图只经 submitWithToast 收口) ────

/** 新增/编辑考勤组 (id 空 = 新增): 前端只薄预检名称/班次/工作日; 组类型/唯一/值域以后端原句为准。
 *  编辑回传详情 scope 列表 → 后端按目标差集物化成员; 同步摘人命中 ATT-1106 抛类型化错误交视图确认。 */
export async function saveAttendanceGroup(form: AttendanceGroupForm): Promise<AttendanceGroupRow> {
  assertApiOn(ATTENDANCE_API_ON, '考勤管理', '保存考勤组')
  const name = form.name.trim()
  if (!name) throw new Error('考勤组名称为必填')
  if (!form.shiftId) throw new Error('班次为必填')
  if (!form.workdays.length) throw new Error('本周工作日至少选择一天')
  if (form.biweekly && !form.workdays2.length) throw new Error('双周模式下下周工作日至少选择一天')
  const body: Record<string, unknown> = {
    id: form.id || undefined,
    name,
    shiftId: form.shiftId,
    attendanceType: form.attendanceType,
    workdays: form.workdays,
    workdays2: form.biweekly ? form.workdays2 : undefined,
    biweekly: form.biweekly,
    enabled: form.enabled,
    ...patchCardSaveValues(form),
    departmentIds: form.departmentIds,
    employeeIds: form.employeeIds,
    confirmDetach: form.confirmDetach || undefined,
    cardPointIds: form.cardPointIds,
    selfShiftIds: form.selfShiftIds,
  }
  const env = await post<Envelope<Record<string, unknown>>>('/attendance/group/save', body)
  if (env.code === ATTENDANCE_DETACH_UNSETTLED_CODE) {
    throw new AttendanceDetachUnsettledError(env.message || '部分成员工资单未封账或未生成，确认要摘出吗')
  }
  const detail = unwrap(env, '保存考勤组')
  await refreshGroupPage()
  return toGroupRow((detail.group ?? {}) as Record<string, unknown>)
}

/** 存组适用打卡点 (V298 窄接口 group/card-points, 复用 group.edit 权限; 空集 = 跟随全局)。
 *  只改 card_point_ids 一列不触碰成员 —— 曾经 group/save 全量回传按 scope 快照差集物化,
 *  快照不含 member/bind 挂入的人, 换打卡点会误摘成员。打卡点抽屉专用收口。 */
export async function saveAttendanceGroupCardPoints(group: AttendanceGroupRow, cardPointIds: string[]): Promise<void> {
  assertApiOn(ATTENDANCE_API_ON, '考勤管理', '保存组适用打卡点')
  unwrapVoid(await post<Envelope<null>>('/attendance/group/card-points', { id: group.id, cardPointIds }), '保存组适用打卡点')
  await refreshGroupPage()
}

/** 删除考勤组 (仍有在册成员被拒 ATT-1013 原句上屏; 逻辑删) */
export async function deleteAttendanceGroup(id: string): Promise<void> {
  assertApiOn(ATTENDANCE_API_ON, '考勤管理', '删除考勤组')
  unwrapVoid(await post<Envelope<null>>('/attendance/group/delete', { id }), '删除考勤组')
  await refreshGroupPage()
}

/** 挂组 (默认他组冲突整批拒 ATT-1011; skipBound=true 部门批量跳过并回执未挂名单); 回摘后组详情并重拉列表 */
export async function bindAttendanceMembers(groupId: string, employeeIds: string[],
    skipBound = false): Promise<AttendanceMemberSkipRow[]> {
  assertApiOn(ATTENDANCE_API_ON, '考勤管理', '挂组')
  const ids = employeeIds.map((s) => s.trim()).filter(Boolean)
  if (!ids.length) throw new Error('请至少选择一名员工')
  const shell = unwrap(await post<Envelope<Record<string, unknown>>>('/attendance/member/bind',
    { groupId, employeeIds: ids, skipBound }), '挂组')
  await refreshGroupPage()
  return (listOf<Record<string, unknown>>(shell.skipped) ?? []).map((s) => ({
    employeeId: text(s.employeeId),
    employeeName: text(s.employeeName),
    boundGroupName: text(s.boundGroupName),
  }))
}

/** 摘组 (任一员工不在本组整次拒 ATT-1012); 命中摘人待确认闸 (ATT-1106) 抛类型化错误交视图二次确认 */
export async function unbindAttendanceMember(groupId: string, employeeId: string, confirmUnsettled = false): Promise<AttendanceMemberRow[]> {
  assertApiOn(ATTENDANCE_API_ON, '考勤管理', '摘组')
  if (!employeeId) throw new Error('缺少员工 id')
  const env = await post<Envelope<Record<string, unknown>>>('/attendance/member/unbind',
    { groupId, employeeIds: [employeeId], confirmUnsettled: confirmUnsettled || undefined })
  if (env.code === ATTENDANCE_DETACH_UNSETTLED_CODE) {
    throw new AttendanceDetachUnsettledError(env.message || '该员工工资单未封账或未生成，确认要摘出吗')
  }
  const detail = unwrap(env, '摘组')
  await refreshGroupPage()
  return (listOf<Record<string, unknown>>(detail.members) ?? []).map(toMemberRow)
}

/** 模拟补录打卡 (punchedAt 空串 = 服务端当前时刻, 传值须 yyyy-MM-dd HH:mm:ss 由后端 ATT-1022 闸; stageNo 班段 1~3, 单段班恒 1, 越界 ATT-1051 原句上屏)。
 *  同员工同刻重复卡显式拒 ATT-1020 原句上屏; 允许先打卡后挂组。写成功后按最近 query 重拉流水。
 *  punchType/stageNo 的 null = 下拉被 ❌ 清空 (未选), 本层薄预检拦下, 不落请求。 */
export async function recordAttendancePunch(input: { employeeId: string; punchType: number | null; punchedAt: string; stageNo: number | null }): Promise<void> {
  assertApiOn(ATTENDANCE_API_ON, '考勤管理', '补录打卡')
  if (!input.employeeId) throw new Error('请选择打卡员工')
  if (input.punchType === null) throw new Error('打卡类型为必填')
  if (input.stageNo === null || input.stageNo < 1 || input.stageNo > 3) throw new Error('班段须为 1~3 的整数')
  const body: Record<string, unknown> = {
    employeeId: input.employeeId,
    punchType: input.punchType,
    punchedAt: input.punchedAt || undefined,
    stageNo: input.stageNo,
  }
  unwrap(await post<Envelope<unknown>>('/attendance/punch/record', body), '补录打卡')
  await loadAttendancePunches(lastPunchQuery)
}

/** 单人区间日结重算 (员工须已挂组 ATT-1033; 日期/区间/92 天上限闸 ATT-1030~1032 拒因原句上屏)。写成功后按最近 query 重拉日汇总, 视图即时看到六档状态。 */
export async function recalcAttendanceDaily(input: { employeeId: string; startDate: string; endDate: string }): Promise<void> {
  assertApiOn(ATTENDANCE_API_ON, '考勤管理', '日结重算')
  if (!input.employeeId) throw new Error('请选择员工')
  if (!input.startDate) throw new Error('开始日期为必填')
  if (!input.endDate) throw new Error('结束日期为必填')
  unwrap(await post<Envelope<unknown>>('/attendance/daily/recalc', input), '日结重算')
  await loadAttendanceDailies(lastDailyQuery)
}

/** 单人月重算 (员工须在册 ATT-1010; 年 ATT-1035 / 月 ATT-1036 写侧严闸)。该员工当月无日结行 = 清旧月行 (rows 回显不含),
 *  对齐日结清行口径。写成功后按最近 query 重拉月报表。 */
export async function recalcAttendanceMonthly(input: { employeeId: string; year: string; month: string; overrideAdjust?: boolean }): Promise<void> {
  assertApiOn(ATTENDANCE_API_ON, '考勤管理', '月汇总重算')
  if (!input.employeeId) throw new Error('请选择员工')
  if (!trimText(input.year)) throw new Error('年份为必填')
  if (!input.month) throw new Error('月份为必填')
  // overrideAdjust (刀 B): 该月存在人事改判时后端默认拒 ATT-1102, 用户确认覆盖后带 true
  unwrap(await post<Envelope<unknown>>('/attendance/monthly/recalc', input), '月汇总重算')
  await loadAttendanceMonthlies(lastMonthlyQuery)
}

/** 考勤组候选行 (数据源单源刀窄投影; memberCount 供「N 人」词面, enabled 前端自裁) */
interface AttendanceGroupOptionRow {
  id: string
  name: string
  attendanceType: number
  enabled: boolean
  memberCount: number
}
/** 考勤组候选台账 (GET /api/attendance/groups/options = 全站考勤组下拉唯一数据源) */
export const ATT_GROUP_OPTIONS = reactive<AttendanceGroupOptionRow[]>([])

/** 考勤组候选换水 (数据源单源刀): 消费页签/弹窗打开即重拉 (D4②), 无分页无截断 */
export async function loadAttendanceGroupOptions(): Promise<void> {
  const shell = unwrap(await get<Envelope<{ rows?: unknown }>>('/attendance/groups/options'), '读取考勤组候选')
  const rows = (Array.isArray(shell.rows) ? shell.rows : []) as Record<string, unknown>[]
  ATT_GROUP_OPTIONS.splice(0, ATT_GROUP_OPTIONS.length, ...rows.map((r) => ({
    id: text(r.id),
    name: text(r.name),
    attendanceType: intOr(r.attendanceType, 1),
    enabled: r.enabled === true,
    memberCount: intOr(r.memberCount, 0),
  })))
}

/**
 * 新增/编辑假期余额授予额度 (id 空 = 新增; 员工在册 ATT-1010 / 假种值域 / 年 ATT-1035 /
 * 授予 0~366 可小数 0.5 半天粒度 ATT-1039; 员工×假种×年度未删行内唯一 ATT-1042 原句上屏)。
 * 已用/剩余不落表 —— 只维护授予额度, 写成功后按最近 query 重拉余额 (派生列随假单浮动)。
 */
export async function saveAttendanceBalance(form: AttendanceBalanceForm): Promise<void> {
  assertApiOn(ATTENDANCE_API_ON, '考勤管理', '保存假期余额')
  if (!form.employeeId) throw new Error('请选择员工')
  if (form.leaveType === null) throw new Error('请选择假种')
  if (!trimText(form.year)) throw new Error('年份为必填')
  if (!Number.isFinite(form.grantedDays) || form.grantedDays < 0 || form.grantedDays > 366) {
    throw new Error('授予天数须为 0~366（支持 0.5 半天粒度）')
  }
  const body: Record<string, unknown> = {
    id: form.id || undefined,
    employeeId: form.employeeId,
    leaveType: form.leaveType,
    year: trimText(form.year),
    grantedDays: form.grantedDays,
    remark: form.remark || undefined,
  }
  unwrap(await post<Envelope<unknown>>('/attendance/leave-balance/save', body), '保存假期余额')
  await loadAttendanceBalances(lastBalanceQuery)
}

/** 删除假期额度行 (查无 ATT-1041; 逻辑删, 不影响派生已用; 写成功后重拉余额) */
export async function deleteAttendanceBalance(id: string): Promise<void> {
  assertApiOn(ATTENDANCE_API_ON, '考勤管理', '删除假期余额')
  if (!id) throw new Error('缺少余额行 id')
  unwrapVoid(await post<Envelope<null>>('/attendance/leave-balance/delete', { id }), '删除假期余额')
  await loadAttendanceBalances(lastBalanceQuery)
}

// ──── 展示派生辅助 (标签/色档单源留 data 层, 视图不重复造; 红线 A3) ────

/** 日汇总状态码 → 徽标色档 (内嵌 badge 可用 *-soft/teal; 红线 E4 只禁浮层); 文案一律吃后端 statusText */
export function dailyStatusBadge(code: number): string {
  if (code === DAILY_STATES.normal) return 'up'
  if (code === DAILY_STATES.late) return 'warn'
  if (code === DAILY_STATES.early) return 'info'
  if (code === DAILY_STATES.missCard) return 'teal'
  if (code === DAILY_STATES.absent) return 'down'
  if (code === DAILY_STATES.leave) return 'mute'
  return 'mute'
}

/** 日汇总状态码 → 矩阵格色底 (刀 E; 与 dailyStatusBadge 同源色档, *-soft 内嵌格底可用; 请假日无底) */
export function dailyStatusCellBg(code: number | null): string | undefined {
  if (code === DAILY_STATES.normal) return 'var(--color-up-soft)'
  if (code === DAILY_STATES.late) return 'var(--color-warn-soft)'
  if (code === DAILY_STATES.early) return 'var(--color-info-soft)'
  if (code === DAILY_STATES.missCard) return 'var(--color-accent-soft)'
  if (code === DAILY_STATES.absent) return 'var(--color-down-soft)'
  return undefined
}

/** 工作日码列表 → 「周一/周二…」摘要 (升序; 空 → '—'; 双周下周列表带前缀由调用方拼) */
export function workdaysText(codes: number[]): string {
  const sorted = [...codes].sort((a, b) => a - b)
  const label = sorted.map((c) => WORKDAY_OPTIONS.find((o) => o.code === c)?.label ?? '').filter(Boolean)
  return label.length ? label.join(' ') : '—'
}

/** 月报「次(分)」合并显示: 迟到/早退次数为 0 → '—', 否则「3次(45分)」(分档随次数派生, 不单独占列) */
export function countMinutesText(count: number, minutes: number): string {
  if (!count) return '—'
  return `${count}次(${minutes}分)`
}

/** 月报异常高亮: 只读后端下发字段 hasException (迟到/早退/缺卡/旷工任一 >0, 请假不算异常; 前端不重算) */
export function hasMonthlyException(row: AttendanceMonthlyRow): boolean {
  return row.hasException
}

/** 余额剩余色档: 负数 = 超休红色示警 (down); 非负正常 (ink 文本, 不套 badge) */
export function remainingBadge(days: number): string {
  return days < 0 ? 'down' : 'mute'
}

/** 月度确认态色档 (内嵌 badge; 已确认 = up 实义, 未确认 = mute); 文案一律吃后端 confirmStatusText */
export function confirmBadge(code: number): string {
  return code === CONFIRM_STATES.confirmed ? 'up' : 'mute'
}

/** 打卡类型色档: 上班卡 info、下班卡 mute (文案吃后端 punchTypeText; 列表控件统一刀自打卡流水表模板内联三元下沉) */
export function punchTypeBadge(code: number): string {
  return code === PUNCH_TYPES.on ? 'info' : 'mute'
}

// ──── 子模块转发 (刀D4 拆分: 同域子模块转发是常驻域入口形态, arch-guard EXEMPT 已带理由登记; 与生成链 facade 清欠对象〔跨域借道〕不同类, 转手导出专刀不在其射程) ────

export { PUNCH_TYPES, PUNCH_TYPE_OPTIONS, DAILY_STATES, DAILY_STATUS_OPTIONS, WORKDAY_OPTIONS, MONTH_OPTIONS } from './attendanceVocab'
