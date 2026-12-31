// @vitest-environment jsdom
// 工单 05：左侧 182px 通用筛选栏、三态收展、表头漏斗与项目列表完整迁移行为测试
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/api/http', () => ({
  get: vi.fn().mockResolvedValue({ code: 'OK', message: 'ok', data: { rows: [] } }),
  post: vi.fn(),
}))

import { createPinia } from 'pinia'
import { createApp, h, nextTick, ref, type App as VueApp } from 'vue'
import { createMemoryHistory, createRouter, type Router } from 'vue-router'
import MainLayout from '@/layouts/MainLayout.vue'
import OaHeaderFilterTrigger from '@/components/OaHeaderFilterTrigger.vue'
import FilterRail from '@/components/FilterRail.vue'
import ProjectsPage from '@/views/projects/index.vue'
import { get } from '@/api/http'
import {
  FILTER_RAIL_COLLAPSED_KEY,
  PORTAL_RAIL_COLLAPSED_KEY,
  RAIL_COLLAPSED_KEY,
  readFilterRailCollapsed,
  readRailCollapsed,
  writeFilterRailCollapsed,
  writeRailCollapsed,
} from '@/layouts/railCollapse'
import { PROJ_TABS, PROJ_TAB_HIDDEN, PROJ_TAB_ROWS } from '@/data/projectTabs'
import { BOOT_ERRORS } from '@/data/helpers'
import { useAuthStore } from '@/stores/auth'
import { clearToasts } from '@/stores/toast'
import { vOaTip } from '@/components/oaTip'
import { flushPromises } from './helpers/flushPromises'

const getMock = vi.mocked(get)
const SESSION_KEY = 'oa-copy.session'

function projRow(id: string, name: string, extra: Record<string, unknown> = {}): Record<string, unknown> {
  return {
    id,
    name,
    pm: '沈枭雄',
    pms: ['沈枭雄'],
    biz: '林商务',
    bizOwners: ['林商务'],
    createdBy: '沈枭雄',
    state: '执行中',
    customer: 'C101',
    customerShort: '甲客户',
    started: '2026-01-10',
    deadline: '2026-06-30',
    accuracy: '',
    insiders: 0,
    createdAt: '2026-01-10',
    parties: [],
    pricing: [],
    stages: [],
    tags: [],
    logs: [],
    ...extra,
  }
}

async function tick(): Promise<void> {
  await flushPromises()
  await nextTick()
}

const mountedList: Array<{ app: VueApp; host: HTMLElement }> = []

async function mountApp(initial = '/projects', can: string[] = ['project.tab.pm', 'project.tab.biz', 'project.create']): Promise<{
  host: HTMLElement
  router: Router
}> {
  localStorage.setItem(SESSION_KEY, JSON.stringify({
    user: 'tester',
    name: '测试员',
    role: '项目经理',
    menus: ['projects'],
    can,
  }))

  const stubBoard = { template: '<div data-test="board-stub">进度看板</div>' }
  const stubBoardFin = { template: '<div data-test="boardfin-stub">收支看板</div>' }
  const stubLab = { template: '<div data-test="lab-stub">组件工作台</div>' }
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/projects', name: 'projects', component: ProjectsPage, meta: { group: '主业务', title: '项目管理', menu: 'projects' } },
      { path: '/projects/progress', name: 'board', component: stubBoard, meta: { group: '主业务', crumb: '项目管理', crumbTo: '/projects', title: '项目进度看板', menu: 'projects' } },
      { path: '/projects/finance', name: 'boardfin', component: stubBoardFin, meta: { group: '主业务', crumb: '项目管理', crumbTo: '/projects', title: '项目收支看板', menu: 'projects' } },
      { path: '/lab', name: 'lab', component: stubLab, meta: { title: '组件工作台' } },
      { path: '/messages', name: 'messages', component: stubLab, meta: { group: '个人中心', title: '消息中心', menu: 'messages' } },
      { path: '/login', name: 'login', component: stubLab },
    ],
  })
  await router.push(initial)
  await router.isReady()

  const pinia = createPinia()
  const host = document.createElement('div')
  document.body.appendChild(host)
  const app = createApp(MainLayout)
  app.use(pinia)
  app.use(router)
  app.directive('oa-tip', vOaTip)
  app.mount(host)

  const auth = useAuthStore()
  auth.account = {
    user: 'tester',
    name: '测试员',
    role: '项目经理',
    menus: ['projects'],
    can,
  }

  mountedList.push({ app, host })
  await tick()
  return { host, router }
}

beforeEach(() => {
  localStorage.clear()
  getMock.mockReset()
  getMock.mockImplementation(async (url: unknown) => {
    const u = String(url)
    if (u === '/projectTabs?tab=pm') {
      return {
        code: 'OK',
        message: 'ok',
        data: {
          rows: [
            projRow('P1', 'Alpha标注', { customerShort: '甲客户', state: '执行中', createdAt: '2026-03-01' }),
            projRow('P2', 'Beta审核', { customerShort: '甲客户', state: '已验收', createdAt: '2026-02-01' }),
            projRow('P3', 'Gamma清洗', { customerShort: '乙客户', state: '执行中', createdAt: '2026-01-01' }),
          ],
          hiddenColumns: { projects: [] },
        },
      } as never
    }
    if (u === '/projectTabs?tab=biz') {
      return {
        code: 'OK',
        message: 'ok',
        data: {
          rows: [
            projRow('P10', 'Biz项目甲', { customerShort: '甲客户', state: '执行中', createdAt: '2026-03-05' }),
            projRow('P11', 'Biz项目乙', { customerShort: '丙客户', state: '试标中', createdAt: '2026-02-05' }),
          ],
          hiddenColumns: { projects: ['customer', 'customerShort'] },
        },
      } as never
    }
    return { code: 'OK', message: 'ok', data: { rows: [] } } as never
  })
  for (const t of PROJ_TABS) {
    PROJ_TAB_ROWS[t.key].splice(0)
    PROJ_TAB_HIDDEN[t.key] = []
    delete BOOT_ERRORS[`projects:${t.key}`]
  }
  clearToasts()
})

afterEach(() => {
  for (const m of mountedList.splice(0)) {
    m.app.unmount()
    m.host.remove()
  }
  document.body.innerHTML = ''
  localStorage.clear()
  clearToasts()
})

describe('railCollapse 主侧栏与筛选栏独立持久化', () => {
  it('默认均展开，三个持久化键互相独立且不覆盖彼此', () => {
    expect(readRailCollapsed()).toBe(false)
    expect(readFilterRailCollapsed()).toBe(false)
    expect(readRailCollapsed(PORTAL_RAIL_COLLAPSED_KEY)).toBe(false)

    writeFilterRailCollapsed(true)
    expect(localStorage.getItem(FILTER_RAIL_COLLAPSED_KEY)).toBe('1')
    expect(readFilterRailCollapsed()).toBe(true)
    expect(readRailCollapsed()).toBe(false)
    expect(readRailCollapsed(PORTAL_RAIL_COLLAPSED_KEY)).toBe(false)

    writeRailCollapsed(true)
    expect(localStorage.getItem(RAIL_COLLAPSED_KEY)).toBe('1')
    expect(readRailCollapsed()).toBe(true)
    expect(readFilterRailCollapsed()).toBe(true)
    expect(readRailCollapsed(PORTAL_RAIL_COLLAPSED_KEY)).toBe(false)

    writeRailCollapsed(true, PORTAL_RAIL_COLLAPSED_KEY)
    writeFilterRailCollapsed(false)
    expect(readFilterRailCollapsed()).toBe(false)
    expect(readRailCollapsed()).toBe(true)
    expect(readRailCollapsed(PORTAL_RAIL_COLLAPSED_KEY)).toBe(true)
  })
})

describe('OaHeaderFilterTrigger 漏斗视觉态', () => {
  it('可筛选列常驻线性漏斗；筛选生效后显示实心漏斗、蓝字、浅底与底线；仅排序仍保留线性漏斗', async () => {
    const host = document.createElement('div')
    document.body.appendChild(host)
    const filtered = ref(false)
    const sortDir = ref<'asc' | 'desc' | ''>('')
    const conflict = ref(false)
    const app = createApp({
      render: () => h(OaHeaderFilterTrigger, {
        colKey: 'customer',
        label: '客户',
        filtered: filtered.value,
        sortDir: sortDir.value,
        conflict: conflict.value,
      }),
    })
    app.mount(host)
    await nextTick()

    const btn = host.querySelector('button[data-col-key="customer"]') as HTMLButtonElement
    const funnel = () => btn.querySelector('[data-test="header-funnel-icon"]') as SVGElement | null
    expect(funnel()).not.toBeNull()
    expect(funnel()?.getAttribute('data-funnel-state')).toBe('idle')
    expect(btn.className).not.toContain('bg-accent-soft')

    sortDir.value = 'asc'
    await nextTick()
    expect(funnel()).not.toBeNull()
    expect(funnel()?.getAttribute('data-funnel-state')).toBe('idle')

    filtered.value = true
    await nextTick()
    expect(funnel()?.getAttribute('data-funnel-state')).toBe('active')
    expect(btn.className).toContain('text-accent')
    expect(btn.className).toContain('bg-accent-soft')
    expect(btn.className).toContain('border-b-2')

    conflict.value = true
    await nextTick()
    expect(btn.className).toContain('text-warn')

    app.unmount()
    host.remove()
  })
})

describe('项目列表迁移至 200px 左侧筛选栏与原位窄展开把手', () => {
  it('完整展开时宽 200px、字号提升至 12–13px 且无原生 title，移除正文旧筛选条与内层 PageTabs', async () => {
    const { host } = await mountApp('/projects')
    expect(host.querySelector('[data-test="primary-rail"]')).not.toBeNull()
    expect(host.querySelector('[data-test="secondary-rail"]')).toBeNull()
    expect(host.querySelector('[data-test="menu-subtabs"][data-menu-key="projects"]')).not.toBeNull()
    const rail = host.querySelector('[data-test="filter-rail"]') as HTMLElement | null
    expect(rail).not.toBeNull()
    expect(rail?.className).toMatch(/w-\[(19[6-9]|200)px\]/)
    expect(rail?.querySelectorAll('[title]').length).toBe(0)

    // 上半区只列出授权视角
    const scopes = [...host.querySelectorAll<HTMLButtonElement>('[data-test="filter-rail-scope"]')]
    expect(scopes.map((b) => b.dataset.scopeKey)).toEqual(['pm', 'biz'])
    expect(scopes[0]?.getAttribute('aria-pressed')).toBe('true')

    // 正文不渲染内层 PageTabs 或顶部旧搜索框
    const main = host.querySelector('main') as HTMLElement
    expect(main.querySelector('.inline-flex.bg-panel-2')).toBeNull()
    expect(main.querySelector('input[placeholder*="搜索项目名称"]')).toBeNull()

    // 表格显示默认视角数据
    expect(main.textContent).toContain('Alpha标注')
    expect(main.textContent).toContain('Beta审核')
    expect(main.textContent).toContain('Gamma清洗')
  })

  it('原位窄把手：收起后显示 28–32px 竖向把手（含展开图标、竖排筛选、条件数徽标且 0 不显），顶栏无漏斗按钮', async () => {
    const { host, router } = await mountApp('/projects')
    const collapseFilterBtn = host.querySelector('[data-test="filter-rail-collapse-btn"]') as HTMLButtonElement
    expect(collapseFilterBtn).not.toBeNull()
    expect(host.querySelector('[data-test="topbar-filter-toggle"]')).toBeNull()

    // 0 个生效条件时收起：不显零值徽标
    collapseFilterBtn.click()
    await tick()
    expect(host.querySelector('[data-test="filter-rail"]')).toBeNull()
    expect(host.querySelector('[data-test="topbar-filter-toggle"]')).toBeNull()
    const handleEmpty = host.querySelector('[data-test="filter-rail-handle"]') as HTMLButtonElement | null
    expect(handleEmpty).not.toBeNull()
    expect(handleEmpty?.className).toMatch(/w-\[(2[89]|3[0-2])px\]/)
    expect(handleEmpty?.querySelector('svg')).not.toBeNull()
    expect(handleEmpty?.textContent).toContain('筛选')
    expect(handleEmpty?.querySelector('[data-test="filter-rail-handle-badge"]')).toBeNull()
    expect(localStorage.getItem(FILTER_RAIL_COLLAPSED_KEY)).toBe('1')

    // 点击把手恢复展开
    handleEmpty!.click()
    await tick()
    expect(host.querySelector('[data-test="filter-rail"]')).not.toBeNull()
    expect(host.querySelector('[data-test="filter-rail-handle"]')).toBeNull()
    expect(localStorage.getItem(FILTER_RAIL_COLLAPSED_KEY)).toBe('0')

    // 输入关键词让生效条件数为 1（OaSearch 防抖 300ms，回车立即落值）
    const searchInput = host.querySelector('[data-test="filter-rail-search"] input') as HTMLInputElement
    searchInput.value = 'Alpha'
    searchInput.dispatchEvent(new Event('input'))
    searchInput.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter' }))
    await tick()

    ;(host.querySelector('[data-test="filter-rail-collapse-btn"]') as HTMLButtonElement).click()
    await tick()

    // 原位把手显示生效条件数 1 且结果未变
    const handleWithBadge = host.querySelector('[data-test="filter-rail-handle"]') as HTMLButtonElement
    expect(handleWithBadge).not.toBeNull()
    expect(handleWithBadge.querySelector('[data-test="filter-rail-handle-badge"]')?.textContent?.trim()).toBe('1')
    expect(host.querySelector('main')?.textContent).toContain('Alpha标注')
    expect(host.querySelector('main')?.textContent).not.toContain('Beta审核')

    // 点击把手恢复展开
    handleWithBadge.click()
    await tick()
    expect(host.querySelector('[data-test="filter-rail"]')).not.toBeNull()
    expect(localStorage.getItem(FILTER_RAIL_COLLAPSED_KEY)).toBe('0')

    // 切到进度看板：无筛选内容时既不渲染筛选栏也不渲染原位把手
    await router.push('/projects/progress')
    await tick()
    expect(host.querySelector('[data-test="filter-rail"]')).toBeNull()
    expect(host.querySelector('[data-test="filter-rail-handle"]')).toBeNull()
    expect(host.querySelector('[data-test="topbar-filter-toggle"]')).toBeNull()

    // 切回项目列表：KeepAlive 保留关键词条件
    await router.push('/projects')
    await tick()
    expect(host.querySelector('[data-test="filter-rail"]')).not.toBeNull()
    expect(host.querySelector('main')?.textContent).toContain('Alpha标注')
    expect(host.querySelector('main')?.textContent).not.toContain('Beta审核')
  })

  it('主侧栏收折与筛选栏收起彻底解耦：四种组合态自由切换并在重挂载后记住', async () => {
    const first = await mountApp('/projects')
    const railToggle = () => first.host.querySelector('[data-test="rail-collapse-btn"]') as HTMLButtonElement
    const filterCollapse = () => first.host.querySelector('[data-test="filter-rail-collapse-btn"]') as HTMLButtonElement
    const filterHandle = () => first.host.querySelector('[data-test="filter-rail-handle"]') as HTMLButtonElement

    const primaryRail = (h: HTMLElement) => h.querySelector('[data-test="primary-rail"]') as HTMLElement

    // 1) 全展 (false, false)
    expect(first.host.querySelector('[data-test="filter-rail"]')).not.toBeNull()
    expect(primaryRail(first.host).className).toContain('w-[204px]')

    // 2) 展侧栏 + 收筛选 (false, true)
    filterCollapse().click()
    await tick()
    expect(first.host.querySelector('[data-test="filter-rail"]')).toBeNull()
    expect(filterHandle()).not.toBeNull()
    expect(primaryRail(first.host).className).toContain('w-[204px]')
    expect(localStorage.getItem(RAIL_COLLAPSED_KEY)).toBeNull()
    expect(readRailCollapsed()).toBe(false)
    expect(localStorage.getItem(FILTER_RAIL_COLLAPSED_KEY)).toBe('1')

    // 3) 全收 (true, true) —— 不会锁死筛选栏
    railToggle().click()
    await tick()
    expect(primaryRail(first.host).className).toContain('w-[56px]')
    expect(filterHandle()).not.toBeNull()
    expect(localStorage.getItem(RAIL_COLLAPSED_KEY)).toBe('1')
    expect(localStorage.getItem(FILTER_RAIL_COLLAPSED_KEY)).toBe('1')

    // 4) 收侧栏 + 展筛选 (true, false)
    filterHandle().click()
    await tick()
    expect(primaryRail(first.host).className).toContain('w-[56px]')
    expect(first.host.querySelector('[data-test="filter-rail"]')).not.toBeNull()
    expect(localStorage.getItem(RAIL_COLLAPSED_KEY)).toBe('1')
    expect(localStorage.getItem(FILTER_RAIL_COLLAPSED_KEY)).toBe('0')

    // 重挂载后记住 (true, false)
    const second = await mountApp('/projects')
    expect(primaryRail(second.host).className).toContain('w-[56px]')
    expect(second.host.querySelector('[data-test="filter-rail"]')).not.toBeNull()
  })

  it('侧栏与表头双向同步、清空常规条件保留视角、换视角清理失权列条件', async () => {
    const { host } = await mountApp('/projects')

    // 展开侧栏「客户」列并勾选「甲客户」
    const customerToggle = host.querySelector('[data-test="filter-rail-col"][data-col-key="customer"] button') as HTMLButtonElement
    customerToggle.click()
    await tick()

    const custLabel = [...host.querySelectorAll<HTMLLabelElement>('[data-test="filter-rail-option"]')]
      .find((el) => el.textContent?.includes('甲客户'))
    expect(custLabel).toBeDefined()
    const custCheckbox = custLabel!.querySelector('input[type="checkbox"]') as HTMLInputElement
    custCheckbox.click()
    await tick()

    // 表格与表头漏斗同步
    expect(host.querySelector('main')?.textContent).toContain('Alpha标注')
    expect(host.querySelector('main')?.textContent).toContain('Beta审核')
    expect(host.querySelector('main')?.textContent).not.toContain('Gamma清洗')
    const headerTrigger = host.querySelector('main [data-col-key="customer"]') as HTMLElement
    expect(headerTrigger.dataset.filterState).toBe('filter')

    // 切到商务负责人视角（customer 被 hiddenColumns 隐藏）→ 失权列条件被清理，不出错且正常显示 biz 数据
    const bizScope = host.querySelector('[data-test="filter-rail-scope"][data-scope-key="biz"]') as HTMLButtonElement
    bizScope.click()
    await tick()
    expect(host.querySelector('main')?.textContent).toContain('Biz项目甲')
    expect(host.querySelector('main')?.textContent).toContain('Biz项目乙')
    expect(host.querySelector('[data-test="filter-rail-col"][data-col-key="customer"]')).toBeNull()

    // 在 biz 视角输入关键词后点清空常规筛选 → 清空关键词但保留 biz 视角
    const searchInput = host.querySelector('[data-test="filter-rail-search"] input') as HTMLInputElement
    searchInput.value = '甲'
    searchInput.dispatchEvent(new Event('input'))
    searchInput.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter' }))
    await tick()
    expect(host.querySelector('main')?.textContent).not.toContain('Biz项目乙')

    const clearBtn = host.querySelector('[data-test="filter-rail-clear"]') as HTMLButtonElement
    clearBtn.click()
    await tick()
    expect(host.querySelector('main')?.textContent).toContain('Biz项目乙')
    expect(bizScope.getAttribute('aria-pressed')).toBe('true')
  })

  it('列表全局搜索置于筛选栏顶部（数据视角之上）；项目与客户字段统一显示候选项搜索且取消侧栏「包含…」输入，输入不筛表勾选才筛表', async () => {
    const { host } = await mountApp('/projects')
    const rail = host.querySelector('[data-test="filter-rail"]') as HTMLElement

    // 1) 列表全局搜索必须在数据视角之前
    const searchEl = rail.querySelector('[data-test="filter-rail-search"]') as HTMLElement
    const firstScopeEl = rail.querySelector('[data-test="filter-rail-scope"]') as HTMLElement
    expect(searchEl).not.toBeNull()
    expect(firstScopeEl).not.toBeNull()
    expect(searchEl.compareDocumentPosition(firstScopeEl) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy()

    // 2) 展开「项目」(text) 与「客户」(enum)：均无「包含…」输入，均常显「筛选项…」输入（即使候选项 ≤ 6）
    const nameToggle = rail.querySelector('[data-test="filter-rail-col"][data-col-key="name"] button') as HTMLButtonElement
    const custToggle = rail.querySelector('[data-test="filter-rail-col"][data-col-key="customer"] button') as HTMLButtonElement
    nameToggle.click()
    custToggle.click()
    await tick()

    const nameSection = rail.querySelector('[data-test="filter-rail-col"][data-col-key="name"]') as HTMLElement
    const custSection = rail.querySelector('[data-test="filter-rail-col"][data-col-key="customer"]') as HTMLElement
    expect(nameSection.querySelector('input[placeholder^="包含"]')).toBeNull()
    expect(custSection.querySelector('input[placeholder^="包含"]')).toBeNull()

    const nameOptSearch = nameSection.querySelector('[data-test="filter-rail-option-search"]') as HTMLInputElement
    const custOptSearch = custSection.querySelector('[data-test="filter-rail-option-search"]') as HTMLInputElement
    expect(nameOptSearch).not.toBeNull()
    expect(custOptSearch).not.toBeNull()

    // 3) 在「项目」候选项搜索框输入仅缩窄候选项，不改变表格行；即使缩窄到 0 项输入框仍可见可用
    nameOptSearch.value = 'Alpha'
    nameOptSearch.dispatchEvent(new Event('input'))
    await tick()
    const nameOpts = [...nameSection.querySelectorAll('[data-test="filter-rail-option"]')]
    expect(nameOpts.length).toBe(1)
    expect(nameOpts[0]?.textContent).toContain('Alpha标注')
    // 表格仍保留全部 3 行（未勾选不筛表）
    const main = host.querySelector('main') as HTMLElement
    expect(main.textContent).toContain('Alpha标注')
    expect(main.textContent).toContain('Beta审核')
    expect(main.textContent).toContain('Gamma清洗')

    // 缩窄到 0 项时输入框仍保留
    nameOptSearch.value = '不存在的词'
    nameOptSearch.dispatchEvent(new Event('input'))
    await tick()
    expect(nameSection.querySelector('[data-test="filter-rail-option-search"]')).not.toBeNull()
    expect(nameSection.textContent).toContain('无候选项')

    // 恢复搜索词并勾选候选项：同步筛选表格与列头漏斗
    nameOptSearch.value = 'Alpha'
    nameOptSearch.dispatchEvent(new Event('input'))
    await tick()
    const optCheck = nameSection.querySelector('[data-test="filter-rail-option"] input[type="checkbox"]') as HTMLInputElement
    optCheck.click()
    await tick()
    expect(main.textContent).toContain('Alpha标注')
    expect(main.textContent).not.toContain('Beta审核')
    const nameHeader = main.querySelector('[data-col-key="name"]') as HTMLElement
    expect(nameHeader.dataset.filterState).toBe('filter')

    // 4) 日期列改用自绘 OaRangeField 紧凑区间控件，金额列保留各自数值区间控件
    const dateToggle = rail.querySelector('[data-test="filter-rail-col"][data-col-key="started"] button') as HTMLButtonElement
    dateToggle.click()
    const numToggle = rail.querySelector('[data-test="filter-rail-col"][data-col-key="ar"] button') as HTMLButtonElement
    numToggle.click()
    await tick()
    const dateSection = rail.querySelector('[data-test="filter-rail-col"][data-col-key="started"]') as HTMLElement
    expect(dateSection.querySelectorAll('input[type="date"]').length).toBe(0)
    const rangeTrigger = dateSection.querySelector<HTMLElement>('[data-testid="oa-range-trigger"]')
    expect(rangeTrigger).not.toBeNull()
    expect(rangeTrigger?.getAttribute('role')).toBe('combobox')
    rangeTrigger!.click()
    await tick()
    const rangePop = document.body.querySelector<HTMLElement>('[data-testid="oa-range-popover"]')
    expect(rangePop).not.toBeNull()
    expect(rangePop?.dataset.mode).toBe('compact')
    rangeTrigger!.click()
    await tick()
    const numSection = rail.querySelector('[data-test="filter-rail-col"][data-col-key="ar"]') as HTMLElement
    expect(numSection.querySelectorAll('input[type="number"]').length).toBe(2)

    // 5) A 款单层表格：ListPane 不再叠套 p-[10px] + rounded-[9px] 内层表框
    expect(main.querySelector('.p-\\[10px\\]')).toBeNull()
    expect(main.querySelector('.rounded-\\[9px\\]')).toBeNull()
  })

  it('FilterRail 独立挂载支持空配置不报错且可渲染常用列优先顺序', async () => {
    const host = document.createElement('div')
    document.body.appendChild(host)
    const app = createApp({
      render: () => h(FilterRail, {
        config: {
          cols: [
            { key: 'a', title: '普通列A', filterType: 'enum' },
            { key: 'b', title: '常用列B', filterType: 'enum' },
            { key: 'ops', title: '操作', filterable: false },
          ],
          priorityCols: ['b'],
        },
      }),
    })
    app.mount(host)
    await nextTick()
    const colKeys = [...host.querySelectorAll<HTMLElement>('[data-test="filter-rail-col"]')].map((el) => el.dataset.colKey)
    expect(colKeys).toEqual(['b', 'a'])
    app.unmount()
    host.remove()
  })
})
