// 考勤月报批量下发 (2026-11-13 切片 4; V292 第二刀按组收窄): notifyAttendanceMonthly 第四参 groupId
// (当前选中考勤组, 必填), 第五参 employeeIds — 不传/空数组 = 组内全员 (载荷不落键), 传名单 = 组内只发勾中人
// (收敛为后端 List<Long>); 前端先拦 500 人上限 (与后端 @Size 同句); 动作码透传后端 AttendanceConstants.NOTIFY_ACTION_*。
import { beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/api/http', () => ({
  get: vi.fn(),
  post: vi.fn(),
  fetchBlob: vi.fn(),
}))

import { post } from '@/api/http'
import { NOTIFY_ACTION, notifyAttendanceMonthly } from '@/data/attendanceMonthly'

const postMock = vi.mocked(post)
const ok = <T,>(data: T): { code: string, message: string, data: T } => ({ code: 'OK', message: 'ok', data })

beforeEach(() => {
  postMock.mockReset()
  postMock.mockResolvedValue(ok(3))
})

const bodyOf = (i = 0): Record<string, unknown> =>
  (postMock.mock.calls[i] as unknown as [string, Record<string, unknown>])[1]

describe('notifyAttendanceMonthly: 组收窄 + 名单参数 (不传/空 = 组内全员, 传 = 只发勾中人)', () => {
  it('不传名单 → 载荷带 groupId 且不含 employeeIds (当前组全员)', async () => {
    await notifyAttendanceMonthly('2026', '8', NOTIFY_ACTION.send, '7')
    expect(postMock).toHaveBeenCalledTimes(1)
    expect(bodyOf().groupId).toBe('7')
    expect(bodyOf()).not.toHaveProperty('employeeIds')
  })

  it('未选考勤组 → reject「下发须先选择考勤组」且不发请求', async () => {
    await expect(notifyAttendanceMonthly('2026', '8', NOTIFY_ACTION.send, ''))
      .rejects.toThrow('下发须先选择考勤组')
    expect(postMock).not.toHaveBeenCalled()
  })

  it('传空数组 → 同组内全量语义, 载荷不含 employeeIds', async () => {
    await notifyAttendanceMonthly('2026', '8', NOTIFY_ACTION.send, '7', [])
    expect(bodyOf()).not.toHaveProperty('employeeIds')
  })

  it('传勾中名单 → employeeIds 恰为 number 数组 (后端 List<Long>)', async () => {
    await notifyAttendanceMonthly('2026', '8', NOTIFY_ACTION.send, '7', ['12', '15'])
    expect(bodyOf().employeeIds).toEqual([12, 15])
    expect((bodyOf().employeeIds as unknown[]).every((n) => typeof n === 'number')).toBe(true)
  })

  it('501 人 → reject「名单至多 500 人」且不发请求', async () => {
    const ids = Array.from({ length: 501 }, (_, i) => String(i + 1))
    await expect(notifyAttendanceMonthly('2026', '8', NOTIFY_ACTION.send, '7', ids))
      .rejects.toThrow('名单至多 500 人')
    expect(postMock).not.toHaveBeenCalled()
  })

  it('动作码透传: 发送 = 1 / 提醒 = 2 (AttendanceConstants.NOTIFY_ACTION_SEND/REMIND)', async () => {
    expect(NOTIFY_ACTION).toEqual({ send: 1, remind: 2 })
    await notifyAttendanceMonthly('2026', '8', NOTIFY_ACTION.send, '7', ['12'])
    expect(bodyOf().action).toBe(1)
    await notifyAttendanceMonthly('2026', '8', NOTIFY_ACTION.remind, '7', ['12'])
    expect(bodyOf(1).action).toBe(2)
  })
})
