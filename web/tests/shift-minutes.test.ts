import { describe, expect, it } from 'vitest'
import { shiftSplitMinutes } from '@/biz/shift-minutes'

// V220 班次模型精简: 上午 = 上班起→午休起, 下午 = 午休止→下班止 (与后端 OaShiftMinutesUtils 同口径),
// 编辑页实时预览的派生钉 —— 「选上午折出下午段时长」之谜的前端侧防回潮。
describe('shiftSplitMinutes 上下午派生', () => {
  it('标准班 09:00~18:00 + 午休 12:00~13:30 → 上午 180 / 午休 90 / 下午 270', () => {
    expect(shiftSplitMinutes('09:00', '18:00', '12:00', '13:30')).toEqual({ am: 180, rest: 90, pm: 270 })
  })

  it('时刻缺/非法 → null (预览不出)', () => {
    expect(shiftSplitMinutes('09:00', '18:00', '', '13:30')).toBeNull()
    expect(shiftSplitMinutes('9点', '18:00', '12:00', '13:30')).toBeNull()
    expect(shiftSplitMinutes('09:00', '24:30', '12:00', '13:30')).toBeNull()
  })

  it('区间倒置或午休越界 → null (与保存闸 ATT-1005 同口径)', () => {
    expect(shiftSplitMinutes('18:00', '09:00', '12:00', '13:30')).toBeNull()
    expect(shiftSplitMinutes('09:00', '18:00', '13:30', '12:00')).toBeNull()
    expect(shiftSplitMinutes('09:00', '18:00', '17:00', '19:00')).toBeNull()
    expect(shiftSplitMinutes('09:00', '18:00', '08:00', '09:30')).toBeNull()
  })
})
