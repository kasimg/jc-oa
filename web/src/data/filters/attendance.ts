// 考勤模块筛选下拉选项 — 筛选统一管理起点档 (杂项修复刀 2026-11-13; 形态约定见 filters/payroll.ts 头注)
// 只收纯静态/非联动选项: 吃字典台账或按其他状态算出来的候选 (假种/班次/员工/年度) 留在消费点 computed。
import {
  ADJUST_VALUE_OPTIONS, DAILY_STATUS_OPTIONS, MONTH_OPTIONS, PUNCH_TYPE_OPTIONS,
} from '@/data/attendanceVocab'
import {
  ATTENDANCE_TYPE_OPTIONS, HOLIDAY_TYPE_OPTIONS, SPECIAL_DAY_TYPE_OPTIONS,
} from '@/data/attendanceconfigVocab'
import { ADJUST_ACTION_OPTIONS, LEAVE_UNIT_OPTIONS } from '@/data/leave'
import { EXPIRY_MODE_OPTIONS } from '@/data/leaveSchema'
import { ADJUST_FIELD_OPTIONS } from '@/data/attendanceMonthly'

/** 节假日类型 (1 休 / 2 班; 派生自表单下拉单源) */
export const holidayTypeOpts: { v: string, t: string }[] = HOLIDAY_TYPE_OPTIONS.map((o) => ({
  v: String(o.code),
  t: o.label,
}))

/** 日汇总状态下拉 (筛选条; 六档状态码派生自域常量) */
export const attendanceDailyStatusOpts: { v: string, t: string }[] = DAILY_STATUS_OPTIONS.map((s) => ({
  v: String(s.code),
  t: s.label,
}))

/** 补录打卡·打卡类型 (1 上班 / 2 下班) */
export const attendancePunchTypeOpts: { v: string, t: string }[] = PUNCH_TYPE_OPTIONS.map((t) => ({
  v: String(t.code),
  t: t.label,
}))

/** 补录打卡·班段 (1~3; 后端 ATT-1051 同值域) */
export const attendanceStageNoOpts: { v: string, t: string }[] = [
  { v: '1', t: '一段' },
  { v: '2', t: '二段' },
  { v: '3', t: '三段' },
]

/** 考勤组类型 (固定/排班/弹性/不打卡; 词面与后端 attendanceTypeText 同词) */
export const attendanceGroupTypeOpts: { v: string, t: string }[] = ATTENDANCE_TYPE_OPTIONS.map((t) => ({
  v: String(t.code),
  t: t.label,
}))

/** 组级特殊日期类型 (1 无需打卡 / 2 需打卡) */
export const attendanceSpecialDayTypeOpts: { v: string, t: string }[] = SPECIAL_DAY_TYPE_OPTIONS.map((t) => ({
  v: String(t.code),
  t: t.label,
}))

/** 假种计量单位 (1 天 / 2 小时) */
export const attendanceLeaveUnitOpts: { v: string, t: string }[] = LEAVE_UNIT_OPTIONS.map((u) => ({
  v: String(u.code),
  t: u.label,
}))

/** 假期方案·有效期模式 (1 自然年 / 2 入职日顺延) */
export const attendanceExpiryModeOpts: { v: string, t: string }[] = EXPIRY_MODE_OPTIONS.map((m) => ({
  v: String(m.code),
  t: m.label,
}))

/** 余额调整动作 (1 发放 / 2 扣减 / 3 设为指定值 / 4 清零) */
export const attendanceAdjustActionOpts: { v: string, t: string }[] = ADJUST_ACTION_OPTIONS.map((a) => ({
  v: String(a.code),
  t: a.label,
}))

/** 人×日矩阵·日级调整值域 (出差/公出/免计正常/缺勤; 请假类不进值域) */
export const attendanceAdjustValueOpts: { v: string, t: string }[] = ADJUST_VALUE_OPTIONS.map((o) => ({
  v: String(o.code),
  t: o.label,
}))

/** 月份下拉 (1~12; 矩阵/月报筛选共用; 码值派生自 attendanceVocab) */
export const attendanceMonthOpts: { v: string, t: string }[] = MONTH_OPTIONS.map((m) => ({
  v: String(m.code),
  t: m.label,
}))

/** 启用/停用筛选 (值域 = 'true'/'false' 字符串词面, 与 payrollEnabledOpts 同款) */
export const attendanceEnabledOpts: { v: string, t: string }[] = [
  { v: 'true', t: '启用' },
  { v: 'false', t: '停用' },
]

/** 排班计划铺排周数 (1~8 周; 二次确认弹窗的周数下拉) */
export const attendanceRunWeeksOpts: { v: string, t: string }[] = Array.from(
  { length: 8 },
  (_, i) => ({ v: String(i + 1), t: `${i + 1} 周` }),
)

/** 员工自助·打卡方式 ('' 不使用 / point 地点 / wifi; 值域照后端取证件类型) */
export const attendanceCardWayOpts: { v: string, t: string }[] = [
  { v: '', t: '不使用' },
  { v: 'point', t: '地点打卡' },
  { v: 'wifi', t: 'WiFi打卡' },
]

/** 月报人事改判·可改列 (code 本就是字段名串, 与后端字段同名; 词面照 ADJUST_FIELD_OPTIONS) */
export const attendanceMonthlyFieldOpts: { v: string, t: string }[] = ADJUST_FIELD_OPTIONS.map((o) => ({
  v: o.code,
  t: o.label,
}))
