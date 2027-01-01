// 考勤配置域·词表与日期工具 (刀D3 自 data/attendanceconfig.ts 拆出, 纯搬移零行为变化)
// 覆盖: 班次类型/考勤组类型/节假日/特殊日期词表与选项 + attendanceTypeDegraded 降级判定 +
//   排班日期工具 (mondayOf/addDays/monthDaysOf/shiftMonth/isWeekend/weekdayCharOf, 排班页与计划生成共用)。
// 纯词表叶 (零 data 层依赖); 台账与读写端点住 hub attendanceconfig.ts。
export const SHIFT_TYPES = { work: 1, rest: 2 } as const

/** 班次类型下拉 (班次表单 radio; 文案与后端 shiftTypeText 同词) */
export const SHIFT_TYPE_OPTIONS: readonly { code: number; label: string }[] = [
  { code: SHIFT_TYPES.work, label: '工作班' },
  { code: SHIFT_TYPES.rest, label: '休息班' },
]

/** 考勤组类型码 (AttendanceGroupTypeEnum, 码位对齐原站: 1固定/2排班/100弹性/98不打卡) */
export const ATTENDANCE_GROUP_TYPES = { fixed: 1, scheduled: 2, flexible: 100, noclock: 98 } as const

/** 组类型下拉 (考勤组表单; 文案与后端 attendanceTypeText 同词) */
export const ATTENDANCE_TYPE_OPTIONS: readonly { code: number; label: string }[] = [
  { code: ATTENDANCE_GROUP_TYPES.fixed, label: '固定班制' },
  { code: ATTENDANCE_GROUP_TYPES.scheduled, label: '排班班制' },
  { code: ATTENDANCE_GROUP_TYPES.flexible, label: '弹性班制' },
  { code: ATTENDANCE_GROUP_TYPES.noclock, label: '不打卡' },
]

/** 组类型引擎降级 (刀1 定案, 偏离备案 attendance.md): 弹性/不打卡两项码位预留, 引擎按固定班降级 */
export function attendanceTypeDegraded(code: number): boolean {
  return code === ATTENDANCE_GROUP_TYPES.flexible || code === ATTENDANCE_GROUP_TYPES.noclock
}

/** 全局节假日类型码 (AttendanceHolidayTypeEnum: 1 休=非工作日 / 2 班=调休上班) */
export const HOLIDAY_TYPES = { off: 1, work: 2 } as const

/** 节假日类型下拉 (表单 radio + 列表码值; 文案与后端 dayTypeText 同词) */
export const HOLIDAY_TYPE_OPTIONS: readonly { code: number; label: string }[] = [
  { code: HOLIDAY_TYPES.off, label: '休' },
  { code: HOLIDAY_TYPES.work, label: '班' },
]

/** 组级特殊日期类型码 (AttendanceSpecialDayTypeEnum: 1 无需打卡 / 2 需打卡; 判定优先级高于全局节假日) */
export const SPECIAL_DAY_TYPES = { off: 1, work: 2 } as const

/** 特殊日期类型下拉 (表单 select + 列表码值; 文案与后端 dayTypeText 同词) */
export const SPECIAL_DAY_TYPE_OPTIONS: readonly { code: number; label: string }[] = [
  { code: SPECIAL_DAY_TYPES.off, label: '无需打卡' },
  { code: SPECIAL_DAY_TYPES.work, label: '需打卡' },
]

// ──── 行形状 (照后端视图 record 的 camelCase 实键; Long 键序列化成字符串) ────

export function mondayOf(date: string): string {
  const m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(date)
  if (!m) return date
  const d = new Date(Number(m[1]), Number(m[2]) - 1, Number(m[3]))
  d.setDate(d.getDate() - ((d.getDay() + 6) % 7))
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
}

/** yyyy-MM-dd ± n 天 (负数往回; 排班表周切换步进用) */
export function addDays(date: string, n: number): string {
  const m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(date)
  if (!m) return date
  const d = new Date(Number(m[1]), Number(m[2]) - 1, Number(m[3]))
  d.setDate(d.getDate() + n)
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
}

/** yyyy-MM 所在月全部日期 (1 号~月末升序; 排班月视图列轴, 纯字符串拆装不吃时区漂移) */
export function monthDaysOf(yearMonth: string): string[] {
  const m = /^(\d{4})-(\d{2})$/.exec(yearMonth)
  if (!m) return []
  const last = new Date(Number(m[1]), Number(m[2]), 0).getDate()
  return Array.from({ length: last },
    (_, i) => `${yearMonth}-${String(i + 1).padStart(2, '0')}`)
}

/** 月度周期标签 (结束月 YYYY-MM) 对应的排班日期列: 上月 21 日 ~ 本月 20 日 (升序) */
export function cycleDaysOf(yearMonth: string): string[] {
  const m = /^(\d{4})-(\d{2})$/.exec(yearMonth)
  if (!m) return []
  const labelYear = Number(m[1])
  const labelMonth = Number(m[2])
  const start = new Date(labelYear, labelMonth - 2, 21)
  const end = new Date(labelYear, labelMonth - 1, 20)
  const out: string[] = []
  for (let d = start; d <= end; d.setDate(d.getDate() + 1)) {
    out.push(`${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`)
  }
  return out
}

/** 周期起止文案 (如 2026-11-21 ~ 2026-12-20) */
export function cycleRangeText(yearMonth: string): string {
  const days = cycleDaysOf(yearMonth)
  return days.length ? `${days[0]} ~ ${days[days.length - 1]}` : yearMonth
}

/** 自然日所属周期标签 (21 日后归次月, 20 日及前归本月) */
export function cycleMonthOfDate(date: string): string {
  const m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(date)
  if (!m) return date.slice(0, 7)
  const year = Number(m[1])
  const month = Number(m[2])
  const day = Number(m[3])
  if (day <= 20) return `${year}-${String(month).padStart(2, '0')}`
  const d = new Date(year, month, 1)
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}`
}

/** yyyy-MM ± n 月 (负数往回; 排班月切换步进用) */
export function shiftMonth(yearMonth: string, n: number): string {
  const m = /^(\d{4})-(\d{2})$/.exec(yearMonth)
  if (!m) return yearMonth
  const d = new Date(Number(m[1]), Number(m[2]) - 1 + n, 1)
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}`
}

/** 周六/周日判定 (排班月视图列浅底用) */
export function isWeekend(date: string): boolean {
  const m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(date)
  if (!m) return false
  const dow = new Date(Number(m[1]), Number(m[2]) - 1, Number(m[3])).getDay()
  return dow === 0 || dow === 6
}

/** yyyy-MM-dd → 周字符 (日一二三四五六; 排班月视图窄列头用) */
const WEEKDAY_CHARS = '日一二三四五六'
export function weekdayCharOf(date: string): string {
  const m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(date)
  if (!m) return ''
  return WEEKDAY_CHARS[new Date(Number(m[1]), Number(m[2]) - 1, Number(m[3])).getDay()] ?? ''
}

/** 排班区间读 (from/to 空 = 后端本周缺省; groupId/employeeId 空串 = 未筛选; 记住 query 供写后重拉) */
