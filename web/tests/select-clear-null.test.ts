// OaSelect ❌ 清空刀 (2026-11-13): 消费侧 `Number(v)` 回写把空串变成 0 —— 下拉回显假值 "0",
// 保存时静默提交 0 而不是被必填拦。修法是消费侧三件: numOrNull 回写 / 字段放宽 number | null /
// 回显 `String(field ?? '')`; 必填归数据层薄预检 (组件本体不动)。
// 钉两件事: numOrNull 的三种输入, 以及两个数据层保存函数对 null 的必填拦截 (拦即不落请求)。
import { beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/api/http', () => ({
  get: vi.fn(),
  post: vi.fn(),
  fetchBlob: vi.fn(),
}))

import { get, post } from '@/api/http'
import { numOrNull } from '@/utils/format'
import { savePayrollItem, type PayrollItemForm } from '@/data/payroll'
import { saveAdminAsset, type AdminAssetForm } from '@/data/adminasset'

const getMock = vi.mocked(get)
const postMock = vi.mocked(post)
const ok = <T,>(data: T): { code: string, message: string, data: T } => ({ code: 'OK', message: 'ok', data })

const baseItem: PayrollItemForm = {
  id: '', name: '清空测试', category: 1, includeGross: true, taxable: true, includeNet: true,
  includeCost: false, sortOrder: 0, valueKind: 1, fixedValueMode: 1, dayWageBaseItemIds: [], fullAttendanceItemId: '',
  sickPercent: '', seniorityPerYear: '', otHourlyWage: '', projectCode: '', unitPrices: [], unitFixed: [],
  rateBaseItemId: '', rate: '', groupRates: [], hourWageBaseItemId: '',
  statSourceItemIds: [], statOp: '',
}

const baseAsset: AdminAssetForm = { id: '', assetNo: 'ZC-2026-0001', assetName: '笔记本', category: 1, remark: '' }

describe('numOrNull: 空串落 null, 其余原样 Number', () => {
  it("'' → null (清空 = 未选, 不冒充码值 0)", () => {
    expect(numOrNull('')).toBeNull()
  })

  it("'0' → 0 (合法码值/哨兵位, 保住「0」的正确回显)", () => {
    expect(numOrNull('0')).toBe(0)
  })

  it("'3' → 3", () => {
    expect(numOrNull('3')).toBe(3)
  })
})

describe('savePayrollItem: 下拉清空 (null) 的必填两件在数据层拦, 不落请求', () => {
  beforeEach(() => {
    getMock.mockReset()
    postMock.mockReset()
    postMock.mockResolvedValue(ok({ id: '9' }))
    getMock.mockResolvedValue(ok({ rows: [] }))
  })

  it('category = null → reject「项目类别为必填」且 post 未调用', async () => {
    await expect(savePayrollItem({ ...baseItem, category: null })).rejects.toThrow('项目类别为必填')
    expect(postMock).not.toHaveBeenCalled()
  })

  it('valueKind = null → reject「计算类型为必填」且 post 未调用', async () => {
    await expect(savePayrollItem({ ...baseItem, valueKind: null })).rejects.toThrow('计算类型为必填')
    expect(postMock).not.toHaveBeenCalled()
  })

  it('两件都填 → 正常保存, post 恰一次且载荷带回码值', async () => {
    await savePayrollItem({ ...baseItem, category: 2, valueKind: 5, dayWageBaseItemIds: ['7'] })
    expect(postMock).toHaveBeenCalledTimes(1)
    const call = postMock.mock.calls[0] as unknown as [string, Record<string, unknown>]
    expect(call[1].category).toBe(2)
    expect(call[1].valueKind).toBe(5)
  })
})

describe('saveAdminAsset: 类别清空 (null) 在数据层拦, 不落请求', () => {
  beforeEach(() => {
    getMock.mockReset()
    postMock.mockReset()
    postMock.mockResolvedValue(ok({ id: '9' }))
    getMock.mockResolvedValue(ok({ rows: [] }))
  })

  it('category = null → reject「资产类别为必填」且 post 未调用', async () => {
    await expect(saveAdminAsset({ ...baseAsset, category: null })).rejects.toThrow('资产类别为必填')
    expect(postMock).not.toHaveBeenCalled()
  })

  it('category 有值 → 正常保存, post 恰一次', async () => {
    await saveAdminAsset({ ...baseAsset, category: 3 })
    expect(postMock).toHaveBeenCalledTimes(1)
    const call = postMock.mock.calls[0] as unknown as [string, Record<string, unknown>]
    expect(call[1].category).toBe(3)
  })
})
