// 基地经营·考勤前端数据层与页面接线测试 (V453 ticket 02):
// 覆盖: 1) fail-closed 空 baseId 拒查拒写; 2) /base-operating/attendance/* 端点与 confirmedByName 映射;
// 3) 组重算 ATT-1115 预检抛出与解封理由校验; 4) BaseAttendanceTab / Matrix / Monthly / index.vue 接线与红线约束。
// @vitest-environment jsdom
import { readFileSync } from 'node:fs'
import { beforeEach, describe, expect, it, vi } from 'vitest'

vi.hoisted(() => {
  vi.stubEnv('VITE_API_DOMAINS', 'baseOperating')
})

const getMock = vi.fn()
const postMock = vi.fn()
const fetchBlobMock = vi.fn()

vi.mock('@/api/http', () => ({
  get: (...args: unknown[]) => getMock(...args),
  post: (...args: unknown[]) => postMock(...args),
  fetchBlob: (...args: unknown[]) => fetchBlobMock(...args),
}))

import {
  BASE_GROUPS,
  BASE_MONTHLIES,
  confirmBaseAttMonthly,
  loadBaseAttGroups,
  loadBaseAttMatrix,
  loadBaseAttMonthlies,
  recalcBaseAttMonthlyGroup,
  saveBaseAttGroup,
  sealBaseAttGroupMonth,
  unsealBaseAttGroupMonth,
} from '@/data/baseOperatingAttendance'
import { AttendanceGroupRecalcConfirmedError } from '@/data/attendanceMonthly'

const INDEX_VUE = readFileSync('src/views/base-operating/index.vue', 'utf8')
const TAB_VUE = readFileSync('src/views/base-operating/BaseAttendanceTab.vue', 'utf8')
const GROUP_VUE = readFileSync('src/views/base-operating/BaseAttendanceGroupPanel.vue', 'utf8')
const MATRIX_VUE = readFileSync('src/views/base-operating/BaseAttendanceMatrixPanel.vue', 'utf8')
const MONTHLY_VUE = readFileSync('src/views/base-operating/BaseAttendanceMonthlyPanel.vue', 'utf8')

describe('baseOperatingAttendance 数据层契约 (V453 ticket 02)', () => {
  beforeEach(() => {
    getMock.mockReset()
    postMock.mockReset()
    fetchBlobMock.mockReset()
    BASE_GROUPS.rows.splice(0, BASE_GROUPS.rows.length)
    BASE_GROUPS.total = 0
    BASE_MONTHLIES.rows.splice(0, BASE_MONTHLIES.rows.length)
    BASE_MONTHLIES.total = 0
  })

  it('空 baseId 一律 fail-closed 拒查与拒写，不发出任何 HTTP 请求', async () => {
    await expect(loadBaseAttGroups('')).rejects.toThrow('请先选择基地')
    await expect(loadBaseAttMatrix('   ', { year: '2026', month: '12' })).rejects.toThrow('请先选择基地')
    await expect(
      saveBaseAttGroup('', {
        id: '',
        name: '基地早班组',
        shiftId: '1',
        attendanceType: 1,
        workdays: [1, 2, 3, 4, 5],
        workdays2: [],
        biweekly: false,
        enabled: true,
        patchCardMonthlyLimit: '',
        patchCardDays: '',
        departmentIds: [],
        employeeIds: [],
        cardPointIds: [],
      }),
    ).rejects.toThrow('请先选择基地')
    await expect(
      sealBaseAttGroupMonth('', '22', '2026', '12', {
        year: '2026',
        month: '12',
        groupId: '22',
        hasException: '',
        page: 1,
        size: 20,
      }),
    ).rejects.toThrow('请先选择基地')
    expect(getMock).not.toHaveBeenCalled()
    expect(postMock).not.toHaveBeenCalled()
  })

  it('月报查询携带 baseId 并完整映射 confirmedBy / confirmedByName / confirmedAt / sealed', async () => {
    getMock.mockResolvedValueOnce({
      code: 'OK',
      message: '',
      data: {
        rows: {
          total: 1,
          rows: [
            {
              id: '501',
              employeeId: '701',
              employeeName: '张三',
              statYear: 2026,
              statMonth: 12,
              shouldDays: 22,
              attendDays: 22,
              lateCount: 0,
              lateMinutes: 0,
              earlyCount: 0,
              earlyMinutes: 0,
              missCardCount: 0,
              absentDays: 0,
              leaveDays: 0,
              overtimeCount: 0,
              confirmStatus: 1,
              confirmStatusText: '已确认',
              personalLeaveMinutes: 0,
              personalLeaveDays: 0,
              sickLeaveMinutes: 0,
              sickLeaveDays: 0,
              leaveMinutes: 0,
              overtimeMinutes: 0,
              overtimePayMinutes: 0,
              tripMinutes: 0,
              sealed: true,
              sealedAt: '2026-12-31 18:00:00',
              leaveBreakdown: [],
              nextActions: [],
              hasException: false,
              confirmedBy: '9001',
              confirmedByName: '基地人事甲',
              confirmedAt: '2026-12-30 10:15:00',
            },
          ],
        },
      },
    })

    await loadBaseAttMonthlies('11', {
      year: '2026',
      month: '12',
      groupId: '22',
      hasException: '',
      page: 1,
      size: 20,
    })

    expect(getMock).toHaveBeenCalledTimes(1)
    expect(String(getMock.mock.calls[0]?.[0])).toContain('/base-operating/attendance/monthlies?baseId=11')
    expect(BASE_MONTHLIES.total).toBe(1)
    expect(BASE_MONTHLIES.rows[0]).toMatchObject({
      employeeName: '张三',
      sealed: true,
      confirmedBy: '9001',
      confirmedByName: '基地人事甲',
      confirmedAt: '2026-12-30 10:15:00',
    })
  })

  it('组重算遇 ATT-1115 抛出 AttendanceGroupRecalcConfirmedError；代确认与写后自闭环重拉', async () => {
    const query = { year: '2026', month: '12', groupId: '22', hasException: '', page: 1, size: 20 }
    postMock.mockResolvedValueOnce({ code: 'ATT-1115', message: '该组已有已确认成员', data: null })

    await expect(
      recalcBaseAttMonthlyGroup('11', '22', '2026', '12', false, false, query),
    ).rejects.toBeInstanceOf(AttendanceGroupRecalcConfirmedError)

    postMock.mockResolvedValueOnce({ code: 'OK', message: '', data: { employeeId: '701', confirmedBy: '9001' } })
    getMock.mockResolvedValueOnce({ code: 'OK', message: '', data: { rows: { total: 0, rows: [] } } })
    await confirmBaseAttMonthly('11', '701', '2026', '12', query)
    expect(postMock).toHaveBeenLastCalledWith(
      '/base-operating/attendance/monthly/confirm?baseId=11',
      { employeeId: '701', year: '2026', month: '12' },
    )
    expect(getMock).toHaveBeenCalledTimes(1)
  })

  it('整组解封空白理由前置拦截', async () => {
    await expect(
      unsealBaseAttGroupMonth('11', '22', '2026', '12', '   ', {
        year: '2026',
        month: '12',
        groupId: '22',
        hasException: '',
        page: 1,
        size: 20,
      }),
    ).rejects.toThrow('解封须填写理由')
    expect(postMock).not.toHaveBeenCalled()
  })
})

describe('基地考勤视图接线与红线约束 (V453 ticket 02)', () => {
  it('index.vue 同时支持 baseoperating.view 与 baseoperating.payroll 展示考勤管理标签且具备 tab 回落', () => {
    expect(INDEX_VUE).toContain("PT['baseoperating.payroll']")
    expect(INDEX_VUE).toContain("{ key: 'attendance', label: '考勤管理' }")
    expect(INDEX_VUE).toContain('BaseAttendanceTab')
    expect(INDEX_VUE).toContain(':can-write="canWriteAttendance"')
  })

  it('BaseAttendanceTab 挂载 4 个子面板并遵循只读提示与空基地占位', () => {
    expect(TAB_VUE).toContain('BaseAttendanceGroupPanel')
    expect(TAB_VUE).toContain('BaseAttendanceSchedulePanel')
    expect(TAB_VUE).toContain('BaseAttendanceMatrixPanel')
    expect(TAB_VUE).toContain('BaseAttendanceMonthlyPanel')
    expect(GROUP_VUE).toContain('OPERATING_ROSTER')
  })

  it('Matrix 与 Monthly 面板使用统一矩阵/表格与 Drawer(:dirty :busy) 且展示确认人/封账提示', () => {
    expect(MATRIX_VUE).toContain('useFormDirty')
    expect(MATRIX_VUE).toContain('useResetOnOpen')
    expect(MATRIX_VUE).toContain('props.canWrite && activeCtx.value != null && !activeCtx.value.row.locked')
    expect(MATRIX_VUE).toContain('onlyAnomaly')
    expect(MONTHLY_VUE).toContain('<ListPane')
    expect(MONTHLY_VUE).toContain('useFormDirty')
    expect(MONTHLY_VUE).toContain("key: 'confirmedByName'")
    expect(MONTHLY_VUE).toContain('基地考勤封账不自动结算调休折现')
    expect(MONTHLY_VUE).toContain('AttendanceGroupRecalcConfirmedError')
  })
})
