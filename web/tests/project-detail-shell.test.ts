// @vitest-environment jsdom
// 工单 07 验收测试：通用详情页第二竖栏/单行详情顶栏桥接、项目详情 9 栏目定义、日报筛选栏联动与弹窗返回状态保持
import { createPinia, setActivePinia } from 'pinia'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { KeepAlive, computed, createApp, defineComponent, h, nextTick, ref, type App as VueApp } from 'vue'
import { createMemoryHistory, createRouter } from 'vue-router'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

import MainLayout from '@/layouts/MainLayout.vue'
import DualRailNav from '@/components/DualRailNav.vue'
import {
  provideDetailHeader,
  provideDetailRail,
  useDetailHeader,
  useDetailRail,
} from '@/components/detailRailBridge'
import { provideFilterRail } from '@/components/filterRailBridge'
import { buildProjectDetailSubTabs } from '@/views/project/projectDetailTabs'
import ProjDailyTab from '@/components/ProjDailyTab.vue'
import { useAuthStore, type Account } from '@/stores/auth'
import { PROJECTS, type Project } from '@/data/projects'
import ProjectDetailPage from '@/views/project/index.vue'
import { flushPromises } from './helpers/flushPromises'

let mounted: { app: VueApp; host: HTMLElement } | null = null

function mountComp(comp: unknown, opts?: { props?: Record<string, unknown>; plugins?: unknown[] }): HTMLElement {
  const host = document.createElement('div')
  document.body.appendChild(host)
  const app = createApp(comp as Parameters<typeof createApp>[0], opts?.props)
  app.directive('oa-tip', {})
  for (const p of opts?.plugins ?? []) app.use(p as Parameters<VueApp['use']>[0])
  app.mount(host)
  mounted = { app, host }
  return host
}

function makeAccount(overrides?: Partial<Account>): Account {
  return {
    user: 'admin',
    name: '管理员',
    role: '管理员',
    menus: ['*'],
    can: ['*'],
    ...overrides,
  }
}

beforeEach(() => {
  localStorage.clear()
  setActivePinia(createPinia())
})

afterEach(() => {
  mounted?.app.unmount()
  mounted?.host.remove()
  mounted = null
})

describe('当前详情置顶区与单行详情顶栏桥接 (detailRailBridge)', () => {
  it('详情页在侧栏搜索框下方呈现当前详情置顶区（标题、返回、9 栏目），下方系统主菜单完整保留', async () => {
    const pinia = createPinia()
    setActivePinia(pinia)
    useAuthStore().adopt(makeAccount())

    const selectedTab = ref('overview')
    const DetailStub = defineComponent({
      name: 'DetailStub',
      setup() {
        useDetailHeader(computed(() => ({
          title: '华东语音标注三期超长项目标题验证截断与提示',
          backTo: '/projects',
          badges: [
            { label: '执行中', tone: 'up' },
            { label: '删除审核中', tone: 'warn' },
          ],
        })))
        useDetailRail(computed(() => ({
          items: buildProjectDetailSubTabs(3, 2),
          activeKey: selectedTab.value,
          onSelect: (k: string) => { selectedTab.value = k },
        })))
        return () => h('div', { 'data-test': 'detail-body' }, `active=${selectedTab.value}`)
      },
    })

    const r = createRouter({
      history: createMemoryHistory(),
      routes: [
        { path: '/projects', name: 'projects', component: { template: '<div data-test="list-body">list</div>' }, meta: { title: '项目管理', group: '主业务' } },
        { path: '/projects/progress', name: 'board', component: { template: '<div data-test="board-body">board</div>' }, meta: { title: '项目进度看板', group: '主业务', menu: 'projects' } },
        {
          path: '/project/P1',
          name: 'project-detail',
          component: DetailStub,
          meta: { title: '项目详情', group: '主业务', crumb: '项目管理', crumbTo: '/projects', menu: 'projects' },
        },
      ],
    })
    await r.push('/project/P1')
    await r.isReady()

    const host = mountComp(MainLayout, { plugins: [pinia, r] })
    await nextTick()
    await nextTick()

    const primaryRail = host.querySelector('[data-test="primary-rail"]') as HTMLElement
    // 零原生 title
    expect(primaryRail.querySelectorAll('[title]').length).toBe(0)

    // 当前详情置顶区出现，含实体标题、返回按钮与 9 个内部栏目
    const pinned = primaryRail.querySelector('[data-test="pinned-detail"]') as HTMLElement
    expect(pinned).not.toBeNull()
    expect(pinned.querySelector('[data-test="pinned-detail-title"]')?.textContent).toContain('华东语音标注三期')
    const pinnedBtns = [...pinned.querySelectorAll<HTMLButtonElement>('[data-test="pinned-detail-tab"]')]
    expect(pinnedBtns.length).toBe(9)
    expect(pinnedBtns[0].getAttribute('aria-current')).toBe('page')

    // 点击置顶区「日报」切换子视图
    const dailyBtn = pinnedBtns.find((el) => el.getAttribute('aria-label')?.startsWith('日报'))!
    expect(dailyBtn).not.toBeUndefined()
    dailyBtn.click()
    await nextTick()
    expect(selectedTab.value).toBe('daily')
    expect(host.querySelector('[data-test="detail-body"]')?.textContent).toBe('active=daily')
    expect(dailyBtn.getAttribute('aria-current')).toBe('page')

    // 下方完整系统主菜单仍然保留（「项目管理」下的项目列表/进度看板/收支看板不消失）
    const mainSubTabs = primaryRail.querySelector('[data-test="menu-subtabs"][data-menu-key="projects"]') as HTMLElement
    expect(mainSubTabs).not.toBeNull()
    expect(mainSubTabs.textContent).toContain('项目列表')
    expect(mainSubTabs.textContent).toContain('进度看板')
    expect(mainSubTabs.textContent).toContain('收支看板')

    // 输入搜索词时置顶区自动避让不遮挡
    const searchInput = primaryRail.querySelector('[data-test="sidebar-search-input"]') as HTMLInputElement
    searchInput.value = '客户'
    searchInput.dispatchEvent(new Event('input', { bubbles: true }))
    await nextTick()
    expect(primaryRail.querySelector('[data-test="pinned-detail"]')).toBeNull()
    searchInput.value = ''
    searchInput.dispatchEvent(new Event('input', { bubbles: true }))
    await nextTick()
    expect(primaryRail.querySelector('[data-test="pinned-detail"]')).not.toBeNull()

    // 收折为 56px 仅图标态时置顶区自动避让
    const collapseBtn = host.querySelector('[data-test="rail-collapse-btn"]') as HTMLButtonElement
    collapseBtn.click()
    await nextTick()
    expect(primaryRail.className).toContain('w-[56px]')
    expect(primaryRail.querySelector('[data-test="pinned-detail"]')).toBeNull()
    collapseBtn.click()
    await nextTick()
    expect(primaryRail.querySelector('[data-test="pinned-detail"]')).not.toBeNull()

    // 单行顶栏显示实体标题、状态徽标与独立返回
    const crumb = host.querySelector('[data-test="topbar-breadcrumb"]') as HTMLElement
    expect(crumb.textContent).toContain('华东语音标注三期')
    const badges = [...host.querySelectorAll('[data-test="topbar-status-badge"]')].map((el) => el.textContent?.trim())
    expect(badges).toEqual(['执行中', '删除审核中'])

    // 点击置顶区返回按钮回到 /projects，并自动卸载置顶区与状态徽标
    const pinnedBackBtn = primaryRail.querySelector('[data-test="pinned-detail-back"]') as HTMLButtonElement
    expect(pinnedBackBtn).not.toBeNull()
    pinnedBackBtn.click()
    await vi.waitFor(() => {
      expect(r.currentRoute.value.path).toBe('/projects')
    })
    await nextTick()
    expect(primaryRail.querySelector('[data-test="pinned-detail"]')).toBeNull()
    expect(host.querySelectorAll('[data-test="topbar-status-badge"]').length).toBe(0)
  })

  it('KeepAlive 失活与激活时自动撤除并恢复当前详情置顶区与顶栏元信息', async () => {
    const showDetail = ref(true)
    const Detail = defineComponent({
      name: 'DetailKeepAlive',
      setup() {
        useDetailHeader(() => ({ title: '项目A', badges: [{ label: '执行中', tone: 'up' }] }))
        useDetailRail(() => ({
          items: buildProjectDetailSubTabs(0, 0),
          activeKey: 'overview',
          onSelect: () => undefined,
        }))
        return () => h('div', 'detail')
      },
    })
    const Other = defineComponent({
      name: 'OtherKeepAlive',
      setup: () => () => h('div', 'other'),
    })

    const host = mountComp(defineComponent({
      setup() {
        const railCtx = provideDetailRail()
        const headerCtx = provideDetailHeader()
        return () => h('div', [
          h('div', { 'data-test': 'meta-title' }, headerCtx.meta.value?.title ?? ''),
          h(DualRailNav, {
            menuGroups: [],
            activeMenuKey: '',
            activeRouteName: railCtx.config.value?.activeKey ?? '',
            subTabs: [],
            detailPinned: railCtx.config.value
              ? {
                  title: headerCtx.meta.value?.title ?? '',
                  groupTitle: '主业务',
                  items: railCtx.config.value.items,
                  activeKey: railCtx.config.value.activeKey,
                }
              : null,
            secondaryCollapsed: false,
            unreadCount: 0,
            supBadge: 0,
          }),
          h(KeepAlive, null, {
            default: () => (showDetail.value ? h(Detail, { key: 'd' }) : h(Other, { key: 'o' })),
          }),
        ])
      },
    }))
    await nextTick()
    expect(host.querySelector('[data-test="meta-title"]')?.textContent).toBe('项目A')
    expect(host.querySelector('[data-test="pinned-detail"]')).not.toBeNull()

    showDetail.value = false
    await nextTick()
    expect(host.querySelector('[data-test="meta-title"]')?.textContent).toBe('')
    expect(host.querySelector('[data-test="pinned-detail"]')).toBeNull()

    showDetail.value = true
    await nextTick()
    expect(host.querySelector('[data-test="meta-title"]')?.textContent).toBe('项目A')
    expect(host.querySelector('[data-test="pinned-detail"]')).not.toBeNull()
  })
})

describe('项目详情 9 栏目定义 (projectDetailTabs)', () => {
  it('返回 9 个栏目，短名称 ≤ 4 字，且日报与结算申请带动态计数', () => {
    const tabs = buildProjectDetailSubTabs(5, 3)
    expect(tabs.map((t) => t.name)).toEqual([
      'overview', 'daily', 'pricing', 'parties', 'basetasks', 'baseInternalSettle', 'settle', 'members', 'logs',
    ])
    for (const t of tabs) {
      expect(t.shortLabel.length).toBeGreaterThan(0)
      expect(t.shortLabel.length).toBeLessThanOrEqual(4)
    }
    expect(tabs.find((t) => t.name === 'daily')?.title).toBe('日报 · 5 天')
    expect(tabs.find((t) => t.name === 'settle')?.title).toBe('结算申请 · 3')

    const zeroTabs = buildProjectDetailSubTabs(0, 0)
    expect(zeroTabs.find((t) => t.name === 'daily')?.title).toBe('日报')
    expect(zeroTabs.find((t) => t.name === 'settle')?.title).toBe('结算申请')
  })
})

describe('日报页签接入左侧筛选栏与弹窗返回状态保持 (ProjDailyTab)', () => {
  it('向 filterRailBridge 注册关键词与列筛选；打开居中明细弹窗再关闭后保留原筛选', async () => {
    const pinia = createPinia()
    setActivePinia(pinia)
    useAuthStore().adopt(makeAccount())

    const project = {
      id: 'P1',
      name: '测试项目',
      daily: [
        { date: '2026-12-28', sup: '__ALL__', by: '测试人', quality: 95, remark: '', items: [{ type: '语音标注', unit: '小时', qty: 100 }], heads: { 标注: 10 } },
        { date: '2026-12-27', sup: '__ALL__', by: '测试人', quality: 90, remark: '', items: [{ type: '语音标注', unit: '小时', qty: 50 }], heads: { 标注: 5 } },
      ],
      parties: [{ sup: 'S1', est: 100 }],
      pricing: [{ stage: '标注', type: '语音标注', unit: '小时', price: 10 }],
    } as unknown as Project

    const filterCtxHolder: { ctx: ReturnType<typeof provideFilterRail> | null } = { ctx: null }
    const host = mountComp(defineComponent({
      setup() {
        filterCtxHolder.ctx = provideFilterRail()
        return () => h(ProjDailyTab, { project })
      },
    }), { plugins: [pinia] })
    await nextTick()

    expect(filterCtxHolder.ctx?.config.value).not.toBeNull()
    expect(filterCtxHolder.ctx?.config.value?.cols?.map((c) => c.key)).toEqual(['date', 'qty', 'rate', 'people'])

    // 通过左侧筛选栏桥接设置关键词，表格仅剩匹配行
    filterCtxHolder.ctx?.config.value?.onUpdateSearch?.('2026-12-28')
    await nextTick()
    expect(host.textContent).toContain('2026-12-28')
    expect(host.textContent).not.toContain('2026-12-27')

    // 点日期打开居中明细弹窗，关闭后筛选词与结果仍保持
    const dateBtn = [...host.querySelectorAll('button')].find((b) => b.textContent?.trim() === '2026-12-28') as HTMLButtonElement
    dateBtn.click()
    await nextTick()
    expect(document.body.textContent).toContain('日报明细 · 2026-12-28')

    const closeBtn = [...document.body.querySelectorAll('button')].find((b) => b.textContent?.trim() === '关闭') as HTMLButtonElement
    closeBtn.click()
    await nextTick()
    expect(filterCtxHolder.ctx?.config.value?.search).toBe('2026-12-28')
    expect(host.textContent).toContain('2026-12-28')
    expect(host.textContent).not.toContain('2026-12-27')
  })
})

describe('项目详情顶栏三入口常驻与基地任务/内部结算栏目切换 (ProjectDetailPage)', () => {
  async function mountProjectDetail(can: string[], role = '管理员'): Promise<{ host: HTMLElement }> {
    const pinia = createPinia()
    setActivePinia(pinia)
    useAuthStore().adopt(makeAccount({
      user: role === '管理员' ? 'admin' : 'pm_limited',
      role,
      menus: role === '管理员' ? ['*'] : ['projects'],
      can,
    }))

    const existing = PROJECTS.find((x) => x.id === 'P-TOPBAR-1')
    if (!existing) {
      PROJECTS.unshift({
        id: 'P-TOPBAR-1',
        name: '顶栏验收项目',
        customer: 'C1',
        customerShort: '甲客户',
        customerName: '甲客户有限公司',
        pm: '测试员',
        pms: ['测试员'],
        biz: '测试员',
        bizOwners: ['测试员'],
        state: '执行中',
        stages: ['标注'],
        pricing: [{ type: '语音转写', unit: '条', stage: '标注', ar: 20, ap: 10, est: 100 }],
        parties: [{ sup: 'S1', items: [{ type: '语音转写', unit: '条', stage: '标注', ap: 10, done: 0, ranges: [] }] }],
        daily: [],
        logs: [],
        pricingLogs: [],
        urges: [],
        tags: [],
        createdAt: '2026-01-01',
        started: '2026-01-01',
        deadline: '2026-12-31',
      } as unknown as Project)
    }

    const r = createRouter({
      history: createMemoryHistory(),
      routes: [
        { path: '/projects', name: 'projects', component: { template: '<div>list</div>' }, meta: { title: '项目管理', group: '主业务' } },
        {
          path: '/project/:id',
          name: 'project-detail',
          component: ProjectDetailPage,
          meta: { title: '项目详情', group: '主业务', crumb: '项目管理', crumbTo: '/projects', menu: 'projects' },
        },
      ],
    })
    await r.push('/project/P-TOPBAR-1')
    await r.isReady()

    const host = mountComp(MainLayout, { plugins: [pinia, r] })
    await flushPromises()
    await nextTick()
    return { host }
  }

  function topbarInlineLabels(host: HTMLElement): string[] {
    return [...host.querySelectorAll('[data-test="topbar-action-btn"]')]
      .map((el) => el.textContent?.trim() ?? '')
  }

  it('在概览、基地任务（经营/老任务模式）与基地内部结算间切换，三入口始终直显于「更多」外，栏目操作随栏目切换', async () => {
    const { host } = await mountProjectDetail(['*'])
    // 概览页：三入口都在顶栏直显
    expect(topbarInlineLabels(host)).toEqual(
      expect.arrayContaining(['发起结算申请', '维护计价配置', '供应商计价明细']),
    )

    // 切到「基地任务」：默认经营任务模式直显「新建基地经营任务」，且正文不重复渲染新建按钮
    const tabBtns = () => [...host.querySelectorAll<HTMLButtonElement>('[data-test="pinned-detail-tab"]')]
    tabBtns().find((b) => b.getAttribute('aria-label')?.includes('基地任务'))!.click()
    await flushPromises()
    await nextTick()
    expect(topbarInlineLabels(host)).toEqual(
      expect.arrayContaining(['新建基地经营任务', '发起结算申请', '维护计价配置', '供应商计价明细']),
    )
    expect(topbarInlineLabels(host)).not.toContain('下发任务给基地')
    const mainButtons = [...host.querySelectorAll('main button')].map((b) => b.textContent?.trim())
    expect(mainButtons).not.toContain('新建基地经营任务')

    // 切到「老基地任务」：顶栏切换为「下发任务给基地」，三入口仍在
    const legacyBtn = [...host.querySelectorAll<HTMLButtonElement>('main button')]
      .find((b) => b.textContent?.trim() === '老基地任务')!
    legacyBtn.click()
    await flushPromises()
    await nextTick()
    expect(topbarInlineLabels(host)).toEqual(
      expect.arrayContaining(['下发任务给基地', '发起结算申请', '维护计价配置', '供应商计价明细']),
    )
    expect(topbarInlineLabels(host)).not.toContain('新建基地经营任务')

    // 切到「基地内部结算」：顶栏直显「选择月份维护内部结算」，三入口仍在，正文不重复渲染该钮
    tabBtns().find((b) => b.getAttribute('aria-label')?.includes('基地内部结算'))!.click()
    await flushPromises()
    await nextTick()
    expect(topbarInlineLabels(host)).toEqual(
      expect.arrayContaining(['选择月份维护内部结算', '发起结算申请', '维护计价配置', '供应商计价明细']),
    )
    const settleMainBtns = [...host.querySelectorAll('main button')].map((b) => b.textContent?.trim())
    expect(settleMainBtns).not.toContain('选择月份维护内部结算')
  })

  it('权限边界：缺 project.price 隐藏计价两入口，缺 settle.apply 隐藏发起结算申请', async () => {
    const { host } = await mountProjectDetail(['settle.apply'], '项目经理')
    expect(topbarInlineLabels(host)).toEqual(['发起结算申请'])
    expect(topbarInlineLabels(host)).not.toContain('维护计价配置')
    expect(topbarInlineLabels(host)).not.toContain('供应商计价明细')
  })
})
