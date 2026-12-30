// 假期方案纯函数 (V373 自 leave.ts 拆出, 守 src 800 行巨文件线):
// 年资档/起止日期/年度天数/员工校验与展示摘要; 类型定义住在 leave.ts (单一来源, 仅 type 回指不成环)。
import { moneyMax } from '@/utils/format'
import type {
  LeaveSchemaForm, LeaveSchemaRow, LeaveSchemaTier, LeaveSchemaYearDay,
} from './leave'

/** 年假假种码 (5, 与 LEAVE_CODES.annual 同源) */
export const LEAVE_ANNUAL_CODE = 5

/** 方案有效期模式 (1 自然年 / 2 入职日顺延 / 3 起止日期[非年假]) */
export const EXPIRY_MODES = { naturalYear: 1, hireDate: 2, dateRange: 3 } as const

/** 有效期模式下拉 (文案与后端 expiryModeText 同词) */
export const EXPIRY_MODE_OPTIONS: readonly { code: number; label: string }[] = [
  { code: EXPIRY_MODES.naturalYear, label: '自然年' },
  { code: EXPIRY_MODES.hireDate, label: '入职日顺延' },
  { code: EXPIRY_MODES.dateRange, label: '起止日期' },
]

/** 是否年假码 (5): 年假方案走年资档规则, 非年假方案走员工/起止日期/年度天数 */
export function isAnnualLeaveCode(code: number | null | undefined): boolean {
  return code === LEAVE_ANNUAL_CODE
}

/**
 * 年资档校验人话 (弹窗行内红字与 saveLeaveSchema 预检共用一份判据; 空串 = 通过)。
 * 后端 ATT-1068 同口径严闸兜底: 升序且天数为正。
 */
export function tiersError(tiers: LeaveSchemaTier[]): string {
  if (!tiers.length) return '至少保留一档年资档'
  for (const t of tiers) {
    if (!Number.isFinite(t.minYears) || t.minYears < 0) return '年资须为不小于 0 的数字'
    if (!Number.isFinite(t.days) || t.days <= 0) return '天数须为大于 0 的数字'
  }
  for (let i = 1; i < tiers.length; i++) {
    if ((tiers[i]?.minYears ?? 0) <= (tiers[i - 1]?.minYears ?? 0)) return '年资档须按年限从小到大排列'
  }
  return ''
}

/** 年资档摘要 (「满1年5天、满10年10天」式拼词; 摘要展示按年限升序, 空档出 —) */
export function tiersText(tiers: LeaveSchemaTier[]): string {
  const sorted = [...tiers].sort((a, b) => a.minYears - b.minYears)
  if (!sorted.length) return '—'
  return sorted.map((t) => `满${moneyMax(t.minYears)}年${moneyMax(t.days)}天`).join('、')
}

/** YYYY-MM-DD 严格解析 (UTC 口径; 非法或日期不存在返回 null) */
function isoDateOf(value: string): Date | null {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(value)) return null
  const date = new Date(`${value}T00:00:00Z`)
  if (Number.isNaN(date.getTime())) return null
  return date.toISOString().slice(0, 10) === value ? date : null
}

/** 起止日期覆盖的自然年列表 (年升序; 日期非法或倒置返回空) */
export function schemaYearsOf(startDate: string, endDate: string): number[] {
  const start = isoDateOf(startDate)
  const end = isoDateOf(endDate)
  if (!start || !end || start.getTime() > end.getTime()) return []
  const years: number[] = []
  for (let y = start.getUTCFullYear(); y <= end.getUTCFullYear(); y++) years.push(y)
  return years
}

/** 起止日期校验人话 (空串 = 通过) */
export function schemaDateError(startDate: string, endDate: string): string {
  if (!startDate || !endDate) return '请填写假期开始时间和结束时间'
  const start = isoDateOf(startDate)
  const end = isoDateOf(endDate)
  if (!start || !end) return '日期格式须为 YYYY-MM-DD'
  if (start.getTime() > end.getTime()) return '假期开始时间不能晚于结束时间'
  return ''
}

/** 年度天数校验人话 (空串 = 通过; 日期非法时先由 schemaDateError 提示, 这里不报) */
export function schemaYearDaysError(startDate: string, endDate: string,
  yearDays: LeaveSchemaYearDay[]): string {
  if (schemaDateError(startDate, endDate)) return ''
  const years = new Set(schemaYearsOf(startDate, endDate))
  if (!yearDays.length) return '请填写假期天数'
  let total = 0
  for (const item of yearDays) {
    if (!Number.isInteger(item.year) || !years.has(item.year)) return '假期年度须在起止日期范围内'
    const days = Number(item.days)
    if (!Number.isFinite(days) || days < 0) return '假期天数须为不小于 0 的数字'
    if (days > 366) return '单年假期天数不能超过 366 天'
    if (Math.abs(days * 2 - Math.round(days * 2)) > 1e-9) return '假期天数须按 0.5 天步进'
    total += days
  }
  if (total <= 0) return '至少一个年度填写大于 0 的假期天数'
  return ''
}

/** 员工选择校验人话 (空串 = 通过) */
export function schemaEmployeesError(employeeIds: string[]): string {
  return employeeIds.length ? '' : '请至少选择一名员工'
}

/** 非年假方案分配校验人话 (日期 → 年度天数 → 员工; 空串 = 通过) */
export function schemaAssignError(form: LeaveSchemaForm): string {
  return schemaDateError(form.startDate ?? '', form.endDate ?? '')
    || schemaYearDaysError(form.startDate ?? '', form.endDate ?? '', form.yearDays ?? [])
    || schemaEmployeesError(form.employeeIds ?? [])
}

/** 员工列摘要 (非年假: 姓名顿号连接, 缺姓名回退 id; 年假/空出 —) */
export function schemaEmployeesText(row: LeaveSchemaRow): string {
  if (isAnnualLeaveCode(row.leaveType)) return '—'
  const names = (row.employeeNames ?? []).length ? row.employeeNames ?? [] : row.employeeIds ?? []
  return names.filter(Boolean).join('、') || '—'
}

/** 假期天数列摘要 (非年假: 单年总天数; 跨年 `10（2026:5 / 2027:5）`; 年假出 —) */
export function schemaDaysText(row: LeaveSchemaRow): string {
  if (isAnnualLeaveCode(row.leaveType)) return '—'
  const yearDays = row.yearDays ?? []
  const total = (row.daysTotal ?? 0) > 0
    ? row.daysTotal ?? 0
    : yearDays.reduce((sum, y) => sum + y.days, 0)
  if (!yearDays.length) return total > 0 ? moneyMax(total) : '—'
  if (yearDays.length <= 1) return moneyMax(total)
  const detail = yearDays.map((y) => `${y.year}:${moneyMax(y.days)}`).join(' / ')
  return `${moneyMax(total)}（${detail}）`
}