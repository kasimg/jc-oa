// 外出时长纯函数 (计划档 §3.1 #1-#3 表驱动) + 公出/出差字段能力镜像钉测 (服务端枚举单源同步)。
// #4「倒挂后端拒」由 server ApprovalOutingFormFlowTest.outingTimePairGate 钉 (APR-1137)。
// 口径: 两端时刻完整直差折算小时 1 位小数 (跨天照算), 两端齐才出值否则「—」;
// 分钟数服务端算好落 ext.durationMinutes (D39), 发起页试算仅展示。
import { describe, expect, it } from 'vitest'
import { outingDurationHours, outingDurationText } from '@/data/approval'
import { APPROVAL_COMPONENT_FIELDS } from '@/data/approvalComponents'

describe('外出时长 outingDurationHours', () => {
  it.each([
    ['2026-11-20', '09:00', '2026-11-20', '17:30', 8.5, '8.5 小时'],
    ['2026-11-20', '09:00', '2026-11-21', '12:00', 27, '27.0 小时'],
    ['2026-11-25', '14:00', '2026-11-25', '14:25', 0.4, '0.4 小时'],
  ])('%s %s ~ %s %s → %s 小时', (sd, st, ed, et, hours, text) => {
    const value = outingDurationHours(sd, st, ed, et)
    expect(value).toBe(hours)
    expect(outingDurationText(value)).toBe(text)
  })

  it('缺时刻 / 同日倒挂 = null → 「—」(后端 APR-1137 拒倒挂)', () => {
    expect(outingDurationHours('2026-11-20', '', '2026-11-20', '17:30')).toBeNull()
    expect(outingDurationHours('2026-11-20', '09:00', '2026-11-20', '')).toBeNull()
    expect(outingDurationHours('', '09:00', '', '17:30')).toBeNull()
    expect(outingDurationHours('2026-11-20', '17:30', '2026-11-20', '09:00')).toBeNull()
    expect(outingDurationText(null)).toBe('—')
  })
})

describe('外出字段能力镜像三栏 (APPROVAL_COMPONENT_FIELDS.outing 照服务端 ApprovalComponentEnum)', () => {
  it('字段恰三条: 开始/结束时间 (必填锁死) + 外出时长 input=false, 地点/时刻条目已移除', () => {
    expect(APPROVAL_COMPONENT_FIELDS.outing).toEqual([
      { key: 'startDate', name: '开始时间', renameable: false, requiredLocked: true, input: true },
      { key: 'endDate', name: '结束时间', renameable: false, requiredLocked: true, input: true },
      { key: 'duration', name: '外出时长', renameable: false, requiredLocked: false, input: false },
    ])
  })
})

describe('出差字段能力镜像三栏 (APPROVAL_COMPONENT_FIELDS.trip 照服务端 ApprovalComponentEnum)', () => {
  it('字段恰三条: 开始/结束时间 (必填锁死) + 外出时长, 地点/时刻条目已移除', () => {
    expect(APPROVAL_COMPONENT_FIELDS.trip).toEqual([
      { key: 'startDate', name: '开始时间', renameable: false, requiredLocked: true, input: true },
      { key: 'endDate', name: '结束时间', renameable: false, requiredLocked: true, input: true },
      { key: 'duration', name: '外出时长', renameable: false, requiredLocked: false, input: false },
    ])
  })
})