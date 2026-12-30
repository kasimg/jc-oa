// @vitest-environment jsdom
// 工单 01：双 48px 竖栏主框架与项目管理二级功能页签行为测试
import { createPinia } from 'pinia'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createApp, h, nextTick, type App as VueApp } from 'vue'
import { createMemoryHistory, createRouter, type Router } from 'vue-router'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import MainLayout from '@/layouts/MainLayout.vue'
import DualRailNav from '@/components/DualRailNav.vue'
import {
  shortMenuLabel,
  resolveSubTabs,
  type RailSubTab,
} from '@/layouts/railLayout'
import { RAIL_COLLAPSED_KEY } from '@/layouts/railCollapse'
import { MENU_GROUPS, flattenMenuGroups } from '@/menus'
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
      { path: '/org', name: 'org', component: stub, meta: { group: '人力资源管理中心', title: '组织架构', menu: 'org' } },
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
  it('全部可见菜单项短名称非空且组内无重名（不因简称合并入口）', () => {
    for (const group of MENU_GROUPS) {
      const seen = new Set<string>()
      for (const item of group.items) {
        const label = shortMenuLabel(item.title, item.name)
        expect(label.length).toBeGreaterThan(0)
        expect(label.length).toBeLessThanOrEqual(4)
        expect(seen.has(label)).toBe(false)
        seen.add(label)
      }
    }
    expect(flattenMenuGroups().length).toBeGreaterThan(30)
  })

  it('项目管理 3 个子路由均解析出对应第二条竖栏功能页签', () => {
    for (const name of ['projects', 'board', 'boardfin']) {
      const tabs = resolveSubTabs(name)
      expect(tabs.map((t) => t.name)).toEqual(['projects', 'board', 'boardfin'])
      expect(tabs.map((t) => t.title)).toEqual(['项目列表', '进度看板', '收支看板'])
    }
  })

  it('组织架构、员工管理与考勤管理已迁入第二条竖栏，未迁移页面（lab / customers）返回空列表不留空栏', () => {
    expect(resolveSubTabs('org').length).toBe(6)
    expect(resolveSubTabs('personnel').length).toBe(8)
    expect(resolveSubTabs('attendance').length).toBe(3)
    expect(resolveSubTabs('lab')).toEqual([])
    expect(resolveSubTabs('customers')).toEqual([])
    expect(resolveSubTabs('')).toEqual([])
  })
})

describe('DualRailNav 双 48px 竖栏交互', () => {
  it('项目管理下渲染两条 48px 竖栏，悬停 title 为全称，支持点击切换 3 个子页', async () => {
    const { host, router } = await mountLayout('/projects')
    const primary = host.querySelector('[data-test="primary-rail"]') as HTMLElement
    const secondary = host.querySelector('[data-test="secondary-rail"]') as HTMLElement

    expect(primary).not.toBeNull()
    expect(secondary).not.toBeNull()
    expect(primary.className).toContain('w-[48px]')
    expect(secondary.className).toContain('w-[48px]')
    expect(primary.className).toContain('overflow-y-auto')

    // 第一条竖栏的菜单项带悬停全称 title
    const projLink = primary.querySelector('a[href="/projects"]') as HTMLAnchorElement
    expect(projLink).not.toBeNull()
    expect(projLink.getAttribute('title')).toBe('项目管理')

    // 第二条竖栏 3 个功能页签带悬停全称 title
    const listLink = secondary.querySelector('a[href="/projects"]') as HTMLAnchorElement
    const boardLink = secondary.querySelector('a[href="/projects/progress"]') as HTMLAnchorElement
    const finLink = secondary.querySelector('a[href="/projects/finance"]') as HTMLAnchorElement
    expect(listLink?.getAttribute('title')).toBe('项目列表')
    expect(boardLink?.getAttribute('title')).toBe('进度看板')
    expect(finLink?.getAttribute('title')).toBe('收支看板')

    // 当前页「项目列表」激活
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

  it('直达 /projects/finance 也能直接定位第二条竖栏激活项', async () => {
    const { host } = await mountLayout('/projects/finance')
    const secondary = host.querySelector('[data-test="secondary-rail"]') as HTMLElement
    expect(secondary).not.toBeNull()
    const finLink = secondary.querySelector('a[href="/projects/finance"]') as HTMLAnchorElement
    expect(finLink?.getAttribute('aria-current')).toBe('page')
  })

  it('无功能页签页面（/lab）不渲染第二条竖栏；已迁移的 /org 渲染第二条竖栏', async () => {
    const { host } = await mountLayout('/lab')
    expect(host.querySelector('[data-test="primary-rail"]')).not.toBeNull()
    expect(host.querySelector('[data-test="secondary-rail"]')).toBeNull()

    mounted?.app.unmount()
    mounted?.host.remove()
    mounted = null

    const org = await mountLayout('/org')
    expect(org.host.querySelector('[data-test="primary-rail"]')).not.toBeNull()
    expect(org.host.querySelector('[data-test="secondary-rail"]')).not.toBeNull()
  })

  it('双栏可收至只留第一条 48px 竖栏并恢复，重新打开主站沿用上次布局选择', async () => {
    const { host } = await mountLayout('/projects')
    const btn = host.querySelector('[data-test="rail-collapse-btn"]') as HTMLButtonElement
    expect(host.querySelector('[data-test="primary-rail"]')).not.toBeNull()
    expect(host.querySelector('[data-test="secondary-rail"]')).not.toBeNull()

    btn.click()
    await nextTick()
    expect(host.querySelector('[data-test="primary-rail"]')).not.toBeNull()
    expect(host.querySelector('[data-test="secondary-rail"]')).toBeNull()
    expect(localStorage.getItem(RAIL_COLLAPSED_KEY)).toBe('1')

    // 卸载后重新挂载，应沿用持久化状态（仅第一条）
    mounted?.app.unmount()
    mounted?.host.remove()
    mounted = null

    const reopened = await mountLayout('/projects')
    expect(reopened.host.querySelector('[data-test="primary-rail"]')).not.toBeNull()
    expect(reopened.host.querySelector('[data-test="secondary-rail"]')).toBeNull()

    const btn2 = reopened.host.querySelector('[data-test="rail-collapse-btn"]') as HTMLButtonElement
    btn2.click()
    await nextTick()
    expect(reopened.host.querySelector('[data-test="secondary-rail"]')).not.toBeNull()
    expect(localStorage.getItem(RAIL_COLLAPSED_KEY)).toBe('0')
  })

  it('受限账号只看到被授权的菜单项（隐藏实页不新增菜单项）', async () => {
    const { host } = await mountLayout('/projects', ['projects'])
    const primary = host.querySelector('[data-test="primary-rail"]') as HTMLElement
    const links = [...primary.querySelectorAll('a')].map((a) => a.getAttribute('href'))
    expect(links).toEqual(['/projects'])
    expect(links).not.toContain('/contracts')
    expect(links).not.toContain('/bank')
  })

  it('第二条竖栏支持两级功能页签在栏内纵向展开/折叠', async () => {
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
    app.use(r)
    app.mount(host)
    mounted = { app, host }
    await nextTick()

    const secondary = host.querySelector('[data-test="secondary-rail"]') as HTMLElement
    const groupBtn = secondary.querySelector('[data-test="subtab-group-toggle"]') as HTMLButtonElement
    expect(groupBtn).not.toBeNull()
    expect(groupBtn.getAttribute('title')).toBe('项目看板')
    // 当前激活页在组内，默认展开
    expect(secondary.querySelector('a[href="/projects/progress"]')).not.toBeNull()

    // 点击折叠
    groupBtn.click()
    await nextTick()
    expect(secondary.querySelector('a[href="/projects/progress"]')).toBeNull()

    // 再次点击展开
    groupBtn.click()
    await nextTick()
    expect(secondary.querySelector('a[href="/projects/progress"]')).not.toBeNull()
  })
})
