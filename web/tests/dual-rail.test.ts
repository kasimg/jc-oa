// @vitest-environment jsdom
// 工单 04：单栏层级导航核心（204px↔56px、6 模块分色、三层显性折叠与手风琴单开）行为测试
import { createPinia } from 'pinia'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createApp, h, nextTick, type App as VueApp } from 'vue'
import { createMemoryHistory, createRouter, type Router } from 'vue-router'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import MainLayout from '@/layouts/MainLayout.vue'
import DualRailNav from '@/components/DualRailNav.vue'
import {
  resolveSubTabs,
  resolveMenuSubTabs,
  resolveGroupColorKey,
  type RailSubTab,
} from '@/layouts/railLayout'
import { RAIL_COLLAPSED_KEY, RAIL_OPEN_KEY } from '@/layouts/railCollapse'
import { MENU_GROUPS } from '@/menus'
import { useAuthStore } from '@/stores/auth'
import { flushPromises } from './helpers/flushPromises'

let mounted: { app: VueApp; host: HTMLElement } | null = null

function makeRouter(initial = '/projects'): Router {
  const stub = { template: '<div data-test="view-stub">stub</div>' }
  const r = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/projects', name: 'projects', component: stub, meta: { group: '主业务', title: '项目管理', menu: 'projects' } },
      { path: '/projects/progress', name: 'board', component: stub, meta: { group: '主业务', crumb: '项目管理', crumbTo: '/projects', title: '项目进度看板', menu: 'projects' } },
      { path: '/projects/finance', name: 'boardfin', component: stub, meta: { group: '主业务', crumb: '项目管理', crumbTo: '/projects', title: '项目收支看板', menu: 'projects' } },
      { path: '/customers', name: 'customers', component: stub, meta: { group: '主业务', title: '客户管理', menu: 'customers' } },
      { path: '/org', name: 'org', component: stub, meta: { group: '人力资源管理中心', title: '组织架构', menu: 'org' } },
      { path: '/org/chart', name: 'orgchart', component: stub, meta: { group: '人力资源管理中心', crumb: '组织架构', crumbTo: '/org', title: '组织架构图', menu: 'org' } },
      { path: '/lab', name: 'lab', component: stub, meta: { title: '组件工作台' } },
      { path: '/messages', name: 'messages', component: stub, meta: { group: '个人中心', title: '消息中心', menu: 'messages' } },
      { path: '/login', name: 'login', component: stub },
    ],
  })
  void r.push(initial)
  return r
}

async function mountLayout(initial = '/projects', menus?: string[]): Promise<{ host: HTMLElement; router: Router }> {
  const r = makeRouter(initial)
  await r.push(initial)
  await r.isReady()

  const pinia = createPinia()
  if (menus !== undefined) {
    localStorage.setItem('oa-copy.session', JSON.stringify({
      user: 'tester',
      name: '测试员',
      role: '测试角色',
      menus,
    }))
  }

  const host = document.createElement('div')
  document.body.appendChild(host)
  const app = createApp(MainLayout)
  app.use(pinia)
  app.use(r)
  app.directive('oa-tip', {})
  app.mount(host)
  if (menus !== undefined) {
    const auth = useAuthStore()
    auth.account = {
      user: 'tester',
      name: '测试员',
      role: '测试角色',
      menus,
    }
  }
  mounted = { app, host }
  await nextTick()
  return { host, router: r }
}

function groupToggle(host: HTMLElement, title: string): HTMLButtonElement | undefined {
  return [...host.querySelectorAll<HTMLButtonElement>('[data-test="rail-group-toggle"]')]
    .find((b) => b.textContent?.includes(title))
}

afterEach(() => {
  mounted?.app.unmount()
  mounted?.host.remove()
  mounted = null
  localStorage.clear()
})

beforeEach(() => {
  localStorage.clear()
})

describe('railLayout 纯函数解析', () => {
  it('6 大一级模块均映射到独立语义色键', () => {
    const keys = MENU_GROUPS.map((g) => resolveGroupColorKey(g.title))
    expect(keys.length).toBe(6)
    expect(new Set(keys).size).toBe(6)
    expect(keys).toEqual(['personal', 'business', 'finance', 'admin', 'hr', 'system'])
  })

  it('项目管理 3 个子路由及菜单键均解析出对应二级功能页签', () => {
    for (const name of ['projects', 'board', 'boardfin']) {
      const tabs = resolveSubTabs(name)
      expect(tabs.map((t) => t.name)).toEqual(['projects', 'board', 'boardfin'])
      expect(tabs.map((t) => t.title)).toEqual(['项目列表', '进度看板', '收支看板'])
    }
    expect(resolveMenuSubTabs('projects').map((t) => t.name)).toEqual(['projects', 'board', 'boardfin'])
    expect(resolveMenuSubTabs('org').length).toBe(6)
    expect(resolveMenuSubTabs('personnel').length).toBe(8)
    expect(resolveMenuSubTabs('attendance').length).toBe(3)
    expect(resolveMenuSubTabs('customers')).toEqual([])
    expect(resolveMenuSubTabs('lab')).toEqual([])
  })
})

describe('单栏层级导航核心交互', () => {
  it('取消独立第二竖栏，展开宽 204px 显示完整中文全称，无底部数量角标且零原生 title', async () => {
    const { host, router } = await mountLayout('/projects')
    const rail = host.querySelector('[data-test="primary-rail"]') as HTMLElement
    expect(rail).not.toBeNull()
    expect(host.querySelector('[data-test="secondary-rail"]')).toBeNull()
    expect(host.querySelector('[data-test="visible-modules"]')).toBeNull()
    expect(rail.className).toContain('w-[204px]')
    expect(rail.className).toContain('overflow-y-auto')

    // 侧栏内禁止原生 title 属性
    expect(rail.querySelectorAll('[title]').length).toBe(0)

    // 显示完整中文名称
    const projLink = rail.querySelector('a[href="/projects"]') as HTMLAnchorElement
    expect(projLink).not.toBeNull()
    expect(projLink.textContent).toContain('项目管理')
    expect(rail.textContent).toContain('客户管理')
    expect(rail.textContent).toContain('历史计价台账')

    // 二级功能页签在所属一级菜单下方就地缩进展开于左侧 2px 模块色引导竖线内
    const subList = rail.querySelector('[data-test="menu-subtabs"][data-menu-key="projects"]') as HTMLElement
    expect(subList).not.toBeNull()
    expect(subList.className).toContain('border-l-2')

    const listLink = subList.querySelector('a[href="/projects"]') as HTMLAnchorElement
    const boardLink = subList.querySelector('a[href="/projects/progress"]') as HTMLAnchorElement
    const finLink = subList.querySelector('a[href="/projects/finance"]') as HTMLAnchorElement
    expect(listLink?.textContent).toContain('项目列表')
    expect(boardLink?.textContent).toContain('进度看板')
    expect(finLink?.textContent).toContain('收支看板')

    expect(listLink.getAttribute('aria-current')).toBe('page')
    expect(boardLink.getAttribute('aria-current')).toBeNull()

    // 切换到「进度看板」
    boardLink.click()
    await flushPromises()
    expect(router.currentRoute.value.name).toBe('board')
    expect(boardLink.getAttribute('aria-current')).toBe('page')

    // 切换到「收支看板」
    finLink.click()
    await flushPromises()
    expect(router.currentRoute.value.name).toBe('boardfin')
    expect(finLink.getAttribute('aria-current')).toBe('page')
  })

  it('带子页签的一级菜单常驻显性折叠箭头，无子页签项不显箭头；模块分组头带色点与折叠箭头且无数字徽标', async () => {
    const { host } = await mountLayout('/projects')
    const rail = host.querySelector('[data-test="primary-rail"]') as HTMLElement

    // 6 个模块分组头均带色点与折叠箭头
    const toggles = [...rail.querySelectorAll<HTMLButtonElement>('[data-test="rail-group-toggle"]')]
    expect(toggles.length).toBe(6)
    for (const btn of toggles) {
      expect(btn.querySelector('[data-test="group-color-dot"]')).not.toBeNull()
      expect(btn.querySelector('svg')).not.toBeNull()
      // 分组头不显数量数字
      expect(btn.textContent?.trim()).not.toMatch(/\d+/)
    }

    // 有子页签的「项目管理」常驻折叠箭头
    expect(rail.querySelector('[data-test="menu-subtab-toggle"][data-menu-key="projects"]')).not.toBeNull()
    // 无子页签的「客户管理」不显折叠箭头
    expect(rail.querySelector('[data-test="menu-subtab-toggle"][data-menu-key="customers"]')).toBeNull()
  })

  it('手风琴单开：跳入另一带子页签的一级菜单自动展开当前并收起上一个，点击折叠箭头可手动收起/展开', async () => {
    const { host, router } = await mountLayout('/projects')
    const rail = host.querySelector('[data-test="primary-rail"]') as HTMLElement

    expect(rail.querySelector('[data-test="menu-subtabs"][data-menu-key="projects"]')).not.toBeNull()

    // 手动收起「项目管理」子页签
    const projToggle = rail.querySelector('[data-test="menu-subtab-toggle"][data-menu-key="projects"]') as HTMLButtonElement
    projToggle.click()
    await nextTick()
    expect(rail.querySelector('[data-test="menu-subtabs"][data-menu-key="projects"]')).toBeNull()

    // 再次点击展开
    projToggle.click()
    await nextTick()
    expect(rail.querySelector('[data-test="menu-subtabs"][data-menu-key="projects"]')).not.toBeNull()

    // 路由跳入「组织架构」：自动展开 org、收起 projects
    await router.push('/org')
    await flushPromises()
    expect(rail.querySelector('[data-test="menu-subtabs"][data-menu-key="org"]')).not.toBeNull()
    expect(rail.querySelector('[data-test="menu-subtabs"][data-menu-key="projects"]')).toBeNull()
  })

  it('侧栏展开态下带子页签的一级菜单整行与箭头语义一致：收起保留当前页，展开进入默认列表', async () => {
    const { host, router } = await mountLayout('/projects/progress')
    const rail = host.querySelector('[data-test="primary-rail"]') as HTMLElement
    const projLink = rail.querySelector('[data-test="rail-menu-link"][href="/projects"]') as HTMLAnchorElement
    const projToggle = rail.querySelector('[data-test="menu-subtab-toggle"][data-menu-key="projects"]') as HTMLButtonElement

    expect(router.currentRoute.value.name).toBe('board')
    expect(rail.querySelector('[data-test="menu-subtabs"][data-menu-key="projects"]')).not.toBeNull()

    // 从进度看板点整行收起：子页签收起，路由保留在进度看板
    projLink.click()
    await flushPromises()
    expect(rail.querySelector('[data-test="menu-subtabs"][data-menu-key="projects"]')).toBeNull()
    expect(router.currentRoute.value.name).toBe('board')

    // 再点整行展开：子页签展开，并自动进入默认列表 /projects
    projLink.click()
    await flushPromises()
    expect(rail.querySelector('[data-test="menu-subtabs"][data-menu-key="projects"]')).not.toBeNull()
    expect(router.currentRoute.value.name).toBe('projects')

    // 切到收支看板后用右侧箭头收起：保留在收支看板
    await router.push('/projects/finance')
    await flushPromises()
    expect(router.currentRoute.value.name).toBe('boardfin')
    expect(rail.querySelector('[data-test="menu-subtabs"][data-menu-key="projects"]')).not.toBeNull()

    projToggle.click()
    await flushPromises()
    expect(rail.querySelector('[data-test="menu-subtabs"][data-menu-key="projects"]')).toBeNull()
    expect(router.currentRoute.value.name).toBe('boardfin')

    // 再点右侧箭头展开：展开并进入默认列表 /projects
    projToggle.click()
    await flushPromises()
    expect(rail.querySelector('[data-test="menu-subtabs"][data-menu-key="projects"]')).not.toBeNull()
    expect(router.currentRoute.value.name).toBe('projects')

    // 从其他模块（客户管理）点项目管理箭头展开：进入默认列表并展开子页签
    await router.push('/customers')
    await flushPromises()
    expect(router.currentRoute.value.name).toBe('customers')
    // 先把项目管理收起，确认从收起态点箭头会跳转
    if (rail.querySelector('[data-test="menu-subtabs"][data-menu-key="projects"]')) {
      projToggle.click()
      await flushPromises()
    }
    expect(rail.querySelector('[data-test="menu-subtabs"][data-menu-key="projects"]')).toBeNull()
    projToggle.click()
    await flushPromises()
    expect(rail.querySelector('[data-test="menu-subtabs"][data-menu-key="projects"]')).not.toBeNull()
    expect(router.currentRoute.value.name).toBe('projects')

    // 收折窄态（56px）下点击一级菜单仍直达路由
    const collapseBtn = host.querySelector('[data-test="rail-collapse-btn"]') as HTMLButtonElement
    collapseBtn.click()
    await nextTick()
    await router.push('/projects/progress')
    await flushPromises()
    const collapsedProjLink = rail.querySelector('[data-test="rail-menu-link"][href="/projects"]') as HTMLAnchorElement
    collapsedProjLink.click()
    await flushPromises()
    expect(router.currentRoute.value.name).toBe('projects')
  })

  it('模块分组允许多组并开并记住手动折叠偏好', async () => {
    const { host } = await mountLayout('/projects')
    const personalBtn = groupToggle(host, '个人中心')!
    const financeBtn = groupToggle(host, '财务')!
    expect(personalBtn.getAttribute('aria-expanded')).toBe('false')
    expect(financeBtn.getAttribute('aria-expanded')).toBe('false')

    personalBtn.click()
    financeBtn.click()
    await nextTick()
    expect(personalBtn.getAttribute('aria-expanded')).toBe('true')
    expect(financeBtn.getAttribute('aria-expanded')).toBe('true')
    const saved = JSON.parse(localStorage.getItem(RAIL_OPEN_KEY) ?? '{}') as Record<string, boolean>
    expect(saved['个人中心']).toBe(true)
    expect(saved['财务']).toBe(true)
  })

  it('展开 204px ↔ 收折 56px 仅图标窄条并独立持久化，图标严格正方形 shrink-0', async () => {
    const { host } = await mountLayout('/projects')
    const btn = host.querySelector('[data-test="rail-collapse-btn"]') as HTMLButtonElement
    const rail = host.querySelector('[data-test="primary-rail"]') as HTMLElement
    expect(rail.className).toContain('w-[204px]')

    btn.click()
    await nextTick()
    expect(rail.className).toContain('w-[56px]')
    expect(rail.className).not.toContain('w-[204px]')
    expect(localStorage.getItem(RAIL_COLLAPSED_KEY)).toBe('1')
    // 收折态下不展开二级子页签
    expect(rail.querySelector('[data-test="menu-subtabs"]')).toBeNull()
    // 图标保持正方形 shrink-0
    const icons = [...rail.querySelectorAll('a svg')]
    expect(icons.length).toBeGreaterThan(0)
    for (const svg of icons) {
      const cls = svg.getAttribute('class') ?? ''
      expect(cls).toContain('shrink-0')
      expect(cls).toContain('h-[16px]')
      expect(cls).toContain('w-[16px]')
    }
    // 零原生 title
    expect(rail.querySelectorAll('[title]').length).toBe(0)

    // 卸载后重挂沿用 56px 收折态
    mounted?.app.unmount()
    mounted?.host.remove()
    mounted = null

    const reopened = await mountLayout('/projects')
    const rail2 = reopened.host.querySelector('[data-test="primary-rail"]') as HTMLElement
    expect(rail2.className).toContain('w-[56px]')

    const btn2 = reopened.host.querySelector('[data-test="rail-collapse-btn"]') as HTMLButtonElement
    btn2.click()
    await nextTick()
    expect(rail2.className).toContain('w-[204px]')
    expect(localStorage.getItem(RAIL_COLLAPSED_KEY)).toBe('0')
  })

  it('受限账号只看到被授权的菜单项（隐藏实页不进侧栏）', async () => {
    const { host } = await mountLayout('/projects', ['projects'])
    const rail = host.querySelector('[data-test="primary-rail"]') as HTMLElement
    const menuLinks = [...rail.querySelectorAll('[data-test="rail-menu-link"]')].map((a) => a.getAttribute('href'))
    expect(menuLinks).toEqual(['/projects'])
    expect(menuLinks).not.toContain('/contracts')
    expect(menuLinks).not.toContain('/bank')
  })

  it('支持两级功能页签在栏内纵向展开/折叠且无原生 title', async () => {
    const r = makeRouter('/projects')
    await r.push('/projects')
    await r.isReady()

    const twoLevel: RailSubTab[] = [
      { name: 'overview', title: '项目概览', shortLabel: '概览', path: '/projects' },
      {
        name: 'group-board',
        title: '项目看板',
        shortLabel: '看板',
        children: [
          { name: 'board', title: '进度看板', shortLabel: '进度', path: '/projects/progress' },
          { name: 'boardfin', title: '收支看板', shortLabel: '收支', path: '/projects/finance' },
        ],
      },
    ]

    const host = document.createElement('div')
    document.body.appendChild(host)
    const app = createApp({
      render: () => h(DualRailNav, {
        menuGroups: [],
        activeMenuKey: 'projects',
        activeRouteName: 'board',
        subTabs: twoLevel,
        secondaryCollapsed: false,
        unreadCount: 0,
        supBadge: 0,
      }),
    })
    app.directive('oa-tip', {})
    app.use(r)
    app.mount(host)
    mounted = { app, host }
    await nextTick()

    const rail = host.querySelector('[data-test="primary-rail"]') as HTMLElement
    const groupBtn = rail.querySelector('[data-test="subtab-group-toggle"]') as HTMLButtonElement
    expect(groupBtn).not.toBeNull()
    expect(groupBtn.getAttribute('title')).toBeNull()
    expect(groupBtn.textContent).toContain('项目看板')
    expect(rail.querySelector('a[href="/projects/progress"]')).not.toBeNull()

    groupBtn.click()
    await nextTick()
    expect(rail.querySelector('a[href="/projects/progress"]')).toBeNull()

    groupBtn.click()
    await nextTick()
    expect(rail.querySelector('a[href="/projects/progress"]')).not.toBeNull()
  })
})
