// 考勤组挂打卡点 (V298): saveAttendanceGroupCardPoints 走窄接口 group/card-points, 只传 id + 点集;
// 空集 = 跟随全局。回归守卫: 不得回传 departmentIds/employeeIds —— 曾经 group/save 全量回传
// 按 scope 快照差集物化, 快照不含 member/bind 挂入的人, 换打卡点会误摘成员。
import { beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/api/http', () => ({ get: vi.fn(), post: vi.fn(), fetchBlob: vi.fn() }))

import { get, post } from '@/api/http'
import { saveAttendanceGroupCardPoints, type AttendanceGroupRow } from '@/data/attendance'

const postMock = vi.mocked(post)
const getMock = vi.mocked(get)
const ok = (data: unknown): { code: string; message: string; data: unknown } => ({ code: 'OK', message: 'ok', data })

const group: AttendanceGroupRow = {
  id: 'g1', name: '总部班', attendanceType: 1, attendanceTypeText: '固定',
  shiftId: 's1', shiftName: '行政班', shiftSpan: '09:00~18:00',
  workdays: [1, 2, 3, 4, 5], workdays2: null, biweekly: false, enabled: true, memberCount: 3,
  scopeDepartmentIds: ['d1'], scopeEmployeeIds: ['e1'], cardPointIds: ['p1'], selfShiftIds: [],
  patchCardMonthlyLimit: null, patchCardDays: null, createdAt: '',
}

beforeEach(() => {
  postMock.mockReset()
  getMock.mockReset()
  postMock.mockResolvedValue(ok(null))
  getMock.mockResolvedValue(ok({ rows: { rows: [], total: 0, page: 1, size: 20 } }))
})

describe('saveAttendanceGroupCardPoints（V298 组挂打卡点窄接口）', () => {
  it('只传 id + 所选点集, 不回传成员/scope 快照 (防差集误摘成员)', async () => {
    await saveAttendanceGroupCardPoints(group, ['p1', 'p2'])
    expect(postMock).toHaveBeenCalledWith('/attendance/group/card-points', { id: 'g1', cardPointIds: ['p1', 'p2'] })
  })

  it('空集 = 跟随全局 (cardPointIds 空数组回传)', async () => {
    await saveAttendanceGroupCardPoints(group, [])
    expect(postMock).toHaveBeenCalledWith('/attendance/group/card-points', { id: 'g1', cardPointIds: [] })
  })
})