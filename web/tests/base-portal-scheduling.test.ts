import { describe, expect, it } from 'vitest'
import {
  SHIFT_DEFS,
  WEEK_TEMPLATES,
  applyScheduleCellChange,
  applyWeeklyTemplateForMonth,
  buildSchedulingColumns,
  buildSchedulingRows,
  canEditSchedule,
  computeScheduleMonthSummary,
  getMonthDays,
  shiftMonthKey,
  type ScheduleEntry,
  type ScheduleMember,
} from '../base-portal/src/views/scheduling/schedulingModel'

const MEMBERS: ScheduleMember[] = [
  { userId: '101', empName: '张三', empNo: 'E001', deptName: '标注一组' },
  { userId: '102', empName: '李四', empNo: 'E002', deptName: '标注二组' },
]

describe('基地门户排班管理矩阵模型（06 号工单）', () => {
  it('按通用月份生成 执行人 × 当月天数 公共网格列并包含首尾粘性冻结列', () => {
    const daysFeb2024 = getMonthDays('2024-02')
    expect(daysFeb2024).toHaveLength(29)
    expect(daysFeb2024[0]?.date).toBe('2024-02-01')
    expect(daysFeb2024[28]?.date).toBe('2024-02-29')

    const cols = buildSchedulingColumns('2026-12')
    expect(cols[0]?.sticky).toBe('left')
    expect(cols[0]?.key).toBe('empName')
    // 1 名首列 + 31 天 + 2 个汇总列
    expect(cols).toHaveLength(1 + 31 + 2)
    expect(cols[cols.length - 1]?.sticky).toBe('right')
    expect(cols[cols.length - 1]?.key).toBe('plannedHours')
    expect(cols[cols.length - 1]?.sumTotal).toBe(true)

    expect(shiftMonthKey('2026-12', 1)).toBe('2027-01')
    expect(shiftMonthKey('2026-01', -1)).toBe('2025-12')
  })

  it('一键铺排本月支持标准双休、单休轮值、早晚轮班三种周模板', () => {
    expect(WEEK_TEMPLATES.map((t) => t.key)).toEqual(['std', 'single', 'shift'])

    const stdEntries = applyWeeklyTemplateForMonth(MEMBERS, '2026-12', 'std')
    expect(stdEntries).toHaveLength(MEMBERS.length * 31)
    // 2026-12-01 是周二，应为白班；2026-12-05 是周六，应为放休；2026-12-06 是周日，应为放休
    expect(stdEntries.find((e) => e.userId === '101' && e.date === '2026-12-01')?.shiftCode).toBe('day')
    expect(stdEntries.find((e) => e.userId === '101' && e.date === '2026-12-05')?.shiftCode).toBe('rest')
    expect(stdEntries.find((e) => e.userId === '101' && e.date === '2026-12-06')?.shiftCode).toBe('rest')

    const singleEntries = applyWeeklyTemplateForMonth(MEMBERS, '2026-12', 'single')
    expect(singleEntries.find((e) => e.userId === '101' && e.date === '2026-12-05')?.shiftCode).toBe('day')
    expect(singleEntries.find((e) => e.userId === '101' && e.date === '2026-12-06')?.shiftCode).toBe('rest')

    const shiftEntries = applyWeeklyTemplateForMonth(MEMBERS, '2026-12', 'shift')
    // 2026-12-02 周三早班，2026-12-03 周四晚班，2026-12-06 周日放休
    expect(shiftEntries.find((e) => e.userId === '101' && e.date === '2026-12-02')?.shiftCode).toBe('early')
    expect(shiftEntries.find((e) => e.userId === '101' && e.date === '2026-12-03')?.shiftCode).toBe('late')
    expect(shiftEntries.find((e) => e.userId === '101' && e.date === '2026-12-06')?.shiftCode).toBe('rest')
  })

  it('单格调班可即时更新班次与月度出勤/工时汇总，已封账月份硬拦截', () => {
    const initial: ScheduleEntry[] = applyWeeklyTemplateForMonth(MEMBERS, '2026-12', 'std')
    const rowsBefore = buildSchedulingRows(MEMBERS, '2026-12', initial)
    const beforeHours = rowsBefore[0]!.plannedHours

    const updated = applyScheduleCellChange(initial, {
      userId: '101',
      date: '2026-12-01',
      shiftCode: 'rest',
      sealed: false,
    })
    const rowsAfter = buildSchedulingRows(MEMBERS, '2026-12', updated)
    expect(rowsAfter[0]!.cells['2026-12-01']).toBe('rest')
    expect(rowsAfter[0]!.plannedHours).toBe(beforeHours - SHIFT_DEFS.day.hours)

    const summary = computeScheduleMonthSummary(rowsAfter)
    expect(summary.memberCount).toBe(2)
    expect(summary.totalPlannedHours).toBe(rowsAfter[0]!.plannedHours + rowsAfter[1]!.plannedHours)

    expect(() =>
      applyScheduleCellChange(updated, {
        userId: '101',
        date: '2026-12-02',
        shiftCode: 'late',
        sealed: true,
      }),
    ).toThrow(/封账/)
  })

  it('权责硬拦截：仅基地负责人与总部兼管可编辑排班，任务负责人与普通员工无写权限', () => {
    expect(canEditSchedule('base_manager')).toBe(true)
    expect(canEditSchedule('hq_multi')).toBe(true)
    expect(canEditSchedule('task_leader')).toBe(false)
    expect(canEditSchedule('employee')).toBe(false)
  })
})
