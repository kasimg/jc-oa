import { describe, expect, it } from 'vitest'
import { isDailyDirty, isValidReportDate, normalizeQtyText, parseDailyQty, validateDailyQty, ymOfDate } from '@/biz/baseDaily'

describe('baseDaily 纯函数', () => {
  it('空值与未填语义：未填留空不发，已填清空折 0 视作改动，数值等值不算改动', () => {
    expect(isDailyDirty('', '')).toBe(false)
    expect(isDailyDirty('  ', '')).toBe(false)
    expect(isDailyDirty('', '12')).toBe(true)
    expect(isDailyDirty('12.00', '12')).toBe(false)
    expect(isDailyDirty('0', '')).toBe(true)
    expect(isDailyDirty('15.5', '12')).toBe(true)
    expect(parseDailyQty('')).toBe(0)
    expect(parseDailyQty(' 12.5 ')).toBe(12.5)
  })

  it('数量校验：拦负数、超上限、非数字和超过两位小数', () => {
    expect(validateDailyQty('标注A', '')).toBe('')
    expect(validateDailyQty('标注A', '0')).toBe('')
    expect(validateDailyQty('标注A', '12.34')).toBe('')
    expect(validateDailyQty('标注A', '-1')).toContain('不能为负数')
    expect(validateDailyQty('标注A', '1000001')).toContain('不能超过')
    expect(validateDailyQty('标注A', 'abc')).toContain('格式不正确')
    expect(validateDailyQty('标注A', '1.234')).toContain('两位小数')
  })

  it('日期校验与月份提取', () => {
    expect(isValidReportDate('2026-12-28', '2026-12-29')).toBe(true)
    expect(isValidReportDate('2026-12-29', '2026-12-29')).toBe(true)
    expect(isValidReportDate('2026-12-30', '2026-12-29')).toBe(false)
    expect(isValidReportDate('2026-12', '2026-12-29')).toBe(false)
    expect(ymOfDate('2026-12-29')).toBe('2026-12')
    expect(normalizeQtyText('120.00')).toBe('120')
  })
})
