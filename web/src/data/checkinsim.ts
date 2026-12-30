// 打卡模拟数据层 (V218 临时功能, 择期整刀删除 —— 与后端 AttendanceSimulateController 同生命周期,
// 删除预案见 docs/归档/任务计划-打卡模拟-2026-11-05.md)。
// 契约照后端实装 (com.jc.oa.hros.attendance controller + dto 实拿报文核对):
//   写 POST /api/attendance/simulate/dry-run|punch|cleanup (HTTP 恒 200, code≠OK 折 Error 后端原句上屏,
//     拒因文案单源在后端 AttendanceErrorCode, 本层不复写);
//   读不新增键 (B9b): 组合考勤域既有读端点 /attendance/daily (日结行+当日流水, 无行 ATT-1034 折「暂无」)、
//     /attendance/schedules (班次锚)、/attendance/schedule-leaves (已批假覆盖)。
// 轨口径: 只认真轨 (ATTENDANCE_API_ON), mock 种子不做。
import { get, post } from '@/api/http'
import { unwrap } from '@/data/helpers'
import type { Envelope } from '@/data/helpers'
import { ATTENDANCE_API_ON, type AttendanceDailyRow } from '@/data/attendance'

/** 域开关沿考勤域 */
const CHECKIN_SIM_API_ON: boolean = ATTENDANCE_API_ON

/** 请假覆盖半日档 (后端 leavePortion: 1=整天覆盖 / 2=半天覆盖; 离岗返岗文案判定用) */
export const SIM_PORTIONS = { full: 1, half: 2 } as const

// ──── 文案常量 (写校验人话, mock/真轨同句 —— 本模块只认真轨, 校验拒因前置) ────

const MSG_API_OFF = '考勤管理未开启真实接口轨，无法模拟打卡'
const MSG_EMPLOYEE_REQUIRED = '请选择打卡员工'
const MSG_TIME_REQUIRED = '请选择打卡时刻'
const MSG_SIM_READ_FAIL = '模拟上下文读取失败'

// ──── 行类型 (后端视图的字段子集, 只带本页展示列) ────

/** 预演结果 (AttendanceSimulateDryRunView) */
export interface SimDryRunRow {
  shiftName: string
  shiftSpan: string
  graceMinutes: number | null
  cardWindow: string
  statusCode: number | null
  statusText: string
  lateMinutes: number | null
  earlyMinutes: number | null
  missCard: boolean | null
  leaveCovering: boolean
  leavePortion: number | null
  noGroup: boolean
  noShift: boolean
}

/** 模拟流水行 (AttendancePunchView 字段子集; source 列是模拟卡的识别标) */
interface SimPunchRow {
  id: string
  workDate: string
  punchType: number
  punchTypeText: string
  punchedAt: string
  stageNo: number
  source: number
  sourceText: string
}

/** 真打结果 (AttendanceSimulatePunchResultView; daily 未挂组/休息班折 null) */
export interface SimPunchResult {
  punch: SimPunchRow
  daily: AttendanceDailyRow | null
}

/** 清理结果 (AttendanceSimulateCleanupView) */
interface SimCleanupResult {
  punchCount: number
  employeeCount: number
}

/** 上下文卡片 (组合既有读端点: 日结行 + 当日流水 + 班次锚 + 已批假覆盖) */
export interface SimContext {
  daily: AttendanceDailyRow | null
  punches: SimPunchRow[]
  shiftName: string
  shiftSpan: string
  coveringLeaveText: string
}

// ──── 行归一化 (照 attendance.ts 同款小样板: 后端行按 unknown 收, 逐键落形状) ────

function text(v: unknown): string {
  return v === null || v === undefined ? '' : String(v)
}

function intOr(v: unknown, fallback: number): number {
  if (v === null || v === undefined || v === '') return fallback
  const n = Number(v)
  return Number.isFinite(n) ? n : fallback
}

function listOf<T>(v: unknown): T[] | null {
  return Array.isArray(v) ? (v as T[]) : null
}

function toPunchRow(r: Record<string, unknown>): SimPunchRow {
  return {
    id: text(r.id),
    workDate: text(r.workDate),
    punchType: intOr(r.punchType, 0),
    punchTypeText: text(r.punchTypeText),
    punchedAt: text(r.punchedAt),
    stageNo: intOr(r.stageNo, 1),
    source: intOr(r.source, 0),
    sourceText: text(r.sourceText),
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
    status: intOr(r.status, 0),
    statusText: text(r.statusText),
    lateMinutes: intOr(r.lateMinutes, 0),
    earlyMinutes: intOr(r.earlyMinutes, 0),
    firstPunchAt: text(r.firstPunchAt),
    lastPunchAt: text(r.lastPunchAt),
    shiftMinutes: intOr(r.shiftMinutes, 0),
    leaveMinutes: intOr(r.leaveMinutes, 0),
    leaveType: r.leaveType == null ? null : intOr(r.leaveType, 0),
    overtimeMinutes: intOr(r.overtimeMinutes, 0),
    tripMinutes: intOr(r.tripMinutes, 0),
    gridMark: text(r.gridMark),
  }
}

function toDryRunRow(r: Record<string, unknown>): SimDryRunRow {
  return {
    shiftName: text(r.shiftName),
    shiftSpan: text(r.shiftSpan),
    graceMinutes: r.graceMinutes == null ? null : intOr(r.graceMinutes, 0),
    cardWindow: text(r.cardWindow),
    statusCode: r.statusCode == null ? null : intOr(r.statusCode, 0),
    statusText: text(r.statusText),
    lateMinutes: r.lateMinutes == null ? null : intOr(r.lateMinutes, 0),
    earlyMinutes: r.earlyMinutes == null ? null : intOr(r.earlyMinutes, 0),
    missCard: r.missCard == null ? null : Boolean(r.missCard),
    leaveCovering: Boolean(r.leaveCovering),
    leavePortion: r.leavePortion == null ? null : intOr(r.leavePortion, 0),
    noGroup: Boolean(r.noGroup),
    noShift: Boolean(r.noShift),
  }
}

// ──── 写 (三个模拟端点, 只抛异常; 成功回执由视图 submitWithToast 出) ────

/** 模拟预演 (不落库): 返回「这个时刻打这张卡会判成什么」+ 班次上下文 */
export async function dryRunSimPunch(input: { employeeId: string; punchType: number; punchedAt: string }): Promise<SimDryRunRow> {
  if (!CHECKIN_SIM_API_ON) throw new Error(MSG_API_OFF)
  if (!input.employeeId) throw new Error(MSG_EMPLOYEE_REQUIRED)
  const env = await post<Envelope<Record<string, unknown>>>('/attendance/simulate/dry-run', input)
  return toDryRunRow(unwrap(env, '模拟预演'))
}

/** 模拟真打 (source=7 落流水 + 当日日结重算) */
export async function simulatePunch(input: { employeeId: string; punchType: number; punchedAt: string }): Promise<SimPunchResult> {
  if (!CHECKIN_SIM_API_ON) throw new Error(MSG_API_OFF)
  if (!input.employeeId) throw new Error(MSG_EMPLOYEE_REQUIRED)
  if (!input.punchedAt) throw new Error(MSG_TIME_REQUIRED)
  const env = await post<Envelope<{ punch?: Record<string, unknown>; daily?: Record<string, unknown> | null }>>(
    '/attendance/simulate/punch', input)
  const data = unwrap(env, '模拟打卡')
  if (!data.punch) throw new Error(MSG_SIM_READ_FAIL)
  return {
    punch: toPunchRow(data.punch),
    daily: data.daily ? toDailyRow(data.daily) : null,
  }
}

/** 清理模拟数据 (source=7 逻辑删 + 受影响员工区间重算; 全库清理须 confirmAll) */
export async function cleanupSimData(input: { employeeId?: string; from?: string; to?: string; confirmAll?: boolean }): Promise<SimCleanupResult> {
  if (!CHECKIN_SIM_API_ON) throw new Error(MSG_API_OFF)
  const body: Record<string, unknown> = {
    employeeId: input.employeeId || undefined,
    from: input.from || undefined,
    to: input.to || undefined,
    confirmAll: input.confirmAll || undefined,
  }
  const env = await post<Envelope<Record<string, unknown>>>('/attendance/simulate/cleanup', body)
  const data = unwrap(env, '清理模拟数据')
  return { punchCount: intOr(data.punchCount, 0), employeeCount: intOr(data.employeeCount, 0) }
}

// ──── 读 (组合既有读端点, 本模块内自闭环; 不另造聚合端点) ────

function shiftRowsOf(rows: unknown): Record<string, unknown>[] {
  return listOf<Record<string, unknown>>(rows) ?? []
}

/** 上下文读取: 当日日结+流水 (无日结行折 null 不炸) + 班次锚 + 已批假覆盖; 失败整体折 null 由视图兜空态 */
export async function loadCheckinSimContext(employeeId: string, date: string): Promise<SimContext | null> {
  if (!CHECKIN_SIM_API_ON) throw new Error(MSG_API_OFF)
  if (!employeeId) throw new Error(MSG_EMPLOYEE_REQUIRED)
  // 三路旁证各自判码 (unwrap 挂进各路 Promise 链): 业务失败与网络失败同走 rejected, 任一路读不到当缺, 不打断其余两路
  const [dailyRes, schedRes, leaveRes] = await Promise.allSettled([
    get<Envelope<{ rows?: { daily?: Record<string, unknown> | null; punches?: unknown[] } }>>(
      `/attendance/daily?employeeId=${encodeURIComponent(employeeId)}&date=${encodeURIComponent(date)}`)
      .then((env) => unwrap(env, '读取当日考勤')),
    get<Envelope<{ rows?: { rows?: unknown[] } }>>(
      `/attendance/schedules?from=${encodeURIComponent(date)}&to=${encodeURIComponent(date)}&employeeId=${encodeURIComponent(employeeId)}`)
      .then((env) => unwrap(env, '读取排班')),
    get<Envelope<{ rows?: { rows?: unknown[] } }>>(
      `/attendance/schedule-leaves?from=${encodeURIComponent(date)}&to=${encodeURIComponent(date)}&employeeId=${encodeURIComponent(employeeId)}`)
      .then((env) => unwrap(env, '读取批假')),
  ])
  const dailyData = dailyRes.status === 'fulfilled' ? dailyRes.value : null
  const daily = dailyData?.rows?.daily ? toDailyRow(dailyData.rows.daily) : null
  const punches = dailyData ? (listOf<Record<string, unknown>>(dailyData.rows?.punches) ?? []).map(toPunchRow) : []
  const schedRow = schedRes.status === 'fulfilled' ? shiftRowsOf(schedRes.value.rows?.rows)[0] : undefined
  const leaveRow = leaveRes.status === 'fulfilled' ? shiftRowsOf(leaveRes.value.rows?.rows)[0] : undefined
  const coveringLeaveText = leaveRow
    ? `${text(leaveRow.leaveTypeText)}（${text(leaveRow.startDate)} ~ ${text(leaveRow.endDate)}）已批假`
    : ''
  return {
    daily,
    punches,
    shiftName: schedRow ? text(schedRow.shiftName) : '',
    shiftSpan: schedRow ? text(schedRow.shiftSpan) : '',
    coveringLeaveText,
  }
}
