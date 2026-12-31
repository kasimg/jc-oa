// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createApp, defineComponent, h, nextTick, reactive, type App } from 'vue'
import { createPinia, setActivePinia } from 'pinia'
import { createMemoryHistory, createRouter } from 'vue-router'
import { provideFilterRail, type FilterRailContext } from '@/components/filterRailBridge'
import { provideSubTabs, type SubTabsContext } from '@/components/subTabsBridge'
import { provideTopbarActions, type TopbarActionsContext } from '@/components/topbarActionsBridge'
import { useAuthStore } from '@/stores/auth'
import ApprovalTemplateList from '@/components/ApprovalTemplateList.vue'
import FlowRecPanel from '@/components/FlowRecPanel.vue'
import ApprovalView from '@/views/approval/index.vue'
import PayrollView from '@/views/payroll/index.vue'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

const mockDownloadCsv = vi.hoisted(() => vi.fn())
vi.mock('@/utils/csv', async (importOriginal) => {
  const actual = await importOriginal<typeof import('@/utils/csv')>()
  return {
    ...actual,
    downloadCsv: (...args: unknown[]) => mockDownloadCsv(...args),
  }
})

vi.mock('@/utils/format', async (importOriginal) => {
  const actual = await importOriginal<typeof import('@/utils/format')>()
  return {
    ...actual,
    sessionName: () => '张三',
  }
})

const mockTemplates = vi.hoisted(() => [
  {
    id: 't1',
    formType: 2001,
    name: '启用模板A',
    remark: '用于测试启用',
    enabled: true,
    controls: [],
    meta: {},
    component: null,
    preset: false,
    fields: [],
    controlsFirst: false,
    launchable: true,
    retired: false,
    endRequired: false,
    sort: 1,
  },
  {
    id: 't2',
    formType: 2002,
    name: '停用模板B',
    remark: '用于测试停用',
    enabled: false,
    controls: [],
    meta: {},
    component: null,
    preset: false,
    fields: [],
    controlsFirst: false,
    launchable: true,
    retired: false,
    endRequired: false,
    sort: 2,
  },
])

vi.mock('@/data/approvalCustom', async (importOriginal) => {
  const actual = await importOriginal<typeof import('@/data/approvalCustom')>()
  return {
    ...actual,
    designableTemplates: () => mockTemplates,
  }
})

vi.mock('@/data/approval', async (importOriginal) => {
  const actual = await importOriginal<typeof import('@/data/approval')>()
  return {
    ...actual,
    APPROVAL_TEMPLATES: reactive({
      '2001': mockTemplates[0],
      '2002': mockTemplates[1],
    }),
    APPROVAL_FLOW_DEFS: reactive({ '2001': { formType: 2001, steps: [] } }),
    APPROVAL_TODO: reactive({ rows: [], total: 0, hiddenColumns: [] }),
    APPROVAL_MINE: reactive({ rows: [], total: 0, hiddenColumns: [] }),
    APPROVAL_HANDLED: reactive({ rows: [], total: 0, hiddenColumns: [] }),
    ensureApprovalBoot: vi.fn(() => Promise.resolve()),
    loadApprovalFlowDefs: vi.fn(() => Promise.resolve()),
    loadCustomTypes: vi.fn(() => Promise.resolve()),
    loadTodoPage: vi.fn(() => Promise.resolve()),
    loadMinePage: vi.fn(() => Promise.resolve()),
    loadHandledPage: vi.fn(() => Promise.resolve()),
    queryApprovalTodoFacets: vi.fn(() => Promise.resolve({ items: [], totalDistinct: 0, truncated: false })),
    queryApprovalMineFacets: vi.fn(() => Promise.resolve({ items: [], totalDistinct: 0, truncated: false })),
    queryApprovalHandledFacets: vi.fn(() => Promise.resolve({ items: [], totalDistinct: 0, truncated: false })),
  }
})

vi.mock('@/data/system', async (importOriginal) => {
  const actual = await importOriginal<typeof import('@/data/system')>()
  return {
    ...actual,
    SYS_FLOWS: [{ name: '请假' }],
    FLOW_LOGS: {
      请假: [
        { at: '2026-12-30 10:00', doc: 'QJ-001', node: '直属主管', act: '通过', by: '张三', note: '同意' },
        { at: '2026-12-29 09:00', doc: 'QJ-002', node: '人事审批', act: '驳回', by: '李四', note: '附件不全' },
      ],
    },
  }
})

vi.mock('@/data/flows', async (importOriginal) => {
  const actual = await importOriginal<typeof import('@/data/flows')>()
  return {
    ...actual,
    FLOW_INSTS: reactive([]),
    ensureFlowBoot: vi.fn(() => Promise.resolve()),
    instLogs: () => [],
  }
})

vi.mock('@/data/payroll', async (importOriginal) => {
  const actual = await importOriginal<typeof import('@/data/payroll')>()
  return {
    ...actual,
    PAYROLL_API_ON: true,
    SAL_ITEMS: reactive([]),
    SAL_TEMPLATES: reactive({ rows: [], total: 0 }),
    SAL_GROUP_OPTIONS: reactive([{ id: 'g1', name: '总部组', enabled: true }]),
    SAL_EMPLOYEES: reactive([]),
    ensurePayrollBoot: vi.fn(() => Promise.resolve()),
    preparePayrollZone: vi.fn(),
    loadPayrollItems: vi.fn(() => Promise.resolve()),
    loadPayrollTemplates: vi.fn(() => Promise.resolve()),
    queryPayrollTemplatesFacets: vi.fn(() => Promise.resolve({ items: [], totalDistinct: 0, truncated: false })),
    itemAttrsText: () => '—',
    itemCategoryBadge: () => 'info',
    itemNameById: () => '',
  }
})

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
    withSubTabs?: boolean
    exposeRef?: (r: unknown) => void
  } = {},
) {
  let filterCtx!: FilterRailContext
  let subCtx: SubTabsContext | null = null
  let topbarCtx!: TopbarActionsContext

  const Host = defineComponent({
    setup() {
      filterCtx = provideFilterRail()
      topbarCtx = provideTopbarActions()
      if (opts.withSubTabs !== false) {
        subCtx = provideSubTabs()
      }
      return () => h(comp as never, {
        ...(opts.props ?? {}),
        ref: (inst: unknown) => opts.exposeRef?.(inst),
      })
    },
  })

  const pinia = createPinia()
  setActivePinia(pinia)
  const auth = useAuthStore()
  auth.$patch({
    account: {
      id: 'u1',
      username: 'tester',
      name: '张三',
      role: 'admin',
      menus: ['*'],
      can: opts.points ?? ['*'],
    } as never,
  })

  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/approval', name: 'approval', component: { render: () => h('div') } },
      { path: '/payroll', name: 'payroll', component: { render: () => h('div') } },
      { path: '/payroll-confidential', name: 'payroll-confidential', component: { render: () => h('div') } },
      { path: '/mine', name: 'mine', component: { render: () => h('div') } },
    ],
  })
  await router.push(opts.route ?? '/approval')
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
    filterCtx: () => filterCtx,
    subCtx: () => subCtx,
    topbarCtx: () => topbarCtx,
  }
}

describe('工单 08 · 审批流程设计与审批记录 FilterRail 数据视角', () => {
  it('ApprovalTemplateList 接入 FilterRail 数据视角，切换启用/停用真实过滤且隐藏 ListPane 重复顶栏', async () => {
    const ctx = await mountInShell(ApprovalTemplateList)
    const cfg = ctx.filterCtx().config.value
    expect(cfg).not.toBeNull()
    expect(cfg?.scopes?.map((s) => s.key)).toEqual(['all', 'enabled', 'disabled'])
    expect(cfg?.activeScope).toBe('all')
    expect(ctx.el.querySelectorAll('tbody tr')).toHaveLength(2)
    expect(ctx.el.querySelector('input[type="search"]')).toBeNull()

    ctx.filterCtx().config.value?.onSelectScope?.('enabled')
    await flush()
    expect(ctx.filterCtx().config.value?.activeScope).toBe('enabled')
    const enabledRows = Array.from(ctx.el.querySelectorAll('tbody tr')).map((tr) => tr.textContent ?? '')
    expect(enabledRows).toHaveLength(1)
    expect(enabledRows[0]).toContain('启用模板A')

    ctx.filterCtx().config.value?.onSelectScope?.('disabled')
    await flush()
    const disabledRows = Array.from(ctx.el.querySelectorAll('tbody tr')).map((tr) => tr.textContent ?? '')
    expect(disabledRows).toHaveLength(1)
    expect(disabledRows[0]).toContain('停用模板B')

    ctx.filterCtx().config.value?.onClearAll?.()
    await flush()
    expect(ctx.filterCtx().config.value?.activeScope).toBe('all')
    expect(ctx.el.querySelectorAll('tbody tr')).toHaveLength(2)
  })

  it('FlowRecPanel 接入 FilterRail 数据视角，切换「只看我经手的」同步过滤列表与 CSV 导出且移除内容区重复控件', async () => {
    const handleBox: { current: { exportRecs: () => void } | null } = { current: null }
    const ctx = await mountInShell(FlowRecPanel, {
      exposeRef: (inst) => { handleBox.current = inst as { exportRecs: () => void } | null },
    })

    const cfg = ctx.filterCtx().config.value
    expect(cfg).not.toBeNull()
    expect(cfg?.scopes?.map((s) => s.key)).toEqual(['all', 'mine'])
    expect(cfg?.activeScope).toBe('all')
    expect(cfg?.searchEnabled).toBe(true)
    expect(ctx.el.querySelectorAll('tbody tr')).toHaveLength(2)
    // 内容区不再残留重复搜索框和独立「只看我经手的」按钮
    expect(ctx.el.querySelector('input[type="search"]')).toBeNull()
    const buttons = Array.from(ctx.el.querySelectorAll('button')).map((b) => b.textContent?.trim() ?? '')
    expect(buttons).not.toContain('只看我经手的')

    ctx.filterCtx().config.value?.onSelectScope?.('mine')
    await flush()
    expect(ctx.filterCtx().config.value?.activeScope).toBe('mine')
    const mineRows = Array.from(ctx.el.querySelectorAll('tbody tr')).map((tr) => tr.textContent ?? '')
    expect(mineRows).toHaveLength(1)
    expect(mineRows[0]).toContain('QJ-001')
    expect(mineRows[0]).not.toContain('QJ-002')

    handleBox.current?.exportRecs()
    expect(mockDownloadCsv).toHaveBeenCalledTimes(1)
    const [filename, csvText] = mockDownloadCsv.mock.calls[0] as [string, string]
    expect(filename).toBe('审批记录.csv')
    expect(csvText).toContain('QJ-001')
    expect(csvText).not.toContain('QJ-002')
  })

  it('审批主页面切至「流程设计」与「审批记录」后 FilterRail 保持有效注册（不再置空）', async () => {
    const ctx = await mountInShell(ApprovalView, { route: '/approval' })
    const subItems = ctx.subCtx()!.items.value

    subItems.find((i) => i.name === 'approval:design')?.onSelect?.()
    await flush()
    expect(ctx.filterCtx().config.value).not.toBeNull()
    expect(ctx.filterCtx().config.value?.scopes?.map((s) => s.key)).toEqual(['all', 'enabled', 'disabled'])

    subItems.find((i) => i.name === 'approval:flowrec')?.onSelect?.()
    await flush()
    expect(ctx.filterCtx().config.value).not.toBeNull()
    expect(ctx.filterCtx().config.value?.scopes?.map((s) => s.key)).toEqual(['all', 'mine'])
  })
})

describe('工单 08 · 保密区薪酬管理与普通薪酬及主站列表外壳对齐', () => {
  it('subTabsInRail 态下保密区与普通区外层容器完全一致，无多余空 PageHeader 动作壳且 PayrollConfigPanel 带 flex-1', async () => {
    const normal = await mountInShell(PayrollView, {
      props: { zone: 'normal' },
      route: '/payroll?tab=config&sub=items',
    })
    const conf = await mountInShell(PayrollView, {
      props: { zone: 'confidential' },
      route: '/payroll-confidential?tab=config&sub=items',
    })

    for (const ctx of [normal, conf]) {
      const root = ctx.el.firstElementChild as HTMLElement
      expect(root.classList.contains('page-bounded')).toBe(true)
      // 不应残留空的 .ph-acts 占 flex gap
      expect(root.querySelector('.ph-acts')).toBeNull()
      // PayrollConfigPanel 根容器及 OptionalPageTabs 包装类带 flex-1，与其他列表页一致
      const cfgPane = root.querySelector('[data-test="list-pane"]')?.parentElement?.parentElement as HTMLElement | null
      expect(cfgPane?.classList.contains('flex-1')).toBe(true)
    }
    expect(conf.el.innerHTML).not.toContain('薪酬配置')
  })
})
