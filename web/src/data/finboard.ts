// 财务看板数据层 — /finboard 独立页专用（F93）; 成本走 costledger 同源, 营收走 invoices/AR 现算
import { GRANS, costLedger, costPeriods, costTotal, monthPeriod, type Gran } from './costledger'
import { outputInvoices } from './invoices'
import { PAY_STATES } from '@/biz/state-texts.gen'
import { RECEIVABLES, type Receivable } from './receivables'
import { SETTLE_BILLS } from './settles'
import { REIMBURSEMENTS } from './reimbursements'
import { csvRow } from '../utils/csv'
import { moneyFixed } from '@/biz/decimal'
import { custShortText, moneyMax as money, todayText } from '../utils/format'
import { AR_STATES } from '@/biz/state-texts.gen';
import { REIM_STATES } from '@/biz/state-texts.gen';
import { BILL_KEYS } from '@/biz/state-texts.gen';

/** 财务看板口径 (Q24 词表批二): 键控单源, boards.finTime 与两个看板视图共用 */
export const FIN_BASES = { accrual: '权责发生', cash: '现金流' } as const
export type Basis = (typeof FIN_BASES)[keyof typeof FIN_BASES]

function monthOf(date: string): string {
  return date.slice(0, 7)
}

function inPeriod(date: string, gran: Gran, period: string): boolean {
  return monthPeriod(monthOf(date), gran) === period
}

/** 期间回退 n 格: 2026.9 -1 → 2026.8; 2026Q1 -1 → 2025Q4 */
function shiftPeriod(period: string, gran: Gran, back: number): string {
  if (gran === GRANS.month) {
    const [y, m] = period.split('.').map(Number) as [number, number]
    const t = y * 12 + (m - 1) - back
    return `${Math.floor(t / 12)}.${(t % 12) + 1}`
  }
  if (gran === GRANS.quarter) {
    const y = Number(period.slice(0, 4))
    const q = Number(period.slice(5))
    const t = y * 4 + (q - 1) - back
    return `${Math.floor(t / 4)}Q${(t % 4) + 1}`
  }
  return String(Number(period) - back)
}

function ledgerMonths(): string[] {
  const inv = outputInvoices().map((v) => monthOf(v.date))
  return [...new Set([...costLedger().map((e) => e.month), ...inv])].sort()
}

interface BoardPeriodOption { value: string, label: string }

/** 期间下拉: 月口径给无票月打「（未开票）」标记, 倒序 */
export function boardPeriodOptions(gran: Gran): BoardPeriodOption[] {
  if (gran !== GRANS.month) return costPeriods(gran).map((p) => ({ value: p, label: p }))
  const withInv = new Set(outputInvoices().map((v) => monthPeriod(monthOf(v.date), '月')))
  return [...new Set(ledgerMonths().map((m) => monthPeriod(m, '月')))]
    .reverse()
    .map((p) => ({ value: p, label: withInv.has(p) ? p : `${p}（未开票）` }))
}

export function boardDefaultPeriod(gran: Gran): string {
  const opts = boardPeriodOptions(gran)
  if (gran === GRANS.month) {
    const withInv = new Set(outputInvoices().map((v) => monthPeriod(monthOf(v.date), '月')))
    return opts.find((o) => withInv.has(o.value))?.value ?? opts[0]?.value ?? ''
  }
  return opts[0]?.value ?? ''
}

/** foot 只放数据派生的次行 (笔数 / 毛利率); 静态说明句已随 2026-11-02 提示文案精简刀摘除 */
export interface KpiCard { label: string, value: string, foot?: string }

function pctOf(a: number, b: number): string {
  return `${Math.round((a / b) * 100)}%`
}

export function boardStats(gran: Gran, period: string, basis: Basis): KpiCard[] {
  const invs = outputInvoices().filter((v) => inPeriod(v.date, gran, period))
  const open = RECEIVABLES.filter((a) => a.state !== AR_STATES.paid)
  const overdue = open.filter((a) => a.due && a.due < todayText())
  const arCards: KpiCard[] = [
    { label: '应收余额', value: money(open.reduce((s, a) => s + a.amount, 0)), foot: `${open.length} 笔未回款` },
    { label: '逾期应收', value: money(overdue.reduce((s, a) => s + a.amount, 0)), foot: `${overdue.length} 笔逾期` },
  ]
  if (basis === FIN_BASES.accrual) {
    const billed = invs.reduce((s, v) => s + v.amount, 0)
    const cost = costTotal(gran, period)
    const profit = billed - cost
    return [
      { label: '已开票', value: money(billed), foot: `${invs.length} 张销项发票` },
      ...arCards,
      { label: '本期成本', value: money(cost) },
      { label: '毛利', value: money(profit), foot: billed > 0 ? `毛利率 ${pctOf(profit, billed)}` : undefined },
    ]
  }
  const got = RECEIVABLES.filter((a) => a.state === AR_STATES.paid && a.gotAt && inPeriod(a.gotAt, gran, period))
  const paidBills = SETTLE_BILLS.filter((b) => b.state === BILL_KEYS.paid && b.costAt && inPeriod(b.costAt, gran, period))
  const paidReim = REIMBURSEMENTS.filter((r) => r.state === REIM_STATES.paid && r.payAt && inPeriod(r.payAt, gran, period))
  const paid = paidBills.reduce((s, b) => s + b.amount, 0) + paidReim.reduce((s, r) => s + r.amount, 0)
  const income = got.reduce((s, a) => s + a.amount, 0)
  const profit = income - paid
  return [
    { label: '已收款', value: money(income), foot: `${got.length} 笔回款` },
    ...arCards,
    { label: '本期已付', value: money(paid) },
    { label: '毛利', value: money(profit), foot: income > 0 ? `毛利率 ${pctOf(profit, income)}` : undefined },
  ]
}

interface PivotCell { value: number, overdue: boolean }
export interface PivotRow { name: string, cells: (PivotCell | null)[], total: number, status: string }

function arOf(invNo: string): Receivable | undefined {
  return RECEIVABLES.find((a) => a.invoice === invNo)
}

/** 已开票信息 月×客户 透视: 以当前期结尾的近 4 期窗口; 未回款且过约定回款日的格标红 */
export function boardPivot(gran: Gran, period: string): { cols: string[], rows: PivotRow[] } {
  const cols = [3, 2, 1, 0].map((i) => shiftPeriod(period, gran, i))
  const invs = outputInvoices().filter((v) => cols.some((c) => monthPeriod(monthOf(v.date), gran) === c))
  const byCust = new Map<string, typeof invs>()
  // 行名吃票行内 customerShort (B5 Q-C: 服务端解析, 禁拉客户主档拼显示); 悬空回退 id 原值
  const shorts = new Map<string, string>()
  for (const v of invs) {
    const list = byCust.get(v.customer) ?? []
    list.push(v)
    byCust.set(v.customer, list)
    if (!shorts.has(v.customer)) shorts.set(v.customer, custShortText(v.customerShort, v.customer))
  }
  const rows: PivotRow[] = []
  for (const [cust, vs] of byCust) {
    const cells: (PivotCell | null)[] = cols.map((c) => {
      const mine = vs.filter((v) => monthPeriod(monthOf(v.date), gran) === c)
      if (!mine.length) return null
      const overdue = mine.some((v) => {
        if (v.pay !== PAY_STATES.unpaid) return false
        const ar = arOf(v.no)
        return !!ar && ar.state !== AR_STATES.paid && !!ar.due && ar.due < todayText()
      })
      return { value: mine.reduce((s, v) => s + v.amount, 0), overdue }
    })
    const total = cells.reduce((s, c) => s + (c?.value ?? 0), 0)
    if (total === 0 && cells.every((c) => !c)) continue
    const ars = [...new Set(vs.map((v) => arOf(v.no)).filter((a): a is Receivable => !!a))]
    const status = ars.length === 0 ? '—' : ars.every((a) => a.state === AR_STATES.paid) ? '已回款' : ars.some((a) => a.state === AR_STATES.paid) ? '部分回款' : '未回款'
    rows.push({ name: shorts.get(cust) ?? cust, cells, total, status })
  }
  rows.sort((a, b) => b.total - a.total)
  return { cols, rows }
}

interface RevCostRow { label: string, income: number, cost: number }

/** 营收 vs 成本: 月=近 6 个月、季=近 3 个季、年=全部年, 窗口锚定最新数据期(不随期间下拉) */
export function boardRevCost(gran: Gran): { title: string, rows: RevCostRow[] } {
  const periods = costPeriods(gran).slice().reverse()
  const take = gran === GRANS.month ? 6 : gran === GRANS.quarter ? 3 : periods.length
  const win = periods.slice(Math.max(0, periods.length - take))
  const invs = outputInvoices()
  const rows = win.map((p): RevCostRow => ({
    label: p,
    income: invs.filter((v) => monthPeriod(monthOf(v.date), gran) === p).reduce((s, v) => s + v.amount, 0),
    cost: costTotal(gran, p),
  }))
  const title = gran === GRANS.month ? '营收 vs 成本（近 6 个月）' : gran === GRANS.quarter ? '营收 vs 成本（近 3 个季）' : '营收 vs 成本（按年）'
  return { title, rows }
}

export function boardCsv(gran: Gran, period: string): string {
  const { cols, rows } = boardPivot(gran, period)
  const lines = [csvRow(['客户', ...cols, '合计', '回款状态'])]
  for (const r of rows) {
    lines.push(csvRow([r.name, ...r.cells.map((c) => (c ? moneyFixed(c.value) : '')), moneyFixed(r.total), r.status]))
  }
  return lines.join('\n')
}
