// 考勤月报·封账数据层 (工资考勤全链刀②, 自 attendance.ts 同域拆分防 >800 行; V292 整组封账第二刀改):
//   写 POST /api/attendance/monthly/seal|unseal (考勤组×月整组封账/解封, 点 attendance.monthly.seal;
//     解封理由必填), /monthly/confirm (管理端代确认, 点 attendance.monthly.confirm) 与 /monthly/adjust
//     (行级人事改判), 拒因原句上屏 (新 ATT 码 + ATT-1085 列不可改 / ATT-1086 理由缺 / ATT-1087 值非法);
//     写成功后按最近 query 重拉月报表 (attendance.ts 的 loadAttendanceMonthlies 单源);
//   组重算 POST /api/attendance/monthly/recalc-group (顶部「重算当前组」: 只吃当前组,
//     组内有已确认成员时未带 acknowledgeConfirmed 拒 ATT-1115 → 视图确认后带 true 重提);
//   下发 POST /api/attendance/monthly/notify (V149 月度确认发送/提醒, 按当前考勤组收窄, 点 attendance.monthly.confirm, 回投递人数);
//   导出 POST /api/attendance/monthly/export → {url} → 受控 POST 下载二进制 xlsx (两页: N月 网格 + 年假统计, 对齐考勤月报模板)。
// 封账态语义 (V292): 封账/解封只到「考勤组×月」维度, 行级 archive_status 列停用供历史留档。
import { fetchBlob, post } from '@/api/http'
import { tableFilterPayload } from '@/biz/tableFilter'
import { assertApiOn, trimText, unwrap } from '@/data/helpers'
import type { Envelope } from '@/data/helpers'
import {
  ATTENDANCE_API_ON, loadAttendanceMonthlies, reloadAttendanceMonthlies,
  type AttendanceMonthlyQuery,
} from '@/data/attendance'
import { downloadBlob } from '@/utils/csv'

/** 组级重算已确认预检码 (AttendanceErrorCode.GROUP_RECALC_CONFIRMED): 未带 acknowledgeConfirmed 且组内有已确认成员 */
export const ATTENDANCE_RECALC_CONFIRMED_CODE = 'ATT-1115'

/** 组级重算命中已确认预检 (ATT-1115): 携带后端点名原句; 视图弹确认后带 acknowledgeConfirmed=true 重提 */
export class AttendanceGroupRecalcConfirmedError extends Error {
  constructor(message: string) {
    super(message)
    this.name = 'AttendanceGroupRecalcConfirmedError'
  }
}

/** 月度确认动作码 (AttendanceConstants.NOTIFY_ACTION_SEND/REMIND; 后端按 action==1 分流, 其余 = 提醒) */
export const NOTIFY_ACTION = { send: 1, remind: 2 } as const

/** 改判默认列 (弹窗初值) */
export const ADJUST_FIELD_DEFAULT = 'lateCount'

/** 改判可改列 (与后端 AttendanceArchiveConstants.FIELD_* 同名; label 视图词面) */
export const ADJUST_FIELD_OPTIONS: readonly { code: string; label: string }[] = [
  { code: 'lateCount', label: '迟到次数' },
  { code: 'lateMinutes', label: '迟到分钟' },
  { code: 'earlyCount', label: '早退次数' },
  { code: 'earlyMinutes', label: '早退分钟' },
  { code: 'missCardCount', label: '缺卡次数' },
  { code: 'absentDays', label: '旷工天数' },
  { code: 'attendDays', label: '实出勤天数' },
  { code: 'shouldDays', label: '应出勤天数' },
]

/** 封账/改判动作入参 (年月员工三元组 + 可选理由) */
interface AttendanceArchiveInput {
  employeeId: string
  year: string
  month: string
  remark?: string
}

/** 考勤组×月封账/解封入参 (V292 整组封账: 封账与解封只到组×月维度) */
interface AttendanceGroupMonthInput {
  groupId: string
  year: string
  month: string
  remark?: string
}

/** 人事改判入参 */
interface AttendanceAdjustInput extends AttendanceArchiveInput {
  field: string
  value: number
  remark: string
}

function requireYm(input: AttendanceArchiveInput, action: string): void {
  if (!input.employeeId) throw new Error(`${action}须选择员工`)
  if (!trimText(input.year)) throw new Error('年份为必填')
  if (!input.month) throw new Error('月份为必填')
}

function requireGroupYm(input: AttendanceGroupMonthInput, action: string): void {
  if (!input.groupId) throw new Error(`${action}须先选择考勤组`)
  if (!trimText(input.year)) throw new Error('年份为必填')
  if (!input.month) throw new Error('月份为必填')
}

/**
 * 考勤组×月整组封账 (V292): 前端明确选择日期后直接提交, 干跑比对/前置四类校验全在服务端做
 * (失败原句点名上屏, 不落封账行)。
 */
export async function sealAttendanceGroupMonth(input: AttendanceGroupMonthInput, query: AttendanceMonthlyQuery): Promise<void> {
  assertApiOn(ATTENDANCE_API_ON, '考勤管理', '封账')
  requireGroupYm(input, '封账')
  unwrap(await post<Envelope<unknown>>('/attendance/monthly/seal', {
    groupId: input.groupId, year: input.year, month: input.month,
  }), '封账')
  await loadAttendanceMonthlies(query)
}

/** 解封考勤组×月 (理由必填留痕; 不清各人确认状态; 已结算折钱不回滚; 计薪已封账拒) */
export async function unsealAttendanceGroupMonth(input: AttendanceGroupMonthInput & { remark: string }, query: AttendanceMonthlyQuery): Promise<void> {
  assertApiOn(ATTENDANCE_API_ON, '考勤管理', '解封')
  requireGroupYm(input, '解封')
  if (!input.remark.trim()) throw new Error('解封须填写理由')
  unwrap(await post<Envelope<unknown>>('/attendance/monthly/unseal', {
    groupId: input.groupId, year: input.year, month: input.month, remark: input.remark.trim(),
  }), '解封')
  await loadAttendanceMonthlies(query)
}

/** 管理端代确认 (D28): 沿用管理端 confirm 端点, 同自助先兜底重算, 确认人 = 操作人 */
export async function confirmAttendanceMonthly(input: AttendanceArchiveInput, query: AttendanceMonthlyQuery): Promise<void> {
  assertApiOn(ATTENDANCE_API_ON, '考勤管理', '代确认')
  requireYm(input, '代确认')
  unwrap(await post<Envelope<unknown>>('/attendance/monthly/confirm', {
    employeeId: input.employeeId, year: input.year, month: input.month,
  }), '代确认')
  await loadAttendanceMonthlies(query)
}

/** 改判值校验单源: 实出勤允许非负数且最多 3 位小数, 其余列非负整数; null = 通过 */
export function adjustValueError(field: string, value: number): string | null {
  if (field === 'attendDays') {
    const valid = Number.isFinite(value) && value >= 0
      && Math.abs(value * 1000 - Math.round(value * 1000)) < 1e-6
    return valid ? null : '实出勤改判值须为非负数，最多 3 位小数'
  }
  return Number.isFinite(value) && value >= 0 && Number.isInteger(value) ? null : '改判值须为非负整数'
}

/** 人事改判: 未封账月改一列计数并留痕 (old/new/理由); 已封账先解封 */
export async function adjustAttendanceMonthly(input: AttendanceAdjustInput, query: AttendanceMonthlyQuery): Promise<void> {
  assertApiOn(ATTENDANCE_API_ON, '考勤管理', '改判')
  requireYm(input, '改判')
  if (!ADJUST_FIELD_OPTIONS.some((o) => o.code === input.field)) throw new Error('请选择要改判的列')
  const valueErr = adjustValueError(input.field, input.value)
  if (valueErr) throw new Error(valueErr)
  if (!input.remark.trim()) throw new Error('改判须填写理由')
  unwrap(await post<Envelope<unknown>>('/attendance/monthly/adjust', { ...input, remark: input.remark.trim() }), '改判')
  await loadAttendanceMonthlies(query)
}

/**
 * 考勤组×月整组重算 (顶部「重算当前组」, 点 attendance.monthly.recalc): 目标 = 当前组在册口径成员;
 * 组该月已封账后端拒 ATT-1082。组内有已确认成员且未带 acknowledgeConfirmed 时后端拒 ATT-1115
 * (点名), 视图弹确认后带 acknowledgeConfirmed=true 重提 (重算命中者回未确认); 该月有改判仍走
 * ATT-1102 覆盖位 (overrideAdjust)。写成功后按最近 query 重拉月报表。
 */
export async function recalcAttendanceMonthlyGroup(groupId: string, year: string, month: string, overrideAdjust = false, acknowledgeConfirmed = false): Promise<void> {
  assertApiOn(ATTENDANCE_API_ON, '考勤管理', '组月汇总重算')
  if (!groupId) throw new Error('请先选择考勤组')
  if (!trimText(year)) throw new Error('年份为必填')
  if (!month) throw new Error('月份为必填')
  const env = await post<Envelope<unknown>>('/attendance/monthly/recalc-group', {
    groupId,
    year,
    month,
    overrideAdjust: overrideAdjust || undefined,
    acknowledgeConfirmed: acknowledgeConfirmed || undefined,
  })
  if (env.code === ATTENDANCE_RECALC_CONFIRMED_CODE) {
    throw new AttendanceGroupRecalcConfirmedError(env.message || '该组有已确认人员，重算将退回未确认')
  }
  unwrap(env, '组月汇总重算')
  await reloadAttendanceMonthlies()
}

/**
 * 月度确认下发 (V149): action 1 发送确认邀请 / 2 提醒未确认者; 返回投递人数
 * (员工→账号桥接缺失的跳过, 空收件集返回 0)。点 attendance.monthly.confirm。
 * groupId = 当前选中考勤组 (V292 按组收窄, 不再整月全组通发);
 * employeeIds 可选 = 组内只发勾中的这些人 (hros_employee 档案 id, 即月报行 employeeId);
 * 不传/空数组 = 组内全员 (空数组显式不落键)。
 */
export async function notifyAttendanceMonthly(
  year: string, month: string, action: number, groupId: string, employeeIds?: string[],
): Promise<number> {
  assertApiOn(ATTENDANCE_API_ON, '考勤管理', '下发确认')
  if (!trimText(year) || !month) throw new Error('下发须先选定年份与月份')
  if (!groupId) throw new Error('下发须先选择考勤组')
  const body: Record<string, unknown> = { year, month, action, groupId }
  if (employeeIds?.length) {
    if (employeeIds.length > 500) throw new Error('名单至多 500 人')
    // 前端 employeeId 来自后端 Long→String 的纯数字串, Number 即档案 id; 过滤非有限数后数量缩水
    // 说明调用方传了脏名单 —— 直接拒, 绝不退化成「整月全员」
    const ids = employeeIds.map(Number).filter(Number.isFinite)
    if (ids.length !== employeeIds.length) throw new Error('员工 id 无效')
    body.employeeIds = ids
  }
  return unwrap(await post<Envelope<number>>('/attendance/monthly/notify', body), '下发确认')
}

/**
 * 导出 xlsx 两页 (N月 人×日网格 + 年假统计; 对齐考勤月报模板): 服务端落受控目录回 url →
 * 取 path 经 POST 受控下载二进制落盘 (文件名与服务端同形 考勤月报_YYYY-MM.xlsx)。
 */
export async function exportAttendanceMonthlyXlsx(q: AttendanceMonthlyQuery): Promise<void> {
  assertApiOn(ATTENDANCE_API_ON, '考勤管理', '导出月报')
  const year = trimText(q.year)
  if (!year || !q.month) throw new Error('导出须先选定年份与月份')
  const tfPayload = q.colFilters || q.sort ? tableFilterPayload(q.colFilters ?? {}, q.sort) : {}
  const body: Record<string, unknown> = {
    year,
    month: q.month,
    groupId: q.groupId || undefined,
    departmentId: q.departmentId || undefined,
    hasException: q.hasException === 'true' ? true : undefined,
    ...tfPayload,
  }
  const view = unwrap(await post<Envelope<{ url?: unknown }>>('/attendance/monthly/export', body), '导出月报')
  const url = String(view.url ?? '')
  const path = new URLSearchParams(url.includes('?') ? url.slice(url.indexOf('?') + 1) : '').get('path') ?? ''
  if (!path) throw new Error('导出地址无效，请重试')
  const params = new URLSearchParams({ path })
  const name = `考勤月报_${year}-${String(q.month).padStart(2, '0')}.xlsx`
  downloadBlob(name, await fetchBlob(`/attendance/monthly/export/download?${params}`, { method: 'POST' }))
}

/** 分钟 → 「N 分钟 (H.H 小时)」词面; 0 → '—' */
export function minutesText(minutes: number): string {
  if (!minutes) return '—'
  return `${minutes} 分钟 (${(minutes / 60).toFixed(1)} 小时)`
}

/** 月报日格文案 → 色档 (文案判定单源后端 AttendanceMonthlyGridSupport, 这里只管上色; 假种等其余文案走默认档) */
const GRID_MARK_TONES: Readonly<Record<string, string>> = {
  '√': 'text-up',
  旷工: 'text-down',
  缺卡: 'text-down',
  迟到: 'text-warn',
  早退: 'text-warn',
  迟退: 'text-warn',
  公差: 'text-info',
}

/** 日格色档 (视图只挂 class) */
export function dayMarkTone(mark: string): string {
  return GRID_MARK_TONES[mark] ?? 'text-ink-2'
}
