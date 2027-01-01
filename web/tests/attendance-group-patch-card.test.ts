// 考勤组弹窗补卡两字段数据面 (计划档 §3.1 T12 可纯测部分 + D44):
// ① 组行回显: patchCardMonthlyLimit/patchCardDays 空 = null, 0 是有效值 (0 = 不限 / 0 = 仅当天);
// ② 保存请求: 留空不传 (跟全局), '0' 原样传 0, 负数前端预拦 (后端 ATT-1103 同口径)。
// V304 补卡时限刀: 天窗口空值语义从「不限制」改「跟全局补卡时限默认 7」, 值形态与本测断言不变。
// mock @/api/http 直测 data 层 (照 approval-patch-card-submit 同族形态)。
import { beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/api/http', () => ({
  get: vi.fn(),
  post: vi.fn(),
}))

import { get, post } from '@/api/http'
import {
  ATT_GROUPS, loadAttendanceGroups, saveAttendanceGroup, type AttendanceGroupForm,
} from '@/data/attendance'

const getMock = vi.mocked(get)
const postMock = vi.mocked(post)
const ok = <T,>(data: T): { code: string, message: string, data: T } => ({ code: 'OK', message: 'ok', data })

function stubGet(): void {
  getMock.mockImplementation(() => Promise.resolve(ok({
    rows: {
      rows: [
        {
          id: '1', name: '总部行政班', attendanceType: 1, shiftId: '5',
          workdays: [1, 2, 3, 4, 5], biweekly: false, enabled: true, memberCount: 3,
          patchCardMonthlyLimit: 0, patchCardDays: 3,
          scopeDepartmentIds: [], scopeEmployeeIds: [], createdAt: '2026-11-01 09:00:00',
        },
        {
          id: '2', name: '排班组', attendanceType: 2, shiftId: '5',
          workdays: [1, 2, 3, 4, 5], biweekly: false, enabled: true, memberCount: 0,
          patchCardMonthlyLimit: null, patchCardDays: null,
          selfShiftIds: ['5', '6'],
          scopeDepartmentIds: [], scopeEmployeeIds: [], createdAt: '2026-11-02 09:00:00',
        },
      ],
      total: 2, page: 1, size: 20,
    },
    hiddenColumns: {},
  })))
}

function form(over: Partial<AttendanceGroupForm> = {}): AttendanceGroupForm {
  return {
    id: '', name: '测试组', shiftId: '5', attendanceType: 1, workdays: [1, 2, 3, 4, 5],
    workdays2: [], biweekly: false, enabled: true,
    patchCardMonthlyLimit: '', patchCardDays: '',
    departmentIds: [], employeeIds: [], cardPointIds: [], selfShiftIds: [], ...over,
  }
}

/** 保存请求体 = post 第一调用实参第二键 */
function savedBody(): Record<string, unknown> {
  return postMock.mock.calls[0]![1] as Record<string, unknown>
}

beforeEach(() => {
  getMock.mockReset()
  postMock.mockReset()
  stubGet()
  postMock.mockImplementation(() => Promise.resolve(ok({})))
})

describe('考勤组行回显 (T12)', () => {
  it('patchCardMonthlyLimit/patchCardDays: 0 保留, 空折 null (0 = 不限 / 仅当天, 空 = 跟全局)', async () => {
    await loadAttendanceGroups({ keyword: '', enabled: '', page: 1, size: 20 })
    expect(ATT_GROUPS.rows[0]!.patchCardMonthlyLimit).toBe(0)
    expect(ATT_GROUPS.rows[0]!.patchCardDays).toBe(3)
    expect(ATT_GROUPS.rows[1]!.patchCardMonthlyLimit).toBeNull()
    expect(ATT_GROUPS.rows[1]!.patchCardDays).toBeNull()
  })

  it('selfShiftIds 回显与保存: 空 = 全部工作班, 非空原样回传', async () => {
    await loadAttendanceGroups({ keyword: '', enabled: '', page: 1, size: 20 })
    expect(ATT_GROUPS.rows[0]!.selfShiftIds).toEqual([])
    expect(ATT_GROUPS.rows[1]!.selfShiftIds).toEqual(['5', '6'])
    await saveAttendanceGroup(form({ attendanceType: 2, selfShiftIds: ['5'] }))
    expect(savedBody().selfShiftIds).toEqual(['5'])
  })
})

describe('考勤组保存补卡两字段 (T12/D44)', () => {
  it('留空 = 不传 (跟全局 5 次 / 全局补卡时限)', async () => {
    await saveAttendanceGroup(form())
    const body = savedBody()
    expect(body.patchCardMonthlyLimit).toBeUndefined()
    expect(body.patchCardDays).toBeUndefined()
  })

  it("'0' / '3' 原样传整数: 0 = 不限, 0 = 仅当天", async () => {
    await saveAttendanceGroup(form({ patchCardMonthlyLimit: '0', patchCardDays: '0' }))
    expect(savedBody().patchCardMonthlyLimit).toBe(0)
    expect(savedBody().patchCardDays).toBe(0)

    postMock.mockClear()
    await saveAttendanceGroup(form({ patchCardMonthlyLimit: '5', patchCardDays: '7' }))
    expect(savedBody().patchCardMonthlyLimit).toBe(5)
    expect(savedBody().patchCardDays).toBe(7)
  })

  it('负数/非整数前端预拦 (后端 ATT-1093)', async () => {
    await expect(saveAttendanceGroup(form({ patchCardMonthlyLimit: '-1' })))
      .rejects.toThrow('每月补卡次数须为不小于 0 的整数')
    await expect(saveAttendanceGroup(form({ patchCardDays: '1.5' })))
      .rejects.toThrow('可补最近几天须为不小于 0 的整数')
    expect(postMock).not.toHaveBeenCalled()
  })

  it('number 输入框原值 (D1): 0/3 原样传, 负数/小数预定拦, undefined 不传', async () => {
    await saveAttendanceGroup(form({ patchCardMonthlyLimit: 0, patchCardDays: 3 }))
    expect(savedBody().patchCardMonthlyLimit).toBe(0)
    expect(savedBody().patchCardDays).toBe(3)

    postMock.mockClear()
    await expect(saveAttendanceGroup(form({ patchCardMonthlyLimit: -1 })))
      .rejects.toThrow('每月补卡次数须为不小于 0 的整数')
    await expect(saveAttendanceGroup(form({ patchCardDays: 1.5 })))
      .rejects.toThrow('可补最近几天须为不小于 0 的整数')
    expect(postMock).not.toHaveBeenCalled()

    await saveAttendanceGroup(form({ patchCardMonthlyLimit: undefined }))
    expect(savedBody().patchCardMonthlyLimit).toBeUndefined()
    expect(savedBody().patchCardDays).toBeUndefined()
  })
})