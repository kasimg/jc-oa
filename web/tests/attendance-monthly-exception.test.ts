// 考勤月报异常判据单源 (任务计划 §三 A1–A3): 服务端下发 hasException (迟到/早退/缺卡/旷工任一 >0,
// 请假不计异常), 网页徽标只读后端字段, 旧「请假天数 > 0」判据不得复活。
// 形状照 attendance-monthly-b-display.test.ts 先例: 纯函数直测 + 源码文本断言, 不挂载组件。
import { describe, expect, it } from 'vitest'
import { readFileSync } from 'node:fs'
import { hasMonthlyException, type AttendanceMonthlyRow } from '@/data/attendance'

const DATA_ATT = readFileSync('src/data/attendance.ts', 'utf8')
const PANEL = readFileSync('src/components/AttendanceMonthlyPanel.vue', 'utf8')

function rowOf(patch: Partial<AttendanceMonthlyRow>): AttendanceMonthlyRow {
  return {
    id: '1', employeeId: '1', employeeName: '张三', statYear: 2026, statMonth: 12,
    shouldDays: 22, attendDays: 22, lateCount: 0, lateMinutes: 0, earlyCount: 0, earlyMinutes: 0,
    missCardCount: 0, absentDays: 0, leaveDays: 0, overtimeCount: 0, confirmStatus: 0,
    confirmStatusText: '未确认', personalLeaveMinutes: 0, personalLeaveDays: 0,
    sickLeaveMinutes: 0, sickLeaveDays: 0, leaveMinutes: 0, overtimeMinutes: 0,
    overtimePayMinutes: 0, tripMinutes: 0, sealed: false, sealedAt: null,
    leaveBreakdown: [], nextActions: [], hasException: false,
    ...patch,
  }
}

describe('A1 仅请假行: hasException=false, 徽标不显', () => {
  it('四项均为 0 且有请假天数 → 只读后端 hasException (false), 徽标条件不成立', () => {
    const row = rowOf({ leaveDays: 3, leaveMinutes: 480, personalLeaveDays: 3, hasException: false })
    expect(hasMonthlyException(row)).toBe(false)
    expect(PANEL).toContain('v-if="hasMonthlyException(row)"')
    expect(PANEL).toContain('含异常档')
  })
})

describe('A2 迟到>0 行: hasException=true, 徽标显', () => {
  it('后端下发 hasException=true → hasMonthlyException 为 true, 徽标条件成立', () => {
    const row = rowOf({ lateCount: 1, lateMinutes: 6, hasException: true })
    expect(hasMonthlyException(row)).toBe(true)
  })
})

describe('A3 网页不得用「请假天数 > 0」判异常 (旧逻辑)', () => {
  it('hasMonthlyException 只读 row.hasException, 不含 leaveDays 与四项重算', () => {
    const start = DATA_ATT.indexOf('export function hasMonthlyException')
    const body = DATA_ATT.slice(start, DATA_ATT.indexOf('}', start) + 1)
    expect(body).toContain('return row.hasException')
    expect(body).not.toContain('leaveDays')
    expect(body).not.toContain('lateCount')
    expect(body).not.toContain('absentDays')
  })

  it('请假天数再多也算无异常 (旧判据场景: 后端判 false 则前端恒 false)', () => {
    const row = rowOf({ leaveDays: 10, leaveMinutes: 4800, hasException: false })
    expect(hasMonthlyException(row)).toBe(false)
  })

  it('行解析吃后端 hasException, 旧响应缺键按 false 兜底', () => {
    expect(DATA_ATT).toContain('hasException: boolOr(r.hasException, false)')
    expect(DATA_ATT).toContain('hasException: boolean')
  })
})
