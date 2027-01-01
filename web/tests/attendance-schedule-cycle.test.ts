import { describe, expect, it } from 'vitest'
import {
  cycleDaysOf, cycleMonthOfDate, cycleRangeText,
} from '@/data/attendanceconfigVocab'

// 排班改造刀: 21~20 周期日期工具 (上月 21 日 ~ 本月 20 日, 标签=结束月)
describe('排班 21~20 周期日期工具', () => {
  it('月份标签 2026-12 对应 2026-11-21 ~ 2026-12-20 共 30 天', () => {
    const days = cycleDaysOf('2026-12')
    expect(days).toHaveLength(30)
    expect(days[0]).toBe('2026-11-21')
    expect(days[days.length - 1]).toBe('2026-12-20')
  })

  it('自然日归属标签: 20 日及前归本月, 21 日起归次月', () => {
    expect(cycleMonthOfDate('2026-12-20')).toBe('2026-12')
    expect(cycleMonthOfDate('2026-12-21')).toBe('2027-01')
    expect(cycleMonthOfDate('2026-11-21')).toBe('2026-12')
  })

  it('周期起止文案与日期轴首尾一致', () => {
    expect(cycleRangeText('2027-01')).toBe('2026-12-21 ~ 2027-01-20')
  })
})
