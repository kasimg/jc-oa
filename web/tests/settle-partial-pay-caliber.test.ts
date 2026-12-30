// @vitest-environment jsdom
// 结算链路口径对齐 02 (Web): 支付失败重付回态 / 部分红冲后月报动态拆分 /
// 应付资金计划三维净已付拆分 / AP 待办角标计入支付中.
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

import { createApp, nextTick, type App } from 'vue'
import { createPinia } from 'pinia'
import { createMemoryHistory, createRouter } from 'vue-router'
import { BILL_KEYS } from '@/biz/state-texts.gen'
import { repayPatch } from '@/biz/settle'
import { billPaySplit } from '@/biz/settleBill'
import {
  PAY_KINDS, SETTLE_BILLS, fundByMonth, fundByPayer, fundByType, payTodoRows,
  reverseBillPay, repayBill,
} from '@/data/settles'
import type { SettleBill } from '@/data/settles'
import { PAY_COMPANIES } from '@/data/system'
import Ap from '@/views/ap/index.vue'
import { flushPromises } from './helpers/flushPromises'

const ctx = { by: '财务', at: '2026-10-15 10:00' }
const PAYERS = [
  { short: '镇江嘉创', full: '镇江嘉创网络科技有限公司', addr: '镇江市学府路 88 号', tel: '0511-8866****' },
  { short: '毕节嘉创', full: '毕节嘉创数据服务有限公司', addr: '毕节市碧阳大道 22 号', tel: '0857-8322****' },
]

function mkBill(p: Partial<SettleBill> & { state: string }): SettleBill {
  return {
    id: 'SB-T-001', sup: 'S001', payer: '镇江嘉创', month: '2026-07', payMonth: '2026-07',
    amount: 1000, bonus: 0, mid: 500, end: 500, bank: '工行', acct: '6222',
    applies: [], released: [], genAt: '2026-08-01', genBy: '张云', batchNote: '',
    payNote: '', payNoteLogs: [], costAt: '', costNode: '', agreementNo: '', periods: ['2026-07'],
    supplement: false, ver: 1, rejectNote: '', rounds: [], stampFiles: [], invFiles: [], logs: [],
    paidAmount: 0, payments: [],
    ...p,
  } as SettleBill
}

describe('repayPatch 支付失败重付按净已付回态', () => {
  it('净已付 > 0 回支付中; 净已付 = 0 回待付款', () => {
    expect(repayPatch(mkBill({ state: BILL_KEYS.fail, paidAmount: 150 }), '重发', ctx).patch)
      .toEqual({ state: BILL_KEYS.paying })
    expect(repayPatch(mkBill({ state: BILL_KEYS.fail, paidAmount: 0 }), '重发', ctx).patch)
      .toEqual({ state: BILL_KEYS.pay })
  })

  it('repayBill mock 轨按净已付落支付中/待付款', async () => {
    const paid = mkBill({ id: 'SB-CAL-R1', state: BILL_KEYS.fail, paidAmount: 150 })
    const zero = mkBill({ id: 'SB-CAL-R2', state: BILL_KEYS.fail, paidAmount: 0 })
    SETTLE_BILLS.push(paid, zero)
    try {
      await repayBill(paid, '重发', '财务')
      await repayBill(zero, '重发', '财务')
      expect(paid.state).toBe(BILL_KEYS.paying)
      expect(zero.state).toBe(BILL_KEYS.pay)
    } finally {
      SETTLE_BILLS.splice(SETTLE_BILLS.indexOf(paid), 1)
      SETTLE_BILLS.splice(SETTLE_BILLS.indexOf(zero), 1)
    }
  })
})

describe('部分红冲后支付中结算单动态拆分', () => {
  it('红冲一笔后按最新净已付计已付、未付余额计在途', async () => {
    const b = mkBill({
      id: 'SB-CAL-RV', state: BILL_KEYS.paying, paidAmount: 400, payMonth: '2026-07',
      payments: [
        { id: 1, date: '2026-07-10', amount: 300, note: '首笔', who: '财务', at: '2026-07-10 10:00', reversed: false },
        { id: 2, date: '2026-07-11', amount: 100, note: '次笔', who: '财务', at: '2026-07-11 10:00', reversed: false },
      ],
    })
    SETTLE_BILLS.push(b)
    try {
      await reverseBillPay(b, b.payments![0]!, '部分红冲', '财务')
      expect(b.state).toBe(BILL_KEYS.paying)
      expect(b.paidAmount).toBe(100)
      expect(billPaySplit({ ...b, amount: 1000 })).toEqual({ paid: 100, inFlight: 900 })
    } finally {
      SETTLE_BILLS.splice(SETTLE_BILLS.indexOf(b), 1)
    }
  })
})

describe('应付资金计划三维度计入支付中净已付/未付余额', () => {
  beforeEach(() => {
    PAY_COMPANIES.splice(0, PAY_COMPANIES.length, ...PAYERS)
  })
  afterEach(() => {
    PAY_COMPANIES.splice(0, PAY_COMPANIES.length)
  })

  it('按结算类型、按付款月份、按付款方均按净已付计已付、未付余额计待付', () => {
    const beforeType = fundByType(payTodoRows())
    const beforeMonth = fundByMonth(payTodoRows())
    const beforePayer = fundByPayer()
    const paying = mkBill({
      id: 'SB-CAL-FUND', state: BILL_KEYS.paying, amount: 1000, paidAmount: 300,
      payer: '镇江嘉创', payMonth: '2026-08',
    })
    SETTLE_BILLS.push(paying)
    try {
      const typeBefore = beforeType.find((r) => r.type === PAY_KINDS.settle)!
      const typeAfter = fundByType(payTodoRows()).find((r) => r.type === PAY_KINDS.settle)!
      expect(typeAfter.total - typeBefore.total).toBe(1000)
      expect(typeAfter.paid - typeBefore.paid).toBe(300)
      expect(typeAfter.due - typeBefore.due).toBe(700)

      const monthBefore = beforeMonth.find((r) => r.month === '2026-08') ?? { total: 0, paid: 0, due: 0 }
      const monthAfter = fundByMonth(payTodoRows()).find((r) => r.month === '2026-08')!
      expect(monthAfter.total - monthBefore.total).toBe(1000)
      expect(monthAfter.paid - monthBefore.paid).toBe(300)
      expect(monthAfter.due - monthBefore.due).toBe(700)

      const payerBefore = beforePayer.find((r) => r.payer === '镇江嘉创')!
      const payerAfter = fundByPayer().find((r) => r.payer === '镇江嘉创')!
      expect(payerAfter.total - payerBefore.total).toBe(1000)
      expect(payerAfter.paid - payerBefore.paid).toBe(300)
      expect(payerAfter.due - payerBefore.due).toBe(700)
    } finally {
      SETTLE_BILLS.splice(SETTLE_BILLS.indexOf(paying), 1)
    }
  })
})

function stubSession(): void {
  vi.stubGlobal('localStorage', {
    getItem: () => JSON.stringify({ user: 'admin', name: '管理员' }),
    setItem: () => undefined,
    removeItem: () => undefined,
  })
}

async function mountAp(): Promise<{ el: HTMLDivElement, app: App }> {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/ap', component: Ap },
      { path: '/settle', component: { template: '<div>settle</div>' } },
    ],
  })
  await router.push('/ap')
  await router.isReady()
  const el = document.createElement('div')
  document.body.appendChild(el)
  const app = createApp(Ap)
  app.use(createPinia())
  app.use(router)
  app.mount(el)
  await flushPromises()
  await nextTick()
  return { el, app }
}

function todoBadge(el: HTMLElement): number {
  const btn = [...el.querySelectorAll('button')].find((b) => b.textContent?.includes('付款待办（三类）'))
  const m = btn?.textContent?.match(/(\d+)\s*$/)
  return m ? Number(m[1]) : 0
}

describe('AP 待处理角标计入支付中', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    document.body.innerHTML = ''
  })

  it('新增一张支付中结算单后角标 +1', async () => {
    stubSession()
    const before = await mountAp()
    const base = todoBadge(before.el)
    before.app.unmount()
    before.el.remove()

    const paying = mkBill({ id: 'SB-CAL-BADGE', state: BILL_KEYS.paying, paidAmount: 300, amount: 1000 })
    SETTLE_BILLS.push(paying)
    try {
      const after = await mountAp()
      expect(todoBadge(after.el)).toBe(base + 1)
      after.app.unmount()
      after.el.remove()
    } finally {
      SETTLE_BILLS.splice(SETTLE_BILLS.indexOf(paying), 1)
    }
  })
})
