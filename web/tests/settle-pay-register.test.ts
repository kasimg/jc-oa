// V296 分次付款登记 (支付中状态 + 已付/待付台账) —— 规则层派生/判据/patch 与数据层 mock 轨钉。
// 口径 (2026-12-11 拍板): 登记即滚动 (登记过付款后月中缺口立即滚入月末待付); 待付 = amount - paidAmount;
// 超额红字 + 禁提交 (checkPayRegister 与服务端 STL-0040 同判据); 失败/重付保留已付; 批量 markPaid = 整额登记。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import { BILL_KEYS } from '@/biz/state-texts.gen'
import { checkPayRegister, payProgress, payRegisterPatch } from '@/biz/settle'
import { SETTLE_BILLS, markBillFailed, markPaid, registerBillPay, repayBill } from '@/data/settles'
import type { SettleBill } from '@/data/settles'

function stubSession(): void {
  vi.stubGlobal('localStorage', {
    getItem: () => JSON.stringify({ user: 'admin', name: '管理员' }),
    setItem: () => undefined,
    removeItem: () => undefined,
  })
}
function snap<T>(rows: T[]): T[] {
  return JSON.parse(JSON.stringify(rows))
}
function restore<T>(rows: T[], s: T[]): void {
  rows.splice(0, rows.length, ...s)
}
function mk(p: Partial<SettleBill> = {}): SettleBill {
  return {
    id: 'SB-T-PAY', sup: 'S001', payer: '镇江嘉创', month: '2026-08', payMonth: '2026-08',
    amount: 400, bonus: 0, mid: 200, end: 200, bank: '工行', acct: '6222',
    applies: ['SA-T-001'], released: [], genAt: '2026-08-01', genBy: '张云', batchNote: '',
    payNote: '', payNoteLogs: [], costAt: '', costNode: '', agreementNo: '', periods: ['2026-08'],
    supplement: false, ver: 1, rejectNote: '', rounds: [], stampFiles: [], invFiles: [], logs: [],
    state: BILL_KEYS.pay, paidAmount: 0, unpaidAmount: 400, payments: [],
    ...p,
  } as SettleBill
}
const ctx = { by: '周敏', at: '2026-08-15 10:00', byAcct: 'zhoumin' }

describe('payProgress 登记即滚动 (月中缺口滚入月末待付)', () => {
  it('未登记付款: 按拆批分列月中/月末待付', () => {
    expect(payProgress(mk())).toEqual({ paid: 0, unpaid: 400, midPaid: 0, midUnpaid: 200, endPaid: 0, endUnpaid: 200 })
  })
  it('月中付 150 (应付 200/200): 缺口 50 滚入月末 → 月末待付 250, 月中待付 0', () => {
    expect(payProgress(mk({ paidAmount: 150 }))).toEqual({
      paid: 150, unpaid: 250, midPaid: 150, midUnpaid: 0, endPaid: 0, endUnpaid: 250,
    })
  })
  it('付过月中 (250): 月中已付满 200, 月末已付 50 / 待付 150', () => {
    expect(payProgress(mk({ paidAmount: 250 }))).toEqual({
      paid: 250, unpaid: 150, midPaid: 200, midUnpaid: 0, endPaid: 50, endUnpaid: 150,
    })
  })
  it('付清: 待付归零, 两批已付满', () => {
    expect(payProgress(mk({ paidAmount: 400 }))).toEqual({
      paid: 400, unpaid: 0, midPaid: 200, midUnpaid: 0, endPaid: 200, endUnpaid: 0,
    })
  })
  it('缺键兜底 (旧后端/演示档无 paidAmount): 按未登记算', () => {
    const b = mk()
    delete b.paidAmount
    expect(payProgress(b).unpaid).toBe(400)
  })
  it('十进制相减不丢精度: amount 0.3 已付 0.1 待付恰为 0.2', () => {
    const b = mk({ amount: 0.3, mid: 0.15, end: 0.15, paidAmount: 0.1 })
    expect(payProgress(b).unpaid).toBe(0.2)
    expect(payProgress(b)).toMatchObject({ paid: 0.1, unpaid: 0.2 })
  })
})

describe('checkPayRegister 判据 (与服务端 STL-0040/STL-0005 同口径)', () => {
  it('日期必填 / 金额非正拒 / 超额拒且文案带待付额 / 合法放行', () => {
    expect(checkPayRegister(mk(), '', 100)).toBe('请选择付款日期')
    expect(checkPayRegister(mk(), '2026-08-15', 0)).toBe('付款金额必须大于 0')
    expect(checkPayRegister(mk(), '2026-08-15', -5)).toBe('付款金额必须大于 0')
    expect(checkPayRegister(mk({ paidAmount: 150 }), '2026-08-15', 300)).toContain('当前待付 250.00 元')
    expect(checkPayRegister(mk({ paidAmount: 150 }), '2026-08-15', 250)).toBe('')
    expect(checkPayRegister(mk({ amount: 0.3, paidAmount: 0.1 }), '2026-08-15', 0.2)).toBe('')
  })
})

describe('payRegisterPatch 落库计划', () => {
  it('部分登记 → 支付中 + 已付累加 + 台账追一笔 + 留痕「登记付款」', () => {
    const b = mk()
    const p = payRegisterPatch(b, { ...ctx, date: '2026-08-15', amount: 150 })
    expect(p.patch).toMatchObject({ state: BILL_KEYS.paying, paidAmount: 150, unpaidAmount: 250 })
    expect(p.patch.costAt).toBeUndefined() // 部分登记不落成本
    expect(p.patch.payments).toEqual([{ id: 'SB-T-PAY-p1', date: '2026-08-15', amount: 150, note: '', who: '周敏', at: ctx.at, reversed: false }])
    const d = payRegisterPatch(mk({ amount: 0.3, mid: 0.15, end: 0.15, paidAmount: 0.1 }), { ...ctx, date: '2026-08-15', amount: 0.2 })
    expect(d.patch).toMatchObject({ paidAmount: 0.3, unpaidAmount: 0, state: BILL_KEYS.paid })
    expect(p.log.act).toBe('登记付款')
    expect(p.log.detail).toBe('已付 150.00（2026-08-15），累计已付 150.00 / 待付 250.00')
  })
  it('付清 → 支付成功 + 成本快照落该笔付款日 + 留痕「付款结果」(服务端逐字)', () => {
    const b = mk({ paidAmount: 150, state: BILL_KEYS.paying, payments: [{ date: '2026-08-15', amount: 150, note: '', who: '周敏', at: ctx.at }] })
    const p = payRegisterPatch(b, { ...ctx, date: '2026-08-31', amount: 250, note: '月末批付清' })
    expect(p.patch).toMatchObject({ state: BILL_KEYS.paid, paidAmount: 400, unpaidAmount: 0, costAt: '2026-08-31', costNode: 'E2-4' })
    expect(p.patch.payments).toHaveLength(2)
    expect(p.log.act).toBe('付款结果')
    expect(p.log.detail).toBe('支付成功；成本计入「生产成本-项目成本 / 外协采购」；备注：月末批付清')
    expect(p.patch.payNoteLogs).toHaveLength(1) // 备注进 payNoteLogs (照 mock 既有语义)
  })
})

describe('数据层 mock 轨: 登记/失败/重付/批量', () => {
  let keep: typeof SETTLE_BILLS
  beforeEach(() => {
    stubSession()
    keep = snap(SETTLE_BILLS)
  })
  afterEach(() => {
    vi.unstubAllGlobals()
    restore(SETTLE_BILLS, keep)
  })

  it('registerBillPay: 部分 → 支付中; 续登付清 → 支付成功; 终态再登不动', async () => {
    const b = mk()
    SETTLE_BILLS.push(b)
    await registerBillPay(b, '2026-08-15', 150)
    expect(b.state).toBe(BILL_KEYS.paying)
    expect(b.paidAmount).toBe(150)
    await registerBillPay(b, '2026-08-31', 250)
    expect(b.state).toBe(BILL_KEYS.paid)
    expect(b.costAt).toBe('2026-08-31')
    expect(b.payments).toHaveLength(2)
    await registerBillPay(b, '2026-09-01', 1)
    expect(b.paidAmount).toBe(400) // 终态静默不动
  })

  it('支付中可标失败, 已付保留; 重付回支付中续登剩余', async () => {
    const b = mk()
    SETTLE_BILLS.push(b)
    await registerBillPay(b, '2026-08-15', 150)
    await markBillFailed(b, '账户冻结')
    expect(b.state).toBe(BILL_KEYS.fail)
    expect(b.paidAmount).toBe(150)
    await repayBill(b, '解冻后重发')
    expect(b.state).toBe(BILL_KEYS.paying)
    expect(b.paidAmount).toBe(150)
    await registerBillPay(b, '2026-08-31', 250)
    expect(b.state).toBe(BILL_KEYS.paid)
  })

  it('净已付为 0 标失败后重付回待付款', async () => {
    const b = mk({ state: BILL_KEYS.pay, paidAmount: 0 })
    SETTLE_BILLS.push(b)
    await markBillFailed(b, '账户冻结')
    expect(b.state).toBe(BILL_KEYS.fail)
    await repayBill(b, '解冻后重发')
    expect(b.state).toBe(BILL_KEYS.pay)
    expect(b.paidAmount).toBe(0)
  })

  it('批量 markPaid 对支付中单 = 整额付清剩余 (日期=今天)', async () => {
    const b = mk()
    SETTLE_BILLS.push(b)
    await registerBillPay(b, '2026-08-15', 150)
    await markPaid([b.id], '')
    expect(b.state).toBe(BILL_KEYS.paid)
    expect(b.paidAmount).toBe(400)
    expect(b.payments).toHaveLength(2)
    expect(b.payments![1]!.amount).toBe(250)
  })
})