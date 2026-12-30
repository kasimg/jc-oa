// 结算链路口径对齐 03 (Web): 财务看板 (项目收支看板) 支付中尾款计入待付支出、
// 已付/成本口径扣除已退回并与支付中已付部分自洽、权责/实付双口径文案边界.
import { readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { afterEach, describe, expect, it, vi } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

import { BILL_KEYS } from '@/biz/state-texts.gen'
import { SETTLE_BILLS, type SettleBill } from '@/data/settles'
import { finCostRows, paidExpenseRows, pendingOut, type PaidDb } from '@/data/boards'
import type { BankFlow } from '@/data/banks'

const YEAR = { from: '2026-01-01', to: '2026-12-31' }

function mkBill(p: Partial<SettleBill> & { state: string }): SettleBill {
  return {
    id: 'SB-C03-001', sup: 'S001', payer: '镇江嘉创', month: '2026-07', payMonth: '2026-07',
    amount: 1000, bonus: 0, mid: 500, end: 500, bank: '工行', acct: '6222',
    applies: [], released: [], genAt: '2026-08-01', genBy: '张云', batchNote: '',
    payNote: '', payNoteLogs: [], costAt: '', costNode: '', agreementNo: '', periods: ['2026-07'],
    supplement: false, ver: 1, rejectNote: '', rounds: [], stampFiles: [], invFiles: [], logs: [],
    paidAmount: 0, payments: [],
    ...p,
  } as SettleBill
}

function mkFlow(over: Partial<BankFlow>): BankFlow {
  return {
    id: 'F-C03', date: '2026-07-10', dir: '支出', summary: '货款', state: '已核销', amount: 100,
    payer: '甲', account: '对公', proj: '', writeOffTo: '', ...over,
  } as BankFlow
}

const pushed: SettleBill[] = []
function pushBill(b: SettleBill): void {
  SETTLE_BILLS.push(b)
  pushed.push(b)
}
afterEach(() => {
  for (const b of pushed.splice(0)) {
    const i = SETTLE_BILLS.indexOf(b)
    if (i >= 0) SETTLE_BILLS.splice(i, 1)
  }
})

describe('财务看板 pendingOut 计入支付中尾款', () => {
  it('支付中按剩余未付余额计入；支付成功/已退回不计', () => {
    const base = pendingOut(YEAR.from, YEAR.to)
    pushBill(mkBill({ id: 'SB-C03-PAYING', state: BILL_KEYS.paying, amount: 1000, paidAmount: 300, payMonth: '2026-07' }))
    pushBill(mkBill({ id: 'SB-C03-PAID', state: BILL_KEYS.paid, amount: 800, paidAmount: 800, payMonth: '2026-07' }))
    pushBill(mkBill({ id: 'SB-C03-RET', state: BILL_KEYS.returned, amount: 500, paidAmount: 0, payMonth: '2026-07' }))
    const after = pendingOut(YEAR.from, YEAR.to)
    expect(after.billN - base.billN).toBe(1)
    expect(after.amount - base.amount).toBe(700)
  })
})

describe('财务看板 paidExpenseRows 支付中已付部分归位', () => {
  it('支付中按净已付计单据挂载（扣除已核销流水），已退回不计，支付成功照旧', () => {
    const paying = mkBill({ id: 'SB-C03-A', state: BILL_KEYS.paying, amount: 1000, paidAmount: 300, month: '2026-07' })
    const paid = mkBill({ id: 'SB-C03-B', state: BILL_KEYS.paid, amount: 800, paidAmount: 800, month: '2026-07', costAt: '2026-07-20' })
    const returned = mkBill({ id: 'SB-C03-C', state: BILL_KEYS.returned, amount: 500, paidAmount: 0, month: '2026-07' })
    const db: PaidDb = {
      bankFlows: [
        mkFlow({ id: 'F-C03-A', amount: 100, writeOffTo: 'SB-C03-A', date: '2026-07-10' }),
        mkFlow({ id: 'F-C03-B', amount: 100, writeOffTo: 'SB-C03-B', date: '2026-07-20' }),
      ],
      reimbursements: [],
      settleBills: [paying, paid, returned],
      settleApplies: [],
      payrollPays: [],
    }
    expect(paidExpenseRows(db)).toEqual([
      { date: '2026-07-10', amount: 100, proj: '', src: '流水核销' },
      { date: '2026-07-20', amount: 100, proj: '', src: '流水核销' },
      { date: '2026-07-15', amount: 200, proj: '', src: '单据挂载' },
      { date: '2026-07-20', amount: 700, proj: '', src: '单据挂载' },
    ])
  })
})

describe('财务看板 finCostRows 供应商结算按净已付', () => {
  it('支付中计入净已付；已退回不计', () => {
    const before = finCostRows().find((r) => r.label === '供应商结算')!.value
    pushBill(mkBill({ id: 'SB-C03-COST1', state: BILL_KEYS.paying, amount: 1000, paidAmount: 300 }))
    pushBill(mkBill({ id: 'SB-C03-COST2', state: BILL_KEYS.returned, amount: 500, paidAmount: 0 }))
    const after = finCostRows().find((r) => r.label === '供应商结算')!.value
    expect(after - before).toBe(300)
  })
})

describe('财务看板双口径边界标注', () => {
  it('看板界面可见权责发生制区（不含项目报销）与实付/成本明细区（含项目报销）', () => {
    const view = readFileSync(fileURLToPath(new URL('../src/views/boardfin/index.vue', import.meta.url)), 'utf8')
    expect(view).toContain('权责发生制区（不含项目报销）')
    expect(view).toContain('实付/成本明细区（含项目报销）')
    expect(view).not.toContain('其他应付暂为 0 元')
    expect(view).toContain('其他应付 = 已终审（待付款/已付款）项目报销')
  })
})
