// 结算申请删除 + 客户侧系数/奖惩 全方位错误与边界前端实测 (test-plan.md D-xx / C-xx)
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

const { postMock } = vi.hoisted(() => ({ postMock: vi.fn() }))
vi.mock('@/api/http', () => ({
  get: vi.fn(async () => ({ code: 'OK', message: 'ok', data: { rows: null } })),
  post: postMock,
  patch: vi.fn(),
  fetchBlob: vi.fn(),
}))

import { applyDeleteModal, canDeleteApplyBatch } from '@/biz/settleDelete'
import {
  customerCellDraftOf,
  customerInputError,
  customerLineBonus,
  customerLineCoef,
  customerLineFinal,
  customerTotals,
  periodSensitiveChanged,
} from '@/biz/settleCustomer'
import { MY_SETTLE_TAB_ROWS, SETTLE_APPLIES, SETTLE_BILLS } from '@/data/settleStore'
import { deleteSettleApplies } from '@/data/settles'
import type { SettleApply, SettleBill } from '@/data/settles'
import type { SettleCustomerLine, SettleCustomerPeriod } from '@/data/settleCustomer'

const ap = (id: string, state: string, over: Partial<SettleApply> = {}): SettleApply => ({
  id, at: '', pm: '沈枭雄', sup: 'S001', supplierName: '供应商甲', proj: 'PRJ-D101', month: '2026-11',
  payMonth: '2026-12', payer: '镇江嘉创', way: '月末全付', state, ver: 1, note: '', steps: [],
  lines: [{ type: '内容审核', unit: '条', stage: '标注', qty: 100, price: 0.8, amount: 80, coef: 100, bonus: 0, note: '' }],
  ...over,
} as SettleApply)

const bill = (applies: string[]): SettleBill => ({
  id: 'SB-NEG-001', state: '待付款', amount: 240, paidAmount: 50, applies, released: [],
} as unknown as SettleBill)

beforeEach(() => {
  postMock.mockReset()
})
afterEach(() => {
  SETTLE_APPLIES.length = 0
  SETTLE_BILLS.length = 0
  for (const k of ['mine', 'pending', 'biz', 'all'] as const) MY_SETTLE_TAB_ROWS[k].length = 0
})

describe('结算申请删除 · 前端负例与边界', () => {
  it('D-09 空数组不发请求不改缓存', async () => {
    await deleteSettleApplies([])
    expect(postMock).not.toHaveBeenCalled()
  })

  it('D-19 混合草稿+非草稿走 /settle/delete; 服务端拒绝时不脏清缓存', async () => {
    const d = ap('SA-MIX-D', '草稿')
    const s = ap('SA-MIX-S', '待财务审批')
    const b = bill(['SA-MIX-S'])
    SETTLE_APPLIES.push(d, s)
    MY_SETTLE_TAB_ROWS.mine.push(d)
    MY_SETTLE_TAB_ROWS.biz.push(s)
    SETTLE_BILLS.push(b)
    postMock.mockResolvedValue({ code: 'STL-0002', message: '单据状态不允许', data: null })

    await expect(deleteSettleApplies([d, s])).rejects.toThrow('单据状态不允许')
    expect(postMock).toHaveBeenCalledWith('/settle/delete', { ids: ['SA-MIX-D', 'SA-MIX-S'] })
    expect(SETTLE_APPLIES).toHaveLength(2)
    expect(MY_SETTLE_TAB_ROWS.mine).toHaveLength(1)
    expect(MY_SETTLE_TAB_ROWS.biz).toHaveLength(1)
    expect(b.applies).toEqual(['SA-MIX-S'])
  })

  it('D-28 全状态 × 权限分离矩阵 + 分叉批恒 false; 已结算不提供直接删除', () => {
    const allStates = ['草稿', '待商务审批', '待供应商确认', '待总经办审批', '待财务审批', '已结算', '已回退']
    for (const st of allStates) {
      const isDraft = st === '草稿'
      const deletable = !isDraft && st !== '已结算'
      expect(canDeleteApplyBatch({ state: st, uniform: true }, (p) => p === 'settle.apply')).toBe(isDraft)
      expect(canDeleteApplyBatch({ state: st, uniform: true }, (p) => p === 'settle.delete')).toBe(deletable)
      expect(canDeleteApplyBatch({ state: st, uniform: true }, () => false)).toBe(false)
      expect(canDeleteApplyBatch({ state: st, uniform: true }, () => true)).toBe(isDraft || deletable)
      expect(canDeleteApplyBatch({ state: st, uniform: false }, () => true)).toBe(false)
    }
  })

  it('D-37 多行批仅 1 行挂结算单仍升 danger; D-38 混合态阻断', () => {
    const m1 = applyDeleteModal(
      [ap('SA-1', '待财务审批'), ap('SA-2', '待财务审批', { sup: 'S002', supplierName: '供应商乙' })],
      [bill(['SA-2'])],
    )
    expect(m1.title).toBe('不可直接删除')
    expect(m1.level).toBe('danger')
    expect(m1.rows[0]!.bill).toBeNull()
    expect(m1.rows[1]!.bill?.id).toBe('SB-NEG-001')
    expect(m1.risks.join('')).toContain('先作废结算单')

    const m2 = applyDeleteModal([ap('SA-D', '草稿'), ap('SA-S', '已结算')])
    expect(m2.title).toBe('不可直接删除')
    expect(m2.level).toBe('danger')
    expect(m2.risks.join('')).toContain('已结算后驳回')
  })
})

describe('客户侧系数与奖惩 · 前端负例与一致性', () => {
  const baseLine = (over: Record<string, unknown> = {}) => ({
    pricingKey: 'K1', qty: 10, ar: 1, coef: 100, bonus: 0, ...over,
  })

  it('C-06/C-12 非法 coef/bonus 校验; 重点检查空白字符串 "   " 前后端一致', () => {
    expect(customerInputError([baseLine({ coef: 101 })])).toBe('系数须为 0~100 的整数')
    expect(customerInputError([baseLine({ coef: -1 })])).toBe('系数须为 0~100 的整数')
    expect(customerInputError([baseLine({ coef: 50.5 })])).toBe('系数须为 0~100 的整数')
    expect(customerInputError([baseLine({ coef: Number.NaN })])).toBe('系数须为 0~100 的整数')
    expect(customerInputError([baseLine({ coef: Number.POSITIVE_INFINITY })])).toBe('系数须为 0~100 的整数')
    expect(customerInputError([baseLine({ coef: 'abc' as unknown as number })])).toBe('系数须为 0~100 的整数')
    expect(customerInputError([baseLine({ bonus: Number.NaN })])).toBe('奖惩金额须为数字')
    expect(customerInputError([baseLine({ bonus: 'abc' as unknown as number })])).toBe('奖惩金额须为数字')
    expect(customerInputError([baseLine({ bonus: Number.POSITIVE_INFINITY })])).toBe('奖惩金额须为数字')
    expect(customerInputError([baseLine({ bonus: -10.01 })])).toBe('最终客户合计不能小于 0')

    // C-06 重点: 后端将 "   " 视为空 → 默认 100; 核查前端 customerLineCoef("   ") 是否被 Number("   ")=0 误算成 0
    const wsCoef = customerLineCoef('   ')
    console.log('[AUDIT C-06] frontend customerLineCoef("   ") =', wsCoef)
    expect(wsCoef, 'C-06 前端 customerLineCoef("   ") 应与后端一致返回 100, 实际被 Number("   ") 误算为 0').toBe(100)
  })

  it('C-08/C-16/C-17/C-26 舍入边界与负零', () => {
    expect(customerLineBonus('12.345')).toBe(12.35)
    expect(customerLineBonus('-10.005')).toBe(-10.01)
    expect(customerLineBonus('-10.004')).toBe(-10)
    expect(customerLineFinal({ qty: 1, ar: 10.01, coef: 50, bonus: 0 })).toBe(5.01)
    expect(customerLineFinal({ qty: 1, ar: 1.005, coef: 50, bonus: 0 })).toBe(0.5)
    expect(customerLineFinal({ qty: 10, ar: 1, coef: 0, bonus: 0 })).toBe(0)
    expect(customerLineFinal({ qty: 10, ar: 1, coef: 0, bonus: 50 })).toBe(50)
    expect(Object.is(customerLineBonus('-0.00'), -0) ? '-0' : '0').toBe('0')
  })

  it('C-39 coef=0 在草稿中保留字符串 "0" 不回退空占位', () => {
    const draft = customerCellDraftOf({
      pricingKey: 'K1', customerStageId: '1', customerStageName: '', stage: '', type: '', unit: '', queue: '',
      pricingRemark: '', ar: 10, qty: 1, amount: 10, coef: 0, bonus: -2, finalAmount: -2, remark: '',
    } as SettleCustomerLine)
    expect(draft.coef).toBe('0')
    expect(draft.bonus).toBe('-2')
  })

  it('C-27..C-30 敏感变更判定: 仅改 coef (即使总额 0 或最终合计不变) / 仅改 bonus / 未变幂等', () => {
    const existing = {
      id: '1', attributionMonth: '2026-12', month: '2026-12', startOn: '2026-12-01', endOn: '2026-12-07', mode: 'detail', amount: 0,
      lines: [{ pricingKey: 'K1', ar: 10, qty: 0, amount: 0, coef: 100, bonus: 0, finalAmount: 0, remark: '' }],
    } as unknown as SettleCustomerPeriod
    expect(periodSensitiveChanged(existing, '2026-12', '2026-12-01', '2026-12-07', [baseLine({ qty: 0, ar: 10, coef: 50, bonus: 0 })])).toBe(true)
    expect(periodSensitiveChanged(existing, '2026-12', '2026-12-01', '2026-12-07', [baseLine({ qty: 0, ar: 10, coef: 100, bonus: 5 })])).toBe(true)
    expect(periodSensitiveChanged(existing, '2026-12', '2026-12-01', '2026-12-07', [baseLine({ qty: 0, ar: 10, coef: '', bonus: '' })])).toBe(false)
  })

  it('C-35 多期不同系数聚合行: 对比 view 聚合 finalAmount=180 与抽屉重算 customerTotals/customerLineFinal', () => {
    // 模拟后端聚合两期后的 view.lines[0]:
    // P1: amount=100, coef=80, finalAmount=80
    // P2: amount=100, coef=100, finalAmount=100
    // 后端多期混合系数聚合行契约：coef === null，finalAmount 为逐期落库金额之和
    const aggregatedLine = {
      pricingKey: 'K1', qty: 200, ar: 1, amount: 200, coef: null, bonus: 0, finalAmount: 180,
    }
    const recomputed = customerTotals([aggregatedLine])
    console.log('[AUDIT C-35] aggregated.finalAmount=180 vs drawer customerTotals.final=', recomputed.final)
    expect(recomputed.final, 'C-35 抽屉按首期 coef=80 重算聚合行得到 160, 实际后端 view.total=180').toBe(180)
  })
})
