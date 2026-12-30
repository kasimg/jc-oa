// 薪酬项目组件化 data 层 (2026-11-09 刀 A web 面): 计算类型表 / 项目保存透传类型与配置 /
// 月度单列 editable·手填·依据·警告 / 计算回显警告清单。按调用方方式测: mock @/api/http, 走 data 层公开函数。
import { beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/api/http', () => ({
  get: vi.fn(),
  post: vi.fn(),
  fetchBlob: vi.fn(),
}))

import { get, post } from '@/api/http'
import { CALC_KINDS, calcKindOf } from '@/data/payroll-calc-kinds'
import { savePayrollItem, type PayrollItemForm } from '@/data/payroll'
import { calculatePayrollMonthlies, fetchPayrollMonthlyDetail } from '@/data/payrollMonthly'

const getMock = vi.mocked(get)
const postMock = vi.mocked(post)
const ok = <T,>(data: T): { code: string, message: string, data: T } => ({ code: 'OK', message: 'ok', data })

const baseForm: PayrollItemForm = {
  id: '', name: '事假扣除2', category: 2, includeGross: true, taxable: true, includeNet: true,
  includeCost: false, sortOrder: 0, valueKind: 5, fixedValueMode: 1, dayWageBaseItemIds: ['1', '2', '3'], fullAttendanceItemId: '',
  sickPercent: '', seniorityPerYear: '', otHourlyWage: '', projectCode: '', unitPrices: [], unitFixed: [],
  rateBaseItemId: '', rate: '', groupRates: [], hourWageBaseItemId: '',
  statSourceItemIds: [], statOp: '',
}

beforeEach(() => {
  getMock.mockReset()
  postMock.mockReset()
})

describe('计算类型能力表 (镜像后端 PayrollItemValueKindEnum)', () => {
  it('自建可选 = 固定值 + v7 五类 + 超量绩效 + 入职折算扣款 + 比例×基数 + 计时工资 + 统计(合计) + 旷工/离职折算 + 日报扣款; 个税不开放自建', () => {
    expect(CALC_KINDS.filter((k) => k.selfCreatable).map((k) => k.code)).toEqual([1, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16])
  })

  it('类型 16 日报扣款: 扣项锁 + 零配置段 + 文案; 类型 7 改「全勤奖扣除」', () => {
    expect(calcKindOf(16).label).toBe('日报扣款')
    expect(calcKindOf(16).lockedCategory).toBe(2)
    expect(calcKindOf(16).config).toBe('none')
    expect(calcKindOf(7).label).toBe('全勤奖扣除')
  })

  it('方向锁与配置位: 事假/病假绑日工资基数, 日报及迟到早退扣款绑全勤奖项, 超量绩效绑项目, 入职折算零配置段', () => {
    expect(calcKindOf(5).lockedCategory).toBe(2)
    expect(calcKindOf(5).config).toBe('dayWageBase')
    expect(calcKindOf(6).config).toBe('dayWageBase')
    expect(calcKindOf(7).config).toBe('fullAttendance')
    expect(calcKindOf(4).lockedCategory).toBe(1)
    expect(calcKindOf(8).lockedCategory).toBe(1)
    expect(calcKindOf(3).selfCreatable).toBe(false)
    // D 刀 kind 9: 超量绩效 —— 应发锁定 + 绑定项目配置段
    expect(calcKindOf(9).lockedCategory).toBe(1)
    expect(calcKindOf(9).config).toBe('overQty')
    expect(calcKindOf(9).selfCreatable).toBe(true)
    // C 刀 kind 10: 类别扣项锁定 + 纯日历口径零参数 (无配置段)
    expect(calcKindOf(10).lockedCategory).toBe(2)
    expect(calcKindOf(10).config).toBe('none')
    expect(calcKindOf(10).selfCreatable).toBe(true)
    // 薪资统计列刀 kind 13: 类别自选 + 源项目多选配置段
    expect(calcKindOf(13).label).toBe('统计(合计)')
    expect(calcKindOf(13).lockedCategory).toBeNull()
    expect(calcKindOf(13).config).toBe('statSources')
    expect(calcKindOf(13).selfCreatable).toBe(true)
    // 扣款补项刀 kind 14: 旷工扣除 —— 扣项锁定 + 日工资基数配置段 (同事假)
    expect(calcKindOf(14).label).toBe('旷工扣除')
    expect(calcKindOf(14).lockedCategory).toBe(2)
    expect(calcKindOf(14).config).toBe('dayWageBase')
    expect(calcKindOf(14).selfCreatable).toBe(true)
    // 扣款补项刀 kind 15: 离职折算扣款 —— 扣项锁定 + 纯日历零配置段
    expect(calcKindOf(15).label).toBe('离职折算扣款')
    expect(calcKindOf(15).lockedCategory).toBe(2)
    expect(calcKindOf(15).config).toBe('none')
    expect(calcKindOf(15).selfCreatable).toBe(true)
  })

  it('脏码退固定值', () => {
    expect(calcKindOf(99).code).toBe(1)
  })
})

describe('项目保存: 计算类型与配置透传', () => {
  it('事假类型带日工资基数项, 日报及迟到早退扣款带全勤奖项', async () => {
    postMock.mockResolvedValue(ok({ id: '9' }))
    getMock.mockResolvedValue(ok({ rows: [] }))
    await savePayrollItem(baseForm)
    const body = postMock.mock.calls[0][1] as Record<string, unknown>
    expect(body.valueKind).toBe(5)
    expect(body.dayWageBaseItemIds).toEqual(['1', '2', '3'])
    expect(body.fullAttendanceItemId).toBeUndefined()

    await savePayrollItem({ ...baseForm, valueKind: 7, dayWageBaseItemIds: [], fullAttendanceItemId: '4' })
    const late = postMock.mock.calls[1][1] as Record<string, unknown>
    expect(late.valueKind).toBe(7)
    expect(late.fullAttendanceItemId).toBe('4')
  })

  it('kind 9 超量绩效: 绑定项目 + 单位单价透传; 未绑项目薄预检不进 HTTP', async () => {
    postMock.mockResolvedValue(ok({ id: '9' }))
    getMock.mockResolvedValue(ok({ rows: [] }))
    await savePayrollItem({
      ...baseForm, valueKind: 9, category: 1, dayWageBaseItemIds: [],
      projectCode: 'project-20261101-1',
      unitPrices: [{ unit: '方', price: '12' }, { unit: '吨', price: '80' }],
    })
    const body = postMock.mock.calls[0][1] as Record<string, unknown>
    expect(body.valueKind).toBe(9)
    expect(body.projectCode).toBe('project-20261101-1')
    expect(body.unitPrices).toEqual([{ unit: '方', price: '12' }, { unit: '吨', price: '80' }])

    await expect(savePayrollItem({ ...baseForm, valueKind: 9, category: 1, dayWageBaseItemIds: [] }))
      .rejects.toThrow('超量绩效要选绑定项目')
  })

  it('名称必填薄预检不进 HTTP', async () => {
    await expect(savePayrollItem({ ...baseForm, name: '  ' })).rejects.toThrow('项目名称为必填')
    expect(postMock).not.toHaveBeenCalled()
  })

  it('V281 固定值归类: 基准值/每月手填透传 (非固定值的归 1 在弹窗 onKind 层)', async () => {
    postMock.mockResolvedValue(ok({ id: '9' }))
    getMock.mockResolvedValue(ok({ rows: [] }))
    await savePayrollItem({ ...baseForm, valueKind: 1, fixedValueMode: 2 })
    expect((postMock.mock.calls[0][1] as Record<string, unknown>).fixedValueMode).toBe(2)

    await savePayrollItem({ ...baseForm, valueKind: 1, fixedValueMode: 1 })
    expect((postMock.mock.calls[1][1] as Record<string, unknown>).fixedValueMode).toBe(1)
  })

  it('1c kind 12 计时工资: 未选时薪项目薄预检不进 HTTP; 选了照传', async () => {
    await expect(savePayrollItem({ ...baseForm, valueKind: 12, category: 1, hourWageBaseItemId: '' }))
      .rejects.toThrow('计时工资要选时薪项目')
    expect(postMock).not.toHaveBeenCalled()
    postMock.mockResolvedValue(ok({ id: '12' }))
    getMock.mockResolvedValue(ok({ rows: [] }))
    await savePayrollItem({ ...baseForm, valueKind: 12, category: 1, hourWageBaseItemId: '7' })
    expect((postMock.mock.calls[0][1] as Record<string, unknown>).hourWageBaseItemId).toBe('7')
  })

  it('kind 13 统计(合计): 源为空薄预检不进 HTTP; 选了透传源列表 + statOp=SUM, 非本类型不发', async () => {
    await expect(savePayrollItem({ ...baseForm, valueKind: 13, category: 1, statSourceItemIds: [] }))
      .rejects.toThrow('统计(合计)要至少选一个源项目')
    expect(postMock).not.toHaveBeenCalled()
    postMock.mockResolvedValue(ok({ id: '13' }))
    getMock.mockResolvedValue(ok({ rows: [] }))
    await savePayrollItem({ ...baseForm, valueKind: 13, category: 1, statSourceItemIds: ['1', '2'] })
    const body = postMock.mock.calls[0][1] as Record<string, unknown>
    expect(body.statSourceItemIds).toEqual(['1', '2'])
    expect(body.statOp).toBe('SUM')

    await savePayrollItem(baseForm) // kind 5 不带统计段
    const plain = postMock.mock.calls[1][1] as Record<string, unknown>
    expect(plain.statSourceItemIds).toBeUndefined()
    expect(plain.statOp).toBeUndefined()

    // 同为多选配置段的 kind 11 也不带统计段 (统计段只挂 valueKind 13)
    await savePayrollItem({ ...baseForm, valueKind: 11, rateBaseItemId: '1', rate: '0.08',
      statSourceItemIds: ['2'], statOp: 'SUM' })
    const rate = postMock.mock.calls[2][1] as Record<string, unknown>
    expect(rate.rateBaseItemId).toBe('1')
    expect(rate.statSourceItemIds).toBeUndefined()
    expect(rate.statOp).toBeUndefined()
  })
})

describe('月度单: 列 editable / 手填 / 依据 / 警告 + 批警告清单', () => {
  it('详情列吃后端 editable/manual/basis/warning', async () => {
    getMock.mockResolvedValue(ok({ rows: {
      id: 1, employeeId: 7, employeeName: '员工甲', statYear: 2026, statMonth: 10, groupId: 1, groupName: 'g',
      status: 2, statusText: '已计算', grossAmount: 0, taxAmount: 0, netAmount: 0, attUnconfirmed: false,
      columns: [
        { itemId: 1, itemName: '基本工资', valueKind: 1, valueKindText: '固定值', amount: 8000, editable: true },
        { itemId: 8, itemName: '日报及迟到早退扣款', valueKind: 7, valueKindText: '日报及迟到早退扣款', amount: 80,
          editable: true, manual: 50, basis: '迟到早退 1 次；另手填日报扣款 50.00' },
        { itemId: 5, itemName: '工龄工资', valueKind: 4, valueKindText: '工龄工资', amount: 0, editable: false,
          warning: '缺入职日期，没算' },
      ],
    } }))
    const detail = await fetchPayrollMonthlyDetail('1')
    expect(detail.columns[0].editable).toBe(true)
    expect(detail.columns[0].manual).toBeNull()
    expect(detail.columns[1].manual).toBe(50)
    expect(detail.columns[1].basis).toContain('手填')
    expect(detail.columns[2].editable).toBe(false)
    expect(detail.columns[2].warning).toContain('入职日期')
  })

  it('计算回显带缺数据警告清单 (「员工 · 项目：原因」)', async () => {
    postMock.mockResolvedValue(ok({
      groupId: 1, groupName: 'g', statYear: 2026, statMonth: 10, affectedCount: 3, status: 2, statusText: '已计算',
      warnings: ['员工甲 · 工龄工资：缺入职日期，没算'],
    }))
    getMock.mockResolvedValue(ok({ rows: [], total: 0 })) // 计算后刷新列表
    const batch = await calculatePayrollMonthlies('1', 2026, 10)
    expect(batch.warnings).toEqual(['员工甲 · 工龄工资：缺入职日期，没算'])
  })
})
