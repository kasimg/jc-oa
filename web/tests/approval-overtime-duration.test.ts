// 加班时长纯函数 (计划档 §3.1 #5) + 加班字段能力镜像钉测 (服务端枚举单源同步) + ext 拼装。
// #6「倒挂后端拒」由 server AttendanceLeaveOvertimeRuleFlowTest.overtimeTimeInvalidRejected 钉
// (既有 APR-1107 零改动重钉)。口径: 同日开始/结束时刻直差折算小时 1 位小数 (加班恒单日),
// 两端齐才出值否则「—」; 表内预估试算, 批准后实发补偿时长仍按打卡口径。
import { describe, expect, it } from 'vitest'
import { overtimeCrossDay, overtimeDurationHours, overtimeExtJson } from '@/data/approval'
import { outingDurationText } from '@/data/approval'
import { APPROVAL_COMPONENT_FIELDS } from '@/data/approvalComponents'

describe('加班时长 overtimeDurationHours', () => {
  it.each([
    ['18:00', '21:00', 3, '3.0 小时'],
    ['18:00', '20:30', 2.5, '2.5 小时'],
  ])('%s ~ %s → %s 小时', (st, et, hours, text) => {
    const value = overtimeDurationHours(st, et)
    expect(value).toBe(hours)
    expect(outingDurationText(value)).toBe(text)
  })

  it('缺时刻 / 倒挂 / 零时长 = null → 「—」(后端 APR-1107 拒倒挂)', () => {
    expect(overtimeDurationHours('', '21:00')).toBeNull()
    expect(overtimeDurationHours('18:00', '')).toBeNull()
    expect(overtimeDurationHours('21:00', '18:00')).toBeNull()
    expect(overtimeDurationHours('18:00', '18:00')).toBeNull()
    expect(outingDurationText(null)).toBe('—')
  })

  it('加班 ext: 时刻选填, 空折空串; 成对性与值域交后端既有 APR-1107 原句', () => {
    expect(overtimeExtJson('18:00', '21:00')).toBe('{"startTime":"18:00","endTime":"21:00"}')
    expect(overtimeExtJson('', '')).toBe('')
    expect(overtimeExtJson('18:00', '')).toBe('{"startTime":"18:00"}')
  })

  it('跨天判据 (T3 加班限当天): 起止不同日 true, 同日/缺日 false (后端 APR-1108 同口径)', () => {
    expect(overtimeCrossDay('2026-11-25', '2026-11-26')).toBe(true)
    expect(overtimeCrossDay('2026-11-25', '2026-11-25')).toBe(false)
    expect(overtimeCrossDay('2026-11-25', '')).toBe(false)
    expect(overtimeCrossDay('', '')).toBe(false)
  })
})

describe('加班字段能力镜像三栏 (APPROVAL_COMPONENT_FIELDS.overtime 照服务端 ApprovalComponentEnum)', () => {
  it('字段恰三条: 开始/结束时间 (必填锁死) + 加班时长 input=false, 时刻条目已移除', () => {
    expect(APPROVAL_COMPONENT_FIELDS.overtime).toEqual([
      { key: 'startDate', name: '开始时间', renameable: false, requiredLocked: true, input: true },
      { key: 'endDate', name: '结束时间', renameable: false, requiredLocked: true, input: true },
      { key: 'duration', name: '加班时长', renameable: false, requiredLocked: false, input: false },
    ])
  })
})
