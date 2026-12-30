// @vitest-environment jsdom
// 结算行计算依据展示 (ticket 01/06): 详情明细带出规则版本、原始乘积、系数舍入前后、人工覆盖/调整与最终入账;
// 项目经理/主站详情与门户共用 SettleApplyBlock, 权限由服务端行下发控制。
import { describe, expect, it } from 'vitest'
import { createApp, nextTick } from 'vue'
import { lineCalcSummary, lineCalcTip } from '@/biz/settle'
import SettleApplyBlock from '@/components/SettleApplyBlock.vue'
import type { SettleApply, SettleLine } from '@/data/settles'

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

  it('SettleApplyBlock 明细小计下展示计算依据 (PM 权限内执行明细可追溯)', async () => {
    const apply: SettleApply = {
      id: 'SA-CALC-001', at: '2026-12-22 10:00', pm: '项目经理甲', sup: 'S-CALC',
      supplierName: '计算依据供应商', proj: 'PRJ-CALC', month: '2026-12', payMonth: '2027-01',
      payer: '镇江嘉创', way: '月末全付', state: '已结算', ver: 1, note: '', steps: [],
      lines: [calcLine()], attachments: [],
    } as SettleApply
    const app = createApp(SettleApplyBlock as never, { apply })
    const el = document.createElement('div')
    document.body.appendChild(el)
    app.mount(el)
    await nextTick()
    const text = (el.textContent ?? '').replace(/\s+/g, ' ')
    expect(text).toContain('计算依据 MONEY_RULE_V1 · 人工覆盖')
    expect(text).toContain('4.81')
    app.unmount()
    el.remove()
  })
})
