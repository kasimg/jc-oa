// @vitest-environment jsdom
// 结算链堵漏 (2026-12-23 访谈定案) 前端规则层/数据层/弹窗:
// 作废显隐矩阵与请求体 / 红冲显隐与请求体 / 混合付款方式拆批 / 已退回第三种成因「作废」/
// 门户留痕映射 / 上传弹窗无演示件恒带真实文件 / normalizeBill 对 rounds·reversed 缺键兜底。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.hoisted(() => { vi.stubEnv('VITE_API_DOMAINS', 'mock') })
import { createApp, h, nextTick } from 'vue'
import { createPinia, setActivePinia } from 'pinia'
import {
  BILL_OFF, BILL_REVERSE_FROM, BILL_VOID_FROM, billFlow, billRowActs, canReversePayment,
  checkBillReverse, checkVoid, reverseBillPayPatch, splitBatchGroup, voidPatch,
} from '@/biz/settle'
import { normalizeBill } from '@/data/settleStore'
import { portalBillLog } from '@/biz/settlePortal'
import { SETTLE_APPLIES, SETTLE_BILLS, reverseBillPay, voidBill } from '@/data/settles'
import type { BillPayment, SettleApply, SettleBill } from '@/data/settles'
import SettleBillActModal from '@/components/SettleBillActModal.vue'
import SettleBillDetailModal from '@/components/SettleBillDetailModal.vue'
import { flushPromises } from './helpers/flushPromises'

function stubSession(): void {
  vi.stubGlobal('localStorage', {
    getItem: () => JSON.stringify({ user: 'admin', name: '管理员' }),
    setItem: () => undefined,
    removeItem: () => undefined,
  })
}
const snap = <T,>(rows: T[]): T[] => JSON.parse(JSON.stringify(rows))
const restore = <T,>(rows: T[], s: T[]): void => { rows.splice(0, rows.length, ...s) }

/** 最小结算单夹具 (默认无付款台账: paidAmount 0) */
function mkBill(over: Partial<SettleBill> = {}): SettleBill {
  return {
    id: 'SB-T-001', sup: 'S001', supplierName: '测试供应商', payer: '镇江嘉创',
    month: '2026-08', payMonth: '2026-08', amount: 400, bonus: 0, mid: 200, end: 200,
    bank: '工行', acct: '6222', applies: ['SA-T-001'], released: [], genAt: '2026-08-01',
    genBy: '张云', batchNote: '', payNote: '', payNoteLogs: [], costAt: '', costNode: '',
    agreementNo: '', periods: ['2026-08'], supplement: false, ver: 1, rejectNote: '',
    rounds: [], stampFiles: [], invFiles: [], logs: [], paidAmount: 0, unpaidAmount: 400,
    payments: [], state: '待付款', ...over,
  } as SettleBill
}
const payment = (over: Partial<BillPayment> = {}): BillPayment => ({
  id: 'p1', date: '2026-08-15', amount: 150, note: '月中批', who: '周敏',
  at: '2026-08-15 10:00', reversed: false, ...over,
})
const ctx = { by: '周敏', at: '2026-08-15 10:00', byAcct: 'zhoumin' }

describe('作废: 行按钮显隐矩阵与落库计划', () => {
  const allowAll = () => true
  it('四态 × 已付合计为零 × 持 settle.finApprove 才出「作废」', () => {
    for (const state of BILL_VOID_FROM) {
      expect(billRowActs(mkBill({ state, paidAmount: 0 }), allowAll).map((x) => x.k)).toContain('void')
      expect(billRowActs(mkBill({ state, paidAmount: 1 }), allowAll).map((x) => x.k)).not.toContain('void')
      expect(billRowActs(mkBill({ state, paidAmount: 0 }), (pt) => pt !== 'settle.finApprove').map((x) => x.k))
        .not.toContain('void')
    }
    for (const state of ['待财务审批', '支付中', '支付成功', '已退回'] as const) {
      expect(billRowActs(mkBill({ state, paidAmount: 0 }), allowAll).map((x) => x.k)).not.toContain('void')
    }
    // 支付失败态净已付归零后可作废
    expect(billRowActs(mkBill({ state: '支付失败', paidAmount: 0 }), allowAll).map((x) => x.k)).toContain('void')
    expect(billRowActs(mkBill({ state: '支付失败', paidAmount: 1 }), allowAll).map((x) => x.k)).not.toContain('void')
  })
  it('意见必填判据与 voidPatch 落态/释放/留痕', () => {
    expect(checkVoid('  ')).toBe('作废意见必填 —— 供应商要知道为什么被退')
    expect(checkVoid('账户变更')).toBe('')
    const p = voidPatch(mkBill({ applies: ['A1', 'A2'] }), '账户变更', ctx)
    expect(p.patch).toEqual({ state: BILL_OFF.back, rejectNote: '账户变更', applies: [], released: ['A1', 'A2'] })
    expect(p.log).toMatchObject({ act: '作废结算单', detail: '账户变更（2 张申请已释放，可重新发起）', who: '周敏' })
  })
})

describe('红冲: 显隐矩阵与落库计划', () => {
  it('未付清 × 持 settle.pay × 原始行未冲才可冲正', () => {
    for (const state of BILL_REVERSE_FROM) {
      expect(canReversePayment(mkBill({ state }), payment(), () => true), state).toBe(true)
    }
    expect(canReversePayment(mkBill({ state: '支付成功' }), payment())).toBe(false)
    expect(canReversePayment(mkBill({ state: '待财务审批' }), payment())).toBe(false)
    expect(canReversePayment(mkBill({ state: '待付款' }), payment({ reversed: true }))).toBe(false)
    expect(canReversePayment(mkBill({ state: '待付款' }), payment({ amount: -150 }))).toBe(false)
    expect(canReversePayment(mkBill({ state: '待付款' }), payment(), (pt) => pt !== 'settle.pay')).toBe(false)
  })
  it('原因必填判据 (与服务端 STL-0049 同句)', () => {
    expect(checkBillReverse('')).toBe('请写明冲正原因，便于对账追溯')
    expect(checkBillReverse('银行退汇')).toBe('')
  })
  it('reverseBillPayPatch: 原行标已冲、追加等额负数行、已付回减、归零回待付款否则支付中', () => {
    const b = mkBill({ paidAmount: 150, state: '支付中', payments: [payment()] })
    const p = reverseBillPayPatch(b, b.payments![0]!, '银行退汇', ctx)
    expect(p.patch).toMatchObject({ state: '待付款', paidAmount: 0, unpaidAmount: 400 })
    const pays = p.patch.payments!
    expect(pays).toHaveLength(2)
    expect(pays[0]).toMatchObject({ id: 'p1', reversed: true })
    expect(pays[1]).toMatchObject({ amount: -150, note: '银行退汇', reversed: false, date: '2026-08-15' })
    expect(p.log.act).toBe('冲正付款登记')
    expect(p.log.detail).toBe('冲正已付 150.00（原付款日 2026-08-15）；原因：银行退汇')
    // 还有别的已付 → 回支付中
    const b2 = mkBill({ paidAmount: 250, state: '支付中', payments: [payment(), payment({ id: 'p2', amount: 50, date: '2026-08-16' })] })
    const p2 = reverseBillPayPatch(b2, b2.payments![1]!, '多记', ctx)
    expect(p2.patch).toMatchObject({ state: '支付中', paidAmount: 200, unpaidAmount: 200 })
    // 支付失败态红冲只回减已付、保持支付失败
    const b3 = mkBill({ paidAmount: 150, state: '支付失败', payments: [payment()] })
    const p3 = reverseBillPayPatch(b3, b3.payments![0]!, '退汇', ctx)
    expect(p3.patch).toMatchObject({ state: '支付失败', paidAmount: 0, unpaidAmount: 400 })
  })
})

describe('拆批: 逐张申请按各自付款方式拆后汇总', () => {
  const ap = (id: string, way: string, qty: number, price: number): SettleApply => ({
    id, sup: 'S001', month: '2026-08', payMonth: '2026-08', payer: '镇江嘉创', state: '已结算',
    pm: 'PM', proj: 'P1', way, note: '', ver: 1, steps: [], paymentMode: undefined,
    lines: [{ type: 't', unit: '条', stage: '', qty, price, amount: '', bonus: 0, note: '' }],
  } as unknown as SettleApply)
  it('混合方式: 月中/月末为逐张之和、两者相加等于金额、说明写明口径', () => {
    const applies = [ap('A1', '月中（15日）全付', 1, 100), ap('A2', '月末全付', 1, 200), ap('A3', '月中月末各半', 1, 101)]
    const r = splitBatchGroup(applies, '2026-09', '2026-08-01')
    expect(r.mid).toBe(150.5)
    expect(r.end).toBe(250.5)
    expect(r.mid + r.end).toBe(401)
    expect(r.note).toBe('月中 150.5 · 月末 250.5（按各申请付款方式拆批）')
  })
  it('同一方式沿用现文案; 付款月 15 号已过并入月末', () => {
    const applies = [ap('A1', '月中（15日）全付', 1, 100), ap('A2', '月中（15日）全付', 1, 50)]
    expect(splitBatchGroup(applies, '2026-09', '2026-08-01').note).toBe('月中全付（2026-09-15）')
    const gone = splitBatchGroup(applies, '2026-08', '2026-08-20')
    expect(gone).toMatchObject({ mid: 0, end: 150 })
    expect(gone.note).toContain('并入月末批')
  })
})

describe('时间线「已退回」第三种成因与门户词映射', () => {
  it('作废标在财务审批格, 动作「已作废」, 带处置人/时间/意见', () => {
    const b = mkBill({
      state: BILL_OFF.back,
      rejectNote: '账户变更，请重发',
      logs: [
        { at: '2026-08-02 10:20', act: '发起结算单', who: '张云', acct: 's001', detail: '' },
        { at: '2026-08-05 09:00', act: '作废结算单', who: '周敏', acct: 'zhoumin', detail: '账户变更，请重发（1 张申请已释放，可重新发起）' },
      ],
    })
    const nodes = billFlow(b)
    expect(nodes[1]).toMatchObject({ n: '财务审批', st: 'no', act: '已作废', who: '周敏', acct: 'zhoumin', at: '2026-08-05 09:00', note: '账户变更，请重发' })
    expect(nodes[0]).toMatchObject({ st: 'done' })
  })
  it('门户留痕：作废结算单 → 已退回, 操作人收我方', () => {
    expect(portalBillLog({ at: '2026-08-05 09:00', act: '作废结算单', who: '周敏', detail: '账户变更（1 张申请已释放，可重新发起）' }))
      .toMatchObject({ act: '已退回', who: '我方' })
  })
})

describe('行形状归一对 rounds、reversed 缺键兜底', () => {
  it('旧后端缺 rounds/reversed 时补空数组/false, 已有值保留', () => {
    const raw = mkBill({ payments: [{ date: '2026-08-15', amount: 150, note: '', who: '周敏', at: 'x' }] } as Partial<SettleBill>)
    const legacy = { ...raw } as Record<string, unknown>
    delete legacy.rounds
    delete legacy.payments
    legacy.payments = [{ date: '2026-08-15', amount: 150, note: '', who: '周敏', at: 'x' }]
    const n = normalizeBill(legacy as unknown as SettleBill)
    expect(n.rounds).toEqual([])
    expect(n.payments![0]!.reversed).toBe(false)
    const kept = normalizeBill(mkBill({ rounds: [{ ver: 1, at: 'a', by: 'b', result: '已驳回', note: '', stampFiles: [], invFiles: [] }], payments: [payment({ reversed: true })] }) as SettleBill)
    expect(kept.rounds).toHaveLength(1)
    expect(kept.payments![0]!.reversed).toBe(true)
  })
})

describe('数据层 mock 轨: 作废 / 红冲', () => {
  let keepBills: typeof SETTLE_BILLS
  let keepApplies: typeof SETTLE_APPLIES
  beforeEach(() => {
    stubSession()
    keepBills = snap(SETTLE_BILLS)
    keepApplies = snap(SETTLE_APPLIES)
  })
  afterEach(() => {
    vi.unstubAllGlobals()
    restore(SETTLE_BILLS, keepBills)
    restore(SETTLE_APPLIES, keepApplies)
  })
  it('voidBill: 待付款 → 已退回, 释放申请, 留痕「作废结算单」', async () => {
    const b = mkBill({ state: '待付款', applies: ['SA-T-001'] })
    SETTLE_BILLS.push(b)
    await voidBill(b, '供应商账户变更')
    expect(b).toMatchObject({ state: BILL_OFF.back, rejectNote: '供应商账户变更', applies: [], released: ['SA-T-001'] })
    expect(b.logs.at(-1)).toMatchObject({ act: '作废结算单', detail: '供应商账户变更（1 张申请已释放，可重新发起）' })
    await voidBill(b, '') // 已退回静默不动
    expect(b.logs).toHaveLength(1)
  })
  it('reverseBillPay: 冲正后原行台账保留, 已付回减, 净付为零', async () => {
    const b = mkBill({ state: '支付中', paidAmount: 150, unpaidAmount: 250, payments: [payment()] })
    SETTLE_BILLS.push(b)
    await reverseBillPay(b, b.payments![0]!, '银行退汇')
    expect(b).toMatchObject({ state: '待付款', paidAmount: 0, unpaidAmount: 400 })
    expect(b.payments).toHaveLength(2)
    expect(b.payments![0]).toMatchObject({ amount: 150, reversed: true })
    expect(b.payments![1]).toMatchObject({ amount: -150, note: '银行退汇' })
  })
})

describe('弹窗: 无演示件 / 作废空意见当堂拦 / 付款台账冲正按钮', () => {
  let el: HTMLDivElement | null = null
  afterEach(() => {
    if (el) el.remove()
    el = null
    vi.unstubAllGlobals()
    document.body.innerHTML = ''
  })
  async function mount(comp: unknown, props: Record<string, unknown>, pinia = false): Promise<HTMLDivElement> {
    el = document.createElement('div')
    document.body.appendChild(el)
    const app = createApp({ render: () => h(comp as never, props) })
    if (pinia) {
      setActivePinia(createPinia())
      app.use(createPinia())
    }
    app.mount(el)
    await nextTick()
    await flushPromises()
    return el
  }
  it('上传弹窗无「带一份演示材料」钮', async () => {
    const root = await mount(SettleBillActModal, { act: 'upload', bill: mkBill({ state: '待供应商上传确认' }) })
    expect(root.textContent).not.toContain('带一份演示材料')
  })
  it('作废弹窗空意见当堂拦', async () => {
    const bill = mkBill({ state: '待付款', paidAmount: 0 })
    const root = await mount(SettleBillActModal, { act: 'void', bill })
    expect(root.textContent).toContain('作废不可恢复')
    const btn = [...root.querySelectorAll('button')].find((b) => (b.textContent ?? '').trim() === '作废')!
    btn.click()
    await nextTick()
    expect(root.textContent).toContain('作废意见必填')
    expect(bill.state).toBe('待付款')
  })
  it('结算单详情付款台账: 原始未冲行出「冲正」, 已冲行/冲正行不出; 空原因当堂拦', async () => {
    stubSession()
    const bill = mkBill({
      state: '支付中', paidAmount: 250, unpaidAmount: 150,
      payments: [payment({ id: 'p1', amount: 150, reversed: true }), payment({ id: 'p2', amount: 100, date: '2026-08-16' }),
        payment({ id: 'p3', amount: -150, date: '2026-08-17', reversed: false })],
    })
    SETTLE_BILLS.push(bill)
    try {
      const root = await mount(SettleBillDetailModal, { bill }, true)
      const reversals = [...root.querySelectorAll('button')].filter((b) => (b.textContent ?? '').trim() === '冲正')
      expect(reversals).toHaveLength(1) // 仅 p2 原始未冲行
      reversals[0]!.click()
      await nextTick()
      expect(root.textContent).toContain('冲正付款登记')
    } finally {
      SETTLE_BILLS.pop()
      document.body.innerHTML = ''
    }
  })
})

describe('API 轨请求体形状 (作废 / 红冲 / 上传恒带真实文件)', () => {
  it('bill-void {id,note}; bill-pay-reverse {id,paymentId,note}; bill-upload {id,files}', async () => {
    const calls: Array<{ url: string, body?: unknown }> = []
    const envelope = (data: unknown): { ok: boolean, json: () => Promise<{ code: string, message: string, data: unknown }> } =>
      ({ ok: true, json: async () => ({ code: 'OK', message: 'ok', data }) })
    vi.resetModules()
    vi.stubEnv('VITE_API_DOMAINS', 'settle')
    stubSession()
    const fetchSpy = vi.fn(async (url: string, init?: RequestInit) => {
      calls.push({ url, body: init?.body ? JSON.parse(String(init.body)) : undefined })
      if (url.endsWith('/api/settleApplies') || url.endsWith('/api/settleBills') || url.endsWith('/api/urgeLogs')) {
        return envelope({ rows: [], hiddenColumns: {} })
      }
      if (url.endsWith('/api/settle/bill-void') || url.endsWith('/api/settle/bill-pay-reverse')
        || url.endsWith('/api/settle/bill-upload')) return envelope(mkBill({ state: '待付款' }))
      throw new Error(`未预置的 URL: ${url}`)
    })
    vi.stubGlobal('fetch', fetchSpy)
    try {
      const settles = await import('@/data/settles')
      await settles.ensureSettlesBoot()
      calls.length = 0
      const b = mkBill({ state: '待付款' })
      await settles.voidBill(b, '账户变更')
      expect(calls.find((c) => c.url.endsWith('/api/settle/bill-void'))?.body)
        .toEqual({ id: 'SB-T-001', note: '账户变更' })

      calls.length = 0
      await settles.reverseBillPay(b, payment({ id: 88 }), '银行退汇')
      expect(calls.find((c) => c.url.endsWith('/api/settle/bill-pay-reverse'))?.body)
        .toEqual({ id: 'SB-T-001', paymentId: 88, note: '银行退汇' })

      calls.length = 0
      const files = { stamps: [{ name: 's.pdf', size: 1, type: 'application/pdf', path: 'settle/s.pdf' }],
        invs: [{ name: 'i.pdf', size: 1, type: 'application/pdf', path: 'settle/i.pdf' }] }
      await settles.billUpload(mkBill({ state: '待供应商上传确认' }), files)
      const up = calls.find((c) => c.url.endsWith('/api/settle/bill-upload'))
      expect(up?.body).toEqual({ id: 'SB-T-001', files })
    } finally {
      vi.unstubAllGlobals()
      vi.stubEnv('VITE_API_DOMAINS', 'mock')
    }
  })
})
