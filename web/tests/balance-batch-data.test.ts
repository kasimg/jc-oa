// 假期余额多选员工批量写数据层钉 (2026-12-25):
// saveAttendanceBalances -> POST /attendance/leave-balance/save-batch (员工 id 去重去空);
// adjustLeaveBalances -> POST /attendance/leave-balance/adjust-batch (公共字段校验与单笔同口径)。
import { beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/api/http', () => ({
  get: vi.fn(),
  post: vi.fn(),
  fetchBlob: vi.fn(),
}))

import { get, post } from '@/api/http'
import { saveAttendanceBalances } from '@/data/attendanceBalanceBatch'
import { adjustLeaveBalances, type BalanceAdjustBatchInput } from '@/data/leave'

const getMock = vi.mocked(get)
const postMock = vi.mocked(post)
const ok = <T,>(data: T): { code: string, message: string, data: T } => ({ code: 'OK', message: 'ok', data })

beforeEach(() => {
  getMock.mockReset()
  postMock.mockReset()
  postMock.mockResolvedValue(ok(null))
  getMock.mockResolvedValue(ok({ rows: { rows: [] } }))
})

describe('saveAttendanceBalances: 多选员工批量分配额度', () => {
  it('POST /leave-balance/save-batch, 员工 id 去重去空并带公共字段', async () => {
    await saveAttendanceBalances({
      employeeIds: ['e1', 'e2', ' e1 ', ''], leaveType: 5, year: '2026',
      grantedDays: 5, remark: '批量分配',
    })
    expect(postMock).toHaveBeenCalledTimes(1)
    const call = postMock.mock.calls[0] as unknown as [string, Record<string, unknown>]
    expect(call[0]).toBe('/attendance/leave-balance/save-batch')
    expect(call[1]).toEqual({
      employeeIds: ['e1', 'e2'], leaveType: 5, year: '2026', grantedDays: 5, remark: '批量分配',
    })
  })

  it('未选员工/假种清空/年空/天数越界在数据层拦, 不落请求', async () => {
    const base = { employeeIds: ['e1'], leaveType: 5 as number | null, year: '2026', grantedDays: 5, remark: '' }
    await expect(saveAttendanceBalances({ ...base, employeeIds: [] })).rejects.toThrow('请选择员工')
    await expect(saveAttendanceBalances({ ...base, leaveType: null })).rejects.toThrow('请选择假种')
    await expect(saveAttendanceBalances({ ...base, year: ' ' })).rejects.toThrow('年份为必填')
    await expect(saveAttendanceBalances({ ...base, grantedDays: 400 })).rejects.toThrow('授予天数须为 0~366')
    expect(postMock).not.toHaveBeenCalled()
  })
})

describe('adjustLeaveBalances: 多选员工批量手动调整', () => {
  const base: BalanceAdjustBatchInput = {
    employeeIds: ['e1', ' e2 ', 'e1'], leaveType: 5, statYear: '2026',
    action: 1, days: 2, remark: '批量发放',
  }

  it('POST /leave-balance/adjust-batch, 员工 id 去重去空; 清零天数归 0', async () => {
    await adjustLeaveBalances(base)
    await adjustLeaveBalances({ ...base, action: 4, days: 9 })
    expect(postMock).toHaveBeenCalledTimes(2)
    const first = postMock.mock.calls[0] as unknown as [string, Record<string, unknown>]
    expect(first[0]).toBe('/attendance/leave-balance/adjust-batch')
    expect(first[1]).toEqual({
      employeeIds: ['e1', 'e2'], leaveType: 5, statYear: '2026',
      action: 1, days: 2, remark: '批量发放',
    })
    const second = postMock.mock.calls[1] as unknown as [string, Record<string, unknown>]
    expect(second[1]).toMatchObject({ action: 4, days: 0 })
  })

  it('未选员工/动作清空/原因空由调用方或数据层拦, 不落请求', async () => {
    await expect(adjustLeaveBalances({ ...base, employeeIds: [' '] })).rejects.toThrow('请选择员工')
    await expect(adjustLeaveBalances({ ...base, action: null })).rejects.toThrow('请选择调整动作')
    expect(postMock).not.toHaveBeenCalled()
  })
})