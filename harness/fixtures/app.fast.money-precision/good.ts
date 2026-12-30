// fixture good: App 金额展示/差额统一走公共金额模块。
import { moneyFormat, moneySub } from '@/biz/money'

export function amountText(v: string): string {
  return moneyFormat(v)
}

export function diffText(a: string, b: string): string {
  return moneySub(a, b)
}
