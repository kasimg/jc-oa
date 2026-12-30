// 考勤侧下拉 ❌ 清空刀 (2026-11-13 同族第 2 批): 5 个考勤/假期弹窗的 `Number(v)` 回写把空串变成 0 —
// 下拉回显假值 "0", 保存时静默提交 0 而不是被必填拦。修法同已修 6 处: numOrNull 回写 / 字段放宽
// number | null / 回显 `String(field ?? '')`; 必填归数据层薄预检 (组件本体不动)。
// 另钉 filters 迁移保真: data/filters/* 的 {v,t} 与迁移前消费点的词面/码值一字不差 (表驱动)。
import { beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/api/http', () => ({
  get: vi.fn(),
  post: vi.fn(),
  fetchBlob: vi.fn(),
}))

import { get, post } from '@/api/http'
import { recordAttendancePunch, saveAttendanceBalance } from '@/data/attendance'
import { adjustLeaveBalance, saveLeaveSchema, type BalanceAdjustInput } from '@/data/leave'
import type { LeaveSchemaForm } from '@/data/leave'
import {
  attendanceAdjustActionOpts, attendanceAdjustValueOpts, attendanceCardWayOpts, attendanceDailyStatusOpts,
  attendanceEnabledOpts, attendanceExpiryModeOpts, attendanceGroupTypeOpts,
  attendanceLeaveUnitOpts, attendanceMonthOpts, attendancePunchTypeOpts, attendanceRunWeeksOpts,
  attendanceSpecialDayTypeOpts, attendanceStageNoOpts, holidayTypeOpts,
} from '@/data/filters/attendance'
import { payrollItemCategoryOpts, payrollItemCreatableKindOpts } from '@/data/filters/payroll'

const getMock = vi.mocked(get)
const postMock = vi.mocked(post)
const ok = <T,>(data: T): { code: string, message: string, data: T } => ({ code: 'OK', message: 'ok', data })

beforeEach(() => {
  getMock.mockReset()
  postMock.mockReset()
  postMock.mockResolvedValue(ok({ id: '9' }))
  getMock.mockResolvedValue(ok({ rows: { rows: [], total: 0, page: 1, size: 20 } }))
})

const baseAdjust: BalanceAdjustInput = {
  employeeId: 'e1', leaveType: 5, statYear: '2026', action: 1, days: 1, remark: '测试',
}

const baseSchema: LeaveSchemaForm = {
  id: '', leaveType: 5, name: '年假标准', expiryMode: 1, autoGrant: false,
tiers: [{ minYears: 0, days: 5 }], employeeIds: [], startDate: '', endDate: '', yearDays: [],
  priority: 100, enabled: true, deptIds: [], userIds: [], roleIds: [],
}

describe('recordAttendancePunch: 下拉清空 (null) 的必填两件在数据层拦, 不落请求', () => {
  it('punchType = null → reject「打卡类型为必填」且 post 未调用', async () => {
    await expect(recordAttendancePunch({ employeeId: 'e1', punchType: null, punchedAt: '', stageNo: 1 }))
      .rejects.toThrow('打卡类型为必填')
    expect(postMock).not.toHaveBeenCalled()
  })

  it('stageNo = null → reject「班段须为 1~3 的整数」且 post 未调用', async () => {
    await expect(recordAttendancePunch({ employeeId: 'e1', punchType: 1, punchedAt: '', stageNo: null }))
      .rejects.toThrow('班段须为 1~3 的整数')
    expect(postMock).not.toHaveBeenCalled()
  })

  it('两件都填 → 正常保存, post 恰一次且载荷带回码值', async () => {
    await recordAttendancePunch({ employeeId: 'e1', punchType: 2, punchedAt: '', stageNo: 2 })
    expect(postMock).toHaveBeenCalledTimes(1)
    const call = postMock.mock.calls[0] as unknown as [string, Record<string, unknown>]
    expect(call[0]).toBe('/attendance/punch/record')
    expect(call[1].punchType).toBe(2)
    expect(call[1].stageNo).toBe(2)
  })
})

describe('saveAttendanceBalance: 假种清空 (null) 在数据层拦, 不落请求', () => {
  it('leaveType = null → reject「请选择假种」且 post 未调用', async () => {
    await expect(saveAttendanceBalance({
      id: '', employeeId: 'e1', leaveType: null, year: '2026', grantedDays: 5, remark: '',
    })).rejects.toThrow('请选择假种')
    expect(postMock).not.toHaveBeenCalled()
  })

  it('leaveType 有值 → 正常保存, post 恰一次', async () => {
    await saveAttendanceBalance({ id: '', employeeId: 'e1', leaveType: 5, year: '2026', grantedDays: 5, remark: '' })
    expect(postMock).toHaveBeenCalledTimes(1)
    const call = postMock.mock.calls[0] as unknown as [string, Record<string, unknown>]
    expect(call[1].leaveType).toBe(5)
  })
})

describe('adjustLeaveBalance: 调整动作清空 (null) 在数据层拦, 不落请求', () => {
  it('action = null → reject「请选择调整动作」且 post 未调用', async () => {
    await expect(adjustLeaveBalance({ ...baseAdjust, action: null })).rejects.toThrow('请选择调整动作')
    expect(postMock).not.toHaveBeenCalled()
  })

  it('员工/假种/动作齐 → 正常保存 (Void 端点 data=null 不抛错), post 恰一次', async () => {
    postMock.mockResolvedValueOnce(ok<null>(null)) // 后端 ApiResult<Void> data 为 null, 判码走 unwrapVoid
    await adjustLeaveBalance({ ...baseAdjust, action: 2, days: 2 })
    expect(postMock).toHaveBeenCalledTimes(1)
    const call = postMock.mock.calls[0] as unknown as [string, Record<string, unknown>]
    expect(call[1].action).toBe(2)
    expect(call[1].days).toBe(2)
  })
})

describe('saveLeaveSchema: 假种/有效期模式清空 (null) 在既有必填预检里拦, 不落请求', () => {
  it('leaveType = null → reject「假种为必填」且 post 未调用', async () => {
    await expect(saveLeaveSchema({ ...baseSchema, leaveType: null })).rejects.toThrow('假种为必填')
    expect(postMock).not.toHaveBeenCalled()
  })

  it('expiryMode = null → reject「有效期模式为必填」且 post 未调用', async () => {
    await expect(saveLeaveSchema({ ...baseSchema, expiryMode: null })).rejects.toThrow('有效期模式为必填')
    expect(postMock).not.toHaveBeenCalled()
  })

  it('两件都填 → 正常保存, post 恰一次', async () => {
    await saveLeaveSchema({ ...baseSchema, leaveType: 5, expiryMode: 2 })
    expect(postMock).toHaveBeenCalledTimes(1)
    const call = postMock.mock.calls[0] as unknown as [string, Record<string, unknown>]
    expect(call[1].leaveType).toBe(5)
    expect(call[1].expiryMode).toBe(2)
  })
})

// ──── filters 迁移保真 (2026-11-13 写死下拉迁 data/filters 刀): 词面与码值一字不差 ────

const opt = (v: string, t: string): { v: string, t: string } => ({ v, t })

describe('data/filters 迁移保真: 考勤各导出与迁移前消费点同值', () => {
  it.each([
    ['holidayTypeOpts', holidayTypeOpts, [opt('1', '休'), opt('2', '班')]],
    ['attendanceDailyStatusOpts', attendanceDailyStatusOpts, [
      opt('1', '正常'), opt('2', '迟到'), opt('3', '早退'), opt('4', '缺卡'), opt('5', '旷工'), opt('6', '请假'),
    ]],
    ['attendancePunchTypeOpts', attendancePunchTypeOpts, [opt('1', '上班'), opt('2', '下班')]],
    ['attendanceStageNoOpts', attendanceStageNoOpts, [opt('1', '一段'), opt('2', '二段'), opt('3', '三段')]],
    ['attendanceGroupTypeOpts', attendanceGroupTypeOpts, [
      opt('1', '固定班制'), opt('2', '排班班制'), opt('100', '弹性班制'), opt('98', '不打卡'),
    ]],
    ['attendanceSpecialDayTypeOpts', attendanceSpecialDayTypeOpts, [opt('1', '无需打卡'), opt('2', '需打卡')]],
    ['attendanceLeaveUnitOpts', attendanceLeaveUnitOpts, [opt('1', '天'), opt('2', '小时')]],
    ['attendanceExpiryModeOpts', attendanceExpiryModeOpts, [opt('1', '自然年'), opt('2', '入职日顺延'), opt('3', '起止日期')]],
    ['attendanceAdjustActionOpts', attendanceAdjustActionOpts, [
      opt('1', '发放'), opt('2', '扣减'), opt('3', '设为指定值'), opt('4', '清零'),
    ]],
    ['attendanceAdjustValueOpts', attendanceAdjustValueOpts, [
      opt('1', '出差'), opt('2', '外出'), opt('3', '免计正常'), opt('4', '缺勤'),
    ]],
    ['attendanceEnabledOpts', attendanceEnabledOpts, [opt('true', '启用'), opt('false', '停用')]],
    ['attendanceCardWayOpts', attendanceCardWayOpts, [
      opt('', '不使用'), opt('point', '地点打卡'), opt('wifi', 'WiFi打卡'),
    ]],
  ] as [string, { v: string, t: string }[], { v: string, t: string }[]][])(
    '%s 与迁移前词面/码值一致',
    (_name, actual, expected) => {
      expect(actual).toEqual(expected)
    },
  )

  it('attendanceMonthOpts: 1~12 月 (码值序号词面「N 月」)', () => {
    expect(attendanceMonthOpts).toHaveLength(12)
    expect(attendanceMonthOpts).toEqual(
      Array.from({ length: 12 }, (_, i) => opt(String(i + 1), `${i + 1} 月`)),
    )
  })

  it('attendanceRunWeeksOpts: 1~8 周 (码值序号词面「N 周」)', () => {
    expect(attendanceRunWeeksOpts).toEqual(
      Array.from({ length: 8 }, (_, i) => opt(String(i + 1), `${i + 1} 周`)),
    )
  })
})

describe('data/filters 迁移保真: 薪酬项目类别 / 计算类型 (自建可选档)', () => {
  it('payrollItemCategoryOpts 与 ITEM_CATEGORY_OPTIONS 同值', () => {
    expect(payrollItemCategoryOpts).toEqual([opt('1', '应发'), opt('2', '扣项')])
  })

  it('payrollItemCreatableKindOpts 只含自建可选类型 (个税 3 不进下拉)', () => {
    expect(payrollItemCreatableKindOpts.map((o) => o.v)).toEqual([
      '1', '4', '5', '6', '7', '8', '9', '10', '11', '12', '13', '14', '15', '16',
    ])
    const notCreatable = payrollItemCreatableKindOpts.filter((o) => o.v === '3')
    expect(notCreatable).toEqual([])
    // 词面仍与 CALC_KINDS 单源同名 (抽查首项固定值)
    expect(payrollItemCreatableKindOpts[0]).toEqual(opt('1', '固定值'))
  })
})
