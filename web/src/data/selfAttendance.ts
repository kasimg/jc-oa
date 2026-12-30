import { get, post } from '@/api/http'
import { unwrap, type Envelope } from '@/data/helpers'

// 我的考勤数据层（2026-11-05 员工门户并入刀, 自仓根 portal/src/data/selfAttendance.ts 平移）—
// 复用自助端点 (V112, 身份闸在服务端: 会话 sys_user → 员工档案反查, 前端永远不传 id):
//   GET  /api/attendance/self              今日考勤总览 (rows 单对象)
//   GET  /api/attendance/dailies           月度我的日汇总 (复用管理端读口, employeeId 吃总览回的值 = 自己的)
//   GET  /api/attendance/schedules         我的排班 (V148 刀4, 复用管理端读口, employeeId 同上;
//                                          from 缺省本周一 / to 缺省 from+6)
//   GET  /api/attendance/card-points       打卡地点台账 (V144 刀1, readAcl=* 会话直读)
//   GET  /api/attendance/card-wifis        打卡 WiFi 台账 (V144 刀1, readAcl=* 会话直读)
// 与 data/attendance.ts 的管理端台账并存: 本文件是一次性读值 (非响应式台账), 只服务员工自助三页。

export interface SelfOverview {
  employeeId: string
  employeeName: string
  groupId: string
  groupName: string
  workStartTime: string
  workEndTime: string
  workdayToday: boolean
  /** 服务端权威「今天」(yyyy-MM-dd, OaTime 东八区) — 月界计算以它为准, 不吃浏览器时钟 */
  workDate: string
  /** 最早一次上班卡时刻, 空串 = 未打 */
  onPunchAt: string
  /** 最晚一次下班卡时刻, 空串 = 未打 */
  offPunchAt: string
}

export interface DailyRow {
  id: string
  workDate: string
  /** 六档: 1正常/2迟到/3早退/4缺卡/5旷工/6请假 (服务端 statusText 单源, 前端只配颜色) */
  status: number
  statusText: string
  lateMinutes: number
  earlyMinutes: number
  firstPunchAt: string
  lastPunchAt: string
}

interface DailyPage {
  total: number
  page: number
  size: number
  rows: DailyRow[]
}

// 我的月报汇总行 (AttendanceMonthlyView 消费投影; leaveDays 半天出小数 = BigDecimal, usedDays 同款)
export interface MonthlySummary {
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
  leaveDays: number
  overtimeCount: number
  /** 月度确认态: 0 未确认 / 1 已确认 (文案单源 = 后端 confirmStatusText) */
  confirmStatus: number
  confirmStatusText: string
  /** 考勤组×月整组封账态 (V292: 封账后自助确认入口关闭) */
  sealed: boolean
  sealedAt: string | null
}

// 我的假期余额行 (AttendanceLeaveBalanceView; used/remaining 后端派生半天出小数, 负=超休;
// remainingMinutes = 调休分钟账 V201, 仅调休行有值)
export interface LeaveBalanceRow {
  id: string
  leaveType: number
  leaveTypeText: string
  statYear: number
  grantedDays: number
  usedDays: number
  remainingDays: number
  remainingMinutes: number | null
  remark: string
}

/** 月度确认态码 (AttendanceConfirmStatusEnum; 文案吃后端单源, 这里只判色/判锁) */
export const CONFIRM_STATES = { unconfirmed: 0, confirmed: 1 } as const

/** Long 键全局序列化口径 (后端 Jackson 定): 展示/比较一律吃字符串 (data 层本地样板, 同 numOr 先例) */
function text(v: unknown): string {
  return v === null || v === undefined ? '' : String(v)
}

function num(v: unknown): number {
  const n = Number(v)
  return Number.isFinite(n) ? n : 0
}

interface Shell {
  total?: unknown
  page?: unknown
  size?: unknown
  rows?: unknown
}

function dailyRow(r: unknown): DailyRow {
  const x = (r ?? {}) as Record<string, unknown>
  return {
    id: text(x.id),
    workDate: text(x.workDate),
    status: num(x.status),
    statusText: text(x.statusText),
    lateMinutes: num(x.lateMinutes),
    earlyMinutes: num(x.earlyMinutes),
    firstPunchAt: text(x.firstPunchAt),
    lastPunchAt: text(x.lastPunchAt),
  }
}

/** 月汇总归一 (leaveDays BigDecimal 经服务端序列化成字符串, num 收敛含 0.5 小数) */
function monthlyOf(v: unknown): MonthlySummary {
  const x = (v ?? {}) as Record<string, unknown>
  return {
    employeeName: text(x.employeeName),
    statYear: num(x.statYear),
    statMonth: num(x.statMonth),
    shouldDays: num(x.shouldDays),
    attendDays: num(x.attendDays),
    lateCount: num(x.lateCount),
    lateMinutes: num(x.lateMinutes),
    earlyCount: num(x.earlyCount),
    earlyMinutes: num(x.earlyMinutes),
    missCardCount: num(x.missCardCount),
    absentDays: num(x.absentDays),
    leaveDays: num(x.leaveDays),
    overtimeCount: num(x.overtimeCount),
    confirmStatus: num(x.confirmStatus),
    confirmStatusText: text(x.confirmStatusText),
    sealed: x.sealed === true,
    sealedAt: x.sealedAt === null || x.sealedAt === undefined || x.sealedAt === '' ? null : text(x.sealedAt),
  }
}

function overviewOf(v: unknown): SelfOverview {
  const r = (v ?? {}) as Record<string, unknown>
  return {
    employeeId: text(r.employeeId),
    employeeName: text(r.employeeName),
    groupId: text(r.groupId),
    groupName: text(r.groupName),
    workStartTime: text(r.workStartTime),
    workEndTime: text(r.workEndTime),
    workdayToday: r.workdayToday === true,
    workDate: text(r.workDate),
    onPunchAt: text(r.onPunchAt),
    offPunchAt: text(r.offPunchAt),
  }
}

/** 自助总览 (GET /attendance/self?date=; date 空 = 今天, 指定日期算该日班次基准与该日首末卡) */
export async function fetchSelfOverview(date?: string): Promise<SelfOverview> {
  const qs = date ? `?date=${encodeURIComponent(date)}` : ''
  const env = await get<Envelope<{ rows?: unknown }>>(`/attendance/self${qs}`)
  return overviewOf(unwrap(env, '读取今日打卡状态').rows)
}

export async function fetchMyDailies(employeeId: string, from: string, to: string): Promise<DailyPage> {
  const env = await get<Envelope<{ rows?: Shell }>>(
    `/attendance/dailies?employeeId=${encodeURIComponent(employeeId)}&from=${from}&to=${to}`,
  )
  const shell = unwrap(env, '读取我的日汇总').rows ?? {}
  const rows = Array.isArray(shell.rows) ? shell.rows : []
  return {
    total: num(shell.total),
    page: num(shell.page),
    size: num(shell.size),
    rows: rows.map((r) => dailyRow(r)),
  }
}

/**
 * 我的月报 (GET /attendance/self/monthly): 身份由会话反查, 结构上不吃员工 id;
 * rows = {monthly, days[]} (复用管理端单人月明细视图); 无月行 ATT-1037 原句抛 (先请管理端重算)。
 */
export async function fetchSelfMonthly(year: string, month: string): Promise<{ monthly: MonthlySummary, days: DailyRow[] }> {
  const params = new URLSearchParams({ year, month })
  const env = await get<Envelope<{ rows?: { monthly?: unknown, days?: unknown } }>>(
    `/attendance/self/monthly?${params}`,
  )
  const rows = unwrap(env, '读取我的月报').rows ?? {}
  const days = Array.isArray(rows.days) ? rows.days : []
  return { monthly: monthlyOf(rows.monthly), days: days.map((d) => dailyRow(d)) }
}

/**
 * 确认我的某月考勤 (POST /attendance/self/monthly/confirm): 只吃年/月, 身份服务端反查;
 * V292 起未封账期确认不再锁重算 (重算命中即回未确认, 封账后才锁定)。回更新后的月汇总行。
 * 幂等口径: 已确认再确认无副作用 (后端不重复报错), 故 UI 确认后即收起按钮; 无月行 ATT-1037 等拒因由后端原句抛。
 */
export async function confirmSelfMonthly(year: string, month: string): Promise<MonthlySummary> {
  const env = await post<Envelope<unknown>>('/attendance/self/monthly/confirm', { year, month })
  return monthlyOf(unwrap(env, '确认本月考勤'))
}

/**
 * 我的假期余额 (GET /attendance/self/leave-balance): 身份服务端反查, 只回自己;
 * rows = {rows[]}; year 可选筛选 (空串 = 全部年度)。全行投影, 与发起表单余额提示用的
 * fetchSelfLeaveBalances (data/leave.ts) 同端点不同形, 并存。
 */
export async function fetchSelfLeaveBalance(year: string): Promise<LeaveBalanceRow[]> {
  const qs = year ? `?year=${encodeURIComponent(year)}` : ''
  const env = await get<Envelope<{ rows?: Shell }>>(`/attendance/self/leave-balance${qs}`)
  const rows = unwrap(env, '读取我的假期余额').rows ?? {}
  const list = Array.isArray(rows.rows) ? rows.rows : []
  return list.map((r) => {
    const x = (r ?? {}) as Record<string, unknown>
    return {
      id: text(x.id),
      leaveType: num(x.leaveType),
      leaveTypeText: text(x.leaveTypeText),
      statYear: num(x.statYear),
      grantedDays: num(x.grantedDays),
      usedDays: num(x.usedDays),
      remainingDays: num(x.remainingDays),
      remainingMinutes: x.remainingMinutes == null ? null : num(x.remainingMinutes),
      remark: text(x.remark),
    }
  })
}

/** 请假天数展示: 0 → '—', 含半天小数照实 (0.5); 整天不带无谓小数 */
export function leaveDaysText(days: number): string {
  if (!days) return '—'
  return `${days} 天`
}

/** 我的日汇总状态色档 (员工自助六档; 文案单源 = 服务端 statusText, 这里只发颜色; 列表控件统一刀2批2 自视图下沉) */
export function myDailyStatusTone(status: number): string {
  switch (status) {
    case 1: return 'up'
    case 2:
    case 3: return 'warn'
    case 4:
    case 5: return 'down'
    case 6: return 'info'
    default: return 'mute'
  }
}

/** 迟到/早退「次(分)」合并: 次数 0 → '—' (与管理端同口径) */
export function countMinutesText(count: number, minutes: number): string {
  if (!count) return '—'
  return `${count}次(${minutes}分)`
}

/** 服务端 workDate → 当月首/末日 (yyyy-MM-dd; 纯字符串拆装, 避免时区漂移) */
export function monthBoundsOf(workDate: string): { from: string, to: string } {
  const m = /^(\d{4})-(\d{2})-\d{2}$/.exec(workDate)
  if (!m) return { from: workDate, to: workDate }
  const y = Number(m[1])
  const mo = Number(m[2])
  const last = new Date(y, mo, 0).getDate()
  const mm = String(mo).padStart(2, '0')
  return { from: `${m[1]}-${mm}-01`, to: `${m[1]}-${mm}-${String(last).padStart(2, '0')}` }
}

// ──── 我的排班 (V148 刀4): 本周 7 天网格 ────

/** 我的排班行 (AttendanceScheduleView 消费投影, 只留周网格要用的键; 一人一日一行) */
export interface MySchedRow {
  id: string
  workDate: string
  shiftId: string
  shiftName: string
  /** 班次连写时段词面 (如 09:00~18:00, 空串 = 休息班) */
  shiftSpan: string
  sourceText: string
}

/** yyyy-MM-dd → 所在周周一起的 7 个日期 (我的排班周网格列头; 纯字符串拆装, 照 monthBoundsOf 同款) */
export function weekDatesOf(workDate: string): string[] {
  const m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(workDate)
  if (!m) return [workDate]
  const d = new Date(Number(m[1]), Number(m[2]) - 1, Number(m[3]))
  d.setDate(d.getDate() - ((d.getDay() + 6) % 7))
  const p = (n: number): string => String(n).padStart(2, '0')
  const fmt = (x: Date): string => `${x.getFullYear()}-${p(x.getMonth() + 1)}-${p(x.getDate())}`
  return Array.from({ length: 7 }, (_, i) => {
    const x = new Date(d)
    x.setDate(d.getDate() + i)
    return fmt(x)
  })
}

/** 我的排班请假覆盖行 (V149: 已批假单×区间, 周网格「请假显假种」; 只留展示键) */
export interface MySchedLeaveRow {
  leaveTypeText: string
  startDate: string
  endDate: string
}

/** 我的排班 (GET /attendance/schedules?from&to&employeeId; employeeId 吃总览回的服务端值 = 只查自己) */
export async function fetchMySchedules(employeeId: string, from: string, to: string): Promise<MySchedRow[]> {
  const env = await get<Envelope<{ rows?: Shell }>>(
    `/attendance/schedules?employeeId=${encodeURIComponent(employeeId)}&from=${from}&to=${to}`,
  )
  const shell = unwrap(env, '读取我的排班').rows ?? {}
  const rows = Array.isArray(shell.rows) ? shell.rows : []
  return rows.map((r) => {
    const x = (r ?? {}) as Record<string, unknown>
    return {
      id: text(x.id),
      workDate: text(x.workDate),
      shiftId: text(x.shiftId),
      shiftName: text(x.shiftName),
      shiftSpan: text(x.shiftSpan),
      sourceText: text(x.sourceText),
    }
  })
}

/** 我的排班请假覆盖 (GET /attendance/schedule-leaves?from&to&employeeId, V149;
 *  employeeId 吃总览回的服务端值 = 只取自己, 同排班读口口径) */
export async function fetchMyScheduleLeaves(
  employeeId: string, from: string, to: string): Promise<MySchedLeaveRow[]> {
  const env = await get<Envelope<{ rows?: Shell }>>(
    `/attendance/schedule-leaves?employeeId=${encodeURIComponent(employeeId)}&from=${from}&to=${to}`,
  )
  const shell = unwrap(env, '读取请假覆盖').rows ?? {}
  const rows = Array.isArray(shell.rows) ? shell.rows : []
  return rows.map((r) => {
    const x = (r ?? {}) as Record<string, unknown>
    return {
      leaveTypeText: text(x.leaveTypeText),
      startDate: text(x.startDate),
      endDate: text(x.endDate),
    }
  })
}
