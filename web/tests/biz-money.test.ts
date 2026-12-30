// 全仓金额公共模块单测 (ADR 0005 边界算例, 与服务端 OaMoneyUtilsTest / App biz-money.test.ts 同构):
// 单次舍入单行算账、精确加减汇总与零容差比较、50/50 拆批、合同比例、展示/编辑回显与通用格式化委托。
import { describe, expect, it } from 'vitest'
import {
  MONEY_RULE_VERSION,
  effectiveText,
  moneyAdd,
  moneyDiff,
  moneyEqual,
  moneyFormat,
  moneyFormatBlank,
  moneyFormatChart,
  moneyFormatMax,
  moneySub,
  moneySum,
  pctAmount,
  pctFromAmount,
  priceInputText,
  settleLine,
  splitHalf,
  wanToYuanText,
  yuanToWanText,
} from '@/biz/money'
import { money, money0, moneyChart, moneyMax, moneyText } from '@/utils/format'

describe('统一单行算账 (客户与供应商双侧共用)', () => {
  it('数量 1000 × 单价 0.0055: 不提前舍入单价, 入账 5.50', () => {
    const calc = settleLine({ qty: '1000', price: '0.0055' })
    expect(calc.ruleVersion).toBe(MONEY_RULE_VERSION)
    expect(calc.rawProduct).toBe('5.5')
    expect(calc.scaledPreRound).toBe('5.5')
    expect(calc.roundedAmount).toBe('5.50')
    expect(calc.finalAmount).toBe('5.50')
    expect(calc.manualOverride).toBe(false)
    expect(calc.amountOverride).toBeNull()
    expect(calc.manualAdjustment).toBe('0.00')
  })

  it('数量 1 × 单价 1.0050 × 系数 50%: 客户侧与供应商侧均为 0.50 (单次舍入)', () => {
    const customerSide = settleLine({ qty: 1, price: '1.0050', coef: 50 })
    const supplierSide = settleLine({ qty: 1, price: '1.0050', amount: '', amountEdited: false, coef: 50, bonus: 0 })
    for (const calc of [customerSide, supplierSide]) {
      expect(calc.rawProduct).toBe('1.005')
      expect(calc.scaledPreRound).toBe('0.5025')
      expect(calc.roundedAmount).toBe('0.50')
      expect(calc.finalAmount).toBe('0.50')
      expect(calc.coef).toBe(50)
    }
  })

  it('两行客户结算各 1 × 1.0050: 每行 1.01, 合计 2.02', () => {
    const lines = [
      settleLine({ qty: 1, price: '1.0050', coef: 100 }),
      settleLine({ qty: 1, price: '1.0050', coef: 100 }),
    ]
    expect(lines[0]!.finalAmount).toBe('1.01')
    expect(lines[1]!.finalAmount).toBe('1.01')
    expect(moneySum(lines.map((l) => l.finalAmount))).toBe('2.02')
  })

  it('人工覆盖 10.01、系数 50%、奖惩 -0.20: 5.01 → 最终 4.81 并产出计算依据', () => {
    const calc = settleLine({
      qty: 1, price: '1.0000', amount: '10.01', amountEdited: true, coef: 50, bonus: '-0.20',
    })
    expect(calc.manualOverride).toBe(true)
    expect(calc.amountOverride).toBe('10.01')
    expect(calc.rawProduct).toBe('10.01')
    expect(calc.scaledPreRound).toBe('5.005')
    expect(calc.roundedAmount).toBe('5.01')
    expect(calc.manualAdjustment).toBe('-0.20')
    expect(calc.finalAmount).toBe('4.81')
  })

  it('奖惩 HALF_UP 取分; 零数量含奖惩仍出最终金额; 待定价落地 0.00', () => {
    expect(settleLine({ qty: 0, price: '60', bonus: '0.005' }).finalAmount).toBe('0.01')
    const negative = settleLine({ qty: 1, price: '1', coef: 100, bonus: '-0.005' })
    expect(negative.manualAdjustment).toBe('-0.01')
    expect(negative.finalAmount).toBe('0.99')
    const unpriced = settleLine({ qty: 1, price: '', coef: 100 })
    expect(unpriced.price).toBe('')
    expect(unpriced.finalAmount).toBe('0.00')
  })
})

describe('精确加减汇总、零容差与拆批', () => {
  it('加减汇总保留精确十进制, 零容差比较按分', () => {
    expect(moneyAdd('0.1', '0.2')).toBe('0.3')
    expect(moneySub('100.00', '99.99')).toBe('0.01')
    expect(moneySum(['1.0050', '1.0050'])).toBe('2.01')
    expect(moneyDiff('100.00', '99.99')).toBe('0.01')
    expect(moneyEqual('100.00', '99.99')).toBe(false)
    // 入账前的分以下尾数不参与比较
    expect(moneyDiff('100.004', '100.00')).toBe('0.00')
    expect(moneyEqual('100.004', '100.00')).toBe(true)
    expect(moneyEqual('100.005', '100.00')).toBe(false)
  })

  it('50/50 拆批 100.01: 月中 50.01、月末 50.00, 奇数分归月中批且合计还原', () => {
    const odd = splitHalf('100.01')
    expect(odd).toEqual({ mid: '50.01', end: '50.00' })
    expect(moneyAdd(odd.mid, odd.end)).toBe('100.01')
    expect(splitHalf('100.00')).toEqual({ mid: '50.00', end: '50.00' })
    expect(splitHalf('0.03')).toEqual({ mid: '0.02', end: '0.01' })
  })

  it('合同比例: 按百分比算金额与金额反算比例', () => {
    expect(pctAmount('30', '100000')).toBe('30000')
    expect(pctAmount('33.3333', '100000')).toBe('33333.3')
    expect(pctAmount('50', '1.01')).toBe('0.51')
    expect(pctAmount('', '100000')).toBe('')
    expect(pctFromAmount('30000', '100000')).toBe('30')
    expect(pctFromAmount('33333.33', '100000')).toBe('33.3333')
  })
})

describe('格式化、单价展示/编辑回显与万元换算', () => {
  it('千分位金额不用浮点; 空值与零元区分占位', () => {
    expect(moneyFormat(null)).toBe('—')
    expect(moneyFormat(undefined)).toBe('—')
    expect(moneyFormat('')).toBe('—')
    expect(moneyFormat(0)).toBe('0.00')
    expect(moneyFormat('0')).toBe('0.00')
    expect(moneyFormat('0.00')).toBe('0.00')
    expect(moneyFormat('12345.67')).toBe('12,345.67')
    expect(moneyFormat('-1234.5')).toBe('-1,234.50')
    expect(moneyFormat('1.005')).toBe('1.01')
    expect(moneyFormat('abc')).toBe('—')
    expect(moneyFormat(null, '')).toBe('')
    expect(moneyFormatBlank(null)).toBe('')
    expect(moneyFormatBlank(0)).toBe('')
    expect(moneyFormatBlank('0.00')).toBe('')
    expect(moneyFormatBlank(12000)).toBe('12,000.00')
    expect(moneyFormatMax(1234.5)).toBe('1,234.5')
    expect(moneyFormatMax(1234)).toBe('1,234')
    expect(moneyFormatMax('1.005')).toBe('1.01')
    expect(moneyFormatChart(1234.5)).toBe('1,235')
    expect(moneyFormatChart(1234.4)).toBe('1,234')
    expect(moneyFormatChart(null)).toBe('—')
  })

  it('单价展示不超两位补足两位、超两位保留完整精度; 编辑回显去尾零不截断', () => {
    expect(effectiveText('1.50')).toBe('1.50')
    expect(effectiveText(1.5)).toBe('1.50')
    expect(effectiveText('0.0055')).toBe('0.0055')
    expect(effectiveText('1.0050')).toBe('1.005')
    expect(effectiveText(null)).toBe('')
    expect(effectiveText(0)).toBe('0.00')
    expect(effectiveText('', '价未定')).toBe('价未定')
    expect(priceInputText('1.50')).toBe('1.5')
    expect(priceInputText('0.0055')).toBe('0.0055')
    expect(priceInputText('1.0050')).toBe('1.005')
    expect(priceInputText(null)).toBe('')
  })

  it('万元展示换算精确可逆且不丢元尾数', () => {
    expect(yuanToWanText('12345.67')).toBe('1.234567')
    expect(yuanToWanText('100.00')).toBe('0.01')
    expect(yuanToWanText('0.00')).toBe('0')
    expect(yuanToWanText(null)).toBe('')
    expect(wanToYuanText('1.5')).toBe('15000.00')
    expect(wanToYuanText('0.0055')).toBe('55.00')
    expect(wanToYuanText(null)).toBe('')
  })
})

describe('既有通用金额格式化函数委托十进制公共模块 (行为兼容, 无浮点舍入偏差)', () => {
  it('moneyText / money 千分位两位小数, 1.005 走十进制 HALF_UP = 1.01', () => {
    expect(moneyText('12345.67')).toBe('12,345.67')
    expect(moneyText(null)).toBe('0.00')
    expect(moneyText('')).toBe('0.00')
    expect(moneyText('abc')).toBe('—')
    expect(moneyText('1.005')).toBe('1.01')
    expect(money(1.005)).toBe('1.01')
    expect(money(12345.67)).toBe('12,345.67')
  })

  it('money0 / moneyMax / moneyChart 保持存量口径', () => {
    expect(money0(null)).toBe('')
    expect(money0(0)).toBe('')
    expect(money0(12000)).toBe('12,000.00')
    expect(moneyMax(1234.5)).toBe('1,234.5')
    expect(moneyMax(1234)).toBe('1,234')
    expect(moneyMax(1234.567)).toBe('1,234.57')
    expect(moneyChart(1234.5)).toBe('1,235')
    expect(moneyChart(1234.4)).toBe('1,234')
    expect(moneyChart(null)).toBe('—')
  })
})
