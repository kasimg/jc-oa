// 薪资比例 0 bug 刀 (2026-11-13): savePayrollItem 组装层 `|| undefined` 吞 0 ——
// v-model number 化让数字字段运行时为 string|number, 0 是合法业务值 (如病假比例 0 = 明确不扣)。
// 表驱动钉: 0 (数字/"0") 如实传后端成 "0"; 空串折 undefined (必填闸与「空=回落缺省」语义守恒);
// 脏串原样透传, 前端不新设闸。按调用方方式测: mock @/api/http (先例 payroll-engine-data)。
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { readFileSync } from 'node:fs'
import { join } from 'node:path'

vi.mock('@/api/http', () => ({
  get: vi.fn(),
  post: vi.fn(),
  fetchBlob: vi.fn(),
}))

import { get, post } from '@/api/http'
import { savePayrollItem, type PayrollItemForm } from '@/data/payroll'

const getMock = vi.mocked(get)
const postMock = vi.mocked(post)
const ok = <T,>(data: T): { code: string, message: string, data: T } => ({ code: 'OK', message: 'ok', data })

const baseForm: PayrollItemForm = {
  id: '', name: '比例0测试', category: 2, includeGross: true, taxable: true, includeNet: true,
  includeCost: false, sortOrder: 0, valueKind: 5, fixedValueMode: 1, dayWageBaseItemIds: [], fullAttendanceItemId: '',
  sickPercent: '', seniorityPerYear: '', otHourlyWage: '', projectCode: '', unitPrices: [], unitFixed: [],
  rateBaseItemId: '', rate: '', groupRates: [], hourWageBaseItemId: '',
  statSourceItemIds: [], statOp: '',
}

// patch 放宽成 unknown 再整体 as: 数字字段运行时是 string|number, 类型声明不动 (计划档 §3.3)
type Case = { name: string; patch: Record<string, unknown>; assert: (body: Record<string, unknown>) => void }

describe('savePayrollItem 组装层: 0 不吞、空折 undefined (bug 刀 2026-11-13)', () => {
  beforeEach(() => {
    getMock.mockReset()
    postMock.mockReset()
    postMock.mockResolvedValue(ok({ id: '9' }))
    getMock.mockResolvedValue(ok({ rows: [] }))
  })

  const k11 = { valueKind: 11, rateBaseItemId: '2' }
  const cases: Case[] = [
    { name: 'rate = 0 (数字, v-model number 化) → "0"', patch: { ...k11, rate: 0 }, assert: (b) => expect(b.rate).toBe('0') },
    { name: 'rate = "0" (字符串) → "0"', patch: { ...k11, rate: '0' }, assert: (b) => expect(b.rate).toBe('0') },
    { name: "rate = '' → 键折 undefined (必填闸语义守恒)", patch: { ...k11, rate: '' }, assert: (b) => expect(b.rate).toBeUndefined() },
    { name: 'rate 脏串原样透传 (前端不新设闸)', patch: { ...k11, rate: 'abc' }, assert: (b) => expect(b.rate).toBe('abc') },
    {
      name: 'groupRates 行 rate = 0 → "0"',
      patch: { ...k11, groupRates: [{ groupId: '5', rate: 0 }] },
      assert: (b) => expect(b.groupRates).toEqual([{ groupId: '5', rate: '0' }]),
    },
    { name: 'sickPercent = 0 → "0" (0 = 明确不扣)', patch: { valueKind: 6, sickPercent: 0 }, assert: (b) => expect(b.sickPercent).toBe('0') },
    { name: "sickPercent = '' → 键折 undefined (空 = 回落缺省 0.4)", patch: { valueKind: 6, sickPercent: '' }, assert: (b) => expect(b.sickPercent).toBeUndefined() },
    { name: 'seniorityPerYear = 0 → "0"', patch: { valueKind: 4, seniorityPerYear: 0 }, assert: (b) => expect(b.seniorityPerYear).toBe('0') },
    { name: 'otHourlyWage = 0 → "0"', patch: { valueKind: 8, otHourlyWage: 0 }, assert: (b) => expect(b.otHourlyWage).toBe('0') },
    {
      name: 'kind 9 unitPrices price = 0 → "0"',
      patch: { valueKind: 9, category: 1, projectCode: 'p1', unitPrices: [{ unit: '件', price: 0 }] },
      assert: (b) => expect(b.unitPrices).toEqual([{ unit: '件', price: '0' }]),
    },
    {
      name: 'kind 1 unitFixed amount = 0 → "0"',
      patch: { valueKind: 1, unitFixed: [{ unit: '天', amount: 0 }] },
      assert: (b) => expect(b.unitFixed).toEqual([{ unit: '天', amount: '0' }]),
    },
  ]

  it.each(cases)('$name', async ({ patch, assert }) => {
    await savePayrollItem({ ...baseForm, ...patch } as PayrollItemForm)
    assert(postMock.mock.calls[0][1] as Record<string, unknown>)
  })

  it('按组覆写 placeholder: 默认比例 0 显示「空则用默认 0」非「—」', () => {
    const modal = readFileSync(join(process.cwd(), 'src/components/PayrollItemModal.vue'), 'utf8')
    expect(modal).not.toContain("form.rate || '—'")
  })
})
