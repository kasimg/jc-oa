// 非年假假期方案员工分配 (V348): 数据层字段/预检/载荷 + 方案列表与弹窗形状钉。
// 覆盖拍板口径: 非年假隐藏年资档, 有效期模式 3 起止日期, 跨年按年度天数, 员工多选。
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { readFileSync } from 'node:fs'

vi.mock('@/api/http', () => ({
  get: vi.fn(),
  post: vi.fn(),
  fetchBlob: vi.fn(),
}))

import { get, post } from '@/api/http'
import {
  ATT_LEAVE_SCHEMAS, loadLeaveSchemas, saveLeaveSchema,
  type LeaveSchemaForm, type LeaveSchemaRow,
} from '@/data/leave'
import { EXPIRY_MODES, schemaDaysText, schemaEmployeesText, schemaYearsOf } from '@/data/leaveSchema'

const getMock = vi.mocked(get)
const postMock = vi.mocked(post)
const ok = <T,>(data: T): { code: string, message: string, data: T } => ({ code: 'OK', message: 'ok', data })

beforeEach(() => {
  getMock.mockReset()
  postMock.mockReset()
  postMock.mockResolvedValue(ok({ id: '9' }))
  getMock.mockResolvedValue(ok({ rows: { rows: [] } }))
})

const baseNonAnnual: LeaveSchemaForm = {
  id: '',
  leaveType: 3,
  name: '婚假方案',
  expiryMode: EXPIRY_MODES.dateRange,
  autoGrant: false,
  tiers: [{ minYears: 0, days: 5 }],
  employeeIds: ['101', '102'],
  startDate: '2026-12-20',
  endDate: '2027-01-09',
  yearDays: [{ year: 2026, days: 5 }, { year: 2027, days: 2.5 }],
  priority: 100,
  enabled: true,
}

describe('非年假假期方案数据层 (V348)', () => {
  it('列表行归一: 员工/起止日期/年度天数/总天数随行落形状', async () => {
    getMock.mockResolvedValue(ok({
      rows: {
        rows: [{
          id: '88', leaveType: 3, leaveTypeText: '婚假', name: '婚假方案', expiryMode: 3,
          expiryModeText: '起止日期', autoGrant: false, seniorityTiers: [],
          employeeIds: ['101', '102'], employeeNames: ['张三', '李四'],
          startDate: '2026-12-20', endDate: '2027-01-09',
          yearDays: [{ year: 2026, days: '5' }, { year: 2027, days: '2.5' }],
          daysTotal: '7.5', priority: 100, enabled: true,
        }],
      },
    }))
    await loadLeaveSchemas()
    expect(ATT_LEAVE_SCHEMAS).toHaveLength(1)
    const row = ATT_LEAVE_SCHEMAS[0] as LeaveSchemaRow
    expect(row.employeeIds).toEqual(['101', '102'])
    expect(row.employeeNames).toEqual(['张三', '李四'])
    expect(row.startDate).toBe('2026-12-20')
    expect(row.endDate).toBe('2027-01-09')
    expect(row.yearDays).toEqual([{ year: 2026, days: 5 }, { year: 2027, days: 2.5 }])
    expect(row.daysTotal).toBe(7.5)
  })

  it('保存载荷: 非年假带 employeeIds/startDate/endDate/yearDays(JSON), autoGrant=false, tiers=[]', async () => {
    await saveLeaveSchema(baseNonAnnual)
    expect(postMock).toHaveBeenCalledTimes(1)
    const call = postMock.mock.calls[0] as unknown as [string, Record<string, unknown>]
    expect(call[0]).toBe('/attendance/leave-schema/save')
    expect(call[1]).toMatchObject({
      leaveType: 3,
      expiryMode: 3,
      autoGrant: false,
      seniorityTiers: '[]',
      employeeIds: ['101', '102'],
      startDate: '2026-12-20',
      endDate: '2027-01-09',
      yearDays: '[{"year":2026,"days":5},{"year":2027,"days":2.5}]',
    })
  })

  it.each([
    ['有效期模式非起止日期', { expiryMode: 1 }, '非年假方案有效期模式须为起止日期'],
    ['缺开始结束日期', { startDate: '', endDate: '' }, '请填写假期开始时间和结束时间'],
    ['开始晚于结束', { startDate: '2026-02-01', endDate: '2026-01-01' }, '假期开始时间不能晚于结束时间'],
    ['未选员工', { employeeIds: [] }, '请至少选择一名员工'],
    ['年度天数合计为 0', { yearDays: [{ year: 2026, days: 0 }, { year: 2027, days: 0 }] },
      '至少一个年度填写大于 0 的假期天数'],
    ['天数非 0.5 步进', { yearDays: [{ year: 2026, days: 1.25 }, { year: 2027, days: 2 }] },
      '假期天数须按 0.5 天步进'],
  ] as [string, Partial<LeaveSchemaForm>, string][])(
    '预检拦截: %s → 不落请求',
    async (_name, patch, message) => {
      await expect(saveLeaveSchema({ ...baseNonAnnual, ...patch })).rejects.toThrow(message)
      expect(postMock).not.toHaveBeenCalled()
    },
  )

  it('年度解析/展示辅助: 跨年分年、列表摘要与 ellipsis', () => {
    expect(schemaYearsOf('2026-12-20', '2027-01-09')).toEqual([2026, 2027])
    expect(schemaYearsOf('2026-01-01', '2026-12-31')).toEqual([2026])
    const cross: LeaveSchemaRow = {
      ...baseRow(), yearDays: [{ year: 2026, days: 5 }, { year: 2027, days: 5 }], daysTotal: 10,
      employeeIds: ['101', '102'], employeeNames: ['张三', '李四'],
    }
    expect(schemaDaysText(cross)).toBe('10（2026:5 / 2027:5）')
    expect(schemaEmployeesText(cross)).toBe('张三、李四')
    const annual = { ...cross, leaveType: 5 }
    expect(schemaDaysText(annual)).toBe('—')
    expect(schemaEmployeesText(annual)).toBe('—')
  })

  it('弹窗/列表形状: 非年假分支隐藏年资档, 展示员工/起止日期/天数; 列表新增四列', () => {
    const modal = readFileSync('src/components/AttendanceLeaveSchemaModal.vue', 'utf8')
    const view = readFileSync('src/views/attendanceleave/index.vue', 'utf8')
    expect(modal).toContain('useResetOnOpen')
    expect(modal).toContain('v-if="isAnnual"')
    expect(modal).toContain('v-if="isNonAnnual"')
    expect(modal).toContain('<MultiSelect')
    expect(modal).toContain('<OaDateField')
    expect(modal).toContain('分配员工')
    expect(modal).toContain('假期开始时间')
    expect(modal).toContain('假期结束时间')
    expect(modal).toContain('假期天数')
    for (const title of ['员工', '假期开始', '假期结束', '假期天数']) {
      expect(view).toContain(`title: '${title}'`)
    }
  })
})

function baseRow(): LeaveSchemaRow {
  return {
    id: '1', leaveType: 3, leaveTypeText: '婚假', name: '方案', expiryMode: 3,
    expiryModeText: '起止日期', autoGrant: false, seniorityTiers: [],
    employeeIds: [], employeeNames: [], startDate: '', endDate: '', yearDays: [],
    daysTotal: 0, priority: 100, enabled: true,
  }
}