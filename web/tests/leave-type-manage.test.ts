// 假种人事维护 (2026-12-23): 删除白名单 9/10/11/12/14 前后端双源同值; data 层删除调用收口;
// 假期管理页/余额面板写按钮按 attendance.leave.manage / attendance.balance.edit 显隐 (源码钉形状)。
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { readFileSync } from 'node:fs'

vi.mock('@/api/http', () => ({
  get: vi.fn(),
  post: vi.fn(),
}))

import { get, post } from '@/api/http'
import {
  ATT_LEAVE_TYPES, LEAVE_TYPE_DELETABLE_CODES, deleteLeaveType, isLeaveTypeDeletable,
} from '@/data/leave'

const getMock = vi.mocked(get)
const postMock = vi.mocked(post)
const ok = <T,>(data: T): { code: string, message: string, data: T } => ({ code: 'OK', message: 'ok', data })

const VIEW = readFileSync('src/views/attendanceleave/index.vue', 'utf8')
const BALANCE = readFileSync('src/components/AttendanceBalancePanel.vue', 'utf8')
const LEAVE_DATA = readFileSync('src/data/leave.ts', 'utf8')
const PT_SRC = readFileSync('src/permPoints.ts', 'utf8')
const SERVER_CONST = readFileSync(
  '../server/src/main/java/com/jc/oa/hros/attendance/AttendanceConstants.java', 'utf8')

beforeEach(() => {
  getMock.mockReset()
  postMock.mockReset()
  postMock.mockResolvedValue(ok(null))
  getMock.mockResolvedValue(ok({ rows: { rows: [] } }))
  ATT_LEAVE_TYPES.splice(0, ATT_LEAVE_TYPES.length)
})

describe('假种可删除码位白名单', () => {
  it('前端常量 = 后端 AttendanceConstants 同值 (9/10/11/12/14)', () => {
    expect(LEAVE_TYPE_DELETABLE_CODES).toEqual([9, 10, 11, 12, 14])
    expect(SERVER_CONST).toContain('LEAVE_TYPE_DELETABLE_CODES = Set.of(9, 10, 11, 12, 14)')
    expect(isLeaveTypeDeletable(9)).toBe(true)
    expect(isLeaveTypeDeletable(14)).toBe(true)
    expect(isLeaveTypeDeletable(1)).toBe(false)
    expect(isLeaveTypeDeletable(13)).toBe(false)
  })

  it('非白名单码位 data 层直接拦, 不发请求', async () => {
    await expect(deleteLeaveType(1)).rejects.toThrow('该假期类型不支持删除')
    expect(postMock).not.toHaveBeenCalled()
  })

  it('白名单码位 POST /attendance/leave-type/delete {code} 后重拉字典', async () => {
    await deleteLeaveType(9)
    expect(postMock).toHaveBeenCalledTimes(1)
    const call = postMock.mock.calls[0] as unknown as [string, Record<string, unknown>]
    expect(call[0]).toBe('/attendance/leave-type/delete')
    expect(call[1]).toEqual({ code: 9 })
    expect(getMock).toHaveBeenCalledWith('/attendance/leave-types')
  })
})

describe('权限点词面与按钮显隐钉', () => {
  it('两枚权限点进 permPoints 单源表', () => {
    expect(PT_SRC).toContain("'attendance.leave.manage': 'attendance.leave.manage'")
    expect(PT_SRC).toContain("'attendance.balance.edit': 'attendance.balance.edit'")
  })

  it('假种/方案写按钮按 attendance.leave.manage 显隐, 删除钮仅白名单 5 码位', () => {
    expect(VIEW).toContain("const canManage = computed(() => auth.hasPoint(PT['attendance.leave.manage']))")
    expect(VIEW).toContain('if (!canManage.value) return []')
    expect(VIEW).toContain("if (tab.value === 'schema')")
    expect(VIEW).toContain('acts: (r): OaRowAct[] => (!canManage.value ? [] : [')
    expect(VIEW).toContain('isLeaveTypeDeletable(r.code)')
    expect(VIEW).toContain('deleteLeaveType(row.code)')
    expect(VIEW).toContain('title="删除假种"')
    expect(LEAVE_DATA).toContain("'/attendance/leave-type/delete'")
    expect(LEAVE_DATA).not.toMatch(/\.code\s*[!=]==?\s*['"]OK['"]/)
  })

  it('余额面板: 余额授予/编辑/删除挂 balance.edit, 手动调整挂 leave.manage', () => {
    expect(BALANCE).toContain("const canBalance = computed(() => auth.hasPoint(PT['attendance.balance.edit']))")
    expect(BALANCE).toContain("const canManage = computed(() => auth.hasPoint(PT['attendance.leave.manage']))")
    expect(BALANCE).toContain('if (!canBalance.value) return []')
    expect(BALANCE).toContain('v-if="canManage"')
    expect(BALANCE).toContain('v-if="canBalance"')
  })
})