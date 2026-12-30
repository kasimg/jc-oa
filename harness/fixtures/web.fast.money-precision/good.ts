// fixture good: 金额展示/加减/比例统一走公共金额模块。
import { moneyFormat, moneySub, effectiveText, pctFromAmount } from '@/biz/money'
import { decFixed } from '@/biz/decimal'

export function amountText(v: string): string {
  return moneyFormat(v)
}

export function priceText(v: string): string {
  return effectiveText(v)
}

export function diffText(a: string, b: string): string {
  return moneySub(a, b)
}

export function rateText(a: string, b: string): string {
  const rate = pctFromAmount(a, b)
  return rate === '' ? '—' : `${decFixed(rate, 2)}%`
}
