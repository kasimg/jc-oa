// 考勤排班与周期计划数据层 — 从 attendanceconfig.ts 拆出控文件长
// 读 GET /api/attendance/schedules?from&to&groupId&employeeId、
//   GET /api/attendance/schedule-plans?groupId、GET /api/attendance/schedule-leaves?from&to;
// 写 POST /api/attendance/schedule/set、schedule-plan/save|delete|run。
import { reactive } from 'vue'
import { get, post } from '@/api/http'
import { reqSeq } from '@/utils/reqSeq'
import { assertApiOn, unwrap, unwrapVoid } from '@/data/helpers'
import type { Envelope } from '@/data/helpers'
import { ATTENDANCE_API_ON } from '@/data/attendance'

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
function listOf<T>(v: unknown): T[] | null {
  return Array.isArray(v) ? v as T[] : null
}

/** 排班来源码 (排班行怎么来的: 1 手动 / 2 周期铺排 / 3 调换班; 文案单源 = 后端 sourceText) */
const SCHEDULE_SOURCES = { manual: 1, plan: 2, swap: 3 } as const

/** 排班行 (AttendanceScheduleView; 一人一日一行, 清班即删行) */
export interface AttendanceSchedRow {
  id: string
  employeeId: string
  employeeName: string
  workDate: string
  shiftId: string
  shiftName: string
  /** 班次连写时段词面 (随行带出, 格子悬浮提示用) */
  shiftSpan: string
  groupId: string
  source: number
  sourceText: string
}

/** 周期计划行 (AttendanceSchedulePlanView; shiftSeq 周一起 7 位, null = 休) */
export interface AttendancePlanRow {
  id: string
  groupId: string
  groupName: string
  name: string
  shiftSeq: (string | null)[]
  startDate: string
  enabled: boolean
}

/** 周期计划新增/编辑表单 (shiftSeq null = 休; save 折 JSON 字符串以 "0" 占休位) */
export interface AttendancePlanForm {
  id: string
  groupId: string
  name: string
  shiftSeq: (string | null)[]
  startDate: string
  enabled: boolean
}

export const ATT_SCHEDULES = reactive<AttendanceSchedRow[]>([])
/** 周期计划按组台账 (组筛选切换即整表换水) */
export const ATT_SCHEDULE_PLANS = reactive<AttendancePlanRow[]>([])

let lastScheduleQuery = { from: '', to: '', groupId: '', employeeId: '' }
let lastPlanGroupId = ''

function toSchedRow(r: Record<string, unknown>): AttendanceSchedRow {
  return {
    id: text(r.id),
    employeeId: text(r.employeeId),
    employeeName: text(r.employeeName),
    workDate: text(r.workDate),
    shiftId: text(r.shiftId),
    shiftName: text(r.shiftName),
    shiftSpan: text(r.shiftSpan),
    groupId: text(r.groupId),
    source: intOr(r.source, SCHEDULE_SOURCES.manual),
    sourceText: text(r.sourceText),
  }
}

function toPlanRow(r: Record<string, unknown>): AttendancePlanRow {
  return {
    id: text(r.id),
    groupId: text(r.groupId),
    groupName: text(r.groupName),
    name: text(r.name),
    shiftSeq: (listOf<unknown>(r.shiftSeq) ?? []).slice(0, 7).map((x) => {
      const s = text(x)
      return !s || s === '0' ? null : s
    }),
    startDate: text(r.startDate),
    enabled: boolOr(r.enabled, true),
  }
}

const schedulesSeq = reqSeq()

export async function loadAttendanceSchedules(q: { from?: string; to?: string; groupId?: string; employeeId?: string }): Promise<void> {
  lastScheduleQuery = { from: q.from ?? '', to: q.to ?? '', groupId: q.groupId ?? '', employeeId: q.employeeId ?? '' }
  const my = schedulesSeq.next()
  const params = new URLSearchParams()
  if (q.from) params.set('from', q.from)
  if (q.to) params.set('to', q.to)
  if (q.groupId) params.set('groupId', q.groupId)
  if (q.employeeId) params.set('employeeId', q.employeeId)
  const qs = params.toString()
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>(
    `/attendance/schedules${qs ? `?${qs}` : ''}`), '读取排班表')
  if (!schedulesSeq.isLatest(my)) return
  ATT_SCHEDULES.splice(0, ATT_SCHEDULES.length,
    ...(listOf<Record<string, unknown>>(shell.rows?.rows) ?? []).map(toSchedRow))
}

/** 周期计划按组读 (groupId 空串 = 全部组; 记住 groupId 供写后重拉) */
const schedulePlansSeq = reqSeq()

export async function loadAttendanceSchedulePlans(groupId: string): Promise<void> {
  lastPlanGroupId = groupId
  const my = schedulePlansSeq.next()
  const qs = groupId ? `?groupId=${encodeURIComponent(groupId)}` : ''
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>(
    `/attendance/schedule-plans${qs}`), '读取周期计划')
  if (!schedulePlansSeq.isLatest(my)) return
  ATT_SCHEDULE_PLANS.splice(0, ATT_SCHEDULE_PLANS.length,
    ...(listOf<Record<string, unknown>>(shell.rows?.rows) ?? []).map(toPlanRow))
}

/** 排班请假覆盖台账 (V149: 已批假单×区间, 网格「请假显假种」单源) */
export const ATT_SCHEDULE_LEAVES = reactive<AttendanceSchedLeaveRow[]>([])

export interface AttendanceSchedLeaveRow {
  employeeId: string
  leaveType: number
  leaveTypeText: string
  startDate: string
  endDate: string
}

function toSchedLeaveRow(r: Record<string, unknown>): AttendanceSchedLeaveRow {
  return {
    employeeId: text(r.employeeId),
    leaveType: intOr(r.leaveType, 0),
    leaveTypeText: text(r.leaveTypeText),
    startDate: text(r.startDate),
    endDate: text(r.endDate),
  }
}

/** 请假覆盖读 (from/to 必传; 全量行, 组过滤由视图按成员收敛) */
const scheduleLeavesSeq = reqSeq()

export async function loadAttendanceScheduleLeaves(q: { from: string; to: string }): Promise<void> {
  const my = scheduleLeavesSeq.next()
  const params = new URLSearchParams({ from: q.from, to: q.to })
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>(
    `/attendance/schedule-leaves?${params}`), '读取请假覆盖')
  if (!scheduleLeavesSeq.isLatest(my)) return
  ATT_SCHEDULE_LEAVES.splice(0, ATT_SCHEDULE_LEAVES.length,
    ...(listOf<Record<string, unknown>>(shell.rows?.rows) ?? []).map(toSchedLeaveRow))
}

/**
 * 设班/清班 (shiftId 空 = 清班; 区间建议至多 7 天由后端口径管)。组闸拒因 ATT-1077 原句上屏
 * (「考勤组 X 非排班班制，不支持排班」), 员工未挂组 ATT-1033 同样原句上屏。回处理格数。
 */
export async function setAttendanceSchedule(input: { employeeId: string; startDate: string; endDate?: string; shiftId?: string }): Promise<number> {
  assertApiOn(ATTENDANCE_API_ON, '考勤管理', '排班')
  if (!input.employeeId) throw new Error('缺少员工')
  if (!input.startDate) throw new Error('开始日期为必填')
  const body: Record<string, unknown> = {
    employeeId: input.employeeId,
    startDate: input.startDate,
    endDate: input.endDate || undefined,
    shiftId: input.shiftId || undefined,
  }
  const cells = intOr(unwrap(await post<Envelope<unknown>>('/attendance/schedule/set', body), '排班'), 0)
  await loadAttendanceSchedules(lastScheduleQuery)
  return cells
}

/**
 * 新增/编辑周期计划 (id 空 = 新增)。前端只做组/名称/起始日期/7 位序列的薄预检;
 * 序列 7 位且班次存在 (ATT-1076)/组为排班制 (ATT-1077) 以后端闸为准, 拒因原句上屏。回计划 id。
 */
export async function saveAttendancePlan(form: AttendancePlanForm): Promise<string> {
  assertApiOn(ATTENDANCE_API_ON, '考勤管理', '保存周期计划')
  if (!form.groupId) throw new Error('考勤组为必填')
  const name = form.name.trim()
  if (!name) throw new Error('计划名称为必填')
  if (!form.startDate) throw new Error('生效周起始日期为必填')
  if (form.shiftSeq.length !== 7) throw new Error('周序列须为 7 位（周一~周日）')
  const body: Record<string, unknown> = {
    id: form.id || undefined,
    groupId: form.groupId,
    name,
    shiftSeq: JSON.stringify(form.shiftSeq.map((s) => s || '0')),
    startDate: form.startDate,
    enabled: form.enabled,
  }
  const id = text(unwrap(await post<Envelope<unknown>>('/attendance/schedule-plan/save', body), '保存周期计划'))
  await loadAttendanceSchedulePlans(lastPlanGroupId)
  return id
}

/** 删除周期计划 (查无原句上屏; 已铺排出的排班不受影响) */
export async function deleteAttendancePlan(id: string): Promise<void> {
  assertApiOn(ATTENDANCE_API_ON, '考勤管理', '删除周期计划')
  if (!id) throw new Error('缺少计划 id')
  unwrapVoid(await post<Envelope<null>>('/attendance/schedule-plan/delete', { id, weeks: null }), '删除周期计划')
  await loadAttendanceSchedulePlans(lastPlanGroupId)
}

/** 铺排周期计划 (weeks 1~8, 缺省 2; data = 物化格数, 已设班的日子会被覆盖) */
export async function runAttendancePlan(id: string, weeks?: number): Promise<number> {
  assertApiOn(ATTENDANCE_API_ON, '考勤管理', '铺排周期计划')
  if (!id) throw new Error('缺少计划 id')
  const body: Record<string, unknown> = weeks ? { id, weeks } : { id }
  const cells = intOr(unwrap(await post<Envelope<unknown>>('/attendance/schedule-plan/run', body), '铺排周期计划'), 0)
  await loadAttendanceSchedulePlans(lastPlanGroupId)
  return cells
}

/** 班次色词 → 徽标色档 (班次库 color 是自由词, 只收设计令牌词, 不认识的回落素牌不猜色) */
const CHIP_TOKENS: readonly string[] = ['up', 'info', 'warn', 'down', 'mute', 'teal']
export function shiftChipBadge(color: string): string {
  const w = color.trim()
  return CHIP_TOKENS.includes(w) ? w : ''
}
