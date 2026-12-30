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
  RAIL_COLLAPSED_KEY,
  RAIL_LAYOUT_MODE_KEY,
  readRailLayoutMode,
  writeRailLayoutMode,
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

describe('railCollapse 三态布局偏好持久化', () => {
  it('默认 expanded，支持 expanded / rails / minimal 读写并同步 RAIL_COLLAPSED_KEY', () => {
    expect(readRailLayoutMode()).toBe('expanded')
    writeRailLayoutMode('rails')
    expect(localStorage.getItem(RAIL_LAYOUT_MODE_KEY)).toBe('rails')
    expect(localStorage.getItem(RAIL_COLLAPSED_KEY)).toBe('0')
    expect(readRailLayoutMode()).toBe('rails')

    writeRailLayoutMode('minimal')
    expect(localStorage.getItem(RAIL_LAYOUT_MODE_KEY)).toBe('minimal')
    expect(localStorage.getItem(RAIL_COLLAPSED_KEY)).toBe('1')
    expect(readRailLayoutMode()).toBe('minimal')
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

describe('项目列表迁移至 182px 左侧筛选栏与三态收展', () => {
  it('完整展开时渲染 48+48+182=278px，移除正文旧筛选条与内层 PageTabs，保留授权视角', async () => {
    const { host } = await mountApp('/projects')
    expect(host.querySelector('[data-test="primary-rail"]')).not.toBeNull()
    expect(host.querySelector('[data-test="secondary-rail"]')).not.toBeNull()
    const rail = host.querySelector('[data-test="filter-rail"]') as HTMLElement | null
    expect(rail).not.toBeNull()
    expect(rail?.className).toContain('w-[182px]')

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

  it('三态收展：收起筛选栏→96px，顶栏显示范围与条件数；点击展开恢复；切看板不占空位', async () => {
    const { host, router } = await mountApp('/projects')
    const collapseFilterBtn = host.querySelector('[data-test="filter-rail-collapse-btn"]') as HTMLButtonElement
    expect(collapseFilterBtn).not.toBeNull()

    // 输入关键词让生效条件数为 1（OaSearch 防抖 300ms，回车立即落值）
    const searchInput = host.querySelector('[data-test="filter-rail-search"] input') as HTMLInputElement
    searchInput.value = 'Alpha'
    searchInput.dispatchEvent(new Event('input'))
    searchInput.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter' }))
    await tick()

    collapseFilterBtn.click()
    await tick()

    // 96px: 双竖栏保留，筛选栏隐藏
    expect(host.querySelector('[data-test="primary-rail"]')).not.toBeNull()
    expect(host.querySelector('[data-test="secondary-rail"]')).not.toBeNull()
    expect(host.querySelector('[data-test="filter-rail"]')).toBeNull()
    expect(localStorage.getItem(RAIL_LAYOUT_MODE_KEY)).toBe('rails')

    // 顶栏显示紧凑入口（含当前数据范围 + 生效条件数）且结果未变
    const topToggle = host.querySelector('[data-test="topbar-filter-toggle"]') as HTMLButtonElement
    expect(topToggle).not.toBeNull()
    expect(topToggle.textContent).toContain('项目负责人')
    expect(topToggle.textContent).toContain('1')
    expect(host.querySelector('main')?.textContent).toContain('Alpha标注')
    expect(host.querySelector('main')?.textContent).not.toContain('Beta审核')

    // 点击顶栏紧凑入口恢复展开
    topToggle.click()
    await tick()
    expect(host.querySelector('[data-test="filter-rail"]')).not.toBeNull()
    expect(localStorage.getItem(RAIL_LAYOUT_MODE_KEY)).toBe('expanded')

    // 切到进度看板：无筛选内容时不占空位
    await router.push('/projects/progress')
    await tick()
    expect(host.querySelector('[data-test="filter-rail"]')).toBeNull()
    expect(host.querySelector('[data-test="topbar-filter-toggle"]')).toBeNull()

    // 切回项目列表：KeepAlive 保留关键词条件
    await router.push('/projects')
    await tick()
    expect(host.querySelector('[data-test="filter-rail"]')).not.toBeNull()
    expect(host.querySelector('main')?.textContent).toContain('Alpha标注')
    expect(host.querySelector('main')?.textContent).not.toContain('Beta审核')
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
