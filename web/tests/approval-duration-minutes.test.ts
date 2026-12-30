// 时间三段式与补卡刀③ 纯函数钉测 (计划档 §3.1 T1/T2/T4/T8/T11/T13 可纯测部分):
// ① 服务端 ext.durationMinutes 分钟数 → 0.1 小时显示 (详情以服务端值为准, 无键「—」);
// ② 请假详情分档 (切片2 D40): 按小时读分钟折 X.X 小时 / 按天读 durationDays 出 X 天, 旧单兜既有文案;
// ③ 补卡「本月已补 N/M 次」词面与达上限禁提交判据 (M 0 = 不限, 口径与 APR-1123 同源)。
import { describe, expect, it } from 'vitest'
import {
  APPROVAL_EXT_DURATION_DAYS, APPROVAL_EXT_DURATION_MINUTES, durationDaysOf,
  durationMinutesOf, durationMinutesText, leaveDurationText,
  patchCardLimitReached, patchCardUsageText,
} from '@/data/approval'
import { LEAVE_CODES, LEAVE_UNITS, isHourLeaveType } from '@/data/leave'

describe('ext.durationMinutes 显示口径 (D5/D39)', () => {
  it('T1 180 分钟 → 3.0 小时; T2 25 分钟 → 0.4 小时 (四舍五入到 0.1)', () => {
    expect(APPROVAL_EXT_DURATION_MINUTES).toBe('durationMinutes')
    expect(durationMinutesOf('{"durationMinutes":180}')).toBe(180)
    expect(durationMinutesText('{"durationMinutes":180}')).toBe('3.0 小时')
    expect(durationMinutesText('{"durationMinutes":25}')).toBe('0.4 小时')
    expect(durationMinutesText('{"durationMinutes":35}')).toBe('0.6 小时')
  })

  it('T4 无该键/旧单/脏 ext → 「—」(不前端现算)', () => {
    expect(durationMinutesText('{"place":"杭州"}')).toBe('—')
    expect(durationMinutesText('{"startTime":"14:00","endTime":"17:00"}')).toBe('—')
    expect(durationMinutesText('')).toBe('—')
    expect(durationMinutesText(null)).toBe('—')
    expect(durationMinutesText('not-json')).toBe('—')
    expect(durationMinutesText('{"durationMinutes":0}')).toBe('—')
    expect(durationMinutesText('{"durationMinutes":"180"}')).toBe('—')
  })
})

describe('请假详情时长分档 (切片2 D40/D41)', () => {
  it('ext.durationDays 键名与解析: 半数天保真, 0/负数/非数折 null', () => {
    expect(APPROVAL_EXT_DURATION_DAYS).toBe('durationDays')
    expect(durationDaysOf('{"durationDays":1}')).toBe(1)
    expect(durationDaysOf('{"durationDays":0.5}')).toBe(0.5)
    expect(durationDaysOf('{"durationDays":0}')).toBeNull()
    expect(durationDaysOf('{"durationDays":"1"}')).toBeNull()
    expect(durationDaysOf('not-json')).toBeNull()
  })

  it('小时档判据: 单位=小时 或 事假 (事假库值单位留「天」仍按分钟制申请)', () => {
    expect(isHourLeaveType(LEAVE_CODES.personal, LEAVE_UNITS.day)).toBe(true)
    expect(isHourLeaveType(LEAVE_CODES.annual, LEAVE_UNITS.day)).toBe(false)
    expect(isHourLeaveType(LEAVE_CODES.annual, LEAVE_UNITS.hour)).toBe(true)
    expect(isHourLeaveType(null, null)).toBe(false)
  })

  it('小时档: 读服务端分钟折 X.X 小时; 缺键兜既有 durationHours 文案', () => {
    expect(leaveDurationText(true, '{"durationMinutes":510}', 8.5)).toBe('8.5 小时')
    expect(leaveDurationText(true, '{"durationMinutes":4080}', 68)).toBe('68.0 小时')
    expect(leaveDurationText(true, '{}', 8.5)).toBe('8.5 小时')
    expect(leaveDurationText(true, '{}', null)).toBe('—')
  })

  it('天档: 读 ext.durationDays 出 X 天 (T8 半天 1 天); 缺键兜既有文案', () => {
    expect(leaveDurationText(false, '{"durationDays":1}', 7.5)).toBe('1 天')
    expect(leaveDurationText(false, '{"durationDays":0.5}', 3.75)).toBe('0.5 天')
    expect(leaveDurationText(false, '{}', 7.5)).toBe('7.5 小时')
    expect(leaveDurationText(false, '{}', null)).toBe('—')
    // 假种字典未加载 (null) 按天档兜底
    expect(leaveDurationText(false, '{"durationDays":2}', 15)).toBe('2 天')
  })
})

describe('补卡用量显示与拦截 (T13)', () => {
  it('本月已补 N/M 次; M 0 = 不限只显示 N', () => {
    expect(patchCardUsageText(2, 5)).toBe('本月已补 2/5 次')
    expect(patchCardUsageText(0, 5)).toBe('本月已补 0/5 次')
    expect(patchCardUsageText(3, 0)).toBe('本月已补 3 次')
  })

  it('达上限禁提交 (used >= limit 且 limit > 0); 0 = 不限永不拦', () => {
    expect(patchCardLimitReached(5, 5)).toBe(true)
    expect(patchCardLimitReached(4, 5)).toBe(false)
    expect(patchCardLimitReached(6, 5)).toBe(true)
    expect(patchCardLimitReached(99, 0)).toBe(false)
  })
})