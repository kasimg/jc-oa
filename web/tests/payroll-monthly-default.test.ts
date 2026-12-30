// 月度计薪默认筛选 (2026-11-29) · previousMonthOf 纯函数钉 (D13)
// 钉对使用者承诺的行为: 上月按日历算、1 月返回上一年 12 月、不修改传入 Date。
import { describe, expect, it } from 'vitest'
import { previousMonthOf } from '@/data/payrollMonthly'

describe('previousMonthOf — 上月日历归一', () => {
  it('常规月份: 上月', () => {
    expect(previousMonthOf(new Date(2026, 10, 29))).toEqual({ year: 2026, month: 10 })
    expect(previousMonthOf(new Date(2026, 2, 31))).toEqual({ year: 2026, month: 2 })
  })

  it('1 月跨年: 上一年 12 月', () => {
    expect(previousMonthOf(new Date(2026, 0, 15))).toEqual({ year: 2025, month: 12 })
    expect(previousMonthOf(new Date(2026, 0, 1))).toEqual({ year: 2025, month: 12 })
  })

  it('不修改传入 Date', () => {
    const d = new Date(2026, 0, 15)
    previousMonthOf(d)
    expect(d.getFullYear()).toBe(2026)
    expect(d.getMonth()).toBe(0)
  })
})