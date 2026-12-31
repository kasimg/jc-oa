import { describe, expect, it } from 'vitest'
import {
  defaultPlaceholderOf,
  monthGrid,
  normalizeRange,
  rangePresetOf,
  shiftMonth,
} from '@/utils/dateCalendar'

describe('dateCalendar 纯函数', () => {
  it('monthGrid 返回 42 格周一为首的月历矩阵，并标出当月格与今天', () => {
    const cells = monthGrid(2026, 12)
    expect(cells).toHaveLength(42)
    // 2026-12-01 是周二，首格应为 2026-11-30（周一）
    expect(cells[0]?.ymd).toBe('2026-11-30')
    expect(cells[0]?.inMonth).toBe(false)
    expect(cells[1]?.ymd).toBe('2026-12-01')
    expect(cells[1]?.inMonth).toBe(true)
    expect(cells[31]?.ymd).toBe('2026-12-31')
    expect(cells[31]?.inMonth).toBe(true)
    expect(cells[32]?.ymd).toBe('2027-01-01')
    expect(cells[32]?.inMonth).toBe(false)
  })

  it('shiftMonth 跨年加减月份正确', () => {
    expect(shiftMonth(2026, 12, 1)).toEqual({ y: 2027, m: 1 })
    expect(shiftMonth(2026, 1, -1)).toEqual({ y: 2025, m: 12 })
    expect(shiftMonth(2026, 6, 3)).toEqual({ y: 2026, m: 9 })
  })

  it('normalizeRange 自动按先后排序防倒挂', () => {
    expect(normalizeRange('2026-12-20', '2026-12-05')).toEqual({
      start: '2026-12-05',
      end: '2026-12-20',
    })
    expect(normalizeRange('2026-12-05', '2026-12-20')).toEqual({
      start: '2026-12-05',
      end: '2026-12-20',
    })
    expect(normalizeRange('2026-12-05', '')).toEqual({
      start: '2026-12-05',
      end: '',
    })
  })

  it('rangePresetOf 预设计算准确（固定锚定日期）', () => {
    const ref = new Date(2026, 11, 15) // 2026-12-15
    expect(rangePresetOf('thisMonth', ref)).toEqual({ start: '2026-12-01', end: '2026-12-31' })
    expect(rangePresetOf('lastMonth', ref)).toEqual({ start: '2026-11-01', end: '2026-11-30' })
    expect(rangePresetOf('last7', ref)).toEqual({ start: '2026-12-09', end: '2026-12-15' })
    expect(rangePresetOf('last30', ref)).toEqual({ start: '2026-11-16', end: '2026-12-15' })
    expect(rangePresetOf('thisQuarter', ref)).toEqual({ start: '2026-10-01', end: '2026-12-31' })
    expect(rangePresetOf('thisYear', ref)).toEqual({ start: '2026-01-01', end: '2026-12-31' })
  })

  it('defaultPlaceholderOf 提供语义化中文占位符', () => {
    expect(defaultPlaceholderOf('date')).toBe('选择日期')
    expect(defaultPlaceholderOf('month')).toBe('选择月份')
    expect(defaultPlaceholderOf('datetime')).toBe('选择日期时间')
    expect(defaultPlaceholderOf('time')).toBe('选择时间')
    expect(defaultPlaceholderOf('year')).toBe('选择年份')
  })
})
