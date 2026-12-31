// 结算行计算依据展示 (ticket 01/06): 详情明细带出规则版本、原始乘积、系数舍入前后、人工覆盖/调整与最终入账
import { describe, expect, it } from 'vitest'
import { lineCalcSummary, lineCalcTip } from '@/biz/settle'
import type { SettleLine } from '@/data/settles'

const CALC = {
  ruleVersion: 'MONEY_RULE_V1',
  qty: '1',
  price: '1.0000',
  amountOverride: '10.01',
  coef: 50,
  rawProduct: '10.01',
  scaledPreRound: '5.005',
  roundedAmount: '5.01',
  manualOverride: true,
  manualAdjustment: '-0.20',
  finalAmount: '4.81',
}

function calcLine(over: Partial<SettleLine> = {}): SettleLine {
  return {
    type: '内容审核', unit: '条', stage: '标注', qty: 1, price: 1, amount: 10.01,
    coef: 50, bonus: -0.2, note: '', amountEdited: true, finalAmount: 4.81, calc: CALC,
    ...over,
  }
}

describe('结算行计算依据', () => {
  it('摘要与悬浮明细含规则版本、原始乘积、系数组、人工覆盖/奖惩与最终入账', () => {
    const l = calcLine()
    expect(lineCalcSummary(l)).toBe('计算依据 MONEY_RULE_V1 · 人工覆盖')
    const tip = lineCalcTip(l)
    expect(tip).toContain('规则版本 MONEY_RULE_V1')
    expect(tip).toContain('数量×定价 1 × 1.0000 = 10.01')
    expect(tip).toContain('人工覆盖金额 10.01')
    expect(tip).toContain('系数 50% → 舍入前 5.005 → 舍入后 5.01')
    expect(tip).toContain('奖惩调整 -0.20')
    expect(tip).toContain('最终入账 4.81')
    expect(lineCalcSummary({ calc: undefined })).toBe('')
    expect(lineCalcTip({ calc: undefined, bonus: 0 })).toBe('')
  })
})
