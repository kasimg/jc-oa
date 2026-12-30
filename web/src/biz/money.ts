// 全仓金额公共模块 (ADR 0005): Web 主站与供应商门户共用, App 端镜像同名同语义 (app/src/biz/money.ts)。
// 底层复用 decimal.ts 定点十进制; 加减乘保留完整精度, 入账节点 HALF_UP 到分;
// 展示格式化纯字符串运算, 不经过 Number 浮点。
import {
  decAdd,
  decFixed,
  decMul,
  decNumber,
  decRound,
  decShift,
  decSub,
  decText,
  parseDec,
  wanToYuanFixed,
  type Dec,
  type DecLike,
} from './decimal'

export const MONEY_RULE_VERSION = 'MONEY_RULE_V1'
export const MONEY_EMPTY = '—'

const ZERO: Dec = { int: 0n, scale: 0 }
const HALF: Dec = { int: 5n, scale: 1 }
const HUNDRED: Dec = { int: 100n, scale: 0 }

function decOf(v: DecLike): Dec {
  return parseDec(v) ?? ZERO
}

function centsDec(v: DecLike): Dec {
  return decRound(decOf(v), 2)
}

function isBlank(v: DecLike): boolean {
  return v == null || (typeof v === 'string' && v.trim() === '')
}

/** 精确加法 (保留完整精度; 空按 0) → 规范十进制串 */
export function moneyAdd(a: DecLike, b: DecLike): string {
  return decText(decAdd(decOf(a), decOf(b)))
}

/** 精确减法 (保留完整精度; 空按 0) → 规范十进制串 */
export function moneySub(a: DecLike, b: DecLike): string {
  return decText(decSub(decOf(a), decOf(b)))
}

/** 精确汇总 (保留完整精度; 空按 0) → 规范十进制串 */
export function moneySum(values: readonly DecLike[]): string {
  return decText(values.reduce<Dec>((sum, v) => decAdd(sum, decOf(v)), ZERO))
}

/** 入账到分后的差额: cents(a) - cents(b), 固定两位 */
export function moneyDiff(a: DecLike, b: DecLike): string {
  return decFixed(decSub(centsDec(a), centsDec(b)), 2)
}

/** 对账零容差比较: 双方入账到分后相等 (分以下尾数不参与比较) */
export function moneyEqual(a: DecLike, b: DecLike): boolean {
  return decSub(centsDec(a), centsDec(b)).int === 0n
}

/** 金额入账到分后转 number (既有数值接口用; 空按 0) */
export function cents(v: DecLike): number {
  return Number(moneyDiff(v ?? 0, 0))
}

/** 明细金额汇总后入账到分转 number (空表按 0) */
export function centsSum(values: readonly DecLike[]): number {
  return Number(moneyDiff(moneySum(values), 0))
}

/** 两项精确相加后入账到分转 number (空按 0) */
export function centsAdd(a: DecLike, b: DecLike): number {
  return Number(moneyDiff(moneyAdd(a, b), 0))
}

/** 两项精确相减后入账到分转 number (空按 0) */
export function centsSub(a: DecLike, b: DecLike): number {
  return Number(moneyDiff(moneySub(a, b), 0))
}

/** 单行算账输入 (客户/供应商双侧同形: 手填金额优先按 amountEdited 规则判断) */
export interface SettleLineInput {
  qty?: DecLike
  price?: DecLike
  amount?: DecLike
  amountEdited?: boolean
  coef?: DecLike
  bonus?: DecLike
}

/** 单行算账结果: 计算依据 + 规则版本 (与服务端 MoneyCalcBasisView 同字段) */
export interface SettleLineResult {
  ruleVersion: string
  qty: string
  price: string
  amountOverride: string | null
  coef: number
  rawProduct: string
  scaledPreRound: string
  roundedAmount: string
  manualOverride: boolean
  manualAdjustment: string
  finalAmount: string
}

/**
 * 单行统一算账 (客户结算与供应商结算共用): 未提前舍入的 qty×price 或手填覆盖额 → × coef/100
 * → 一次性 HALF_UP 到分 → + 经 HALF_UP 取分的奖惩; 产出计算依据与规则版本号。
 */
export function settleLine(l: SettleLineInput): SettleLineResult {
  const qtyDec = decOf(l.qty)
  const priceDec = parseDec(l.price)
  const given = parseDec(l.amount)
  const manual = given != null && l.amountEdited !== false && (priceDec != null || l.amountEdited === true)
  let effective: Dec
  let rawProduct: Dec
  let amountOverride: string | null = null
  if (manual) {
    effective = given
    rawProduct = given
    amountOverride = decText(given)
  } else if (priceDec == null) {
    effective = ZERO
    rawProduct = ZERO
  } else {
    rawProduct = decMul(qtyDec, priceDec)
    effective = rawProduct
  }
  const coefDec = parseDec(l.coef) ?? HUNDRED
  const coef = decNumber(coefDec)
  const scaledPreRound = decShift(decMul(effective, coefDec), -2)
  const rounded = decRound(scaledPreRound, 2)
  const bonusCents = decRound(decOf(l.bonus), 2)
  const finalDec = decAdd(rounded, bonusCents)
  return {
    ruleVersion: MONEY_RULE_VERSION,
    qty: decText(qtyDec),
    price: priceDec == null ? '' : decText(priceDec),
    amountOverride,
    coef,
    rawProduct: decText(rawProduct),
    scaledPreRound: decText(scaledPreRound),
    roundedAmount: decFixed(rounded, 2),
    manualOverride: manual,
    manualAdjustment: decFixed(bonusCents, 2),
    finalAmount: decFixed(finalDec, 2),
  }
}

export interface HalfSplit {
  mid: string
  end: string
}

/** 50/50 拆批: mid = HALF_UP(total / 2, 2), end = total - mid (奇数分归月中批, mid + end 恒等于总额) */
export function splitHalf(total: DecLike): HalfSplit {
  const totalCents = centsDec(total)
  const mid = decRound(decMul(totalCents, HALF), 2)
  const end = decSub(totalCents, mid)
  return { mid: decFixed(mid, 2), end: decFixed(end, 2) }
}

/** 按百分比算金额: total × pct / 100, HALF_UP 到分 → 规范十进制串; 空/非法 → 空串 */
export function pctAmount(pct: DecLike, total: DecLike): string {
  const p = parseDec(pct)
  const t = parseDec(total)
  if (!p || !t) return ''
  return decText(decRound(decShift(decMul(t, p), -2), 2))
}

function rawScaled(int: bigint, scale: number): string {
  let digits = int.toString()
  while (digits.length <= scale) digits = `0${digits}`
  return scale > 0 ? `${digits.slice(0, digits.length - scale)}.${digits.slice(digits.length - scale)}` : digits
}

function divRoundText(numerator: Dec, denominator: Dec, scale: number): string {
  if (denominator.int === 0n) return ''
  let num = numerator.int * 10n ** BigInt(denominator.scale) * 10n ** BigInt(scale)
  let den = denominator.int * 10n ** BigInt(numerator.scale)
  if (den < 0n) {
    num = -num
    den = -den
  }
  const neg = num < 0n
  const abs = neg ? -num : num
  const q = abs / den
  const r = abs % den
  const rounded = r * 2n >= den ? q + 1n : q
  return decText(`${neg ? '-' : ''}${rawScaled(rounded, scale)}`)
}

/** 金额 → 百分比 (四位小数, HALF_UP): amount / total × 100 → 规范十进制串; 空/总数为 0 → 空串 */
export function pctFromAmount(amount: DecLike, total: DecLike): string {
  const a = parseDec(amount)
  const t = parseDec(total)
  if (!a || !t || t.int === 0n) return ''
  return divRoundText(decMul(a, HUNDRED), t, 4)
}

function grouped(fixed: string): string {
  const neg = fixed.startsWith('-')
  const body = neg ? fixed.slice(1) : fixed
  const dot = body.indexOf('.')
  const intPart = dot < 0 ? body : body.slice(0, dot)
  const fracPart = dot < 0 ? '' : body.slice(dot)
  return `${neg ? '-' : ''}${intPart.replace(/\B(?=(\d{3})+(?!\d))/g, ',')}${fracPart}`
}

/** 千分位金额展示: 固定两位 HALF_UP; 空/非法 → placeholder (默认 —), 零元仍为 0.00 */
export function moneyFormat(v: DecLike, placeholder = MONEY_EMPTY): string {
  if (isBlank(v)) return placeholder
  const d = parseDec(v)
  if (!d) return placeholder
  return grouped(decFixed(d, 2))
}

/** 千分位金额展示: 最多两位小数不补零 (1,234.5 / 1,234) */
export function moneyFormatMax(v: DecLike, placeholder = MONEY_EMPTY): string {
  if (isBlank(v)) return placeholder
  const d = parseDec(v)
  if (!d) return placeholder
  const fixed = decFixed(d, 2)
  const trimmed = fixed.includes('.') ? fixed.replace(/\.?0+$/, '') : fixed
  return grouped(trimmed)
}

/** 图表/结论条金额: HALF_UP 到元 + 千分位 */
export function moneyFormatChart(v: DecLike, placeholder = MONEY_EMPTY): string {
  if (isBlank(v)) return placeholder
  const d = parseDec(v)
  if (!d) return placeholder
  return grouped(decFixed(d, 0))
}

/** 表格金额占位: 空/零元 → placeholder (默认空串), 其余同 moneyFormat */
export function moneyFormatBlank(v: DecLike, placeholder = ''): string {
  if (isBlank(v)) return placeholder
  const d = parseDec(v)
  if (!d || d.int === 0n) return placeholder
  return grouped(decFixed(d, 2))
}

/** 单价展示: ≤2 位小数补足两位 (1.50), >2 位保留完整有效精度 (0.0055); 空/非法 → placeholder */
export function effectiveText(v: DecLike, placeholder = ''): string {
  if (isBlank(v)) return placeholder
  const d = parseDec(v)
  if (!d) return placeholder
  return d.scale <= 2 ? decFixed(d, 2) : decText(d)
}

/** 单价编辑框回显: 去尾零不截断 (1.50 → 1.5, 0.0055 → 0.0055); 空/非法 → 空串 */
export function priceInputText(v: DecLike): string {
  return decText(v)
}

/** 元 → 万元展示值 (仅展示, 精确去尾零不参与后续计算): 12345.67 → 1.234567, 0 → 0 */
export function yuanToWanText(v: DecLike): string {
  const d = parseDec(v)
  if (!d) return ''
  const fixed = decFixed(decShift(d, -4), 6)
  const trimmed = fixed.includes('.') ? fixed.replace(/0+$/, '').replace(/\.$/, '') : fixed
  return trimmed === '-0' ? '0' : trimmed
}

/** 万元登记值 → 元 (参与交易计算前换算): 固定两位小数 */
export function wanToYuanText(v: DecLike): string {
  return wanToYuanFixed(v)
}
