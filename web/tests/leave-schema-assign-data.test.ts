// 年假方案适用范围数据层钉 (2026-12-24):
// saveLeaveSchema 随同一 save 请求带 deptIds/userIds/roleIds 三维;
// loadLeaveSchemas 把后端 assign JSONB 归一为字符串 id 三维 (缺键/非数组折空 = 全员)。
import { beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/api/http', () => ({
  get: vi.fn(),
  post: vi.fn(),
  fetchBlob: vi.fn(),
}))

import { get, post } from '@/api/http'
import {
  ATT_LEAVE_SCHEMAS, ATT_LEAVE_TYPES, leaveTypeTextOf, loadLeaveSchemas, saveLeaveSchema,
  type LeaveSchemaForm, type LeaveTypeRow,
} from '@/data/leave'

const getMock = vi.mocked(get)
const postMock = vi.mocked(post)
const ok = <T,>(data: T): { code: string, message: string, data: T } => ({ code: 'OK', message: 'ok', data })

const baseForm: LeaveSchemaForm = {
  id: '', leaveType: 5, name: '年假标准', expiryMode: 1, autoGrant: true,
  tiers: [{ minYears: 1, days: 5 }], priority: 100, enabled: true,
  deptIds: ['10', '101'], userIds: ['u1'], roleIds: ['r1'],
}

beforeEach(() => {
  getMock.mockReset()
  postMock.mockReset()
  postMock.mockResolvedValue(ok({ id: '9' }))
  getMock.mockResolvedValue(ok({ rows: { rows: [] } }))
  ATT_LEAVE_SCHEMAS.splice(0, ATT_LEAVE_SCHEMAS.length)
  ATT_LEAVE_TYPES.splice(0, ATT_LEAVE_TYPES.length)
})

describe('saveLeaveSchema: 适用范围三维随 save 同请求落库', () => {
  it('年假方案携带 deptIds/roleIds/userIds 提交', async () => {
    await saveLeaveSchema(baseForm)
    expect(postMock).toHaveBeenCalledTimes(1)
    const call = postMock.mock.calls[0] as unknown as [string, Record<string, unknown>]
    expect(call[0]).toBe('/attendance/leave-schema/save')
    expect(call[1]).toMatchObject({
      leaveType: 5, deptIds: ['10', '101'], userIds: ['u1'], roleIds: ['r1'],
    })
  })

  it('三维全空照常提交空数组 (全员适用)', async () => {
    await saveLeaveSchema({ ...baseForm, deptIds: [], userIds: [], roleIds: [] })
    const call = postMock.mock.calls[0] as unknown as [string, Record<string, unknown>]
    expect(call[1]).toMatchObject({ deptIds: [], userIds: [], roleIds: [] })
  })
})

describe('loadLeaveSchemas: 行 assign 归一', () => {
  it('后端回传 assign 三维转字符串 id; 缺 assign 回空三维', async () => {
    getMock.mockResolvedValue(ok({
      rows: {
        rows: [
          {
            id: '1', leaveType: 5, leaveTypeText: '年假', name: '年假方案', expiryMode: 1,
            autoGrant: true, seniorityTiers: [], priority: 100, enabled: true,
            assign: { deptIds: [10, 101], userIds: ['u1'], roleIds: [7] },
          },
          {
            id: '2', leaveType: 6, leaveTypeText: '调休', name: '调休方案', expiryMode: 1,
            autoGrant: false, seniorityTiers: [], priority: 100, enabled: true,
          },
        ],
      },
    }))
    await loadLeaveSchemas()
    expect(ATT_LEAVE_SCHEMAS[0]?.assign).toEqual({
      deptIds: ['10', '101'], userIds: ['u1'], roleIds: ['7'],
    })
    expect(ATT_LEAVE_SCHEMAS[1]?.assign).toEqual({ deptIds: [], userIds: [], roleIds: [] })
  })
})

describe('leaveTypeTextOf: 码位复用/改名按现字典名显示', () => {
  const typeRow = (code: number, name: string): LeaveTypeRow => ({
    code, name, hasSalary: true, hasBalance: false, unit: 1, color: '', sortOrder: 100,
    isDefault: false, enabled: true, minMinutes: 60, ruleExt: '',
  })

  it('字典现值优先于行上旧 leaveTypeText; 字典缺席回落行文本', () => {
    ATT_LEAVE_TYPES.splice(0, ATT_LEAVE_TYPES.length, typeRow(9, '复用新假'))
    expect(leaveTypeTextOf(9, '路途假')).toBe('复用新假')
    expect(leaveTypeTextOf(9)).toBe('复用新假')
    ATT_LEAVE_TYPES.splice(0, ATT_LEAVE_TYPES.length)
    expect(leaveTypeTextOf(9, '路途假')).toBe('路途假')
  })
})