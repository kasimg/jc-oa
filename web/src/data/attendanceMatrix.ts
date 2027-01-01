// 考勤人×日矩阵数据层 (刀 E 2026-11-12)。住新文件: hub attendance.ts 贴着巨文件 800 行线
// (web.fast.giant-files), 新逻辑不往里堆; 域开关/信封判码吃 helpers 单源 (E11), 词表吃 attendanceVocab。
// 契约照后端实装 (server AttendanceMatrixQueryService + AttendanceDayAdjustWriteService):
//   读 GET /api/attendance/matrix?year&month&groupId (data.rows 直数组, 行 = 人×月 + days 逐日格;
//     locked = 该员工该月已确认/封账, 前端全格锁灰)、
//     GET /api/attendance/daily-adjust/logs?employeeId&date (data.rows 直数组, 倒序最新在前, ▲浮层数据源)。
//   写 POST /api/attendance/daily-adjust/set (状态层 adjustDay; 理由必填 ATT-1097 / 值域 ATT-1096 /
//     封账·已确认月 ATT-1082 一律后端原句折 Error 上屏)、POST /api/attendance/day-shift/set
//     (排班层 setDayShift manual 通道; 组闸 ATT-1077 / 锁月同码)。
// 轨口径照 attendance.ts: 只认真轨, mock 种子不做 (写动作抛「未开启真轨」人话)。
import { reactive } from 'vue'
import { get, post } from '@/api/http'
import { assertApiOn, trimText, unwrap, unwrapVoid } from '@/data/helpers'
import type { Envelope } from '@/data/helpers'
import { domainOn } from '@/utils/apiDomains'
import { reqSeq } from '@/utils/reqSeq'

/** 域开关 (照 hub attendance.ts 同款) */
const MATRIX_API_ON: boolean = domainOn('attendance')

/** 矩阵单日格 (照后端 AttendanceMatrixDayCell camelCase 实键; Long 键字符串收敛本层统一) */
export interface AttendanceMatrixDayCell {
  date: string
  status: number | null
  statusText: string
  /** 调整贴片值 (非空 = 该格有调整, ▲标记 + 值染警示) */
  adjustValue: number | null
  adjustValueText: string
  shiftId: string
  shiftName: string
}

/** 矩阵行 (行 = 在职员工; attendanceType 2 = 排班制组, 格内班次徽标可点换班) */
export interface AttendanceMatrixRow {
  employeeId: string
  empName: string
  groupId: string
  groupName: string
  attendanceType: number
  locked: boolean
  days: AttendanceMatrixDayCell[]
}

/** 调整留痕行 (▲历史浮层数据源; time/text 由面板拼装) */
interface AttendanceAdjustLogRow {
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

/** 矩阵台账 (reactive 行集; 页签露面/写后重拉) */
export const ATT_MATRIX = reactive<AttendanceMatrixRow[]>([])

/** 矩阵查询参数 (年/月空串 = 当月; groupId 必选组筛; 21~20 周期由后端按组判定) */
interface AttendanceMatrixQuery {
  year: string
  month: string
  groupId: string
}

// ──── 行归一化 (照 hub 先例: 后端行按 unknown 收, 逐键落形状, 缺键出空串/null) ────

function text(v: unknown): string {
  return v == null ? '' : String(v)
}
function intOrNull(v: unknown): number | null {
  return v == null ? null : Number(v)
}

function toDayCell(r: Record<string, unknown>): AttendanceMatrixDayCell {
  return {
    date: text(r.date),
    status: intOrNull(r.status),
    statusText: text(r.statusText),
    adjustValue: intOrNull(r.adjustValue),
    adjustValueText: text(r.adjustValueText),
    shiftId: text(r.shiftId),
    shiftName: text(r.shiftName),
  }
}

function toMatrixRow(r: Record<string, unknown>): AttendanceMatrixRow {
  return {
    employeeId: text(r.employeeId),
    empName: text(r.empName),
    groupId: text(r.groupId),
    groupName: text(r.groupName),
    attendanceType: Number(r.attendanceType ?? 1),
    locked: r.locked === true,
    days: (Array.isArray(r.days) ? (r.days as Record<string, unknown>[]) : []).map(toDayCell),
  }
}

function toAdjustLogRow(r: Record<string, unknown>): AttendanceAdjustLogRow {
  return {
    id: text(r.id),
    adjustValue: Number(r.adjustValue ?? 0),
    adjustValueText: text(r.adjustValueText),
    derivedStatus: intOrNull(r.derivedStatus),
    derivedStatusText: text(r.derivedStatusText),
    reason: text(r.reason),
    source: Number(r.source ?? 0),
    sourceText: text(r.sourceText),
    createdAt: text(r.createdAt),
  }
}

// ──── 读: 矩阵 + ▲留痕 ────

/** 记住最近一次查询 (写后重拉单源, 照 hub lastXxxQuery 口径) */
let lastMatrixQuery: AttendanceMatrixQuery = { year: '', month: '', groupId: '' }

/** 竞态守卫 (连续改年月筛选, 晚到响应丢弃不覆盖新筛选结果) */
const matrixSeq = reqSeq()

/** 人×日矩阵 (year/month 空串 = 当月由后端折; 行序员工 id 升序) */
export async function loadAttendanceMatrix(q: AttendanceMatrixQuery): Promise<void> {
  assertApiOn(MATRIX_API_ON, '考勤管理', '读取考勤矩阵')
  lastMatrixQuery = { ...q }
  const my = matrixSeq.next()
  const params = new URLSearchParams()
  const year = trimText(q.year)
  const month = trimText(q.month)
  if (year) params.set('year', year)
  if (month) params.set('month', month)
  const groupId = trimText(q.groupId)
  if (groupId) params.set('groupId', groupId)
  const qs = params.toString()
  const shell = unwrap(await get<Envelope<{ rows?: unknown[] }>>(
    `/attendance/matrix${qs ? `?${qs}` : ''}`), '读取考勤矩阵')
  if (!matrixSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃
  ATT_MATRIX.splice(0, ATT_MATRIX.length,
    ...(shell.rows ?? []).map((r) => toMatrixRow(r as Record<string, unknown>)))
}

/** ▲留痕浮层数据源 (某人某日调整历史, 倒序最新在前) */
export async function fetchAttendanceAdjustLogs(
  employeeId: string, date: string,
): Promise<AttendanceAdjustLogRow[]> {
  assertApiOn(MATRIX_API_ON, '考勤管理', '读取调整留痕')
  const shell = unwrap(await get<Envelope<{ rows?: unknown[] }>>(
    `/attendance/daily-adjust/logs?employeeId=${encodeURIComponent(employeeId)}&date=${encodeURIComponent(date)}`),
    '读取调整留痕')
  return (shell.rows ?? []).map((r) => toAdjustLogRow(r as Record<string, unknown>))
}

// ──── 写: 状态层 adjustDay / 排班层 setDayShift (页内自闭环: 写后按最近查询重拉 D4①) ────

async function refreshMatrix(): Promise<void> {
  await loadAttendanceMatrix(lastMatrixQuery)
}

/** 状态层日调整 (value = ADJUST_VALUES 码; reason 理由必填由后端闸) */
export async function setAttendanceDayAdjust(
  employeeId: string, date: string, value: number, reason: string,
): Promise<void> {
  assertApiOn(MATRIX_API_ON, '考勤管理', '调整考勤状态')
  unwrapVoid(await post<Envelope<null>>('/attendance/daily-adjust/set',
    { employeeId, date, value, reason }), '调整考勤状态')
  await refreshMatrix()
}

/** 排班层单日设班/清班 (shiftId 空 = 清班; 封账闸/排班制组闸后端原句折 Error) */
export async function setAttendanceDayShift(
  employeeId: string, date: string, shiftId: string,
): Promise<void> {
  assertApiOn(MATRIX_API_ON, '考勤管理', '调整排班')
  unwrapVoid(await post<Envelope<null>>('/attendance/day-shift/set',
    { employeeId, date, shiftId }), '调整排班')
  await refreshMatrix()
}
