// V332 改判值校验单源 (任务计划-考勤月报实出勤小数-2026-12-22 §3.1 ✗1~✗3):
// 实出勤列允许非负数且最多 3 位小数; 其余计数列只收非负整数。
import { describe, expect, it } from 'vitest'
import { adjustValueError } from '@/data/attendanceMonthly'

describe('adjustValueError: 实出勤允许小数 (≤3 位)', () => {
  it('22.5 / 22.867 / 0 通过', () => {
    expect(adjustValueError('attendDays', 22.5)).toBeNull()
    expect(adjustValueError('attendDays', 22.867)).toBeNull()
    expect(adjustValueError('attendDays', 0)).toBeNull()
  })

  it('负数 / 超 3 位小数拒', () => {
    expect(adjustValueError('attendDays', -0.5)).toBe('实出勤改判值须为非负数，最多 3 位小数')
    expect(adjustValueError('attendDays', 1.2345)).toBe('实出勤改判值须为非负数，最多 3 位小数')
  })
})

describe('adjustValueError: 其余计数列只收非负整数', () => {
  it('整数通过; 小数/负数拒', () => {
    expect(adjustValueError('lateCount', 2)).toBeNull()
    expect(adjustValueError('lateCount', 1.5)).toBe('改判值须为非负整数')
    expect(adjustValueError('lateCount', -1)).toBe('改判值须为非负整数')
  })
})