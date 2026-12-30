// @vitest-environment jsdom
// 经营看板交互回归 (ticket 09 review):
// ① 切换页签/指标后卡片/图表/明细全区域重拉; ② 下钻透传供应商/核算状态筛选, 费用/报销/应付按命中项目裁行.
import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises } from './helpers/flushPromises'

const envelope = (data: unknown): unknown => ({
  ok: true, status: 200, json: async () => ({ code: 'OK', message: 'ok', data }),
})

const summaryWire = (): Record<string, unknown> => ({
  periodType: 'month', from: '2026-11', to: '2026-11', months: ['2026-11'], fullPeriod: false,
  asOf: '2026-12-25', projectCount: 1, forecastScope: 'full_period', forecastLabel: '项目全期',
  forecast: { accountingState: 'running', accountingStateText: '执行中' },
  period: { projectReceivable: '1000.00', projectBalance: '600.00' },
})

const projectWire = (): Record<string, unknown> => ({
  proj: 'PRJ-A', projectName: '项目甲', businessMonths: ['2026-11'],
  forecast: { accountingState: 'running', accountingStateText: '执行中' },
  period: { projectReceivable: '1000.00', projectBalance: '600.00' },
})

const analysisWire = (over: Record<string, unknown> = {}): Record<string, unknown> => ({
  view: 'projectPnl', dimension: 'project', dimKey: 'PRJ-A', dimLabel: '项目甲', rank: 1,
  proj: 'PRJ-A', projectName: '项目甲', month: '2026-11', periodType: 'month',
  from: '2026-11', to: '2026-11', current: { projectReceivable: '1000.00' },
  previousPeriod: null, yearAgo: null, ...over,
})

describe('operating 看板页签切换全区域刷新', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    vi.unstubAllEnvs()
    vi.resetModules()
    document.body.innerHTML = ''
  })

  it('切换页签触发卡片/趋势/分析明细重拉并带新视图与维度', async () => {
    vi.resetModules()
    vi.stubEnv('VITE_API_DOMAINS', 'operating')
    localStorage.setItem('oa-copy.session', JSON.stringify({
      user: 'admin', name: '管理员', role: '管理员', menus: ['*'],
    }))
    const calls: string[] = []
    vi.stubGlobal('fetch', vi.fn(async (input: unknown) => {
      const url = String(input)
      calls.push(url)
      if (url.includes('/api/operatingSummary')) return envelope({ rows: summaryWire(), hiddenColumns: {} })
      if (url.includes('/api/operatingOverview')) return envelope({ rows: [projectWire()], hiddenColumns: {} })
      if (url.includes('/api/operatingAnalysis')) return envelope({ rows: [analysisWire()], hiddenColumns: {} })
      if (url.includes('/api/operatingSavedViews')) return envelope({ rows: [], hiddenColumns: {} })
      return envelope({ rows: [] })
    }))

    const { createApp, defineComponent, h } = await import('vue')
    const { createPinia } = await import('pinia')
    const { createMemoryHistory, createRouter } = await import('vue-router')
    const Index = (await import('@/views/operating/index.vue')).default
    const { provideTopbarActions } = await import('@/components/topbarActionsBridge')
    const TopbarActionsBar = (await import('@/components/TopbarActionsBar.vue')).default
    const { provideFilterRail } = await import('@/components/filterRailBridge')
    const FilterRail = (await import('@/components/FilterRail.vue')).default
    const router = createRouter({
      history: createMemoryHistory(),
      routes: [{ path: '/operating', name: 'operating', component: Index }],
    })
    await router.push('/operating')
    await router.isReady()
    const el = document.createElement('div')
    document.body.appendChild(el)
    const Shell = defineComponent({
      setup() {
        const topbar = provideTopbarActions()
        const rail = provideFilterRail()
        return () => h('div', [
          h(TopbarActionsBar, { actions: topbar.actions.value }),
          rail.config.value ? h(FilterRail, { config: rail.config.value }) : null,
          h(Index),
        ])
      },
    })
    const app = createApp(Shell)
    app.use(createPinia())
    app.use(router)
    app.mount(el)
    await flushPromises()
    el.querySelector<HTMLButtonElement>('[data-test="topbar-more-btn"]')?.click()
    await flushPromises()
    const refreshBtn = [...el.querySelectorAll('[data-test="topbar-action-btn"], [data-test="topbar-more-item"]')]
      .find((b) => (b.textContent ?? '').includes('刷新')) as HTMLButtonElement
    refreshBtn.click()
    await flushPromises()
    await flushPromises()
    calls.length = 0

    const scopeBtn = (label: string) => [...el.querySelectorAll('[data-test="filter-rail-scope"]')]
      .find((b) => (b.textContent ?? '').includes(label)) as HTMLButtonElement
    scopeBtn('项目盈亏').click()
    await flushPromises()
    await flushPromises()
    const analysisCall = calls.find((u) => u.includes('/api/operatingAnalysis')
      && u.includes('view=projectPnl'))
    expect(analysisCall).toBeTruthy()
    expect(analysisCall).toContain('dimension=project')
    expect(calls.some((u) => u.includes('/api/operatingOverview'))).toBe(true)
    expect(calls.some((u) => u.includes('/api/operatingSummary'))).toBe(true)
    expect(calls.some((u) => u.includes('/api/operatingAnalysis') && u.includes('view=trend'))).toBe(true)

    calls.length = 0
    scopeBtn('客户贡献').click()
    await flushPromises()
    await flushPromises()
    expect(calls.some((u) => u.includes('/api/operatingAnalysis')
      && u.includes('view=customerContribution') && u.includes('dimension=customer'))).toBe(true)
    app.unmount()
  })
})

describe('operating 下钻筛选透传', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    vi.unstubAllEnvs()
    vi.resetModules()
    document.body.innerHTML = ''
  })

  it('loadReconcile 透传供应商与核算状态, 费用/报销/应付按命中项目过滤', async () => {
    vi.resetModules()
    vi.stubEnv('VITE_API_DOMAINS', 'reconcileLedger')
    const calls: string[] = []
    const rowWire = {
      month: '2026-11', proj: 'PRJ-A', projectName: '项目甲', customer: 'C1',
      customerShort: '客户一', industry: '数据标注', owner: '商务甲', owners: ['商务甲'],
      tags: [], metadataSource: 'SNAPSHOT', needsVerify: false, pendingVerify: [],
      customerSettled: true, customerSettlementState: '已结算', projectReceivable: '1000.00',
      ourInvoiced: '0.00', customerReceived: '0.00', supplierPayable: '400.00',
      pendingTotal: '0.00', supplierPaid: '0.00', customerSettleMinusPaid: '1000.00',
      receivedMinusPaid: '0.00', dualDiff: '600.00', otherPayable: '0.00',
      projectPayable: '400.00', projectBalance: '600.00', projectUnsettled: '400.00',
    }
    vi.stubGlobal('fetch', vi.fn(async (input: unknown) => {
      const url = String(input)
      calls.push(url)
      if (url.includes('/reconcileLedger')) {
        return envelope({ rows: [rowWire], hiddenColumns: { reconcileLedger: [] } })
      }
      return envelope({ rows: [] })
    }))

    const reconcile = await import('@/data/reconcile')
    const expenses = await import('@/data/expenses')
    const reims = await import('@/data/reimbursements')
    const operating = await import('@/data/operating')
    reconcile.RECONCILE_ROWS.splice(0, reconcile.RECONCILE_ROWS.length)
    expenses.EXPENSES.splice(0, expenses.EXPENSES.length,
      { id: 'E-A', kind: 'project', kindCode: 'project', project: 'PRJ-A', projName: '项目甲',
        attributionMonth: '2026-11', occurredOn: '2026-11-02', amount: '111.00', category: '',
        payee: '', remark: '费用甲', paidOn: '', paidAmount: '', version: 1, vouchers: [], logs: [] },
      { id: 'E-B', kind: 'project', kindCode: 'project', project: 'PRJ-B', projName: '项目乙',
        attributionMonth: '2026-11', occurredOn: '2026-11-02', amount: '222.00', category: '',
        payee: '', remark: '费用乙', paidOn: '', paidAmount: '', version: 1, vouchers: [], logs: [] })
    reims.REIMBURSEMENTS.splice(0, reims.REIMBURSEMENTS.length,
      { id: 'RY-A', ver: 1, person: '甲', account: '', dept: '', proj: 'PRJ-A', projName: '项目甲',
        feeType: '', amount: 10, state: '已付款', reason: '', month: '2026-11',
        occurredOn: '2026-11-02', attributionMonth: '2026-11', payNote: '', payAt: '', node: '',
        rdCat: '', rdProj: '', logs: [], invFiles: [] },
      { id: 'RY-B', ver: 1, person: '乙', account: '', dept: '', proj: 'PRJ-B', projName: '项目乙',
        feeType: '', amount: 20, state: '已付款', reason: '', month: '2026-11',
        occurredOn: '2026-11-02', attributionMonth: '2026-11', payNote: '', payAt: '', node: '',
        rdCat: '', rdProj: '', logs: [], invFiles: [] })
    operating.OPERATING_PAYABLE_ROWS.splice(0, operating.OPERATING_PAYABLE_ROWS.length,
      { month: '2026-11', proj: 'PRJ-A', projectName: '项目甲', sup: 'S-9101',
        supplierName: '供应商甲', settledPayable: '400.00', pendingTotal: '0.00',
        supplierPaid: '0.00', projectUnsettled: '400.00' },
      { month: '2026-11', proj: 'PRJ-B', projectName: '项目乙', sup: 'S-9102',
        supplierName: '供应商乙', settledPayable: '500.00', pendingTotal: '0.00',
        supplierPaid: '0.00', projectUnsettled: '500.00' })

    const { createApp, h } = await import('vue')
    const { createMemoryHistory, createRouter } = await import('vue-router')
    const DrillDrawer = (await import('@/views/operating/DrillDrawer.vue')).default
    const router = createRouter({
      history: createMemoryHistory(),
      routes: [{ path: '/:pathMatch(.*)*', component: { render: () => null } }],
    })
    const el = document.createElement('div')
    document.body.appendChild(el)
    const app = createApp({
      render: () => h(DrillDrawer, {
        open: true,
        filters: {
          ...operating.EMPTY_OPERATING_FILTERS, periodType: 'month', month: '2026-11',
          customer: 'C1', supplier: 'S-9101', accountingState: 'running',
        },
        period: { from: '2026-11', to: '2026-11' },
        metric: 'projectBalance',
        metricTitle: '项目结余',
        context: {},
      }),
    })
    app.use(router)
    app.mount(el)
    await flushPromises()
    await flushPromises()
    const ledgerCall = calls.find((u) => u.includes('/reconcileLedger'))
    expect(ledgerCall).toContain('supplier=S-9101')
    expect(ledgerCall).toContain('accountingState=running')
    expect(ledgerCall).toContain('customer=C1')
    const html = el.innerHTML
    expect(html).toContain('费用甲')
    expect(html).toContain('RY-A')
    expect(html).toContain('400.00')
    expect(html).not.toContain('费用乙')
    expect(html).not.toContain('RY-B')
    expect(html).not.toContain('500.00')
    expect(html).toContain('供应商 S-9101')
    expect(html).toContain('核算状态 执行中')
    app.unmount()
  })
})
