// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createApp, defineComponent, h, KeepAlive, nextTick, reactive, type App } from 'vue'
import { createPinia, setActivePinia } from 'pinia'
import { createMemoryHistory, createRouter } from 'vue-router'
import { provideSubTabs, type SubTabsContext } from '@/components/subTabsBridge'
import { provideTopbarActions, type TopbarActionsContext } from '@/components/topbarActionsBridge'
import { provideFilterRail, type FilterRailContext } from '@/components/filterRailBridge'
import FilterRail from '@/components/FilterRail.vue'
import { useAuthStore } from '@/stores/auth'
import { PT } from '@/permPoints'
import { resolvePayslipRedirect } from '@/data/payrollNav'
import PayrollView from '@/views/payroll/index.vue'
import PayrollArchivePanel from '@/components/PayrollArchivePanel.vue'
import PayrollMonthlyPanel from '@/components/PayrollMonthlyPanel.vue'
import PayrollOpLogPanel from '@/components/PayrollOpLogPanel.vue'
import PayrollPayPanel from '@/components/PayrollPayPanel.vue'
import PayrollSettlementPanel from '@/components/PayrollSettlementPanel.vue'
import PayrollSlipPanel from '@/components/PayrollSlipPanel.vue'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

const mockHttp = vi.hoisted(() => ({
  get: vi.fn(),
  post: vi.fn(),
}))

vi.mock('@/api/http', () => ({
  get: (...args: unknown[]) => mockHttp.get(...args),
  post: (...args: unknown[]) => mockHttp.post(...args),
}))

vi.mock('@/utils/csv', () => ({
  csvTable: () => '',
  downloadCsv: vi.fn(),
}))

vi.mock('@/data/org', () => ({
  deptParentOptions: () => [{ id: 'd1', label: '研发部' }],
}))

const mockGroupOptions = vi.hoisted(() => [{ id: 'g1', name: '总部组', enabled: true }])
const mockArchiveGrid = vi.hoisted(() => ({
  columns: [{ itemId: 'i1', itemName: '基本工资' }],
  rows: [
    {
      employeeId: 'e1',
      employeeName: '张三',
      cells: [{ itemId: 'i1', amount: 8000, unified: false }],
      loadedPeriod: { year: 2026, month: 11 },
    },
    {
      employeeId: 'e2',
      employeeName: '李四',
      cells: [{ itemId: 'i1', amount: 9000, unified: false }],
      loadedPeriod: { year: 2026, month: 11 },
    },
  ],
  total: 2,
  monthLocked: false,
}))

vi.mock('@/data/payroll', async (importOriginal) => {
  const actual = await importOriginal<typeof import('@/data/payroll')>()
  return {
    ...actual,
    PAYROLL_API_ON: true,
    SAL_ITEMS: reactive([]),
    SAL_TEMPLATES: reactive({ rows: [], total: 0 }),
    SAL_GROUP_OPTIONS: reactive(mockGroupOptions),
    SAL_EMPLOYEES: reactive([]),
    ensurePayrollBoot: vi.fn(() => Promise.resolve()),
    preparePayrollZone: vi.fn(),
    loadPayrollItems: vi.fn(() => Promise.resolve()),
    loadPayrollTemplates: vi.fn(() => Promise.resolve()),
    queryPayrollTemplatesFacets: vi.fn(() => Promise.resolve({ items: [], totalDistinct: 0, truncated: false })),
    loadPayrollGroupOptions: vi.fn(() => Promise.resolve()),
    loadPayrollEmployees: vi.fn(() => Promise.resolve()),
    deletePayrollItem: vi.fn(() => Promise.resolve()),
    deletePayrollTemplate: vi.fn(() => Promise.resolve()),
    togglePayrollItem: vi.fn(() => Promise.resolve({ enabled: true })),
    itemAttrsText: () => '—',
    itemCategoryBadge: () => 'info',
    itemNameById: () => '',
  }
})

vi.mock('@/data/payrollArchiveGrid', () => ({
  SAL_ARCHIVE_GRID: reactive(mockArchiveGrid),
  loadPayrollArchiveGrid: vi.fn(() => Promise.resolve()),
  queryPayrollArchiveGridFacets: vi.fn(() => Promise.resolve({ items: [], totalDistinct: 0, truncated: false })),
  exportPayrollArchiveGrid: vi.fn(),
  savePayrollArchiveCell: vi.fn(() => Promise.resolve()),
  syncPickedRows: (prev: Map<string, unknown>, selected: (string | number)[], rows: { employeeId: string }[], idOf: (r: { employeeId: string }) => string) => {
    const next = new Map(prev)
    for (const r of rows) {
      const id = idOf(r)
      if (selected.includes(id)) next.set(id, r)
    }
    for (const k of [...next.keys()]) {
      if (!selected.includes(k)) next.delete(k)
    }
    return next
  },
}))

vi.mock('@/data/payrollMonthly', () => ({
  SAL_MONTHLIES: reactive({ rows: [], total: 0, hiddenColumns: {} }),
  SAL_MONTHLY_PERIODS: reactive([]),
  SAL_MONTHLY_STATS: reactive({ row: null }),
  SAL_SETTLE_WARNS: reactive({ tasks: [], attWarns: [], settleWarn: '' }),
  MONTHLY_STATUS_OPTIONS: [{ code: 1, label: '待计算' }],
  cancelConfirmPayrollMonthlies: vi.fn(() => Promise.resolve()),
  confirmPayrollMonthlies: vi.fn(() => Promise.resolve()),
  calculatePayrollMonthlies: vi.fn(() => Promise.resolve({ warnings: [] })),
  exportPayrollMonthlies: vi.fn(() => Promise.resolve()),
  loadPayrollMonthlies: vi.fn(() => Promise.resolve()),
  loadPayrollMonthlyPeriods: vi.fn(() => Promise.resolve()),
  loadPayrollMonthlyStats: vi.fn(() => Promise.resolve()),
  loadPayrollSettleWarns: vi.fn(() => Promise.resolve()),
  monthlyStatusTone: () => 'info',
  periodMonthOptions: () => [],
  periodYearOptions: () => [],
  previousMonthOf: () => ({ year: 2026, month: 11 }),
  queryPayrollMonthliesFacets: vi.fn(() => Promise.resolve({ items: [], totalDistinct: 0, truncated: false })),
}))

vi.mock('@/data/payrollPay', () => ({
  PAY_BATCH_STATUSES: { pending: 1, rejected: 3 },
  PAY_BATCH_STATUS_OPTIONS: [{ code: 1, label: '待发放' }],
  SAL_PAY_BATCH: reactive({ row: null }),
  SAL_PAY_BATCHES: reactive({ rows: [], total: 0 }),
  createPayrollPayBatch: vi.fn(() => Promise.resolve()),
  deletePayrollPayBatch: vi.fn(() => Promise.resolve()),
  exportPayrollBankCsv: vi.fn(() => Promise.resolve(0)),
  fetchPayrollPayBatch: vi.fn(() => Promise.resolve()),
  loadPayrollPayBatches: vi.fn(() => Promise.resolve()),
  payBatchStatusTone: () => 'info',
  payPayrollBatch: vi.fn(() => Promise.resolve()),
  queryPayrollPayBatchesFacets: vi.fn(() => Promise.resolve({ items: [], totalDistinct: 0, truncated: false })),
  submitPayrollBatchApproval: vi.fn(() => Promise.resolve()),
}))

vi.mock('@/data/payrollArchive', () => ({
  ARCHIVE_SOURCES: { fix: 1, adjust: 2 },
  SAL_SETTLEMENTS: reactive({ rows: [], total: 0 }),
  deletePayrollArchiveVersion: vi.fn(() => Promise.resolve()),
  deletePayrollSettlement: vi.fn(() => Promise.resolve()),
  fetchPayrollArchiveDetail: vi.fn(() => Promise.resolve(null)),
  loadPayrollSettlements: vi.fn(() => Promise.resolve()),
  queryPayrollSettlementsFacets: vi.fn(() => Promise.resolve({ items: [], totalDistinct: 0, truncated: false })),
}))

vi.mock('@/data/payrollSlip', () => ({
  SLIP_BATCH_STATUSES: { draft: 0, sent: 1 },
  SLIP_BATCH_STATUS_OPTIONS: [{ code: 0, label: '未发送' }],
  SAL_SLIP_BATCHES: reactive({ rows: [], total: 0 }),
  SAL_SLIP_FEEDBACKS: reactive([]),
  SAL_SLIP_STATS: reactive([]),
  createPayrollSlipBatch: vi.fn(() => Promise.resolve()),
  deletePayrollSlipBatch: vi.fn(() => Promise.resolve()),
  fetchPayrollSlipBatch: vi.fn(() => Promise.resolve(null)),
  handlePayrollSlipFeedback: vi.fn(() => Promise.resolve()),
  loadPayrollSlipBatches: vi.fn(() => Promise.resolve()),
  loadPayrollSlipFeedbacks: vi.fn(() => Promise.resolve()),
  loadPayrollSlipStats: vi.fn(() => Promise.resolve()),
  queryPayrollSlipBatchesFacets: vi.fn(() => Promise.resolve({ items: [], totalDistinct: 0, truncated: false })),
  sendPayrollSlipBatch: vi.fn(() => Promise.resolve(0)),
}))

vi.mock('@/data/payrollOpLog', () => ({
  OP_MODULE_OPTIONS: [{ code: 1, label: '薪资项目' }],
  SAL_OP_LOGS: reactive({ rows: [], total: 0 }),
  loadPayrollOpLogs: vi.fn(() => Promise.resolve()),
  queryPayrollOpLogFacets: vi.fn(() => Promise.resolve({ items: [], totalDistinct: 0, truncated: false })),
}))

const flush = async (n = 4) => {
  for (let i = 0; i < n; i += 1) {
    await Promise.resolve()
    await nextTick()
  }
}

let mounted: { app: App; el: HTMLElement }[] = []

afterEach(() => {
  for (const m of mounted) {
    m.app.unmount()
    m.el.remove()
  }
  mounted = []
})

beforeEach(() => {
  vi.clearAllMocks()
})

async function mountInShell(
  comp: object,
  opts: {
    props?: Record<string, unknown>
    route?: string
    points?: string[]
    withFilterRailUi?: boolean
  } = {},
) {
  let subCtx!: SubTabsContext
  let topbarCtx!: TopbarActionsContext
  let filterCtx!: FilterRailContext

  const Host = defineComponent({
    setup() {
      subCtx = provideSubTabs()
      topbarCtx = provideTopbarActions()
      filterCtx = provideFilterRail()
      return () => h('div', [
        opts.withFilterRailUi && filterCtx.config.value
          ? h(FilterRail, { config: filterCtx.config.value })
          : null,
        h(KeepAlive, () => h(comp as never, opts.props ?? {})),
      ])
    },
  })

  const pinia = createPinia()
  setActivePinia(pinia)
  const auth = useAuthStore()
  auth.$patch({
    account: {
      id: 'u1',
      username: 'tester',
      name: '测试员',
      role: 'hr',
      menus: ['/payroll'],
      can: opts.points ?? [],
    } as never,
  })

  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/payroll', name: 'payroll', component: { render: () => h('div') } },
      { path: '/payroll-confidential', name: 'payroll-confidential', component: { render: () => h('div') } },
      { path: '/base-fill/:taskId', name: 'base-fill', component: { render: () => h('div') } },
    ],
  })
  await router.push(opts.route ?? '/payroll?tab=config&sub=items')
  await router.isReady()

  const el = document.createElement('div')
  document.body.appendChild(el)
  const app = createApp(Host)
  app.use(pinia)
  app.use(router)
  app.directive('oa-tip', () => {})
  app.mount(el)
  mounted.push({ app, el })
  await flush(6)

  return {
    el,
    subCtx: () => subCtx,
    topbarCtx: () => topbarCtx,
    filterCtx: () => filterCtx,
  }
}

describe('工单 17 薪酬管理与保密区双竖栏/筛选栏/顶栏动作迁移', () => {
  it('普通薪酬在主框架下将可见栏目注入第二竖栏，隐去重复横向页签，并随栏目更新顶栏动作', async () => {
    const pts = [
      'payroll.nav.config',
      'payroll.nav.config.items',
      'payroll.nav.config.archives',
      'payroll.nav.monthly',
      'payroll.nav.monthly.monthly',
      'payroll.nav.monthly.pay',
      'payroll.nav.monthly.settlements',
      'payroll.nav.slip',
      'payroll.nav.slip.batches',
      'payroll.nav.oplog',
    ]
    const ctx = await mountInShell(PayrollView, {
      props: { zone: 'normal' },
      route: '/payroll?tab=config&sub=items',
      points: pts,
    })

    const items = ctx.subCtx().items.value
    expect(items.length).toBeGreaterThanOrEqual(7)
    expect(items.some((i) => i.title === '薪资项目')).toBe(true)
    expect(items.some((i) => i.title === '薪资档案')).toBe(true)
    expect(items.some((i) => i.title === '月度计薪单')).toBe(true)
    expect(items.some((i) => i.title === '工资发放')).toBe(true)
    expect(items.some((i) => i.title === '离职结算')).toBe(true)
    expect(items.some((i) => i.title === '发放记录')).toBe(true)
    expect(items.some((i) => i.title === '操作记录')).toBe(true)
    expect(ctx.topbarCtx().actions.value.some((a) => a.label === '新建项目')).toBe(true)

    items.find((i) => i.title === '薪资档案')?.onSelect?.()
    await flush()
    expect(ctx.topbarCtx().actions.value.some((a) => a.label === '办理定薪')).toBe(true)

    items.find((i) => i.title === '离职结算')?.onSelect?.()
    await flush()
    expect(ctx.topbarCtx().actions.value.some((a) => a.label === '登记结算')).toBe(true)

    items.find((i) => i.title === '工资发放')?.onSelect?.()
    await flush()
    expect(ctx.topbarCtx().actions.value.some((a) => a.label === '创建发放批')).toBe(true)

    items.find((i) => i.title === '操作记录')?.onSelect?.()
    await flush()
    expect(ctx.topbarCtx().actions.value).toHaveLength(0)
  })

  it('保密区仅展示 payrollConf.nav.* 授权栏目，旧 /payslip 地址解析不变', async () => {
    expect(resolvePayslipRedirect({ tab: 'feedbacks' })).toBe('/payroll?tab=slip&sub=feedbacks')
    expect(resolvePayslipRedirect({ tab: 'unknown' })).toBe('/payroll?tab=slip&sub=batches')

    const ctx = await mountInShell(PayrollView, {
      props: { zone: 'confidential' },
      route: '/payroll-confidential?tab=monthly&sub=monthly',
      points: [
        'payrollConf.nav.monthly',
        'payrollConf.nav.monthly.monthly',
        'payrollConf.nav.config',
        'payrollConf.nav.config.archives',
      ],
    })

    const titles = ctx.subCtx().items.value.map((i) => i.title)
    expect(titles).toEqual(['薪资档案', '月度计薪单'])
  })

  it('个人定薪 PayrollArchivePanel 接入 FilterRail 并隐藏重复顶栏，保留编辑切换与勾选清选', async () => {
    const ctx = await mountInShell(PayrollArchivePanel, {
      props: { view: 'archives' },
      points: [PT['payroll.archive.edit']],
      withFilterRailUi: true,
    })

    expect(ctx.filterCtx().config.value).not.toBeNull()
    expect(ctx.filterCtx().config.value?.searchEnabled).toBe(true)

    const editBtn = Array.from(ctx.el.querySelectorAll<HTMLButtonElement>('button'))
      .find((b) => b.textContent?.trim() === '编辑')
    expect(editBtn).toBeDefined()
    editBtn!.click()
    await flush()

    const viewBtn = Array.from(ctx.el.querySelectorAll<HTMLButtonElement>('button'))
      .find((b) => b.textContent?.trim() === '查看')
    expect(viewBtn).toBeDefined()

    const check = ctx.el.querySelector<HTMLInputElement>('table tbody input[type="checkbox"]')
    expect(check).not.toBeNull()
    check!.checked = true
    check!.dispatchEvent(new Event('change', { bubbles: true }))
    await flush()
    expect(ctx.el.querySelector('[data-test="floating-batch-bar"]')).not.toBeNull()

    ctx.filterCtx().config.value?.onUpdateSearch?.('张')
    await flush()
    expect(ctx.el.querySelector('[data-test="floating-batch-bar"]')).toBeNull()
  })

  it('月度/发放/离职结算/工资条/操作记录面板均接入 FilterRail 且隐藏 ListPane 顶部搜索栏', async () => {
    for (const [Comp, props] of [
      [PayrollMonthlyPanel, {}],
      [PayrollPayPanel, {}],
      [PayrollSettlementPanel, {}],
      [PayrollSlipPanel, { active: 'batches' }],
      [PayrollOpLogPanel, {}],
    ] as const) {
      const ctx = await mountInShell(Comp, { props, withFilterRailUi: true })
      expect(ctx.filterCtx().config.value).not.toBeNull()
      expect(ctx.el.querySelector('.card > .border-b.border-line input[type="search"]')).toBeNull()
    }
  })
})
