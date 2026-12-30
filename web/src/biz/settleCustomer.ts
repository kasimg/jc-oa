// 客户结算纯规则 (§3.3 客户对账改版): 可见性判据 / 月份范围与列表行归一 / 计价行键 pricingKey /
// 执行侧行聚合与差额 / 金额口径 / 保存体校验。
// 视图与 data 层共用同一份口径 (A1: biz 只 import data 类型, 不取值)。
import { money, monthText, nameList } from '@/utils/format'
import { decAdd, decMul, decNumber, decRound, decShift, decSub, parseDec, type Dec } from '@/biz/decimal'
import { cents, centsSub, centsSum, moneyAdd, moneySub } from '@/biz/money'
import type { Project } from '@/data/projects'
import type {
  SaveCustomerLineInput,
  SettleCustomerLine,
  SettleCustomerMonthRow,
  SettleCustomerPeriod,
  SettleCustomerSupplierLine,
} from '@/data/settleCustomer'

/** 叠层缺省档位 (未传 zIndex 时给壳件) */
export const SETTLE_LAYER_BASE_Z = 'z-50'
/** 叠层层级 (Drawer zIndex 透传): 明细抽屉 z-[60], 审批 z-[70], 确认层 z-[80]; 外层列表沿用缺省 z-50 */
export const SETTLE_CUSTOMER_DETAIL_Z = 'z-[60]'
export const SETTLE_CUSTOMER_APPROVAL_Z = 'z-[70]'
export const SETTLE_CUSTOMER_CONFIRM_Z = 'z-[80]'

/** 两位小数 HALF_UP 取整 (十进制精确舍入; 客户结算金额 = ROUND(qty × ar, 2, HALF_UP)) */
export function round2(n: number | string): number {
  return cents(n)
}

/** 当前月份 'YYYY-MM' (月份控件缺省值 / max 上界) */
export function currentMonth(now = new Date()): string {
  return monthText(now)
}

/** 月份是否晚于当月 (前端薄预检; 真闸在后端 STL-0040) */
export function isFutureMonth(month: string, now = new Date()): boolean {
  return month !== '' && month > monthText(now)
}

/** 顶部录入入口默认月份: 最近一个不晚于当月的未录入归属月; 全已录或空表回落当月 */
export function defaultEntryMonth(
  rows: readonly Pick<SettleCustomerMonthRow, 'month' | 'exists' | 'entered'>[],
  now = new Date(),
): string {
  const unentered = rows
    .filter((r) => !(r.entered === true || r.exists) && /^\d{4}-\d{2}$/.test(r.month) && !isFutureMonth(r.month, now))
    .map((r) => r.month)
    .sort((a, b) => b.localeCompare(a))
  return unentered[0] ?? currentMonth(now)
}

/** 顶部选月录入预检: 允许当月及任意历史月, 拦截空值、格式错误与晚于当月月份 */
export function entryMonthInputError(rawMonth: string, now = new Date()): string {
  const month = rawMonth.trim()
  if (!/^\d{4}-\d{2}$/.test(month)) return '请选择客户结算归属月'
  if (isFutureMonth(month, now)) return '客户结算月份不能晚于当月'
  return ''
}

/** 可见性判据: admin 恒可见; 项目商务负责人名单 (biz_owners/biz_owner) 或财务基线入口可见 (真授权在后端) */
export function canSettleCustomer(
  p: Pick<Project, 'bizOwners' | 'bizOwner'> | null | undefined,
  me: string,
  admin: boolean,
  base?: string,
): boolean {
  if (admin) return true
  if (base === 'finance') return true
  const name = me.trim()
  if (!p || !name) return false
  return nameList(p.bizOwners, p.bizOwner).includes(name)
}

/** 含税总额上限 (与服务端 NUMERIC(16,2) 同上限) */
const MAX_GROSS_DEC = parseDec('99999999999999.99')!

/** 含税总额输入校验 (与服务端 STL-0060/STL-0005 同判据): 空/非数字/负数/超上限拒 */
export function grossInputError(raw: number | string | null | undefined): string {
  const value = parseDec(raw ?? '')
  if (value == null || value.int < 0n) return '含税总额须填写大于等于 0 的金额'
  if (decSub(value, MAX_GROSS_DEC).int > 0n) return '含税总额超出金额上限'
  return ''
}

/** 录入方式文案 (与服务端 SettleCustomerPeriodMapping 同口径) */
export function entryModeLabel(mode: string | null | undefined): string {
  return mode === 'gross' ? '含税总额' : '明细'
}

/** 单行客户结算金额 (十进制) = ROUND(qty × ar, 2, HALF_UP); ar 空按 0 */
function customerLineDec(qty: number | string, ar: number | '' | string | null | undefined): Dec {
  const q = parseDec(qty) ?? parseDec(0)!
  const a = ar === '' || ar == null ? parseDec(0)! : parseDec(ar)
  return decRound(decMul(q, a ?? parseDec(0)!), 2)
}

/** 单行客户结算金额 = ROUND(qty × ar, 2, HALF_UP); ar 空按 0 */
export function customerLineAmount(qty: number | string, ar: number | '' | string | null | undefined): number {
  return decNumber(customerLineDec(qty, ar))
}

/** 客户侧系数缺省 100 (= 全额); 空/缺省/非数字都按 100 (与执行侧 COEF_DEFAULT 同义) */
const CUSTOMER_COEF_DEFAULT = 100

export function customerLineCoef(v: number | '' | string | null | undefined): number {
  if (v == null || (typeof v === 'string' && v.trim() === '')) return CUSTOMER_COEF_DEFAULT
  const n = Number(v)
  return Number.isFinite(n) ? n : CUSTOMER_COEF_DEFAULT
}

/** 客户侧奖惩 (奖+/罚-); 空/缺省按 0 */
export function customerLineBonus(v: number | '' | string | null | undefined): number {
  if (v === '' || v == null) return 0
  const d = parseDec(v)
  return d == null ? 0 : decNumber(decRound(d, 2))
}

function customerLineScaledDec(qty: number | string, ar: number | '' | string | null | undefined,
  coef: number | '' | string | null | undefined): Dec {
  // 未提前舍入的 qty×ar 直接乘系数, 入账节点一次性 HALF_UP 取分 (与服务端 OaMoneyUtils.settleLine 同式)
  const q = parseDec(qty) ?? parseDec(0)!
  const a = ar === '' || ar == null ? parseDec(0)! : parseDec(ar)
  const raw = decMul(q, a ?? parseDec(0)!)
  return decRound(decShift(decMul(raw, parseDec(customerLineCoef(coef))!), -2), 2)
}

/** 单行乘系数后金额 = ROUND(行金额 × 系数/100, 2, HALF_UP) */
export function customerLineScaled(qty: number | string, ar: number | '' | string | null | undefined,
  coef: number | '' | string | null | undefined): number {
  return decNumber(customerLineScaledDec(qty, ar, coef))
}

function lineScaledAndFinalDec(l: {
  qty: number | string
  ar: number | '' | string | null | undefined
  coef?: number | '' | string | null
  bonus?: number | '' | string | null
  finalAmount?: number
}): { scaled: Dec, bonus: Dec, final: Dec } {
  const bonus = decRound(parseDec(customerLineBonus(l.bonus))!, 2)
  // 多期混合系数聚合行 (coef === null): 直接信任已落库的逐期求和 finalAmount, 避免按单一系数重算失真
  if (l.coef === null && l.finalAmount != null) {
    const finalDec = decRound(parseDec(l.finalAmount)!, 2)
    return { scaled: decSub(finalDec, bonus), bonus, final: finalDec }
  }
  const scaled = customerLineScaledDec(l.qty, l.ar, l.coef)
  return { scaled, bonus, final: decAdd(scaled, bonus) }
}

/** 单行最终入账金额 = 行小计 = 乘系数后取分 + 奖惩 (逐行取整后相加) */
export function customerLineFinal(l: {
  qty: number | string
  ar: number | '' | string | null | undefined
  coef?: number | '' | string | null
  bonus?: number | '' | string | null
  finalAmount?: number
}): number {
  return decNumber(lineScaledAndFinalDec(l).final)
}

interface CustomerSettlementTotals {
  amount: number
  scaled: number
  bonus: number
  final: number
}

/** 明细行四项合计 (客户金额/×系数后/奖惩/最终), 逐行取整后十进制精确求和 */
export function customerTotals(lines: ReadonlyArray<{
  qty: number | string
  ar: number | '' | string | null | undefined
  coef?: number | '' | string | null
  bonus?: number | '' | string | null
  finalAmount?: number
}>): CustomerSettlementTotals {
  let amount = parseDec(0)!
  let scaled = parseDec(0)!
  let bonus = parseDec(0)!
  let final = parseDec(0)!
  for (const l of lines) {
    const a = customerLineDec(l.qty, l.ar)
    const parts = lineScaledAndFinalDec(l)
    amount = decAdd(amount, a)
    scaled = decAdd(scaled, parts.scaled)
    bonus = decAdd(bonus, parts.bonus)
    final = decAdd(final, parts.final)
  }
  return {
    amount: decNumber(amount), scaled: decNumber(scaled), bonus: decNumber(bonus), final: decNumber(final),
  }
}

/** 合计 = Σ 行最终入账金额 (与 amount_total 同口径; 默认系数 100/奖惩 0 时等于 Σ 行金额) */
export function customerTotal(
  lines: ReadonlyArray<{
    qty: number | string
    ar: number | '' | string | null | undefined
    coef?: number | '' | string | null
    bonus?: number | '' | string | null
    finalAmount?: number
  }>,
): number {
  return customerTotals(lines).final
}

/** 计价行键单源 = 5 元组去空白后的 JSON 数组串 [客户环节, 数据类型, 单位, 队列, 计价备注] */
interface PricingKeyParts {
  customerStageId?: string | null
  type?: string | null
  unit?: string | null
  queue?: string | null
  pricingRemark?: string | null
}

export function pricingKeyOf(line: PricingKeyParts): string {
  const clean = (v: string | null | undefined): string => String(v ?? '').trim()
  return JSON.stringify([
    clean(line.customerStageId),
    clean(line.type),
    clean(line.unit),
    clean(line.queue),
    clean(line.pricingRemark),
  ])
}

/** 月份倒序范围: 当前月 → 开始月 ('YYYY-MM-DD' 取前 7 位); 开始月缺失/晚于当前只回当前月 */
export function monthRangeOf(started: string, current: string): string[] {
  const cur = /^\d{4}-\d{2}$/.test(current) ? current : ''
  if (!cur) return []
  const start = String(started).slice(0, 7)
  if (!/^\d{4}-\d{2}$/.test(start) || start > cur) return [cur]
  const [sy, sm] = start.split('-').map(Number) as [number, number]
  const [cy, cm] = cur.split('-').map(Number) as [number, number]
  const out: string[] = []
  let y = cy
  let m = cm
  while (y > sy || (y === sy && m >= sm)) {
    out.push(`${y}-${String(m).padStart(2, '0')}`)
    m -= 1
    if (m === 0) {
      m = 12
      y -= 1
    }
  }
  return out
}

/** 月份列表行: 范围月 ∪ 已存月份 (已存早于开始月也并入), 逐月倒序当月置顶 */
export function monthRowsOf(
  months: readonly string[],
  stored: readonly SettleCustomerMonthRow[],
): SettleCustomerMonthRow[] {
  const byMonth = new Map(stored.map((r) => [r.month, r]))
  const all = new Set<string>(months.filter(Boolean))
  for (const r of stored) if (r.month) all.add(r.month)
  return [...all].sort((a, b) => b.localeCompare(a)).map((month) => {
    const hit = byMonth.get(month)
    if (!hit) return { month, exists: false, total: 0, updatedAt: '', applyState: null }
    return {
      month,
      exists: hit.exists === true,
      total: round2(Number(hit.total) || 0),
      updatedAt: String(hit.updatedAt),
      applyState: hit.applyState ?? null,
    }
  })
}

/** 客户计价行主键单源: customerPricingId 优先 (存量回退 pricingKey) */
export function customerLineKeyOf(
  l: { customerPricingId?: string | null, pricingKey?: string | null },
): string {
  return String(l.customerPricingId ?? '').trim() || String(l.pricingKey ?? '')
}

/** 执行侧行按客户计价行归属归组 (保持供应商行原序) */
export function groupSupplierLines(
  lines: readonly SettleCustomerSupplierLine[],
): Map<string, SettleCustomerSupplierLine[]> {
  const out = new Map<string, SettleCustomerSupplierLine[]>()
  for (const l of lines) {
    const key = customerLineKeyOf(l)
    const list = out.get(key)
    if (list) list.push(l)
    else out.set(key, [l])
  }
  return out
}

/** 单个客户计价行的供应商金额合计 (无匹配行 = 0) */
export function supplierAmountByKey(
  lines: readonly SettleCustomerSupplierLine[],
  key: string,
): number {
  return centsSum(lines.filter((l) => customerLineKeyOf(l) === key).map((l) => l.amount))
}

/** 执行侧合计 = Σ 各供应商行有效金额 */
export function supplierTotalOf(lines: readonly SettleCustomerSupplierLine[]): number {
  return centsSum(lines.map((l) => l.amount))
}

/** 行/合计差额 = 当前客户金额 − 供应商金额 */
export function customerDiff(customerAmount: number | string, supplierAmount: number | string): number {
  return centsSub(customerAmount, supplierAmount)
}

/** 带符号金额文本 (正数前置 '+', 零或负数沿用 money() 输出; null/undefined 返回 '—') */
export function signedMoney(v: number | null | undefined): string {
  if (v === null || v === undefined) return '—'
  return `${v > 0 ? '+' : ''}${money(v)}`
}

/** 差额涨跌语义色类 (正数 text-up, 负数 text-down, 零或空 text-ink) */
export function diffClass(v: number | null | undefined): string {
  if (v === null || v === undefined || v === 0) return 'text-ink'
  return v > 0 ? 'text-up' : 'text-down'
}

/** 明细表格单元格草稿 (编号输入保留原始字符串; 系数 100/奖惩 0 留空走占位符) */
export interface CustomerCellDraft {
  ar: string
  qty: string
  coef: string
  bonus: string
  remark: string
}

export function customerCellDraftOf(l: SettleCustomerLine): CustomerCellDraft {
  const coef = l.coef === '' || l.coef == null ? 100 : Number(l.coef)
  const bonus = l.bonus === '' || l.bonus == null ? 0 : Number(l.bonus)
  return {
    ar: l.ar === '' ? '' : String(l.ar),
    qty: String(l.qty),
    coef: coef === 100 ? '' : String(l.coef),
    bonus: bonus === 0 ? '' : String(l.bonus),
    remark: l.remark,
  }
}

/** 编辑行 → 保存体 (带原行 id 保留身份; ar 空串交 null 回落配置 AR; 系数/奖惩空串落默认 100/0) */
export function toSaveLines(lines: ReadonlyArray<SettleCustomerLine>): SaveCustomerLineInput[] {
  return lines.map((l) => ({
    ...(l.id ? { id: l.id } : {}),
    ...(l.customerPricingId ? { customerPricingId: l.customerPricingId } : {}),
    pricingKey: l.pricingKey,
    ar: l.ar === '' ? null : Number(l.ar),
    qty: Number(l.qty) || 0,
    coef: customerLineCoef(l.coef),
    bonus: customerLineBonus(l.bonus),
    remark: l.remark.trim(),
  }))
}

/** 保存前薄校验: 返回首条人话错误, 空串 = 通过 (同计价项可多行; 负数/非数字/系数越界/最终合计负 拒, 真闸在后端) */
export function customerInputError(
  lines: ReadonlyArray<{
    id?: string
    customerPricingId?: string
    pricingKey: string
    qty: number
    ar: number | '' | null | undefined
    coef?: number | '' | null
    bonus?: number | '' | null
  }>,
): string {
  for (const l of lines) {
    if (!Number.isFinite(Number(l.qty)) || Number(l.qty) < 0) return '数量不能为负数'
    if (l.ar !== '' && l.ar !== null && (!Number.isFinite(Number(l.ar)) || Number(l.ar) < 0)) return 'AR 不能为负数'
    if (l.coef !== '' && l.coef != null) {
      const c = Number(l.coef)
      if (!Number.isFinite(c) || !Number.isInteger(c) || c < 0 || c > 100) return '系数须为 0~100 的整数'
    }
    if (l.bonus !== '' && l.bonus != null && !Number.isFinite(Number(l.bonus))) return '奖惩金额须为数字'
  }
  if (customerTotals(lines).final < 0) return '最终客户合计不能小于 0'
  return ''
}

// —— 客户结算期与周期纯规则 (ticket 03) ——

/** 待核实字段展示文案 (服务端 pendingVerify 键 → 中文) */
const PENDING_VERIFY_LABELS: Record<string, string> = {
  startOn: '开始日期',
  endOn: '结束日期',
  owner: '负责人',
  customer: '客户',
  project: '项目',
  industry: '行业',
  tags: '标签',
}

export function pendingVerifyText(keys: readonly string[] | undefined): string {
  return (keys ?? []).map((k) => PENDING_VERIFY_LABELS[k] ?? k).join('、')
}

/** 项目结算周期文案 (与服务端 SettleCustomerPeriodMapping.cycleLabel 同源) */
export function cycleLabelOf(type: string, startDay?: number | null, endDay?: number | null): string {
  if (type === 'manual') return '手动指定'
  if (type !== 'custom') return '自然月结'
  const s = startDay ?? 21
  const e = endDay ?? 20
  if (s === e) return `每月${s}日`
  return e < s ? `每月${s}日至次月${e}日` : `每月${s}日至${e}日`
}

/** 周期保存前校验 (与服务端 STL-0057 同判据; 仅自然月/跨月/手动指定, 跨月缺省 21/20) */
export function cycleInputError(type: string, startDay?: number | null, endDay?: number | null): string {
  if (type !== 'monthly' && type !== 'custom' && type !== 'manual') return '请选择有效的客户结算周期'
  if (type !== 'custom') return ''
  if (startDay == null && endDay == null) return ''
  const okDay = (d: number | null | undefined): boolean => d != null && Number.isInteger(d) && d >= 1 && d <= 31
  if (!okDay(startDay) || !okDay(endDay)) return '自定义区间须填写 1~31 的起止日'
  return ''
}

/** 跨月默认起止日: 上月 21 日至本月 20 日 */
export const CYCLE_CUSTOM_DEFAULT_START = 21
export const CYCLE_CUSTOM_DEFAULT_END = 20

/** 周期归一为落库起止日 (跨月缺省补 21/20, 其余置空) */
export function cycleDaysOf(type: string, startDay?: number | null, endDay?: number | null):
  { startDay: number | null; endDay: number | null } {
  if (type !== 'custom') return { startDay: null, endDay: null }
  return {
    startDay: startDay ?? CYCLE_CUSTOM_DEFAULT_START,
    endDay: endDay ?? CYCLE_CUSTOM_DEFAULT_END,
  }
}

function daysInMonth(year: number, month: number): number {
  return new Date(Date.UTC(year, month, 0)).getUTCDate()
}

const pad2 = (n: number): string => String(n).padStart(2, '0')

/**
 * 项目周期下某归属月的期间预览 (与服务端录入规则一致): 自然月 = 当月首末日;
 * 跨月 (结束日 < 起始日) = 上月起始日至本月结束日, 否则同月起止; 手动指定返回 null 不伪造日期。
 */
export function cyclePeriodOf(
  type: string, startDay: number | null | undefined, endDay: number | null | undefined, month: string,
): { startOn: string; endOn: string } | null {
  if (!/^\d{4}-\d{2}$/.test(month) || type === 'manual') return null
  const [year, mon] = month.split('-').map(Number) as [number, number]
  if (mon < 1 || mon > 12) return null
  if (type !== 'custom') {
    return { startOn: `${month}-01`, endOn: `${month}-${pad2(daysInMonth(year, mon))}` }
  }
  const s = startDay ?? CYCLE_CUSTOM_DEFAULT_START
  const e = endDay ?? CYCLE_CUSTOM_DEFAULT_END
  if (!Number.isInteger(s) || !Number.isInteger(e) || s < 1 || s > 31 || e < 1 || e > 31) return null
  let startYear = year
  let startMon = mon
  if (e < s) {
    startMon -= 1
    if (startMon === 0) {
      startMon = 12
      startYear -= 1
    }
  }
  const startDate = Math.min(s, daysInMonth(startYear, startMon))
  const endDate = Math.min(e, daysInMonth(year, mon))
  return {
    startOn: `${startYear}-${pad2(startMon)}-${pad2(startDate)}`,
    endOn: `${month}-${pad2(endDate)}`,
  }
}

/** 连续月份预览行: 从 fromMonth 起逐月; 手动指定 startOn/endOn 留空 (不伪造日期) */
export function cyclePreviewRows(
  type: string, startDay: number | null | undefined, endDay: number | null | undefined,
  fromMonth: string, count = 3,
): Array<{ month: string; startOn: string; endOn: string }> {
  const match = /^(\d{4})-(\d{2})$/.exec(fromMonth)
  if (!match) return []
  let year = Number(match[1])
  let mon = Number(match[2])
  const out: Array<{ month: string; startOn: string; endOn: string }> = []
  for (let i = 0; i < count; i += 1) {
    const month = `${year}-${pad2(mon)}`
    const period = cyclePeriodOf(type, startDay, endDay, month)
    out.push({ month, startOn: period?.startOn ?? '', endOn: period?.endOn ?? '' })
    mon += 1
    if (mon === 13) {
      mon = 1
      year += 1
    }
  }
  return out
}

/** 同起止日期 (含空值相等) */
export function sameDateRange(aStart: string, aEnd: string, bStart: string, bEnd: string): boolean {
  return aStart.trim() === bStart.trim() && aEnd.trim() === bEnd.trim()
}

/** 归属月占用状态: empty 空月可录入 / single 正常单张 / legacy-multi 升级前同月多笔 */
export type SettleMonthState = 'empty' | 'single' | 'legacy-multi'

export function monthStateOf(
  periods: readonly SettleCustomerPeriod[] | null | undefined,
): SettleMonthState {
  const count = periods?.length ?? 0
  if (count === 0) return 'empty'
  return count > 1 ? 'legacy-multi' : 'single'
}

/** 归属月已被占用时的新建/迁入冲突文案 (与服务端 STL-0063 同式) */
export function monthConflictMessage(
  record: Pick<SettleCustomerPeriod, 'id'>,
  month: string,
): string {
  return `该项目该归属月已有客户结算记录（记录 #${record.id}，归属月 ${month}），请更正原记录`
}

/** 结算期明细 → 编辑行 (切换结算期回填; 保留行 id 供原行更正) */
export function periodDraftLines(period: SettleCustomerPeriod): SettleCustomerLine[] {
  return period.lines.map((l) => ({
    id: l.id,
    customerPricingId: l.customerPricingId,
    pricingKey: l.pricingKey,
    customerStageId: l.customerStageId,
    customerStageName: l.customerStageName,
    stage: l.stage,
    type: l.type,
    unit: l.unit,
    queue: l.queue,
    pricingRemark: l.pricingRemark,
    ar: l.ar,
    qty: l.qty,
    amount: l.amount,
    coef: l.coef,
    bonus: l.bonus,
    finalAmount: l.finalAmount,
    remark: l.remark,
    diff: null,
    calc: l.calc,
  }))
}

/** 新增结算期模板: 保留计价行与承接价, 数量金额备注清零, 系数/奖惩回默认 (不带原行 id) */
export function blankLinesOf(lines: readonly SettleCustomerLine[]): SettleCustomerLine[] {
  return lines.map((l) => ({
    ...l, id: undefined, rowKey: undefined, qty: 0, amount: 0,
    coef: CUSTOMER_COEF_DEFAULT, bonus: 0, finalAmount: 0,
    remark: '', details: [], diff: null,
  }))
}

/** 已有计价项增加一行: 复制该行计价条件, 新行无 id 独立填写 (不修改项目计价配置) */
export function addSplitLineOf(line: SettleCustomerLine, rowKey: string): SettleCustomerLine {
  return {
    ...line, id: undefined, rowKey, qty: 0, amount: 0, coef: CUSTOMER_COEF_DEFAULT, bonus: 0,
    finalAmount: 0, remark: '', details: [], diff: null,
  }
}

type EffectLine = {
  pricingKey: string
  ar: number | '' | null | undefined
  qty: number
  coef?: number | '' | null
  bonus?: number | '' | null
  remark?: string | null
}

function effectSig(rows: readonly EffectLine[]): string {
  return rows.map((l) => [
    l.pricingKey, Number(l.qty) || 0,
    l.ar === '' || l.ar == null ? '' : Number(l.ar),
    customerLineCoef(l.coef), customerLineBonus(l.bonus),
    String(l.remark ?? '').trim(),
  ].join('|')).join('\n')
}

/** 整月客户合计: 多期时 = 月合计 − 被编辑期已存额 + 当前编辑额; 无期记录时沿用当前合计 */
export function customerMonthTotal(
  viewTotal: number | string | null | undefined,
  periods: readonly { id: string, amount: number }[] | null | undefined,
  editingId: string,
  currentTotal: number | string,
): number {
  if (!periods || periods.length === 0) return cents(currentTotal)
  const stored = editingId ? periods.find((p) => p.id === editingId) : undefined
  const base = moneySub(viewTotal ?? 0, stored ? stored.amount : 0)
  return Number(moneyAdd(base, cents(currentTotal)))
}

/** 更正敏感字段是否变化 (归属月/起止日期/录入方式/明细金额或含税总额; 决定原因必填) */
export function periodSensitiveChanged(
  existing: SettleCustomerPeriod | null | undefined,
  month: string,
  startOn: string,
  endOn: string,
  lines: readonly (EffectLine & { amount?: number })[],
  mode: 'detail' | 'gross' = 'detail',
  grossTotal?: number | string | null,
): boolean {
  if (!existing) return false
  if (existing.attributionMonth !== month) return true
  if (!sameDateRange(existing.startOn, existing.endOn, startOn, endOn)) return true
  const oldMode = existing.mode === 'gross' ? 'gross' : 'detail'
  if (oldMode !== mode) return true
  if (mode === 'gross') {
    const next = parseDec(grossTotal ?? '') ?? parseDec(0)!
    const prev = parseDec(existing.amount) ?? parseDec(0)!
    return decSub(decRound(next, 2), decRound(prev, 2)).int !== 0n
  }
  const oldLines = existing.lines.map((l) => ({
    pricingKey: l.pricingKey, ar: l.ar as number | '' | null, qty: l.qty,
    coef: l.coef, bonus: l.bonus, amount: l.amount, remark: l.remark,
  }))
  const newLines = lines.map((l) => ({
    pricingKey: l.pricingKey, ar: l.ar, qty: l.qty, coef: l.coef, bonus: l.bonus, amount: l.amount,
    remark: l.remark,
  }))
  if (oldLines.length !== newLines.length) return true
  return effectSig(oldLines) !== effectSig(newLines)
}

/** 合法公历日期 YYYY-MM-DD (拒绝 2026-02-30 等不存在日期) */
export function isValidDateText(value: string): boolean {
  const m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(value.trim())
  if (!m) return false
  const year = Number(m[1])
  const month = Number(m[2])
  const day = Number(m[3])
  if (month < 1 || month > 12 || day < 1) return false
  const date = new Date(Date.UTC(year, month - 1, day))
  return date.getUTCFullYear() === year && date.getUTCMonth() === month - 1 && date.getUTCDate() === day
}

/** 当月期间是否偏离项目默认期间 (标记「已调整」; 无默认期间/缺日期为 false) */
export function isPeriodAdjusted(
  startOn: string,
  endOn: string,
  defaultPeriod: { startOn: string; endOn: string } | null,
): boolean {
  if (!defaultPeriod || !startOn.trim() || !endOn.trim()) return false
  return startOn.trim() !== defaultPeriod.startOn || endOn.trim() !== defaultPeriod.endOn
}

/** 月份列表行适用操作: 空月录入 / 正常单张修改 / 存量多笔逐笔更正 */
export function monthActionLabel(
  row: Pick<SettleCustomerMonthRow, 'exists' | 'periodCount'>,
): string {
  if (!row.exists) return '录入'
  return (row.periodCount ?? 1) > 1 ? '逐笔更正' : '修改'
}

/** 结算期保存前校验: 日期/归属月/明细值域/含税总额 + 更正原因必填 (真闸在后端) */
export function periodInputError(input: {
  month: string
  startOn: string
  endOn: string
  lines: readonly {
    customerPricingId?: string
    pricingKey: string
    qty: number
    ar: number | '' | null | undefined
    coef?: number | '' | null
    bonus?: number | '' | null
    remark?: string | null
  }[]
  mode?: 'detail' | 'gross'
  grossTotal?: number | string | null
  recordId?: string
  reason?: string
  existing?: SettleCustomerPeriod | null
  now?: Date
}): string {
  const month = input.month.trim()
  if (!/^\d{4}-\d{2}$/.test(month)) return '请选择客户结算归属月'
  if (isFutureMonth(month, input.now)) return '客户结算月份不能晚于当月'
  const start = input.startOn.trim()
  const end = input.endOn.trim()
  const legacyCorrection = !!input.recordId && !!input.existing && !input.existing.startOn && !input.existing.endOn
  if (!legacyCorrection && (!start || !end)) return '请填写客户结算起止日期'
  if ((start && !end) || (!start && end)) return '请填写客户结算起止日期'
  if ((start && !isValidDateText(start)) || (end && !isValidDateText(end))) return '客户结算日期格式不正确'
  if (start && end && end < start) return '结束日期不能早于开始日期'
  const mode = input.mode === 'gross' ? 'gross' : 'detail'
  if (mode === 'gross') {
    const grossErr = grossInputError(input.grossTotal)
    if (grossErr) return grossErr
  } else {
    const lineErr = customerInputError(input.lines)
    if (lineErr) return lineErr
  }
  if (input.recordId && periodSensitiveChanged(input.existing, month, start, end, input.lines, mode, input.grossTotal)
    && !String(input.reason ?? '').trim()) {
    return '更正金额、日期或归属月必须填写原因'
  }
  return ''
}

/** 独立「调整归属月」校验: 目标月格式/非未来/不同于原月 + 原因必填 (与服务端 STL-0005/0042/0054 同口径) */
export function moveMonthInputError(input: {
  fromMonth: string
  month: string
  reason?: string
  now?: Date
}): string {
  const month = input.month.trim()
  if (!/^\d{4}-\d{2}$/.test(month)) return '请选择目标归属月'
  if (isFutureMonth(month, input.now)) return '客户结算月份不能晚于当月'
  if (month === input.fromMonth.trim()) return '目标归属月不能与原归属月相同'
  if (!String(input.reason ?? '').trim()) return '更正金额、日期或归属月必须填写原因'
  return ''
}
