// 审批详情补显刀 (2026-11-07) — dateRangeText 半日档同步与 slotText 词面的纯函数钉:
// 请假详情「没有显示起始时间」的修法 = 有归因时段时区间统一缀词面 (列表/详情同一份拼法),
// 单日同档只出一次; 无归因 (旧单/非请假型) 输出与旧版逐字相同。
import { describe, expect, it } from 'vitest'
import { dateRangeText, slotText } from '@/data/approval'

const row = (startDate: string, endDate: string, startSlot: number | null, endSlot: number | null):
{ startDate: string, endDate: string, startSlot: number | null, endSlot: number | null } =>
  ({ startDate, endDate, startSlot, endSlot })

describe('slotText 半日档词面', () => {
  it('1 上午 / 2 下午 / null 全天', () => {
    expect(slotText(1)).toBe('上午')
    expect(slotText(2)).toBe('下午')
    expect(slotText(null)).toBe('全天')
  })
})

describe('dateRangeText 时段同步', () => {
  it('无归因 (槽位双 null) 输出与旧版逐字相同', () => {
    expect(dateRangeText(row('2026-11-05', '2026-11-06', null, null))).toBe('2026-11-05 ~ 2026-11-06')
    expect(dateRangeText(row('2026-11-05', '2026-11-05', null, null))).toBe('2026-11-05')
    expect(dateRangeText(row('', '', null, null))).toBe('—')
  })

  it('单日同档只出一次词面 (半天假)', () => {
    expect(dateRangeText(row('2026-11-05', '2026-11-05', 1, 1))).toBe('2026-11-05 (上午)')
    expect(dateRangeText(row('2026-11-05', '2026-11-05', 2, 2))).toBe('2026-11-05 (下午)')
  })

  it('跨天不同档: 起止各缀 (上午起下午止)', () => {
    expect(dateRangeText(row('2026-11-05', '2026-11-06', 1, 2))).toBe('2026-11-05 ~ 2026-11-06 (上午~下午)')
  })

  it('单侧归因: 缺的一侧折「全天」', () => {
    expect(dateRangeText(row('2026-11-05', '2026-11-05', 1, null))).toBe('2026-11-05 (上午~全天)')
  })
})
