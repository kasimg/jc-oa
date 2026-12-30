// 结算域·金额口径单源 (刀D1 自 biz/settle.ts 拆出, 纯搬移零行为变化; OPT-13, 借 SRC/biz/settle.js +
// SRC/biz/settleLine.js 的派生函数同位)
// 「同一个金额在看板和详情里算出两个数」是结算最不能出的错: 明细行的有效金额、申请合计与奖惩分列,
// 全仓只此一份, src/data/settles.ts 原样再导出。
// 0924-2 第 8 条加了**系数**: 最终金额 = Σ(结算金额 × 系数% + 奖惩)。SRC 把这一组算式单独抽成
// settleLine.js 叶子模块(bank.js 也要用而 settle.js 反过来 import bank.js, 放一处就成循环引用),
// 教训写在它文件头: 加系数这种改动, 漏一处就是同一张单在两个页面上两个数 —— 所以这里只准有一份,
// 视图与数据层一律调这些函数, 不再自己拼 `amount + bonus`。
// 拆分缘由: settleBill.pendingGeneration 与 settleDocs.billDocRows 双向消费, 留 hub 即成子模块回指环。
import type { SettleApply, SettleLine } from '@/data/settles'
import { decAdd, decMul, decNumber, decRound, decShift, parseDec, type Dec } from './decimal'

const ZERO: Dec = { int: 0n, scale: 0 }
function decOf(v: number | string | '' | null | undefined): Dec {
  return parseDec(v) ?? ZERO
}
function sumDec(values: readonly Dec[]): number {
  return decNumber(values.reduce((s, v) => decAdd(s, v), ZERO))
}

/** 明细行有效金额（结算金额，**未乘系数**）: 人工覆盖 (amountEdited=true) 或已填金额以金额为准;
 *  自动行 (amountEdited=false) / 金额空串按 qty × price 完整乘积现算 (不提前舍入) */
export function lineEff(l: SettleLine): number {
  const auto = l.amountEdited === false || l.amount === ''
  if (!auto) return Number(l.amount)
  return decNumber(decMul(decOf(l.qty), decOf(l.price === '' ? 0 : l.price)))
}
/** 系数（%）默认 100 = 全额。空 / 缺省 / 非数字都按 100 —— **按 0 会把整行金额悄悄抹掉** */
export const COEF_DEFAULT = 100
export function lineCoef(l: Pick<SettleLine, 'coef'> | null | undefined): number {
  const v = (l || {}).coef
  if (v == null || v === '') return COEF_DEFAULT
  const n = Number(v)
  return Number.isFinite(n) ? n : COEF_DEFAULT
}
export function lineBonus(l: Pick<SettleLine, 'bonus'>): number {
  return decNumber(decOf(l.bonus))
}
/** 乘过系数的结算金额（不含奖惩），两位小数 —— 逐行 HALF_UP 取整再相加，合计才和明细表里看到的数一致 */
export function lineScaled(l: SettleLine): number {
  const scaled = decShift(decMul(decOf(lineEff(l)), decOf(lineCoef(l))), -2)
  return decNumber(decRound(scaled, 2))
}
/** 计算依据摘要 (ticket 01/06): 明细小计格下的一句话，规则版本 + 人工覆盖标记 */
export function lineCalcSummary(l: Pick<SettleLine, 'calc'>): string {
  const c = l.calc
  if (!c) return ''
  return `计算依据 ${c.ruleVersion}${c.manualOverride ? ' · 人工覆盖' : ''}`
}
/** 计算依据悬浮明细: 原始乘积/系数舍入前后/人工覆盖与奖惩/最终入账 (规则升级不改写历史确认金额) */
export function lineCalcTip(l: Pick<SettleLine, 'calc' | 'bonus'>): string {
  const c = l.calc
  if (!c) return ''
  const parts = [
    `规则版本 ${c.ruleVersion}`,
    `数量×定价 ${c.qty} × ${c.price || '—'} = ${c.rawProduct}`,
  ]
  if (c.manualOverride) parts.push(`人工覆盖金额 ${c.amountOverride ?? '—'}`)
  parts.push(`系数 ${c.coef ?? COEF_DEFAULT}% → 舍入前 ${c.scaledPreRound} → 舍入后 ${c.roundedAmount}`)
  if (c.manualAdjustment && c.manualAdjustment !== '0.00' && c.manualAdjustment !== '0') {
    parts.push(`奖惩调整 ${c.manualAdjustment}`)
  }
  parts.push(`最终入账 ${c.finalAmount}`)
  return parts.join('；')
}

/** 一行的小计 = 已确认最终金额 (finalAmount) 优先; 否则 结算金额 × 系数% + 奖惩 */
export function lineTotal(l: SettleLine): number {
  if (l.finalAmount != null && l.finalAmount !== '') return decNumber(decOf(l.finalAmount))
  return decNumber(decAdd(decOf(lineScaled(l)), decOf(lineBonus(l))))
}
/** 系数只收 0~100（空 = 未填 = 默认 100，不算错） */
export function coefBad(v: number | '' | null | undefined): boolean {
  if (v === undefined || v === null || v === '') return false
  const n = Number(v)
  return !Number.isFinite(n) || n < 0 || n > 100
}
export function applyQty(a: SettleApply): number {
  return a.lines.reduce((s, l) => s + l.qty, 0)
}
/** 结算金额合计（未乘系数、不含奖惩）—— 明细表「结算金额」那一格的合计 */
export function applyNetAmount(a: SettleApply): number {
  return sumDec(a.lines.map((l) => decOf(lineEff(l))))
}
/** 乘过系数、未加奖惩 */
export function applyScaled(a: SettleApply): number {
  return sumDec(a.lines.map((l) => decOf(lineScaled(l))))
}
export function applyBonus(a: SettleApply): number {
  return sumDec(a.lines.map((l) => decOf(lineBonus(l))))
}
/** 一张申请的最终金额 = Σ 行最终金额 (含系数/奖惩/落库确认金额) —— 看板/详情/月报/结算单四处共用 */
export function applyTotal(a: SettleApply): number {
  return linesTotal(a.lines)
}
/** 明细行数组版 (SRC settleLine.js linesTotal 同位): 发起弹窗里还没落成申请, 只有草稿行 */
export function linesTotal(lines: SettleLine[]): number {
  return sumDec(lines.map((l) => decOf(lineTotal(l))))
}
