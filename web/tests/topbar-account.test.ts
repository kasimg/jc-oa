// @vitest-environment jsdom
// 工单 02 验收测试：单行顶栏只读面包屑与独立返回、头像个人菜单与退出登录、页面/栏目动作注入与「更多」折叠
import { createPinia, setActivePinia } from 'pinia'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { KeepAlive, computed, createApp, defineComponent, h, markRaw, nextTick, ref, type App as VueApp } from 'vue'
import { createMemoryHistory, createRouter } from 'vue-router'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

import MainLayout from '@/layouts/MainLayout.vue'
import TopbarAccountMenu from '@/components/TopbarAccountMenu.vue'
import TopbarActionsBar from '@/components/TopbarActionsBar.vue'
import { provideTopbarActions, useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import { useAuthStore, type Account } from '@/stores/auth'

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
    user: 'zhoumin',
    name: '周敏',
    role: '财务',
    can: ['project.create', 'bill.note'],
    menus: ['projects', 'settle', 'messages'],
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

describe('顶栏只读面包屑与独立返回', () => {
  it('点击面包屑任一段不跳转，有 crumbTo 时渲染独立返回按钮并可返回列表', async () => {
    const r = createRouter({
      history: createMemoryHistory(),
      routes: [
        { path: '/projects', name: 'projects', component: { template: '<div>projects</div>' }, meta: { title: '项目管理', group: '主业务' } },
        {
          path: '/project/P1',
          name: 'project-detail',
          component: { template: '<div>detail</div>' },
          meta: { title: '项目详情', group: '主业务', crumb: '项目管理', crumbTo: '/projects' },
        },
        { path: '/login', name: 'login', component: { template: '<div>login</div>' }, meta: { public: true } },
      ],
    })
    await r.push('/project/P1')
    await r.isReady()

    const host = mountComp(MainLayout, { plugins: [createPinia(), r] })
    await nextTick()

    const crumbEl = host.querySelector('[data-test="topbar-breadcrumb"]') as HTMLElement
    expect(crumbEl).not.toBeNull()
    expect(crumbEl.textContent).toContain('主业务')
    expect(crumbEl.textContent).toContain('项目管理')
    expect(crumbEl.textContent).toContain('项目详情')

    // 点击每一段面包屑都不触发跳转
    for (const seg of crumbEl.querySelectorAll('span, b')) {
      (seg as HTMLElement).click()
      await nextTick()
      expect(r.currentRoute.value.fullPath).toBe('/project/P1')
    }

    // 独立返回按钮可跳转至 crumbTo
    const backBtn = host.querySelector('[data-test="topbar-back-btn"]') as HTMLButtonElement
    expect(backBtn).not.toBeNull()
    backBtn.click()
    await vi.waitFor(() => {
      expect(r.currentRoute.value.path).toBe('/projects')
    })
    await nextTick()

    // 回到无 crumbTo 列表页时不再显示独立返回按钮
    expect(host.querySelector('[data-test="topbar-back-btn"]')).toBeNull()
  })

  it('保留功能搜索入口与消息铃铛入口，点击铃铛打开浮层', async () => {
    const r = createRouter({
      history: createMemoryHistory(),
      routes: [
        { path: '/projects', name: 'projects', component: { template: '<div>projects</div>' }, meta: { title: '项目管理', group: '主业务' } },
      ],
    })
    await r.push('/projects')
    await r.isReady()

    const host = mountComp(MainLayout, { plugins: [createPinia(), r] })
    await nextTick()

    const bellBtn = host.querySelector('[data-test="bell-btn"]') as HTMLButtonElement
    expect(bellBtn).not.toBeNull()
    bellBtn.click()
    await nextTick()
    expect(host.querySelector('[data-test="bell-pop"]')).not.toBeNull()
  })
})

describe('头像个人菜单与退出登录', () => {
  it('顶栏仅显示头像图标；点击弹出菜单显示姓名、角色、账号和退出登录；Escape 可关闭', async () => {
    const onLogout = vi.fn()
    const acct = makeAccount()
    const host = mountComp(TopbarAccountMenu, {
      props: { account: acct, onLogout },
    })

    const btn = host.querySelector('[data-test="account-menu-btn"]') as HTMLButtonElement
    expect(btn).not.toBeNull()
    expect(btn.textContent?.trim()).toBe('周')
    // 菜单收起时，姓名/角色/账号不出现在顶栏
    expect(host.querySelector('[data-test="account-menu-pop"]')).toBeNull()
    expect(host.textContent).not.toContain('财务')
    expect(host.textContent).not.toContain('zhoumin')

    btn.click()
    await nextTick()
    const pop = host.querySelector('[data-test="account-menu-pop"]') as HTMLElement
    expect(pop).not.toBeNull()
    expect(pop.querySelector('[data-test="account-menu-name"]')?.textContent?.trim()).toBe('周敏')
    expect(pop.querySelector('[data-test="account-menu-role"]')?.textContent?.trim()).toBe('财务')
    expect(pop.querySelector('[data-test="account-menu-user"]')?.textContent?.trim()).toBe('zhoumin')

    // Escape 关闭
    document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' }))
    await nextTick()
    expect(host.querySelector('[data-test="account-menu-pop"]')).toBeNull()

    // 再打开并点击退出登录
    btn.click()
    await nextTick()
    const logoutBtn = host.querySelector('[data-test="account-logout-btn"]') as HTMLButtonElement
    logoutBtn.click()
    await nextTick()
    expect(onLogout).toHaveBeenCalledTimes(1)
    expect(host.querySelector('[data-test="account-menu-pop"]')).toBeNull()
  })

  it('MainLayout 中点击退出登录会清理会话并跳 /login，后续不能沿用原会话访问受限页', async () => {
    const pinia = createPinia()
    setActivePinia(pinia)
    const auth = useAuthStore()
    auth.adopt(makeAccount())

    const r = createRouter({
      history: createMemoryHistory(),
      routes: [
        { path: '/projects', name: 'projects', component: { template: '<div>projects</div>' }, meta: { title: '项目管理', group: '主业务' } },
        { path: '/login', name: 'login', component: { template: '<div>login</div>' }, meta: { public: true } },
      ],
    })
    r.beforeEach((to) => {
      if (!to.meta.public && !useAuthStore().account) return '/login'
      return true
    })
    await r.push('/projects')
    await r.isReady()

    const host = mountComp(MainLayout, { plugins: [pinia, r] })
    await nextTick()

    // 顶栏不含旧的独立退出按钮，只有头像入口
    const header = host.querySelector('header') as HTMLElement
    expect(header.querySelector('[data-test="account-menu-btn"]')).not.toBeNull()
    expect(header.querySelector('button[aria-label="退出登录"]')).toBeNull()

    ;(header.querySelector('[data-test="account-menu-btn"]') as HTMLButtonElement).click()
    await nextTick()
    ;(header.querySelector('[data-test="account-logout-btn"]') as HTMLButtonElement).click()
    await nextTick()
    await nextTick()

    expect(auth.account).toBeNull()
    expect(localStorage.getItem('oa-copy.session')).toBeNull()
    await vi.waitFor(() => {
      expect(r.currentRoute.value.path).toBe('/login')
    })

    // 尝试再次访问受限页被拦截回 /login
    await r.push('/projects')
    expect(r.currentRoute.value.path).toBe('/login')
  })
})

describe('顶栏页面/栏目动作注入与「至多 1 主动作 + 更多 ▾」收敛', () => {
  it('空动作不渲染操作区；仅 1 项动作（无论 primary / secondary）直接展示且不套「更多」下拉', async () => {
    const clicked: string[] = []
    const actions = ref<TopbarActionItem[]>([])
    const host = mountComp(defineComponent({
      setup: () => () => h(TopbarActionsBar, { actions: actions.value }),
    }))

    expect(host.querySelector('[data-test="topbar-actions"]')).toBeNull()

    for (const single of [
      { id: 'only-normal', label: '导出', onClick: () => clicked.push('only-normal') },
      { id: 'only-primary', label: '新建项目', primary: true, onClick: () => clicked.push('only-primary') },
      { id: 'only-secondary', label: '导入', secondary: true, onClick: () => clicked.push('only-secondary') },
    ] satisfies TopbarActionItem[]) {
      actions.value = [single]
      await nextTick()
      const bar = host.querySelector('[data-test="topbar-actions"]') as HTMLElement
      expect(bar).not.toBeNull()
      const inlineBtns = [...bar.querySelectorAll('[data-test="topbar-action-btn"]')]
      expect(inlineBtns.map((el) => el.textContent?.trim())).toEqual([single.label])
      expect(bar.querySelector('[data-test="topbar-more-btn"]')).toBeNull()
      ;(inlineBtns[0] as HTMLButtonElement).click()
    }
    expect(clicked).toEqual(['only-normal', 'only-primary', 'only-secondary'])
  })

  it('≥ 2 项且含 primary 时仅常驻首个非 secondary 主动作，其余（含额外 primary/normal/secondary）收进「更多」下拉', async () => {
    const clicked: string[] = []
    const actions = ref<TopbarActionItem[]>([
      { id: 'a1', label: '刷新', onClick: () => clicked.push('a1') },
      { id: 'a2', label: '次要主动作', primary: true, secondary: true, onClick: () => clicked.push('a2') },
      { id: 'a3', label: '新建项目', primary: true, onClick: () => clicked.push('a3') },
      { id: 'a4', label: '批量导出', primary: true, onClick: () => clicked.push('a4') },
      { id: 'a5', label: '导入', secondary: true, onClick: () => clicked.push('a5') },
    ])
    const host = mountComp(defineComponent({
      setup: () => () => h(TopbarActionsBar, { actions: actions.value }),
    }))
    await nextTick()

    const bar = host.querySelector('[data-test="topbar-actions"]') as HTMLElement
    const inlineLabels = [...bar.querySelectorAll('[data-test="topbar-action-btn"]')].map((el) => el.textContent?.trim())
    expect(inlineLabels).toEqual(['新建项目'])

    const moreBtn = bar.querySelector('[data-test="topbar-more-btn"]') as HTMLButtonElement
    expect(moreBtn).not.toBeNull()
    expect(moreBtn.textContent?.trim()).toBe('更多')
    expect(moreBtn.textContent).not.toContain('辅助操作')
    expect(moreBtn.querySelector('svg')).not.toBeNull()
    expect(moreBtn.getAttribute('aria-expanded')).toBe('false')

    moreBtn.click()
    await nextTick()
    expect(moreBtn.getAttribute('aria-expanded')).toBe('true')
    const menu = bar.querySelector('[data-test="topbar-more-menu"]') as HTMLElement
    expect(menu).not.toBeNull()
    const moreItems = [...menu.querySelectorAll('[data-test="topbar-more-item"]')]
    expect(moreItems.map((el) => el.textContent?.trim())).toEqual(['刷新', '次要主动作', '批量导出', '导入'])

    ;(moreItems[0] as HTMLButtonElement).click()
    await nextTick()
    expect(clicked).toEqual(['a1'])
    expect(bar.querySelector('[data-test="topbar-more-menu"]')).toBeNull()

    // 若唯一 primary 标记为 secondary，仍常驻该主动作
    actions.value = [
      { id: 'n1', label: '刷新', onClick: () => clicked.push('n1') },
      { id: 'p-sec', label: '主导出', primary: true, secondary: true, onClick: () => clicked.push('p-sec') },
    ]
    await nextTick()
    expect([...bar.querySelectorAll('[data-test="topbar-action-btn"]')].map((el) => el.textContent?.trim())).toEqual(['主导出'])
    moreBtn.click()
    await nextTick()
    expect([...bar.querySelectorAll('[data-test="topbar-more-item"]')].map((el) => el.textContent?.trim())).toEqual(['刷新'])
  })

  it('≥ 2 项且无 primary 时不常驻业务按钮，全部收入「更多」；支持外部点击/Esc 关闭及 disabled/loading 透传', async () => {
    const clicked: string[] = []
    const DummyIcon = markRaw(defineComponent({
      render: () => h('svg', { 'data-test': 'dummy-icon' }),
    }))
    const actions = ref<TopbarActionItem[]>([
      { id: 'r1', label: '导出', onClick: () => clicked.push('r1') },
      { id: 'r2', label: '刷新', icon: DummyIcon, loading: true, onClick: () => clicked.push('r2') },
      { id: 'r3', label: '导入', disabled: true, onClick: () => clicked.push('r3') },
    ])
    const host = mountComp(defineComponent({
      setup: () => () => h(TopbarActionsBar, { actions: actions.value }),
    }))
    await nextTick()

    const bar = host.querySelector('[data-test="topbar-actions"]') as HTMLElement
    expect(bar.querySelectorAll('[data-test="topbar-action-btn"]').length).toBe(0)

    const moreBtn = bar.querySelector('[data-test="topbar-more-btn"]') as HTMLButtonElement
    moreBtn.click()
    await nextTick()
    const items = [...bar.querySelectorAll('[data-test="topbar-more-item"]')] as HTMLButtonElement[]
    expect(items.map((el) => el.textContent?.trim())).toEqual(['导出', '刷新', '导入'])

    // loading 状态透传到图标动画与 aria-busy
    expect(items[1].getAttribute('aria-busy')).toBe('true')
    expect(items[1].querySelector('svg')?.classList.contains('animate-spin')).toBe(true)

    // disabled 拦截点击
    expect(items[2].disabled).toBe(true)
    items[2].click()
    await nextTick()
    expect(clicked).toEqual([])
    expect(bar.querySelector('[data-test="topbar-more-menu"]')).not.toBeNull()

    // Escape 关闭
    document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' }))
    await nextTick()
    expect(bar.querySelector('[data-test="topbar-more-menu"]')).toBeNull()

    // 点击外部区域关闭
    moreBtn.click()
    await nextTick()
    expect(bar.querySelector('[data-test="topbar-more-menu"]')).not.toBeNull()
    document.body.click()
    await nextTick()
    expect(bar.querySelector('[data-test="topbar-more-menu"]')).toBeNull()
  })

  it('KeepAlive 切换页面与切换栏目时自动更新顶栏主动作与「更多」下拉项，无动作不留空槽', async () => {
    const activePage = ref<'a' | 'b'>('a')
    const tab = ref<'record' | 'bill'>('bill')

    const PageA = defineComponent({
      name: 'PageA',
      setup() {
        useTopbarActions(computed<TopbarActionItem[]>(() => {
          if (tab.value === 'bill') {
            return [
              { id: 'export', label: '导出', onClick: () => undefined },
              { id: 'new-bill', label: '新建结算单', primary: true, onClick: () => undefined },
              { id: 'import', label: '导入', secondary: true, onClick: () => undefined },
            ]
          }
          return []
        }))
        return () => h('div', 'PageA')
      },
    })
    const PageB = defineComponent({
      name: 'PageB',
      setup() {
        useTopbarActions([{ id: 'only-b', label: '刷新', onClick: () => undefined }])
        return () => h('div', 'PageB')
      },
    })

    const host = mountComp(defineComponent({
      setup() {
        const ctx = provideTopbarActions()
        return () => h('div', [
          h(TopbarActionsBar, { actions: ctx.actions.value }),
          h(KeepAlive, null, {
            default: () => (activePage.value === 'a' ? h(PageA, { key: 'a' }) : h(PageB, { key: 'b' })),
          }),
        ])
      },
    }))
    await nextTick()
    expect([...host.querySelectorAll('[data-test="topbar-action-btn"]')].map((el) => el.textContent?.trim())).toEqual(['新建结算单'])
    expect(host.querySelector('[data-test="topbar-more-btn"]')).not.toBeNull()

    // 切换栏目到无动作签
    tab.value = 'record'
    await nextTick()
    expect(host.querySelector('[data-test="topbar-actions"]')).toBeNull()

    // 切回有动作签
    tab.value = 'bill'
    await nextTick()
    expect([...host.querySelectorAll('[data-test="topbar-action-btn"]')].map((el) => el.textContent?.trim())).toEqual(['新建结算单'])
    expect(host.querySelector('[data-test="topbar-more-btn"]')).not.toBeNull()

    // KeepAlive 切到仅 1 项动作的页面 B：直接展示单按钮且无「更多」
    activePage.value = 'b'
    await nextTick()
    expect([...host.querySelectorAll('[data-test="topbar-action-btn"]')].map((el) => el.textContent?.trim())).toEqual(['刷新'])
    expect(host.querySelector('[data-test="topbar-more-btn"]')).toBeNull()

    // 切回页面 A：主动作与「更多」自动恢复
    activePage.value = 'a'
    await nextTick()
    expect([...host.querySelectorAll('[data-test="topbar-action-btn"]')].map((el) => el.textContent?.trim())).toEqual(['新建结算单'])
    expect(host.querySelector('[data-test="topbar-more-btn"]')).not.toBeNull()
  })

  it('pinned 常驻动作始终直显于「更多」之外，并可与至多 1 项栏目主动作并列', async () => {
    const clicked: string[] = []
    const actions = ref<TopbarActionItem[]>([
      { id: 'tab-op', label: '新建基地经营任务', primary: true, onClick: () => clicked.push('tab-op') },
      { id: 'p-settle', label: '发起结算申请', pinned: true, onClick: () => clicked.push('p-settle') },
      { id: 'p-pricing', label: '维护计价配置', pinned: true, onClick: () => clicked.push('p-pricing') },
      { id: 'p-sup-pricing', label: '供应商计价明细', pinned: true, onClick: () => clicked.push('p-sup-pricing') },
      { id: 'sec-base', label: '维护基础信息', secondary: true, onClick: () => clicked.push('sec-base') },
      { id: 'sec-term', label: '终止项目', secondary: true, onClick: () => clicked.push('sec-term') },
    ])
    const host = mountComp(defineComponent({
      setup: () => () => h(TopbarActionsBar, { actions: actions.value }),
    }))
    await nextTick()

    const bar = host.querySelector('[data-test="topbar-actions"]') as HTMLElement
    const inlineLabels = [...bar.querySelectorAll('[data-test="topbar-action-btn"]')].map((el) => el.textContent?.trim())
    expect(inlineLabels).toEqual(['新建基地经营任务', '发起结算申请', '维护计价配置', '供应商计价明细'])

    const moreBtn = bar.querySelector('[data-test="topbar-more-btn"]') as HTMLButtonElement
    expect(moreBtn).not.toBeNull()
    moreBtn.click()
    await nextTick()
    const moreLabels = [...bar.querySelectorAll('[data-test="topbar-more-item"]')].map((el) => el.textContent?.trim())
    expect(moreLabels).toEqual(['维护基础信息', '终止项目'])
  })
})
