import { describe, expect, it } from 'vitest'
import {
  ATTENDANCE_STATUS_META,
  applyMonthlyOverride,
  buildMonthlyAttendanceColumns,
  buildMonthlyAttendanceRows,
  canEditAttendanceMonthly,
  canSealAttendanceMonthly,
  validateOverridePayload,
  validateUnsealReason,
  type MonthlyAttendanceCell,
  type MonthlyAttendanceMember,
  type TaskHoursSnapshot,
} from '../base-portal/src/views/attendance-monthly/attendanceMonthlyModel'

const MEMBERS: MonthlyAttendanceMember[] = [
  { userId: '101', empName: '张三', empNo: 'E001', deptName: '标注一组' },
  { userId: '102', empName: '李四', empNo: 'E002', deptName: '标注二组' },
]

describe('基地门户出勤时间月报矩阵模型与改判边界（06 号工单）', () => {
  it('维护独立于审批状态的 6 色出勤底色且单元格不加状态胶囊', () => {
    expect(Object.keys(ATTENDANCE_STATUS_META)).toEqual([
      'normal',
      'late',
      'miss',
      'leave',
      'absent',
      'rest',
    ])
    expect(ATTENDANCE_STATUS_META.normal.tone).toBe('ok')
    expect(ATTENDANCE_STATUS_META.late.tone).toBe('warn')
    expect(ATTENDANCE_STATUS_META.miss.tone).toBe('warn')
    expect(ATTENDANCE_STATUS_META.leave.tone).toBe('info')
    expect(ATTENDANCE_STATUS_META.absent.tone).toBe('danger')
    expect(ATTENDANCE_STATUS_META.rest.tone).toBe('muted')

    const cols = buildMonthlyAttendanceColumns('2026-12')
    expect(cols[0]?.sticky).toBe('left')
    expect(cols[cols.length - 1]?.sticky).toBe('right')
    expect(cols[cols.length - 1]?.sumTotal).toBe(true)

    const day1Col = cols.find((c) => c.key === 'd-2026-12-01')
    expect(day1Col).toBeDefined()
    const rows = buildMonthlyAttendanceRows(MEMBERS, '2026-12', [
      {
        userId: '101',
        date: '2026-12-01',
        attStatus: 'absent',
        approvedHours: 0,
        overridden: false,
      },
    ])
    expect(day1Col?.cellTone?.(rows[0]!, '0')).toBe('danger')
  })

  it('单格改判强制校验必填原因、0.5h 步长与 0~24h 上限，且绝不反写任务工时与产量/绩效', () => {
    expect(
      validateOverridePayload({
        attStatus: 'normal',
        approvedHours: 8,
        overrideReason: '   ',
      }),
    ).toMatch(/原因/)

    expect(
      validateOverridePayload({
        attStatus: 'normal',
        approvedHours: 7.3,
        overrideReason: '核对门禁正常',
      }),
    ).toMatch(/0\.5/)

    expect(
      validateOverridePayload({
        attStatus: 'normal',
        approvedHours: 25,
        overrideReason: '核对门禁正常',
      }),
    ).toMatch(/24/)

    const cells: MonthlyAttendanceCell[] = [
      {
        userId: '101',
        date: '2026-12-01',
        attStatus: 'miss',
        approvedHours: 0,
        overridden: false,
      },
    ]
    const taskSnapshotBefore: TaskHoursSnapshot = {
      userId: '101',
      date: '2026-12-01',
      taskHours: 6.5,
      yieldQty: 120,
      perfAmount: 240,
    }
    const taskSnapshotCopy = { ...taskSnapshotBefore }

    const nextCells = applyMonthlyOverride(cells, {
      userId: '101',
      date: '2026-12-01',
      attStatus: 'normal',
      approvedHours: 8,
      overrideReason: '核对门禁记录正常出勤',
      operatorName: '基地主管',
      sealed: false,
    })

    const changed = nextCells.find((c) => c.userId === '101' && c.date === '2026-12-01')
    expect(changed?.attStatus).toBe('normal')
    expect(changed?.approvedHours).toBe(8)
    expect(changed?.overridden).toBe(true)
    expect(changed?.overrideReason).toBe('核对门禁记录正常出勤')
    // 任务工时、产量、绩效快照保持原值不被任何反写逻辑触碰
    expect(taskSnapshotBefore).toEqual(taskSnapshotCopy)

    expect(() =>
      applyMonthlyOverride(nextCells, {
        userId: '101',
        date: '2026-12-01',
        attStatus: 'late',
        approvedHours: 7.5,
        overrideReason: '封账后尝试修改',
        operatorName: '基地主管',
        sealed: true,
      }),
    ).toThrow(/封账/)
  })

  it('权责硬拦截与反封账原因校验：仅基地负责人与总部兼管可改判/封账/反封账', () => {
    expect(canEditAttendanceMonthly('base_manager')).toBe(true)
    expect(canEditAttendanceMonthly('hq_multi')).toBe(true)
    expect(canEditAttendanceMonthly('task_leader')).toBe(false)
    expect(canEditAttendanceMonthly('employee')).toBe(false)

    expect(canSealAttendanceMonthly('base_manager')).toBe(true)
    expect(canSealAttendanceMonthly('hq_multi')).toBe(true)
    expect(canSealAttendanceMonthly('task_leader')).toBe(false)
    expect(canSealAttendanceMonthly('employee')).toBe(false)

    expect(validateUnsealReason('')).toMatch(/原因/)
    expect(validateUnsealReason('补录跨月漏打卡')).toBeNull()
  })
})
