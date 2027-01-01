// @vitest-environment jsdom
// Ticket 06 财务核心域表头合并排序筛选与交叉分面联动测试:
// ① AR 收款台账: 极简顶栏 + 快捷状态开关同步表头状态列 + 高精度金额区间/排序 + 日期双分签互斥;
// ② AP 付款待办: 筛选变更(含快捷开关与搜索)自动清空已勾选, 仅改排序保留勾选 + 合计行随筛选实时重算;
// ③ 银行流水: 顶栏月份开关与表头交叉分面同步收窄 + #foot 支出合计随筛选更新;
// ④ 项目月度对账台账 & 对账异常中心: 字段 ACL hiddenColumns 隐藏列不可筛 + 多值标签拆分 + 仅看未关闭联动 + #foot 同口径;
// ⑤ 报销管理 & 会计科目: #foot 合计随筛选更新 + 多值辅助核算拆单值.
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createApp, defineComponent, h, nextTick, type App } from 'vue'
import { createPinia } from 'pinia'
import { createMemoryHistory, createRouter, type Router } from 'vue-router'
import FilterRail from '@/components/FilterRail.vue'
import { provideFilterRail } from '@/components/filterRailBridge'
import { provideTopbarActions } from '@/components/topbarActionsBridge'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

import ArPage from '@/views/ar/index.vue'
import ApPage from '@/views/ap/index.vue'
import BankPage from '@/views/bank/index.vue'
import ReconcilePage from '@/views/reconcile/index.vue'
import ReconcileExceptionsPage from '@/views/reconcileexceptions/index.vue'
import ReimPage from '@/views/reim/index.vue'
import AcctSubjectPage from '@/views/acctsubject/index.vue'
import { RECEIVABLES, type Receivable } from '@/data/receivables'
import { PAYROLL_PAYMENTS, SETTLE_BILLS, type SettleBill } from '@/data/settles'
type PayrollPayment = (typeof PAYROLL_PAYMENTS)[number]
import { BANK_ACCOUNTS, BANK_FLOWS, type BankFlow } from '@/data/banks'
import { RECONCILE_HIDDEN, RECONCILE_ROWS, reconcileRowOf } from '@/data/reconcile'
import {
  RECONCILE_EXCEPTION_HIDDEN, RECONCILE_EXCEPTION_ROWS, reconcileExceptionOf,
} from '@/data/reconcileExceptions'
import { REIMBURSEMENTS, type Reimbursement } from '@/data/reimbursements'
import { ACCT_SUBJECTS } from '@/data/acct'
import { vOaTip } from '@/components/oaTip'
import { clearToasts } from '@/stores/toast'
import { flushPromises } from './helpers/flushPromises'

const SESSION_KEY = 'oa-copy.session'

interface Host { el: HTMLDivElement; app: App; router: Router }
const hosts: Host[] = []

async function tick(): Promise<void> {
  await flushPromises()
  await nextTick()
}

function loginAll(): void {
  localStorage.setItem(SESSION_KEY, JSON.stringify({
    user: 'admin', name: '管理员', role: '管理员', menus: ['*'],
    can: ['ar.entry', 'ar.receipt', 'ar.invoice', 'settle.pay', 'reim.pay', 'reconcile.export', 'bank.import', 'flow.match'],
  }))
}

async function mountView(comp: unknown, path: string): Promise<Host> {
  loginAll()
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/ar', name: 'ar', component: ArPage },
      { path: '/ap', name: 'ap', component: ApPage },
      { path: '/bank', name: 'bank', component: BankPage },
      { path: '/reconcile', name: 'reconcile', component: ReconcilePage },
      { path: '/reconcileexceptions', name: 'reconcileexceptions', component: ReconcileExceptionsPage },
      { path: '/reim', name: 'reim', component: ReimPage },
      { path: '/acctsubject', name: 'acctsubject', component: AcctSubjectPage },
      { path: '/:pathMatch(.*)*', component: { render: () => null } },
    ],
  })
  await router.push(path)
  await router.isReady()
  const el = document.createElement('div')
  document.body.appendChild(el)
  const Shell = defineComponent({
    name: 'FinanceFilterTestShell',
    setup() {
      const filterRail = provideFilterRail()
      provideTopbarActions()
      return () => h('div', { class: 'flex' }, [
        filterRail.config.value ? h(FilterRail, { config: filterRail.config.value }) : null,
        h('div', { class: 'flex-1' }, [h(comp as never)]),
      ])
    },
  })
  const app = createApp(Shell)
  app.use(createPinia())
  app.use(router)
  app.directive('oa-tip', vOaTip)
  app.mount(el)
  await tick()
  const host = { el, app, router }
  hosts.push(host)
  return host
}

function triggerOf(el: HTMLElement, colKey: string): HTMLElement {
  const trg = el.querySelector<HTMLElement>(`table [data-col-key="${colKey}"]`)
  if (!trg) throw new Error(`找不到列头触发器「${colKey}」`)
  return trg
}

function popover(): HTMLElement {
  const pop = document.body.querySelector<HTMLElement>('[data-testid="oa-hf-popover"]')
  if (!pop) throw new Error('表头浮层未打开')
  return pop
}

async function clickSortAsc(colEl: HTMLElement): Promise<void> {
  colEl.click()
  await tick()
  const pop = popover()
  const btn = [...pop.querySelectorAll<HTMLButtonElement>('button')]
    .find((b) => /从小到大|升序|A → Z|最早/.test(b.textContent ?? ''))
  if (!btn) throw new Error(`找不到升序按钮; 实际=${pop.textContent}`)
  btn.click()
  await tick()
}

async function checkOptionAndConfirm(colEl: HTMLElement, optionText: string): Promise<void> {
  colEl.click()
  await tick()
  const pop = popover()
  const chk = [...pop.querySelectorAll<HTMLLabelElement>('label')]
    .find((l) => l.textContent?.includes(optionText))
    ?.querySelector<HTMLInputElement>('input[type="checkbox"]')
  if (!chk) throw new Error(`找不到选项「${optionText}」; 实际=${pop.textContent}`)
  chk.click()
  await tick()
  const okBtn = [...pop.querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent?.trim() === '确定')
  if (!okBtn) throw new Error('找不到「确定」按钮')
  okBtn.click()
  await tick()
}

async function setNumRangeAndConfirm(colEl: HTMLElement, minVal: string, maxVal: string): Promise<void> {
  colEl.click()
  await tick()
  const pop = popover()
  const numInputs = [...pop.querySelectorAll<HTMLInputElement>('input[type="number"]')]
  if (numInputs.length < 2) throw new Error('找不到数值区间输入框')
  const [minInp, maxInp] = numInputs as [HTMLInputElement, HTMLInputElement]
  minInp.value = minVal
  minInp.dispatchEvent(new Event('input', { bubbles: true }))
  maxInp.value = maxVal
  maxInp.dispatchEvent(new Event('input', { bubbles: true }))
  await tick()
  const okBtn = [...pop.querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent?.trim() === '确定')
  okBtn!.click()
  await tick()
}

function bodyRowTexts(el: HTMLElement): string[] {
  return [...el.querySelectorAll('tbody tr')].map((tr) => tr.textContent ?? '')
}

let keepAr: Receivable[]
let keepBills: SettleBill[]
let keepPayroll: PayrollPayment[]
let keepFlows: BankFlow[]
let keepReims: Reimbursement[]

beforeEach(() => {
  keepAr = JSON.parse(JSON.stringify(RECEIVABLES))
  keepBills = JSON.parse(JSON.stringify(SETTLE_BILLS))
  keepPayroll = JSON.parse(JSON.stringify(PAYROLL_PAYMENTS))
  keepFlows = JSON.parse(JSON.stringify(BANK_FLOWS))
  keepReims = JSON.parse(JSON.stringify(REIMBURSEMENTS))
})

afterEach(() => {
  while (hosts.length) {
    const h = hosts.pop()!
    h.app.unmount()
    h.el.remove()
  }
  RECEIVABLES.splice(0, RECEIVABLES.length, ...keepAr)
  SETTLE_BILLS.splice(0, SETTLE_BILLS.length, ...keepBills)
  PAYROLL_PAYMENTS.splice(0, PAYROLL_PAYMENTS.length, ...keepPayroll)
  BANK_FLOWS.splice(0, BANK_FLOWS.length, ...keepFlows)
  REIMBURSEMENTS.splice(0, REIMBURSEMENTS.length, ...keepReims)
  RECONCILE_ROWS.splice(0, RECONCILE_ROWS.length)
  RECONCILE_HIDDEN.ledger = []
  RECONCILE_EXCEPTION_ROWS.splice(0, RECONCILE_EXCEPTION_ROWS.length)
  RECONCILE_EXCEPTION_HIDDEN.list = []
  localStorage.clear()
  clearToasts()
  document.body.innerHTML = ''
})

describe('AR 收款台账 · 极简顶栏、快捷开关与高精度数值/日期筛选', () => {
  it('快捷状态开关同步状态筛选胶囊并收窄客户候选, 金额区间/排序按精确数值而非逗号文本', async () => {
    RECEIVABLES.splice(0, RECEIVABLES.length,
      { id: 'AR-1', customer: 'C1', customerShort: '甲客户', proj: 'P1', amount: 1200.5, state: '已录入', due: '2026-03-10', gotAt: '', invoice: 'INV-1', dunning: 0, logs: [], dunLogs: [], settleFiles: [] },
      { id: 'AR-2', customer: 'C2', customerShort: '乙客户', proj: 'P2', amount: 250.25, state: '已回款', due: '2026-04-05', gotAt: '2026-04-05', invoice: 'INV-2', dunning: 0, logs: [], dunLogs: [], settleFiles: [] },
      { id: 'AR-3', customer: 'C3', customerShort: '', proj: 'P3', amount: 5000, state: '整理中', due: '', gotAt: '', invoice: '', dunning: 0, logs: [], dunLogs: [], settleFiles: [] },
    )
    const { el } = await mountView(ArPage, '/ar')
    expect(bodyRowTexts(el)).toHaveLength(3)

    // 点击左侧筛选栏视角「已录入」→ 同步出现已选条件胶囊且收窄客户列候选
    const chipBtn = [...el.querySelectorAll<HTMLButtonElement>('button[data-test="filter-rail-scope"]')].find((b) => b.textContent?.trim() === '已录入')!
    chipBtn.click()
    await tick()
    expect(el.textContent).toContain('状态: 已录入')
    expect(bodyRowTexts(el)).toHaveLength(1)
    triggerOf(el, 'cust').click()
    await tick()
    const custPopText = popover().textContent ?? ''
    expect(custPopText).toContain('甲客户 (1)')
    expect(custPopText).not.toContain('乙客户')
    // 点取消关闭浮层并清除胶囊
    const cancelBtn = [...popover().querySelectorAll('button')].find((b) => b.textContent?.trim() === '取消')!
    cancelBtn.click()
    await tick()
    el.querySelector<HTMLButtonElement>('button[aria-label="清除状态筛选"]')!.click()
    await tick()
    expect(bodyRowTexts(el)).toHaveLength(3)

    // 金额区间筛选 [200, 1300] (跨千分位格式化字符串 '1,200.50')
    await setNumRangeAndConfirm(triggerOf(el, 'amount'), '200', '1300')
    expect(bodyRowTexts(el).map((t) => t.includes('AR-1') || t.includes('AR-2'))).toEqual([true, true])

    // 金额升序: 250.25 在 1200.50 之前
    await clickSortAsc(triggerOf(el, 'amount'))
    const rowsAfterSort = bodyRowTexts(el)
    expect(rowsAfterSort[0]).toContain('AR-2')
    expect(rowsAfterSort[1]).toContain('AR-1')

    // 约定回款日按月双分签切换筛选
    const clearAll = el.querySelector<HTMLButtonElement>('[data-test="filter-rail-clear"]')!
    clearAll.click()
    await tick()
    triggerOf(el, 'due').click()
    await tick()
    const monthTab = [...popover().querySelectorAll('button')].find((b) => b.textContent?.includes('按月勾选'))!
    monthTab.click()
    await tick()
    const blankChk = [...popover().querySelectorAll('label')]
      .find((l) => l.textContent?.includes('（空白）'))
      ?.querySelector<HTMLInputElement>('input[type="checkbox"]')
    expect(blankChk).toBeTruthy()
    blankChk!.click()
    await tick()
    ;[...popover().querySelectorAll('button')].find((b) => b.textContent?.trim() === '确定')!.click()
    await tick()
    expect(bodyRowTexts(el)).toHaveLength(1)
    expect(bodyRowTexts(el)[0]).toContain('AR-3')
  })
})

describe('AP 付款待办 · 勾选清空安全、排序保勾选与合计联动', () => {
  it('筛选变更自动清空已勾选, 仅改排序保留勾选; #foot 合计严格随筛选行更新', async () => {
    SETTLE_BILLS.splice(0, SETTLE_BILLS.length,
      { id: 'SB-101', sup: 'S1', payer: '镇江嘉创', month: '2026-11', payMonth: '2026-11', amount: 300, bonus: 0, mid: 150, end: 150, bank: '工行', acct: '6222', applies: [], released: [], genAt: '2026-11-01', genBy: '财务', batchNote: '', payNote: '', payNoteLogs: [], costAt: '', costNode: '', agreementNo: '', periods: ['2026-11'], supplement: false, ver: 1, rejectNote: '', rounds: [], stampFiles: [], invFiles: [], logs: [], paidAmount: 0, payments: [], state: '待付款' } as unknown as SettleBill,
      { id: 'SB-102', sup: 'S2', payer: '毕节嘉创', month: '2026-11', payMonth: '2026-11', amount: 700, bonus: 0, mid: 350, end: 350, bank: '招行', acct: '6214', applies: [], released: [], genAt: '2026-11-02', genBy: '财务', batchNote: '', payNote: '', payNoteLogs: [], costAt: '', costNode: '', agreementNo: '', periods: ['2026-11'], supplement: false, ver: 1, rejectNote: '', rounds: [], stampFiles: [], invFiles: [], logs: [], paidAmount: 700, payments: [], state: '支付成功' } as unknown as SettleBill,
    )
    REIMBURSEMENTS.splice(0, REIMBURSEMENTS.length)
    PAYROLL_PAYMENTS.splice(0, PAYROLL_PAYMENTS.length)
    const { el } = await mountView(ApPage, '/ap')

    // 勾选第一行 SB-102 (待付款/已付款均有)
    const rowChecks = [...el.querySelectorAll<HTMLInputElement>('tbody input[type="checkbox"]')]
    expect(rowChecks.length).toBeGreaterThanOrEqual(2)
    rowChecks[0]!.click()
    await tick()
    expect(el.textContent).toContain('已选 1 项')

    // 仅调整金额排序: 必须保留已勾选!
    await clickSortAsc(triggerOf(el, 'amount'))
    expect(el.textContent).toContain('已选 1 项')

    // 切换快捷开关「待付款」: 筛选变更必须自动清空已勾选, 且 #foot 合计同步变为 300.00!
    const pendingChip = [...el.querySelectorAll('button')].find((b) => b.textContent?.trim() === '待付款')!
    pendingChip.click()
    await tick()
    expect(el.textContent).not.toContain('已选 1 项')
    const footText = el.querySelector('tfoot')?.textContent ?? ''
    expect(footText).toContain('合计 1 笔')
    expect(footText).toContain('300.00')
  })
})

describe('银行流水 · 顶栏月份开关与支出合计联动', () => {
  it('按方向列筛选后 #foot 支出合计仅统计筛选结果内支出行', async () => {
    BANK_ACCOUNTS.splice(0, BANK_ACCOUNTS.length, { id: 'BA-1', entity: '镇江嘉创', bank: '工行', name: '嘉创工行', rule: '', monthIn: 1000, monthOut: 200, balance: 800 })
    BANK_FLOWS.splice(0, BANK_FLOWS.length,
      { id: 'BF-1', date: '2026-12-05', dir: '支出', summary: '供应商打款', detailNode: '', source: '', state: '待核销', amount: 120.5, payer: '供应商甲', account: '嘉创工行', proj: '', writeOffTo: '' },
      { id: 'BF-2', date: '2026-12-06', dir: '收入', summary: '客户回款', detailNode: '', source: '', state: '待核销', amount: 900, payer: '客户甲', account: '嘉创工行', proj: '', writeOffTo: '' },
    )
    const { el } = await mountView(BankPage, '/bank')
    // 默认月份选中 2026-12; 筛选「嘉创工行」方向为「收入」后支出合计应变为 0.00
    const flowTableFoot = () => [...el.querySelectorAll('tfoot')].pop()?.textContent ?? ''
    expect(flowTableFoot()).toContain('120.50')

    await checkOptionAndConfirm(triggerOf(el, 'dir'), '收入')
    expect(flowTableFoot()).toContain('0.00')
  })
})

describe('对账台账 & 异常中心 · 字段 ACL 隐列、多值标签拆分与合计联动', () => {
  it('项目月度对账台账: hiddenColumns 隐藏列不出表头触发器, 多值 tags 拆分筛选且 #foot 同口径', async () => {
    RECONCILE_HIDDEN.ledger = ['customerShort', 'projectBalance']
    RECONCILE_ROWS.splice(0, RECONCILE_ROWS.length,
      reconcileRowOf({
        month: '2026-11', proj: 'PRJ-1', projectName: '项目一', tags: ['长期', '重点'],
        customerSettled: true, customerSettlementState: '已结算',
        projectReceivable: '100.00', ourInvoiced: '100.00', customerReceived: '50.00',
        supplierPayable: '40.00', pendingTotal: '0.00', supplierPaid: '20.00',
        projectBalance: '60.00', projectUnsettled: '20.00',
      }),
      reconcileRowOf({
        month: '2026-11', proj: 'PRJ-2', projectName: '项目二', tags: ['短期'],
        customerSettled: false, customerSettlementState: '未结算',
        projectReceivable: null, ourInvoiced: '0.00', customerReceived: '0.00',
        supplierPayable: '30.00', pendingTotal: '0.00', supplierPaid: '0.00',
        projectBalance: null, projectUnsettled: '30.00',
      }),
    )
    const { el } = await mountView(ReconcilePage, '/reconcile')
    const ledgerTabBtn = [...el.querySelectorAll('button')].find((b) => b.textContent?.includes('项目明细'))!
    ledgerTabBtn.click()
    await tick()

    // ACL 隐藏列 customerShort / projectBalance 不可见、不可筛
    expect(el.querySelector('[data-col-key="customerShort"]')).toBeNull()
    expect(el.querySelector('[data-col-key="projectBalance"]')).toBeNull()

    // 多值 tags 列拆为单值「长期 (1)」「重点 (1)」「短期 (1)」
    await checkOptionAndConfirm(triggerOf(el, 'tags'), '长期')
    expect(bodyRowTexts(el)).toHaveLength(1)
    expect(bodyRowTexts(el)[0]).toContain('PRJ-1')
    expect(el.querySelector('tfoot')?.textContent).toContain('100.00')
    expect(el.querySelector('tfoot')?.textContent).toContain('40.00')
  })

  it('对账异常中心: ACL 隐藏列不渲染不可筛, 仅看未关闭开关收窄表头候选项', async () => {
    RECONCILE_EXCEPTION_HIDDEN.list = ['party']
    RECONCILE_EXCEPTION_ROWS.splice(0, RECONCILE_EXCEPTION_ROWS.length,
      reconcileExceptionOf({ key: 'K1', kind: 'EXCEPTION', kindText: '异常', category: 'INVOICE_DIFF', categoryText: '逐票差异', proj: 'PRJ-1', docNo: 'INV-1', open: true }),
      reconcileExceptionOf({ key: 'K2', kind: 'TODO', kindText: '待办', category: 'BILL_UNPAID', categoryText: '未付清', proj: 'PRJ-2', docNo: 'SB-2', open: false }),
    )
    const { el } = await mountView(ReconcileExceptionsPage, '/reconcileexceptions')
    expect(el.querySelector('[data-col-key="party"]')).toBeNull()

    const onlyOpenSel = el.querySelector('[data-shared-key="onlyOpen"]') as HTMLSelectElement
    onlyOpenSel.value = 'true'
    onlyOpenSel.dispatchEvent(new Event('change'))
    await tick()
    expect(bodyRowTexts(el)).toHaveLength(1)
    expect(bodyRowTexts(el)[0]).toContain('INV-1')

    triggerOf(el, 'kind').click()
    await tick()
    const popText = popover().textContent ?? ''
    expect(popText).toContain('异常 (1)')
    expect(popText).not.toContain('待办')
  })
})

describe('报销管理 & 会计科目 · 合计联动与多值辅助核算拆分', () => {
  it('报销管理筛选后 #foot 合计随结果同步更新', async () => {
    REIMBURSEMENTS.splice(0, REIMBURSEMENTS.length,
      { id: 'BX-1', ver: 1, person: '张三', account: '', dept: '标注部', proj: '', projName: '', feeType: '非项目费用', amount: 120.5, state: '已付款', reason: '交通', month: '2026-11', occurredOn: '2026-11-01', attributionMonth: '2026-11', payNote: '', payAt: '', node: '', rdCat: '', rdProj: '', logs: [], invFiles: [] },
      { id: 'BX-2', ver: 1, person: '李四', account: '', dept: '技术部', proj: '', projName: '', feeType: '项目专项费用', amount: 80, state: '待付款', reason: '设备', month: '2026-11', occurredOn: '2026-11-02', attributionMonth: '2026-11', payNote: '', payAt: '', node: '', rdCat: '', rdProj: '', logs: [], invFiles: [] },
    )
    const { el } = await mountView(ReimPage, '/reim')
    // ADR 0028: 持「全部」点默认落全部签; 先切「我发起的」再切回「全部」触发拉数 (无 KeepAlive 的挂载无 onActivated)
    const mineBtn = [...el.querySelectorAll('button')].find((b) => b.textContent?.trim() === '我发起的')
    mineBtn?.click()
    await tick()
    const allBtn = [...el.querySelectorAll('button')].find((b) => b.textContent?.trim() === '全部')
    allBtn?.click()
    await tick()
    expect(el.querySelector('tfoot')?.textContent).toContain('200.50')

    await checkOptionAndConfirm(triggerOf(el, 'person'), '张三')
    expect(el.querySelector('tfoot')?.textContent).toContain('120.50')
  })

  it('会计科目 aux 多值列拆单值筛选', async () => {
    expect(ACCT_SUBJECTS.length).toBeGreaterThan(0)
    const { el } = await mountView(AcctSubjectPage, '/acctsubject')
    triggerOf(el, 'aux').click()
    await tick()
    const popText = popover().textContent ?? ''
    expect(popText).toContain('部门')
    expect(popText).not.toContain('部门、项目')
  })
})
