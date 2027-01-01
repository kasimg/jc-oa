// 基地门户「考勤看板」与「Web 打卡 / 统一录入」数据层（对接后端 /api/base-portal/*）
import { get, post } from '@/api/http'
import { unwrap } from '@/data/helpers'
import type { Envelope } from '@/data/helpers'
import { normalizeProjectStatus } from '../tasks/tasksModel'
import type {
  AttendanceBoardMonthData,
  AttendanceDayRecord,
  AttendanceDayStatus,
  AttendanceTaskSegment,
  EntryApprovalStatus,
  UnifiedEntryDraftLine,
  UnifiedEntrySource,
} from './attendanceBoardModel'
import { isoWeekdayOf, roundHours } from './attendanceBoardModel'

interface ReadShell {
  rows: Record<string, unknown>[]
}

const text = (v: unknown): string => (v == null ? '' : String(v))
const num = (v: unknown): number => {
  const n = Number(v)
  return Number.isFinite(n) ? n : 0
}

function normalizeStatus(raw: unknown): AttendanceDayStatus {
  const val = text(raw).trim()
  if (val === 'late' || val === 'miss' || val === 'leave' || val === 'absent' || val === 'rest') {
    return val
  }
  return 'normal'
}

function normalizeApproval(raw: unknown): EntryApprovalStatus {
  const val = text(raw).trim()
  if (val === 'pending' || val === 'approved' || val === 'rejected') return val
  return 'draft'
}

function segmentOf(raw: Record<string, unknown>): AttendanceTaskSegment {
  return {
    taskId: text(raw.taskId),
    taskTitle: text(raw.taskTitle) || '未命名任务',
    projectId: text(raw.projectId),
    projectName: text(raw.projectName),
    projectCode: text(raw.projectCode),
    projectStatus: normalizeProjectStatus(raw.projectStatus),
    unit: text(raw.unit) || '件',
    hours: roundHours(num(raw.hours)),
    yieldQty: raw.yieldQty == null || raw.yieldQty === '' ? null : num(raw.yieldQty),
    approvalStatus: normalizeApproval(raw.approvalStatus),
    rejectReason: text(raw.rejectReason),
  }
}

function dayRecordOf(raw: Record<string, unknown>): AttendanceDayRecord {
  const date = text(raw.date || raw.entryDate)
  const rawSegs = Array.isArray(raw.segments) ? raw.segments : []
  const segments = rawSegs.map((item) => segmentOf((item ?? {}) as Record<string, unknown>))
  const status = normalizeStatus(raw.status || raw.attendanceStatus)
  const segSum = roundHours(segments.reduce((acc, s) => acc + s.hours, 0))
  const totalHours = raw.totalHours != null ? roundHours(num(raw.totalHours)) : segSum
  const todayStr = new Date().toISOString().slice(0, 10)
  return {
    date,
    weekday: raw.weekday != null ? num(raw.weekday) : isoWeekdayOf(date),
    status,
    clockInAt: raw.clockInAt == null ? null : text(raw.clockInAt),
    clockOutAt: raw.clockOutAt == null ? null : text(raw.clockOutAt),
    approvalStatus: normalizeApproval(raw.approvalStatus),
    rejectReason: text(raw.rejectReason),
    totalHours,
    segments,
    isRest: status === 'rest' || Boolean(raw.isRest),
    isToday: raw.isToday != null ? Boolean(raw.isToday) : date === todayStr,
    isFuture: raw.isFuture != null ? Boolean(raw.isFuture) : date > todayStr,
  }
}

/** 拉取指定基地、指定月份考勤看板数据（强制携带 baseId 与 ym） */
export async function fetchAttendanceBoard(
  baseId: string,
  ym: string,
): Promise<AttendanceBoardMonthData> {
  if (!baseId) throw new Error('请先选择基地')
  const qs = new URLSearchParams({ baseId, ym })
  const env = await get<Envelope<ReadShell>>(`/base-portal/attendance-board?${qs.toString()}`)
  const data = unwrap(env, '加载考勤看板')
  const rows = Array.isArray(data.rows) ? data.rows : []
  const days = rows.map(dayRecordOf)
  const todayStr = new Date().toISOString().slice(0, 10)
  const todayRec = days.find((d) => d.date === todayStr)
  return {
    baseId,
    month: ym,
    days,
    todayClockInAt: todayRec?.clockInAt ?? null,
    todayClockOutAt: todayRec?.clockOutAt ?? null,
  }
}

export interface ClockInResponse {
  entryDate: string
  clockInAt: string | null
  clockOutAt: string | null
  attendanceStatus: string
}

/** 基地门户 Web 端上班/下班打卡（保留精确到秒的时间戳） */
export async function submitWebClockIn(payload: {
  baseId: string
  action: 'in' | 'out'
  entryDate: string
}): Promise<ClockInResponse> {
  if (!payload.baseId) throw new Error('请先选择基地')
  const env = await post<Envelope<Record<string, unknown>>>('/base-portal/clock-in', payload)
  const row = unwrap(env, payload.action === 'in' ? '上班打卡' : '下班打卡')
  return {
    entryDate: text(row.entryDate) || payload.entryDate,
    clockInAt: row.clockInAt == null ? null : text(row.clockInAt),
    clockOutAt: row.clockOutAt == null ? null : text(row.clockOutAt),
    attendanceStatus: text(row.attendanceStatus) || 'normal',
  }
}

/** 三合一统一录入弹窗批量保存每日分任务工时与产量 */
export async function batchSaveDailyEntries(payload: {
  baseId: string
  entryDate: string
  source: UnifiedEntrySource
  lines: readonly UnifiedEntryDraftLine[]
}): Promise<{ savedCount: number; totalHours: number }> {
  if (!payload.baseId) throw new Error('请先选择基地')
  const body = {
    baseId: payload.baseId,
    entryDate: payload.entryDate,
    source: payload.source,
    lines: payload.lines.map((line) => ({
      taskId: line.taskId,
      hours: line.hours,
      yieldQty: line.yieldQty,
    })),
  }
  const env = await post<Envelope<Record<string, unknown>>>(
    '/base-portal/daily-entries/batch-save',
    body,
  )
  const res = unwrap(env, '保存工时与产量')
  return {
    savedCount: num(res.savedCount),
    totalHours: roundHours(num(res.totalHours)),
  }
}
