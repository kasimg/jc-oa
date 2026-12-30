// 薪资筛选联动刀 · 年/月候选收窄纯函数钉 (I2 测行为): 组空串 = 全库并集,
// 组/年收窄 = 该组该年有单的事实集合; 年降序新在前 / 月升序; 无匹配回空数组。
import { describe, expect, it } from 'vitest'
import { periodMonthOptions, periodYearOptions } from '@/data/payrollMonthly'
import type { PayrollMonthlyPeriod } from '@/data/payrollMonthly'

const PERIODS: PayrollMonthlyPeriod[] = [
  { groupId: 'a', year: 2026, month: 11 },
  { groupId: 'a', year: 2025, month: 12 },
  { groupId: 'b', year: 2024, month: 6 },
]

describe('periodYearOptions — 组 → 年收窄', () => {
  it('组空 = 全库并集, 去重降序 (新在前)', () => {
    expect(periodYearOptions(PERIODS, '')).toEqual(['2026', '2025', '2024'])
  })

  it('组 a = 只该组有单年份', () => {
    expect(periodYearOptions(PERIODS, 'a')).toEqual(['2026', '2025'])
  })

  it('组 b = 只该组有单年份', () => {
    expect(periodYearOptions(PERIODS, 'b')).toEqual(['2024'])
  })

  it('未知组回空数组', () => {
    expect(periodYearOptions(PERIODS, 'zzz')).toEqual([])
  })
})

describe('periodMonthOptions — 组 × 年 → 月收窄', () => {
  it('组 a + 年 2026 → 只该年月', () => {
    expect(periodMonthOptions(PERIODS, 'a', '2026')).toEqual(['11'])
  })

  it('组 a + 年空 → 该组全月份升序', () => {
    expect(periodMonthOptions(PERIODS, 'a', '')).toEqual(['11', '12'])
  })

  it('组空 + 年 2026 → 全库该年月', () => {
    expect(periodMonthOptions(PERIODS, '', '2026')).toEqual(['11'])
  })

  it('组空 + 年空 → 全库月份升序', () => {
    expect(periodMonthOptions(PERIODS, '', '')).toEqual(['6', '11', '12'])
  })

  it('无匹配回空数组', () => {
    expect(periodMonthOptions(PERIODS, 'a', '2024')).toEqual([])
  })
})