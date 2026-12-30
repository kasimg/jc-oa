// @vitest-environment jsdom
// 工单 09 行为测试：客户、客户详情、供应商、供应商详情、询报价与历史计价台账接入双竖栏/筛选栏/单行顶栏
import { createPinia, setActivePinia } from 'pinia'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createApp, defineComponent, h, nextTick, type App as VueApp, type Component } from 'vue'
import { createMemoryHistory, createRouter } from 'vue-router'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

import { provideDetailHeader, provideDetailRail } from '@/components/detailRailBridge'
import { provideFilterRail } from '@/components/filterRailBridge'
import { provideTopbarActions } from '@/components/topbarActionsBridge'
import FilterRail from '@/components/FilterRail.vue'
import TopbarActionsBar from '@/components/TopbarActionsBar.vue'
import DualRailNav from '@/components/DualRailNav.vue'
import CustomersPage from '@/views/customers/index.vue'
import CustomerDetailPage from '@/views/customer/index.vue'
import SuppliersPage from '@/views/suppliers/index.vue'
import SupplierDetailPage from '@/views/supplier/index.vue'
import InquiryPage from '@/views/inquiry/index.vue'
import PricingHistoryPage from '@/views/pricinghistory/index.vue'
import { CUSTOMERS } from '@/data/customers'
import { SUPPLIERS } from '@/data/suppliers'
import { INQUIRY_HIDDEN } from '@/data/inquiries'
import { PRICING_HISTORY_HIDDEN } from '@/data/pricingHistory'
import { useAuthStore, type Account } from '@/stores/auth'

let mounted: { app: VueApp; host: HTMLElement } | null = null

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

async function mountInShell(
  comp: Component,
  opts?: {
    path?: string
    routePattern?: string
    props?: Record<string, unknown>
    account?: Account
    skipShell?: boolean
  },
) {
  const pinia = createPinia()
  setActivePinia(pinia)
  useAuthStore().adopt(opts?.account ?? makeAccount())

  const path = opts?.path ?? '/test'
  const routePattern = opts?.routePattern ?? path
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/customers', name: 'customers', component: { template: '<div>customers</div>' } },
      { path: '/suppliers', name: 'suppliers', component: { template: '<div>suppliers</div>' } },
      { path: '/projects', name: 'projects', component: { template: '<div>projects</div>' } },
      { path: routePattern, name: 'active-page', component: comp, props: opts?.props ?? {} },
    ],
  })
  await router.push(path)
  await router.isReady()

  const shellState: {
    filterCtx: ReturnType<typeof provideFilterRail> | null
    actionCtx: ReturnType<typeof provideTopbarActions> | null
    detailRailCtx: ReturnType<typeof provideDetailRail> | null
    detailHeaderCtx: ReturnType<typeof provideDetailHeader> | null
  } = {
    filterCtx: null,
    actionCtx: null,
    detailRailCtx: null,
    detailHeaderCtx: null,
  }

  const Shell = defineComponent({
    setup() {
      if (!opts?.skipShell) {
        shellState.filterCtx = provideFilterRail()
        shellState.actionCtx = provideTopbarActions()
        shellState.detailRailCtx = provideDetailRail()
        shellState.detailHeaderCtx = provideDetailHeader()
      }
      return () =>
        h('div', { class: 'test-shell' }, [
          shellState.detailRailCtx?.config.value
            ? h(DualRailNav, {
                menuGroups: [],
                activeMenuKey: '',
                activeRouteName: shellState.detailRailCtx.config.value.activeKey,
                subTabs: shellState.detailRailCtx.config.value.items,
                secondaryCollapsed: false,
                unreadCount: 0,
                supBadge: 0,
              })
            : null,
          shellState.detailHeaderCtx?.meta.value
            ? h('div', { 'data-test': 'shell-detail-header' }, [
                h('span', { 'data-test': 'shell-title' }, shellState.detailHeaderCtx.meta.value.title),
                h('span', { 'data-test': 'shell-back' }, shellState.detailHeaderCtx.meta.value.backTo ?? ''),
                ...(shellState.detailHeaderCtx.meta.value.badges ?? []).map((b) =>
                  h('span', { 'data-test': 'shell-badge', class: b.tone }, b.label),
                ),
              ])
            : null,
          shellState.actionCtx
            ? h(TopbarActionsBar, { actions: shellState.actionCtx.actions.value })
            : null,
          shellState.filterCtx?.config.value
            ? h(FilterRail, { config: shellState.filterCtx.config.value, collapsed: false })
            : null,
          h('main', [h(comp, opts?.props ?? {})]),
        ])
    },
  })

  const host = document.createElement('div')
  document.body.appendChild(host)
  const app = createApp(Shell)
  app.directive('oa-tip', {})
  app.use(pinia)
  app.use(router)
  app.mount(host)
  mounted = { app, host }
  await nextTick()
  await nextTick()
  return { host, router, shellState }
}

beforeEach(() => {
  localStorage.clear()
  INQUIRY_HIDDEN.list = []
  PRICING_HISTORY_HIDDEN.list = []
})

afterEach(() => {
  mounted?.app.unmount()
  mounted?.host.remove()
  mounted = null
})

describe('工单 09：客户、供应商与询报价界面密度接入', () => {
  it('客户列表接入筛选栏与顶栏动作，无重复操作行', async () => {
    const { host, shellState } = await mountInShell(CustomersPage, { path: '/customers' })
    expect(shellState.filterCtx?.config.value).not.toBeNull()
    expect(shellState.filterCtx?.config.value?.cols?.map((c) => c.key)).toContain('status')
    expect(shellState.actionCtx?.actions.value.map((a) => a.label)).toContain('新增客户')
    // 顶栏已注册动作，ListPane 顶部搜索行不再渲染
    expect(host.querySelector('[data-test="filter-rail-search"]')).not.toBeNull()
    expect(host.querySelector('main [data-test="list-pane-top-bar"]')).toBeNull()
    // 关键词同步
    const target = CUSTOMERS[0]
    shellState.filterCtx?.config.value?.onUpdateSearch?.(target.name.slice(0, 2))
    await nextTick()
    expect(shellState.filterCtx?.config.value?.search).toBe(target.name.slice(0, 2))
  })

  it('客户详情接入单行顶栏、第二竖栏 4 栏目与顶栏动作，切栏更新动作且无重复页签', async () => {
    const cust = CUSTOMERS[0]
    const { host, shellState } = await mountInShell(CustomerDetailPage, {
      path: `/customer/${cust.id}`,
      routePattern: '/customer/:id',
    })
    expect(shellState.detailHeaderCtx?.meta.value?.backTo).toBe('/customers')
    expect(shellState.detailHeaderCtx?.meta.value?.title).toBeTruthy()
    expect(shellState.detailRailCtx?.config.value?.items.length).toBe(4)
    expect(host.querySelector('main [role="tablist"]')).toBeNull()

    // 切到合同签，顶栏出现「新建合同」
    shellState.detailRailCtx?.config.value?.onSelect('contracts')
    await nextTick()
    expect(shellState.actionCtx?.actions.value.map((a) => a.label)).toContain('新建合同')

    // 切到项目签，顶栏出现「全部项目」
    shellState.detailRailCtx?.config.value?.onSelect('projects')
    await nextTick()
    expect(shellState.actionCtx?.actions.value.map((a) => a.label)).toContain('全部项目')
  })

  it('供应商列表接入筛选栏与顶栏动作，权限受控', async () => {
    const { host, shellState } = await mountInShell(SuppliersPage, {
      path: '/suppliers',
      account: makeAccount({ role: '受限', menus: [], can: [] }),
    })
    expect(shellState.filterCtx?.config.value).not.toBeNull()
    expect(shellState.actionCtx?.actions.value.map((a) => a.label)).not.toContain('邀请供应商入驻')
    expect(host.querySelector('[data-test="filter-rail-search"]')).not.toBeNull()
  })

  it('供应商详情管理态接入单行顶栏与 11 栏目第二竖栏；门户态保持独立页头与横向页签', async () => {
    const sup = SUPPLIERS[0]
    const adminRes = await mountInShell(SupplierDetailPage, {
      path: `/supplier/${sup.id}`,
      routePattern: '/supplier/:id',
      props: { id: sup.id, mode: 'admin' },
    })
    expect(adminRes.shellState.detailHeaderCtx?.meta.value?.backTo).toBe('/suppliers')
    expect(adminRes.shellState.detailHeaderCtx?.meta.value?.title).toBe(sup.name)
    expect(adminRes.shellState.detailRailCtx?.config.value?.items.length).toBe(11)
    const adminTabBtns = Array.from(adminRes.host.querySelectorAll<HTMLButtonElement>('main button'))
      .map((b) => b.textContent?.trim() ?? '')
    expect(adminTabBtns).not.toContain('材料有效期')

    mounted?.app.unmount()
    mounted?.host.remove()
    mounted = null

    const portalRes = await mountInShell(SupplierDetailPage, {
      path: `/supplier/${sup.id}`,
      routePattern: '/supplier/:id',
      props: { id: sup.id, mode: 'supplier' },
    })
    expect(portalRes.shellState.detailHeaderCtx?.meta.value).toBeNull()
    expect(portalRes.shellState.detailRailCtx?.config.value).toBeNull()
    const portalTabBtns = Array.from(portalRes.host.querySelectorAll<HTMLButtonElement>('main button'))
      .map((b) => b.textContent?.trim() ?? '')
    expect(portalTabBtns).toContain('概览')
    expect(portalTabBtns).toContain('材料有效期')
  })

  it('询报价接入筛选栏与顶栏动作，受限角色隐藏列不进入筛选栏', async () => {
    INQUIRY_HIDDEN.list = ['quotePrice', 'quoteAmount']
    const { host, shellState } = await mountInShell(InquiryPage, {
      path: '/inquiry',
      account: makeAccount({ role: '受限', menus: [], can: ['inquiry.view'] }),
    })
    expect(shellState.filterCtx?.config.value).not.toBeNull()
    const keys = shellState.filterCtx?.config.value?.cols?.map((c) => c.key) ?? []
    expect(keys).not.toContain('quotePrice')
    expect(keys).not.toContain('quoteAmount')
    const labels = shellState.actionCtx?.actions.value.map((a) => a.label) ?? []
    expect(labels).toContain('刷新')
    expect(labels).not.toContain('新建询报价')
    expect(host.querySelector('[data-test="filter-rail-search"]')).not.toBeNull()
  })

  it('历史计价台账接入筛选栏与顶栏动作，隐藏列不进入筛选栏且日期范围保留', async () => {
    PRICING_HISTORY_HIDDEN.list = ['arPrice', 'customerAmount']
    const { host, shellState } = await mountInShell(PricingHistoryPage, {
      path: '/pricinghistory',
      account: makeAccount({ role: '受限', menus: [], can: [] }),
    })
    expect(shellState.filterCtx?.config.value).not.toBeNull()
    const keys = shellState.filterCtx?.config.value?.cols?.map((c) => c.key) ?? []
    expect(keys).not.toContain('arPrice')
    expect(keys).not.toContain('customerAmount')
    const labels = shellState.actionCtx?.actions.value.map((a) => a.label) ?? []
    expect(labels).toContain('刷新')
    expect(labels).not.toContain('导出')
    expect(host.querySelector('main')?.textContent).toContain('~')
  })
})
