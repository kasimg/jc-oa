// @vitest-environment jsdom
// 工单 12: 财务收付与票据（ar / ap / invoices / reim）左侧筛选栏、顶栏动作与底部悬浮批量栏 TDD 测试
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createApp, h, nextTick, type App } from 'vue'
import { createPinia } from 'pinia'
import { createMemoryHistory, createRouter, type Router } from 'vue-router'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

import FilterRail from '@/components/FilterRail.vue'
import TopbarActionsBar from '@/components/TopbarActionsBar.vue'
import { provideFilterRail } from '@/components/filterRailBridge'
import { provideTopbarActions } from '@/components/topbarActionsBridge'
import { vOaTip } from '@/components/oaTip'
import ArPage from '@/views/ar/index.vue'
import ApPage from '@/views/ap/index.vue'
import InvoicesPage from '@/views/invoices/index.vue'
import ReimPage from '@/views/reim/index.vue'
import { RECEIVABLES, type Receivable } from '@/data/receivables'
import { PAYROLL_PAYMENTS, SETTLE_BILLS, type SettleBill } from '@/data/settles'
import { REIMBURSEMENTS, type Reimbursement } from '@/data/reimbursements'
import { INVOICES, type Invoice } from '@/data/invoices'
import { clearToasts } from '@/stores/toast'
import { flushPromises } from './helpers/flushPromises'

const SESSION_KEY = 'oa-copy.session'

interface Host { el: HTMLDivElement; app: App; router: Router }
const hosts: Host[] = []

async function settle(): Promise<void> {
  await flushPromises()
  await nextTick()
}

function loginAll(): void {
  localStorage.setItem(SESSION_KEY, JSON.stringify({
    user: 'admin', name: '管理员', role: '管理员', menus: ['*'],
    can: ['ar.entry', 'ar.receipt', 'ar.invoice', 'dunning', 'settle.pay', 'reim.pay', 'baseoperating.payment'],
  }))
}

async function mountWithShell(comp: unknown, path: string): Promise<Host> {
  loginAll()
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/ar', name: 'ar', component: ArPage },
      { path: '/ap', name: 'ap', component: ApPage },
      { path: '/invoices', name: 'invoices', component: InvoicesPage },
      { path: '/reim', name: 'reim', component: ReimPage },
      { path: '/settle', name: 'settle', component: { render: () => null } },
      { path: '/:pathMatch(.*)*', component: { render: () => null } },
    ],
  })
  await router.push(path)
  await router.isReady()

  const Shell = {
    setup() {
      const filterRail = provideFilterRail()
      const topbar = provideTopbarActions()
      return () => h('div', { class: 'test-shell' }, [
        h('header', { 'data-testid': 'test-topbar' }, [
          h(TopbarActionsBar, { actions: topbar.actions.value }),
        ]),
        filterRail.config.value
          ? h('aside', { 'data-testid': 'test-filter-rail' }, [h(FilterRail, { config: filterRail.config.value })])
          : null,
        h('main', { 'data-testid': 'test-main' }, [h(comp as never)]),
      ])
    },
  }

  const el = document.createElement('div')
  document.body.appendChild(el)
  const app = createApp(Shell)
  app.use(createPinia())
  app.use(router)
  app.directive('oa-tip', vOaTip)
  app.mount(el)
  await settle()
  const host = { el, app, router }
  hosts.push(host)
  return host
}

let keepAr: Receivable[]
let keepBills: SettleBill[]
let keepPayroll: typeof PAYROLL_PAYMENTS
let keepReims: Reimbursement[]
let keepInvs: Invoice[]

beforeEach(() => {
  keepAr = JSON.parse(JSON.stringify(RECEIVABLES))
  keepBills = JSON.parse(JSON.stringify(SETTLE_BILLS))
  keepPayroll = JSON.parse(JSON.stringify(PAYROLL_PAYMENTS))
  keepReims = JSON.parse(JSON.stringify(REIMBURSEMENTS))
  keepInvs = JSON.parse(JSON.stringify(INVOICES))
})

afterEach(() => {
  while (hosts.length) {
    const m = hosts.pop()!
    m.app.unmount()
    m.el.remove()
  }
  RECEIVABLES.splice(0, RECEIVABLES.length, ...keepAr)
  SETTLE_BILLS.splice(0, SETTLE_BILLS.length, ...keepBills)
  PAYROLL_PAYMENTS.splice(0, PAYROLL_PAYMENTS.length, ...keepPayroll)
  REIMBURSEMENTS.splice(0, REIMBURSEMENTS.length, ...keepReims)
  INVOICES.splice(0, INVOICES.length, ...keepInvs)
  localStorage.clear()
  clearToasts()
  document.body.innerHTML = ''
})

describe('工单 12 · 财务收付与票据（筛选栏 + 顶栏动作 + 底部悬浮批量栏）', () => {
  it('AR 收款台账: 动作注入顶栏、视角与筛选进左侧筛选栏并隐藏旧顶部筛选行', async () => {
    RECEIVABLES.splice(0, RECEIVABLES.length,
      { id: 'AR-1', customer: 'C1', customerShort: '甲客户', proj: 'P1', amount: 1200.5, state: '已录入', due: '2026-03-10', gotAt: '', invoice: 'INV-1', dunning: 0, logs: [], dunLogs: [], settleFiles: [] },
      { id: 'AR-2', customer: 'C2', customerShort: '乙客户', proj: 'P2', amount: 250.25, state: '已回款', due: '2026-04-05', gotAt: '2026-04-05', invoice: 'INV-2', dunning: 0, logs: [], dunLogs: [], settleFiles: [] },
    )
    const { el } = await mountWithShell(ArPage, '/ar')
    const topbar = el.querySelector('[data-testid="test-topbar"]')!
    const rail = el.querySelector('[data-testid="test-filter-rail"]')
    const main = el.querySelector('[data-testid="test-main"]')!

    expect(rail).toBeTruthy()
    topbar.querySelector<HTMLButtonElement>('[data-test="topbar-more-btn"]')?.click()
    await settle()
    expect(topbar.textContent).toContain('开票并生成待收款')
    expect(topbar.textContent).toContain('AR 手动录入')
    expect(topbar.textContent).toContain('批量确认收款')
    // 旧 ListPane 顶部筛选行已隐藏
    expect(main.querySelector('input[placeholder*="搜索收款单号"]')).toBeNull()

    // 点击左侧筛选栏视角「已录入」应同步收窄表格
    const scopeBtn = [...rail!.querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent?.trim() === '已录入')!
    scopeBtn.click()
    await settle()
    expect(main.querySelectorAll('tbody tr')).toHaveLength(1)
    expect(main.textContent).toContain('AR-1')
  })

  it('AP 付款台账: 页面动作进顶栏、筛选进左侧栏、批量标记与导出所选进入底部悬浮批量栏', async () => {
    SETTLE_BILLS.splice(0, SETTLE_BILLS.length,
      { id: 'SB-101', sup: 'S1', payer: '镇江嘉创', month: '2026-11', payMonth: '2026-11', amount: 300, bonus: 0, mid: 150, end: 150, bank: '工行', acct: '6222', applies: [], released: [], genAt: '2026-11-01', genBy: '财务', batchNote: '', payNote: '', payNoteLogs: [], costAt: '', costNode: '', agreementNo: '', periods: ['2026-11'], supplement: false, ver: 1, rejectNote: '', rounds: [], stampFiles: [], invFiles: [], logs: [], paidAmount: 0, payments: [], state: '待付款' } as unknown as SettleBill,
      { id: 'SB-102', sup: 'S2', payer: '毕节嘉创', month: '2026-11', payMonth: '2026-11', amount: 700, bonus: 0, mid: 350, end: 350, bank: '招行', acct: '6214', applies: [], released: [], genAt: '2026-11-02', genBy: '财务', batchNote: '', payNote: '', payNoteLogs: [], costAt: '', costNode: '', agreementNo: '', periods: ['2026-11'], supplement: false, ver: 1, rejectNote: '', rounds: [], stampFiles: [], invFiles: [], logs: [], paidAmount: 700, payments: [], state: '支付成功' } as unknown as SettleBill,
    )
    REIMBURSEMENTS.splice(0, REIMBURSEMENTS.length)
    PAYROLL_PAYMENTS.splice(0, PAYROLL_PAYMENTS.length)
    const { el } = await mountWithShell(ApPage, '/ap')
    const topbar = el.querySelector('[data-testid="test-topbar"]')!
    const rail = el.querySelector('[data-testid="test-filter-rail"]')
    const main = el.querySelector('[data-testid="test-main"]')!

    expect(rail).toBeTruthy()
    topbar.querySelector<HTMLButtonElement>('[data-test="topbar-more-btn"]')?.click()
    await settle()
    expect(topbar.textContent).toContain('导出打款汇总表')
    expect(topbar.textContent).toContain('前往结算管理')
    expect(main.querySelector('input[placeholder*="搜索单号"]')).toBeNull()

    // 勾选一行后底部悬浮批量栏应出现「批量标记支付成功」与「导出所选」
    const chk = main.querySelector<HTMLInputElement>('tbody input[type="checkbox"]')!
    chk.click()
    await settle()
    const floatBar = main.querySelector('[data-test="floating-batch-bar"]')
    expect(floatBar).toBeTruthy()
    expect(floatBar?.textContent).toContain('批量标记支付成功')
    expect(floatBar?.textContent).toContain('导出所选')
  })

  it('票据管理 Invoices: 动作注入顶栏、方向视角与筛选进左侧筛选栏并隐藏旧顶部筛选行', async () => {
    const { el } = await mountWithShell(InvoicesPage, '/invoices')
    const topbar = el.querySelector('[data-testid="test-topbar"]')!
    const rail = el.querySelector('[data-testid="test-filter-rail"]')
    const main = el.querySelector('[data-testid="test-main"]')!

    expect(rail).toBeTruthy()
    topbar.querySelector<HTMLButtonElement>('[data-test="topbar-more-btn"]')?.click()
    await settle()
    expect(topbar.textContent).toContain('客户名称映射')
    expect(topbar.textContent).toContain('上传 PDF 发票并解析')
    expect(main.querySelector('input[placeholder*="搜索发票号码"]')).toBeNull()
  })

  it('报销管理 Reim: 筛选进左侧筛选栏并隐藏旧顶部筛选行', async () => {
    const { el } = await mountWithShell(ReimPage, '/reim')
    const rail = el.querySelector('[data-testid="test-filter-rail"]')
    const main = el.querySelector('[data-testid="test-main"]')!

    expect(rail).toBeTruthy()
    expect(main.querySelector('input[placeholder*="搜索报销单号"]')).toBeNull()
  })
})
