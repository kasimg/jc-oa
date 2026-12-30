// 十进制金额规则单测 (ADR 0005 / 票 01 算例 P01-P04):
// 客户结算逐行 qty×ar HALF_UP 到分后合计; 供应商保留未舍入乘积, 乘系数 HALF_UP 取分再加奖惩;
// Web 预览与供应商门户共用同一口径; 单据合计始终等于已确认明细金额之和。
import { describe, expect, it } from 'vitest'
import {
  decAdd,
  decDiv,
  decFixed,
  decMul,
  decNumber,
  decRound,
  decShift,
  decText,
  moneyFixed,
  parseDec,
  wanToYuanFixed,
} from '@/biz/decimal'
import { applyTotal, lineScaled, lineTotal, lineEff, linesTotal } from '@/biz/settle'
import { cents, centsAdd, centsSub, centsSum } from '@/biz/money'
import {
  customerLineAmount,
  customerLineCoef,
  customerLineFinal,
  customerLineScaled,
  customerTotal,
  customerMonthTotal,
  customerTotals,
  round2,
} from '@/biz/settleCustomer'
import { autoAmount } from '@/biz/settle'
import { money } from '@/utils/format'
import type { SettleApply, SettleLine } from '@/data/settles'

const line = (over: Partial<SettleLine>): SettleLine => ({
  type: '标注', unit: '条', stage: '', qty: 0, price: '', amount: 0, bonus: 0, note: '', ...over,
})

describe('十进制基础规则', () => {
  it('金额默认两位小数, 单价和数量省略无效尾零', () => {
    expect(decFixed('5.5', 2)).toBe('5.50')
    expect(decFixed('1.005', 2)).toBe('1.01')
    expect(decFixed('-0.005', 2)).toBe('-0.01')
    expect(decText('1.0050')).toBe('1.005')
    expect(decText('1000.00')).toBe('1000')
  })

  it('万元资料字段换算为元 (仅在展示/计算前换算, 不参与后续计算)', () => {
    expect(wanToYuanFixed('1.5')).toBe('15000.00')
    expect(wanToYuanFixed('0.0055')).toBe('55.00')
  })

  it('十进制除法 HALF_UP 到指定小数位且除零返回 null', () => {
    expect(decFixed(decDiv('51000', '1.06', 2)!, 2)).toBe('48113.21')
    expect(decFixed(decDiv('-1', '3', 2)!, 2)).toBe('-0.33')
    expect(decDiv('1', '0', 2)).toBeNull()
  })

  it('金额公共模块 cents 系列十进制汇总/加减, 不产生浮点尾部', () => {
    expect(cents('1.005')).toBe(1.01)
    expect(centsSum(['0.1', '0.2'])).toBe(0.3)
    expect(centsAdd('0.1', '0.2')).toBe(0.3)
    expect(centsSub('0.3', '0.1')).toBe(0.2)
    expect(customerMonthTotal(100, [{ id: 'p1', amount: 40 }], 'p1', '10.005')).toBe(70.01)
  })

  it('parseDec 拒绝孤立小数点，仅在小数点后紧跟数字时补前导零', () => {
    expect(parseDec('.')).toBeNull()
    expect(parseDec('-')).toBeNull()
    expect(parseDec('-.')).toBeNull()
    expect(parseDec('+.')).toBeNull()
    expect(parseDec('+.')).toBeNull()
    expect(decText('.5')).toBe('0.5')
    expect(decText('-.5')).toBe('-0.5')
    expect(decText('+.5')).toBe('0.5')
  })

  it('parseDec 科学计数法指数有安全上下限，越界返回 null 而非大整数异常', () => {
    expect(decText('1e2')).toBe('100')
    expect(decText('1e-2')).toBe('0.01')
    expect(decText('1e308')).toBe('1' + '0'.repeat(308))
    expect(decText('1e-308')).toBe('0.' + '0'.repeat(307) + '1')
    expect(parseDec('1e309')).toBeNull()
    expect(parseDec('1e-309')).toBeNull()
    expect(parseDec('1e999999999999')).toBeNull()
  })
})

describe('P01-P04 跨端金额算例', () => {
  it('P01 数量 1,000、单价 0.0055 元: 行金额 5.50 元 (不提前舍入单价)', () => {
    expect(customerLineAmount(1000, '0.0055')).toBe(5.5)
    expect(moneyFixed(decMul(parseDec('1000')!, parseDec('0.0055')!))).toBe('5.50')
    expect(money(customerLineAmount(1000, '0.0055'))).toBe('5.50')
  })

  it('P02 供应商数量 1、单价 1.0050、系数 50%: 原始乘积 1.0050, 中间值 0.5025, 入账 0.50', () => {
    const raw = decMul(parseDec('1')!, parseDec('1.0050')!)
    expect(decFixed(raw, 4)).toBe('1.0050')
    const preRound = decShift(decMul(raw, parseDec('50')!), -2)
    expect(decText(preRound)).toBe('0.5025')
    expect(decFixed(decRound(preRound, 2), 2)).toBe('0.50')
    const l = line({ qty: 1, price: 1.005, amount: '', coef: 50, bonus: 0, amountEdited: false })
    expect(lineEff(l)).toBe(1.005)
    expect(lineScaled(l)).toBe(0.5)
    expect(lineTotal(l)).toBe(0.5)
  })

  it('P05 客户侧系数单次舍入: 数量 1、单价 1.0050、系数 50% → 0.50 (与服务端一致)', () => {
    expect(customerLineScaled(1, '1.0050', 50)).toBe(0.5)
    expect(customerLineFinal({ qty: 1, ar: 1.005, coef: 50, bonus: 0 })).toBe(0.5)
    expect(customerTotal([{ qty: 1, ar: 1.005, coef: 50, bonus: 0 }])).toBe(0.5)
  })

  it('P03 客户结算两行、每行数量 1、单价 1.0050: 每行 1.01, 合计 2.02', () => {
    expect(customerLineAmount(1, '1.0050')).toBe(1.01)
    expect(customerLineAmount(1, '1.0050')).toBe(1.01)
    expect(customerTotal([{ qty: 1, ar: '1.0050' }, { qty: 1, ar: '1.0050' }])).toBe(2.02)
    expect(round2(2.005)).toBe(2.01)
  })

  it('客户侧系数/奖惩: 行小计 = ROUND(行金额×系数/100,2)+奖惩, 整单 = Σ行小计', () => {
    expect(customerLineScaled(1000, '4.3505', 95)).toBe(4132.98)
    expect(customerLineFinal({ qty: 1000, ar: '4.3505', coef: 95 })).toBe(4132.98)
    expect(customerLineFinal({ qty: 2000, ar: 5, coef: 90, bonus: 200 })).toBe(9200)
    expect(customerLineFinal({ qty: 500, ar: 10, coef: 95, bonus: -150 })).toBe(4600)
    expect(customerLineFinal({ qty: 0, ar: 60, coef: '', bonus: 100 })).toBe(100)
    expect(customerTotals([
      { qty: 2000, ar: 5, coef: 90, bonus: 200 },
      { qty: 1000, ar: '4.3505', coef: 95 },
      { qty: 500, ar: 10, coef: 95, bonus: -150 },
      { qty: 0, ar: 60, coef: '', bonus: 100 },
    ])).toEqual({ amount: 19350.5, scaled: 17882.98, bonus: 150, final: 18032.98 })
    expect(customerTotal([
      { qty: 1, ar: 10, coef: 50, bonus: -5 },
    ])).toBe(0)
    // C-06: 空白字符串系数与后端一致归一 100 (禁被 Number('   ') 误算为 0)
    expect(customerLineCoef('   ')).toBe(100)
    // C-35: 多期不同系数聚合行 (coef: null) 信任已落库 finalAmount
    expect(customerLineFinal({ qty: 200, ar: 1, coef: null, bonus: 0, finalAmount: 180 })).toBe(180)
    expect(customerTotals([{ qty: 200, ar: 1, coef: null, bonus: 0, finalAmount: 180 }]))
      .toEqual({ amount: 200, scaled: 180, bonus: 0, final: 180 })
  })

  it('P04 供应商人工覆盖 10.01、系数 50%、奖惩 -0.20: 乘系数 5.01, 最终 4.81', () => {
    const l = line({ qty: 1, price: 1, amount: 10.01, coef: 50, bonus: -0.2, amountEdited: true })
    expect(lineEff(l)).toBe(10.01)
    expect(lineScaled(l)).toBe(5.01)
    expect(lineTotal(l)).toBe(4.81)
    expect(linesTotal([l]).toFixed(2)).toBe('4.81')
  })
})

describe('单据合计等于已确认明细金额之和', () => {
  it('已确认行优先取落库 finalAmount, 预览与保存重读一致', () => {
    const confirmed = [
      line({ qty: 1, price: 1.005, amount: 1.005, coef: 50, bonus: 0, amountEdited: false, finalAmount: 0.5 }),
      line({ qty: 1, price: 1, amount: 10.01, coef: 50, bonus: -0.2, amountEdited: true, finalAmount: 4.81 }),
    ]
    expect(linesTotal(confirmed)).toBe(5.31)
    const a = { id: 'SA-1', sup: 'S001', month: '2026-12', state: '已结算', lines: confirmed } as SettleApply
    expect(applyTotal(a)).toBe(5.31)
    // 明细自身求和必须与单据合计完全一致 (不经浮点累加漂移)
    const sum = confirmed.reduce((s, l) => s + Number(l.finalAmount ?? 0), 0)
    expect(decNumber(decAdd(parseDec(sum)!, parseDec('0')!))).toBe(applyTotal(a))
  })

  it('草稿行自动金额按十进制 HALF_UP', () => {
    expect(autoAmount({ qty: '1000', price: '0.0055' })).toBe('5.5')
    expect(autoAmount({ qty: '1', price: '1.0050' })).toBe('1.01')
  })
})
