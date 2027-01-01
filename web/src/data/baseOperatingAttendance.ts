// 基地经营·考勤数据层 (V453 ticket 02):
// 全部端点走 /api/base-operating/attendance/*，所有调用强制携带 baseId（空 baseId 显式拒写/拒查），
// 严守真轨 fail-closed 与数据刷新三定律（写后自闭环重拉）。
import { reactive } from 'vue'
import { fetchBlob, get, post } from '@/api/http'
import {
  assertApiOn, BOOT_ERRORS, bootErrorText, trimText, unwrap, unwrapVoid,
  type Envelope,
} from '@/data/helpers'
import {
  appendTableFilterParams,
  type ColumnFilterMap,
  type TableSortState,
} from '@/biz/tableFilter'
import { BASE_OPERATING_BOOT_TAG } from '@/data/baseOperating'
import type {
  AttendanceDailyRow,
  AttendanceGroupForm,
  AttendanceGroupRow,
  AttendanceMemberRow,
  AttendanceMonthlyRow,
} from '@/data/attendance'
import type { AttendanceMatrixRow } from '@/data/attendanceMatrix'
import type { AttendancePlanForm, AttendancePlanRow, AttendanceSchedLeaveRow, AttendanceSchedRow } from '@/data/attendanceSchedule'
import {
  ATTENDANCE_DETACH_UNSETTLED_CODE,
  AttendanceDetachUnsettledError,
} from '@/data/attendanceDetach'
import {
  ADJUST_FIELD_OPTIONS,
  adjustValueError,
  ATTENDANCE_RECALC_CONFIRMED_CODE,
  AttendanceGroupRecalcConfirmedError,
} from '@/data/attendanceMonthly'
import { patchCardConfigOf, patchCardSaveValues } from '@/data/attendancePatchCard'
import { downloadBlob } from '@/utils/csv'
import { domainOn } from '@/utils/apiDomains'
import { reqSeq } from '@/utils/reqSeq'

const API_ON: boolean = domainOn('baseOperating')
const PREFIX = '/base-operating/attendance'

export interface BaseAttMonthlyRow extends AttendanceMonthlyRow {
  confirmedBy: string
  confirmedByName: string
  confirmedAt: string
}

export interface BaseAttMonthlyDetail {
  monthly: BaseAttMonthlyRow
  days: AttendanceDailyRow[]
  missingDays: number
}

export interface BaseAttAdjustLogRow {
  id: string
  adjustValue: number
  adjustValueText: string
  derivedStatus: number | null
  derivedStatusText: string
  reason: string
  source: number
  sourceText: string
  createdAt: string
}

export interface BaseAttShiftOption {
  id: string
  name: string
  shiftType: number
  span: string
  color: string
  cardStart: string
  cardEnd: string
  workHours: number
}

export interface BaseAttGroupDetail {
  group: AttendanceGroupRow
  members: AttendanceMemberRow[]
}

export interface BaseAttMemberSkipRow {
  employeeId: string
  employeeName: string
  boundGroupName: string
}

export interface BaseAttMonthlyQuery {
  year: string
  month: string
  groupId: string
  hasException: string
  page: number
  size: number
  colFilters?: ColumnFilterMap
  sort?: TableSortState
}

export const BASE_GROUPS = reactive<{ rows: AttendanceGroupRow[]; total: number }>({ rows: [], total: 0 })
export const BASE_SHIFTS = reactive<BaseAttShiftOption[]>([])
export const BASE_SCHEDULES = reactive<AttendanceSchedRow[]>([])
export const BASE_SCHEDULE_LEAVES = reactive<AttendanceSchedLeaveRow[]>([])
export const BASE_PLANS = reactive<AttendancePlanRow[]>([])
export const BASE_MATRIX = reactive<AttendanceMatrixRow[]>([])
export const BASE_MONTHLIES = reactive<{ rows: BaseAttMonthlyRow[]; total: number }>({ rows: [], total: 0 })

const groupsSeq = reqSeq()
const shiftsSeq = reqSeq()
const schedSeq = reqSeq()
const plansSeq = reqSeq()
const matrixSeq = reqSeq()
const monthlySeq = reqSeq()

const str = (v: unknown): string => (v == null ? '' : String(v))
const num = (v: unknown): number => {
  const n = Number(v)
  return Number.isFinite(n) ? n : 0
}
const arr = (v: unknown): unknown[] => (Array.isArray(v) ? v : [])

function requireBase(baseId: string): string {
  if (!trimText(baseId)) throw new Error('请先选择基地')
  return trimText(baseId)
}

function groupRowOf(raw: Record<string, unknown>): AttendanceGroupRow {
  const workdays = arr(raw.workdays).map(num)
  const workdays2 = Array.isArray(raw.workdays2) ? raw.workdays2.map(num) : null
  return {
    id: str(raw.id),
    name: str(raw.name),
    attendanceType: num(raw.attendanceType),
    attendanceTypeText: str(raw.attendanceTypeText),
    shiftId: str(raw.shiftId),
    shiftName: str(raw.shiftName),
    shiftSpan: str(raw.shiftSpan),
    workdays,
    workdays2,
    biweekly: Boolean(raw.biweekly),
    enabled: Boolean(raw.enabled),
    memberCount: num(raw.memberCount),
    scopeDepartmentIds: arr(raw.scopeDepartmentIds).map(str),
    scopeEmployeeIds: arr(raw.scopeEmployeeIds).map(str),
    cardPointIds: arr(raw.cardPointIds).map(str),
    selfShiftIds: arr(raw.selfShiftIds).map(str),
    createdAt: str(raw.createdAt),
    ...patchCardConfigOf(raw),
  }
}

function shiftOf(raw: Record<string, unknown>): BaseAttShiftOption {
  return {
    id: str(raw.id),
    name: str(raw.name),
    shiftType: num(raw.shiftType),
    span: str(raw.span),
    color: str(raw.color),
    cardStart: str(raw.cardStart),
    cardEnd: str(raw.cardEnd),
    workHours: num(raw.workHours),
  }
}

function monthlyRowOf(raw: Record<string, unknown>): BaseAttMonthlyRow {
  const breakdown = arr(raw.leaveBreakdown).map((item) => {
    const r = (item ?? {}) as Record<string, unknown>
    return { type: num(r.type), typeText: str(r.typeText), minutes: num(r.minutes), days: num(r.days) }
  })
  return {
    id: str(raw.id),
    employeeId: str(raw.employeeId),
    employeeName: str(raw.employeeName),
    statYear: num(raw.statYear),
    statMonth: num(raw.statMonth),
    shouldDays: num(raw.shouldDays),
    attendDays: num(raw.attendDays),
    lateCount: num(raw.lateCount),
    lateMinutes: num(raw.lateMinutes),
    earlyCount: num(raw.earlyCount),
    earlyMinutes: num(raw.earlyMinutes),
    missCardCount: num(raw.missCardCount),
    absentDays: num(raw.absentDays),
    leaveDays: num(raw.leaveDays),
    overtimeCount: num(raw.overtimeCount),
    confirmStatus: num(raw.confirmStatus),
    confirmStatusText: str(raw.confirmStatusText),
    personalLeaveMinutes: num(raw.personalLeaveMinutes),
    personalLeaveDays: num(raw.personalLeaveDays),
    sickLeaveMinutes: num(raw.sickLeaveMinutes),
    sickLeaveDays: num(raw.sickLeaveDays),
    leaveMinutes: num(raw.leaveMinutes),
    overtimeMinutes: num(raw.overtimeMinutes),
    overtimePayMinutes: num(raw.overtimePayMinutes),
    tripMinutes: num(raw.tripMinutes),
    sealed: Boolean(raw.sealed),
    sealedAt: raw.sealedAt ? str(raw.sealedAt) : null,
    leaveBreakdown: breakdown,
    nextActions: arr(raw.nextActions).map(str),
    hasException: Boolean(raw.hasException),
    confirmedBy: str(raw.confirmedBy),
    confirmedByName: str(raw.confirmedByName),
    confirmedAt: str(raw.confirmedAt),
  }
}

function dailyRowOf(raw: Record<string, unknown>): AttendanceDailyRow {
  return {
    id: str(raw.id),
    employeeId: str(raw.employeeId),
    employeeName: str(raw.employeeName),
    workDate: str(raw.workDate),
    groupId: str(raw.groupId),
    groupName: str(raw.groupName),
    status: num(raw.status),
    statusText: str(raw.statusText),
    lateMinutes: num(raw.lateMinutes),
    earlyMinutes: num(raw.earlyMinutes),
    firstPunchAt: str(raw.firstPunchAt),
    lastPunchAt: str(raw.lastPunchAt),
    shiftMinutes: num(raw.shiftMinutes),
    leaveMinutes: num(raw.leaveMinutes),
    leaveType: raw.leaveType == null ? null : num(raw.leaveType),
    overtimeMinutes: num(raw.overtimeMinutes),
    tripMinutes: num(raw.tripMinutes),
    gridMark: str(raw.gridMark),
  }
}

interface ReadPageShell {
  rows: { total?: number; rows?: Record<string, unknown>[] }
}

interface ReadDirectShell {
  rows: Record<string, unknown>
}

interface ReadArrayShell {
  rows: Record<string, unknown>[]
}

// ──── 1. 考勤组与成员 ────

export async function loadBaseAttGroups(
  baseId: string,
  q: { keyword?: string; enabled?: string; page?: number; size?: number; colFilters?: ColumnFilterMap; sort?: TableSortState } = {},
): Promise<void> {
  const b = requireBase(baseId)
  assertApiOn(API_ON, '基地考勤', '加载考勤组')
  const seq = groupsSeq.next()
  const qs = new URLSearchParams({
    baseId: b,
    page: String(q.page ?? 1),
    size: String(q.size ?? 20),
  })
  if (trimText(q.keyword)) qs.set('keyword', trimText(q.keyword))
  if (q.enabled === 'true' || q.enabled === 'false') qs.set('enabled', q.enabled)
  appendTableFilterParams(qs, q.colFilters ?? {}, q.sort)
  try {
    const env = await get<Envelope<ReadPageShell>>(`${PREFIX}/groups?${qs}`)
    if (!groupsSeq.isLatest(seq)) return
    const page = unwrap(env, '加载基地考勤组').rows
    BASE_GROUPS.rows.splice(0, BASE_GROUPS.rows.length, ...arr(page.rows).map((r) => groupRowOf(r as Record<string, unknown>)))
    BASE_GROUPS.total = num(page.total)
    delete BOOT_ERRORS[BASE_OPERATING_BOOT_TAG]
  } catch (err) {
    if (!groupsSeq.isLatest(seq)) return
    BASE_GROUPS.rows.splice(0, BASE_GROUPS.rows.length)
    BASE_GROUPS.total = 0
    BOOT_ERRORS[BASE_OPERATING_BOOT_TAG] = bootErrorText(err)
    throw err
  }
}

export async function fetchBaseAttGroupDetail(baseId: string, groupId: string): Promise<BaseAttGroupDetail> {
  const b = requireBase(baseId)
  assertApiOn(API_ON, '基地考勤', '加载考勤组详情')
  const env = await get<Envelope<ReadDirectShell>>(`${PREFIX}/group?baseId=${encodeURIComponent(b)}&id=${encodeURIComponent(groupId)}`)
  const data = unwrap(env, '加载考勤组详情').rows
  const group = groupRowOf((data.group ?? {}) as Record<string, unknown>)
  const members = arr(data.members).map((m) => {
    const r = (m ?? {}) as Record<string, unknown>
    return { employeeId: str(r.employeeId), employeeName: str(r.employeeName) }
  })
  return { group, members }
}

export async function saveBaseAttGroup(baseId: string, form: AttendanceGroupForm): Promise<void> {
  const b = requireBase(baseId)
  assertApiOn(API_ON, '基地考勤', '保存考勤组')
  if (!trimText(form.name)) throw new Error('考勤组名称为必填')
  if (!trimText(form.shiftId)) throw new Error('请选择班次')
  if (!form.workdays.length) throw new Error('本周工作日至少选择一天')
  const env = await post<Envelope<unknown>>(`${PREFIX}/group/save?baseId=${encodeURIComponent(b)}`, {
    id: form.id || undefined,
    name: trimText(form.name),
    shiftId: form.shiftId,
    attendanceType: form.attendanceType,
    workdays: form.workdays,
    workdays2: form.biweekly ? form.workdays2 : undefined,
    biweekly: form.biweekly,
    enabled: form.enabled,
    departmentIds: form.departmentIds,
    employeeIds: form.employeeIds,
    cardPointIds: form.cardPointIds,
    selfShiftIds: form.selfShiftIds,
    confirmDetach: form.confirmDetach || undefined,
    baseId: b,
    ...patchCardSaveValues(form),
  })
  if (env.code === ATTENDANCE_DETACH_UNSETTLED_CODE) {
    throw new AttendanceDetachUnsettledError(env.message || '该成员当月或上月工资单未封账，确认摘除吗')
  }
  unwrap(env, '保存考勤组')
  await loadBaseAttGroups(b)
}

export async function deleteBaseAttGroup(baseId: string, groupId: string): Promise<void> {
  const b = requireBase(baseId)
  assertApiOn(API_ON, '基地考勤', '删除考勤组')
  unwrapVoid(await post<Envelope<unknown>>(`${PREFIX}/group/delete?baseId=${encodeURIComponent(b)}`, { id: groupId }), '删除考勤组')
  await loadBaseAttGroups(b)
}

export async function bindBaseAttMembers(baseId: string, groupId: string, employeeIds: string[], skipBound = true): Promise<BaseAttMemberSkipRow[]> {
  const b = requireBase(baseId)
  assertApiOn(API_ON, '基地考勤', '挂入成员')
  if (!employeeIds.length) throw new Error('请至少选择一名员工')
  const data = unwrap(await post<Envelope<Record<string, unknown>>>(`${PREFIX}/member/bind?baseId=${encodeURIComponent(b)}`, {
    groupId, employeeIds, skipBound,
  }), '挂入成员')
  await loadBaseAttGroups(b)
  return arr(data.skipped).map((item) => {
    const r = (item ?? {}) as Record<string, unknown>
    return { employeeId: str(r.employeeId), employeeName: str(r.employeeName), boundGroupName: str(r.boundGroupName) }
  })
}

export async function unbindBaseAttMember(baseId: string, groupId: string, employeeId: string, confirmUnsettled = false): Promise<void> {
  const b = requireBase(baseId)
  assertApiOn(API_ON, '基地考勤', '摘除成员')
  const env = await post<Envelope<unknown>>(`${PREFIX}/member/unbind?baseId=${encodeURIComponent(b)}`, {
    groupId, employeeIds: [employeeId], confirmUnsettled: confirmUnsettled || undefined,
  })
  if (env.code === ATTENDANCE_DETACH_UNSETTLED_CODE) {
    throw new AttendanceDetachUnsettledError(env.message || '该成员当月或上月工资单未封账，确认摘除吗')
  }
  unwrap(env, '摘除成员')
  await loadBaseAttGroups(b)
}

// ──── 2. 班次与排班 ────

export async function loadBaseAttShifts(baseId: string): Promise<void> {
  const b = requireBase(baseId)
  assertApiOn(API_ON, '基地考勤', '加载班次')
  const seq = shiftsSeq.next()
  const env = await get<Envelope<ReadArrayShell>>(`${PREFIX}/shifts?baseId=${encodeURIComponent(b)}`)
  if (!shiftsSeq.isLatest(seq)) return
  const rows = arr(unwrap(env, '加载班次').rows).map((r) => shiftOf(r as Record<string, unknown>))
  BASE_SHIFTS.splice(0, BASE_SHIFTS.length, ...rows)
}

export async function loadBaseAttSchedules(baseId: string, q: { from: string; to: string; groupId: string }): Promise<void> {
  const b = requireBase(baseId)
  assertApiOn(API_ON, '基地考勤', '加载排班表')
  const seq = schedSeq.next()
  const qs = new URLSearchParams({ baseId: b, from: q.from, to: q.to })
  if (q.groupId) qs.set('groupId', q.groupId)
  const [schedEnv, leaveEnv] = await Promise.all([
    get<Envelope<ReadDirectShell>>(`${PREFIX}/schedules?${qs}`),
    get<Envelope<ReadDirectShell>>(`${PREFIX}/schedule-leaves?baseId=${encodeURIComponent(b)}&from=${encodeURIComponent(q.from)}&to=${encodeURIComponent(q.to)}`),
  ])
  if (!schedSeq.isLatest(seq)) return
  const schedRows = arr(unwrap(schedEnv, '加载排班表').rows.rows).map((item) => {
    const r = (item ?? {}) as Record<string, unknown>
    return {
      id: str(r.id),
      employeeId: str(r.employeeId),
      employeeName: str(r.employeeName),
      workDate: str(r.workDate),
      shiftId: str(r.shiftId),
      shiftName: str(r.shiftName),
      shiftSpan: str(r.shiftSpan),
      groupId: str(r.groupId),
      source: num(r.source),
      sourceText: str(r.sourceText),
    }
  })
  const leaveRows = arr(unwrap(leaveEnv, '加载请假覆盖').rows.rows).map((item) => {
    const r = (item ?? {}) as Record<string, unknown>
    return {
      employeeId: str(r.employeeId),
      leaveType: num(r.leaveType),
      leaveTypeText: str(r.leaveTypeText),
      startDate: str(r.startDate),
      endDate: str(r.endDate),
    }
  })
  BASE_SCHEDULES.splice(0, BASE_SCHEDULES.length, ...schedRows)
  BASE_SCHEDULE_LEAVES.splice(0, BASE_SCHEDULE_LEAVES.length, ...leaveRows)
}

export async function setBaseAttSchedule(
  baseId: string,
  employeeId: string,
  startDate: string,
  shiftId?: string,
  query?: { from: string; to: string; groupId: string },
): Promise<void> {
  const b = requireBase(baseId)
  assertApiOn(API_ON, '基地考勤', '排班')
  unwrap(await post<Envelope<unknown>>(`${PREFIX}/schedule/set?baseId=${encodeURIComponent(b)}`, {
    employeeId, startDate, shiftId: shiftId || undefined,
  }), '排班')
  if (query) await loadBaseAttSchedules(b, query)
}

export async function loadBaseAttPlans(baseId: string, groupId = ''): Promise<void> {
  const b = requireBase(baseId)
  assertApiOn(API_ON, '基地考勤', '加载周期计划')
  const seq = plansSeq.next()
  const qs = new URLSearchParams({ baseId: b })
  if (groupId) qs.set('groupId', groupId)
  const env = await get<Envelope<ReadDirectShell>>(`${PREFIX}/schedule-plans?${qs}`)
  if (!plansSeq.isLatest(seq)) return
  const rows = arr(unwrap(env, '加载周期计划').rows.rows).map((item) => {
    const r = (item ?? {}) as Record<string, unknown>
    return {
      id: str(r.id),
      groupId: str(r.groupId),
      groupName: str(r.groupName),
      name: str(r.name),
      shiftSeq: arr(r.shiftSeq).map((v) => (v == null ? null : str(v))),
      startDate: str(r.startDate),
      enabled: Boolean(r.enabled),
    }
  })
  BASE_PLANS.splice(0, BASE_PLANS.length, ...rows)
}

export async function saveBaseAttPlan(baseId: string, form: AttendancePlanForm): Promise<void> {
  const b = requireBase(baseId)
  assertApiOn(API_ON, '基地考勤', '保存周期计划')
  if (!form.groupId) throw new Error('请选择考勤组')
  if (!trimText(form.name)) throw new Error('计划名称为必填')
  if (!trimText(form.startDate)) throw new Error('生效周起始日期为必填')
  unwrap(await post<Envelope<unknown>>(`${PREFIX}/schedule-plan/save?baseId=${encodeURIComponent(b)}`, {
    id: form.id || undefined,
    groupId: form.groupId,
    name: trimText(form.name),
    shiftSeq: JSON.stringify(form.shiftSeq.map((s) => s || '0')),
    startDate: form.startDate,
    enabled: form.enabled,
  }), '保存周期计划')
  await loadBaseAttPlans(b, form.groupId)
}

export async function deleteBaseAttPlan(baseId: string, id: string, groupId = ''): Promise<void> {
  const b = requireBase(baseId)
  assertApiOn(API_ON, '基地考勤', '删除周期计划')
  unwrapVoid(await post<Envelope<unknown>>(`${PREFIX}/schedule-plan/delete?baseId=${encodeURIComponent(b)}`, { id }), '删除周期计划')
  await loadBaseAttPlans(b, groupId)
}

export async function runBaseAttPlan(
  baseId: string,
  id: string,
  weeks: number,
  query?: { from: string; to: string; groupId: string },
): Promise<number> {
  const b = requireBase(baseId)
  assertApiOn(API_ON, '基地考勤', '铺排周期计划')
  const cells = unwrap(await post<Envelope<number>>(`${PREFIX}/schedule-plan/run?baseId=${encodeURIComponent(b)}`, { id, weeks }), '铺排周期计划')
  if (query) await loadBaseAttSchedules(b, query)
  return cells
}

// ──── 3. 人×日矩阵与手动调班/改判留痕 ────

export async function loadBaseAttMatrix(baseId: string, q: { year: string; month: string; groupId?: string }): Promise<void> {
  const b = requireBase(baseId)
  assertApiOn(API_ON, '基地考勤', '加载考勤矩阵')
  const seq = matrixSeq.next()
  const qs = new URLSearchParams({ baseId: b })
  if (trimText(q.year)) qs.set('year', trimText(q.year))
  if (trimText(q.month)) qs.set('month', trimText(q.month))
  if (trimText(q.groupId)) qs.set('groupId', trimText(q.groupId))
  const env = await get<Envelope<ReadArrayShell>>(`${PREFIX}/matrix?${qs}`)
  if (!matrixSeq.isLatest(seq)) return
  const rows = arr(unwrap(env, '加载考勤矩阵').rows).map((item) => {
    const r = (item ?? {}) as Record<string, unknown>
    return {
      employeeId: str(r.employeeId),
      empName: str(r.empName),
      groupId: str(r.groupId),
      groupName: str(r.groupName),
      attendanceType: num(r.attendanceType),
      locked: Boolean(r.locked),
      days: arr(r.days).map((d) => {
        const c = (d ?? {}) as Record<string, unknown>
        return {
          date: str(c.date),
          status: c.status == null ? null : num(c.status),
          statusText: str(c.statusText),
          adjustValue: c.adjustValue == null ? null : num(c.adjustValue),
          adjustValueText: str(c.adjustValueText),
          shiftId: str(c.shiftId),
          shiftName: str(c.shiftName),
        }
      }),
    }
  })
  BASE_MATRIX.splice(0, BASE_MATRIX.length, ...rows)
}

export async function setBaseAttDayAdjust(baseId: string, employeeId: string, date: string, value: number, reason: string, query: { year: string; month: string; groupId?: string }): Promise<void> {
  const b = requireBase(baseId)
  assertApiOn(API_ON, '基地考勤', '考勤改判')
  unwrapVoid(await post<Envelope<unknown>>(`${PREFIX}/daily-adjust/set?baseId=${encodeURIComponent(b)}`, {
    employeeId, date, value, reason: trimText(reason),
  }), '考勤改判')
  await loadBaseAttMatrix(b, query)
}

export async function setBaseAttDayShift(baseId: string, employeeId: string, date: string, shiftId: string, query: { year: string; month: string; groupId?: string }): Promise<void> {
  const b = requireBase(baseId)
  assertApiOn(API_ON, '基地考勤', '单日调班')
  unwrapVoid(await post<Envelope<unknown>>(`${PREFIX}/day-shift/set?baseId=${encodeURIComponent(b)}`, {
    employeeId, date, shiftId: shiftId || undefined,
  }), '单日调班')
  await loadBaseAttMatrix(b, query)
}

export async function fetchBaseAttAdjustLogs(baseId: string, employeeId: string, date: string): Promise<BaseAttAdjustLogRow[]> {
  const b = requireBase(baseId)
  assertApiOn(API_ON, '基地考勤', '读取调整留痕')
  const qs = new URLSearchParams({ baseId: b, employeeId, date })
  const env = await get<Envelope<ReadArrayShell>>(`${PREFIX}/daily-adjust/logs?${qs}`)
  return arr(unwrap(env, '读取调整留痕').rows).map((item) => {
    const r = (item ?? {}) as Record<string, unknown>
    return {
      id: str(r.id),
      adjustValue: num(r.adjustValue),
      adjustValueText: str(r.adjustValueText),
      derivedStatus: r.derivedStatus == null ? null : num(r.derivedStatus),
      derivedStatusText: str(r.derivedStatusText),
      reason: str(r.reason),
      source: num(r.source),
      sourceText: str(r.sourceText),
      createdAt: str(r.createdAt),
    }
  })
}

// ──── 4. 月报、人事代确认、整组封账/解封与历史导出 ────

export async function loadBaseAttMonthlies(baseId: string, q: BaseAttMonthlyQuery): Promise<void> {
  const b = requireBase(baseId)
  assertApiOn(API_ON, '基地考勤', '加载月报')
  const seq = monthlySeq.next()
  const qs = new URLSearchParams({
    baseId: b,
    page: String(q.page),
    size: String(q.size),
  })
  if (trimText(q.year)) qs.set('year', trimText(q.year))
  if (q.month) qs.set('month', q.month)
  if (q.groupId) qs.set('groupId', q.groupId)
  if (q.hasException === 'true') qs.set('hasException', 'true')
  appendTableFilterParams(qs, q.colFilters ?? {}, q.sort)
  const env = await get<Envelope<ReadPageShell>>(`${PREFIX}/monthlies?${qs}`)
  if (!monthlySeq.isLatest(seq)) return
  const page = unwrap(env, '加载月报').rows
  BASE_MONTHLIES.rows.splice(0, BASE_MONTHLIES.rows.length, ...arr(page.rows).map((r) => monthlyRowOf(r as Record<string, unknown>)))
  BASE_MONTHLIES.total = num(page.total)
}

export async function fetchBaseAttMonthlyDetail(baseId: string, employeeId: string, year: string, month: string): Promise<BaseAttMonthlyDetail> {
  const b = requireBase(baseId)
  assertApiOn(API_ON, '基地考勤', '读取单人月明细')
  const qs = new URLSearchParams({ baseId: b, employeeId, year, month })
  const data = unwrap(await get<Envelope<ReadDirectShell>>(`${PREFIX}/monthly?${qs}`), '读取单人月明细').rows
  return {
    monthly: monthlyRowOf((data.monthly ?? {}) as Record<string, unknown>),
    days: arr(data.days).map((d) => dailyRowOf(d as Record<string, unknown>)),
    missingDays: num(data.missingDays),
  }
}

export async function recalcBaseAttMonthly(baseId: string, input: { employeeId: string; year: string; month: string; overrideAdjust?: boolean }, query: BaseAttMonthlyQuery): Promise<void> {
  const b = requireBase(baseId)
  assertApiOn(API_ON, '基地考勤', '单人月重算')
  unwrap(await post<Envelope<unknown>>(`${PREFIX}/monthly/recalc?baseId=${encodeURIComponent(b)}`, input), '单人月重算')
  await loadBaseAttMonthlies(b, query)
}

export async function recalcBaseAttMonthlyGroup(baseId: string, groupId: string, year: string, month: string, overrideAdjust: boolean, acknowledgeConfirmed: boolean, query: BaseAttMonthlyQuery): Promise<void> {
  const b = requireBase(baseId)
  assertApiOn(API_ON, '基地考勤', '组月汇总重算')
  const env = await post<Envelope<unknown>>(`${PREFIX}/monthly/recalc-group?baseId=${encodeURIComponent(b)}`, {
    groupId, year, month,
    overrideAdjust: overrideAdjust || undefined,
    acknowledgeConfirmed: acknowledgeConfirmed || undefined,
  })
  if (env.code === ATTENDANCE_RECALC_CONFIRMED_CODE) {
    throw new AttendanceGroupRecalcConfirmedError(env.message || '该组有已确认人员，重算将退回未确认')
  }
  unwrap(env, '组月汇总重算')
  await loadBaseAttMonthlies(b, query)
}

export async function confirmBaseAttMonthly(baseId: string, employeeId: string, year: string, month: string, query: BaseAttMonthlyQuery): Promise<void> {
  const b = requireBase(baseId)
  assertApiOn(API_ON, '基地考勤', '人事代确认')
  unwrap(await post<Envelope<unknown>>(`${PREFIX}/monthly/confirm?baseId=${encodeURIComponent(b)}`, {
    employeeId, year, month,
  }), '人事代确认')
  await loadBaseAttMonthlies(b, query)
}

export async function adjustBaseAttMonthly(baseId: string, input: { employeeId: string; year: string; month: string; field: string; value: number; remark: string }, query: BaseAttMonthlyQuery): Promise<void> {
  const b = requireBase(baseId)
  assertApiOn(API_ON, '基地考勤', '月报改判')
  if (!ADJUST_FIELD_OPTIONS.some((o) => o.code === input.field)) throw new Error('请选择要改判的列')
  const valueErr = adjustValueError(input.field, input.value)
  if (valueErr) throw new Error(valueErr)
  if (!input.remark.trim()) throw new Error('改判须填写理由')
  unwrap(await post<Envelope<unknown>>(`${PREFIX}/monthly/adjust?baseId=${encodeURIComponent(b)}`, {
    ...input, remark: input.remark.trim(),
  }), '月报改判')
  await loadBaseAttMonthlies(b, query)
}

export async function sealBaseAttGroupMonth(baseId: string, groupId: string, year: string, month: string, query: BaseAttMonthlyQuery): Promise<void> {
  const b = requireBase(baseId)
  assertApiOn(API_ON, '基地考勤', '整组封账')
  unwrap(await post<Envelope<unknown>>(`${PREFIX}/monthly/seal?baseId=${encodeURIComponent(b)}`, {
    groupId, year, month,
  }), '整组封账')
  await loadBaseAttMonthlies(b, query)
}

export async function unsealBaseAttGroupMonth(baseId: string, groupId: string, year: string, month: string, remark: string, query: BaseAttMonthlyQuery): Promise<void> {
  const b = requireBase(baseId)
  assertApiOn(API_ON, '基地考勤', '整组解封')
  if (!remark.trim()) throw new Error('解封须填写理由')
  unwrap(await post<Envelope<unknown>>(`${PREFIX}/monthly/unseal?baseId=${encodeURIComponent(b)}`, {
    groupId, year, month, remark: remark.trim(),
  }), '整组解封')
  await loadBaseAttMonthlies(b, query)
}

export async function exportBaseAttMonthlyXlsx(baseId: string, q: BaseAttMonthlyQuery): Promise<void> {
  const b = requireBase(baseId)
  assertApiOn(API_ON, '基地考勤', '导出月报')
  const year = trimText(q.year)
  if (!year || !q.month) throw new Error('导出须先选定年份与月份')
  const view = unwrap(await post<Envelope<{ url?: unknown }>>(`${PREFIX}/monthly/export?baseId=${encodeURIComponent(b)}`, {
    baseId: Number(b),
    year,
    month: q.month,
    groupId: q.groupId || undefined,
    hasException: q.hasException === 'true' ? true : undefined,
  }), '导出月报')
  const url = String(view.url ?? '')
  const path = new URLSearchParams(url.includes('?') ? url.slice(url.indexOf('?') + 1) : '').get('path') ?? ''
  if (!path) throw new Error('导出地址无效，请重试')
  const params = new URLSearchParams({ baseId: b, path })
  const name = `基地考勤月报_${year}-${String(q.month).padStart(2, '0')}.xlsx`
  downloadBlob(name, await fetchBlob(`${PREFIX}/monthly/export/download?${params}`, { method: 'POST' }))
}
